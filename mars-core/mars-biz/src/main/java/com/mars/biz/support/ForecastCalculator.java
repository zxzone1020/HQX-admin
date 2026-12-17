package com.mars.biz.support;

import static com.mars.biz.dto.ForecastData.*;

import com.mars.common.exception.BusinessException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 收付款预测的纯计算逻辑，无外部依赖，便于单测。
 *
 * <p>口径要点：
 *
 * <ul>
 *   <li>金额 = 合同/子项目含税基数 × 累计比例，四舍五入到分后求差，合计 100% 精确等于基数。
 *   <li>开票不计现金流，只作回款锚点：普通节点到期 = 开票日 + 账期；质保金到期 = 验收日 + 质保期。
 *   <li>账期按自然月相加，月末跨月取目标月最后一天（如 2026-12-31 + 2 → 2027-02-28）。
 *   <li>人工预计日（dueOverride）只改变预测归月，不改变规则到期日，逾期判断仍以规则到期日为准。
 * </ul>
 */
public final class ForecastCalculator {
  public static final BigDecimal ZERO = new BigDecimal("0.00");
  public static final BigDecimal HUNDRED = new BigDecimal("100");
  public static final int DEFAULT_ACCOUNT_MONTHS = 2;
  public static final int DEFAULT_WARRANTY_MONTHS = 24;
  public static final int DEFAULT_DUE_SOON_DAYS = 30;

  private ForecastCalculator() {}

  /** 金额四舍五入到分（HALF_UP）。 */
  public static BigDecimal rounded(BigDecimal n) {
    return n.setScale(2, RoundingMode.HALF_UP);
  }

  /** 解析节点金额基数：优先节点自带 base，否则取合同金额。 */
  public static BigDecimal resolveBase(Node node, Contract contract) {
    if (node.base() != null) return node.base();
    return contract == null ? null : contract.amount();
  }

  /** 计算全部节点的金额、实收、待收与到期日。 */
  public static List<Calculated> calculate(
      Contract contract, List<Node> nodes, List<Actual> actuals) {
    List<Calculated> result = new ArrayList<>();
    if (nodes == null) return result;

    Map<String, BigDecimal> received = new HashMap<>();
    if (actuals != null)
      for (Actual a : actuals) {
        validateActual(a);
        if (a.kind() == ActualKind.INVOICE) continue; // 开票不计现金流
        received.merge(a.nodeId(), a.amount(), BigDecimal::add);
      }

    List<Node> ordered = new ArrayList<>(nodes);
    ordered.sort(
        Comparator.comparing((Node n) -> n.contractCode())
            .thenComparing(n -> n.subproject() == null ? "" : n.subproject())
            .thenComparing(n -> n.direction())
            .thenComparingInt(Node::seq));

    Map<String, BigDecimal> cumulative = new HashMap<>();
    for (Node n : ordered) {
      validateNode(n);
      BigDecimal previous = cumulative.getOrDefault(groupKey(n), ZERO);
      BigDecimal amount;
      if (n.fixed() != null) {
        amount = rounded(n.fixed()); // 固定金额不推进累计比例
      } else if (n.ratio() != null) {
        BigDecimal next = previous.add(n.ratio());
        if (next.compareTo(HUNDRED) > 0)
          throw new BusinessException(n.contractCode() + " 同一事项分期比例超过 100%");
        BigDecimal base = resolveBase(n, contract);
        amount =
            base == null
                ? null
                : rounded(base.multiply(next).movePointLeft(2))
                    .subtract(rounded(base.multiply(previous).movePointLeft(2)));
        cumulative.put(groupKey(n), next);
      } else {
        amount = null;
      }

      BigDecimal got = received.getOrDefault(n.id(), ZERO);
      if (amount != null && got.compareTo(amount) > 0)
        throw new BusinessException(n.contractCode() + " 节点实绩大于约定金额，请核对");
      BigDecimal remaining = amount == null ? null : amount.subtract(got);

      LocalDate ruleDue = ruleDue(n, contract);
      LocalDate due = n.dueOverride() != null ? n.dueOverride() : ruleDue;
      result.add(new Calculated(n, amount, got, remaining, ruleDue, due));
    }
    return result;
  }

  /** 规则到期日：质保=验收+质保期；其余=开票日（实际优先）+账期，无开票则用触发事件+账期。 */
  public static LocalDate ruleDue(Node n, Contract contract) {
    if (n.category() == Category.WARRANTY) {
      LocalDate accepted = eventDate(EventType.ACCEPTANCE, contract);
      int months = n.warrantyMonths() != null ? n.warrantyMonths() : DEFAULT_WARRANTY_MONTHS;
      return accepted == null ? null : accepted.plusMonths(months);
    }
    LocalDate invoice = n.invoiceActual() != null ? n.invoiceActual() : n.invoicePlanned();
    if (invoice != null) return plusTerm(invoice, n.termMonths(), n.termDays());
    LocalDate event = eventDate(n.eventType(), contract);
    return event == null ? null : plusTerm(event, n.termMonths(), n.termDays());
  }

  /** 在基准日期上加账期：先加自然月再加天数（月末跨月取目标月最后一天）。 */
  public static LocalDate plusTerm(LocalDate base, Integer months, Integer days) {
    LocalDate date = base;
    if (months != null && months != 0) date = date.plusMonths(months);
    if (days != null && days != 0) date = date.plusDays(days);
    return date;
  }

  /** 取合同指定事件的有效日期（实际优先，否则预计）。 */
  public static LocalDate eventDate(EventType type, Contract contract) {
    if (contract == null || type == null) return null;
    Event event =
        switch (type) {
          case SIGN -> contract.sign();
          case ARRIVAL -> contract.arrival();
          case ACCEPTANCE -> contract.acceptance();
        };
    return event == null ? null : event.effective();
  }

  /** 质保清单。today 与提前提醒窗口共同决定状态。 */
  public static List<Warranty> warranties(
      Contract contract, List<Node> nodes, List<Actual> actuals, LocalDate today, int dueSoonDays) {
    List<Warranty> result = new ArrayList<>();
    for (Calculated c : calculate(contract, nodes, actuals))
      if (c.node().category() == Category.WARRANTY)
        result.add(warranty(c, contract, today, dueSoonDays));
    return result;
  }

  /** 计算单个质保节点的到期日、剩余天数与状态（待补/待验收/质保中/临期/当日/逾期/部分逾期/已结清）。 */
  public static Warranty warranty(Calculated c, Contract contract, LocalDate today, int dueSoonDays) {
    LocalDate acceptance = eventDate(EventType.ACCEPTANCE, contract);
    boolean acceptanceConfirmed = contract != null && contract.acceptance() != null && contract.acceptance().confirmed();
    long days =
        c.ruleDue() == null ? Long.MAX_VALUE : ChronoUnit.DAYS.between(today, c.ruleDue());
    WarrantyStatus status;
    if (c.amount() == null || c.remaining() == null || c.ruleDue() == null) {
      status = WarrantyStatus.DATA_MISSING;
    } else if (c.remaining().signum() == 0) {
      status = WarrantyStatus.SETTLED;
    } else if (!acceptanceConfirmed) {
      status = WarrantyStatus.PENDING_ACCEPTANCE;
    } else if (today.isAfter(c.ruleDue())) {
      status = c.received().signum() > 0 ? WarrantyStatus.PARTIAL_OVERDUE : WarrantyStatus.OVERDUE;
    } else if (today.equals(c.ruleDue())) {
      status = WarrantyStatus.DUE_TODAY;
    } else if (days <= dueSoonDays) {
      status = WarrantyStatus.DUE_SOON;
    } else {
      status = WarrantyStatus.IN_WARRANTY;
    }
    return new Warranty(
        c.node(), c.amount(), c.received(), c.remaining(), acceptance, c.ruleDue(), c.due(), days, status);
  }

  /**
   * 某月的开票/收款/付款汇总。开票按开票日（实际优先）计节点金额；收款/付款按生效到期日计剩余额。
   * 某类无事项时返回 null，调用方可原样区分“空白”与“0.00”。
   */
  public static MonthlyBucket month(List<Calculated> items, YearMonth month) {
    BigDecimal invoice = null, receive = null, pay = null;
    if (items != null)
      for (Calculated c : items) {
        Node n = c.node();
        LocalDate invoiceDate =
            n.invoiceActual() != null ? n.invoiceActual() : n.invoicePlanned();
        if (invoiceDate != null
            && c.amount() != null
            && YearMonth.from(invoiceDate).equals(month))
          invoice = plus(invoice, c.amount());
        if (c.due() == null || c.remaining() == null || c.remaining().signum() == 0) continue;
        if (!YearMonth.from(c.due()).equals(month)) continue;
        if (n.direction() == Direction.RECEIVE) receive = plus(receive, c.remaining());
        else pay = plus(pay, c.remaining());
      }
    return new MonthlyBucket(month, invoice, receive, pay);
  }

  /** 金额累加：基数为空则取新值，保留“无值(null)”与“0.00”的区分。 */
  public static BigDecimal plus(BigDecimal base, BigDecimal value) {
    return base == null ? value : base.add(value);
  }

  private static String groupKey(Node n) {
    return n.contractCode() + "|" + (n.subproject() == null ? "" : n.subproject()) + "|" + n.direction();
  }

  private static void validateNode(Node n) {
    if (n == null
        || n.contractCode() == null
        || n.direction() == null
        || n.category() == null) throw new BusinessException("节点信息不完整");
    if (n.ratio() != null && (n.ratio().signum() < 0 || n.ratio().scale() > 8))
      throw new BusinessException("请填写有效比例（0–100，最多 8 位小数）");
    if (n.fixed() != null && n.fixed().signum() < 0) throw new BusinessException("固定金额不能为负");
  }

  private static void validateActual(Actual a) {
    if (a == null
        || a.nodeId() == null
        || a.kind() == null
        || a.date() == null
        || a.amount() == null
        || a.amount().signum() <= 0
        || a.amount().scale() > 2) throw new BusinessException("请填写有效的实绩日期和金额（金额大于零、最多两位小数）");
  }
}

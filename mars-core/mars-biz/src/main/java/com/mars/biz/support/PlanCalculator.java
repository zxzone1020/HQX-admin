package com.mars.biz.support;

import static com.mars.biz.dto.ContractData.*;

import com.mars.common.exception.BusinessException;
import java.math.*;
import java.time.*;
import java.util.*;

/**
 * 合同双月汇总的纯计算逻辑：按台账余额 × 累计比例分摊各期金额、登记实绩、重导承接与双月报表归集。
 * 金额按分四舍五入并用累计比例求差分摊尾差；开票实绩按实际日期归月，付款/收款实绩从待办中扣减。
 */
public final class PlanCalculator {
  public static final BigDecimal ZERO = new BigDecimal("0.00"), HUNDRED = new BigDecimal("100");

  private PlanCalculator() {}

  /** 金额四舍五入到分（HALF_UP）。 */
  public static BigDecimal rounded(BigDecimal n) {
    return n.setScale(2, RoundingMode.HALF_UP);
  }

  /** 计算各期可分摊金额与剩余（余额 × 累计比例求差）；校验比例不超 100%、实绩不超本期金额。 */
  public static List<Calculated> calculate(Balance b, List<Plan> plans, LocalDate asOf) {
    EnumMap<Kind, BigDecimal> shares = new EnumMap<>(Kind.class);
    List<Calculated> result = new ArrayList<>();
    if (plans == null) throw new BusinessException("缺少排期数据");
    for (Plan p : plans) {
      if (p == null
          || p.kind() == null
          || p.percent() == null
          || p.percent().signum() < 0
          || p.percent().scale() > 8
          || p.actuals() == null) throw new BusinessException("请填写有效比例和业务类型");
      BigDecimal previous = shares.getOrDefault(p.kind(), BigDecimal.ZERO),
          next = previous.add(p.percent());
      if (next.compareTo(HUNDRED) > 0) throw new BusinessException(b.code() + " 同一事项的分期比例超过 100%");
      shares.put(p.kind(), next);
      BigDecimal pool = b.pool(p.kind());
      BigDecimal allocation =
          pool == null
              ? null
              : rounded(pool.multiply(next).movePointLeft(2))
                  .subtract(rounded(pool.multiply(previous).movePointLeft(2)));
      BigDecimal actual = ZERO;
      for (Actual a : p.actuals()) {
        if (a == null
            || a.date() == null
            || !a.date().isAfter(asOf)
            || a.amount() == null
            || a.amount().signum() <= 0
            || a.amount().scale() > 2) throw new BusinessException("实际日期须晚于台账基准日，实际金额须大于零且最多两位小数");
        actual = actual.add(a.amount());
      }
      if (allocation == null && !p.actuals().isEmpty()
          || allocation != null && actual.compareTo(allocation) > 0)
        throw new BusinessException(b.code() + " 的分期实际金额大于可确认的本期金额，请核对");
      result.add(
          new Calculated(p, allocation, allocation == null ? null : allocation.subtract(actual)));
    }
    return result;
  }

  /** 新台账重导承接：吸收基准日前已发生的实绩，按剩余余额重算后续期次比例，并保留未来的实绩。 */
  public static List<Plan> carry(Contract old, Balance current, LocalDate before, LocalDate now) {
    if (old == null) return List.of();
    List<Calculated> oldValues = calculate(old.balance(), old.plans(), before);
    List<Plan> result = new ArrayList<>();
    for (Kind kind : Kind.values()) {
      List<Calculated> items = oldValues.stream().filter(c -> c.plan().kind() == kind).toList();
      BigDecimal absorbed =
          items.stream()
              .flatMap(c -> c.plan().actuals().stream())
              .filter(a -> !a.date().isAfter(now))
              .map(Actual::amount)
              .reduce(ZERO, BigDecimal::add);
      BigDecimal oldPool = old.balance().pool(kind);
      BigDecimal available = oldPool == null ? null : oldPool.subtract(absorbed),
          cumulative = ZERO,
          previousShare = ZERO;
      for (Calculated c : items) {
        Plan p = c.plan();
        List<Actual> keep = p.actuals().stream().filter(a -> a.date().isAfter(now)).toList();
        BigDecimal pct = p.percent();
        if (absorbed.signum() > 0) {
          BigDecimal used =
              p.actuals().stream()
                  .filter(a -> !a.date().isAfter(now))
                  .map(Actual::amount)
                  .reduce(ZERO, BigDecimal::add);
          BigDecimal open = c.amount().subtract(used);
          if (open.signum() == 0 && used.signum() > 0) continue;
          if (available.signum() > 0) {
            cumulative = cumulative.add(open);
            BigDecimal share =
                cumulative.multiply(HUNDRED).divide(available, 8, RoundingMode.HALF_UP);
            pct = share.subtract(previousShare);
            previousShare = share;
          }
        }
        result.add(new Plan(kind, pct, p.due(), keep));
      }
    }
    calculate(current, result, now);
    return result;
  }

  /** 按事项汇总某合同在指定日期的待办金额（索引：0 开票 / 1 付供应商 / 2 收客户）。 */
  public static BigDecimal[] pending(Contract c, LocalDate date) {
    BigDecimal[] a = new BigDecimal[3];
    if (c != null)
      for (Calculated p : calculate(c.balance(), c.plans(), date))
        if (p.plan().due() != null && p.remaining() != null)
          add(a, p.plan().kind().ordinal(), p.remaining());
    return a;
  }

  /** 金额累加到数组单元（null 视为无值，累加后仍为对应和）。 */
  public static void add(BigDecimal[] cells, int i, BigDecimal n) {
    if (n != null) cells[i] = cells[i] == null ? n : cells[i].add(n);
  }

  /** 生成双月报表一行：按首月/次月归集开票、待付款、预计收款，并计算剩余未开票（K=C-D-E-H）。 */
  public static Row row(Contract c, LocalDate base, YearMonth start) {
    Balance b = c.balance();
    BigDecimal[] f = new BigDecimal[9];
    boolean[] issued = {false, false}, forecast = {false, false};
    f[0] = b.amount();
    if (b.amount() != null && b.unbilled() != null) f[1] = b.amount().subtract(b.unbilled());
    for (Calculated calculated : calculate(b, c.plans(), base)) {
      Plan p = calculated.plan();
      if (p.kind() == Kind.INVOICE)
        for (Actual a : p.actuals()) {
          YearMonth date = YearMonth.from(a.date());
          if (date.isBefore(start)) {
            if (f[1] != null) add(f, 1, a.amount());
          } else if (!date.isAfter(start.plusMonths(1))) {
            int month = date.equals(start) ? 0 : 1;
            add(f, 2 + 3 * month, a.amount());
            issued[month] = true;
          }
        }
      if (p.due() == null || calculated.remaining() == null) continue;
      YearMonth date = YearMonth.from(p.due());
      int month = date.equals(start) ? 0 : date.equals(start.plusMonths(1)) ? 1 : -1;
      if (month < 0 || calculated.remaining().signum() == 0 && !p.actuals().isEmpty()) continue;
      add(f, 2 + month * 3 + p.kind().ordinal(), calculated.remaining());
      if (p.kind() == Kind.INVOICE && calculated.remaining().signum() > 0) forecast[month] = true;
    }
    if (f[0] != null && f[1] != null)
      f[8] =
          f[0].subtract(f[1])
              .subtract(f[2] == null ? ZERO : f[2])
              .subtract(f[5] == null ? ZERO : f[5]);
    return new Row(b, c.plans(), f, issued[0] && !forecast[0], issued[1] && !forecast[1]);
  }
}

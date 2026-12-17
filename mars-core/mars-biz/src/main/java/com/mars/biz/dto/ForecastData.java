package com.mars.biz.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

/**
 * 合同收付款预测的领域数据。金额按分、日期按自然月的业务口径由 {@link ForecastCalculator} 计算。
 * 与现有“余额排期”（ContractData.Plan）分离：这里的金额基数是合同/子项目含税额，不是台账余额。
 */
public final class ForecastData {
  private ForecastData() {}

  public enum Direction {
    RECEIVE,
    PAY
  }

  public enum Category {
    ADVANCE,
    ARRIVAL,
    ACCEPTANCE,
    WARRANTY,
    OTHER
  }

  public enum EventType {
    SIGN,
    ARRIVAL,
    ACCEPTANCE
  }

  public enum ActualKind {
    INVOICE,
    RECEIPT,
    PAYMENT
  }

  public enum WarrantyStatus {
    DATA_MISSING,
    PENDING_ACCEPTANCE,
    IN_WARRANTY,
    DUE_SOON,
    DUE_TODAY,
    OVERDUE,
    PARTIAL_OVERDUE,
    SETTLED
  }

  /** 合同事件：签约/到货/验收。actual 为空时回退到 planned。 */
  public record Event(EventType type, LocalDate planned, LocalDate actual) {
    public LocalDate effective() {
      return actual != null ? actual : planned;
    }

    public boolean confirmed() {
      return actual != null;
    }
  }

  /** 销售合同。三个事件可为空，表示尚未确定。 */
  public record Contract(
      String code,
      String name,
      BigDecimal amount,
      Event sign,
      Event arrival,
      Event acceptance) {}

  /**
   * 收/付款节点。金额 = base×累计比例（fixed 优先）；日期 = 开票日/事件日 + 账期，质保为验收日 + 质保期。
   *
   * @param subproject 子项目/交付批次；空串表示合同整体
   * @param base 金额基数；为空时取合同金额
   * @param ratio 比例（0–100）；与 fixed 二选一
   * @param fixed 固定金额；非空时优先，且不参与累计比例
   * @param eventType 触发事件（预付=SIGN，到货=ARRIVAL，验收/质保=ACCEPTANCE）
   * @param termMonths 账期（自然月）
   * @param termDays 账期（天）
   * @param warrantyMonths 质保期（月），仅 WARRANTY 使用，默认 24
   * @param dueOverride 人工预计到账/支付日；非空时覆盖规则到期日，但保留规则到期日用于逾期判断
   */
  public record Node(
      String id,
      String contractCode,
      String subproject,
      Direction direction,
      Category category,
      int seq,
      BigDecimal base,
      BigDecimal ratio,
      BigDecimal fixed,
      EventType eventType,
      LocalDate invoicePlanned,
      LocalDate invoiceActual,
      Integer termMonths,
      Integer termDays,
      Integer warrantyMonths,
      LocalDate dueOverride) {}

  /** 实绩核销。INVOICE 不计现金流，仅作为开票锚点。 */
  public record Actual(String nodeId, ActualKind kind, LocalDate date, BigDecimal amount) {}

  /** 节点计算结果。remaining = amount − received；ruleDue 为规则到期日，due 为生效到期日。 */
  public record Calculated(
      Node node,
      BigDecimal amount,
      BigDecimal received,
      BigDecimal remaining,
      LocalDate ruleDue,
      LocalDate due) {}

  /** 质保跟踪结果。 */
  public record Warranty(
      Node node,
      BigDecimal amount,
      BigDecimal received,
      BigDecimal remaining,
      LocalDate acceptanceDate,
      LocalDate ruleDue,
      LocalDate due,
      long daysToDue,
      WarrantyStatus status) {}

  /** 某月的开票/收款/付款汇总；无事项时为 null，便于导出区分空白与 0.00。 */
  public record MonthlyBucket(
      YearMonth month, BigDecimal invoice, BigDecimal receive, BigDecimal pay) {}

  /** 已入库实绩（带主键，供编辑与删除）。 */
  public record ActualEntry(
      long id, String nodeId, ActualKind kind, LocalDate date, BigDecimal amount) {}

  /** 默认参数（来自 ly_fc_setting，可逐合同覆盖）。 */
  public record Setting(
      BigDecimal prepayRatio,
      BigDecimal arrivalRatio,
      BigDecimal acceptanceRatio,
      BigDecimal warrantyRatio,
      int accountMonths,
      int warrantyMonths,
      int dueSoonDays) {}

  /** 编辑合同主信息。 */
  public record ContractEdit(String name, BigDecimal amount, LocalDate sign) {}

  /** 手动新建合同（同时按比例生成初始收款节点）。 */
  public record ContractCreate(
      String code,
      String name,
      String subproject,
      BigDecimal amount,
      BigDecimal prepayRatio,
      BigDecimal arrivalRatio,
      BigDecimal acceptanceRatio,
      BigDecimal warrantyRatio,
      Integer accountMonths,
      Integer warrantyMonths,
      LocalDate signDate,
      LocalDate arrivalDate,
      LocalDate acceptanceDate,
      Boolean accepted) {}

  /** 编辑事件。 */
  public record EventEdit(EventType type, LocalDate planned, LocalDate actual) {}

  /** 登记实绩。 */
  public record ActualEdit(ActualKind kind, LocalDate date, BigDecimal amount) {}

  /** 合同列表行：带待收/待付与最近到期日，便于仪表盘展示。 */
  public record ContractSummary(
      long id,
      String code,
      String name,
      BigDecimal amount,
      BigDecimal pendingReceive,
      BigDecimal pendingPay,
      LocalDate nearestDue) {}

  /** 合同详情：节点计算结果、实绩清单与质保跟踪。 */
  public record ContractDetail(
      long id,
      Contract contract,
      List<Calculated> calculated,
      List<ActualEntry> actuals,
      List<Warranty> warranties) {}

  /** 从“项目统计”导入的一份合同（含推断事件与节点）。 */
  public record ImportedContract(
      String code,
      String name,
      BigDecimal amount,
      Event sign,
      Event arrival,
      Event acceptance,
      List<Node> nodes) {}

  /** 导入预览中的单合同核对结果：预测合同额/待收 vs 台账金额/未收。 */
  public record ContractReconcile(
      String code,
      BigDecimal forecastAmount,
      BigDecimal ledgerAmount,
      BigDecimal amountDiff,
      BigDecimal forecastReceive,
      BigDecimal ledgerReceivable,
      BigDecimal receiveDiff) {}

  /** 导入预览：解析出的合同、整体告警与核对结果。 */
  public record ImportPreview(
      List<ImportedContract> contracts,
      List<String> warnings,
      int nodeCount,
      List<ContractReconcile> reconcile) {}

  /** 导入结果统计。 */
  public record ImportResult(int created, int updated, int skipped, int nodes) {}

  /** 质保金提醒明细项（带合同名称，便于首页与站内信展示）。 */
  public record WarrantyAlertItem(
      String contractCode,
      String contractName,
      String nodeId,
      BigDecimal amount,
      BigDecimal received,
      BigDecimal remaining,
      LocalDate acceptanceDate,
      LocalDate dueDate,
      long daysToDue,
      WarrantyStatus status) {}

  /** 质保金预警汇总（供首页卡片与提醒任务使用）。 */
  public record WarrantyAlertSummary(
      int overdueCount,
      BigDecimal overdueAmount,
      int dueSoonCount,
      BigDecimal dueSoonAmount,
      int pendingCount,
      List<WarrantyAlertItem> items) {}

  /** 质保金提醒执行结果。 */
  public record ReminderRunResult(
      int targetUsers,
      int overdueCount,
      int dueSoonCount,
      int notifiedNodes,
      boolean sent,
      String message) {}
}

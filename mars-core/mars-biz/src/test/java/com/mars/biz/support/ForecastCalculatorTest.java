package com.mars.biz.support;

import static com.mars.biz.dto.ForecastData.*;
import static org.junit.Assert.*;

import com.mars.common.exception.BusinessException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import org.junit.Test;

public class ForecastCalculatorTest {
  private static final String CODE = "7300000001";
  private static final LocalDate ACCEPT_PLAN = LocalDate.parse("2027-03-15");

  private static BigDecimal n(String value) {
    return new BigDecimal(value);
  }

  private Contract contract(LocalDate acceptActual) {
    return new Contract(
        CODE,
        "示例合同",
        n("1000000.00"),
        new Event(EventType.SIGN, LocalDate.parse("2026-12-01"), null),
        new Event(EventType.ARRIVAL, LocalDate.parse("2027-01-10"), null),
        new Event(EventType.ACCEPTANCE, ACCEPT_PLAN, acceptActual));
  }

  private Contract contractWithoutAcceptance() {
    return new Contract(
        CODE,
        "示例合同",
        n("1000000.00"),
        new Event(EventType.SIGN, LocalDate.parse("2026-12-01"), null),
        new Event(EventType.ARRIVAL, LocalDate.parse("2027-01-10"), null),
        null);
  }

  private Node node(
      String id,
      Category category,
      int seq,
      String ratio,
      EventType eventType,
      LocalDate invoicePlanned,
      Integer termMonths,
      Integer warrantyMonths) {
    return new Node(
        id,
        CODE,
        "",
        Direction.RECEIVE,
        category,
        seq,
        null,
        ratio == null ? null : n(ratio),
        null,
        eventType,
        invoicePlanned,
        null,
        termMonths,
        null,
        warrantyMonths,
        null);
  }

  private List<Node> fourNodes() {
    return List.of(
        node("adv", Category.ADVANCE, 1, "10", EventType.SIGN, LocalDate.parse("2026-12-10"), 2, null),
        node("arr", Category.ARRIVAL, 2, "30", EventType.ARRIVAL, LocalDate.parse("2027-01-15"), 2, null),
        node("acc", Category.ACCEPTANCE, 3, "55", EventType.ACCEPTANCE, ACCEPT_PLAN, 2, null),
        node("war", Category.WARRANTY, 4, "5", EventType.ACCEPTANCE, ACCEPT_PLAN, 2, 24));
  }

  private static Calculated find(List<Calculated> list, String id) {
    return list.stream().filter(c -> c.node().id().equals(id)).findFirst().orElseThrow();
  }

  private static Warranty findWarranty(List<Warranty> list, String id) {
    return list.stream().filter(w -> w.node().id().equals(id)).findFirst().orElseThrow();
  }

  @Test
  public void ratioAmountsUseContractBaseAndSumToBase() {
    List<Calculated> calc = ForecastCalculator.calculate(contract(null), fourNodes(), List.of());
    assertEquals(n("100000.00"), find(calc, "adv").amount());
    assertEquals(n("300000.00"), find(calc, "arr").amount());
    assertEquals(n("550000.00"), find(calc, "acc").amount());
    assertEquals(n("50000.00"), find(calc, "war").amount());
    BigDecimal sum =
        calc.stream().map(Calculated::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    assertEquals(0, n("1000000.00").compareTo(sum));
  }

  @Test
  public void ordinaryNodesCollectTwoMonthsAfterInvoice() {
    List<Calculated> calc = ForecastCalculator.calculate(contract(null), fourNodes(), List.of());
    assertEquals(LocalDate.parse("2027-02-10"), find(calc, "adv").ruleDue());
    assertEquals(LocalDate.parse("2027-03-15"), find(calc, "arr").ruleDue());
    assertEquals(LocalDate.parse("2027-05-15"), find(calc, "acc").ruleDue());
  }

  @Test
  public void warrantyDueIsAcceptancePlusWarrantyNotInvoiceTerm() {
    List<Calculated> calc = ForecastCalculator.calculate(contract(null), fourNodes(), List.of());
    assertEquals(LocalDate.parse("2029-03-15"), find(calc, "war").ruleDue());
  }

  @Test
  public void accountTermUsesNaturalMonthsAtMonthEnd() {
    Node node =
        new Node(
            "x", CODE, "", Direction.RECEIVE, Category.OTHER, 1, n("100"), n("100"), null,
            null, LocalDate.parse("2026-12-31"), null, 2, null, null, null);
    Contract c = new Contract(CODE, "x", n("100"), null, null, null);
    List<Calculated> calc = ForecastCalculator.calculate(c, List.of(node), List.of());
    assertEquals(LocalDate.parse("2027-02-28"), find(calc, "x").ruleDue());
  }

  @Test
  public void fractionalCentsAreAssignedOnce() {
    Contract c = new Contract(CODE, "x", null, null, null, null);
    Node a = new Node("a", CODE, "", Direction.RECEIVE, Category.OTHER, 1, n("0.05"), n("50"), null, null, null, null, null, null, null, null);
    Node b = new Node("b", CODE, "", Direction.RECEIVE, Category.OTHER, 2, n("0.05"), n("50"), null, null, null, null, null, null, null, null);
    List<Calculated> calc = ForecastCalculator.calculate(c, List.of(a, b), List.of());
    assertEquals(n("0.03"), find(calc, "a").amount());
    assertEquals(n("0.02"), find(calc, "b").amount());
  }

  @Test
  public void fixedAmountOverridesRatio() {
    Node node =
        new Node("f", CODE, "", Direction.RECEIVE, Category.OTHER, 1, n("1000000"), null, n("12345.67"),
            null, null, null, null, null, null, null);
    List<Calculated> calc = ForecastCalculator.calculate(contract(null), List.of(node), List.of());
    assertEquals(n("12345.67"), find(calc, "f").amount());
  }

  @Test(expected = BusinessException.class)
  public void ratioOverHundredIsRejected() {
    Contract c = new Contract(CODE, "x", n("100"), null, null, null);
    Node a = new Node("a", CODE, "", Direction.RECEIVE, Category.OTHER, 1, null, n("60"), null, null, null, null, null, null, null, null);
    Node b = new Node("b", CODE, "", Direction.RECEIVE, Category.OTHER, 2, null, n("50"), null, null, null, null, null, null, null, null);
    ForecastCalculator.calculate(c, List.of(a, b), List.of());
  }

  @Test
  public void invoiceActualAnchorsDueDate() {
    Node node =
        new Node("x", CODE, "", Direction.RECEIVE, Category.ARRIVAL, 1, n("100000"), n("10"), null,
            EventType.ARRIVAL, LocalDate.parse("2027-01-15"), LocalDate.parse("2027-01-20"),
            2, null, null, null);
    List<Calculated> calc = ForecastCalculator.calculate(contract(null), List.of(node), List.of());
    assertEquals(LocalDate.parse("2027-03-20"), find(calc, "x").ruleDue());
  }

  @Test
  public void overrideChangesForecastMonthButKeepsRuleDue() {
    Node node =
        new Node("x", CODE, "", Direction.RECEIVE, Category.ARRIVAL, 1, n("100000"), n("10"), null,
            EventType.ARRIVAL, LocalDate.parse("2027-01-15"), null, 2, null, null,
            LocalDate.parse("2027-06-01"));
    List<Calculated> calc = ForecastCalculator.calculate(contract(null), List.of(node), List.of());
    assertEquals(LocalDate.parse("2027-03-15"), find(calc, "x").ruleDue());
    assertEquals(LocalDate.parse("2027-06-01"), find(calc, "x").due());
  }

  @Test
  public void invoiceDoesNotReduceReceivable() {
    Actual invoice = new Actual("adv", ActualKind.INVOICE, LocalDate.parse("2026-12-10"), n("100000.00"));
    List<Calculated> calc =
        ForecastCalculator.calculate(contract(null), fourNodes(), List.of(invoice));
    assertEquals(n("100000.00"), find(calc, "adv").remaining());
  }

  @Test
  public void receiptReducesRemainingAndStaysInDueMonth() {
    Actual receipt = new Actual("arr", ActualKind.RECEIPT, LocalDate.parse("2027-03-15"), n("50000.00"));
    List<Calculated> calc =
        ForecastCalculator.calculate(contract(null), fourNodes(), List.of(receipt));
    assertEquals(n("250000.00"), find(calc, "arr").remaining());
    assertEquals(n("250000.00"), ForecastCalculator.month(calc, YearMonth.parse("2027-03")).receive());
  }

  @Test
  public void monthlyBucketSplitsInvoiceReceiveAndKeepsNulls() {
    List<Calculated> calc = ForecastCalculator.calculate(contract(null), fourNodes(), List.of());
    assertEquals(n("100000.00"), ForecastCalculator.month(calc, YearMonth.parse("2026-12")).invoice());
    assertEquals(n("100000.00"), ForecastCalculator.month(calc, YearMonth.parse("2027-02")).receive());
    assertEquals(n("50000.00"), ForecastCalculator.month(calc, YearMonth.parse("2029-03")).receive());
    assertNull(ForecastCalculator.month(calc, YearMonth.parse("2028-01")).receive());
  }

  @Test
  public void warrantyStatusFollowsAcceptanceAndDue() {
    // 仅预计验收：即使到期日已过也不判逾期
    Warranty pending =
        findWarranty(
            ForecastCalculator.warranties(
                contract(null), fourNodes(), List.of(), LocalDate.parse("2029-04-01"), 30),
            "war");
    assertEquals(WarrantyStatus.PENDING_ACCEPTANCE, pending.status());

    LocalDate acceptActual = ACCEPT_PLAN;
    assertEquals(
        WarrantyStatus.IN_WARRANTY,
        statusOf(acceptActual, List.of(), LocalDate.parse("2027-06-01")));
    assertEquals(
        WarrantyStatus.DUE_SOON, statusOf(acceptActual, List.of(), LocalDate.parse("2029-03-01")));
    assertEquals(
        WarrantyStatus.DUE_TODAY, statusOf(acceptActual, List.of(), ACCEPT_PLAN.plusYears(2)));
    assertEquals(
        WarrantyStatus.OVERDUE,
        statusOf(acceptActual, List.of(), LocalDate.parse("2029-04-01")));
  }

  @Test
  public void partialReceiptShowsPartialOverdueAndRemaining() {
    Actual receipt = new Actual("war", ActualKind.RECEIPT, LocalDate.parse("2029-04-01"), n("20000.00"));
    Warranty w =
        findWarranty(
            ForecastCalculator.warranties(
                contract(ACCEPT_PLAN), fourNodes(), List.of(receipt), LocalDate.parse("2029-04-02"), 30),
            "war");
    assertEquals(WarrantyStatus.PARTIAL_OVERDUE, w.status());
    assertEquals(n("30000.00"), w.remaining());
  }

  @Test
  public void settledStopsTracking() {
    Actual receipt = new Actual("war", ActualKind.RECEIPT, LocalDate.parse("2028-01-01"), n("50000.00"));
    Warranty w =
        findWarranty(
            ForecastCalculator.warranties(
                contract(ACCEPT_PLAN), fourNodes(), List.of(receipt), LocalDate.parse("2029-04-01"), 30),
            "war");
    assertEquals(WarrantyStatus.SETTLED, w.status());
  }

  @Test
  public void missingAcceptanceIsDataMissingNotZero() {
    Warranty w =
        findWarranty(
            ForecastCalculator.warranties(
                contractWithoutAcceptance(), fourNodes(), List.of(), LocalDate.parse("2029-04-01"), 30),
            "war");
    assertEquals(WarrantyStatus.DATA_MISSING, w.status());
    assertNull(w.ruleDue());
  }

  private WarrantyStatus statusOf(LocalDate acceptActual, List<Actual> actuals, LocalDate today) {
    return findWarranty(
            ForecastCalculator.warranties(contract(acceptActual), fourNodes(), actuals, today, 30),
            "war")
        .status();
  }
}

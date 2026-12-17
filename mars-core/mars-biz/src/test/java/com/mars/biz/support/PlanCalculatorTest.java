package com.mars.biz.support;

import static com.mars.biz.dto.ContractData.*;
import static org.junit.Assert.*;

import com.mars.common.exception.BusinessException;
import java.math.BigDecimal;
import java.time.*;
import java.util.List;
import org.junit.Test;

public class PlanCalculatorTest {
  private static BigDecimal n(String value) {
    return new BigDecimal(value);
  }

  private static final LocalDate BASE = LocalDate.parse("2026-11-23");
  private static final YearMonth NOV = YearMonth.parse("2026-11");
  private final Balance balance =
      new Balance(
          "7600014569",
          "水轮机",
          308,
          n("809999.82"),
          n("809999.82"),
          n("256508.00"),
          n("809999.82"),
          "未开809999.82",
          "未付256508",
          "未收809999.82");

  private Plan plan(Kind k, String share, String due, Actual... actual) {
    return new Plan(k, n(share), LocalDate.parse(due), List.of(actual));
  }

  @Test
  public void blankScheduleKeepsBalance() {
    var row = PlanCalculator.row(new Contract(balance, List.of()), BASE, NOV);
    assertNull(row.figures()[3]);
    assertEquals(n("809999.82"), row.figures()[8]);
  }

  @Test
  public void partialPaymentAndSplitStayInCorrectMonths() {
    var paid = new Actual(LocalDate.parse("2026-11-27"), n("10000.00"));
    var row =
        PlanCalculator.row(
            new Contract(
                balance,
                List.of(
                    plan(Kind.PAY, "60", "2026-11-30", paid), plan(Kind.PAY, "40", "2026-12-10"))),
            BASE,
            NOV);
    assertEquals(n("143904.80"), row.figures()[3]);
    assertEquals(n("102603.20"), row.figures()[6]);
  }

  @Test
  public void actualUsesItsOwnMonthAndIsCountedOnlyOnce() {
    var invoice = new Actual(LocalDate.parse("2026-12-03"), n("10000.00"));
    var c = new Contract(balance, List.of(plan(Kind.INVOICE, "100", "2027-01-09", invoice)));
    var row = PlanCalculator.row(c, BASE, YearMonth.parse("2026-12"));
    assertTrue(row.firstIssued());
    assertFalse(row.secondIssued());
    assertEquals(n("10000.00"), row.figures()[2]);
    assertEquals(n("799999.82"), row.figures()[5]);
    assertEquals(n("0.00"), row.figures()[8]);
    assertEquals(
        n("10000.00"), PlanCalculator.row(c, BASE, YearMonth.parse("2027-01")).figures()[1]);
  }

  @Test
  public void newSnapshotAbsorbsPreviouslyCompletedTranche() {
    var before = LocalDate.parse("2026-11-28");
    var paid = new Actual(before, n("153904.80"));
    var c =
        new Contract(
            balance,
            List.of(plan(Kind.PAY, "60", "2026-11-28", paid), plan(Kind.PAY, "40", "2026-12-20")));
    var next =
        new Balance(
            balance.code(),
            balance.name(),
            308,
            balance.amount(),
            balance.unbilled(),
            n("102603.20"),
            balance.receivable(),
            "",
            "",
            "");
    var carried = PlanCalculator.carry(c, next, BASE, before);
    assertEquals(1, carried.size());
    assertEquals(0, n("100").compareTo(carried.get(0).percent()));
    assertTrue(carried.get(0).actuals().isEmpty());
    assertEquals(
        n("102603.20"), PlanCalculator.row(new Contract(next, carried), before, NOV).figures()[6]);
  }

  @Test
  public void fractionalCentsAreAssignedOnce() {
    var b = new Balance("A", "", 1, n("0.05"), n("0.05"), null, null, "", "", "");
    var r =
        PlanCalculator.row(
            new Contract(
                b,
                List.of(
                    plan(Kind.INVOICE, "50", "2026-11-30"),
                    plan(Kind.INVOICE, "50", "2026-12-01"))),
            BASE,
            NOV);
    assertEquals(n("0.03"), r.figures()[2]);
    assertEquals(n("0.02"), r.figures()[5]);
  }

  @Test(expected = BusinessException.class)
  public void excessCannotBeAllocated() {
    PlanCalculator.calculate(
        balance,
        List.of(plan(Kind.PAY, "70", "2026-11-30"), plan(Kind.PAY, "31", "2026-12-01")),
        BASE);
  }
}

package com.mars.biz.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public final class ContractData {
  private ContractData() {}

  public enum Kind {
    INVOICE,
    PAY,
    RECEIVE
  }

  public record Balance(
      String code,
      String name,
      int sourceRow,
      BigDecimal amount,
      BigDecimal unbilled,
      BigDecimal payable,
      BigDecimal receivable,
      String rawInvoice,
      String rawPay,
      String rawReceipt) {
    public BigDecimal pool(Kind kind) {
      return switch (kind) {
        case INVOICE -> unbilled;
        case PAY -> payable;
        case RECEIVE -> receivable;
      };
    }
  }

  public record Actual(LocalDate date, BigDecimal amount) {}

  public record Plan(Kind kind, BigDecimal percent, LocalDate due, List<Actual> actuals) {}

  public record Batch(long id, String filename, LocalDate asOf) {}

  public record Head(Long batchId, long revision) {}

  public record Contract(Balance balance, List<Plan> plans) {}

  public record Comparison(
      Balance current,
      Balance previous,
      BigDecimal[] pendingBefore,
      BigDecimal[] pendingAfter,
      int absorbedActuals,
      List<String> warnings,
      String conflict) {}

  public record Preview(
      String digest,
      Long existing,
      long revision,
      List<Comparison> contracts,
      List<String> notices) {}

  public record Edit(long batchId, long revision, List<Plan> plans) {}

  public record ContractSaveRequest(
      Long batchId,
      long revision,
      LocalDate asOf,
      String code,
      String name,
      BigDecimal amount,
      BigDecimal unbilled,
      BigDecimal payable,
      BigDecimal receivable) {}

  public record Calculated(Plan plan, BigDecimal amount, BigDecimal remaining) {}

  public record Row(
      Balance balance,
      List<Plan> plans,
      BigDecimal[] figures,
      boolean firstIssued,
      boolean secondIssued) {}

  public record Report(
      Batch batch,
      Long activeId,
      long revision,
      List<Batch> batches,
      String first,
      String second,
      List<Row> rows,
      BigDecimal[] total) {}
}

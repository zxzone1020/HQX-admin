package com.mars.biz.support;

import static org.junit.Assert.*;

import com.mars.common.exception.BusinessException;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.Test;

public class LedgerExcelTest {
  private byte[] sheet(boolean duplicate, boolean uncached) throws Exception {
    try (var wb = new XSSFWorkbook();
        var out = new ByteArrayOutputStream()) {
      var s = wb.createSheet("汇总表");
      var h = s.createRow(0);
      String[] headers = {"供应商单位", "收款情况", "合同号/订单号", "开票情况", "合同\n金额", "付款情况"};
      for (int i = 0; i < headers.length; i++) h.createCell(i).setCellValue(headers[i]);
      for (int r = 1; r <= (duplicate ? 2 : 1); r++) {
        var row = s.createRow(r);
        row.createCell(0).setCellValue("总计");
        row.createCell(1).setCellValue("？");
        row.createCell(2).setCellValue("（LY）000123-水轮机");
        row.createCell(3).setCellValue("未开 20.50 元");
        if (uncached) {
          var cell = row.createCell(4);
          cell.setCellFormula("100+1");
          if (cell.getCTCell().isSetV()) cell.getCTCell().unsetV();
        } else row.createCell(4).setCellValue(101);
        row.createCell(5).setCellValue("已付款");
      }
      wb.write(out);
      return out.toByteArray();
    }
  }

  @Test
  public void recognizesReorderedHeadersAndKeepsUnknownDistinctFromZero() throws Exception {
    var b = LedgerReader.read(sheet(false, false)).rows().get(0);
    assertEquals("000123", b.code());
    assertEquals("水轮机", b.name());
    assertEquals(new BigDecimal("20.50"), b.unbilled());
    assertEquals(new BigDecimal("0.00"), b.payable());
    assertNull(b.receivable());
    assertEquals("？", b.rawReceipt());
  }

  @Test
  public void formulaWithoutCachedResultNeedsReview() throws Exception {
    assertNull(LedgerReader.read(sheet(false, true)).rows().get(0).amount());
  }

  @Test(expected = BusinessException.class)
  public void duplicatedTotalsCannotBeCountedTwice() throws Exception {
    LedgerReader.read(sheet(true, false));
  }
}

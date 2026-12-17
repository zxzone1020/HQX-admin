package com.mars.biz.support;

import static com.mars.biz.dto.ContractData.Report;
import static com.mars.biz.dto.ContractData.Row;

import java.io.*;
import java.math.BigDecimal;
import java.time.YearMonth;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

public final class BimonthExcel {
  private BimonthExcel() {}

  /** 生成报表期间标题（如 2026年11-12月；跨年时显示两个年份）。 */
  public static String period(Report r) {
    YearMonth a = YearMonth.parse(r.first()), b = YearMonth.parse(r.second());
    return a.getYear()
        + "年"
        + a.getMonthValue()
        + "-"
        + (a.getYear() != b.getYear() ? b.getYear() + "年" : "")
        + b.getMonthValue()
        + "月";
  }

  /** 导出双月汇总表 xlsx：单工作表、11 列，金额两位小数，已全部实开的月份字体标绿。 */
  public static byte[] write(Report report) throws IOException {
    try (XSSFWorkbook book = new XSSFWorkbook();
        ByteArrayOutputStream out = new ByteArrayOutputStream()) {
      Sheet s = book.createSheet("双月汇总表");
      s.setDisplayGridlines(false);
      CellStyle normal = style(book, false),
          head = style(book, true),
          cash = book.createCellStyle();
      cash.cloneStyleFrom(normal);
      cash.setDataFormat(book.createDataFormat().getFormat("#,##0.00"));
      CellStyle green = book.createCellStyle();
      green.cloneStyleFrom(cash);
      Font font = book.createFont();
      font.setColor(IndexedColors.GREEN.getIndex());
      green.setFont(font);
      CellStyle total = book.createCellStyle();
      total.cloneStyleFrom(head);
      total.setDataFormat(cash.getDataFormat());
      CellStyle title = book.createCellStyle();
      Font tf = book.createFont();
      tf.setBold(true);
      tf.setFontHeightInPoints((short) 16);
      title.setFont(tf);
      title.setAlignment(HorizontalAlignment.CENTER);
      title.setVerticalAlignment(VerticalAlignment.CENTER);
      var top = s.createRow(0);
      top.setHeightInPoints(36);
      var tc = top.createCell(0);
      tc.setCellStyle(title);
      tc.setCellValue(period(report) + "乐易在执行合同预计开票和付款情况明细");
      s.addMergedRegion(new CellRangeAddress(0, 0, 0, 10));
      int a = YearMonth.parse(report.first()).getMonthValue(),
          b = YearMonth.parse(report.second()).getMonthValue();
      String[] headers = {
        "序号",
        "销售合同名称",
        "合同金额",
        "已开票金额",
        a + "月开票金额（绿色已开）",
        a + "月待付款金额",
        a + "月预计收款金额",
        "预计" + b + "月开票金额",
        b + "月待付款金额",
        b + "月预计收款金额",
        "剩余未开票金额"
      };
      int[] widths = {8, 52, 18, 18, 23, 18, 19, 18, 18, 19, 18};
      var header = s.createRow(1);
      header.setHeightInPoints(34);
      for (int i = 0; i < 11; i++) {
        var cell = header.createCell(i);
        cell.setCellValue(headers[i]);
        cell.setCellStyle(head);
        s.setColumnWidth(i, widths[i] * 256);
      }
      int line = 2;
      for (Row data : report.rows()) {
        var row = s.createRow(line++);
        row.setHeightInPoints(32);
        var seq = row.createCell(0);
        seq.setCellStyle(normal);
        seq.setCellValue(line - 2);
        var name = row.createCell(1);
        name.setCellStyle(normal);
        name.setCellValue(data.balance().code() + " " + data.balance().name());
        for (int j = 0; j < 9; j++)
          amount(
              row,
              j + 2,
              data.figures()[j],
              (j == 2 && data.firstIssued() || j == 5 && data.secondIssued()) ? green : cash);
      }
      var sum = s.createRow(line);
      sum.setHeightInPoints(26);
      sum.createCell(0).setCellStyle(head);
      var label = sum.createCell(1);
      label.setCellStyle(head);
      label.setCellValue("合计汇总金额");
      for (int j = 0; j < 9; j++) amount(sum, j + 2, report.total()[j], total);
      s.createFreezePane(2, 2);
      s.getPrintSetup().setLandscape(true);
      s.setFitToPage(true);
      s.getPrintSetup().setFitWidth((short) 1);
      s.getPrintSetup().setFitHeight((short) 0);
      book.write(out);
      return out.toByteArray();
    }
  }

  private static void amount(
      org.apache.poi.ss.usermodel.Row row, int col, BigDecimal n, CellStyle style) {
    Cell cell = row.createCell(col);
    cell.setCellStyle(style);
    if (n != null) cell.setCellValue(n.doubleValue());
  }

  private static CellStyle style(Workbook book, boolean header) {
    CellStyle s = book.createCellStyle();
    s.setBorderBottom(BorderStyle.THIN);
    s.setBorderTop(BorderStyle.THIN);
    s.setBorderLeft(BorderStyle.THIN);
    s.setBorderRight(BorderStyle.THIN);
    s.setVerticalAlignment(VerticalAlignment.CENTER);
    s.setWrapText(true);
    if (header) {
      Font f = book.createFont();
      f.setBold(true);
      s.setFont(f);
      s.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
      s.setFillPattern(FillPatternType.SOLID_FOREGROUND);
    }
    return s;
  }
}

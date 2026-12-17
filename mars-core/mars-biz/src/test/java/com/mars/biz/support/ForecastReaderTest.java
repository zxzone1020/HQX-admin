package com.mars.biz.support;

import static org.junit.Assert.*;

import com.mars.biz.dto.ForecastData.Category;
import com.mars.biz.dto.ForecastData.ImportedContract;
import com.mars.biz.dto.ForecastData.Node;
import com.mars.biz.dto.ForecastData.Setting;
import com.mars.common.exception.BusinessException;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.Test;

public class ForecastReaderTest {
  private static final Setting SETTING =
      new Setting(new BigDecimal("10"), new BigDecimal("30"), new BigDecimal("55"), new BigDecimal("5"), 2, 24, 30);

  private static final String[] HEADERS = {
    "合同编号*", "合同名称*", "子项目/批次", "合同含税金额(元)*",
    "预付比例", "到货比例", "验收比例", "质保金比例",
    "账期(月)", "质保期(月)", "签订日期", "到货日期", "验收状态", "验收日期"
  };

  private static void cell(Row row, int col, String value) {
    row.createCell(col).setCellValue(value);
  }

  private static void num(Row row, int col, double value) {
    row.createCell(col).setCellValue(value);
  }

  private byte[] standardWorkbook() throws Exception {
    try (XSSFWorkbook book = new XSSFWorkbook();
        ByteArrayOutputStream out = new ByteArrayOutputStream()) {
      Sheet sheet = book.createSheet(ForecastTemplate.DATA_SHEET);
      Row head = sheet.createRow(ForecastTemplate.HEADER_ROW);
      for (int i = 0; i < HEADERS.length; i++) cell(head, i, HEADERS[i]);

      // 合同1：两批子项目，同合同号自动归并总额
      Row r = sheet.createRow(3);
      cell(r, 0, "7300002632");
      cell(r, 1, "白鹤滩电站油质监测机柜");
      cell(r, 2, "A批");
      num(r, 3, 100000);
      num(r, 4, 0.1);
      num(r, 5, 0.3);
      num(r, 6, 0.55);
      num(r, 7, 0.05);
      num(r, 8, 3);
      num(r, 9, 24);
      cell(r, 10, "2026-01-10");
      cell(r, 11, "2026-03-15");
      cell(r, 12, "未验收(预计)");
      cell(r, 13, "2026-06-20");

      r = sheet.createRow(4);
      cell(r, 0, "7300002632");
      cell(r, 1, "白鹤滩电站油质监测机柜");
      cell(r, 2, "B批");
      num(r, 3, 200000);
      num(r, 4, 0);
      num(r, 5, 0.4);
      num(r, 6, 0.5);
      num(r, 7, 0.1);
      num(r, 8, 2);
      num(r, 9, 36);
      cell(r, 12, "已验收(实际)");
      cell(r, 13, "2026-05-01");

      // 合同2：未填比例，回退系统默认比例并产生告警
      r = sheet.createRow(5);
      cell(r, 0, "7400001074");
      cell(r, 1, "苏能白音华在线监测");
      num(r, 3, 120000);
      cell(r, 10, "2026.02.01");

      // 合同3：比例合计不足100% + 无效日期
      r = sheet.createRow(6);
      cell(r, 0, "7600014569");
      cell(r, 1, "水轮机主轴密封");
      num(r, 3, 800000);
      cell(r, 6, "80%");
      cell(r, 7, "5%");
      cell(r, 13, "2026.06.31");

      book.write(out);
      return out.toByteArray();
    }
  }

  private static ImportedContract find(List<ImportedContract> list, String code) {
    return list.stream().filter(c -> c.code().equals(code)).findFirst().orElseThrow();
  }

  @Test
  public void parsesSubprojectsTermsAndAcceptanceStatus() throws Exception {
    ForecastReader.Parsed parsed = ForecastReader.read(standardWorkbook(), SETTING);
    assertEquals(3, parsed.contracts().size());

    ImportedContract c1 = find(parsed.contracts(), "7300002632");
    assertEquals(0, new BigDecimal("300000.00").compareTo(c1.amount()));
    assertEquals(LocalDate.of(2026, 1, 10), c1.sign().planned());
    assertEquals(LocalDate.of(2026, 3, 15), c1.arrival().planned());
    assertEquals(LocalDate.of(2026, 6, 20), c1.acceptance().planned());
    assertEquals(LocalDate.of(2026, 5, 1), c1.acceptance().actual());
    assertEquals(7, c1.nodes().size()); // A批 4 节点 + B批 3 节点

    Node aAdv =
        c1.nodes().stream()
            .filter(n -> "A批".equals(n.subproject()) && n.category() == Category.ADVANCE)
            .findFirst()
            .orElseThrow();
    assertEquals(Integer.valueOf(3), aAdv.termMonths());
    assertEquals(0, new BigDecimal("10").compareTo(aAdv.ratio()));

    Node bWar =
        c1.nodes().stream()
            .filter(n -> "B批".equals(n.subproject()) && n.category() == Category.WARRANTY)
            .findFirst()
            .orElseThrow();
    assertEquals(Integer.valueOf(36), bWar.warrantyMonths());
    assertEquals(0, new BigDecimal("10").compareTo(bWar.ratio()));
  }

  @Test
  public void fallsBackToDefaultRatiosAndWarnsWhenUnderHundred() throws Exception {
    ForecastReader.Parsed parsed = ForecastReader.read(standardWorkbook(), SETTING);
    ImportedContract c2 = find(parsed.contracts(), "7400001074");
    assertEquals(4, c2.nodes().size());
    assertTrue(parsed.warnings().stream().anyMatch(w -> w.contains("7400001074") && w.contains("默认比例")));

    ImportedContract c3 = find(parsed.contracts(), "7600014569");
    assertEquals(2, c3.nodes().size());
    assertNull(c3.acceptance());
    assertTrue(parsed.warnings().stream().anyMatch(w -> w.contains("7600014569") && w.contains("不足 100%")));
  }

  @Test(expected = BusinessException.class)
  public void rejectsNonStandardWorkbook() throws Exception {
    try (XSSFWorkbook book = new XSSFWorkbook();
        ByteArrayOutputStream out = new ByteArrayOutputStream()) {
      Sheet s = book.createSheet("项目统计");
      Row head = s.createRow(1);
      cell(head, 0, "序号");
      cell(head, 1, "项目描述");
      book.write(out);
      ForecastReader.read(out.toByteArray(), SETTING);
    }
  }
}

package com.mars.biz.support;

import static org.junit.Assert.*;

import com.mars.biz.dto.ForecastData.Calculated;
import com.mars.biz.dto.ForecastData.Category;
import com.mars.biz.dto.ForecastData.Contract;
import com.mars.biz.dto.ForecastData.ImportedContract;
import com.mars.biz.dto.ForecastData.Node;
import com.mars.biz.dto.ForecastData.Setting;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.Test;

public class ForecastTemplateTest {
  private static final Setting SETTING =
      new Setting(new BigDecimal("10"), new BigDecimal("30"), new BigDecimal("55"), new BigDecimal("5"), 2, 24, 30);

  @Test
  public void templateWorkbookHasSheetsAndHeaders() throws Exception {
    byte[] bytes = ForecastTemplate.write();
    try (XSSFWorkbook book = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
      var sheet = book.getSheet(ForecastTemplate.DATA_SHEET);
      assertNotNull(sheet);
      assertNotNull(book.getSheet(ForecastTemplate.GUIDE_SHEET));
      assertEquals(2, book.getNumberOfSheets());
      var header = sheet.getRow(ForecastTemplate.HEADER_ROW);
      assertEquals("合同编号*", header.getCell(0).getStringCellValue());
      assertEquals("合同含税金额(元)*", header.getCell(3).getStringCellValue());
      assertEquals("预付比例", header.getCell(4).getStringCellValue());
      assertEquals(8, sheet.getDataValidations().size());
    }
  }

  @Test
  public void templateIsParsableByReader() throws Exception {
    byte[] bytes = ForecastTemplate.write();
    ForecastReader.Parsed parsed = ForecastReader.read(bytes, SETTING);
    assertEquals(2, parsed.contracts().size());
    assertTrue(parsed.warnings().isEmpty());

    ImportedContract c1 = find(parsed.contracts(), "7300000001");
    assertEquals(4, c1.nodes().size());
    assertEquals(LocalDate.of(2027, 1, 10), c1.acceptance().planned());
    assertNull(c1.acceptance().actual());
    Node acceptance1 = c1.nodes().stream().filter(n -> n.category() == Category.ACCEPTANCE).findFirst().orElseThrow();
    assertEquals(0, new BigDecimal("55").compareTo(acceptance1.ratio()));
    Node warranty = c1.nodes().stream().filter(n -> n.category() == Category.WARRANTY).findFirst().orElseThrow();
    assertEquals(0, new BigDecimal("5").compareTo(warranty.ratio()));
    assertEquals(Integer.valueOf(24), warranty.warrantyMonths());

    ImportedContract c2 = find(parsed.contracts(), "7300000002");
    assertEquals(2, c2.nodes().size());
    assertEquals(LocalDate.of(2026, 5, 1), c2.acceptance().actual());
    Node acceptance2 = c2.nodes().stream().filter(n -> n.category() == Category.ACCEPTANCE).findFirst().orElseThrow();
    assertEquals("", acceptance2.subproject());
    assertEquals(0, new BigDecimal("95").compareTo(acceptance2.ratio()));
  }

  @Test
  public void importedNodesWithoutIdsCanBeCalculated() throws Exception {
    ForecastReader.Parsed parsed = ForecastReader.read(ForecastTemplate.write(), SETTING);
    ImportedContract c1 = find(parsed.contracts(), "7300000001");
    Contract contract =
        new Contract(c1.code(), c1.name(), c1.amount(), c1.sign(), c1.arrival(), c1.acceptance());
    List<Calculated> calc = ForecastCalculator.calculate(contract, c1.nodes(), List.of());
    Calculated advance =
        calc.stream().filter(x -> x.node().category() == Category.ADVANCE).findFirst().orElseThrow();
    assertEquals(0, new BigDecimal("100000.00").compareTo(advance.amount()));
    Calculated acceptance =
        calc.stream().filter(x -> x.node().category() == Category.ACCEPTANCE).findFirst().orElseThrow();
    assertEquals(0, new BigDecimal("550000.00").compareTo(acceptance.amount()));
  }

  private static ImportedContract find(List<ImportedContract> list, String code) {
    return list.stream().filter(c -> c.code().equals(code)).findFirst().orElseThrow();
  }
}

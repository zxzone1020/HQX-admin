package com.mars.biz.support;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.sql.Date;
import java.time.LocalDate;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.ConditionalFormattingRule;
import org.apache.poi.ss.usermodel.DataFormat;
import org.apache.poi.ss.usermodel.DataValidation;
import org.apache.poi.ss.usermodel.DataValidationConstraint;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.FontFormatting;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.PatternFormatting;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.SheetConditionalFormatting;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.CellRangeAddressList;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFDataValidationHelper;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/**
 * 生成“合同收付款预测”标准导入模板（一行一合同/子项目，带下拉校验、自动公式与比例合计异常高亮），
 * 与 {@link ForecastReader} 解析规则保持一致。
 */
public final class ForecastTemplate {
  public static final String DATA_SHEET = "合同导入模板";
  public static final String GUIDE_SHEET = "填写说明与选项";
  public static final int HEADER_ROW = 2;
  private static final int FIRST_DATA_ROW = 3;
  private static final int LAST_TEMPLATE_ROW = 102;

  private ForecastTemplate() {}

  private static final String[] HEADERS = {
    "合同编号*",
    "合同名称*",
    "子项目/批次",
    "合同含税金额(元)*",
    "预付比例",
    "到货比例",
    "验收比例",
    "质保金比例",
    "账期(月)",
    "质保期(月)",
    "签订日期",
    "到货日期",
    "验收状态",
    "验收日期",
    "比例合计(自动)",
    "预付金额(自动)",
    "到货金额(自动)",
    "验收金额(自动)",
    "质保金额(自动)",
    "预计质保到期日(自动)"
  };

  private static final int[] WIDTHS = {
    16, 28, 14, 18, 11, 11, 11, 12, 10, 11, 13, 13, 15, 13, 14, 15, 15, 15, 15, 18
  };

  private static final double[] ADVANCE_OPTIONS = {0.0, 0.10, 0.15, 0.20, 0.30, 0.50};
  private static final double[] ARRIVAL_OPTIONS = {0.0, 0.20, 0.30, 0.40, 0.50, 0.60, 0.70, 0.80};
  private static final double[] ACCEPTANCE_OPTIONS = {
    0.0, 0.10, 0.20, 0.25, 0.30, 0.40, 0.50, 0.55, 0.60, 0.90, 0.95, 1.0
  };
  private static final double[] WARRANTY_OPTIONS = {0.0, 0.03, 0.05, 0.10};
  private static final int[] ACCOUNT_MONTH_OPTIONS = {0, 1, 2, 3, 6};
  private static final int[] WARRANTY_MONTH_OPTIONS = {0, 12, 24, 36};
  private static final String[] ACCEPTANCE_STATUS_OPTIONS = {"未验收(预计)", "已验收(实际)"};
  private static final String[] SUBPROJECT_OPTIONS = {
    "整体(不分批)", "第一批", "第二批", "第三批", "子项目A", "子项目B", "子项目C", "1#机组", "2#机组"
  };

  /** 生成“项目统计”导入模板 xlsx（数据表 + 填写说明与选项）。 */
  public static byte[] write() throws IOException {
    try (XSSFWorkbook book = new XSSFWorkbook();
        ByteArrayOutputStream out = new ByteArrayOutputStream()) {
      XSSFSheet sheet = book.createSheet(DATA_SHEET);
      XSSFSheet guide = book.createSheet(GUIDE_SHEET);
      sheet.setDisplayGridlines(true);

      Styles styles = new Styles(book);
      buildGuideSheet(guide, styles);

      // 标题行
      Row top = sheet.createRow(0);
      top.setHeightInPoints(30);
      Cell titleCell = top.createCell(0);
      titleCell.setCellStyle(styles.title);
      titleCell.setCellValue("乐易合同收付款预测 · 标准导入模板");
      sheet.addMergedRegion(new CellRangeAddress(0, 0, 0, HEADERS.length - 1));

      // 填写提示行
      Row tip = sheet.createRow(1);
      tip.setHeightInPoints(22);
      Cell tipCell = tip.createCell(0);
      tipCell.setCellStyle(styles.tip);
      tipCell.setCellValue(
          "填写说明：蓝底为必填基础信息，绿底为下拉选择（支持手填覆盖），灰底为自动核算预览（无需填写）；验收比例默认自动补齐至 100%，比例合计≠100% 将标红提示。");
      sheet.addMergedRegion(new CellRangeAddress(1, 1, 0, HEADERS.length - 1));

      // 表头行
      Row header = sheet.createRow(HEADER_ROW);
      header.setHeightInPoints(26);
      for (int i = 0; i < HEADERS.length; i++) {
        Cell cell = header.createCell(i);
        if (i == 0 || i == 1 || i == 3) cell.setCellStyle(styles.headerRequired);
        else if (i <= 13) cell.setCellStyle(styles.headerDropdown);
        else cell.setCellStyle(styles.headerCalc);
        cell.setCellValue(HEADERS[i]);
        sheet.setColumnWidth(i, WIDTHS[i] * 256);
      }

      // 示例一：标准四节点合同（预付10% + 到货30% + 验收55% + 质保5%）
      writeSampleRow(
          sheet,
          styles,
          FIRST_DATA_ROW,
          "7300000001",
          "示例合同-智慧监测设备",
          "子项目A",
          1000000.00,
          0.10,
          0.30,
          0.05,
          2,
          24,
          LocalDate.of(2026, 6, 1),
          LocalDate.of(2026, 9, 10),
          "未验收(预计)",
          LocalDate.of(2027, 1, 10));

      // 示例二：已验收两节点合同（验收95% + 质保5%，启动质保到期提醒）
      writeSampleRow(
          sheet,
          styles,
          FIRST_DATA_ROW + 1,
          "7300000002",
          "示例合同-泵组测温",
          "整体(不分批)",
          200000.00,
          0.0,
          0.0,
          0.05,
          2,
          24,
          LocalDate.of(2026, 3, 1),
          null,
          "已验收(实际)",
          LocalDate.of(2026, 5, 1));

      // 预置 98 行空白模板行（带格式与自动计算公式）
      for (int r = FIRST_DATA_ROW + 2; r <= LAST_TEMPLATE_ROW; r++) {
        writeBlankTemplateRow(sheet, styles, r);
      }

      // 下拉数据校验
      addDropdownValidations(sheet);

      // 比例合计 != 100% 红色高亮条件格式
      addRatioWarningFormatting(sheet);

      // 冻结前 2 列与前 3 行
      sheet.createFreezePane(2, 3);

      // 计算并缓存公式结果，便于直接预览和读取
      FormulaEvaluator evaluator = book.getCreationHelper().createFormulaEvaluator();
      evaluator.evaluateAll();

      book.write(out);
      return out.toByteArray();
    }
  }

  private static void writeSampleRow(
      Sheet sheet,
      Styles styles,
      int rowIndex,
      String code,
      String name,
      String subproject,
      double amount,
      double advanceRatio,
      double arrivalRatio,
      double warrantyRatio,
      int accountMonths,
      int warrantyMonths,
      LocalDate signDate,
      LocalDate arrivalDate,
      String acceptanceStatus,
      LocalDate acceptanceDate) {
    Row row = sheet.createRow(rowIndex);
    row.setHeightInPoints(22);
    int excelRow = rowIndex + 1;

    setString(row, 0, code, styles.text);
    setString(row, 1, name, styles.text);
    setString(row, 2, subproject, styles.text);
    setNumber(row, 3, amount, styles.money);
    setNumber(row, 4, advanceRatio, styles.percent);
    setNumber(row, 5, arrivalRatio, styles.percent);
    setFormula(row, 6, "IF(D" + excelRow + "=\"\",\"\",MAX(0,1-E" + excelRow + "-F" + excelRow + "-H" + excelRow + "))", styles.percent);
    setNumber(row, 7, warrantyRatio, styles.percent);
    setNumber(row, 8, accountMonths, styles.integer);
    setNumber(row, 9, warrantyMonths, styles.integer);
    setDate(row, 10, signDate, styles.date);
    setDate(row, 11, arrivalDate, styles.date);
    setString(row, 12, acceptanceStatus, styles.center);
    setDate(row, 13, acceptanceDate, styles.date);
    applyPreviewFormulas(row, excelRow, styles);
  }

  private static void writeBlankTemplateRow(Sheet sheet, Styles styles, int rowIndex) {
    Row row = sheet.createRow(rowIndex);
    row.setHeightInPoints(21);
    int excelRow = rowIndex + 1;

    createEmpty(row, 0, styles.text);
    createEmpty(row, 1, styles.text);
    createEmpty(row, 2, styles.text);
    createEmpty(row, 3, styles.money);
    createEmpty(row, 4, styles.percent);
    createEmpty(row, 5, styles.percent);
    setFormula(row, 6, "IF(D" + excelRow + "=\"\",\"\",MAX(0,1-E" + excelRow + "-F" + excelRow + "-H" + excelRow + "))", styles.percent);
    createEmpty(row, 7, styles.percent);
    createEmpty(row, 8, styles.integer);
    createEmpty(row, 9, styles.integer);
    createEmpty(row, 10, styles.date);
    createEmpty(row, 11, styles.date);
    createEmpty(row, 12, styles.center);
    createEmpty(row, 13, styles.date);
    applyPreviewFormulas(row, excelRow, styles);
  }

  private static void applyPreviewFormulas(Row row, int excelRow, Styles styles) {
    setFormula(row, 14, "IF(D" + excelRow + "=\"\",\"\",SUM(E" + excelRow + ":H" + excelRow + "))", styles.calcPercent);
    setFormula(row, 15, "IF(OR(D" + excelRow + "=\"\",E" + excelRow + "=\"\"),\"\",ROUND(D" + excelRow + "*E" + excelRow + ",2))", styles.calcMoney);
    setFormula(row, 16, "IF(OR(D" + excelRow + "=\"\",F" + excelRow + "=\"\"),\"\",ROUND(D" + excelRow + "*F" + excelRow + ",2))", styles.calcMoney);
    setFormula(row, 17, "IF(OR(D" + excelRow + "=\"\",G" + excelRow + "=\"\"),\"\",ROUND(D" + excelRow + "*G" + excelRow + ",2))", styles.calcMoney);
    setFormula(row, 18, "IF(OR(D" + excelRow + "=\"\",H" + excelRow + "=\"\"),\"\",ROUND(D" + excelRow + "*H" + excelRow + ",2))", styles.calcMoney);
    setFormula(row, 19, "IF(OR(N" + excelRow + "=\"\",J" + excelRow + "=\"\",J" + excelRow + "=0),\"\",EDATE(N" + excelRow + ",J" + excelRow + "))", styles.calcDate);
  }

  private static void addDropdownValidations(XSSFSheet sheet) {
    XSSFDataValidationHelper helper = new XSSFDataValidationHelper(sheet);
    addListValidation(helper, sheet, 2, "'" + GUIDE_SHEET + "'!$I$2:$I$" + (1 + SUBPROJECT_OPTIONS.length), -1, "可下拉选择常用批次/子项目，也支持直接手填任意名称；留空或选「整体(不分批)」代表整份合同。");
    addListValidation(helper, sheet, 4, "'" + GUIDE_SHEET + "'!$B$2:$B$" + (1 + ADVANCE_OPTIONS.length), DataValidation.ErrorStyle.WARNING, "可从下拉选择常用预付比例，也可手填其他百分比（如 25%）。");
    addListValidation(helper, sheet, 5, "'" + GUIDE_SHEET + "'!$C$2:$C$" + (1 + ARRIVAL_OPTIONS.length), DataValidation.ErrorStyle.WARNING, "可从下拉选择常用到货比例，也可手填其他百分比。");
    addListValidation(helper, sheet, 6, "'" + GUIDE_SHEET + "'!$D$2:$D$" + (1 + ACCEPTANCE_OPTIONS.length), DataValidation.ErrorStyle.WARNING, "默认自动补齐至 100%，也可下拉选择或手填覆盖。");
    addListValidation(helper, sheet, 7, "'" + GUIDE_SHEET + "'!$E$2:$E$" + (1 + WARRANTY_OPTIONS.length), DataValidation.ErrorStyle.WARNING, "可从下拉选择常用质保金比例（默认 5%），也可手填覆盖。");
    addListValidation(helper, sheet, 8, "'" + GUIDE_SHEET + "'!$F$2:$F$" + (1 + ACCOUNT_MONTH_OPTIONS.length), DataValidation.ErrorStyle.WARNING, "可下拉选择常用账期（月，默认 2），也可手填整数月。");
    addListValidation(helper, sheet, 9, "'" + GUIDE_SHEET + "'!$G$2:$G$" + (1 + WARRANTY_MONTH_OPTIONS.length), DataValidation.ErrorStyle.WARNING, "可下拉选择常用质保期（月，默认 24），也可手填整数月。");
    addListValidation(helper, sheet, 12, "'" + GUIDE_SHEET + "'!$H$2:$H$" + (1 + ACCEPTANCE_STATUS_OPTIONS.length), DataValidation.ErrorStyle.STOP, "请选择「未验收(预计)」或「已验收(实际)」。");
  }

  private static void addListValidation(
      XSSFDataValidationHelper helper,
      XSSFSheet sheet,
      int col,
      String formula,
      int errorStyle,
      String prompt) {
    DataValidationConstraint constraint = helper.createFormulaListConstraint(formula);
    CellRangeAddressList range = new CellRangeAddressList(FIRST_DATA_ROW, LAST_TEMPLATE_ROW, col, col);
    DataValidation validation = helper.createValidation(constraint, range);
    validation.setSuppressDropDownArrow(true);
    if (errorStyle < 0) {
      validation.setShowErrorBox(false);
    } else {
      validation.setShowErrorBox(true);
      validation.setErrorStyle(errorStyle);
      validation.createErrorBox("填写提示", prompt);
    }
    sheet.addValidationData(validation);
  }

  private static void addRatioWarningFormatting(XSSFSheet sheet) {
    SheetConditionalFormatting scf = sheet.getSheetConditionalFormatting();
    ConditionalFormattingRule rule =
        scf.createConditionalFormattingRule("AND($D4<>\"\",ABS($O4-1)>0.0001)");
    PatternFormatting fill = rule.createPatternFormatting();
    fill.setFillBackgroundColor(IndexedColors.ROSE.getIndex());
    fill.setFillPattern(PatternFormatting.SOLID_FOREGROUND);
    FontFormatting font = rule.createFontFormatting();
    font.setFontColorIndex(IndexedColors.DARK_RED.getIndex());
    font.setFontStyle(false, true);
    scf.addConditionalFormatting(
        new CellRangeAddress[] {new CellRangeAddress(FIRST_DATA_ROW, LAST_TEMPLATE_ROW, 14, 14)},
        rule);
  }

  private static void buildGuideSheet(XSSFSheet guide, Styles styles) {
    String[] optionHeaders = {
      "说明项", "预付比例", "到货比例", "验收比例", "质保金比例", "账期(月)", "质保期(月)", "验收状态", "子项目/批次"
    };
    Row head = guide.createRow(0);
    head.setHeightInPoints(24);
    for (int i = 0; i < optionHeaders.length; i++) {
      Cell c = head.createCell(i);
      c.setCellStyle(styles.headerRequired);
      c.setCellValue(optionHeaders[i]);
      guide.setColumnWidth(i, (i == 0 ? 48 : 14) * 256);
    }

    String[] notes = {
      "1. 一行代表一份合同（或一个子项目/批次）；同合同分批交付可填相同合同编号+不同批次名。",
      "2. 必填项：合同编号、合同名称、合同含税金额(元)。",
      "3. 各节点比例可直接下拉选择，也支持手填其他百分比；填 0% 则不生成该节点。",
      "4. 验收比例默认带公式自动补齐至 100%，若需自定义可直接下拉或手填覆盖。",
      "5. 账期(月)默认 2 个月，质保期(月)默认 24 个月，留空时自动取系统默认配置。",
      "6. 验收状态选「已验收(实际)」时，系统将按验收日期+质保期自动启动质保金到期提醒。",
      "7. 灰色列（比例合计、各节点金额、预计质保到期日）为公式自动计算，导入时无需填写。",
      "8. 导入前可删除第 4~5 行示例数据，直接从第 4 行开始填写正式合同数据。"
    };

    int maxRows =
        Math.max(
            notes.length,
            Math.max(
                Math.max(ACCEPTANCE_OPTIONS.length, ARRIVAL_OPTIONS.length),
                SUBPROJECT_OPTIONS.length));
    for (int i = 0; i < maxRows; i++) {
      Row row = guide.createRow(i + 1);
      row.setHeightInPoints(20);
      if (i < notes.length) setString(row, 0, notes[i], styles.text);
      if (i < ADVANCE_OPTIONS.length) setNumber(row, 1, ADVANCE_OPTIONS[i], styles.percent);
      if (i < ARRIVAL_OPTIONS.length) setNumber(row, 2, ARRIVAL_OPTIONS[i], styles.percent);
      if (i < ACCEPTANCE_OPTIONS.length) setNumber(row, 3, ACCEPTANCE_OPTIONS[i], styles.percent);
      if (i < WARRANTY_OPTIONS.length) setNumber(row, 4, WARRANTY_OPTIONS[i], styles.percent);
      if (i < ACCOUNT_MONTH_OPTIONS.length) setNumber(row, 5, ACCOUNT_MONTH_OPTIONS[i], styles.integer);
      if (i < WARRANTY_MONTH_OPTIONS.length) setNumber(row, 6, WARRANTY_MONTH_OPTIONS[i], styles.integer);
      if (i < ACCEPTANCE_STATUS_OPTIONS.length) setString(row, 7, ACCEPTANCE_STATUS_OPTIONS[i], styles.center);
      if (i < SUBPROJECT_OPTIONS.length) setString(row, 8, SUBPROJECT_OPTIONS[i], styles.text);
    }
    guide.createFreezePane(0, 1);
  }

  private static void createEmpty(Row row, int col, CellStyle style) {
    Cell cell = row.createCell(col);
    cell.setCellStyle(style);
  }

  private static void setString(Row row, int col, String value, CellStyle style) {
    Cell cell = row.createCell(col);
    cell.setCellStyle(style);
    if (value != null && !value.isEmpty()) cell.setCellValue(value);
  }

  private static void setNumber(Row row, int col, double value, CellStyle style) {
    Cell cell = row.createCell(col);
    cell.setCellStyle(style);
    cell.setCellValue(value);
  }

  private static void setDate(Row row, int col, LocalDate value, CellStyle style) {
    Cell cell = row.createCell(col);
    cell.setCellStyle(style);
    if (value != null) cell.setCellValue(Date.valueOf(value));
  }

  private static void setFormula(Row row, int col, String formula, CellStyle style) {
    Cell cell = row.createCell(col);
    cell.setCellStyle(style);
    cell.setCellFormula(formula);
  }

  private static final class Styles {
    final XSSFCellStyle title;
    final XSSFCellStyle tip;
    final XSSFCellStyle headerRequired;
    final XSSFCellStyle headerDropdown;
    final XSSFCellStyle headerCalc;
    final XSSFCellStyle text;
    final XSSFCellStyle center;
    final XSSFCellStyle money;
    final XSSFCellStyle percent;
    final XSSFCellStyle integer;
    final XSSFCellStyle date;
    final XSSFCellStyle calcPercent;
    final XSSFCellStyle calcMoney;
    final XSSFCellStyle calcDate;

    Styles(XSSFWorkbook book) {
      DataFormat df = book.createDataFormat();
      short moneyFmt = df.getFormat("#,##0.00");
      short pctFmt = df.getFormat("0%");
      short intFmt = df.getFormat("0");
      short dateFmt = df.getFormat("yyyy-mm-dd");

      title = book.createCellStyle();
      title.setAlignment(HorizontalAlignment.LEFT);
      title.setVerticalAlignment(VerticalAlignment.CENTER);
      XSSFFont tf = book.createFont();
      tf.setBold(true);
      tf.setFontHeightInPoints((short) 14);
      tf.setColor(new XSSFColor(new byte[] {(byte) 15, (byte) 23, (byte) 42}, null));
      title.setFont(tf);

      tip = book.createCellStyle();
      tip.setAlignment(HorizontalAlignment.LEFT);
      tip.setVerticalAlignment(VerticalAlignment.CENTER);
      tip.setFillForegroundColor(new XSSFColor(new byte[] {(byte) 248, (byte) 250, (byte) 252}, null));
      tip.setFillPattern(FillPatternType.SOLID_FOREGROUND);
      XSSFFont tipFont = book.createFont();
      tipFont.setFontHeightInPoints((short) 9);
      tipFont.setColor(new XSSFColor(new byte[] {(byte) 71, (byte) 85, (byte) 105}, null));
      tip.setFont(tipFont);

      headerRequired = headerStyle(book, new byte[] {(byte) 219, (byte) 234, (byte) 254}, new byte[] {(byte) 30, (byte) 64, (byte) 175});
      headerDropdown = headerStyle(book, new byte[] {(byte) 220, (byte) 252, (byte) 231}, new byte[] {(byte) 22, (byte) 101, (byte) 52});
      headerCalc = headerStyle(book, new byte[] {(byte) 241, (byte) 245, (byte) 249}, new byte[] {(byte) 71, (byte) 85, (byte) 105});

      text = bodyStyle(book, HorizontalAlignment.LEFT, null, null);
      center = bodyStyle(book, HorizontalAlignment.CENTER, null, null);
      money = bodyStyle(book, HorizontalAlignment.RIGHT, moneyFmt, null);
      percent = bodyStyle(book, HorizontalAlignment.CENTER, pctFmt, null);
      integer = bodyStyle(book, HorizontalAlignment.CENTER, intFmt, null);
      date = bodyStyle(book, HorizontalAlignment.CENTER, dateFmt, null);

      byte[] calcBg = new byte[] {(byte) 248, (byte) 250, (byte) 252};
      calcPercent = bodyStyle(book, HorizontalAlignment.CENTER, pctFmt, calcBg);
      calcMoney = bodyStyle(book, HorizontalAlignment.RIGHT, moneyFmt, calcBg);
      calcDate = bodyStyle(book, HorizontalAlignment.CENTER, dateFmt, calcBg);
    }

    private static XSSFCellStyle headerStyle(XSSFWorkbook book, byte[] bg, byte[] fg) {
      XSSFCellStyle s = book.createCellStyle();
      s.setAlignment(HorizontalAlignment.CENTER);
      s.setVerticalAlignment(VerticalAlignment.CENTER);
      s.setBorderTop(BorderStyle.THIN);
      s.setBorderBottom(BorderStyle.THIN);
      s.setBorderLeft(BorderStyle.THIN);
      s.setBorderRight(BorderStyle.THIN);
      s.setFillForegroundColor(new XSSFColor(bg, null));
      s.setFillPattern(FillPatternType.SOLID_FOREGROUND);
      XSSFFont f = book.createFont();
      f.setBold(true);
      f.setFontHeightInPoints((short) 10);
      f.setColor(new XSSFColor(fg, null));
      s.setFont(f);
      return s;
    }

    private static XSSFCellStyle bodyStyle(
        XSSFWorkbook book, HorizontalAlignment align, Short format, byte[] bg) {
      XSSFCellStyle s = book.createCellStyle();
      s.setAlignment(align);
      s.setVerticalAlignment(VerticalAlignment.CENTER);
      s.setBorderTop(BorderStyle.THIN);
      s.setBorderBottom(BorderStyle.THIN);
      s.setBorderLeft(BorderStyle.THIN);
      s.setBorderRight(BorderStyle.THIN);
      if (format != null) s.setDataFormat(format);
      if (bg != null) {
        s.setFillForegroundColor(new XSSFColor(bg, null));
        s.setFillPattern(FillPatternType.SOLID_FOREGROUND);
      }
      Font f = book.createFont();
      f.setFontHeightInPoints((short) 10);
      s.setFont(f);
      return s;
    }
  }
}

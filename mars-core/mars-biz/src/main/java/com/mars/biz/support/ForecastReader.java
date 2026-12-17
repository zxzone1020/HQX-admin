package com.mars.biz.support;

import static com.mars.biz.dto.ForecastData.*;

import com.mars.common.exception.BusinessException;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.CellValue;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/**
 * 解析“合同收付款预测”标准导入模板（一行一合同或一子项目，按节点比例与周期生成收款节点）。
 */
public final class ForecastReader {
  private static final Pattern DATE = Pattern.compile("(\\d{4})[./-](\\d{1,2})[./-](\\d{1,2})");

  private ForecastReader() {}

  public record Parsed(List<ImportedContract> contracts, List<String> warnings) {}

  /** 解析“项目统计”工作簿，生成合同、事件与销售侧收款节点；坏值/无效日期留空并加入告警。 */
  public static Parsed read(byte[] content, Setting settings) {
    List<String> warnings = new ArrayList<>();
    try (Workbook book = new XSSFWorkbook(new ByteArrayInputStream(content))) {
      StandardSheet standard = detectStandardSheet(book);
      if (standard == null) {
        throw new BusinessException("未识别到标准导入模板表头，请点击「下载模板」使用最新标准模板");
      }
      return readStandard(book, standard.sheet(), standard.headerRow(), settings, warnings);
    } catch (BusinessException e) {
      throw e;
    } catch (Exception e) {
      throw new BusinessException("无法读取导入 Excel，请在 Excel 中保存为 .xlsx 后重试");
    }
  }

  private record StandardSheet(Sheet sheet, int headerRow) {}

  private static StandardSheet detectStandardSheet(Workbook book) {
    Sheet named = book.getSheet(ForecastTemplate.DATA_SHEET);
    if (named != null) {
      int hr = findStandardHeaderRow(named);
      if (hr >= 0) return new StandardSheet(named, hr);
    }
    if (book.getNumberOfSheets() > 0) {
      Sheet first = book.getSheetAt(0);
      int hr = findStandardHeaderRow(first);
      if (hr >= 0) return new StandardSheet(first, hr);
    }
    return null;
  }

  private static int findStandardHeaderRow(Sheet sheet) {
    int maxScan = Math.min(5, sheet.getLastRowNum());
    for (int r = 0; r <= maxScan; r++) {
      Row row = sheet.getRow(r);
      if (row == null) continue;
      boolean hasCode = false;
      boolean hasRatio = false;
      for (int c = 0; c < row.getLastCellNum(); c++) {
        String h = normalizeHeader(text(row.getCell(c)));
        if (h.equals("合同编号")) hasCode = true;
        if (h.contains("预付比例") || h.contains("到货比例") || h.contains("验收比例") || h.contains("质保金比例"))
          hasRatio = true;
      }
      if (hasCode && hasRatio) return r;
    }
    return -1;
  }

  private static String normalizeHeader(String raw) {
    return raw == null ? "" : raw.replace("*", "").replace("＊", "").replace(" ", "").trim();
  }

  private static String normalizeSubproject(String raw) {
    if (raw == null) return "";
    String v = raw.trim();
    if (v.isEmpty() || v.equals("整体(不分批)") || v.equals("整体（不分批）") || v.equals("整体") || v.equals("不分批")) {
      return "";
    }
    return v;
  }

  private static Parsed readStandard(
      Workbook book, Sheet sheet, int headerRowIdx, Setting settings, List<String> warnings) {
    Row headerRow = sheet.getRow(headerRowIdx);
    Map<String, Integer> cols = new HashMap<>();
    for (int c = 0; c < headerRow.getLastCellNum(); c++) {
      String h = normalizeHeader(text(headerRow.getCell(c)));
      if (h.equals("合同编号")) cols.put("code", c);
      else if (h.equals("合同名称")) cols.put("name", c);
      else if (h.contains("子项目") || h.contains("批次")) cols.put("subproject", c);
      else if (h.contains("合同含税金额") || h.contains("合同金额")) cols.put("amount", c);
      else if (h.contains("预付比例")) cols.put("advance", c);
      else if (h.contains("到货比例")) cols.put("arrival", c);
      else if (h.contains("验收比例")) cols.put("acceptance", c);
      else if (h.contains("质保金比例") || h.contains("质保比例")) cols.put("warranty", c);
      else if (h.startsWith("账期")) cols.put("accountMonths", c);
      else if (h.startsWith("质保期")) cols.put("warrantyMonths", c);
      else if (h.contains("签订日期") || h.contains("签订时间")) cols.put("signDate", c);
      else if (h.contains("到货日期") || h.contains("到货时间")) cols.put("arrivalDate", c);
      else if (h.contains("验收状态")) cols.put("acceptanceStatus", c);
      else if (h.contains("验收日期") || h.contains("验收时间")) cols.put("acceptanceDate", c);
    }
    if (!cols.containsKey("code") || !cols.containsKey("amount")) {
      throw new BusinessException("标准模板缺少必填列：合同编号 或 合同含税金额");
    }

    FormulaEvaluator evaluator = book.getCreationHelper().createFormulaEvaluator();
    Map<String, StandardBuilder> builders = new LinkedHashMap<>();
    Map<String, Integer> seq = new LinkedHashMap<>();

    for (int r = headerRowIdx + 1; r <= sheet.getLastRowNum(); r++) {
      Row row = sheet.getRow(r);
      if (row == null) continue;
      String code = text(cellAt(row, cols.get("code"))).trim();
      String name = text(cellAt(row, cols.get("name"))).trim();
      BigDecimal amount = money(cellAt(row, cols.get("amount")));
      if (code.isEmpty() && name.isEmpty() && amount == null) continue;

      int excelRow = r + 1;
      if (code.isEmpty()) {
        warnings.add("第 " + excelRow + " 行缺少合同编号，已跳过");
        continue;
      }
      if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
        warnings.add("第 " + excelRow + " 行（" + code + "）合同金额无效，已跳过");
        continue;
      }

      String subproject = normalizeSubproject(text(cellAt(row, cols.get("subproject"))));
      BigDecimal adv = ratioPercent(cellAt(row, cols.get("advance")), evaluator);
      BigDecimal arr = ratioPercent(cellAt(row, cols.get("arrival")), evaluator);
      BigDecimal acc = ratioPercent(cellAt(row, cols.get("acceptance")), evaluator);
      BigDecimal war = ratioPercent(cellAt(row, cols.get("warranty")), evaluator);

      boolean allEmpty =
          isZeroOrNull(adv) && isZeroOrNull(arr) && isZeroOrNull(acc) && isZeroOrNull(war);
      if (allEmpty) {
        adv = settings.prepayRatio();
        arr = settings.arrivalRatio();
        acc = settings.acceptanceRatio();
        war = settings.warrantyRatio();
        warnings.add("第 " + excelRow + " 行（" + code + "）未填写节点比例，已按系统默认比例生成");
      }

      BigDecimal totalRatio =
          zeroIfNull(adv).add(zeroIfNull(arr)).add(zeroIfNull(acc)).add(zeroIfNull(war));
      if (totalRatio.compareTo(new BigDecimal("100")) > 0) {
        throw new BusinessException(
            "第 " + excelRow + " 行（" + code + "）节点比例合计为 " + totalRatio.stripTrailingZeros().toPlainString() + "%，超过 100%");
      }
      if (totalRatio.compareTo(new BigDecimal("100")) < 0) {
        warnings.add(
            "第 " + excelRow + " 行（" + code + "）节点比例合计为 " + totalRatio.stripTrailingZeros().toPlainString() + "%，不足 100%，请核对");
      }

      Integer accountMonths = months(cellAt(row, cols.get("accountMonths")), settings.accountMonths());
      Integer warrantyMonths = months(cellAt(row, cols.get("warrantyMonths")), settings.warrantyMonths());

      LocalDate signDate = cellDate(cellAt(row, cols.get("signDate")));
      LocalDate arrivalDate = cellDate(cellAt(row, cols.get("arrivalDate")));
      LocalDate acceptanceDate = cellDate(cellAt(row, cols.get("acceptanceDate")));
      String acceptanceStatus = text(cellAt(row, cols.get("acceptanceStatus")));
      boolean accepted = acceptanceStatus.contains("已验收");

      StandardBuilder builder = builders.computeIfAbsent(code, StandardBuilder::new);
      if (builder.name.isEmpty() && !name.isEmpty()) builder.name = name;
      builder.amount = builder.amount == null ? amount : builder.amount.add(amount);
      builder.mergeSign(signDate);
      builder.mergeArrival(arrivalDate);
      builder.mergeAcceptance(acceptanceDate, accepted);

      addStandardNode(builder, subproject, amount, Category.ADVANCE, adv, accountMonths, null, seq);
      addStandardNode(builder, subproject, amount, Category.ARRIVAL, arr, accountMonths, null, seq);
      addStandardNode(builder, subproject, amount, Category.ACCEPTANCE, acc, accountMonths, null, seq);
      addStandardNode(builder, subproject, amount, Category.WARRANTY, war, null, warrantyMonths, seq);
    }

    List<ImportedContract> contracts = new ArrayList<>();
    for (StandardBuilder builder : builders.values()) contracts.add(builder.build());
    if (contracts.isEmpty()) {
      throw new BusinessException("未识别到有效合同行，请至少填写一条含合同编号和合同金额的数据");
    }
    return new Parsed(contracts, warnings);
  }

  private static void addStandardNode(
      StandardBuilder parent,
      String subproject,
      BigDecimal base,
      Category category,
      BigDecimal ratio,
      Integer termMonths,
      Integer warrantyMonths,
      Map<String, Integer> seq) {
    if (isZeroOrNull(ratio)) return;
    String group = subproject == null ? "" : subproject;
    int order = seq.merge(parent.code + "|" + group, 1, Integer::sum);
    EventType eventType =
        switch (category) {
          case ADVANCE -> EventType.SIGN;
          case ARRIVAL -> EventType.ARRIVAL;
          case ACCEPTANCE, WARRANTY -> EventType.ACCEPTANCE;
          default -> null;
        };
    parent.nodes.add(
        new Node(
            null,
            parent.code,
            group,
            Direction.RECEIVE,
            category,
            order,
            base,
            ratio,
            null,
            eventType,
            null,
            null,
            termMonths,
            null,
            warrantyMonths,
            null));
  }

  private static Cell cellAt(Row row, Integer col) {
    return col == null ? null : row.getCell(col);
  }

  private static boolean isZeroOrNull(BigDecimal value) {
    return value == null || value.compareTo(BigDecimal.ZERO) <= 0;
  }

  private static BigDecimal zeroIfNull(BigDecimal value) {
    return value == null ? BigDecimal.ZERO : value;
  }

  private static BigDecimal ratioPercent(Cell cell, FormulaEvaluator evaluator) {
    if (cell == null) return null;
    try {
      if (cell.getCellType() == CellType.FORMULA) {
        CellValue val = evaluator.evaluate(cell);
        if (val == null || val.getCellType() == CellType.BLANK) return null;
        if (val.getCellType() == CellType.NUMERIC) {
          return normalizeRatioNumber(val.getNumberValue(), cell);
        }
        if (val.getCellType() == CellType.STRING) {
          return parseRatioString(val.getStringValue());
        }
        return null;
      }
      if (cell.getCellType() == CellType.NUMERIC) {
        return normalizeRatioNumber(cell.getNumericCellValue(), cell);
      }
      if (cell.getCellType() == CellType.STRING) {
        return parseRatioString(cell.getStringCellValue());
      }
      return null;
    } catch (RuntimeException e) {
      return null;
    }
  }

  private static BigDecimal normalizeRatioNumber(double raw, Cell cell) {
    if (raw == 0.0) return BigDecimal.ZERO;
    String fmt = cell.getCellStyle() == null ? "" : cell.getCellStyle().getDataFormatString();
    boolean isPctFormat = fmt != null && fmt.contains("%");
    BigDecimal num = BigDecimal.valueOf(raw);
    if (isPctFormat || (raw > 0 && raw < 1)) {
      num = num.multiply(new BigDecimal("100"));
    }
    return num.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros();
  }

  private static BigDecimal parseRatioString(String raw) {
    if (raw == null) return null;
    String s = raw.trim().replace("%", "").replace("％", "");
    if (s.isEmpty()) return null;
    BigDecimal num = new BigDecimal(s);
    if (num.compareTo(BigDecimal.ZERO) > 0 && num.compareTo(BigDecimal.ONE) < 0) {
      num = num.multiply(new BigDecimal("100"));
    }
    return num.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros();
  }

  private static Integer months(Cell cell, int fallback) {
    if (cell == null) return fallback;
    try {
      if (cell.getCellType() == CellType.NUMERIC) {
        int v = (int) Math.round(cell.getNumericCellValue());
        return Math.max(v, 0);
      }
      String s = text(cell).replace("个月", "").replace("月", "").trim();
      if (s.isEmpty()) return fallback;
      return Math.max(Integer.parseInt(s), 0);
    } catch (RuntimeException e) {
      return fallback;
    }
  }

  private static LocalDate cellDate(Cell cell) {
    if (cell == null) return null;
    if (cell.getCellType() == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
      return cell.getDateCellValue().toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
    }
    return date(text(cell));
  }

  private static final class StandardBuilder {
    final String code;
    String name = "";
    BigDecimal amount;
    LocalDate sign;
    LocalDate arrival;
    LocalDate acceptancePlanned;
    LocalDate acceptanceActual;
    final List<Node> nodes = new ArrayList<>();

    StandardBuilder(String code) {
      this.code = code;
    }

    void mergeSign(LocalDate d) {
      if (d != null && (sign == null || d.isBefore(sign))) sign = d;
    }

    void mergeArrival(LocalDate d) {
      if (d != null && (arrival == null || d.isBefore(arrival))) arrival = d;
    }

    void mergeAcceptance(LocalDate d, boolean actual) {
      if (d == null) return;
      if (actual) {
        if (acceptanceActual == null || d.isBefore(acceptanceActual)) acceptanceActual = d;
      } else {
        if (acceptancePlanned == null || d.isBefore(acceptancePlanned)) acceptancePlanned = d;
      }
    }

    ImportedContract build() {
      Event signEvent = sign == null ? null : new Event(EventType.SIGN, sign, null);
      Event arrivalEvent = arrival == null ? null : new Event(EventType.ARRIVAL, arrival, null);
      Event acceptanceEvent =
          (acceptancePlanned == null && acceptanceActual == null)
              ? null
              : new Event(EventType.ACCEPTANCE, acceptancePlanned, acceptanceActual);
      return new ImportedContract(code, name, amount, signEvent, arrivalEvent, acceptanceEvent, nodes);
    }
  }

  private static LocalDate date(String value) {
    if (value == null) return null;
    String v = value.trim();
    if (v.isEmpty() || v.equals("-") || v.equals("—") || v.contains("已收") || v.contains("未收"))
      return null;
    Matcher m = DATE.matcher(v);
    if (!m.find()) return null;
    try {
      return LocalDate.of(
          Integer.parseInt(m.group(1)),
          Integer.parseInt(m.group(2)),
          Integer.parseInt(m.group(3)));
    } catch (RuntimeException invalid) {
      return null;
    }
  }

  private static String text(Cell cell) {
    if (cell == null) return "";
    CellType type =
        cell.getCellType() == CellType.FORMULA
            ? cell.getCachedFormulaResultType()
            : cell.getCellType();
    if (type == CellType.NUMERIC)
      return BigDecimal.valueOf(cell.getNumericCellValue()).stripTrailingZeros().toPlainString();
    return type == CellType.STRING ? cell.getStringCellValue().trim() : "";
  }

  private static BigDecimal money(Cell cell) {
    if (cell == null) return null;
    CellType type =
        cell.getCellType() == CellType.FORMULA
            ? cell.getCachedFormulaResultType()
            : cell.getCellType();
    try {
      if (type == CellType.NUMERIC)
        return BigDecimal.valueOf(cell.getNumericCellValue()).setScale(2, RoundingMode.HALF_UP);
      String s = text(cell).replace(",", "");
      if (s.isEmpty()) return null;
      return new BigDecimal(s).setScale(2, RoundingMode.HALF_UP);
    } catch (RuntimeException e) {
      return null;
    }
  }
}

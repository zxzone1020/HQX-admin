package com.mars.biz.support;

import static com.mars.biz.dto.ContractData.*;

import com.mars.common.exception.BusinessException;
import java.io.*;
import java.math.*;
import java.util.*;
import java.util.regex.*;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

public final class LedgerReader {
  private static final Pattern CONTRACT =
      Pattern.compile(
          "^(?:[（(]LY[)）]\\s*)?([A-Za-z0-9]+(?:[-_./+][A-Za-z0-9]+)*)(?:\\s*[-－—]?\\s*)(.*)$",
          Pattern.CASE_INSENSITIVE);
  private static final List<String> HEADERS =
      List.of("合同号/订单号", "合同金额", "供应商单位", "付款情况", "开票情况", "收款情况");
  private static final String MONEY = "([0-9]+(?:,[0-9]{3})*(?:\\.[0-9]{1,2})?)";

  private LedgerReader() {}

  public record Parsed(List<Balance> rows, List<String> notices) {}

  /** 读取销售合同“汇总表”总计行，得到每份合同的金额与未开/未付/未收余额。 */
  public static Parsed read(byte[] content) {
    try (Workbook book = new XSSFWorkbook(new ByteArrayInputStream(content))) {
      Sheet sheet = book.getSheet("汇总表");
      if (sheet == null) throw new BusinessException("缺少“汇总表”工作表");
      Map<String, Integer> cols = new HashMap<>();
      if (sheet.getRow(0) != null)
        for (Cell c : sheet.getRow(0)) cols.put(text(c).replaceAll("\\s+", ""), c.getColumnIndex());
      for (String h : HEADERS) if (!cols.containsKey(h)) throw new BusinessException("缺少表头：" + h);
      Map<String, Balance> rows = new LinkedHashMap<>();
      Set<String> seen = new LinkedHashSet<>();
      List<String> notices = new ArrayList<>();
      for (org.apache.poi.ss.usermodel.Row row : sheet) {
        if (row.getRowNum() == 0) continue;
        String label = text(row.getCell(cols.get("合同号/订单号")));
        boolean total = "总计".equals(text(row.getCell(cols.get("供应商单位"))));
        Matcher m = CONTRACT.matcher(label);
        if (!m.matches()) {
          if (total) throw new BusinessException("第 " + (row.getRowNum() + 1) + " 行总计缺少可识别的合同号");
          continue;
        }
        String code = m.group(1);
        seen.add(code);
        if (!total) continue;
        String name = m.group(2).strip(),
            pay = text(row.getCell(cols.get("付款情况"))),
            invoice = text(row.getCell(cols.get("开票情况"))),
            receipt = text(row.getCell(cols.get("收款情况")));
        if (code.length() > 100 || name.length() > 512)
          throw new BusinessException("合同号或名称过长，第 " + (row.getRowNum() + 1) + " 行");
        BigDecimal amount = money(text(row.getCell(cols.get("合同金额"))));
        BigDecimal unbilled = status(invoice, "未开(?:票)?", "已开票");
        if (amount != null && unbilled != null && unbilled.compareTo(amount) > 0) unbilled = null;
        Balance b =
            new Balance(
                code,
                name,
                row.getRowNum() + 1,
                amount,
                unbilled,
                status(pay, "未付(?:款)?", "已付款"),
                status(receipt, "未收(?:款)?", "已收款"),
                invoice,
                pay,
                receipt);
        if (rows.putIfAbsent(code, b) != null)
          throw new BusinessException("合同 " + code + " 有多行总计，请核对后重新导入");
      }
      seen.removeAll(rows.keySet());
      for (String code : seen) notices.add(code + " 缺少总计行，未计入本批次");
      if (rows.isEmpty()) throw new BusinessException("汇总表没有可用的合同总计行");
      return new Parsed(List.copyOf(rows.values()), notices);
    } catch (BusinessException e) {
      throw e;
    } catch (Exception e) {
      throw new BusinessException("无法读取 Excel，请上传可打开的 .xlsx 台账；公式请在 Excel 中计算并保存");
    }
  }

  private static BigDecimal status(String s, String prefix, String settled) {
    if (s.equals(settled)) return BigDecimal.ZERO.setScale(2);
    Matcher m =
        Pattern.compile("^" + prefix + "\\s*[：:]?\\s*[￥¥]?\\s*" + MONEY + "\\s*元?$").matcher(s);
    return m.matches() ? money(m.group(1)) : null;
  }

  private static BigDecimal money(String value) {
    try {
      BigDecimal n = new BigDecimal(value.replace(",", "")).setScale(2, RoundingMode.HALF_UP);
      return n.signum() < 0 || n.precision() > 18 ? null : n;
    } catch (NumberFormatException e) {
      return null;
    }
  }

  private static String text(Cell cell) {
    if (cell == null) return "";
    if (cell.getCellType() == CellType.FORMULA
        && cell instanceof XSSFCell x
        && (x.getRawValue() == null || x.getRawValue().isBlank())) return "";
    CellType type =
        cell.getCellType() == CellType.FORMULA
            ? cell.getCachedFormulaResultType()
            : cell.getCellType();
    if (type == CellType.NUMERIC)
      return BigDecimal.valueOf(cell.getNumericCellValue()).stripTrailingZeros().toPlainString();
    return type == CellType.STRING ? cell.getStringCellValue().strip() : "";
  }
}

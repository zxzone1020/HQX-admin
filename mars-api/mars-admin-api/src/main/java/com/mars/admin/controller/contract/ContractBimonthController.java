package com.mars.admin.controller.contract;

import static com.mars.biz.dto.ContractData.*;

import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.stp.StpUtil;
import com.mars.biz.service.ContractService;
import com.mars.biz.support.BimonthExcel;
import com.mars.common.exception.BusinessException;
import com.mars.common.result.Result;
import com.mars.system.annotation.Log;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/** 合同双月汇总接口：台账导入/排期/实绩、合同维护与双月报表导出 */
@RestController
@RequestMapping("/contract/bimonth")
public class ContractBimonthController {
  private final ContractService service;

  public ContractBimonthController(ContractService service) {
    this.service = service;
  }

  /** 解析台账文件并预览（新旧余额、未执行排期、吸收的历史实绩与告警）。 */
  @PostMapping("/preview")
  @SaCheckPermission("contract:report:import")
  public Result<Preview> preview(
      @RequestParam("file") MultipartFile file, @RequestParam("asOf") LocalDate asOf) {
    return Result.ok(service.preview(file, asOf));
  }

  /** 确认导入并启用新批次（校验文件摘要、版本号与历史实绩吸收）。 */
  @PostMapping("/import")
  @SaCheckPermission("contract:report:import")
  @Log(title = "双月合同台账", businessType = Log.BusinessType.IMPORT)
  public Result<Long> activate(
      @RequestParam("file") MultipartFile file,
      @RequestParam("asOf") LocalDate asOf,
      @RequestParam("digest") String digest,
      @RequestParam("revision") long revision,
      @RequestParam(value = "absorbed", defaultValue = "false") boolean absorbed) {
    return Result.ok(
        service.activate(file, asOf, digest, revision, absorbed, StpUtil.getLoginIdAsLong()));
  }

  /** 保存某合同的排期（比例/日期/实绩，校验版本）。 */
  @PutMapping("/plan")
  @SaCheckPermission("contract:report:edit")
  @Log(title = "合同排期", businessType = Log.BusinessType.UPDATE)
  public Result<Void> save(@RequestParam("code") String code, @RequestBody Edit edit) {
    service.save(code, edit);
    return Result.ok();
  }

  /** 在当前批次新增一份合同。 */
  @PostMapping("/contract")
  @SaCheckPermission("contract:report:edit")
  @Log(title = "双月合同台账", businessType = Log.BusinessType.INSERT)
  public Result<Long> createContract(@RequestBody ContractSaveRequest req) {
    return Result.ok(service.createContract(req, StpUtil.getLoginIdAsLong()));
  }

  /** 更新合同主信息（名称/金额等）。 */
  @PutMapping("/contract")
  @SaCheckPermission("contract:report:edit")
  @Log(title = "双月合同台账", businessType = Log.BusinessType.UPDATE)
  public Result<Void> updateContract(@RequestBody ContractSaveRequest req) {
    service.updateContract(req);
    return Result.ok();
  }

  /** 删除某合同（校验批次与修订号）。 */
  @DeleteMapping("/contract")
  @SaCheckPermission("contract:report:edit")
  @Log(title = "双月合同台账", businessType = Log.BusinessType.DELETE)
  public Result<Void> deleteContract(
      @RequestParam("batchId") long batchId,
      @RequestParam("revision") long revision,
      @RequestParam("code") String code) {
    service.deleteContract(batchId, revision, code);
    return Result.ok();
  }

  /** 删除整个导入批次（校验修订号）。 */
  @DeleteMapping("/batch/{id}")
  @SaCheckPermission("contract:report:import")
  @Log(title = "双月合同台账", businessType = Log.BusinessType.DELETE)
  public Result<Void> deleteBatch(
      @PathVariable("id") long id, @RequestParam("revision") long revision) {
    service.deleteBatch(id, revision);
    return Result.ok();
  }

  /** 生成双月报表数据（指定批次与首月）。 */
  @GetMapping("/report")
  @SaCheckPermission("contract:report:view")
  public Result<Report> report(
      @RequestParam(value = "month", required = false) String month,
      @RequestParam(value = "batch", required = false) Long batch) {
    return Result.ok(service.report(batch, month == null ? null : YearMonth.parse(month), null));
  }

  /** 导出双月汇总表（xlsx，保留原 11 列格式）。 */
  @GetMapping("/export")
  @SaCheckPermission("contract:report:export")
  @Log(title = "合同双月表", businessType = Log.BusinessType.EXPORT)
  public void export(
      @RequestParam("month") String month,
      @RequestParam("batch") long batch,
      @RequestParam("revision") long revision,
      HttpServletResponse response)
      throws IOException {
    Report report = service.report(batch, YearMonth.parse(month), revision);
    if (report.batch() == null) throw new BusinessException("请先导入台账");
    byte[] bytes = BimonthExcel.write(report);
    String filename = BimonthExcel.period(report) + "乐易在执行合同双月汇总表.xlsx";
    response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
    response.setHeader(
        "Content-Disposition",
        "attachment; filename*=UTF-8''"
            + URLEncoder.encode(filename, StandardCharsets.UTF_8).replace("+", "%20"));
    response.getOutputStream().write(bytes);
  }
}

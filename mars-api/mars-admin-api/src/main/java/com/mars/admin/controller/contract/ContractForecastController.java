package com.mars.admin.controller.contract;

import static com.mars.biz.dto.ForecastData.*;

import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.annotation.SaMode;
import com.mars.biz.service.ForecastService;
import com.mars.biz.support.ForecastTemplate;
import com.mars.common.result.Result;
import com.mars.system.annotation.Log;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** 合同收付款预测接口：合同/节点/实绩维护、月度预测、质保提醒、导入与核对 */
@RestController
@RequestMapping("/contract/forecast")
public class ContractForecastController {
  private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

  private final ForecastService service;

  public ContractForecastController(ForecastService service) {
    this.service = service;
  }

  /** 读取全局默认参数（预付/到货/验收/质保比例、账期、质保期、提醒天数）。 */
  @GetMapping("/setting")
  @SaCheckPermission("contract:forecast:view")
  public Result<Setting> setting() {
    return Result.ok(service.setting());
  }

  /** 合同概览列表：合同额、客户待收、供应商待付、最近到期日。 */
  @GetMapping("/contracts")
  @SaCheckPermission("contract:forecast:view")
  public Result<List<ContractSummary>> contracts() {
    return Result.ok(service.contracts());
  }

  /** 合同详情：节点计算结果、实绩清单与质保跟踪。 */
  @GetMapping("/contract/{code}")
  @SaCheckPermission("contract:forecast:view")
  public Result<ContractDetail> detail(@PathVariable String code) {
    return Result.ok(service.detail(code));
  }

  /** 保存合同主信息（名称/金额/签订日期）。 */
  @PutMapping("/contract/{code}")
  @SaCheckPermission("contract:forecast:edit")
  @Log(title = "合同预测主信息", businessType = Log.BusinessType.UPDATE)
  public Result<Long> saveContract(@PathVariable String code, @RequestBody ContractEdit edit) {
    return Result.ok(service.saveContract(code, edit));
  }

  /** 新建合同主信息。 */
  @PostMapping("/contract")
  @SaCheckPermission("contract:forecast:edit")
  @Log(title = "新增合同预测", businessType = Log.BusinessType.INSERT)
  public Result<Long> createContract(@RequestBody ContractCreate create) {
    return Result.ok(service.createContract(create));
  }

  /** 删除合同及其节点/实绩（级联）。 */
  @DeleteMapping("/contract/{code}")
  @SaCheckPermission("contract:forecast:edit")
  @Log(title = "删除合同预测", businessType = Log.BusinessType.DELETE)
  public Result<Void> deleteContract(@PathVariable String code) {
    service.deleteContract(code);
    return Result.ok();
  }

  /** 保存签约/到货/验收事件的预计与实际日期。 */
  @PutMapping("/contract/{code}/event")
  @SaCheckPermission("contract:forecast:edit")
  @Log(title = "合同预测事件", businessType = Log.BusinessType.UPDATE)
  public Result<Void> saveEvent(@PathVariable String code, @RequestBody EventEdit edit) {
    service.saveEvent(code, edit);
    return Result.ok();
  }

  /** 保存收付款节点（有 id 更新、无 id 新增），返回节点 ID。 */
  @PutMapping("/contract/{code}/node")
  @SaCheckPermission("contract:forecast:edit")
  @Log(title = "合同预测节点", businessType = Log.BusinessType.UPDATE)
  public Result<Long> saveNode(@PathVariable String code, @RequestBody Node node) {
    return Result.ok(service.saveNode(code, node));
  }

  /** 删除收付款节点（级联实绩）。 */
  @DeleteMapping("/node/{id}")
  @SaCheckPermission("contract:forecast:edit")
  @Log(title = "删除预测节点", businessType = Log.BusinessType.DELETE)
  public Result<Void> deleteNode(@PathVariable long id) {
    service.deleteNode(id);
    return Result.ok();
  }

  /** 登记实绩（开票/收款/付款），返回实绩 ID。 */
  @PostMapping("/node/{id}/actual")
  @SaCheckPermission("contract:forecast:edit")
  @Log(title = "登记预测实绩", businessType = Log.BusinessType.UPDATE)
  public Result<Long> addActual(@PathVariable long id, @RequestBody ActualEdit edit) {
    return Result.ok(service.addActual(id, edit));
  }

  /** 删除实绩记录。 */
  @DeleteMapping("/actual/{id}")
  @SaCheckPermission("contract:forecast:edit")
  @Log(title = "删除预测实绩", businessType = Log.BusinessType.DELETE)
  public Result<Void> deleteActual(@PathVariable long id) {
    service.deleteActual(id);
    return Result.ok();
  }

  /** 按月份汇总开票/收款/付款（month 缺省为当前月，months 缺省 2 个月）。 */
  @GetMapping("/monthly")
  @SaCheckPermission("contract:forecast:view")
  public Result<List<MonthlyBucket>> monthly(
      @RequestParam(value = "month", required = false) String month,
      @RequestParam(value = "months", defaultValue = "2") int months) {
    YearMonth from = month == null ? YearMonth.now(ZONE) : YearMonth.parse(month);
    return Result.ok(service.monthly(from, months));
  }

  /** 质保金清单（含状态与剩余天数）。 */
  @GetMapping("/warranties")
  @SaCheckPermission("contract:forecast:view")
  public Result<List<Warranty>> warranties() {
    return Result.ok(service.warranties());
  }

  /** 质保提醒汇总（预测/双月页面均可查看）。 */
  @GetMapping("/warranties/alerts")
  @SaCheckPermission(
      value = {"contract:forecast:view", "contract:report:view"},
      mode = SaMode.OR)
  public Result<WarrantyAlertSummary> warrantyAlerts() {
    return Result.ok(service.warrantyAlerts());
  }

  /** 保存全局默认参数。 */
  @PutMapping("/setting")
  @SaCheckPermission("contract:forecast:edit")
  @Log(title = "合同预测默认参数", businessType = Log.BusinessType.UPDATE)
  public Result<Void> saveSetting(@RequestBody Setting setting) {
    service.saveSetting(setting);
    return Result.ok();
  }

  /** 预测合同额/待收 与 销售台账金额/未收 的核对清单。 */
  @GetMapping("/reconcile")
  @SaCheckPermission("contract:forecast:view")
  public Result<List<ContractReconcile>> reconcile() {
    return Result.ok(service.reconcile());
  }

  /** 解析“项目统计”文件并返回导入预览（含逐合同核对与告警）。 */
  @PostMapping("/import/preview")
  @SaCheckPermission("contract:forecast:import")
  public Result<ImportPreview> previewImport(@RequestParam("file") MultipartFile file) {
    return Result.ok(service.previewImport(file));
  }

  /** 下载“项目统计”标准导入模板（xlsx）。 */
  @GetMapping("/import/template")
  @SaCheckPermission("contract:forecast:import")
  @Log(title = "下载项目统计导入模板", businessType = Log.BusinessType.EXPORT)
  public void template(HttpServletResponse response) throws IOException {
    byte[] bytes = ForecastTemplate.write();
    String filename = "乐易合同收付款预测-标准导入模板.xlsx";
    response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
    response.setHeader(
        "Content-Disposition",
        "attachment; filename*=UTF-8''"
            + URLEncoder.encode(filename, StandardCharsets.UTF_8).replace("+", "%20"));
    response.getOutputStream().write(bytes);
  }

  /** 执行导入（overwrite=true 时覆盖已存在合同的节点与实绩）。 */
  @PostMapping("/import")
  @SaCheckPermission("contract:forecast:import")
  @Log(title = "导入项目统计", businessType = Log.BusinessType.IMPORT)
  public Result<ImportResult> importNow(
      @RequestParam("file") MultipartFile file,
      @RequestParam(value = "overwrite", defaultValue = "false") boolean overwrite) {
    return Result.ok(service.importNow(file, overwrite));
  }
}

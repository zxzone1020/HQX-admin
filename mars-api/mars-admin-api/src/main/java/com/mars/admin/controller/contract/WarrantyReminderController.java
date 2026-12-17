package com.mars.admin.controller.contract;

import static com.mars.biz.dto.ForecastData.ReminderRunResult;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.mars.admin.service.contract.WarrantyReminderService;
import com.mars.common.result.Result;
import com.mars.system.annotation.Log;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 质保金提醒手动触发接口（推送给「合同双月汇总」角色）。
 */
@RestController
@RequestMapping("/contract/forecast/warranties")
@RequiredArgsConstructor
public class WarrantyReminderController {

  private final WarrantyReminderService reminderService;

  /** 立即发送质保到期/逾期提醒；force=true 忽略已发送过滤，强制重发。 */
  @PostMapping("/remind")
  @SaCheckPermission("contract:forecast:remind")
  @Log(title = "发送质保金站内提醒", businessType = Log.BusinessType.OTHER)
  public Result<ReminderRunResult> sendNow(
      @RequestParam(value = "force", defaultValue = "true") boolean force) {
    return Result.ok(reminderService.sendReminder(force));
  }
}

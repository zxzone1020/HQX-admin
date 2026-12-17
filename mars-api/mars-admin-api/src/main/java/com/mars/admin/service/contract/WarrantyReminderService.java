package com.mars.admin.service.contract;

import static com.mars.biz.dto.ForecastData.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mars.admin.websocket.MessageWebSocketHandler;
import com.mars.biz.service.ForecastService;
import com.mars.message.entity.SysNotice;
import com.mars.message.mapper.SysNoticeMapper;
import com.mars.message.service.NoticeSendService;
import com.mars.message.service.SysNoticeService;
import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 质保金到期/逾期站内提醒服务：
 * 每日 09:00 自动扫描并向「合同双月汇总(contract_bimonth)」角色发送站内信汇总与实时推送。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WarrantyReminderService {

  private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

  private final ForecastService forecastService;
  private final SysNoticeMapper noticeMapper;
  private final NoticeSendService noticeSendService;
  private final SysNoticeService noticeService;
  private final MessageWebSocketHandler webSocketHandler;
  private final ObjectMapper objectMapper;

  /** 每日 09:00 定时触发：扫描质保到期/逾期并发送站内汇总提醒；异常只记录日志、不中断调度。 */
  @Scheduled(cron = "0 0 9 * * ?", zone = "Asia/Shanghai")
  public void runDailyCheck() {
    try {
      ReminderRunResult result = sendReminder(false);
      if (result.sent()) {
        log.info(
            "质保金定时提醒已发送: recipients={}, nodes={}, overdue={}, dueSoon={}",
            result.targetUsers(),
            result.notifiedNodes(),
            result.overdueCount(),
            result.dueSoonCount());
      } else {
        log.debug("质保金定时提醒跳过: {}", result.message());
      }
    } catch (Exception e) {
      log.error("质保金定时提醒执行失败", e);
    }
  }

  /**
   * 执行质保提醒：汇总预警 → 生成并发送站内信给「合同双月汇总」角色 → 实时推送未读 → 标记已发送。
   * force=true 时忽略“本周期已发送”过滤，强制重发。
   */
  @Transactional(rollbackFor = Exception.class)
  public ReminderRunResult sendReminder(boolean force) {
    WarrantyAlertSummary summary = forecastService.warrantyAlerts();
    List<Long> recipients = forecastService.warrantyReminderRecipients();
    if (recipients.isEmpty()) {
      return new ReminderRunResult(
          0,
          summary.overdueCount(),
          summary.dueSoonCount(),
          0,
          false,
          "角色「合同双月汇总(" + ForecastService.REMINDER_ROLE_CODE + ")」下暂无启用的接收人员");
    }

    List<WarrantyAlertItem> dueItems = forecastService.collectDueWarrantyReminders(force);
    if (dueItems.isEmpty()) {
      String reason =
          summary.items().isEmpty()
              ? "当前没有逾期或即将到期的质保金节点"
              : "当前预警节点本周期内已发送过站内提醒，无需重复提醒";
      return new ReminderRunResult(
          recipients.size(), summary.overdueCount(), summary.dueSoonCount(), 0, false, reason);
    }

    int overdueCount = 0;
    int dueSoonCount = 0;
    BigDecimal overdueAmount = BigDecimal.ZERO;
    BigDecimal dueSoonAmount = BigDecimal.ZERO;
    for (WarrantyAlertItem item : dueItems) {
      BigDecimal rem = item.remaining() == null ? BigDecimal.ZERO : item.remaining();
      if (ForecastService.isOverdueStatus(item.status())) {
        overdueCount++;
        overdueAmount = overdueAmount.add(rem);
      } else {
        dueSoonCount++;
        dueSoonAmount = dueSoonAmount.add(rem);
      }
    }

    LocalDate today = LocalDate.now(ZONE);
    String title = buildTitle(today, overdueCount, dueSoonCount);
    String content = buildContent(today, overdueCount, overdueAmount, dueSoonCount, dueSoonAmount, dueItems);

    SysNotice notice = new SysNotice();
    notice.setTitle(title);
    notice.setContent(content);
    notice.setNoticeType(1);
    notice.setChannels("[\"" + ForecastService.REMINDER_CHANNEL_STATION + "\"]");
    notice.setTargetType(1);
    notice.setTargetIds(toJson(recipients));
    notice.setStatus(1);
    notice.setCreateBy(1L);
    notice.setCreateName("质保金提醒");
    notice.setCreateTime(LocalDateTime.now(ZONE));
    notice.setDeleted(0);
    noticeMapper.insert(notice);

    noticeSendService.send(notice);
    forecastService.markWarrantyRemindersSent(dueItems);

    for (Long userId : recipients) {
      webSocketHandler.sendNotice(userId, title, content);
      webSocketHandler.sendUnreadCount(userId, noticeService.getUnreadCount(userId), 0);
    }

    String msg =
        String.format(
            "已向「合同双月汇总」%d 位经办人发送站内提醒（覆盖 %d 笔质保金）",
            recipients.size(), dueItems.size());
    return new ReminderRunResult(
        recipients.size(), overdueCount, dueSoonCount, dueItems.size(), true, msg);
  }

  private String toJson(List<Long> ids) {
    try {
      return objectMapper.writeValueAsString(ids);
    } catch (Exception e) {
      throw new IllegalStateException("序列化接收人失败", e);
    }
  }

  private static String buildTitle(LocalDate today, int overdueCount, int dueSoonCount) {
    StringBuilder sb = new StringBuilder("质保金到期提醒（");
    if (overdueCount > 0 && dueSoonCount > 0) {
      sb.append("逾期 ").append(overdueCount).append(" 笔，临期 ").append(dueSoonCount).append(" 笔");
    } else if (overdueCount > 0) {
      sb.append("已逾期 ").append(overdueCount).append(" 笔");
    } else {
      sb.append("即将到期 ").append(dueSoonCount).append(" 笔");
    }
    sb.append("｜").append(today).append("）");
    return sb.toString();
  }

  private static String buildContent(
      LocalDate today,
      int overdueCount,
      BigDecimal overdueAmount,
      int dueSoonCount,
      BigDecimal dueSoonAmount,
      List<WarrantyAlertItem> items) {
    StringBuilder sb = new StringBuilder();
    sb.append("【质保金到期/逾期汇总｜").append(today).append("】\n");
    if (overdueCount > 0) {
      sb.append("• 已逾期：").append(overdueCount).append(" 笔，待收合计 ¥").append(fmt(overdueAmount)).append("\n");
    }
    if (dueSoonCount > 0) {
      sb.append("• 即将/当日到期：").append(dueSoonCount).append(" 笔，待收合计 ¥").append(fmt(dueSoonAmount)).append("\n");
    }
    sb.append("\n明细清单：\n");
    int index = 1;
    for (WarrantyAlertItem item : items) {
      sb.append(index++)
          .append(". ")
          .append(item.contractCode())
          .append(" ")
          .append(item.contractName() == null ? "" : item.contractName())
          .append("｜待收 ¥")
          .append(fmt(item.remaining()))
          .append("｜到期日 ")
          .append(item.dueDate())
          .append("｜")
          .append(daysLabel(item.daysToDue()))
          .append("\n");
    }
    sb.append("\n请前往「合同收付款预测 → 质保金跟踪」查看详情并跟进回款核销。");
    return sb.toString();
  }

  private static String daysLabel(long daysToDue) {
    if (daysToDue < 0) return "已逾期 " + Math.abs(daysToDue) + " 天";
    if (daysToDue == 0) return "当日到期";
    return "剩余 " + daysToDue + " 天";
  }

  private static String fmt(BigDecimal val) {
    if (val == null) return "0.00";
    return new DecimalFormat("#,##0.00").format(val);
  }
}

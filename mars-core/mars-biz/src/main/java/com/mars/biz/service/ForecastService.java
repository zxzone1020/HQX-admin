package com.mars.biz.service;

import static com.mars.biz.dto.ForecastData.*;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;
import org.springframework.web.multipart.MultipartFile;

/** 合同收付款预测服务接口（条款层：按合同节点比例/事件/账期推算收付款，并跟踪质保） */
public interface ForecastService {
  /** 质保提醒默认接收角色编码（合同双月汇总经办） */
  String REMINDER_ROLE_CODE = "contract_bimonth";
  /** 默认提醒渠道：站内信 */
  String REMINDER_CHANNEL_STATION = "station";

  /** 读取全局默认参数（比例/账期/质保期/提前提醒天数）。 */
  Setting setting();

  /** 计算验收比例建议值 = 100 − 预付 − 到货 − 质保（结果不足 0 时取 0）。 */
  BigDecimal suggestAcceptance(Setting s);

  /** 合同概览列表：合同额、客户待收、供应商待付、最近到期日。 */
  List<ContractSummary> contracts();

  /** 合同详情：节点计算结果、实绩清单与质保跟踪。 */
  ContractDetail detail(String code);

  /** 保存合同主信息（名称/金额/签订日期）。 */
  long saveContract(String code, ContractEdit edit);

  /** 新建合同主信息。 */
  long createContract(ContractCreate req);

  /** 删除合同及其事件、节点、实绩（级联）。 */
  void deleteContract(String code);

  /** 保存签约/到货/验收事件（预计与实际日期）。 */
  void saveEvent(String code, EventEdit edit);

  /** 保存收付款节点（有 id 则更新，否则新增），返回节点 ID。 */
  long saveNode(String code, Node node);

  /** 删除收付款节点（级联实绩）。 */
  void deleteNode(long id);

  /** 登记实绩（开票/收款/付款），返回实绩 ID；开票不计现金流。 */
  long addActual(long nodeId, ActualEdit edit);

  /** 删除实绩记录。 */
  void deleteActual(long id);

  /** 按月份汇总开票/收款/付款（from 起共 months 个月，建议 2 个月）。 */
  List<MonthlyBucket> monthly(YearMonth from, int months);

  /** 质保金清单：含到期日、剩余天数与状态（待补/待验收/质保中/即将到期/逾期/部分逾期/已结清）。 */
  List<Warranty> warranties();

  /** 质保提醒汇总（用于页面角标/工作台提示）。 */
  WarrantyAlertSummary warrantyAlerts();

  /** 质保提醒接收人（按角色获取用户 ID）。 */
  List<Long> warrantyReminderRecipients();

  /** 收集当前应发送的质保到期/逾期提醒（按节点+到期版本+提醒点去重）；force=true 时忽略已发送过滤。 */
  List<WarrantyAlertItem> collectDueWarrantyReminders(boolean force);

  /** 将提醒项标记为已发送。 */
  void markWarrantyRemindersSent(List<WarrantyAlertItem> items);

  /** 保存全局默认参数。 */
  void saveSetting(Setting s);

  /** 解析“项目统计”文件并返回导入预览（含逐合同核对与告警）。 */
  ImportPreview previewImport(MultipartFile file);

  /** 执行导入；overwrite=true 时重建已存在合同的节点与实绩。 */
  ImportResult importNow(MultipartFile file, boolean overwrite);

  /** 预测合同额/待收 与 销售台账金额/未收 的核对清单。 */
  List<ContractReconcile> reconcile();

  /** 是否逾期状态（已逾期或部分逾期）。 */
  static boolean isOverdueStatus(WarrantyStatus status) {
    return status == WarrantyStatus.OVERDUE || status == WarrantyStatus.PARTIAL_OVERDUE;
  }

  /** 是否需要提醒的状态（逾期/当日到期/即将到期）。 */
  static boolean isAlertStatus(WarrantyStatus status) {
    return isOverdueStatus(status)
        || status == WarrantyStatus.DUE_TODAY
        || status == WarrantyStatus.DUE_SOON;
  }
}

package com.mars.biz.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Data;

/** 合同预测质保/逾期提醒记录表：按节点、到期版本与提醒点去重 */
@Data
@TableName("ly_fc_reminder")
public class LyFcReminder implements Serializable {
  private static final long serialVersionUID = 1L;

  /** 主键 */
  @TableId(type = IdType.AUTO)
  private Long id;

  /** 关联的收付款节点 ID */
  private Long nodeId;

  /** 提醒状态：待补资料/待验收/质保中/即将到期/当日到期/已逾期/部分逾期/已结清 */
  private String status;

  /** 到期日 */
  private LocalDate dueDate;

  /** 到期日版本号（到期日变更时递增，用于撤销旧提醒） */
  private Integer dueVersion;

  /** 提醒点：提前天数，0 表示到期当日 */
  private Integer point;

  /** 渠道：station 站内信 / email 邮件 / webhook 等 */
  private String channel;

  /** 计划提醒时间 */
  private LocalDateTime remindAt;

  /** 实际发送时间 */
  private LocalDateTime sentAt;

  /** 已读/确认时间 */
  private LocalDateTime ackAt;

  /** 创建时间 */
  private LocalDateTime createdAt;
}

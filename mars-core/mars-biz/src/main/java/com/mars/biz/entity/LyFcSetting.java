package com.mars.biz.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Data;

/** 合同收付款预测默认参数配置表（单行，id 固定为 1） */
@Data
@TableName("ly_fc_setting")
public class LyFcSetting implements Serializable {
  private static final long serialVersionUID = 1L;

  /** 主键，固定为 1 */
  @TableId(type = IdType.INPUT)
  private Integer id;

  /** 预付比例（%） */
  private BigDecimal prepayRatio;

  /** 到货比例（%） */
  private BigDecimal arrivalRatio;

  /** 验收比例（%） */
  private BigDecimal acceptanceRatio;

  /** 质保金比例（%） */
  private BigDecimal warrantyRatio;

  /** 默认账期（自然月） */
  private Integer accountMonths;

  /** 默认质保期（月） */
  private Integer warrantyMonths;

  /** 到期前提前提醒天数 */
  private Integer dueSoonDays;

  /** 更新时间 */
  private LocalDateTime updatedAt;
}

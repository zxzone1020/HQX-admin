package com.mars.biz.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Data;

/** 合同预测实绩核销表：登记实际发生的开票/收款/付款 */
@Data
@TableName("ly_fc_actual")
public class LyFcActual implements Serializable {
  private static final long serialVersionUID = 1L;

  /** 主键 */
  @TableId(type = IdType.AUTO)
  private Long id;

  /** 关联的收付款节点 ID */
  private Long nodeId;

  /** 实绩类型：INVOICE 开票 / RECEIPT 收款 / PAYMENT 付款（开票不计现金流） */
  private String kind;

  /** 发生日期 */
  private LocalDate happened;

  /** 金额 */
  private BigDecimal amount;

  /** 备注 */
  private String note;

  /** 创建时间 */
  private LocalDateTime createdAt;
}

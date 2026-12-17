package com.mars.biz.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Data;

/** 合同收付款预测主表：销售合同基本信息（条款层，区别于余额排期） */
@Data
@TableName("ly_fc_contract")
public class LyFcContract implements Serializable {
  private static final long serialVersionUID = 1L;

  /** 主键 */
  @TableId(type = IdType.AUTO)
  private Long id;

  /** 合同号（业务唯一标识） */
  private String code;

  /** 合同名称 */
  private String name;

  /** 合同金额（含税） */
  private BigDecimal amountTax;

  /** 签订日期 */
  private LocalDate signDate;

  /** 负责人用户 ID */
  private Long ownerId;

  /** 合同级默认参数（JSON，可覆盖全局默认，可空） */
  private String defaultsJson;

  /** 关联的台账批次 ID（可空） */
  private Long batchId;

  /** 创建时间 */
  private LocalDateTime createdAt;

  /** 更新时间 */
  private LocalDateTime updatedAt;
}

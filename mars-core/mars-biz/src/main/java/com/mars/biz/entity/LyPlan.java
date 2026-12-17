package com.mars.biz.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Data;

/** 合同双月排期计划表：按事项（开票/付供应商/收客户）登记分期比例与预计日期 */
@Data
@TableName("ly_plan")
public class LyPlan implements Serializable {
  private static final long serialVersionUID = 1L;

  /** 主键 */
  @TableId(type = IdType.AUTO)
  private Long id;

  /** 所属批次 ID */
  private Long batchId;

  /** 合同号 */
  private String code;

  /** 事项类型：INVOICE 开票 / PAY 付供应商 / RECEIVE 收客户款 */
  private String kind;

  /** 期次顺序 */
  private Integer seq;

  /** 分期比例（0–100，按累计比例求差分摊尾差） */
  private BigDecimal percent;

  /** 预计到期/发生日期 */
  private LocalDate due;
}

package com.mars.biz.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Data;

/** 合同双月排期实绩表：记录某期实际发生（开票/收付）的日期与金额 */
@Data
@TableName("ly_actual")
public class LyActual implements Serializable {
  private static final long serialVersionUID = 1L;

  /** 主键 */
  @TableId(type = IdType.AUTO)
  private Long id;

  /** 关联的排期计划 ID */
  private Long planId;

  /** 实际发生日期 */
  private LocalDate happened;

  /** 实际金额 */
  private BigDecimal amount;
}

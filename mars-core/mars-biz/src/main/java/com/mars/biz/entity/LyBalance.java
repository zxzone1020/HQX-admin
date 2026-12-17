package com.mars.biz.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.math.BigDecimal;
import lombok.Data;

/** 合同台账余额快照表：按批次保存每份合同的金额与各项余额 */
@Data
@TableName("ly_balance")
public class LyBalance implements Serializable {
  private static final long serialVersionUID = 1L;

  /** 所属批次 ID */
  private Long batchId;

  /** 合同号（业务标识） */
  private String code;

  /** 合同名称 */
  private String name;

  /** 来源台账行号 */
  private Integer sourceRow;

  /** 合同金额（含税） */
  private BigDecimal amount;

  /** 未开票金额 */
  private BigDecimal unbilled;

  /** 供应商未付余额 */
  private BigDecimal payable;

  /** 客户未收余额 */
  private BigDecimal receivable;

  /** 开票情况原文（用于核对） */
  private String rawInvoice;

  /** 付款情况原文（用于核对） */
  private String rawPay;

  /** 收款情况原文（用于核对） */
  private String rawReceipt;
}

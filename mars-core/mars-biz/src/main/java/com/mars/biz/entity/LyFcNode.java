package com.mars.biz.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Data;

/** 合同预测收付款节点表（核心）：按比例/固定金额与事件、账期推算收付款 */
@Data
@TableName("ly_fc_node")
public class LyFcNode implements Serializable {
  private static final long serialVersionUID = 1L;

  /** 主键 */
  @TableId(type = IdType.AUTO)
  private Long id;

  /** 所属合同 ID */
  private Long contractId;

  /** 子项目/交付批次（空串表示合同整体） */
  private String subproject;

  /** 方向：RECEIVE 收客户 / PAY 付供应商 */
  private String direction;

  /** 节点类型：ADVANCE 预付 / ARRIVAL 到货 / ACCEPTANCE 验收 / WARRANTY 质保金 / OTHER 其他 */
  private String category;

  /** 期次顺序（同组按此顺序做累计比例尾差） */
  private Integer seq;

  /** 金额基数（合同或子项目含税额，可空则取合同额） */
  private BigDecimal baseAmount;

  /** 收款/付款比例（0–100） */
  private BigDecimal ratio;

  /** 固定金额（非空时优先于比例，不参与累计比例） */
  private BigDecimal fixedAmount;

  /** 触发事件：SIGN / ARRIVAL / ACCEPTANCE（可空） */
  private String eventType;

  /** 预计开票日期 */
  private LocalDate invoicePlannedDate;

  /** 实际开票日期 */
  private LocalDate invoiceActualDate;

  /** 账期（自然月） */
  private Integer termMonths;

  /** 账期（天） */
  private Integer termDays;

  /** 质保期（月），仅质保节点使用 */
  private Integer warrantyMonths;

  /** 规则到期日（系统推算） */
  private LocalDate dueRuleDate;

  /** 人工预计到期日（覆盖规则到期日，仅改变预测归月） */
  private LocalDate dueOverrideDate;

  /** 关联采购合同 ID（付款节点使用） */
  private Long purchaseId;

  /** 负责人用户 ID */
  private Long ownerId;

  /** 备注 */
  private String note;

  /** 创建时间 */
  private LocalDateTime createdAt;

  /** 更新时间 */
  private LocalDateTime updatedAt;
}

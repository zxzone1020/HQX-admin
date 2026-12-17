package com.mars.biz.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Data;

/** 合同预测关键事件表：签约/到货/验收的预计与实际日期 */
@Data
@TableName("ly_fc_event")
public class LyFcEvent implements Serializable {
  private static final long serialVersionUID = 1L;

  /** 主键 */
  @TableId(type = IdType.AUTO)
  private Long id;

  /** 所属合同 ID */
  private Long contractId;

  /** 子项目/交付批次（空串表示合同整体） */
  private String subproject;

  /** 事件类型：SIGN 签约 / ARRIVAL 到货 / ACCEPTANCE 验收 */
  private String type;

  /** 预计日期 */
  private LocalDate plannedDate;

  /** 实际日期（未发生为空） */
  private LocalDate actualDate;

  /** 更新时间 */
  private LocalDateTime updatedAt;
}

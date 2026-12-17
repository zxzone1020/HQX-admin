package com.mars.biz.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import lombok.Data;

/** 合同台账当前生效版本指针表（单行，id 固定为 1） */
@Data
@TableName("ly_state")
public class LyState implements Serializable {
  private static final long serialVersionUID = 1L;

  /** 主键，固定为 1 */
  @TableId(type = IdType.INPUT)
  private Integer id;

  /** 当前生效的台账批次 ID */
  private Long batchId;

  /** 修订号，每次变更递增，用于并发/版本校验 */
  private Long revision;
}

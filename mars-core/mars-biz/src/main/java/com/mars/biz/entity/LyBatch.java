package com.mars.biz.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Data;

/** 合同台账导入批次表：每次导入的销售合同统计文件及其基准日 */
@Data
@TableName("ly_batch")
public class LyBatch implements Serializable {
  private static final long serialVersionUID = 1L;

  /** 主键 */
  @TableId(type = IdType.AUTO)
  private Long id;

  /** 文件内容 SHA-256 摘要，用于识别重复上传 */
  private String digest;

  /** 原始文件名 */
  private String filename;

  /** 台账基准日 */
  private LocalDate asOf;

  /** 导入人用户 ID */
  private Long operatorId;

  /** 创建时间 */
  private LocalDateTime createdAt;
}

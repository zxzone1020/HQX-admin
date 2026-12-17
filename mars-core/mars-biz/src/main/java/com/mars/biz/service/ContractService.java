package com.mars.biz.service;

import static com.mars.biz.dto.ContractData.*;

import java.time.LocalDate;
import java.time.YearMonth;
import org.springframework.web.multipart.MultipartFile;

/** 合同双月汇总服务接口（余额排期：基于台账余额做分期、实绩登记与双月导出） */
public interface ContractService {

  /** 解析台账文件并预览（新旧余额、未执行排期、吸收的历史实绩与告警）。 */
  Preview preview(MultipartFile file, LocalDate asOf);

  /** 确认导入并启用新批次（校验文件摘要与版本号，必要时确认已吸收历史实绩）。 */
  long activate(
      MultipartFile file,
      LocalDate asOf,
      String digest,
      long revision,
      boolean absorbed,
      long user);

  /** 保存某合同的排期（校验版本，仅允许编辑当前批次）。 */
  void save(String code, Edit edit);

  /** 在当前批次新增一份合同。 */
  long createContract(ContractSaveRequest req, long user);

  /** 更新合同主信息（名称/金额等）。 */
  void updateContract(ContractSaveRequest req);

  /** 删除某合同（校验批次与修订号）。 */
  void deleteContract(long batchId, long revision, String code);

  /** 删除整个导入批次（校验修订号）。 */
  void deleteBatch(long batchId, long revision);

  /** 生成双月报表数据（指定批次与首月；revision 非空时校验版本）。 */
  Report report(Long wanted, YearMonth month, Long revision);
}

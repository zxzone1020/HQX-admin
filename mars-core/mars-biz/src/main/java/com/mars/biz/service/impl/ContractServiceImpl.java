package com.mars.biz.service.impl;

import static com.mars.biz.dto.ContractData.*;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.mars.biz.entity.LyActual;
import com.mars.biz.entity.LyBalance;
import com.mars.biz.entity.LyBatch;
import com.mars.biz.entity.LyPlan;
import com.mars.biz.entity.LyState;
import com.mars.biz.mapper.LyActualMapper;
import com.mars.biz.mapper.LyBalanceMapper;
import com.mars.biz.mapper.LyBatchMapper;
import com.mars.biz.mapper.LyPlanMapper;
import com.mars.biz.mapper.LyStateMapper;
import com.mars.biz.service.ContractService;
import com.mars.biz.support.LedgerReader;
import com.mars.biz.support.PlanCalculator;
import com.mars.common.exception.BusinessException;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/** 合同双月汇总服务实现（基于 MyBatis-Plus Mapper） */
@Service
/** 合同双月汇总服务实现：台账导入校验与版本控制、排期保存、重导承接与双月报表。 */
public class ContractServiceImpl implements ContractService {
  private final LyBatchMapper batchMapper;
  private final LyStateMapper stateMapper;
  private final LyBalanceMapper balanceMapper;
  private final LyPlanMapper planMapper;
  private final LyActualMapper actualMapper;

  public ContractServiceImpl(
      LyBatchMapper batchMapper,
      LyStateMapper stateMapper,
      LyBalanceMapper balanceMapper,
      LyPlanMapper planMapper,
      LyActualMapper actualMapper) {
    this.batchMapper = batchMapper;
    this.stateMapper = stateMapper;
    this.balanceMapper = balanceMapper;
    this.planMapper = planMapper;
    this.actualMapper = actualMapper;
  }

  private record Upload(String name, String hash, LedgerReader.Parsed data) {}

  private Upload upload(MultipartFile file) {
    if (file == null || file.isEmpty()) throw new BusinessException("请选择台账文件");
    String name = Objects.toString(file.getOriginalFilename(), "").replace('\\', '/');
    name = name.substring(name.lastIndexOf('/') + 1);
    if (name.length() > 255 || !name.toLowerCase(Locale.ROOT).endsWith(".xlsx"))
      throw new BusinessException("请选择 .xlsx 台账文件");
    try {
      byte[] bytes = file.getBytes();
      return new Upload(
          name,
          HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)),
          LedgerReader.read(bytes));
    } catch (IOException | NoSuchAlgorithmException ex) {
      throw new BusinessException("台账文件读取失败");
    }
  }

  private Head loadHead(boolean lock) {
    LyState state = lock ? stateMapper.selectHeadForUpdate() : stateMapper.selectById(1);
    if (state == null) return new Head(null, 0L);
    return new Head(state.getBatchId(), state.getRevision() == null ? 0L : state.getRevision());
  }

  private List<Batch> loadBatches() {
    return batchMapper
        .selectList(new LambdaQueryWrapper<LyBatch>().orderByDesc(LyBatch::getId))
        .stream()
        .map(b -> new Batch(b.getId(), b.getFilename(), b.getAsOf()))
        .toList();
  }

  private Long findBatchByDigest(String digest) {
    LyBatch b =
        batchMapper.selectOne(
            new LambdaQueryWrapper<LyBatch>().eq(LyBatch::getDigest, digest).last("LIMIT 1"));
    return b == null ? null : b.getId();
  }

  private Map<String, Contract> loadContracts(Long batchId) {
    Map<String, Contract> result = new LinkedHashMap<>();
    if (batchId == null) return result;

    List<LyBalance> balances =
        balanceMapper.selectList(
            new LambdaQueryWrapper<LyBalance>()
                .eq(LyBalance::getBatchId, batchId)
                .orderByAsc(LyBalance::getSourceRow));
    for (LyBalance r : balances) {
      Balance b =
          new Balance(
              r.getCode(),
              r.getName(),
              r.getSourceRow() == null ? 0 : r.getSourceRow(),
              r.getAmount(),
              r.getUnbilled(),
              r.getPayable(),
              r.getReceivable(),
              r.getRawInvoice(),
              r.getRawPay(),
              r.getRawReceipt());
      result.put(b.code(), new Contract(b, new ArrayList<>()));
    }

    List<LyPlan> planEntities =
        planMapper.selectList(
            new LambdaQueryWrapper<LyPlan>()
                .eq(LyPlan::getBatchId, batchId)
                .orderByAsc(LyPlan::getCode)
                .orderByAsc(LyPlan::getSeq));
    if (planEntities.isEmpty()) return result;

    List<Long> planIds = planEntities.stream().map(LyPlan::getId).toList();
    Map<Long, List<Actual>> actualsByPlan =
        actualMapper
            .selectList(
                new LambdaQueryWrapper<LyActual>()
                    .in(LyActual::getPlanId, planIds)
                    .orderByAsc(LyActual::getId))
            .stream()
            .collect(
                Collectors.groupingBy(
                    LyActual::getPlanId,
                    Collectors.mapping(
                        a -> new Actual(a.getHappened(), a.getAmount()), Collectors.toList())));

    for (LyPlan p : planEntities) {
      Contract c = result.get(p.getCode());
      if (c == null) continue;
      List<Actual> actuals = new ArrayList<>(actualsByPlan.getOrDefault(p.getId(), List.of()));
      c.plans().add(new Plan(Kind.valueOf(p.getKind()), p.getPercent(), p.getDue(), actuals));
    }
    return result;
  }

  private void saveBalance(long batchId, Balance b) {
    LyBalance entity = new LyBalance();
    entity.setBatchId(batchId);
    entity.setCode(b.code());
    entity.setName(b.name());
    entity.setSourceRow(b.sourceRow());
    entity.setAmount(b.amount());
    entity.setUnbilled(b.unbilled());
    entity.setPayable(b.payable());
    entity.setReceivable(b.receivable());
    entity.setRawInvoice(b.rawInvoice());
    entity.setRawPay(b.rawPay());
    entity.setRawReceipt(b.rawReceipt());
    balanceMapper.insert(entity);
  }

  private void writePlans(long batchId, String code, List<Plan> plans) {
    int seq = 0;
    for (Plan p : plans) {
      LyPlan planEntity = new LyPlan();
      planEntity.setBatchId(batchId);
      planEntity.setCode(code);
      planEntity.setKind(p.kind().name());
      planEntity.setSeq(++seq);
      planEntity.setPercent(p.percent());
      planEntity.setDue(p.due());
      planMapper.insert(planEntity);
      if (!p.actuals().isEmpty()) {
        for (Actual a : p.actuals()) {
          LyActual actualEntity = new LyActual();
          actualEntity.setPlanId(planEntity.getId());
          actualEntity.setHappened(a.date());
          actualEntity.setAmount(a.amount());
          actualMapper.insert(actualEntity);
        }
      }
    }
  }

  private Batch batch(List<Batch> batches, long id) {
    return batches.stream()
        .filter(b -> b.id() == id)
        .findFirst()
        .orElseThrow(() -> new BusinessException("找不到所选台账版本"));
  }

  private void expect(Head head, long revision) {
    if (head.revision() != revision) throw new BusinessException(409, "数据已更新，请刷新页面重新核对");
  }

  private record Changes(Preview preview, Map<String, List<Plan>> plans, boolean absorbed) {}

  private Changes changes(Upload upload, LocalDate asOf, Head head) {
    List<Batch> batches = loadBatches();
    LocalDate before = head.batchId() == null ? asOf : batch(batches, head.batchId()).asOf();
    Map<String, Contract> previous = loadContracts(head.batchId());
    var changes = new ArrayList<Comparison>();
    var plans = new HashMap<String, List<Plan>>();
    boolean absorbed = false;
    List<String> notices = new ArrayList<>(upload.data().notices());
    Set<String> missing = new LinkedHashSet<>(previous.keySet());
    for (Balance b : upload.data().rows()) {
      Contract old = previous.get(b.code());
      missing.remove(b.code());
      var warnings = new ArrayList<String>();
      if (b.amount() == null) warnings.add("合同金额待核对");
      if (b.unbilled() == null) warnings.add("未开票待核对：" + b.rawInvoice());
      if (b.payable() == null) warnings.add("未付待核对：" + b.rawPay());
      if (b.receivable() == null) warnings.add("未收待核对：" + b.rawReceipt());
      List<Plan> carried = List.of();
      String conflict = null;
      try {
        carried = PlanCalculator.carry(old, b, before, asOf);
      } catch (BusinessException ex) {
        conflict = ex.getMessage();
      }
      plans.put(b.code(), carried);
      int count =
          old == null
              ? 0
              : (int)
                  old.plans().stream()
                      .flatMap(p -> p.actuals().stream())
                      .filter(a -> !a.date().isAfter(asOf))
                      .count();
      absorbed |= count > 0;
      changes.add(
          new Comparison(
              b,
              old == null ? null : old.balance(),
              PlanCalculator.pending(old, before),
              PlanCalculator.pending(new Contract(b, carried), asOf),
              count,
              warnings,
              conflict));
    }
    if (!missing.isEmpty()) notices.add("仅保留在历史版本：" + String.join("、", missing));
    return new Changes(
        new Preview(
            upload.hash(), findBatchByDigest(upload.hash()), head.revision(), changes, notices),
        plans,
        absorbed);
  }

  @Override
  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public Preview preview(MultipartFile file, LocalDate asOf) {
    Upload u = upload(file);
    Head head = loadHead(false);
    Long existing = findBatchByDigest(u.hash());
    if (existing != null)
      return new Preview(
          u.hash(), existing, head.revision(), List.of(), List.of("该文件已导入，可直接查看原批次"));
    return changes(u, asOf, head).preview();
  }

  @Override
  @Transactional
  public long activate(
      MultipartFile file,
      LocalDate asOf,
      String digest,
      long revision,
      boolean absorbed,
      long user) {
    Upload u = upload(file);
    if (!u.hash().equals(digest)) throw new BusinessException("文件已改变，请重新预览");
    Head head = loadHead(true);
    Long existed = findBatchByDigest(digest);
    if (existed != null) return existed;
    expect(head, revision);
    if (head.batchId() != null && asOf.isBefore(batch(loadBatches(), head.batchId()).asOf()))
      throw new BusinessException("新台账的基准日早于当前版本");
    Changes changes = changes(u, asOf, head);
    for (Comparison c : changes.preview().contracts())
      if (c.conflict() != null) throw new BusinessException(c.conflict());
    if (changes.absorbed() && !absorbed) throw new BusinessException("请确认新台账已包含基准日及以前登记的实际发生额");

    LyBatch batchEntity = new LyBatch();
    batchEntity.setDigest(digest);
    batchEntity.setFilename(u.name());
    batchEntity.setAsOf(asOf);
    batchEntity.setOperatorId(user);
    batchMapper.insert(batchEntity);
    long id = batchEntity.getId();

    for (Balance b : u.data().rows()) {
      saveBalance(id, b);
      writePlans(id, b.code(), changes.plans().get(b.code()));
    }
    stateMapper.activateBatch(id);
    return id;
  }

  @Override
  @Transactional
  public void save(String code, Edit edit) {
    Head head = loadHead(true);
    expect(head, edit.revision());
    if (!Objects.equals(head.batchId(), edit.batchId())) throw new BusinessException("只能编辑当前台账");
    Contract c = loadContracts(head.batchId()).get(code);
    if (c == null) throw new BusinessException("找不到合同");
    PlanCalculator.calculate(
        c.balance(), edit.plans(), batch(loadBatches(), edit.batchId()).asOf());
    planMapper.delete(
        new LambdaQueryWrapper<LyPlan>()
            .eq(LyPlan::getBatchId, edit.batchId())
            .eq(LyPlan::getCode, code));
    writePlans(edit.batchId(), code, edit.plans());
    stateMapper.bumpRevision();
  }

  private BigDecimal checkMoney(BigDecimal value, String label) {
    if (value == null) return null;
    if (value.signum() < 0) throw new BusinessException(label + "不能为负数");
    return value.setScale(2, RoundingMode.HALF_UP);
  }

  private String sha256(String text) {
    try {
      return HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256")
                  .digest(text.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException ex) {
      throw new BusinessException("生成批次摘要失败");
    }
  }

  @Override
  @Transactional
  public long createContract(ContractSaveRequest req, long user) {
    if (req == null) throw new BusinessException("请求参数不能为空");
    String code = req.code() == null ? "" : req.code().trim();
    String name = req.name() == null ? "" : req.name().trim();
    if (code.isEmpty()) throw new BusinessException("请填写合同编号");
    if (code.length() > 100) throw new BusinessException("合同编号不能超过 100 字");
    if (name.isEmpty()) throw new BusinessException("请填写合同名称");
    if (name.length() > 512) throw new BusinessException("合同名称不能超过 512 字");

    BigDecimal amount = checkMoney(req.amount(), "合同金额");
    BigDecimal unbilled = checkMoney(req.unbilled(), "未开票金额");
    BigDecimal payable = checkMoney(req.payable(), "应付余额");
    BigDecimal receivable = checkMoney(req.receivable(), "应收余额");

    Head head = loadHead(true);
    expect(head, req.revision());

    long batchId;
    if (head.batchId() == null) {
      LocalDate asOf = req.asOf() != null ? req.asOf() : LocalDate.now(ZoneId.of("Asia/Shanghai"));
      LyBatch batchEntity = new LyBatch();
      batchEntity.setDigest(sha256("manual-" + UUID.randomUUID()));
      batchEntity.setFilename("手动台账");
      batchEntity.setAsOf(asOf);
      batchEntity.setOperatorId(user);
      batchMapper.insert(batchEntity);
      batchId = batchEntity.getId();
      stateMapper.activateBatch(batchId);
    } else {
      if (req.batchId() != null && !Objects.equals(head.batchId(), req.batchId()))
        throw new BusinessException("只能在当前台账版本中新增合同");
      batchId = head.batchId();
    }

    Long existing =
        balanceMapper.selectCount(
            new LambdaQueryWrapper<LyBalance>()
                .eq(LyBalance::getBatchId, batchId)
                .eq(LyBalance::getCode, code));
    if (existing != null && existing > 0) throw new BusinessException("当前台账已存在相同合同编号：" + code);

    LyBalance lastRow =
        balanceMapper.selectOne(
            new LambdaQueryWrapper<LyBalance>()
                .eq(LyBalance::getBatchId, batchId)
                .orderByDesc(LyBalance::getSourceRow)
                .last("LIMIT 1"));
    int nextRow = lastRow == null || lastRow.getSourceRow() == null ? 1 : lastRow.getSourceRow() + 1;

    saveBalance(
        batchId, new Balance(code, name, nextRow, amount, unbilled, payable, receivable, "", "", ""));
    if (head.batchId() != null) {
      stateMapper.bumpRevision();
    }
    return batchId;
  }

  @Override
  @Transactional
  public void updateContract(ContractSaveRequest req) {
    if (req == null || req.batchId() == null) throw new BusinessException("缺少台账版本参数");
    String code = req.code() == null ? "" : req.code().trim();
    String name = req.name() == null ? "" : req.name().trim();
    if (code.isEmpty()) throw new BusinessException("缺少合同编号");
    if (name.isEmpty()) throw new BusinessException("请填写合同名称");
    if (name.length() > 512) throw new BusinessException("合同名称不能超过 512 字");

    BigDecimal amount = checkMoney(req.amount(), "合同金额");
    BigDecimal unbilled = checkMoney(req.unbilled(), "未开票金额");
    BigDecimal payable = checkMoney(req.payable(), "应付余额");
    BigDecimal receivable = checkMoney(req.receivable(), "应收余额");

    Head head = loadHead(true);
    expect(head, req.revision());
    if (!Objects.equals(head.batchId(), req.batchId())) throw new BusinessException("只能编辑当前台账");

    Contract existing = loadContracts(head.batchId()).get(code);
    if (existing == null) throw new BusinessException("找不到合同：" + code);

    Balance old = existing.balance();
    Balance updated =
        new Balance(
            code,
            name,
            old.sourceRow(),
            amount,
            unbilled,
            payable,
            receivable,
            old.rawInvoice(),
            old.rawPay(),
            old.rawReceipt());
    PlanCalculator.calculate(updated, existing.plans(), batch(loadBatches(), req.batchId()).asOf());

    balanceMapper.update(
        null,
        new LambdaUpdateWrapper<LyBalance>()
            .eq(LyBalance::getBatchId, req.batchId())
            .eq(LyBalance::getCode, code)
            .set(LyBalance::getName, name)
            .set(LyBalance::getAmount, amount)
            .set(LyBalance::getUnbilled, unbilled)
            .set(LyBalance::getPayable, payable)
            .set(LyBalance::getReceivable, receivable));
    stateMapper.bumpRevision();
  }

  @Override
  @Transactional
  public void deleteContract(long batchId, long revision, String code) {
    String trimmedCode = code == null ? "" : code.trim();
    if (trimmedCode.isEmpty()) throw new BusinessException("缺少合同编号");
    Head head = loadHead(true);
    expect(head, revision);
    if (!Objects.equals(head.batchId(), batchId)) throw new BusinessException("只能删除当前台账中的合同");

    planMapper.delete(
        new LambdaQueryWrapper<LyPlan>()
            .eq(LyPlan::getBatchId, batchId)
            .eq(LyPlan::getCode, trimmedCode));
    int removed =
        balanceMapper.delete(
            new LambdaQueryWrapper<LyBalance>()
                .eq(LyBalance::getBatchId, batchId)
                .eq(LyBalance::getCode, trimmedCode));
    if (removed == 0) throw new BusinessException("找不到合同：" + trimmedCode);
    stateMapper.bumpRevision();
  }

  @Override
  @Transactional
  public void deleteBatch(long batchId, long revision) {
    Head head = loadHead(true);
    expect(head, revision);
    LyBatch target = batchMapper.selectById(batchId);
    if (target == null) throw new BusinessException("找不到所选台账版本");

    planMapper.delete(new LambdaQueryWrapper<LyPlan>().eq(LyPlan::getBatchId, batchId));
    balanceMapper.delete(new LambdaQueryWrapper<LyBalance>().eq(LyBalance::getBatchId, batchId));
    batchMapper.deleteById(batchId);

    if (Objects.equals(head.batchId(), batchId)) {
      LyBatch latest =
          batchMapper.selectOne(
              new LambdaQueryWrapper<LyBatch>().orderByDesc(LyBatch::getId).last("LIMIT 1"));
      stateMapper.activateBatch(latest == null ? null : latest.getId());
    } else {
      stateMapper.bumpRevision();
    }
  }

  @Override
  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public Report report(Long wanted, YearMonth month, Long revision) {
    Head head = loadHead(false);
    if (revision != null) expect(head, revision);
    List<Batch> batches = loadBatches();
    Long id = wanted == null ? head.batchId() : wanted;
    Batch b = id == null ? null : batch(batches, id);
    YearMonth first =
        month == null
            ? (b == null ? YearMonth.now(ZoneId.of("Asia/Shanghai")) : YearMonth.from(b.asOf()))
            : month;
    if (b != null && first.isBefore(YearMonth.from(b.asOf())))
      throw new BusinessException("请选用覆盖该月份的历史台账");
    var rows = new ArrayList<Row>();
    var totals = new BigDecimal[9];
    for (Contract c : loadContracts(id).values()) {
      Row r = PlanCalculator.row(c, b.asOf(), first);
      rows.add(r);
      for (int i = 0; i < 9; i++) PlanCalculator.add(totals, i, r.figures()[i]);
    }
    return new Report(
        b,
        head.batchId(),
        head.revision(),
        batches,
        first.toString(),
        first.plusMonths(1).toString(),
        rows,
        totals);
  }
}

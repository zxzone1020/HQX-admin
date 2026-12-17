package com.mars.biz.service.impl;

import static com.mars.biz.dto.ForecastData.*;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mars.biz.entity.LyBalance;
import com.mars.biz.entity.LyFcActual;
import com.mars.biz.entity.LyFcContract;
import com.mars.biz.entity.LyFcEvent;
import com.mars.biz.entity.LyFcNode;
import com.mars.biz.entity.LyFcReminder;
import com.mars.biz.entity.LyFcSetting;
import com.mars.biz.entity.LyState;
import com.mars.biz.mapper.LyBalanceMapper;
import com.mars.biz.mapper.LyFcActualMapper;
import com.mars.biz.mapper.LyFcContractMapper;
import com.mars.biz.mapper.LyFcEventMapper;
import com.mars.biz.mapper.LyFcNodeMapper;
import com.mars.biz.mapper.LyFcReminderMapper;
import com.mars.biz.mapper.LyFcSettingMapper;
import com.mars.biz.mapper.LyStateMapper;
import com.mars.biz.service.ForecastService;
import com.mars.biz.support.ForecastCalculator;
import com.mars.biz.support.ForecastReader;
import com.mars.common.exception.BusinessException;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/** 合同收付款预测服务实现（基于 MyBatis-Plus Mapper） */
@Service
/** 合同收付款预测服务实现：节点计算、月度/质保汇总、导入核对与提醒数据。 */
public class ForecastServiceImpl implements ForecastService {
  private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
  private static final BigDecimal HUNDRED = new BigDecimal("100");

  private final LyFcSettingMapper settingMapper;
  private final LyFcContractMapper contractMapper;
  private final LyFcEventMapper eventMapper;
  private final LyFcNodeMapper nodeMapper;
  private final LyFcActualMapper actualMapper;
  private final LyFcReminderMapper reminderMapper;
  private final LyStateMapper stateMapper;
  private final LyBalanceMapper balanceMapper;

  public ForecastServiceImpl(
      LyFcSettingMapper settingMapper,
      LyFcContractMapper contractMapper,
      LyFcEventMapper eventMapper,
      LyFcNodeMapper nodeMapper,
      LyFcActualMapper actualMapper,
      LyFcReminderMapper reminderMapper,
      LyStateMapper stateMapper,
      LyBalanceMapper balanceMapper) {
    this.settingMapper = settingMapper;
    this.contractMapper = contractMapper;
    this.eventMapper = eventMapper;
    this.nodeMapper = nodeMapper;
    this.actualMapper = actualMapper;
    this.reminderMapper = reminderMapper;
    this.stateMapper = stateMapper;
    this.balanceMapper = balanceMapper;
  }

  private record ContractAgg(
      long id, Contract contract, List<Node> nodes, List<ActualEntry> entries) {
    List<Actual> actuals() {
      return entries.stream()
          .map(e -> new Actual(e.nodeId(), e.kind(), e.date(), e.amount()))
          .toList();
    }
  }

  private record Ledger(String code, BigDecimal amount, BigDecimal receivable) {}

  @Override
  public Setting setting() {
    LyFcSetting s = settingMapper.selectById(1);
    if (s == null) {
      return new Setting(
          new BigDecimal("10.00"),
          new BigDecimal("30.00"),
          new BigDecimal("55.00"),
          new BigDecimal("5.00"),
          ForecastCalculator.DEFAULT_ACCOUNT_MONTHS,
          ForecastCalculator.DEFAULT_WARRANTY_MONTHS,
          ForecastCalculator.DEFAULT_DUE_SOON_DAYS);
    }
    return new Setting(
        s.getPrepayRatio(),
        s.getArrivalRatio(),
        s.getAcceptanceRatio(),
        s.getWarrantyRatio(),
        s.getAccountMonths(),
        s.getWarrantyMonths(),
        s.getDueSoonDays());
  }

  @Override
  public BigDecimal suggestAcceptance(Setting s) {
    BigDecimal used = nz(s.prepayRatio()).add(nz(s.arrivalRatio())).add(nz(s.warrantyRatio()));
    BigDecimal left = HUNDRED.subtract(used);
    return left.signum() < 0 ? BigDecimal.ZERO : left;
  }

  @Override
  @Transactional(readOnly = true)
  public List<ContractSummary> contracts() {
    List<ContractSummary> result = new ArrayList<>();
    for (LyFcContract entity : listContracts()) {
      ContractAgg agg = loadAgg(entity);
      List<Calculated> calc = safeCalculate(agg);
      BigDecimal receive = null, pay = null;
      LocalDate nearest = null;
      for (Calculated c : calc) {
        if (c.remaining() == null || c.remaining().signum() == 0) continue;
        if (c.node().direction() == Direction.RECEIVE)
          receive = ForecastCalculator.plus(receive, c.remaining());
        else pay = ForecastCalculator.plus(pay, c.remaining());
        if (c.due() != null && (nearest == null || c.due().isBefore(nearest))) nearest = c.due();
      }
      result.add(
          new ContractSummary(
              agg.id(),
              agg.contract().code(),
              agg.contract().name(),
              agg.contract().amount(),
              receive,
              pay,
              nearest));
    }
    return result;
  }

  @Override
  @Transactional(readOnly = true)
  public ContractDetail detail(String code) {
    ContractAgg agg = loadByCode(code);
    Setting s = setting();
    List<Calculated> calc =
        ForecastCalculator.calculate(agg.contract(), agg.nodes(), agg.actuals());
    List<Warranty> warranties =
        ForecastCalculator.warranties(
            agg.contract(), agg.nodes(), agg.actuals(), LocalDate.now(ZONE), s.dueSoonDays());
    return new ContractDetail(agg.id(), agg.contract(), calc, agg.entries(), warranties);
  }

  @Override
  @Transactional
  public long saveContract(String code, ContractEdit edit) {
    if (code == null || code.isBlank()) throw new BusinessException("合同号不能为空");
    String trimmed = code.trim();
    LyFcContract existing = findContractByCode(trimmed);
    if (existing != null) {
      existing.setName(edit.name() == null ? "" : edit.name());
      existing.setAmountTax(edit.amount());
      existing.setSignDate(edit.sign());
      contractMapper.updateById(existing);
      return existing.getId();
    }
    LyFcContract entity = new LyFcContract();
    entity.setCode(trimmed);
    entity.setName(edit.name() == null ? "" : edit.name());
    entity.setAmountTax(edit.amount());
    entity.setSignDate(edit.sign());
    contractMapper.insert(entity);
    return entity.getId();
  }

  @Override
  @Transactional
  public long createContract(ContractCreate req) {
    if (req == null || req.code() == null || req.code().isBlank())
      throw new BusinessException("请输入合同编号");
    String code = req.code().trim();
    if (req.name() == null || req.name().isBlank()) throw new BusinessException("请输入合同名称");
    if (req.amount() == null || req.amount().compareTo(BigDecimal.ZERO) <= 0)
      throw new BusinessException("合同含税金额必须大于 0");
    if (findContractByCode(code) != null) throw new BusinessException("合同编号已存在：" + code);

    Setting s = setting();
    BigDecimal adv = req.prepayRatio() == null ? BigDecimal.ZERO : req.prepayRatio();
    BigDecimal arr = req.arrivalRatio() == null ? BigDecimal.ZERO : req.arrivalRatio();
    BigDecimal acc = req.acceptanceRatio() == null ? BigDecimal.ZERO : req.acceptanceRatio();
    BigDecimal war = req.warrantyRatio() == null ? BigDecimal.ZERO : req.warrantyRatio();
    for (BigDecimal r : List.of(adv, arr, acc, war)) {
      if (r.signum() < 0 || r.compareTo(HUNDRED) > 0) throw new BusinessException("节点比例须在 0–100 之间");
    }
    if (adv.add(arr).add(acc).add(war).compareTo(HUNDRED) > 0)
      throw new BusinessException("各节点比例合计不能超过 100%");

    int accountMonths = req.accountMonths() == null ? s.accountMonths() : req.accountMonths();
    int warrantyMonths = req.warrantyMonths() == null ? s.warrantyMonths() : req.warrantyMonths();
    if (accountMonths < 0 || warrantyMonths < 0) throw new BusinessException("账期和质保期不能为负");

    String subproject = req.subproject() == null ? "" : req.subproject().trim();
    if (subproject.equals("整体(不分批)") || subproject.equals("整体（不分批）")) subproject = "";

    long id = saveContract(code, new ContractEdit(req.name().trim(), req.amount(), req.signDate()));
    if (req.signDate() != null) {
      upsertEvent(id, new EventEdit(EventType.SIGN, req.signDate(), null));
    }
    if (req.arrivalDate() != null) {
      upsertEvent(id, new EventEdit(EventType.ARRIVAL, req.arrivalDate(), null));
    }
    if (req.acceptanceDate() != null) {
      boolean isAccepted = Boolean.TRUE.equals(req.accepted());
      upsertEvent(
          id,
          new EventEdit(
              EventType.ACCEPTANCE,
              isAccepted ? null : req.acceptanceDate(),
              isAccepted ? req.acceptanceDate() : null));
    }

    int seq = 0;
    if (adv.signum() > 0) {
      upsertNode(
          id,
          new Node(
              null, code, subproject, Direction.RECEIVE, Category.ADVANCE, ++seq, req.amount(),
              adv, null, EventType.SIGN, null, null, accountMonths, null, null, null));
    }
    if (arr.signum() > 0) {
      upsertNode(
          id,
          new Node(
              null, code, subproject, Direction.RECEIVE, Category.ARRIVAL, ++seq, req.amount(),
              arr, null, EventType.ARRIVAL, null, null, accountMonths, null, null, null));
    }
    if (acc.signum() > 0) {
      upsertNode(
          id,
          new Node(
              null, code, subproject, Direction.RECEIVE, Category.ACCEPTANCE, ++seq, req.amount(),
              acc, null, EventType.ACCEPTANCE, null, null, accountMonths, null, null, null));
    }
    if (war.signum() > 0) {
      upsertNode(
          id,
          new Node(
              null, code, subproject, Direction.RECEIVE, Category.WARRANTY, ++seq, req.amount(),
              war, null, EventType.ACCEPTANCE, null, null, null, null, warrantyMonths, null));
    }
    return id;
  }

  @Override
  @Transactional
  public void deleteContract(String code) {
    if (code == null || code.isBlank()) throw new BusinessException("合同号不能为空");
    LyFcContract contract = findContractByCode(code.trim());
    if (contract == null) throw new BusinessException("找不到合同：" + code.trim());
    long id = contract.getId();

    List<Long> nodeIds =
        nodeMapper
            .selectList(new LambdaQueryWrapper<LyFcNode>().eq(LyFcNode::getContractId, id))
            .stream()
            .map(LyFcNode::getId)
            .toList();
    if (!nodeIds.isEmpty()) {
      reminderMapper.delete(
          new LambdaQueryWrapper<LyFcReminder>().in(LyFcReminder::getNodeId, nodeIds));
      actualMapper.delete(
          new LambdaQueryWrapper<LyFcActual>().in(LyFcActual::getNodeId, nodeIds));
      nodeMapper.delete(new LambdaQueryWrapper<LyFcNode>().eq(LyFcNode::getContractId, id));
    }
    eventMapper.delete(new LambdaQueryWrapper<LyFcEvent>().eq(LyFcEvent::getContractId, id));
    contractMapper.deleteById(id);
  }

  @Override
  @Transactional
  public void saveEvent(String code, EventEdit edit) {
    upsertEvent(requireContractId(code), edit);
  }

  @Override
  @Transactional
  public long saveNode(String code, Node node) {
    return upsertNode(requireContractId(code), node);
  }

  @Override
  @Transactional
  public void deleteNode(long id) {
    nodeMapper.deleteById(id);
  }

  @Override
  @Transactional
  public long addActual(long nodeId, ActualEdit edit) {
    if (edit.kind() == null
        || edit.date() == null
        || edit.amount() == null
        || edit.amount().signum() <= 0) {
      throw new BusinessException("请填写有效的实绩日期和金额");
    }
    if (nodeMapper.selectById(nodeId) == null) throw new BusinessException("找不到节点");
    LyFcActual entity = new LyFcActual();
    entity.setNodeId(nodeId);
    entity.setKind(edit.kind().name());
    entity.setHappened(edit.date());
    entity.setAmount(edit.amount());
    actualMapper.insert(entity);
    return entity.getId();
  }

  @Override
  @Transactional
  public void deleteActual(long id) {
    actualMapper.deleteById(id);
  }

  @Override
  @Transactional(readOnly = true)
  public List<MonthlyBucket> monthly(YearMonth from, int months) {
    int count = Math.max(1, Math.min(months, 24));
    List<Calculated> all = new ArrayList<>();
    for (LyFcContract entity : listContracts()) {
      all.addAll(safeCalculate(loadAgg(entity)));
    }
    List<MonthlyBucket> result = new ArrayList<>();
    for (int i = 0; i < count; i++)
      result.add(ForecastCalculator.month(all, from.plusMonths(i)));
    return result;
  }

  @Override
  @Transactional(readOnly = true)
  public List<Warranty> warranties() {
    Setting s = setting();
    LocalDate today = LocalDate.now(ZONE);
    List<Warranty> result = new ArrayList<>();
    for (LyFcContract entity : listContracts()) {
      ContractAgg agg = loadAgg(entity);
      try {
        result.addAll(
            ForecastCalculator.warranties(
                agg.contract(), agg.nodes(), agg.actuals(), today, s.dueSoonDays()));
      } catch (BusinessException ignored) {
        // 单个合同数据异常时跳过，不影响整体质保清单
      }
    }
    result.sort(Comparator.comparing(w -> w.ruleDue() == null ? LocalDate.MAX : w.ruleDue()));
    return result;
  }

  @Override
  @Transactional(readOnly = true)
  public WarrantyAlertSummary warrantyAlerts() {
    Setting s = setting();
    LocalDate today = LocalDate.now(ZONE);
    int overdueCount = 0;
    BigDecimal overdueAmount = BigDecimal.ZERO;
    int dueSoonCount = 0;
    BigDecimal dueSoonAmount = BigDecimal.ZERO;
    int pendingCount = 0;
    List<WarrantyAlertItem> items = new ArrayList<>();

    for (LyFcContract entity : listContracts()) {
      ContractAgg agg = loadAgg(entity);
      List<Warranty> list;
      try {
        list =
            ForecastCalculator.warranties(
                agg.contract(), agg.nodes(), agg.actuals(), today, s.dueSoonDays());
      } catch (BusinessException ignored) {
        continue;
      }
      for (Warranty w : list) {
        if (w.status() == WarrantyStatus.PENDING_ACCEPTANCE
            || w.status() == WarrantyStatus.DATA_MISSING) {
          pendingCount++;
          continue;
        }
        if (!ForecastService.isAlertStatus(w.status())) continue;
        BigDecimal rem = nz(w.remaining());
        if (ForecastService.isOverdueStatus(w.status())) {
          overdueCount++;
          overdueAmount = overdueAmount.add(rem);
        } else {
          dueSoonCount++;
          dueSoonAmount = dueSoonAmount.add(rem);
        }
        items.add(
            new WarrantyAlertItem(
                agg.contract().code(),
                agg.contract().name(),
                w.node().id(),
                w.amount(),
                w.received(),
                w.remaining(),
                w.acceptanceDate(),
                w.ruleDue(),
                w.daysToDue(),
                w.status()));
      }
    }

    items.sort(
        Comparator.comparingLong(WarrantyAlertItem::daysToDue)
            .thenComparing(WarrantyAlertItem::contractCode));
    return new WarrantyAlertSummary(
        overdueCount, overdueAmount, dueSoonCount, dueSoonAmount, pendingCount, items);
  }

  @Override
  @Transactional(readOnly = true)
  public List<Long> warrantyReminderRecipients() {
    return reminderMapper.findActiveUserIdsByRoleCode(REMINDER_ROLE_CODE);
  }

  @Override
  @Transactional(readOnly = true)
  public List<WarrantyAlertItem> collectDueWarrantyReminders(boolean force) {
    Setting s = setting();
    WarrantyAlertSummary summary = warrantyAlerts();
    if (force) return summary.items();
    List<WarrantyAlertItem> due = new ArrayList<>();
    for (WarrantyAlertItem item : summary.items()) {
      if (item.nodeId() == null || item.dueDate() == null) continue;
      long nodeId = Long.parseLong(item.nodeId());
      int dueVersion = dueVersion(item.dueDate());
      int point = reminderPoint(item.daysToDue(), s.dueSoonDays());
      Long count =
          reminderMapper.selectCount(
              new LambdaQueryWrapper<LyFcReminder>()
                  .eq(LyFcReminder::getNodeId, nodeId)
                  .eq(LyFcReminder::getDueVersion, dueVersion)
                  .eq(LyFcReminder::getPoint, point)
                  .eq(LyFcReminder::getChannel, REMINDER_CHANNEL_STATION)
                  .isNotNull(LyFcReminder::getSentAt));
      if (count == null || count == 0) due.add(item);
    }
    return due;
  }

  @Override
  @Transactional
  public void markWarrantyRemindersSent(List<WarrantyAlertItem> items) {
    Setting s = setting();
    for (WarrantyAlertItem item : items) {
      if (item.nodeId() == null || item.dueDate() == null) continue;
      long nodeId = Long.parseLong(item.nodeId());
      int dueVersion = dueVersion(item.dueDate());
      int point = reminderPoint(item.daysToDue(), s.dueSoonDays());
      reminderMapper.insertIgnoreSent(
          nodeId,
          item.status().name(),
          item.dueDate(),
          dueVersion,
          point,
          REMINDER_CHANNEL_STATION);
    }
  }

  @Override
  @Transactional
  public void saveSetting(Setting s) {
    if (s.prepayRatio() == null
        || s.arrivalRatio() == null
        || s.acceptanceRatio() == null
        || s.warrantyRatio() == null) throw new BusinessException("请填写完整比例");
    for (BigDecimal r :
        List.of(s.prepayRatio(), s.arrivalRatio(), s.acceptanceRatio(), s.warrantyRatio()))
      if (r.signum() < 0 || r.compareTo(HUNDRED) > 0) throw new BusinessException("比例须在 0–100 之间");
    if (s.accountMonths() < 0 || s.warrantyMonths() < 0 || s.dueSoonDays() < 0)
      throw new BusinessException("账期、质保期与提醒天数不能为负");

    LyFcSetting entity = settingMapper.selectById(1);
    if (entity == null) {
      entity = new LyFcSetting();
      entity.setId(1);
      copySetting(s, entity);
      settingMapper.insert(entity);
    } else {
      copySetting(s, entity);
      settingMapper.updateById(entity);
    }
  }

  @Override
  @Transactional(readOnly = true)
  public ImportPreview previewImport(MultipartFile file) {
    Setting s = setting();
    ForecastReader.Parsed parsed = ForecastReader.read(bytes(file), s);
    Map<String, Ledger> ledger = ledgerBalances();
    List<String> warnings = new ArrayList<>(parsed.warnings());
    List<ContractReconcile> reconcile = new ArrayList<>();
    for (ImportedContract ic : parsed.contracts()) {
      BigDecimal forecastReceive = null;
      try {
        forecastReceive = pendingReceive(ic);
      } catch (BusinessException ex) {
        warnings.add(ic.code() + " 节点数据异常：" + ex.getMessage());
      }
      Ledger l = ledger.get(ic.code());
      BigDecimal ledgerAmount = l == null ? null : l.amount();
      BigDecimal ledgerReceive = l == null ? null : l.receivable();
      reconcile.add(
          new ContractReconcile(
              ic.code(),
              ic.amount(),
              ledgerAmount,
              diff(ic.amount(), ledgerAmount),
              forecastReceive,
              ledgerReceive,
              diff(forecastReceive, ledgerReceive)));
    }
    int nodeCount = parsed.contracts().stream().mapToInt(c -> c.nodes().size()).sum();
    return new ImportPreview(parsed.contracts(), warnings, nodeCount, reconcile);
  }

  @Override
  @Transactional
  public ImportResult importNow(MultipartFile file, boolean overwrite) {
    Setting s = setting();
    ForecastReader.Parsed parsed = ForecastReader.read(bytes(file), s);
    int created = 0, updated = 0, skipped = 0, nodes = 0;
    for (ImportedContract ic : parsed.contracts()) {
      LyFcContract existing = findContractByCode(ic.code());
      if (existing != null && !overwrite) {
        skipped++;
        continue;
      }
      long id =
          saveContract(
              ic.code(),
              new ContractEdit(
                  ic.name(), ic.amount(), ic.sign() == null ? null : ic.sign().planned()));
      if (ic.sign() != null)
        upsertEvent(id, new EventEdit(EventType.SIGN, ic.sign().planned(), ic.sign().actual()));
      if (ic.arrival() != null)
        upsertEvent(
            id, new EventEdit(EventType.ARRIVAL, ic.arrival().planned(), ic.arrival().actual()));
      if (ic.acceptance() != null)
        upsertEvent(
            id,
            new EventEdit(
                EventType.ACCEPTANCE, ic.acceptance().planned(), ic.acceptance().actual()));
      nodeMapper.delete(new LambdaQueryWrapper<LyFcNode>().eq(LyFcNode::getContractId, id));
      for (Node n : ic.nodes()) upsertNode(id, n);
      if (existing == null) created++;
      else updated++;
      nodes += ic.nodes().size();
    }
    return new ImportResult(created, updated, skipped, nodes);
  }

  @Override
  @Transactional(readOnly = true)
  public List<ContractReconcile> reconcile() {
    Map<String, Ledger> ledger = ledgerBalances();
    List<ContractReconcile> result = new ArrayList<>();
    for (LyFcContract entity : listContracts()) {
      ContractAgg agg = loadAgg(entity);
      List<Calculated> calc = safeCalculate(agg);
      BigDecimal receive = null;
      for (Calculated c : calc)
        if (c.node().direction() == Direction.RECEIVE
            && c.remaining() != null
            && c.remaining().signum() != 0)
          receive = ForecastCalculator.plus(receive, c.remaining());
      Ledger l = ledger.get(agg.contract().code());
      BigDecimal ledgerAmount = l == null ? null : l.amount();
      BigDecimal ledgerReceive = l == null ? null : l.receivable();
      result.add(
          new ContractReconcile(
              agg.contract().code(),
              agg.contract().amount(),
              ledgerAmount,
              diff(agg.contract().amount(), ledgerAmount),
              receive,
              ledgerReceive,
              diff(receive, ledgerReceive)));
    }
    return result;
  }

  private List<LyFcContract> listContracts() {
    return contractMapper.selectList(
        new LambdaQueryWrapper<LyFcContract>().orderByAsc(LyFcContract::getCode));
  }

  private LyFcContract findContractByCode(String code) {
    return contractMapper.selectOne(
        new LambdaQueryWrapper<LyFcContract>().eq(LyFcContract::getCode, code).last("LIMIT 1"));
  }

  private long requireContractId(String code) {
    LyFcContract c = findContractByCode(code);
    if (c == null) throw new BusinessException("找不到合同：" + code);
    return c.getId();
  }

  private ContractAgg loadByCode(String code) {
    LyFcContract c = findContractByCode(code);
    if (c == null) throw new BusinessException("找不到合同：" + code);
    return loadAgg(c);
  }

  private ContractAgg loadAgg(LyFcContract entity) {
    long id = entity.getId();
    Map<EventType, Event> events = new EnumMap<>(EventType.class);
    List<LyFcEvent> eventEntities =
        eventMapper.selectList(
            new LambdaQueryWrapper<LyFcEvent>()
                .eq(LyFcEvent::getContractId, id)
                .eq(LyFcEvent::getSubproject, ""));
    for (LyFcEvent e : eventEntities) {
      EventType type = EventType.valueOf(e.getType());
      events.put(type, new Event(type, e.getPlannedDate(), e.getActualDate()));
    }
    Event sign = events.get(EventType.SIGN);
    if (sign == null && entity.getSignDate() != null) {
      sign = new Event(EventType.SIGN, entity.getSignDate(), null);
    }
    Contract contract =
        new Contract(
            entity.getCode(),
            entity.getName() == null ? "" : entity.getName(),
            entity.getAmountTax(),
            sign,
            events.get(EventType.ARRIVAL),
            events.get(EventType.ACCEPTANCE));

    List<LyFcNode> nodeEntities =
        nodeMapper.selectList(
            new LambdaQueryWrapper<LyFcNode>()
                .eq(LyFcNode::getContractId, id)
                .orderByAsc(LyFcNode::getSubproject)
                .orderByAsc(LyFcNode::getDirection)
                .orderByAsc(LyFcNode::getSeq));
    List<Node> nodes = nodeEntities.stream().map(n -> toNode(n, entity.getCode())).toList();

    List<ActualEntry> entries = new ArrayList<>();
    if (!nodeEntities.isEmpty()) {
      List<Long> nodeIds = nodeEntities.stream().map(LyFcNode::getId).toList();
      List<LyFcActual> actualEntities =
          actualMapper.selectList(
              new LambdaQueryWrapper<LyFcActual>()
                  .in(LyFcActual::getNodeId, nodeIds)
                  .orderByAsc(LyFcActual::getHappened)
                  .orderByAsc(LyFcActual::getId));
      for (LyFcActual a : actualEntities) {
        entries.add(
            new ActualEntry(
                a.getId(),
                String.valueOf(a.getNodeId()),
                ActualKind.valueOf(a.getKind()),
                a.getHappened(),
                a.getAmount()));
      }
    }
    return new ContractAgg(id, contract, nodes, entries);
  }

  private void upsertEvent(long contractId, EventEdit edit) {
    if (edit.type() == null) throw new BusinessException("请选择事件类型");
    LyFcEvent existing =
        eventMapper.selectOne(
            new LambdaQueryWrapper<LyFcEvent>()
                .eq(LyFcEvent::getContractId, contractId)
                .eq(LyFcEvent::getSubproject, "")
                .eq(LyFcEvent::getType, edit.type().name())
                .last("LIMIT 1"));
    if (existing != null) {
      existing.setPlannedDate(edit.planned());
      existing.setActualDate(edit.actual());
      eventMapper.updateById(existing);
    } else {
      LyFcEvent entity = new LyFcEvent();
      entity.setContractId(contractId);
      entity.setSubproject("");
      entity.setType(edit.type().name());
      entity.setPlannedDate(edit.planned());
      entity.setActualDate(edit.actual());
      eventMapper.insert(entity);
    }
    if (edit.type() == EventType.SIGN && edit.planned() != null) {
      LyFcContract c = contractMapper.selectById(contractId);
      if (c != null) {
        c.setSignDate(edit.planned());
        contractMapper.updateById(c);
      }
    }
  }

  private long upsertNode(long contractId, Node n) {
    if (n.direction() == null || n.category() == null) throw new BusinessException("请选择收付方向与节点类型");
    String subproject = n.subproject() == null ? "" : n.subproject();
    Long id = parseId(n.id());
    LyFcNode existing = id == null ? null : nodeMapper.selectById(id);
    LyFcNode entity = existing != null ? existing : new LyFcNode();
    entity.setContractId(contractId);
    entity.setSubproject(subproject);
    entity.setDirection(n.direction().name());
    entity.setCategory(n.category().name());
    entity.setSeq(n.seq());
    entity.setBaseAmount(n.base());
    entity.setRatio(n.ratio());
    entity.setFixedAmount(n.fixed());
    entity.setEventType(n.eventType() == null ? null : n.eventType().name());
    entity.setInvoicePlannedDate(n.invoicePlanned());
    entity.setInvoiceActualDate(n.invoiceActual());
    entity.setTermMonths(n.termMonths());
    entity.setTermDays(n.termDays());
    entity.setWarrantyMonths(n.warrantyMonths());
    entity.setDueOverrideDate(n.dueOverride());
    if (existing != null) {
      nodeMapper.updateById(entity);
      return existing.getId();
    }
    nodeMapper.insert(entity);
    return entity.getId();
  }

  private Map<String, Ledger> ledgerBalances() {
    try {
      LyState state = stateMapper.selectById(1);
      if (state == null || state.getBatchId() == null) return Map.of();
      List<LyBalance> rows =
          balanceMapper.selectList(
              new LambdaQueryWrapper<LyBalance>().eq(LyBalance::getBatchId, state.getBatchId()));
      Map<String, Ledger> result = new LinkedHashMap<>();
      for (LyBalance b : rows) {
        result.put(b.getCode(), new Ledger(b.getCode(), b.getAmount(), b.getReceivable()));
      }
      return result;
    } catch (RuntimeException e) {
      return Map.of();
    }
  }

  private static Node toNode(LyFcNode r, String code) {
    return new Node(
        String.valueOf(r.getId()),
        code,
        r.getSubproject(),
        Direction.valueOf(r.getDirection()),
        Category.valueOf(r.getCategory()),
        r.getSeq() == null ? 0 : r.getSeq(),
        r.getBaseAmount(),
        r.getRatio(),
        r.getFixedAmount(),
        r.getEventType() == null ? null : EventType.valueOf(r.getEventType()),
        r.getInvoicePlannedDate(),
        r.getInvoiceActualDate(),
        r.getTermMonths(),
        r.getTermDays(),
        r.getWarrantyMonths(),
        r.getDueOverrideDate());
  }

  private static void copySetting(Setting s, LyFcSetting e) {
    e.setPrepayRatio(s.prepayRatio());
    e.setArrivalRatio(s.arrivalRatio());
    e.setAcceptanceRatio(s.acceptanceRatio());
    e.setWarrantyRatio(s.warrantyRatio());
    e.setAccountMonths(s.accountMonths());
    e.setWarrantyMonths(s.warrantyMonths());
    e.setDueSoonDays(s.dueSoonDays());
  }

  private static int dueVersion(LocalDate dueDate) {
    return (int) dueDate.toEpochDay();
  }

  private static int reminderPoint(long daysToDue, int dueSoonDays) {
    if (daysToDue < 0) return -1 - (int) ((Math.abs(daysToDue) - 1) / 7);
    if (daysToDue == 0) return 0;
    if (daysToDue <= 7) return 7;
    return Math.max(dueSoonDays, 8);
  }

  private static BigDecimal pendingReceive(ImportedContract ic) {
    Contract contract =
        new Contract(ic.code(), ic.name(), ic.amount(), ic.sign(), ic.arrival(), ic.acceptance());
    BigDecimal sum = null;
    for (Calculated c : ForecastCalculator.calculate(contract, ic.nodes(), List.of()))
      if (c.node().direction() == Direction.RECEIVE
          && c.remaining() != null
          && c.remaining().signum() != 0) sum = ForecastCalculator.plus(sum, c.remaining());
    return sum;
  }

  private static BigDecimal diff(BigDecimal a, BigDecimal b) {
    return a == null || b == null ? null : a.subtract(b);
  }

  private static List<Calculated> safeCalculate(ContractAgg agg) {
    try {
      return ForecastCalculator.calculate(agg.contract(), agg.nodes(), agg.actuals());
    } catch (BusinessException e) {
      return List.of();
    }
  }

  private static byte[] bytes(MultipartFile file) {
    if (file == null || file.isEmpty()) throw new BusinessException("请选择要导入的 Excel 文件");
    String name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
    if (!name.toLowerCase(Locale.ROOT).endsWith(".xlsx"))
      throw new BusinessException("仅支持 .xlsx 格式文件");
    try {
      return file.getBytes();
    } catch (IOException e) {
      throw new BusinessException("文件读取失败");
    }
  }

  private static BigDecimal nz(BigDecimal v) {
    return v == null ? BigDecimal.ZERO : v;
  }

  private static Long parseId(String id) {
    if (id == null || id.isBlank()) return null;
    try {
      return Long.parseLong(id.trim());
    } catch (NumberFormatException e) {
      return null;
    }
  }
}

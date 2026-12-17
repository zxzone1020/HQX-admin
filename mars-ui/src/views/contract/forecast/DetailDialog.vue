<script setup lang="ts">
import { onMounted, ref, computed } from 'vue'
import {
  NModal,
  NCard,
  NButton,
  NInput,
  NInputNumber,
  NSelect,
  NDatePicker,
  NForm,
  NFormItem,
  NTag,
  NSpace,
  NTooltip,
  NIcon,
  NPopconfirm,
  useMessage,
} from 'naive-ui'
import {
  AddOutline,
  ChevronDownOutline,
  ChevronForwardOutline,
  TrashOutline,
  HelpCircleOutline,
  SaveOutline,
} from '@vicons/ionicons5'
import { useUserStore } from '@/stores/user'
import {
  api,
  money,
  categories,
  categoryNames,
  directions,
  directionNames,
  eventTypes,
  eventNames,
  type Calculated,
  type Direction,
  type EventType,
  type Node,
  type Setting,
  type ActualKind,
} from '@/api/forecast'

const props = defineProps<{ code: string }>()
const emit = defineEmits<{ close: []; saved: [] }>()
const msg = useMessage()
const userStore = useUserStore()
const canEdit = computed(() => userStore.hasPermission('contract:forecast:edit'))

const directionOptions = directions.map((d) => ({ label: directionNames[d], value: d }))
const categoryOptions = categories.map((c) => ({ label: categoryNames[c], value: c }))
const eventOptions = eventTypes.map((t) => ({ label: eventNames[t], value: t }))
const actualOptions = [
  { label: '收款', value: 'RECEIPT' },
  { label: '付款', value: 'PAYMENT' },
  { label: '开票', value: 'INVOICE' },
]

interface RowItem {
  key: string
  node: Node
  calc: Calculated | null
  snapshot: string
}

const busy = ref(false)
const setting = ref<Setting>()
const name = ref('')
const amount = ref<number | null>(null)
const events = ref<Record<EventType, { planned: string | null; actual: string | null }>>({
  SIGN: { planned: null, actual: null },
  ARRIVAL: { planned: null, actual: null },
  ACCEPTANCE: { planned: null, actual: null },
})
const contractSnapshot = ref('')
const eventSnapshots = ref<Record<EventType, string>>({ SIGN: '', ARRIVAL: '', ACCEPTANCE: '' })
const rows = ref<RowItem[]>([])
const actuals = ref<{ id: string; nodeId: string; kind: ActualKind; date: string; amount: number }[]>([])
const actualInput = ref<Record<string, { kind: ActualKind; date: string | null; amount: number | null }>>({})
const activeFilter = ref<'ALL' | Direction>('ALL')
const expandedKeys = ref<Record<string, boolean>>({})

const defaultHint = computed(
  () =>
    `默认参数：预付 ${formatRatio(setting.value?.prepayRatio ?? 10)} · 到货 ${formatRatio(setting.value?.arrivalRatio ?? 30)} · 验收 ` +
    `${formatRatio(setting.value?.acceptanceRatio ?? 55)} · 质保 ${formatRatio(setting.value?.warrantyRatio ?? 5)} · 账期 ` +
    `${setting.value?.accountMonths ?? 2} 个月 · 质保期 ${setting.value?.warrantyMonths ?? 24} 个月`,
)

const dayOrNull = (v: string | null | undefined) => (v && v.length ? v : null)

function formatRatio(value: number | null | undefined) {
  if (value == null || Number.isNaN(Number(value))) return '—'
  const formatted = Number(value)
    .toFixed(2)
    .replace(/\.?0+$/, '')
  return `${formatted}%`
}

function formatCurrencyInput(value: number | null) {
  if (value == null) return ''
  return value.toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
}

function parseCurrencyInput(input: string) {
  const cleaned = input.replace(/,/g, '').trim()
  if (!cleaned) return null
  const parsed = Number(cleaned)
  return Number.isNaN(parsed) ? null : parsed
}

function serializeNode(node: Node) {
  return JSON.stringify({
    id: node.id,
    subproject: node.subproject ?? '',
    direction: node.direction,
    category: node.category,
    seq: node.seq,
    base: node.base ?? null,
    ratio: node.ratio ?? null,
    fixed: node.fixed ?? null,
    eventType: node.eventType ?? null,
    invoicePlanned: dayOrNull(node.invoicePlanned),
    invoiceActual: dayOrNull(node.invoiceActual),
    termMonths: node.termMonths ?? null,
    termDays: node.termDays ?? null,
    warrantyMonths: node.warrantyMonths ?? null,
    dueOverride: dayOrNull(node.dueOverride),
  })
}

function isRowDirty(row: RowItem) {
  return !row.node.id || serializeNode(row.node) !== row.snapshot
}

const contractDirty = computed(
  () =>
    JSON.stringify({ name: name.value, amount: amount.value ?? null }) !== contractSnapshot.value,
)

const dirtyEvents = computed(() =>
  eventTypes.filter(
    (type) =>
      JSON.stringify({
        planned: dayOrNull(events.value[type].planned),
        actual: dayOrNull(events.value[type].actual),
      }) !== eventSnapshots.value[type],
  ),
)

const dirtyRows = computed(() => rows.value.filter((row) => isRowDirty(row)))

const dirtyCount = computed(
  () => (contractDirty.value ? 1 : 0) + dirtyEvents.value.length + dirtyRows.value.length,
)

function effectiveRowAmount(row: RowItem) {
  if (row.node.fixed != null) return Number(row.node.fixed)
  if (row.calc?.amount != null && !isRowDirty(row)) return Number(row.calc.amount)
  const baseValue = row.node.base != null ? Number(row.node.base) : amount.value
  if (baseValue != null && row.node.ratio != null) {
    return Math.round(baseValue * Number(row.node.ratio)) / 100
  }
  return row.calc?.amount != null ? Number(row.calc.amount) : null
}

const receiveRows = computed(() => rows.value.filter((row) => row.node.direction === 'RECEIVE'))
const payRows = computed(() => rows.value.filter((row) => row.node.direction === 'PAY'))
const visibleRows = computed(() =>
  activeFilter.value === 'ALL'
    ? rows.value
    : rows.value.filter((row) => row.node.direction === activeFilter.value),
)

const overview = computed(() => {
  const groupMap = new Map<string, { label: string; ratio: number; amount: number }>()
  for (const row of receiveRows.value) {
    const rawName = (row.node.subproject ?? '').trim()
    const key = rawName || '__DEFAULT__'
    const label = rawName || '整体'
    const item = groupMap.get(key) ?? { label, ratio: 0, amount: 0 }
    item.ratio += Number(row.node.ratio ?? 0)
    item.amount += Number(effectiveRowAmount(row) ?? 0)
    groupMap.set(key, item)
  }
  const groups = Array.from(groupMap.values())
  const receiveRatio = receiveRows.value.reduce((sum, row) => sum + Number(row.node.ratio ?? 0), 0)
  const receiveAmount = receiveRows.value.reduce((sum, row) => sum + Number(effectiveRowAmount(row) ?? 0), 0)
  const warrantyAmount = receiveRows.value
    .filter((row) => row.node.category === 'WARRANTY')
    .reduce((sum, row) => sum + Number(effectiveRowAmount(row) ?? 0), 0)
  const receiveDone = receiveRows.value.reduce((sum, row) => sum + Number(row.calc?.received ?? 0), 0)
  const receivePending = receiveRows.value.reduce(
    (sum, row) => sum + Number(row.calc?.remaining ?? effectiveRowAmount(row) ?? 0),
    0,
  )
  const payPending = payRows.value.reduce(
    (sum, row) => sum + Number(row.calc?.remaining ?? effectiveRowAmount(row) ?? 0),
    0,
  )
  const multiSubproject = groups.length > 1
  const coverageRatio =
    amount.value != null && amount.value > 0 ? (receiveAmount / amount.value) * 100 : null
  const displayRatio = multiSubproject ? coverageRatio : receiveRatio
  return {
    groups,
    multiSubproject,
    receiveRatio,
    coverageRatio,
    displayRatio,
    receiveAmount,
    warrantyAmount,
    receiveDone,
    receivePending,
    payPending,
  }
})

const tableTotals = computed(() => {
  const subKeys = new Set(visibleRows.value.map((row) => (row.node.subproject ?? '').trim() || '__DEFAULT__'))
  const dirKeys = new Set(visibleRows.value.map((row) => row.node.direction))
  const ratio =
    subKeys.size <= 1 && dirKeys.size <= 1
      ? visibleRows.value.reduce((sum, row) => sum + Number(row.node.ratio ?? 0), 0)
      : null
  const totalAmount = visibleRows.value.reduce((sum, row) => sum + Number(effectiveRowAmount(row) ?? 0), 0)
  const received = visibleRows.value.reduce((sum, row) => sum + Number(row.calc?.received ?? 0), 0)
  const remaining = visibleRows.value.reduce(
    (sum, row) => sum + Number(row.calc?.remaining ?? effectiveRowAmount(row) ?? 0),
    0,
  )
  return { ratio, totalAmount, received, remaining }
})

const ratioSummary = computed<{ status: 'success' | 'warning' | 'error'; tag: string }>(() => {
  const { groups, multiSubproject, receiveRatio, receiveAmount } = overview.value
  if (!multiSubproject) {
    if (Math.abs(receiveRatio - 100) < 0.01) return { status: 'success', tag: '已配满' }
    return receiveRatio > 100.01
      ? { status: 'error', tag: '超过100%' }
      : { status: 'warning', tag: '未满100%' }
  }
  const hasOver = groups.some((g) => g.ratio > 100.01)
  const hasUnder = groups.some((g) => g.ratio < 99.99)
  if (hasOver) return { status: 'error', tag: '有子项超100%' }
  if (hasUnder) return { status: 'warning', tag: '有子项未满100%' }
  if (amount.value != null && amount.value > 0) {
    if (receiveAmount > amount.value + 0.01) return { status: 'error', tag: '超合同总额' }
    if (receiveAmount < amount.value - 0.01) return { status: 'warning', tag: '未达合同总额' }
  }
  return { status: 'success', tag: `${groups.length}个子项均满100%` }
})

const ratioStatus = computed(() => ratioSummary.value.status)

const subprojectRatioHint = computed(() => {
  if (!overview.value.multiSubproject) {
    return `收客户 ${receiveRows.value.length} 项 · 付供应商 ${payRows.value.length} 项`
  }
  return overview.value.groups.map((g) => `${g.label} ${formatRatio(g.ratio)}`).join(' · ')
})

function toggleExpand(key: string) {
  expandedKeys.value[key] = !expandedKeys.value[key]
}

function eventBadge(type: EventType) {
  if (events.value[type].actual) return { label: '已发生', type: 'success' as const }
  if (events.value[type].planned) return { label: '已计划', type: 'info' as const }
  return { label: '未填写', type: 'default' as const }
}

function termLabel(node: Node) {
  if (node.category === 'WARRANTY') {
    return `质保 ${node.warrantyMonths ?? setting.value?.warrantyMonths ?? 24} 个月`
  }
  if (node.termDays != null && node.termDays > 0) return `${node.termDays} 天`
  return `${node.termMonths ?? 0} 个月`
}

function rowSettled(row: RowItem) {
  return row.calc != null && row.calc.remaining != null && Number(row.calc.remaining) <= 0.005
}

async function load() {
  busy.value = true
  try {
    setting.value = await api.setting()
    const d = await api.detail(props.code)
    name.value = d.contract.name
    amount.value = d.contract.amount == null ? null : Number(d.contract.amount)
    contractSnapshot.value = JSON.stringify({ name: name.value, amount: amount.value })
    events.value = {
      SIGN: { planned: d.contract.sign?.planned ?? null, actual: d.contract.sign?.actual ?? null },
      ARRIVAL: {
        planned: d.contract.arrival?.planned ?? null,
        actual: d.contract.arrival?.actual ?? null,
      },
      ACCEPTANCE: {
        planned: d.contract.acceptance?.planned ?? null,
        actual: d.contract.acceptance?.actual ?? null,
      },
    }
    eventSnapshots.value = {
      SIGN: JSON.stringify(events.value.SIGN),
      ARRIVAL: JSON.stringify(events.value.ARRIVAL),
      ACCEPTANCE: JSON.stringify(events.value.ACCEPTANCE),
    }
    rows.value = d.calculated.map((c) => {
      const cloned: Node = JSON.parse(JSON.stringify(c.node))
      return {
        key: cloned.id ?? `new-${cloned.seq}`,
        node: cloned,
        calc: c,
        snapshot: serializeNode(cloned),
      }
    })
    actuals.value = d.actuals.map((a) => ({ ...a }))
    const inputs: Record<string, { kind: ActualKind; date: string | null; amount: number | null }> = {}
    for (const r of rows.value)
      if (r.node.id)
        inputs[r.node.id] = {
          kind: r.node.direction === 'PAY' ? 'PAYMENT' : 'RECEIPT',
          date: null,
          amount: null,
        }
    actualInput.value = inputs
  } catch (e) {
    msg.error(e instanceof Error ? e.message : '加载失败')
  } finally {
    busy.value = false
  }
}

async function saveAll() {
  if (dirtyCount.value === 0) {
    msg.info('暂无需要保存的更改')
    return
  }
  busy.value = true
  try {
    if (contractDirty.value) {
      await api.saveContract(props.code, {
        name: name.value,
        amount: amount.value,
        sign: dayOrNull(events.value.SIGN.planned),
      })
    }
    for (const type of dirtyEvents.value) {
      await api.saveEvent(props.code, {
        type,
        planned: dayOrNull(events.value[type].planned),
        actual: dayOrNull(events.value[type].actual),
      })
    }
    for (const row of dirtyRows.value) {
      if (row.node.category === 'WARRANTY' && row.node.warrantyMonths == null) {
        row.node.warrantyMonths = setting.value?.warrantyMonths ?? 24
      }
      await api.saveNode(props.code, row.node)
    }
    msg.success('全部更改已保存')
    await load()
    emit('saved')
  } catch (e) {
    msg.error(e instanceof Error ? e.message : '保存失败')
  } finally {
    busy.value = false
  }
}

async function deleteCurrentContract() {
  busy.value = true
  try {
    await api.deleteContract(props.code)
    msg.success(`合同 ${props.code} 已删除`)
    emit('saved')
    emit('close')
  } catch (e: unknown) {
    msg.error((e as { message?: string })?.message || '删除失败')
  } finally {
    busy.value = false
  }
}

function addNode() {
  const seq = rows.value.reduce((m, r) => Math.max(m, r.node.seq), 0) + 1
  const direction: Direction = activeFilter.value === 'PAY' ? 'PAY' : 'RECEIVE'
  const key = `new-${seq}-${Date.now()}`
  rows.value.push({
    key,
    node: {
      id: null,
      contractCode: props.code,
      subproject: '',
      direction,
      category: 'ACCEPTANCE',
      seq,
      base: null,
      ratio: null,
      fixed: null,
      eventType: 'ACCEPTANCE',
      invoicePlanned: null,
      invoiceActual: null,
      termMonths: setting.value?.accountMonths ?? 2,
      termDays: null,
      warrantyMonths: null,
      dueOverride: null,
    },
    calc: null,
    snapshot: '',
  })
  expandedKeys.value[key] = true
}

async function removeNode(row: RowItem) {
  if (!row.node.id) {
    const i = rows.value.findIndex((r) => r.key === row.key)
    if (i >= 0) rows.value.splice(i, 1)
    delete expandedKeys.value[row.key]
    return
  }
  busy.value = true
  try {
    await api.deleteNode(row.node.id)
    msg.success('节点已删除')
    await load()
    emit('saved')
  } finally {
    busy.value = false
  }
}

function nodeActuals(id: string | null) {
  return id ? actuals.value.filter((a) => a.nodeId === id) : []
}

async function addActual(row: RowItem) {
  const id = row.node.id
  const input = id ? actualInput.value[id] : undefined
  if (!id || !input || !input.date || !input.amount) {
    msg.warning('请先保存节点，再填写实际日期和金额')
    return
  }
  busy.value = true
  try {
    await api.addActual(id, { kind: input.kind, date: input.date, amount: input.amount })
    msg.success('实绩已登记')
    input.date = null
    input.amount = null
    await load()
    emit('saved')
  } finally {
    busy.value = false
  }
}

async function removeActual(id: string) {
  busy.value = true
  try {
    await api.deleteActual(id)
    await load()
    emit('saved')
  } finally {
    busy.value = false
  }
}

function onCategory(row: RowItem) {
  if (row.node.category === 'WARRANTY') {
    row.node.eventType = 'ACCEPTANCE'
    if (row.node.warrantyMonths == null) row.node.warrantyMonths = setting.value?.warrantyMonths ?? 24
  }
}

onMounted(load)
</script>
<template>
  <n-modal :show="true" @update:show="(v) => !v && !busy && emit('close')">
    <n-card class="dialog" closable :bordered="false" @close="!busy && emit('close')">
      <template #header>
        <div class="dialog-header">
          <n-tag size="small" type="primary" :bordered="false" class="code-tag">{{ code }}</n-tag>
          <span class="dialog-title">收付款预测</span>
          <n-tooltip trigger="hover" placement="bottom-start">
            <template #trigger>
              <n-icon :component="HelpCircleOutline" class="help-icon" />
            </template>
            {{ defaultHint }}
          </n-tooltip>
        </div>
      </template>

      <div class="dialog-body">
        <!-- 合同主信息 -->
        <n-form label-placement="top" :show-feedback="false" size="small">
          <div class="contract-bar">
            <n-form-item label="合同名称">
              <n-input v-model:value="name" placeholder="请输入合同名称" />
            </n-form-item>
            <n-form-item label="合同金额（含税，元）">
              <n-input-number
                v-model:value="amount"
                :min="0"
                :precision="2"
                :show-button="false"
                :format="formatCurrencyInput"
                :parse="parseCurrencyInput"
                placeholder="0.00"
                style="width: 100%"
              />
            </n-form-item>
          </div>
        </n-form>

        <!-- 4 格概览汇总 -->
        <div class="kpi-grid">
          <div class="kpi-card">
            <div class="kpi-label">
              {{ overview.multiSubproject ? '客户收款拆分覆盖率' : '客户收款已拆比例' }}
            </div>
            <div class="kpi-value-row">
              <strong class="kpi-value" :class="'is-' + ratioStatus">
                {{ formatRatio(overview.displayRatio) }}
              </strong>
              <n-tag size="tiny" :bordered="false" :type="ratioStatus">
                {{ ratioSummary.tag }}
              </n-tag>
            </div>
            <div class="kpi-sub" :title="subprojectRatioHint">{{ subprojectRatioHint }}</div>
          </div>
          <div class="kpi-card">
            <div class="kpi-label">客户应收合计</div>
            <strong class="kpi-value">¥ {{ money(overview.receiveAmount) }}</strong>
            <div class="kpi-sub">其中质保金 ¥ {{ money(overview.warrantyAmount) }}</div>
          </div>
          <div class="kpi-card">
            <div class="kpi-label">已核销实收</div>
            <strong class="kpi-value is-success">¥ {{ money(overview.receiveDone) }}</strong>
            <div class="kpi-sub">按实绩登记自动扣减</div>
          </div>
          <div class="kpi-card">
            <div class="kpi-label">剩余待收</div>
            <strong class="kpi-value">¥ {{ money(overview.receivePending) }}</strong>
            <div class="kpi-sub">
              {{ payRows.length ? `供应商待付 ¥ ${money(overview.payPending)}` : '暂无供应商付款节点' }}
            </div>
          </div>
        </div>

        <!-- 关键事件日期：3 列横排 -->
        <div class="section">
          <div class="section-head">
            <div class="section-title-group">
              <span class="section-title">事件日期</span>
              <n-tooltip trigger="hover" placement="right">
                <template #trigger>
                  <n-icon :component="HelpCircleOutline" class="help-icon" />
                </template>
                质保到期 = 验收日（实际优先）+ 质保期；实际未填时按预计验收生成，仅标注为预计。
              </n-tooltip>
            </div>
          </div>
          <div class="event-grid">
            <div class="event-card" v-for="t in eventTypes" :key="t">
              <div class="event-card-head">
                <span class="event-name">{{ eventNames[t] }}</span>
                <n-tag size="tiny" :bordered="false" :type="eventBadge(t).type">{{ eventBadge(t).label }}</n-tag>
              </div>
              <div class="event-inputs">
                <div class="date-field">
                  <label>预计</label>
                  <n-date-picker
                    v-model:formatted-value="events[t].planned"
                    type="date"
                    size="small"
                    value-format="yyyy-MM-dd"
                    clearable
                    placeholder="选择预计日期"
                    style="width: 100%"
                  />
                </div>
                <div class="date-field">
                  <label>实际</label>
                  <n-date-picker
                    v-model:formatted-value="events[t].actual"
                    type="date"
                    size="small"
                    value-format="yyyy-MM-dd"
                    clearable
                    placeholder="选择实际日期"
                    style="width: 100%"
                  />
                </div>
              </div>
            </div>
          </div>
        </div>

        <!-- 收付款节点：紧凑表格 + 展开编辑 -->
        <div class="section">
          <div class="section-head">
            <div class="section-title-group">
              <span class="section-title">收付款节点</span>
              <div class="filter-tabs">
                <button
                  type="button"
                  class="filter-tab"
                  :class="{ active: activeFilter === 'ALL' }"
                  @click="activeFilter = 'ALL'"
                >
                  全部 <span>{{ rows.length }}</span>
                </button>
                <button
                  type="button"
                  class="filter-tab"
                  :class="{ active: activeFilter === 'RECEIVE' }"
                  @click="activeFilter = 'RECEIVE'"
                >
                  收客户 <span>{{ receiveRows.length }}</span>
                </button>
                <button
                  type="button"
                  class="filter-tab"
                  :class="{ active: activeFilter === 'PAY' }"
                  @click="activeFilter = 'PAY'"
                >
                  付供应商 <span>{{ payRows.length }}</span>
                </button>
              </div>
            </div>
            <n-button size="small" dashed type="primary" @click="addNode">
              <template #icon><n-icon :component="AddOutline" /></template>
              增加节点
            </n-button>
          </div>

          <div v-if="visibleRows.length" class="node-table-wrap">
            <table class="node-table">
              <thead>
                <tr>
                  <th style="width: 36px"></th>
                  <th style="min-width: 148px">节点与方向</th>
                  <th class="num" style="width: 76px">比例</th>
                  <th class="num" style="width: 118px">金额（元）</th>
                  <th style="width: 112px">预计开票</th>
                  <th style="width: 96px">账期 / 质保</th>
                  <th style="width: 116px">生效到期日</th>
                  <th class="num" style="width: 136px">已核销 / 待收付</th>
                  <th class="ops" style="width: 92px">操作</th>
                </tr>
              </thead>
              <tbody>
                <template v-for="(row, index) in visibleRows" :key="row.key">
                  <tr
                    class="node-row"
                    :class="{ expanded: expandedKeys[row.key], dirty: isRowDirty(row) }"
                    @click="toggleExpand(row.key)"
                  >
                    <td class="expand-cell">
                      <n-icon
                        :component="expandedKeys[row.key] ? ChevronDownOutline : ChevronForwardOutline"
                        class="expand-icon"
                      />
                    </td>
                    <td>
                      <div class="node-label-cell">
                        <span class="node-idx">{{ index + 1 }}</span>
                        <n-tag
                          size="tiny"
                          :bordered="false"
                          :type="row.node.direction === 'RECEIVE' ? 'info' : 'warning'"
                        >
                          {{ directionNames[row.node.direction] }}
                        </n-tag>
                        <span class="node-cat">{{ categoryNames[row.node.category] }}</span>
                        <span v-if="isRowDirty(row)" class="dirty-dot" title="未保存更改" />
                      </div>
                    </td>
                    <td class="num">{{ formatRatio(row.node.ratio) }}</td>
                    <td class="num strong">{{ money(effectiveRowAmount(row)) }}</td>
                    <td class="mono">{{ row.node.invoicePlanned ?? '—' }}</td>
                    <td>{{ termLabel(row.node) }}</td>
                    <td class="mono">
                      <span>{{ row.calc?.due ?? '—' }}</span>
                      <span
                        v-if="row.node.dueOverride && row.calc?.ruleDue && row.node.dueOverride !== row.calc.ruleDue"
                        class="override-pill"
                        :title="'规则到期日：' + row.calc.ruleDue"
                      >
                        已调
                      </span>
                    </td>
                    <td class="num">
                      <div class="settle-cell">
                        <span v-if="rowSettled(row)" class="status-settled">已结清</span>
                        <span v-else class="status-pending">{{ money(row.calc?.remaining ?? effectiveRowAmount(row)) }}</span>
                        <span class="settle-sub">已核销 {{ money(row.calc?.received ?? 0) }}</span>
                      </div>
                    </td>
                    <td class="ops" @click.stop>
                      <n-button size="tiny" text type="primary" @click="toggleExpand(row.key)">
                        {{ expandedKeys[row.key] ? '收起' : '编辑' }}
                      </n-button>
                      <n-popconfirm @positive-click="removeNode(row)">
                        <template #trigger>
                          <n-button size="tiny" text type="error" :disabled="busy" style="margin-left: 8px">
                            <template #icon><n-icon :component="TrashOutline" /></template>
                          </n-button>
                        </template>
                        确认删除该节点？
                      </n-popconfirm>
                    </td>
                  </tr>

                  <!-- 展开编辑与实绩登记区 -->
                  <tr v-if="expandedKeys[row.key]" class="expand-panel-row">
                    <td colspan="9">
                      <div class="expand-panel">
                        <n-form label-placement="top" :show-feedback="false" size="small">
                          <div class="edit-grid">
                            <n-form-item label="方向">
                              <n-select v-model:value="row.node.direction" :options="directionOptions" />
                            </n-form-item>
                            <n-form-item label="节点类型">
                              <n-select
                                v-model:value="row.node.category"
                                :options="categoryOptions"
                                @update:value="onCategory(row)"
                              />
                            </n-form-item>
                            <n-form-item label="比例（%）">
                              <n-input-number
                                v-model:value="row.node.ratio"
                                :min="0"
                                :max="100"
                                :precision="2"
                                :show-button="false"
                                placeholder="例如 30"
                                style="width: 100%"
                              />
                            </n-form-item>
                            <n-form-item label="触发事件">
                              <n-select
                                v-model:value="row.node.eventType"
                                :options="eventOptions"
                                clearable
                                placeholder="可不选"
                              />
                            </n-form-item>
                            <n-form-item label="预计开票日">
                              <n-date-picker
                                v-model:formatted-value="row.node.invoicePlanned"
                                type="date"
                                value-format="yyyy-MM-dd"
                                clearable
                                style="width: 100%"
                              />
                            </n-form-item>
                            <n-form-item label="账期（月）">
                              <n-input-number
                                v-model:value="row.node.termMonths"
                                :min="0"
                                :max="60"
                                :show-button="false"
                                style="width: 100%"
                              />
                            </n-form-item>
                            <n-form-item v-if="row.node.category === 'WARRANTY'" label="质保期（月）">
                              <n-input-number
                                v-model:value="row.node.warrantyMonths"
                                :min="0"
                                :max="120"
                                :show-button="false"
                                style="width: 100%"
                              />
                            </n-form-item>
                            <n-form-item label="人工预计日">
                              <n-date-picker
                                v-model:formatted-value="row.node.dueOverride"
                                type="date"
                                value-format="yyyy-MM-dd"
                                clearable
                                placeholder="默认按规则推算"
                                style="width: 100%"
                              />
                            </n-form-item>
                          </div>
                        </n-form>

                        <div class="rule-strip">
                          <span>规则到期日：<b>{{ row.calc?.ruleDue ?? '保存后计算' }}</b></span>
                          <span>生效到期日：<b>{{ row.calc?.due ?? '保存后计算' }}</b></span>
                          <span>已核销：<b>¥ {{ money(row.calc?.received ?? 0) }}</b></span>
                          <span>待收付：<b>¥ {{ money(row.calc?.remaining ?? effectiveRowAmount(row)) }}</b></span>
                        </div>

                        <div v-if="row.node.id" class="actual-box">
                          <div class="actual-bar">
                            <span class="actual-title">登记实绩</span>
                            <n-select
                              v-model:value="actualInput[row.node.id].kind"
                              :options="actualOptions"
                              style="width: 92px"
                              size="small"
                            />
                            <n-date-picker
                              v-model:formatted-value="actualInput[row.node.id].date"
                              type="date"
                              value-format="yyyy-MM-dd"
                              size="small"
                              placeholder="实际日期"
                              style="width: 140px"
                            />
                            <n-input-number
                              v-model:value="actualInput[row.node.id].amount"
                              :min="0.01"
                              :precision="2"
                              :show-button="false"
                              placeholder="实际金额"
                              size="small"
                              style="width: 136px"
                            />
                            <n-button size="small" secondary type="primary" :loading="busy" @click="addActual(row)">
                              登记
                            </n-button>
                          </div>
                          <div v-if="nodeActuals(row.node.id).length" class="actual-list">
                            <div v-for="a in nodeActuals(row.node.id)" :key="a.id" class="actual-item">
                              <span>
                                {{ a.date }} · {{ actualOptions.find((o) => o.value === a.kind)?.label }} ·
                                <b>¥ {{ money(a.amount) }}</b>
                              </span>
                              <n-popconfirm @positive-click="removeActual(a.id)">
                                <template #trigger>
                                  <n-button size="tiny" text type="error">移除</n-button>
                                </template>
                                确认移除该条实绩？
                              </n-popconfirm>
                            </div>
                          </div>
                        </div>
                        <div v-else class="new-node-tip">新增节点点击底部“保存全部”后，即可在此登记实际开票与收付款。</div>
                      </div>
                    </td>
                  </tr>
                </template>
              </tbody>
              <tfoot>
                <tr class="total-row">
                  <td></td>
                  <td><strong>合计（{{ visibleRows.length }} 项）</strong></td>
                  <td class="num">
                    <strong>{{ tableTotals.ratio == null ? '分项' : formatRatio(tableTotals.ratio) }}</strong>
                  </td>
                  <td class="num"><strong>{{ money(tableTotals.totalAmount) }}</strong></td>
                  <td colspan="3"></td>
                  <td class="num">
                    <div class="settle-cell">
                      <strong>{{ money(tableTotals.remaining) }}</strong>
                      <span class="settle-sub">已核销 {{ money(tableTotals.received) }}</span>
                    </div>
                  </td>
                  <td></td>
                </tr>
              </tfoot>
            </table>
          </div>
          <div v-else class="empty-nodes">当前分类下暂无节点，可点击右上角“增加节点”。</div>
        </div>
      </div>

      <template #footer>
        <div class="dialog-footer">
          <div class="footer-left">
            <n-popconfirm
              v-if="canEdit"
              positive-text="确认删除"
              negative-text="取消"
              @positive-click="deleteCurrentContract"
            >
              <template #trigger>
                <n-button size="small" type="error" quaternary :disabled="busy">
                  <template #icon><n-icon :component="TrashOutline" /></template>
                  删除合同
                </n-button>
              </template>
              确认删除合同 {{ props.code }} 及其全部节点与实绩记录？
            </n-popconfirm>
            <span class="dirty-status" :class="{ active: dirtyCount > 0 }">
              {{ dirtyCount > 0 ? `有 ${dirtyCount} 项未保存更改` : '所有内容已是最新状态' }}
            </span>
          </div>
          <n-space :size="10">
            <n-button :disabled="busy" @click="emit('close')">关闭</n-button>
            <n-button type="primary" :loading="busy" :disabled="dirtyCount === 0" @click="saveAll">
              <template #icon><n-icon :component="SaveOutline" /></template>
              保存全部
            </n-button>
          </n-space>
        </div>
      </template>
    </n-card>
  </n-modal>
</template>
<style scoped>
.dialog {
  width: min(1100px, 96vw);
  max-height: 88vh;
  display: flex;
  flex-direction: column;
  border-radius: 12px;
}
.dialog :deep(.n-card__content) {
  overflow-y: auto;
  padding-top: 8px;
  padding-bottom: 16px;
}
.dialog :deep(.n-card__footer) {
  border-top: 1px solid var(--n-border-color, #efeff5);
  padding: 12px 24px;
}
.dialog-header {
  display: flex;
  align-items: center;
  gap: 8px;
}
.code-tag {
  font-weight: 600;
  font-variant-numeric: tabular-nums;
}
.dialog-title {
  font-size: 16px;
  font-weight: 600;
}
.help-icon {
  font-size: 16px;
  color: var(--n-text-color-3, #909399);
  cursor: pointer;
}
.dialog-body {
  display: flex;
  flex-direction: column;
  gap: 16px;
}
.contract-bar {
  display: grid;
  grid-template-columns: minmax(0, 2.3fr) minmax(0, 1fr);
  gap: 12px 16px;
}
.kpi-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 12px;
}
.kpi-card {
  padding: 12px 14px;
  border-radius: 8px;
  border: 1px solid var(--n-border-color, #ebedf0);
  background: var(--n-action-color, #f8fafc);
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.kpi-label {
  font-size: 12px;
  color: var(--n-text-color-3, #6b7280);
}
.kpi-value-row {
  display: flex;
  align-items: center;
  gap: 8px;
}
.kpi-value {
  font-size: 18px;
  font-weight: 600;
  line-height: 1.3;
  font-variant-numeric: tabular-nums;
}
.kpi-value.is-success {
  color: #18a058;
}
.kpi-value.is-warning {
  color: #d97706;
}
.kpi-value.is-error {
  color: #d03050;
}
.kpi-sub {
  font-size: 12px;
  color: var(--n-text-color-3, #909399);
  font-variant-numeric: tabular-nums;
}
.section {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.section-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}
.section-title-group {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}
.section-title {
  font-size: 14px;
  font-weight: 600;
  color: var(--n-text-color-1, #1f2937);
}
.event-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 12px;
}
.event-card {
  border: 1px solid var(--n-border-color, #ebedf0);
  border-radius: 8px;
  padding: 10px 12px;
  background: var(--n-action-color, #fafbfc);
}
.event-card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 8px;
}
.event-name {
  font-weight: 600;
  font-size: 13px;
}
.event-inputs {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px;
}
.date-field {
  display: grid;
  gap: 4px;
}
.date-field label {
  font-size: 11px;
  color: var(--n-text-color-3, #6b7280);
}
.filter-tabs {
  display: inline-flex;
  padding: 2px;
  border-radius: 6px;
  background: var(--n-action-color, #f1f5f9);
  gap: 2px;
}
.filter-tab {
  border: none;
  background: transparent;
  padding: 4px 10px;
  border-radius: 5px;
  font-size: 12px;
  color: var(--n-text-color-2, #4b5563);
  cursor: pointer;
  transition: all 0.15s ease;
}
.filter-tab span {
  margin-left: 3px;
  opacity: 0.7;
  font-variant-numeric: tabular-nums;
}
.filter-tab.active {
  background: var(--n-card-color, #ffffff);
  color: var(--n-text-color-1, #111827);
  font-weight: 600;
  box-shadow: 0 1px 2px rgba(15, 23, 42, 0.08);
}
.node-table-wrap {
  border: 1px solid var(--n-border-color, #ebedf0);
  border-radius: 8px;
  overflow-x: auto;
}
.node-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 13px;
}
.node-table th {
  text-align: left;
  font-weight: 600;
  font-size: 12px;
  color: var(--n-text-color-2, #4b5563);
  background: var(--n-action-color, #f8fafc);
  padding: 9px 10px;
  border-bottom: 1px solid var(--n-border-color, #ebedf0);
  white-space: nowrap;
}
.node-table td {
  padding: 10px;
  border-bottom: 1px solid var(--n-border-color, #f0f1f3);
  vertical-align: middle;
}
.node-table th.num,
.node-table td.num {
  text-align: right;
  font-variant-numeric: tabular-nums;
}
.node-table th.ops,
.node-table td.ops {
  text-align: center;
  white-space: nowrap;
}
.node-row {
  cursor: pointer;
  transition: background 0.12s ease;
}
.node-row:hover {
  background: var(--n-hover-color, #f8fafc);
}
.node-row.expanded {
  background: var(--n-action-color, #f4f7fb);
}
.expand-cell {
  text-align: center;
  color: var(--n-text-color-3, #909399);
}
.expand-icon {
  font-size: 14px;
  vertical-align: middle;
}
.node-label-cell {
  display: flex;
  align-items: center;
  gap: 6px;
}
.node-idx {
  width: 18px;
  font-size: 12px;
  color: var(--n-text-color-3, #909399);
  font-variant-numeric: tabular-nums;
}
.node-cat {
  font-weight: 500;
}
.dirty-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #f0a020;
  display: inline-block;
}
.strong {
  font-weight: 600;
}
.mono {
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}
.override-pill {
  margin-left: 4px;
  padding: 1px 5px;
  border-radius: 4px;
  font-size: 11px;
  background: rgba(240, 160, 32, 0.14);
  color: #b45309;
}
.settle-cell {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  line-height: 1.25;
}
.status-settled {
  color: #18a058;
  font-weight: 600;
  font-size: 12px;
}
.status-pending {
  font-weight: 600;
}
.settle-sub {
  font-size: 11px;
  color: var(--n-text-color-3, #909399);
}
.expand-panel-row td {
  padding: 0;
  background: var(--n-action-color, #f8fafc);
}
.expand-panel {
  padding: 14px 16px;
  border-left: 3px solid var(--n-primary-color, #18a058);
}
.edit-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 8px 14px;
}
.rule-strip {
  display: flex;
  flex-wrap: wrap;
  gap: 8px 22px;
  background: rgba(24, 160, 88, 0.08);
  color: #166534;
  border-radius: 6px;
  padding: 8px 12px;
  margin-top: 10px;
  font-size: 12px;
}
.rule-strip b {
  font-variant-numeric: tabular-nums;
}
.actual-box {
  margin-top: 12px;
  padding-top: 12px;
  border-top: 1px dashed var(--n-border-color, #dcdfe6);
}
.actual-bar {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.actual-title {
  font-size: 12px;
  font-weight: 600;
  color: var(--n-text-color-2, #4b5563);
}
.actual-list {
  display: grid;
  gap: 6px;
  margin-top: 8px;
}
.actual-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 6px 10px;
  border-radius: 6px;
  background: var(--n-card-color, #ffffff);
  border: 1px solid var(--n-border-color, #ebedf0);
  font-size: 12px;
}
.new-node-tip {
  margin-top: 10px;
  font-size: 12px;
  color: var(--n-text-color-3, #909399);
}
.total-row td {
  background: var(--n-action-color, #f8fafc);
  border-bottom: none;
  border-top: 1px solid var(--n-border-color, #dcdfe6);
}
.empty-nodes {
  padding: 24px;
  text-align: center;
  font-size: 13px;
  color: var(--n-text-color-3, #909399);
  border: 1px dashed var(--n-border-color, #dcdfe6);
  border-radius: 8px;
}
.dialog-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}
.footer-left {
  display: flex;
  align-items: center;
  gap: 12px;
}
.dirty-status {
  font-size: 12px;
  color: var(--n-text-color-3, #909399);
}
.dirty-status.active {
  color: #d97706;
  font-weight: 500;
}
@media (max-width: 900px) {
  .contract-bar,
  .kpi-grid,
  .event-grid,
  .edit-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
</style>

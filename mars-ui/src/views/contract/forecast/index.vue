<script setup lang="ts">
import { onMounted, ref, computed, h } from 'vue'
import { useRoute } from 'vue-router'
import { useMessage, NTag, NText, NButton, NIcon, NPopconfirm, NSpace, type DataTableColumns } from 'naive-ui'
import { AddOutline, RefreshOutline, CloudUploadOutline, SettingsOutline, SearchOutline, MailOutline } from '@vicons/ionicons5'
import { useUserStore } from '@/stores/user'
import {
  api,
  money,
  statusNames,
  categoryNames,
  type ContractSummary,
  type MonthlyBucket,
  type Warranty,
  type WarrantyStatus,
  type ContractReconcile,
} from '@/api/forecast'
import DetailDialog from './DetailDialog.vue'
import ImportDialog from './ImportDialog.vue'
import SettingsDialog from './SettingsDialog.vue'
import CreateContractDialog from './CreateContractDialog.vue'

const month = ref(new Date().toISOString().slice(0, 7))
const contracts = ref<ContractSummary[]>([])
const buckets = ref<MonthlyBucket[]>([])
const warranties = ref<Warranty[]>([])
const reconcile = ref<ContractReconcile[]>([])
const busy = ref(false)
const failure = ref('')
const detail = ref('')
const showImport = ref(false)
const showSettings = ref(false)
const showCreate = ref(false)
const activeTab = ref<'contracts' | 'warranties' | 'reconcile'>('contracts')
const contractKeyword = ref('')
const contractFilter = ref<'ALL' | 'PENDING' | 'URGENT'>('ALL')
const warrantyKeyword = ref('')
const warrantyFilter = ref<'ALL' | 'ALERT' | 'IN_WARRANTY' | 'PENDING' | 'SETTLED'>('ALL')
const reconcileKeyword = ref('')
const onlyReconcileDiff = ref(false)

const msg = useMessage()
const route = useRoute()
const user = useUserStore()
const canImport = computed(() => user.hasPermission('contract:forecast:import'))
const canEdit = computed(() => user.hasPermission('contract:forecast:edit'))
const canRemind = computed(() => user.hasPermission('contract:forecast:remind'))
const reminding = ref(false)

const todayStr = new Date().toISOString().slice(0, 10)

function daysFromToday(dateStr: string | null): number | null {
  if (!dateStr) return null
  const target = new Date(dateStr + 'T00:00:00')
  const today = new Date(todayStr + 'T00:00:00')
  if (Number.isNaN(target.getTime())) return null
  return Math.round((target.getTime() - today.getTime()) / 86400000)
}

function dueBadge(dateStr: string | null): { label: string; type: 'error' | 'warning' } | null {
  const diff = daysFromToday(dateStr)
  if (diff == null) return null
  if (diff < 0) return { label: `逾期${Math.abs(diff)}天`, type: 'error' }
  if (diff === 0) return { label: '今日到期', type: 'error' }
  if (diff <= 30) return { label: `${diff}天内`, type: 'warning' }
  return null
}

const totals = computed(() => {
  let amount = 0
  let receive: number | null = null
  let pay: number | null = null
  let payCount = 0
  for (const c of contracts.value) {
    if (c.amount != null) amount += Number(c.amount)
    if (c.pendingReceive != null) receive = (receive ?? 0) + Number(c.pendingReceive)
    if (c.pendingPay != null && Number(c.pendingPay) !== 0) {
      pay = (pay ?? 0) + Number(c.pendingPay)
      payCount += 1
    }
  }
  const collectedRate =
    amount > 0 && receive != null ? Math.max(0, Math.min(100, Math.round(((amount - receive) / amount) * 100))) : null
  return { amount, receive, pay, payCount, collectedRate }
})

const warrantyAlertCount = computed(
  () =>
    warranties.value.filter(
      (w) => w.status === 'OVERDUE' || w.status === 'PARTIAL_OVERDUE' || w.status === 'DUE_TODAY' || w.status === 'DUE_SOON'
    ).length
)

const reconcileDiffCount = computed(
  () => reconcile.value.filter((r) => nonzero(r.amountDiff) || nonzero(r.receiveDiff)).length
)

const filteredContracts = computed(() => {
  const kw = contractKeyword.value.trim().toLowerCase()
  return contracts.value.filter((c) => {
    if (kw && !c.code.toLowerCase().includes(kw) && !(c.name || '').toLowerCase().includes(kw)) return false
    if (contractFilter.value === 'PENDING') return c.pendingReceive != null && Number(c.pendingReceive) > 0
    if (contractFilter.value === 'URGENT') {
      const diff = daysFromToday(c.nearestDue)
      return diff != null && diff <= 30
    }
    return true
  })
})

const filteredWarranties = computed(() => {
  const kw = warrantyKeyword.value.trim().toLowerCase()
  return warranties.value.filter((w) => {
    const code = (w.node?.contractCode || '').toLowerCase()
    if (kw && !code.includes(kw)) return false
    if (warrantyFilter.value === 'ALERT') {
      return w.status === 'OVERDUE' || w.status === 'PARTIAL_OVERDUE' || w.status === 'DUE_TODAY' || w.status === 'DUE_SOON'
    }
    if (warrantyFilter.value === 'IN_WARRANTY') return w.status === 'IN_WARRANTY'
    if (warrantyFilter.value === 'PENDING') return w.status === 'PENDING_ACCEPTANCE' || w.status === 'DATA_MISSING'
    if (warrantyFilter.value === 'SETTLED') return w.status === 'SETTLED'
    return true
  })
})

const filteredReconcile = computed(() => {
  const kw = reconcileKeyword.value.trim().toLowerCase()
  return reconcile.value.filter((r) => {
    if (kw && !r.code.toLowerCase().includes(kw)) return false
    if (onlyReconcileDiff.value) return nonzero(r.amountDiff) || nonzero(r.receiveDiff)
    return true
  })
})

function tagType(status: WarrantyStatus) {
  if (status === 'OVERDUE' || status === 'PARTIAL_OVERDUE' || status === 'DUE_TODAY') return 'error'
  if (status === 'DUE_SOON' || status === 'PENDING_ACCEPTANCE') return 'warning'
  if (status === 'SETTLED') return 'success'
  if (status === 'DATA_MISSING') return 'info'
  return 'default'
}
function nonzero(v: number | null) {
  return v != null && Number(v) !== 0
}
function sumField<T>(rows: T[], getter: (row: T) => number | null): number | null {
  let total: number | null = null
  for (const row of rows) {
    const val = getter(row)
    if (val != null) total = (total ?? 0) + Number(val)
  }
  return total
}

async function load() {
  busy.value = true
  failure.value = ''
  try {
    const [c, m, w, rc] = await Promise.all([
      api.contracts(),
      api.monthly(month.value, 2),
      api.warranties(),
      api.reconcile(),
    ])
    contracts.value = c
    buckets.value = m
    warranties.value = w
    reconcile.value = rc
  } catch (e) {
    failure.value = e instanceof Error ? e.message : '加载失败'
  } finally {
    busy.value = false
  }
}
function open(code: string) {
  detail.value = code
}
function saved() {
  msg.success('已保存')
  load()
}

async function sendWarrantyRemind() {
  reminding.value = true
  try {
    const res = await api.sendWarrantyReminder(true)
    if (res.sent) msg.success(res.message)
    else msg.info(res.message)
  } catch (e) {
    msg.error(e instanceof Error ? e.message : '发送提醒失败')
  } finally {
    reminding.value = false
  }
}

const contractColumns: DataTableColumns<ContractSummary> = [
  {
    title: '序号',
    key: 'idx',
    width: 58,
    align: 'center',
    render: (_r, i) => h('span', { class: 'cell-index' }, i + 1),
  },
  {
    title: '销售合同',
    key: 'name',
    minWidth: 340,
    render: (r) =>
      h('div', { class: 'cell-contract' }, [
        h('span', { class: 'contract-code-pill' }, r.code),
        h('span', { class: 'contract-name-text', title: r.name }, r.name),
      ]),
  },
  {
    title: '合同金额',
    key: 'amount',
    width: 145,
    align: 'right',
    render: (r) => h('span', { class: 'num-cell' }, money(r.amount)),
  },
  {
    title: '客户待收',
    key: 'pendingReceive',
    width: 160,
    align: 'right',
    render: (r) => {
      const hasAmount = r.amount != null && Number(r.amount) > 0 && r.pendingReceive != null
      const ratio = hasAmount ? Math.round((Number(r.pendingReceive) / Number(r.amount)) * 100) : null
      return h('div', { class: 'receive-cell' }, [
        h(
          'span',
          { class: ['num-cell', Number(r.pendingReceive || 0) > 0 ? 'num-strong' : 'num-muted'] },
          money(r.pendingReceive)
        ),
        ratio != null ? h('span', { class: 'sub-ratio' }, `余 ${ratio}%`) : null,
      ])
    },
  },
  {
    title: '供应商待付',
    key: 'pendingPay',
    width: 135,
    align: 'right',
    render: (r) =>
      h(
        'span',
        { class: ['num-cell', nonzero(r.pendingPay) ? 'num-warn' : 'num-muted'] },
        money(r.pendingPay)
      ),
  },
  {
    title: '最近到期日',
    key: 'nearestDue',
    width: 175,
    align: 'right',
    render: (r) => {
      const badge = dueBadge(r.nearestDue)
      return h('div', { class: 'due-cell' }, [
        badge
          ? h(NTag, { size: 'small', bordered: false, type: badge.type }, { default: () => badge.label })
          : null,
        h('span', { class: ['num-cell', !r.nearestDue ? 'num-muted' : ''] }, r.nearestDue ?? '—'),
      ])
    },
  },
  {
    title: '操作',
    key: 'action',
    width: 120,
    align: 'center',
    render: (r) =>
      h(
        NSpace,
        { size: 10, justify: 'center', onClick: (e: MouseEvent) => e.stopPropagation() },
        {
          default: () => [
            h(
              NButton,
              {
                text: true,
                type: 'primary',
                size: 'small',
                onClick: (e: MouseEvent) => {
                  e.stopPropagation()
                  open(r.code)
                },
              },
              { default: () => '详情' }
            ),
            canEdit.value
              ? h(
                  NPopconfirm,
                  {
                    positiveText: '确认删除',
                    negativeText: '取消',
                    onPositiveClick: () => removeContract(r.code),
                  },
                  {
                    trigger: () =>
                      h(
                        NButton,
                        {
                          text: true,
                          type: 'error',
                          size: 'small',
                          onClick: (e: MouseEvent) => e.stopPropagation(),
                        },
                        { default: () => '删除' }
                      ),
                    default: () => `确认删除合同 ${r.code} 及其全部节点和实绩记录？`,
                  }
                )
              : null,
          ],
        }
      ),
  },
]

function contractSummary(pageData: ContractSummary[]) {
  return {
    idx: { value: h('span', { class: 'summary-label' }, '合计'), colSpan: 2 },
    amount: { value: h('span', { class: 'num-cell summary-num' }, money(sumField(pageData, (r) => r.amount))) },
    pendingReceive: {
      value: h('span', { class: 'num-cell summary-num num-strong' }, money(sumField(pageData, (r) => r.pendingReceive))),
    },
    pendingPay: {
      value: h('span', { class: 'num-cell summary-num' }, money(sumField(pageData, (r) => r.pendingPay))),
    },
    nearestDue: { value: h('span', { class: 'num-muted' }, `${pageData.length} 份`) },
    action: { value: '' },
  }
}

const reconcileColumns: DataTableColumns<ContractReconcile> = [
  {
    title: '合同',
    key: 'code',
    minWidth: 150,
    render: (r) => h('span', { class: 'contract-code-pill' }, r.code),
  },
  {
    title: '预测合同额',
    key: 'forecastAmount',
    align: 'right',
    render: (r) => h('span', { class: 'num-cell' }, money(r.forecastAmount)),
  },
  {
    title: '台账合同额',
    key: 'ledgerAmount',
    align: 'right',
    render: (r) => h('span', { class: 'num-cell' }, money(r.ledgerAmount)),
  },
  {
    title: '差额',
    key: 'amountDiff',
    align: 'right',
    render: (r) =>
      h(
        NText,
        { type: nonzero(r.amountDiff) ? 'error' : undefined, class: 'num-cell' },
        { default: () => money(r.amountDiff) }
      ),
  },
  {
    title: '预测待收',
    key: 'forecastReceive',
    align: 'right',
    render: (r) => h('span', { class: 'num-cell' }, money(r.forecastReceive)),
  },
  {
    title: '台账未收',
    key: 'ledgerReceivable',
    align: 'right',
    render: (r) => h('span', { class: 'num-cell' }, money(r.ledgerReceivable)),
  },
  {
    title: '收款差额',
    key: 'receiveDiff',
    align: 'right',
    render: (r) =>
      h(
        NText,
        { type: nonzero(r.receiveDiff) ? 'error' : undefined, class: 'num-cell' },
        { default: () => money(r.receiveDiff) }
      ),
  },
]

function reconcileSummary(pageData: ContractReconcile[]) {
  const amountDiff = sumField(pageData, (r) => r.amountDiff)
  const receiveDiff = sumField(pageData, (r) => r.receiveDiff)
  return {
    code: { value: h('span', { class: 'summary-label' }, `合计 (${pageData.length})`) },
    forecastAmount: {
      value: h('span', { class: 'num-cell summary-num' }, money(sumField(pageData, (r) => r.forecastAmount))),
    },
    ledgerAmount: {
      value: h('span', { class: 'num-cell summary-num' }, money(sumField(pageData, (r) => r.ledgerAmount))),
    },
    amountDiff: {
      value: h(
        NText,
        { type: nonzero(amountDiff) ? 'error' : undefined, class: 'num-cell summary-num' },
        { default: () => money(amountDiff) }
      ),
    },
    forecastReceive: {
      value: h('span', { class: 'num-cell summary-num' }, money(sumField(pageData, (r) => r.forecastReceive))),
    },
    ledgerReceivable: {
      value: h('span', { class: 'num-cell summary-num' }, money(sumField(pageData, (r) => r.ledgerReceivable))),
    },
    receiveDiff: {
      value: h(
        NText,
        { type: nonzero(receiveDiff) ? 'error' : undefined, class: 'num-cell summary-num' },
        { default: () => money(receiveDiff) }
      ),
    },
  }
}

const warrantyColumns: DataTableColumns<Warranty> = [
  {
    title: '合同',
    key: 'code',
    minWidth: 145,
    render: (w) => h('span', { class: 'contract-code-pill' }, w.node?.contractCode || '—'),
  },
  {
    title: '节点',
    key: 'cat',
    width: 90,
    render: (w) => h(NTag, { size: 'small', bordered: false }, { default: () => (w.node ? categoryNames[w.node.category] : '—') }),
  },
  {
    title: '质保金额',
    key: 'amount',
    align: 'right',
    render: (w) => h('span', { class: 'num-cell' }, money(w.amount)),
  },
  {
    title: '已收',
    key: 'received',
    align: 'right',
    render: (w) => h('span', { class: 'num-cell num-muted' }, money(w.received)),
  },
  {
    title: '待收',
    key: 'remaining',
    align: 'right',
    render: (w) =>
      h(
        'span',
        { class: ['num-cell', nonzero(w.remaining) ? 'num-strong' : 'num-muted'] },
        money(w.remaining)
      ),
  },
  {
    title: '验收日',
    key: 'acceptanceDate',
    align: 'right',
    render: (w) =>
      w.acceptanceDate
        ? h('span', { class: 'num-cell' }, w.acceptanceDate)
        : h(NText, { type: 'warning', depth: 3 }, { default: () => '待补' }),
  },
  {
    title: '到期日',
    key: 'ruleDue',
    align: 'right',
    render: (w) =>
      w.ruleDue
        ? h('span', { class: 'num-cell' }, w.ruleDue)
        : h(NText, { type: 'warning', depth: 3 }, { default: () => '待补' }),
  },
  {
    title: '剩余天数',
    key: 'daysToDue',
    align: 'right',
    render: (w) => {
      if (w.daysToDue >= 100000000) return h('span', { class: 'num-muted' }, '—')
      if (w.daysToDue < 0) {
        return h(NText, { type: 'error', class: 'num-cell' }, { default: () => `逾期 ${Math.abs(w.daysToDue)} 天` })
      }
      if (w.daysToDue === 0) return h(NText, { type: 'error', class: 'num-cell' }, { default: () => '当日到期' })
      return h(
        NText,
        { type: w.daysToDue <= 30 ? 'warning' : undefined, class: 'num-cell' },
        { default: () => `${w.daysToDue} 天` }
      )
    },
  },
  {
    title: '状态',
    key: 'status',
    width: 100,
    render: (w) =>
      h(NTag, { type: tagType(w.status) as never, size: 'small', bordered: false }, { default: () => statusNames[w.status] }),
  },
]

function warrantySummary(pageData: Warranty[]) {
  return {
    code: { value: h('span', { class: 'summary-label' }, `合计 (${pageData.length})`), colSpan: 2 },
    amount: { value: h('span', { class: 'num-cell summary-num' }, money(sumField(pageData, (w) => w.amount))) },
    received: { value: h('span', { class: 'num-cell summary-num' }, money(sumField(pageData, (w) => w.received))) },
    remaining: {
      value: h('span', { class: 'num-cell summary-num num-strong' }, money(sumField(pageData, (w) => w.remaining))),
    },
    acceptanceDate: { value: '' },
    ruleDue: { value: '' },
    daysToDue: { value: '' },
    status: { value: '' },
  }
}

function contractRowProps(row: ContractSummary) {
  return { style: 'cursor:pointer', onClick: () => open(row.code) }
}
function warrantyRowProps(row: Warranty) {
  return {
    style: row.node?.contractCode ? 'cursor:pointer' : undefined,
    onClick: () => {
      if (row.node?.contractCode) open(row.node.contractCode)
    },
  }
}
function reconcileRowProps(row: ContractReconcile) {
  return { style: 'cursor:pointer', onClick: () => open(row.code) }
}

async function removeContract(code: string) {
  try {
    await api.deleteContract(code)
    msg.success(`合同 ${code} 已删除`)
    if (detail.value === code) detail.value = ''
    load()
  } catch (e: unknown) {
    msg.error((e as { message?: string })?.message || '删除失败')
  }
}

onMounted(() => {
  const tab = route.query.tab
  if (tab === 'contracts' || tab === 'warranties' || tab === 'reconcile') {
    activeTab.value = tab
  }
  const code = route.query.code
  if (typeof code === 'string' && code.trim()) {
    detail.value = code.trim()
  }
  load()
})
</script>
<template>
  <div class="page-container forecast-page">
    <n-card class="hero-card" :bordered="false">
      <div class="head">
        <div class="title-block">
          <div class="title-row">
            <h2 class="title">合同收付款预测</h2>
            <n-tag size="small" :bordered="false" type="info">{{ contracts.length }} 份合同</n-tag>
          </div>
          <p class="sub">按合同条款比例与事件推算开票、收款、付款，并跟踪质保金到期。</p>
        </div>
        <div class="toolbar">
          <n-date-picker
            v-model:formatted-value="month"
            type="month"
            value-format="yyyy-MM"
            :clearable="false"
            size="small"
            style="width: 126px"
            @update:formatted-value="load"
          />
          <n-button size="small" :loading="busy" @click="load">
            <template #icon><n-icon :component="RefreshOutline" /></template>
            刷新
          </n-button>
          <span v-if="canEdit || canImport" class="toolbar-divider" />
          <n-button v-if="canEdit" size="small" @click="showSettings = true">
            <template #icon><n-icon :component="SettingsOutline" /></template>
            默认参数
          </n-button>
          <n-button v-if="canEdit" size="small" type="primary" @click="showCreate = true">
            <template #icon><n-icon :component="AddOutline" /></template>
            新增合同
          </n-button>
          <n-button v-if="canImport" size="small" type="primary" secondary @click="showImport = true">
            <template #icon><n-icon :component="CloudUploadOutline" /></template>
            导入合同
          </n-button>
        </div>
      </div>

      <n-alert v-if="failure" type="error" style="margin-top: 12px">{{ failure }}</n-alert>

      <div class="kpi-grid">
        <div class="kpi-card kpi-receive">
          <div class="kpi-head">
            <span class="kpi-label">客户待收合计（元）</span>
            <span v-if="totals.collectedRate != null" class="kpi-chip is-success">
              已回款 {{ totals.collectedRate }}%
            </span>
          </div>
          <strong class="kpi-value">{{ money(totals.receive) }}</strong>
          <span class="kpi-sub">合同总额 {{ money(totals.amount) }} 元</span>
        </div>

        <div class="kpi-card kpi-pay">
          <div class="kpi-head">
            <span class="kpi-label">供应商待付合计（元）</span>
            <span class="kpi-chip" :class="totals.payCount > 0 ? 'is-warning' : ''">
              {{ totals.payCount > 0 ? `${totals.payCount} 份待付` : '无待付' }}
            </span>
          </div>
          <strong class="kpi-value" :class="{ 'is-muted': totals.pay == null }">{{ money(totals.pay) }}</strong>
          <span class="kpi-sub">
            {{ totals.payCount > 0 ? '含采购/外协付款预测节点' : '当前合同暂无待付供应商款项' }}
          </span>
        </div>

        <div class="kpi-card kpi-month" v-for="(b, idx) in buckets" :key="b.month">
          <div class="kpi-head">
            <span class="kpi-label">{{ b.month }} 月度预测（元）</span>
            <span class="kpi-chip">{{ idx === 0 ? '当期' : '下期' }}</span>
          </div>
          <div class="month-rows">
            <div class="month-row">
              <span class="month-key"><i class="dot dot-invoice" />开票</span>
              <b :class="{ 'is-muted': !nonzero(b.invoice) }">{{ money(b.invoice) }}</b>
            </div>
            <div class="month-row">
              <span class="month-key"><i class="dot dot-receive" />收款</span>
              <b :class="{ 'is-muted': !nonzero(b.receive) }">{{ money(b.receive) }}</b>
            </div>
            <div class="month-row">
              <span class="month-key"><i class="dot dot-pay" />付款</span>
              <b :class="{ 'is-muted': !nonzero(b.pay) }">{{ money(b.pay) }}</b>
            </div>
          </div>
        </div>
      </div>
    </n-card>

    <n-card class="workspace-card" :bordered="false">
      <n-tabs v-model:value="activeTab" type="line">
        <n-tab-pane key="contracts" name="contracts">
          <template #tab>
            <span class="tab-label">
              合同预测
              <span class="tab-count">{{ contracts.length }}</span>
            </span>
          </template>

          <div class="panel-bar">
            <div class="panel-controls">
              <n-input
                v-model:value="contractKeyword"
                size="small"
                clearable
                placeholder="搜索合同编号或合同名称"
                style="width: 240px"
              >
                <template #prefix><n-icon :component="SearchOutline" /></template>
              </n-input>
              <n-radio-group v-model:value="contractFilter" size="small">
                <n-radio-button value="ALL">全部</n-radio-button>
                <n-radio-button value="PENDING">有待收</n-radio-button>
                <n-radio-button value="URGENT">30天内/已逾期</n-radio-button>
              </n-radio-group>
            </div>
            <span class="hint">点击任意合同行可展开维护收付款节点与实绩</span>
          </div>

          <n-data-table
            :columns="contractColumns"
            :data="filteredContracts"
            :loading="busy"
            :row-key="(r: ContractSummary) => r.code"
            :row-props="contractRowProps"
            :summary="contractSummary"
            :scroll-x="1040"
            size="small"
            striped
          />
        </n-tab-pane>

        <n-tab-pane key="warranties" name="warranties">
          <template #tab>
            <span class="tab-label">
              质保金跟踪
              <span class="tab-count">{{ warranties.length }}</span>
              <span v-if="warrantyAlertCount > 0" class="tab-alert">{{ warrantyAlertCount }} 项待关注</span>
            </span>
          </template>

          <div class="panel-bar">
            <div class="panel-controls">
              <n-input
                v-model:value="warrantyKeyword"
                size="small"
                clearable
                placeholder="搜索合同编号"
                style="width: 200px"
              >
                <template #prefix><n-icon :component="SearchOutline" /></template>
              </n-input>
              <n-radio-group v-model:value="warrantyFilter" size="small">
                <n-radio-button value="ALL">全部</n-radio-button>
                <n-radio-button value="ALERT">逾期/临期</n-radio-button>
                <n-radio-button value="IN_WARRANTY">质保中</n-radio-button>
                <n-radio-button value="PENDING">待验收/待补</n-radio-button>
                <n-radio-button value="SETTLED">已结清</n-radio-button>
              </n-radio-group>
            </div>
            <div class="panel-right">
              <span class="hint">每日 09:00 自动推送给「合同双月汇总」人员</span>
              <n-tooltip v-if="canRemind" trigger="hover">
                <template #trigger>
                  <n-button size="small" type="warning" secondary :loading="reminding" @click="sendWarrantyRemind">
                    <template #icon><n-icon :component="MailOutline" /></template>
                    立即发送站内提醒
                  </n-button>
                </template>
                汇总当前逾期与即将到期的质保金，立即发送站内信给「合同双月汇总」角色人员
              </n-tooltip>
            </div>
          </div>

          <n-data-table
            :columns="warrantyColumns"
            :data="filteredWarranties"
            :loading="busy"
            :row-key="(w: Warranty) => (w.node?.id ?? (w.node?.contractCode || '') + '-' + (w.node?.seq ?? 0)) as string"
            :row-props="warrantyRowProps"
            :summary="warrantySummary"
            :scroll-x="980"
            size="small"
            striped
          />
        </n-tab-pane>

        <n-tab-pane key="reconcile" name="reconcile">
          <template #tab>
            <span class="tab-label">
              台账核对
              <span class="tab-count">{{ reconcile.length }}</span>
              <span v-if="reconcileDiffCount > 0" class="tab-alert">{{ reconcileDiffCount }} 项有差异</span>
            </span>
          </template>

          <div class="panel-bar">
            <div class="panel-controls">
              <n-input
                v-model:value="reconcileKeyword"
                size="small"
                clearable
                placeholder="搜索合同编号"
                style="width: 200px"
              >
                <template #prefix><n-icon :component="SearchOutline" /></template>
              </n-input>
              <n-checkbox v-model:checked="onlyReconcileDiff">只看有差异</n-checkbox>
            </div>
            <span class="hint">预测合同额/待收 与 销售台账金额/未收 的差异，点击行可快速调整</span>
          </div>

          <n-data-table
            :columns="reconcileColumns"
            :data="filteredReconcile"
            :loading="busy"
            :row-key="(r: ContractReconcile) => r.code"
            :row-props="reconcileRowProps"
            :summary="reconcileSummary"
            :scroll-x="920"
            size="small"
            striped
          />
        </n-tab-pane>
      </n-tabs>
    </n-card>

    <detail-dialog v-if="detail" :code="detail" @close="detail = ''" @saved="saved" />
    <import-dialog v-if="showImport" @close="showImport = false" @imported="load" />
    <settings-dialog v-if="showSettings" @close="showSettings = false" @saved="load" />
    <create-contract-dialog v-if="showCreate" @close="showCreate = false" @created="load" />
  </div>
</template>
<style scoped>
.forecast-page {
  display: flex;
  flex-direction: column;
  gap: 14px;
}
.hero-card,
.workspace-card {
  border-radius: 12px;
  box-shadow: 0 1px 3px rgba(15, 23, 42, 0.05);
}
.head {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 12px 16px;
  flex-wrap: wrap;
}
.title-row {
  display: flex;
  align-items: center;
  gap: 10px;
}
.title {
  margin: 0;
  font-size: 18px;
  font-weight: 600;
  letter-spacing: 0.2px;
}
.sub {
  margin: 4px 0 0;
  color: var(--n-text-color-3, #909399);
  font-size: 12.5px;
}
.toolbar {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.toolbar-divider {
  width: 1px;
  height: 18px;
  background: var(--n-border-color, #e5e7eb);
  margin: 0 2px;
}
.kpi-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 12px;
  margin-top: 16px;
}
.kpi-card {
  position: relative;
  border: 1px solid var(--n-border-color, #ebedf0);
  border-radius: 10px;
  padding: 14px 16px;
  background: var(--n-action-color, #f8fafc);
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  gap: 8px;
  transition: border-color 0.2s ease, box-shadow 0.2s ease;
}
.kpi-card:hover {
  border-color: rgba(24, 160, 88, 0.35);
}
.kpi-receive {
  border-left: 3px solid #18a058;
}
.kpi-pay {
  border-left: 3px solid #d97706;
}
.kpi-month {
  border-left: 3px solid #2080f0;
}
.kpi-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}
.kpi-label {
  color: var(--n-text-color-3, #6b7280);
  font-size: 12.5px;
}
.kpi-chip {
  font-size: 11px;
  padding: 1px 7px;
  border-radius: 999px;
  background: rgba(148, 163, 184, 0.14);
  color: var(--n-text-color-2, #4b5563);
  white-space: nowrap;
}
.kpi-chip.is-success {
  background: rgba(24, 160, 88, 0.12);
  color: #18a058;
}
.kpi-chip.is-warning {
  background: rgba(217, 119, 6, 0.12);
  color: #d97706;
}
.kpi-value {
  font-size: 24px;
  font-weight: 700;
  line-height: 1.25;
  font-variant-numeric: tabular-nums;
  letter-spacing: -0.3px;
}
.kpi-value.is-muted {
  color: var(--n-text-color-3, #9ca3af);
  font-weight: 500;
}
.kpi-sub {
  font-size: 12px;
  color: var(--n-text-color-3, #6b7280);
  font-variant-numeric: tabular-nums;
}
.month-rows {
  display: flex;
  flex-direction: column;
  gap: 5px;
}
.month-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 13px;
  font-variant-numeric: tabular-nums;
}
.month-key {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  color: var(--n-text-color-2, #4b5563);
  font-size: 12.5px;
}
.month-row b {
  font-weight: 600;
}
.month-row b.is-muted {
  color: var(--n-text-color-3, #9ca3af);
  font-weight: 400;
}
.dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  display: inline-block;
}
.dot-invoice {
  background: #2080f0;
}
.dot-receive {
  background: #18a058;
}
.dot-pay {
  background: #f0a020;
}
.tab-label {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-weight: 500;
}
.tab-count {
  font-size: 11px;
  padding: 0 6px;
  line-height: 18px;
  border-radius: 999px;
  background: rgba(148, 163, 184, 0.16);
  color: var(--n-text-color-2, #4b5563);
  font-variant-numeric: tabular-nums;
}
.tab-alert {
  font-size: 11px;
  padding: 0 6px;
  line-height: 18px;
  border-radius: 999px;
  background: rgba(208, 48, 80, 0.12);
  color: #d03050;
  font-weight: 500;
}
.panel-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px 16px;
  flex-wrap: wrap;
  margin: 4px 0 12px;
}
.panel-controls {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}
.panel-right {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}
.hint {
  color: var(--n-text-color-3, #909399);
  font-size: 12px;
}
.workspace-card :deep(.n-data-table-tr) {
  transition: background-color 0.15s ease;
}
.workspace-card :deep(.cell-index) {
  color: var(--n-text-color-3, #909399);
  font-variant-numeric: tabular-nums;
}
.workspace-card :deep(.cell-contract) {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}
.workspace-card :deep(.contract-code-pill) {
  flex: 0 0 auto;
  display: inline-block;
  padding: 1px 7px;
  border-radius: 5px;
  background: rgba(24, 160, 88, 0.1);
  color: #18a058;
  font-weight: 600;
  font-size: 12px;
  font-variant-numeric: tabular-nums;
  letter-spacing: 0.2px;
}
.workspace-card :deep(.contract-name-text) {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--n-text-color-1, #1f2937);
}
.workspace-card :deep(.num-cell) {
  font-variant-numeric: tabular-nums;
}
.workspace-card :deep(.num-strong) {
  font-weight: 600;
  color: var(--n-text-color-1, #111827);
}
.workspace-card :deep(.num-warn) {
  font-weight: 600;
  color: #d97706;
}
.workspace-card :deep(.num-muted) {
  color: var(--n-text-color-3, #9ca3af);
}
.workspace-card :deep(.receive-cell) {
  display: inline-flex;
  align-items: baseline;
  justify-content: flex-end;
  gap: 6px;
}
.workspace-card :deep(.sub-ratio) {
  font-size: 11px;
  color: var(--n-text-color-3, #909399);
  font-variant-numeric: tabular-nums;
}
.workspace-card :deep(.due-cell) {
  display: inline-flex;
  align-items: center;
  justify-content: flex-end;
  gap: 6px;
}
.workspace-card :deep(.summary-label) {
  font-weight: 600;
  color: var(--n-text-color-2, #374151);
}
.workspace-card :deep(.summary-num) {
  font-weight: 600;
}
@media (max-width: 1100px) {
  .kpi-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
@media (max-width: 640px) {
  .kpi-grid {
    grid-template-columns: 1fr;
  }
}
</style>

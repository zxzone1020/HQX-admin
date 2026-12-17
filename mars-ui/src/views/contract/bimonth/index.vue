<script setup lang="ts">
import { onMounted, ref, computed } from 'vue'
import { NButton, NIcon, NAlert, NCard, NTag, NSelect, NDatePicker, NInput, NRadioGroup, NRadioButton, NPopconfirm, useMessage } from 'naive-ui'
import { CloudUploadOutline, DownloadOutline, CalendarOutline, SearchOutline, RefreshOutline, AddOutline, CreateOutline, TrashOutline } from '@vicons/ionicons5'
import { useUserStore } from '@/stores/user'
import { api, amount, type Report, type Row, type Kind, type Balance } from '@/api/bimonth'
import ImportDialog from './ImportDialog.vue'
import PlanDialog from './PlanDialog.vue'
import ContractDialog from './ContractDialog.vue'

const data = ref<Report>()
const month = ref<string | null>(null)
const version = ref<string | null>(null)
const busy = ref(false)
const downloading = ref(false)
const showImport = ref(false)
const failure = ref('')
const keyword = ref('')
const rowFilter = ref<'ALL' | 'PLANNED' | 'UNCHECKED'>('ALL')

const detail = ref<Row>()
const initial = ref<Kind>('INVOICE')
const contractModal = ref<{ mode: 'create' | 'edit'; balance?: Balance | null } | null>(null)
const user = useUserStore()
const msg = useMessage()

const canImport = computed(() => user.hasPermission('contract:report:import'))
const canExport = computed(() => user.hasPermission('contract:report:export'))
const canEdit = computed(
  () => data.value?.activeId === data.value?.batch?.id && user.hasPermission('contract:report:edit'),
)
const canCreate = computed(
  () =>
    user.hasPermission('contract:report:edit') &&
    (!data.value?.batch || data.value.activeId === data.value.batch.id),
)

const batchOptions = computed(() =>
  (data.value?.batches ?? []).map((v) => ({
    label: `${v.asOf} · #${v.id}${v.id === data.value?.activeId ? ' (当前)' : ''}`,
    value: v.id,
  })),
)

const hasUnchecked = computed(() =>
  (data.value?.rows ?? []).some(({ balance: b }) =>
    [b.amount, b.unbilled, b.payable, b.receivable].some((v) => v == null),
  ),
)

const invoicedRate = computed(() => {
  const totalAmount = data.value?.total?.[0]
  const totalInvoiced = data.value?.total?.[1]
  if (totalAmount == null || Number(totalAmount) <= 0 || totalInvoiced == null) return null
  return Math.max(0, Math.min(100, Math.round((Number(totalInvoiced) / Number(totalAmount)) * 100)))
})

const filteredRows = computed(() => {
  const rows = data.value?.rows ?? []
  const kw = keyword.value.trim().toLowerCase()
  return rows.filter((r) => {
    if (kw && !r.balance.code.toLowerCase().includes(kw) && !(r.balance.name || '').toLowerCase().includes(kw)) {
      return false
    }
    if (rowFilter.value === 'PLANNED') {
      return r.figures.slice(2, 8).some((v) => v != null && Number(v) !== 0)
    }
    if (rowFilter.value === 'UNCHECKED') {
      const b = r.balance
      return [b.amount, b.unbilled, b.payable, b.receivable].some((v) => v == null)
    }
    return true
  })
})

const displayTotal = computed(() => {
  if (!data.value) return []
  if (!keyword.value.trim() && rowFilter.value === 'ALL') return data.value.total
  const cols = data.value.total.length
  const sums: (number | null)[] = Array.from({ length: cols }, () => null)
  for (const r of filteredRows.value) {
    for (let i = 0; i < cols; i++) {
      const val = r.figures[i]
      if (val != null) sums[i] = (sums[i] ?? 0) + Number(val)
    }
  }
  return sums
})

function isMonthDisabled(ts: number) {
  const minYm = data.value?.batch?.asOf?.slice(0, 7)
  if (!minYm) return false
  const d = new Date(ts)
  const ym = `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`
  return ym < minYm
}

function nonzero(v: number | null | undefined) {
  return v != null && Number(v) !== 0
}

let sequence = 0
async function load(m?: string, b?: string) {
  const request = ++sequence
  busy.value = true
  failure.value = ''
  try {
    const result = await api.report(m, b)
    if (request !== sequence) return
    data.value = result
    month.value = result.first
    version.value = result.batch?.id ?? null
  } catch (e) {
    if (request === sequence) {
      failure.value = e instanceof Error ? e.message : '加载失败'
      month.value = data.value?.first ?? null
      version.value = data.value?.batch?.id ?? null
    }
  } finally {
    if (request === sequence) busy.value = false
  }
}

function open(row: Row, k: Kind = 'INVOICE') {
  detail.value = row
  initial.value = k
}
function imported(id: string) {
  showImport.value = false
  load(undefined, id)
}
function saved() {
  detail.value = undefined
  load(data.value?.first, data.value?.batch?.id)
}
function openCreate() {
  contractModal.value = { mode: 'create', balance: null }
}
function openEdit(row: Row) {
  contractModal.value = { mode: 'edit', balance: row.balance }
}
function onContractSaved(batchId?: string) {
  contractModal.value = null
  if (batchId) {
    load(undefined, batchId)
  } else {
    load(data.value?.first, data.value?.batch?.id)
  }
}
async function removeContract(code: string) {
  const report = data.value
  if (!report?.batch) return
  try {
    await api.deleteContract(report.batch.id, report.revision, code)
    msg.success('合同已删除')
    load(report.first, report.batch.id)
  } catch {}
}
async function removeCurrentBatch() {
  const report = data.value
  if (!report?.batch) return
  try {
    await api.deleteBatch(report.batch.id, report.revision)
    msg.success('已删除该台账版本')
    load()
  } catch {}
}
async function download() {
  const report = data.value
  if (!report?.batch) return
  downloading.value = true
  try {
    const blob = await api.export(report)
    if (blob.type.includes('json')) {
      const error = JSON.parse(await blob.text())
      throw new Error(error.message ?? '导出失败')
    }
    const href = URL.createObjectURL(blob)
    const a = document.createElement('a')
    a.href = href
    a.download = report.first + '至' + report.second + '乐易合同双月汇总表.xlsx'
    a.click()
    setTimeout(() => URL.revokeObjectURL(href), 1000)
  } catch (e) {
    msg.error(e instanceof Error ? e.message : '导出失败')
  } finally {
    downloading.value = false
  }
}
function focusKind(j: number): Kind {
  return j === 3 || j === 6 ? 'PAY' : j === 4 || j === 7 ? 'RECEIVE' : 'INVOICE'
}
const mlabels = computed(() =>
  data.value
    ? [data.value.first, data.value.second].map((v) => v.slice(0, 4) + ' 年 ' + Number(v.slice(5)) + ' 月')
    : [],
)
onMounted(() => load())
</script>
<template>
  <div class="page-container bimonth-page" :aria-busy="busy">
    <n-card class="hero-card" :bordered="false">
      <div class="head">
        <div class="title-block">
          <div class="title-row">
            <h2 class="title">合同双月汇总</h2>
            <n-tag v-if="data?.batch" size="small" :bordered="false" type="info">
              基准日 {{ data.batch.asOf }}
            </n-tag>
            <n-tag v-if="data?.batch && !canEdit" size="small" :bordered="false" type="warning">
              只读历史版本
            </n-tag>
          </div>
          <p class="sub">按销售合同台账与双月排期汇总开票、待付款与预计收款，支持点击单元格直接调整排期。</p>
        </div>

        <div class="toolbar">
          <n-select
            v-if="data?.batches?.length"
            v-model:value="version"
            size="small"
            :options="batchOptions"
            placeholder="选择台账版本"
            style="width: 196px"
            @update:value="(v) => v && load(undefined, v)"
          />
          <n-popconfirm
            v-if="canImport && data?.batch"
            positive-text="确认删除"
            negative-text="取消"
            @positive-click="removeCurrentBatch"
          >
            <template #trigger>
              <n-button size="small" type="error" quaternary :disabled="busy">
                <template #icon><n-icon :component="TrashOutline" /></template>
                删版本
              </n-button>
            </template>
            确定删除台账版本 #{{ data.batch.id }}（{{ data.batch.asOf }}）及其全部排期数据吗？
          </n-popconfirm>
          <n-date-picker
            v-if="data?.batch"
            v-model:formatted-value="month"
            type="month"
            value-format="yyyy-MM"
            :clearable="false"
            :is-date-disabled="isMonthDisabled"
            size="small"
            style="width: 126px"
            @update:formatted-value="(v) => v && load(v, version ?? undefined)"
          />
          <n-button size="small" :loading="busy" @click="load(month ?? undefined, version ?? undefined)">
            <template #icon><n-icon :component="RefreshOutline" /></template>
            刷新
          </n-button>
          <span v-if="canImport || canExport || canCreate" class="toolbar-divider" />
          <n-button v-if="canCreate" size="small" type="success" secondary @click="openCreate">
            <template #icon><n-icon :component="AddOutline" /></template>
            新增合同
          </n-button>
          <n-button v-if="canImport" size="small" type="primary" secondary @click="showImport = true">
            <template #icon><n-icon :component="CloudUploadOutline" /></template>
            导入台账
          </n-button>
          <n-button
            v-if="canExport"
            size="small"
            type="primary"
            :disabled="!data?.batch || busy"
            :loading="downloading"
            @click="download"
          >
            <template #icon><n-icon :component="DownloadOutline" /></template>
            导出 Excel
          </n-button>
        </div>
      </div>

      <n-alert v-if="failure" type="error" style="margin-top: 12px">
        {{ failure }}
        <n-button text type="error" style="margin-left: 8px" @click="load()">重新加载</n-button>
      </n-alert>

      <n-alert v-if="data?.batch && hasUnchecked" type="warning" style="margin-top: 12px">
        部分合同余额待核对，合计仅包含已确认金额。点击合同行可查看台账原文与来源行。
      </n-alert>

      <div v-if="data?.batch" class="kpi-grid">
        <div class="kpi-card kpi-contract">
          <div class="kpi-head">
            <span class="kpi-label">合同总额（元）</span>
            <span class="kpi-chip">{{ data.rows.length }} 份合同</span>
          </div>
          <strong class="kpi-value">{{ amount(data.total[0]) }}</strong>
          <span class="kpi-sub">剩余未开票 {{ amount(data.total[8]) }} 元</span>
        </div>

        <div class="kpi-card kpi-invoiced">
          <div class="kpi-head">
            <span class="kpi-label">累计已开票（元）</span>
            <span v-if="invoicedRate != null" class="kpi-chip is-success">已开票 {{ invoicedRate }}%</span>
          </div>
          <strong class="kpi-value">{{ amount(data.total[1]) }}</strong>
          <span class="kpi-sub">来源台账 {{ data.batch.filename }}</span>
        </div>

        <div class="kpi-card kpi-month-a">
          <div class="kpi-head">
            <span class="kpi-label">{{ mlabels[0] }}（元）</span>
            <span class="kpi-chip">首月</span>
          </div>
          <div class="month-rows">
            <div class="month-row">
              <span class="month-key"><i class="dot dot-invoice" />开票金额</span>
              <b :class="{ 'is-muted': !nonzero(data.total[2]) }">{{ amount(data.total[2]) }}</b>
            </div>
            <div class="month-row">
              <span class="month-key"><i class="dot dot-pay" />待付款</span>
              <b :class="{ 'is-muted': !nonzero(data.total[3]) }">{{ amount(data.total[3]) }}</b>
            </div>
            <div class="month-row">
              <span class="month-key"><i class="dot dot-receive" />预计收款</span>
              <b :class="{ 'is-muted': !nonzero(data.total[4]) }">{{ amount(data.total[4]) }}</b>
            </div>
          </div>
        </div>

        <div class="kpi-card kpi-month-b">
          <div class="kpi-head">
            <span class="kpi-label">{{ mlabels[1] }}（元）</span>
            <span class="kpi-chip">次月</span>
          </div>
          <div class="month-rows">
            <div class="month-row">
              <span class="month-key"><i class="dot dot-invoice" />开票金额</span>
              <b :class="{ 'is-muted': !nonzero(data.total[5]) }">{{ amount(data.total[5]) }}</b>
            </div>
            <div class="month-row">
              <span class="month-key"><i class="dot dot-pay" />待付款</span>
              <b :class="{ 'is-muted': !nonzero(data.total[6]) }">{{ amount(data.total[6]) }}</b>
            </div>
            <div class="month-row">
              <span class="month-key"><i class="dot dot-receive" />预计收款</span>
              <b :class="{ 'is-muted': !nonzero(data.total[7]) }">{{ amount(data.total[7]) }}</b>
            </div>
          </div>
        </div>
      </div>
    </n-card>

    <n-card v-if="data?.batch" class="workspace-card" :bordered="false">
      <div class="panel-bar">
        <div class="panel-controls">
          <span class="panel-title">双月计划明细</span>
          <n-input
            v-model:value="keyword"
            size="small"
            clearable
            placeholder="搜索合同编号或名称"
            style="width: 220px"
          >
            <template #prefix><n-icon :component="SearchOutline" /></template>
          </n-input>
          <n-radio-group v-model:value="rowFilter" size="small">
            <n-radio-button value="ALL">全部 ({{ data.rows.length }})</n-radio-button>
            <n-radio-button value="PLANNED">有双月排期</n-radio-button>
            <n-radio-button v-if="hasUnchecked" value="UNCHECKED">余额待核对</n-radio-button>
          </n-radio-group>
        </div>
        <span class="hint">
          点击合同或月份金额查看/编辑排期 · <b class="issued-legend">绿色粗体</b>表示已开票
        </span>
      </div>

      <div class="tablewrap">
        <table class="bimonth-table">
          <thead>
            <tr>
              <th rowspan="2" class="idx">序号</th>
              <th rowspan="2" class="name">销售合同</th>
              <th rowspan="2">合同金额</th>
              <th rowspan="2">已开票金额</th>
              <th colspan="3" class="period period-a">{{ mlabels[0] }}</th>
              <th colspan="3" class="period period-b">{{ mlabels[1] }}</th>
              <th rowspan="2" class="col-unbilled">剩余未开票</th>
              <th v-if="canEdit" rowspan="2" class="col-ops">操作</th>
            </tr>
            <tr>
              <th class="sub-a">开票金额</th>
              <th class="sub-a">待付款</th>
              <th class="sub-a">预计收款</th>
              <th class="sub-b">开票金额</th>
              <th class="sub-b">待付款</th>
              <th class="sub-b">预计收款</th>
            </tr>
          </thead>
          <tbody>
            <tr v-if="!filteredRows.length">
              <td :colspan="canEdit ? 12 : 11" class="empty-row">当前筛选条件下暂无匹配合同</td>
            </tr>
            <tr v-for="(r, i) in filteredRows" :key="r.balance.code">
              <td class="idx">{{ i + 1 }}</td>
              <td class="name">
                <button class="contract-btn" @click="open(r)">
                  <span class="contract-code-pill">{{ r.balance.code }}</span>
                  <span class="contract-name-text" :title="r.balance.name">{{ r.balance.name }}</span>
                </button>
              </td>
              <td v-for="(v, j) in r.figures" :key="j" :class="{ 'group-start': j === 2 || j === 5 || j === 8 }">
                <button
                  v-if="j >= 2 && j <= 7"
                  class="cell-btn"
                  :class="{
                    issued: (j === 2 && r.firstIssued) || (j === 5 && r.secondIssued),
                    'is-muted': !nonzero(v),
                  }"
                  :aria-label="
                    r.balance.code +
                    ' ' +
                    (j === 2 || j === 5 ? '开票' : j === 3 || j === 6 ? '付款' : '收款') +
                    '排期'
                  "
                  @click="open(r, focusKind(j))"
                >
                  {{ amount(v) }}
                </button>
                <span v-else :class="{ 'is-muted': !nonzero(v), 'num-strong': j === 8 && nonzero(v) }">
                  {{ amount(v) }}
                </span>
              </td>
              <td v-if="canEdit" class="col-ops">
                <div class="row-ops">
                  <n-button size="tiny" quaternary type="primary" @click="openEdit(r)">
                    <template #icon><n-icon :component="CreateOutline" /></template>
                    编辑
                  </n-button>
                  <n-popconfirm
                    positive-text="确认删除"
                    negative-text="取消"
                    @positive-click="removeContract(r.balance.code)"
                  >
                    <template #trigger>
                      <n-button size="tiny" quaternary type="error">
                        <template #icon><n-icon :component="TrashOutline" /></template>
                        删除
                      </n-button>
                    </template>
                    确定删除合同「{{ r.balance.code }}」及其排期记录吗？
                  </n-popconfirm>
                </div>
              </td>
            </tr>
          </tbody>
          <tfoot v-if="filteredRows.length">
            <tr>
              <td class="idx"></td>
              <td class="name summary-label">
                合计汇总金额（{{ filteredRows.length }} 份）
              </td>
              <td v-for="(v, j) in displayTotal" :key="j" :class="{ 'group-start': j === 2 || j === 5 || j === 8 }">
                {{ amount(v) }}
              </td>
              <td v-if="canEdit" class="col-ops"></td>
            </tr>
          </tfoot>
        </table>
      </div>
    </n-card>

    <n-card v-else-if="!busy && !failure" class="empty-card" :bordered="false">
      <div class="empty">
        <div class="empty-icon">
          <n-icon size="32" :component="CalendarOutline" />
        </div>
        <h3>尚未导入台账</h3>
        <p>上传乐易销售合同统计表，即可设置双月开票、付款与收款排期并导出汇总表。</p>
        <div class="empty-actions">
          <n-button v-if="canImport" type="primary" @click="showImport = true">
            <template #icon><n-icon :component="CloudUploadOutline" /></template>
            导入销售合同台账
          </n-button>
          <n-button v-if="canCreate" type="success" secondary @click="openCreate">
            <template #icon><n-icon :component="AddOutline" /></template>
            手动新增合同
          </n-button>
        </div>
      </div>
    </n-card>

    <import-dialog v-if="showImport" @close="showImport = false" @imported="imported" />
    <contract-dialog
      v-if="contractModal"
      :mode="contractModal.mode"
      :batch="data?.batch ?? null"
      :revision="data?.revision ?? '0'"
      :balance="contractModal.balance"
      @close="contractModal = null"
      @saved="onContractSaved"
    />
    <plan-dialog
      v-if="detail && data?.batch"
      :row="detail"
      :batch="data.batch"
      :revision="data.revision"
      :editable="canEdit"
      :initial="initial"
      @close="detail = undefined"
      @saved="saved"
      @deleted="saved"
    />
  </div>
</template>
<style scoped>
.bimonth-page {
  display: flex;
  flex-direction: column;
  gap: 14px;
}
.hero-card,
.workspace-card,
.empty-card {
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
  gap: 8px;
  flex-wrap: wrap;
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
  border: 1px solid var(--n-border-color, #ebedf0);
  border-radius: 10px;
  padding: 14px 16px;
  background: var(--n-action-color, #f8fafc);
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  gap: 8px;
  transition: border-color 0.2s ease;
}
.kpi-card:hover {
  border-color: rgba(24, 160, 88, 0.35);
}
.kpi-contract {
  border-left: 3px solid #18a058;
}
.kpi-invoiced {
  border-left: 3px solid #06b6d4;
}
.kpi-month-a {
  border-left: 3px solid #2080f0;
}
.kpi-month-b {
  border-left: 3px solid #6366f1;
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
.kpi-value {
  font-size: 22px;
  font-weight: 700;
  line-height: 1.25;
  font-variant-numeric: tabular-nums;
  letter-spacing: -0.3px;
}
.kpi-sub {
  font-size: 12px;
  color: var(--n-text-color-3, #6b7280);
  font-variant-numeric: tabular-nums;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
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
.dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  display: inline-block;
}
.dot-invoice {
  background: #2080f0;
}
.dot-pay {
  background: #f0a020;
}
.dot-receive {
  background: #18a058;
}
.panel-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px 16px;
  flex-wrap: wrap;
  margin-bottom: 12px;
}
.panel-controls {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}
.panel-title {
  font-size: 14px;
  font-weight: 600;
}
.hint {
  color: var(--n-text-color-3, #909399);
  font-size: 12px;
}
.issued-legend {
  color: #18a058;
}
.tablewrap {
  overflow-x: auto;
  border: 1px solid var(--n-border-color, #ebedf0);
  border-radius: 8px;
}
.bimonth-table {
  border-collapse: collapse;
  min-width: 1120px;
  width: 100%;
  font-variant-numeric: tabular-nums;
  font-size: 12.5px;
}
.bimonth-table th,
.bimonth-table td {
  border-bottom: 1px solid var(--n-border-color, #f0f1f3);
  padding: 9px 10px;
  text-align: right;
  white-space: nowrap;
}
.bimonth-table thead th {
  background: var(--n-action-color, #f8fafc);
  font-weight: 600;
  color: var(--n-text-color-2, #4b5563);
  border-bottom-color: var(--n-border-color, #e5e7eb);
}
.bimonth-table tbody tr:nth-child(even) {
  background: rgba(148, 163, 184, 0.03);
}
.bimonth-table tbody tr:hover {
  background: rgba(24, 160, 88, 0.045);
}
.bimonth-table .idx {
  text-align: center;
  width: 52px;
  color: var(--n-text-color-3, #909399);
}
.bimonth-table .name {
  text-align: left;
}
.bimonth-table .period {
  text-align: center;
  border-left: 1px solid var(--n-border-color, #e5e7eb);
}
.bimonth-table .period-a {
  background: rgba(32, 128, 240, 0.07);
  color: #2080f0;
}
.bimonth-table .period-b {
  background: rgba(99, 102, 241, 0.07);
  color: #4f46e5;
}
.bimonth-table .sub-a {
  background: rgba(32, 128, 240, 0.035);
}
.bimonth-table .sub-b {
  background: rgba(99, 102, 241, 0.035);
}
.bimonth-table .sub-a:first-of-type,
.bimonth-table .group-start,
.bimonth-table .col-unbilled,
.bimonth-table .col-ops {
  border-left: 1px solid var(--n-border-color, #eceff2);
}
.bimonth-table .col-ops {
  text-align: center;
  width: 124px;
}
.row-ops {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 2px;
}
.empty-actions {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  justify-content: center;
}
.contract-btn {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  max-width: 280px;
  background: none;
  border: 0;
  padding: 2px 0;
  cursor: pointer;
  font: inherit;
  color: inherit;
  text-align: left;
}
.contract-code-pill {
  flex: 0 0 auto;
  display: inline-block;
  padding: 1px 7px;
  border-radius: 5px;
  background: rgba(24, 160, 88, 0.1);
  color: #18a058;
  font-weight: 600;
  font-size: 12px;
  font-variant-numeric: tabular-nums;
}
.contract-name-text {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--n-text-color-1, #1f2937);
}
.contract-btn:hover .contract-name-text {
  color: #18a058;
}
.cell-btn {
  background: none;
  border: 0;
  padding: 3px 6px;
  margin: -3px -6px;
  border-radius: 5px;
  cursor: pointer;
  font: inherit;
  color: inherit;
  transition: background-color 0.15s ease, color 0.15s ease;
}
.cell-btn:hover {
  background: rgba(32, 128, 240, 0.1);
  color: #2080f0;
}
.issued {
  color: #18a058;
  font-weight: 600;
}
.is-muted {
  color: var(--n-text-color-3, #9ca3af);
  font-weight: 400;
}
.num-strong {
  font-weight: 600;
}
.bimonth-table tfoot td {
  background: var(--n-action-color, #f8fafc);
  border-top: 1px solid var(--n-border-color, #dcdfe6);
  border-bottom: 0;
  font-weight: 600;
  padding: 10px;
}
.summary-label {
  color: var(--n-text-color-2, #374151);
}
.empty-row {
  text-align: center !important;
  padding: 28px !important;
  color: var(--n-text-color-3, #909399);
}
.empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  text-align: center;
  padding: 48px 20px;
  gap: 10px;
}
.empty-icon {
  width: 56px;
  height: 56px;
  border-radius: 14px;
  background: rgba(24, 160, 88, 0.1);
  color: #18a058;
  display: flex;
  align-items: center;
  justify-content: center;
  margin-bottom: 4px;
}
.empty h3 {
  margin: 0;
  font-size: 16px;
  font-weight: 600;
}
.empty p {
  margin: 0 0 8px;
  font-size: 13px;
  color: var(--n-text-color-3, #6b7280);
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

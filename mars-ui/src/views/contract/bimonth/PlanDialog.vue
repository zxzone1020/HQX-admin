<script setup lang="ts">
import { ref, computed } from 'vue'
import {
  NModal,
  NCard,
  NButton,
  NInputNumber,
  NDatePicker,
  NTag,
  NAlert,
  NIcon,
  NTooltip,
  NPopconfirm,
  useMessage,
} from 'naive-ui'
import { AddOutline, TrashOutline, HelpCircleOutline } from '@vicons/ionicons5'
import {
  api,
  kinds,
  kindNames,
  pool,
  amount,
  type Row,
  type Plan,
  type Kind,
  type Batch,
} from '@/api/bimonth'

const props = defineProps<{ row: Row; batch: Batch; revision: string; editable: boolean; initial?: Kind }>()
const emit = defineEmits<{ close: []; saved: []; deleted: [] }>()
const plans = ref<Plan[]>(JSON.parse(JSON.stringify(props.row.plans)))
const active = ref<Kind>(props.initial ?? 'INVOICE')
const busy = ref(false)
const msg = useMessage()

const group = computed(() => plans.value.filter((p) => p.kind === active.value))

function add(k: Kind) {
  const used = plans.value.filter((p) => p.kind === k).reduce((sum, p) => sum + Number(p.percent ?? 0), 0)
  plans.value.push({
    kind: k,
    percent: Math.max(0, Number((100 - used).toFixed(8))),
    due: null,
    actuals: [],
  })
}
if (props.editable) for (const k of kinds) if (!plans.value.some((p) => p.kind === k)) add(k)

function kindShare(k: Kind) {
  const sum = plans.value.filter((p) => p.kind === k).reduce((s, p) => s + Number(p.percent ?? 0), 0)
  return Number(sum.toFixed(4))
}

const shares = computed(() => kindShare(active.value))

const shareState = computed(() => {
  if (Math.abs(shares.value - 100) < 0.0001) return { label: '已配满', type: 'success' as const, cls: 'is-success' }
  if (shares.value > 100) return { label: '超出 100%', type: 'error' as const, cls: 'is-error' }
  return { label: '未满 100%', type: 'warning' as const, cls: 'is-warning' }
})

const barWidth = computed(() => Math.min(100, Math.max(0, shares.value)))

function gross(i: number) {
  const b = pool(props.row.balance, active.value)
  if (b === null) return null
  const before = group.value.slice(0, i).reduce((s, p) => s + Number(p.percent ?? 0), 0)
  return (
    (Math.round(Number(b) * (before + Number(group.value[i].percent ?? 0))) -
      Math.round(Number(b) * before)) /
    100
  )
}

function addActual(p: Plan) {
  p.actuals.push({ date: null, amount: null })
}
function remove(p: Plan) {
  plans.value.splice(plans.value.indexOf(p), 1)
}

async function save() {
  for (const k of kinds) {
    const list = plans.value.filter((p) => p.kind === k)
    if (
      list.some((p) => p.percent == null || p.percent < 0) ||
      list.reduce((s, p) => s + Number(p.percent), 0) > 100.000000001
    ) {
      msg.warning(kindNames[k] + '的分期比例须在 0%–100% 以内')
      return
    }
    for (const p of list)
      if (p.actuals.some((a) => !a.date || a.date <= props.batch.asOf || !a.amount || a.amount <= 0)) {
        msg.warning('请填写基准日之后的实际日期和正数金额')
        return
      }
  }
  busy.value = true
  try {
    await api.save(
      props.batch.id,
      props.revision,
      props.row.balance.code,
      plans.value.map((p) => ({ ...p, due: p.due || null })),
    )
    msg.success('排期已保存')
    emit('saved')
  } catch {
  } finally {
    busy.value = false
  }
}

async function removeContract() {
  busy.value = true
  try {
    await api.deleteContract(props.batch.id, props.revision, props.row.balance.code)
    msg.success('合同已删除')
    emit('deleted')
  } catch {
  } finally {
    busy.value = false
  }
}
</script>
<template>
  <n-modal :show="true" @update:show="(v) => !v && !busy && emit('close')">
    <n-card class="dialog" closable @close="!busy && emit('close')">
      <template #header>
        <div class="dialog-header">
          <n-tag size="small" :bordered="false" type="success" class="code-tag">{{ row.balance.code }}</n-tag>
          <span class="dialog-title">{{ editable ? '设置合同排期' : '合同排期明细' }}</span>
          <n-tag v-if="!editable" size="small" :bordered="false" type="warning">只读</n-tag>
          <n-tooltip trigger="hover" placement="bottom-start">
            <template #trigger>
              <n-icon class="help-icon" :component="HelpCircleOutline" />
            </template>
            台账基准日 {{ batch.asOf }} · 来源第 {{ row.balance.sourceRow }} 行。实际发生日期须晚于台账基准日。
          </n-tooltip>
        </div>
      </template>

      <div class="dialog-body">
        <div class="contract-strip">
          <span class="contract-name">{{ row.balance.name }}</span>
          <span class="contract-meta">基准日 {{ batch.asOf }} · 来源第 {{ row.balance.sourceRow }} 行</span>
        </div>

        <div class="kind-tabs">
          <button
            v-for="k in kinds"
            :key="k"
            class="kind-tab"
            :class="{ active: active === k }"
            @click="active = k"
          >
            <span>{{ kindNames[k] }}</span>
            <span class="kind-pill" :class="{ full: Math.abs(kindShare(k) - 100) < 0.0001 }">
              {{ kindShare(k) }}%
            </span>
          </button>
        </div>

        <div class="balance-card">
          <div class="balance-top">
            <div class="balance-metric">
              <span class="balance-label">可排余额</span>
              <strong class="balance-value">¥ {{ amount(pool(row.balance, active)) }}</strong>
            </div>
            <div class="balance-metric right">
              <span class="balance-label">已分配比例</span>
              <div class="share-row">
                <strong class="share-value" :class="shareState.cls">{{ shares }}%</strong>
                <n-tag size="small" :bordered="false" :type="shareState.type">{{ shareState.label }}</n-tag>
              </div>
            </div>
          </div>
          <div class="progress-track">
            <div
              class="progress-fill"
              :class="shareState.cls"
              :style="{ width: barWidth + '%' }"
            />
          </div>
        </div>

        <n-alert v-if="pool(row.balance, active) == null" type="warning">
          台账余额待核对。原文：{{
            active === 'INVOICE'
              ? row.balance.rawInvoice
              : active === 'PAY'
                ? row.balance.rawPay
                : row.balance.rawReceipt
          }}
        </n-alert>

        <div v-if="!group.length" class="empty-note">尚未设置本项排期。</div>

        <div class="parts-list">
          <div v-for="(p, i) in group" :key="i" class="part-card">
            <div class="part-head">
              <div class="part-title-group">
                <n-tag size="small" :bordered="false" type="info">第 {{ i + 1 }} 期</n-tag>
                <span class="part-amount">本期金额 <b>¥ {{ amount(gross(i)) }}</b></span>
              </div>
              <n-button
                v-if="editable && !p.actuals.length"
                size="tiny"
                quaternary
                type="error"
                @click="remove(p)"
              >
                <template #icon><n-icon :component="TrashOutline" /></template>
                移除本期
              </n-button>
            </div>

            <div class="part-grid">
              <div class="field">
                <span class="field-label">分期比例</span>
                <n-input-number
                  v-model:value="p.percent"
                  size="small"
                  :min="0"
                  :max="100"
                  :show-button="false"
                  :disabled="!editable"
                >
                  <template #suffix>%</template>
                </n-input-number>
              </div>
              <div class="field">
                <span class="field-label">预计日期</span>
                <n-date-picker
                  v-model:formatted-value="p.due"
                  type="date"
                  value-format="yyyy-MM-dd"
                  size="small"
                  clearable
                  :disabled="!editable"
                  style="width: 100%"
                />
              </div>
            </div>

            <div v-if="p.actuals.length || editable" class="actuals-box">
              <div class="actuals-head">
                <span class="actuals-title">实际发生记录（{{ p.actuals.length }} 笔）</span>
                <n-button v-if="editable" text type="primary" size="tiny" @click="addActual(p)">
                  <template #icon><n-icon :component="AddOutline" /></template>
                  登记实际发生
                </n-button>
              </div>
              <div v-for="(a, j) in p.actuals" :key="j" class="actual-row">
                <n-date-picker
                  v-model:formatted-value="a.date"
                  type="date"
                  value-format="yyyy-MM-dd"
                  size="small"
                  placeholder="实际日期"
                  :disabled="!editable"
                  style="flex: 1"
                />
                <n-input-number
                  v-model:value="a.amount"
                  size="small"
                  :min="0.01"
                  :precision="2"
                  :show-button="false"
                  placeholder="实际金额"
                  :disabled="!editable"
                  style="flex: 1"
                >
                  <template #suffix>元</template>
                </n-input-number>
                <n-button v-if="editable" size="tiny" quaternary type="error" @click="p.actuals.splice(j, 1)">
                  <template #icon><n-icon :component="TrashOutline" /></template>
                </n-button>
              </div>
            </div>
          </div>
        </div>

        <n-button v-if="editable" dashed block size="small" @click="add(active)">
          <template #icon><n-icon :component="AddOutline" /></template>
          增加一期（{{ kindNames[active] }}）
        </n-button>
      </div>

      <template #footer>
        <div class="foot">
          <div class="foot-left">
            <n-popconfirm
              v-if="editable"
              positive-text="确认删除"
              negative-text="取消"
              @positive-click="removeContract"
            >
              <template #trigger>
                <n-button size="small" type="error" quaternary :disabled="busy">
                  <template #icon><n-icon :component="TrashOutline" /></template>
                  删除合同
                </n-button>
              </template>
              确定删除合同「{{ row.balance.code }}」及其全部排期记录吗？
            </n-popconfirm>
            <span class="foot-hint">实际发生日期须晚于基准日 {{ batch.asOf }}</span>
          </div>
          <div class="foot-actions">
            <n-button @click="emit('close')" :disabled="busy">{{ editable ? '取消' : '关闭' }}</n-button>
            <n-button v-if="editable" type="primary" :loading="busy" @click="save">保存排期</n-button>
          </div>
        </div>
      </template>
    </n-card>
  </n-modal>
</template>
<style scoped>
.dialog {
  width: min(780px, 96vw);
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
  gap: 14px;
}
.contract-strip {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}
.contract-name {
  font-size: 13.5px;
  font-weight: 600;
  color: var(--n-text-color-1, #1f2937);
}
.contract-meta {
  font-size: 12px;
  color: var(--n-text-color-3, #909399);
}
.kind-tabs {
  display: inline-flex;
  padding: 3px;
  border-radius: 8px;
  background: var(--n-action-color, #f1f5f9);
  gap: 4px;
  align-self: flex-start;
}
.kind-tab {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  border: 0;
  background: transparent;
  padding: 6px 14px;
  border-radius: 6px;
  cursor: pointer;
  font-size: 13px;
  color: var(--n-text-color-2, #4b5563);
  transition: all 0.15s ease;
}
.kind-tab.active {
  background: var(--n-card-color, #ffffff);
  color: var(--n-text-color-1, #111827);
  font-weight: 600;
  box-shadow: 0 1px 2px rgba(15, 23, 42, 0.08);
}
.kind-pill {
  font-size: 11px;
  padding: 0 6px;
  line-height: 17px;
  border-radius: 999px;
  background: rgba(148, 163, 184, 0.16);
  color: var(--n-text-color-2, #4b5563);
  font-variant-numeric: tabular-nums;
}
.kind-pill.full {
  background: rgba(24, 160, 88, 0.14);
  color: #18a058;
}
.balance-card {
  padding: 12px 16px;
  border-radius: 10px;
  border: 1px solid var(--n-border-color, #ebedf0);
  background: var(--n-action-color, #f8fafc);
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.balance-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}
.balance-metric {
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.balance-metric.right {
  align-items: flex-end;
}
.balance-label {
  font-size: 12px;
  color: var(--n-text-color-3, #6b7280);
}
.balance-value {
  font-size: 20px;
  font-weight: 700;
  font-variant-numeric: tabular-nums;
}
.share-row {
  display: flex;
  align-items: center;
  gap: 6px;
}
.share-value {
  font-size: 18px;
  font-weight: 700;
  font-variant-numeric: tabular-nums;
}
.share-value.is-success {
  color: #18a058;
}
.share-value.is-warning {
  color: #d97706;
}
.share-value.is-error {
  color: #d03050;
}
.progress-track {
  height: 6px;
  border-radius: 999px;
  background: rgba(148, 163, 184, 0.2);
  overflow: hidden;
}
.progress-fill {
  height: 100%;
  border-radius: 999px;
  transition: width 0.2s ease;
}
.progress-fill.is-success {
  background: #18a058;
}
.progress-fill.is-warning {
  background: #f0a020;
}
.progress-fill.is-error {
  background: #d03050;
}
.empty-note {
  padding: 20px;
  text-align: center;
  font-size: 12.5px;
  color: var(--n-text-color-3, #909399);
  border: 1px dashed var(--n-border-color, #dcdfe6);
  border-radius: 8px;
}
.parts-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.part-card {
  padding: 12px 14px;
  border-radius: 10px;
  border: 1px solid var(--n-border-color, #ebedf0);
  background: var(--n-action-color, #f8fafc);
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.part-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
}
.part-title-group {
  display: flex;
  align-items: center;
  gap: 10px;
}
.part-amount {
  font-size: 12.5px;
  color: var(--n-text-color-3, #6b7280);
  font-variant-numeric: tabular-nums;
}
.part-amount b {
  color: var(--n-text-color-1, #111827);
  font-weight: 600;
}
.part-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px 12px;
}
.field {
  display: flex;
  flex-direction: column;
  gap: 5px;
}
.field-label {
  font-size: 12px;
  color: var(--n-text-color-2, #4b5563);
}
.actuals-box {
  border-top: 1px dashed var(--n-border-color, #dcdfe6);
  padding-top: 10px;
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.actuals-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}
.actuals-title {
  font-size: 12px;
  color: var(--n-text-color-3, #6b7280);
}
.actual-row {
  display: flex;
  align-items: center;
  gap: 8px;
}
.foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}
.foot-left {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}
.foot-hint {
  font-size: 12px;
  color: var(--n-text-color-3, #6b7280);
}
.foot-actions {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
}
@media (max-width: 600px) {
  .part-grid {
    grid-template-columns: 1fr;
  }
}
</style>

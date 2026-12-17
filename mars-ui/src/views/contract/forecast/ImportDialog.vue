<script setup lang="ts">
import { ref, computed, h } from 'vue'
import {
  NModal,
  NCard,
  NButton,
  NIcon,
  NTag,
  NTooltip,
  NAlert,
  NCheckbox,
  NDataTable,
  NText,
  useMessage,
  type DataTableColumns,
} from 'naive-ui'
import { DownloadOutline, CloudUploadOutline, HelpCircleOutline } from '@vicons/ionicons5'
import { api, money, type ImportPreview, type ContractReconcile } from '@/api/forecast'

const emit = defineEmits<{ close: []; imported: [] }>()
const msg = useMessage()
const file = ref<File | null>(null)
const preview = ref<ImportPreview>()
const overwrite = ref(false)
const onlyDiff = ref(false)
const dragging = ref(false)
const busy = ref(false)
const fileInput = ref<HTMLInputElement | null>(null)

const diffCount = computed(
  () => (preview.value?.reconcile ?? []).filter((r) => nonzero(r.amountDiff) || nonzero(r.receiveDiff)).length
)

const filteredReconcile = computed(() => {
  const list = preview.value?.reconcile ?? []
  if (!onlyDiff.value) return list
  return list.filter((r) => nonzero(r.amountDiff) || nonzero(r.receiveDiff))
})

function formatSize(bytes: number) {
  if (bytes < 1024) return `${bytes} B`
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`
  return `${(bytes / (1024 * 1024)).toFixed(2)} MB`
}

function triggerPick() {
  fileInput.value?.click()
}

function setFile(picked: File | null) {
  if (picked && !picked.name.toLowerCase().endsWith('.xlsx')) {
    msg.warning('请上传 .xlsx 格式的工作簿文件')
    return
  }
  file.value = picked
  preview.value = undefined
  onlyDiff.value = false
}

async function downloadTemplate() {
  try {
    const blob = await api.template()
    if (blob.type.includes('json')) {
      const err = JSON.parse(await blob.text())
      throw new Error(err.message ?? '下载失败')
    }
    const href = URL.createObjectURL(blob)
    const a = document.createElement('a')
    a.href = href
    a.download = '乐易合同收付款预测-标准导入模板.xlsx'
    a.click()
    setTimeout(() => URL.revokeObjectURL(href), 1000)
  } catch (e) {
    msg.error(e instanceof Error ? e.message : '下载失败')
  }
}

function pick(e: Event) {
  const input = e.target as HTMLInputElement
  setFile(input.files?.[0] ?? null)
  input.value = ''
}

function onDrop(e: DragEvent) {
  dragging.value = false
  setFile(e.dataTransfer?.files?.[0] ?? null)
}

async function doPreview() {
  if (!file.value) {
    msg.warning('请选择标准导入模板 .xlsx 文件')
    return
  }
  busy.value = true
  try {
    preview.value = await api.importPreview(file.value)
  } catch (e) {
    msg.error(e instanceof Error ? e.message : '预览失败')
  } finally {
    busy.value = false
  }
}

async function confirm() {
  if (!file.value) return
  busy.value = true
  try {
    const r = await api.importNow(file.value, overwrite.value)
    msg.success(`导入完成：新增 ${r.created}，更新 ${r.updated}，跳过 ${r.skipped}，节点 ${r.nodes}`)
    emit('imported')
    emit('close')
  } catch (e) {
    msg.error(e instanceof Error ? e.message : '导入失败')
  } finally {
    busy.value = false
  }
}

function nonzero(v: number | null) {
  return v != null && Number(v) !== 0
}

function sumField(rows: ContractReconcile[], getter: (r: ContractReconcile) => number | null): number | null {
  let total: number | null = null
  for (const row of rows) {
    const val = getter(row)
    if (val != null) total = (total ?? 0) + Number(val)
  }
  return total
}

const columns: DataTableColumns<ContractReconcile> = [
  {
    title: '合同',
    key: 'code',
    minWidth: 145,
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

function previewSummary(pageData: ContractReconcile[]) {
  const amountDiff = sumField(pageData, (r) => r.amountDiff)
  const receiveDiff = sumField(pageData, (r) => r.receiveDiff)
  return {
    code: { value: h('span', { class: 'summary-label' }, `合计 (${pageData.length})`) },
    forecastAmount: { value: h('span', { class: 'num-cell summary-num' }, money(sumField(pageData, (r) => r.forecastAmount))) },
    ledgerAmount: { value: h('span', { class: 'num-cell summary-num' }, money(sumField(pageData, (r) => r.ledgerAmount))) },
    amountDiff: {
      value: h(
        NText,
        { type: nonzero(amountDiff) ? 'error' : undefined, class: 'num-cell summary-num' },
        { default: () => money(amountDiff) }
      ),
    },
    forecastReceive: { value: h('span', { class: 'num-cell summary-num' }, money(sumField(pageData, (r) => r.forecastReceive))) },
    ledgerReceivable: { value: h('span', { class: 'num-cell summary-num' }, money(sumField(pageData, (r) => r.ledgerReceivable))) },
    receiveDiff: {
      value: h(
        NText,
        { type: nonzero(receiveDiff) ? 'error' : undefined, class: 'num-cell summary-num' },
        { default: () => money(receiveDiff) }
      ),
    },
  }
}
</script>
<template>
  <n-modal :show="true" @update:show="(v) => !v && !busy && emit('close')">
    <n-card class="dialog" closable @close="!busy && emit('close')">
      <template #header>
        <div class="dialog-header">
          <span class="dialog-title">导入合同预测</span>
          <n-tag size="small" :bordered="false" type="success">.xlsx</n-tag>
          <n-tooltip trigger="hover" placement="bottom-start">
            <template #trigger>
              <n-icon class="help-icon" :component="HelpCircleOutline" />
            </template>
            按序号层级解析合同、子项目与收款节点（预付 / 到货 / 验收 / 质保）。供应商付款行与无法识别行会自动跳过，已存在合同默认跳过。
          </n-tooltip>
        </div>
      </template>
      <template #header-extra>
        <n-button size="small" quaternary @click="downloadTemplate" style="margin-right: 8px">
          <template #icon><n-icon :component="DownloadOutline" /></template>
          下载模板
        </n-button>
      </template>

      <div class="dialog-body">
        <input ref="fileInput" type="file" accept=".xlsx" class="hidden-input" @change="pick" />

        <div
          class="dropzone"
          :class="{ 'is-dragging': dragging, 'has-file': !!file }"
          @click="triggerPick"
          @dragover.prevent="dragging = true"
          @dragleave.prevent="dragging = false"
          @drop.prevent="onDrop"
        >
          <div class="dropzone-left">
            <div class="upload-icon-box">
              <n-icon :size="22" :component="CloudUploadOutline" />
            </div>
            <div class="dropzone-text">
              <template v-if="file">
                <div class="file-name">{{ file.name }}</div>
                <div class="file-meta">{{ formatSize(file.size) }} · 点击或拖拽可更换文件</div>
              </template>
              <template v-else>
                <div class="file-name">点击选择或拖拽「标准导入模板」Excel 文件到此处</div>
                <div class="file-meta">支持 .xlsx 格式，先核对解析结果与台账差异后再确认导入</div>
              </template>
            </div>
          </div>
          <div class="dropzone-actions" @click.stop>
            <n-button size="small" @click="triggerPick" :disabled="busy">
              {{ file ? '更换文件' : '选择文件' }}
            </n-button>
            <n-button size="small" type="primary" secondary :loading="busy" :disabled="!file" @click="doPreview">
              核对预览
            </n-button>
          </div>
        </div>

        <template v-if="preview">
          <div class="kpi-grid">
            <div class="kpi-card">
              <span class="kpi-label">识别合同</span>
              <strong class="kpi-value">{{ preview.contracts.length }} <small>份</small></strong>
            </div>
            <div class="kpi-card">
              <span class="kpi-label">解析收款节点</span>
              <strong class="kpi-value">{{ preview.nodeCount }} <small>个</small></strong>
            </div>
            <div class="kpi-card">
              <span class="kpi-label">台账核对</span>
              <strong class="kpi-value" :class="diffCount > 0 ? 'is-error' : 'is-success'">
                {{ diffCount > 0 ? `${diffCount} 份差异` : '全部一致' }}
              </strong>
            </div>
            <div class="kpi-card">
              <span class="kpi-label">解析提示</span>
              <strong class="kpi-value" :class="preview.warnings.length > 0 ? 'is-warning' : 'is-muted'">
                {{ preview.warnings.length }} <small>条</small>
              </strong>
            </div>
          </div>

          <div class="option-bar">
            <n-checkbox v-model:checked="overwrite">
              <span class="overwrite-label">覆盖已存在合同</span>
              <span class="overwrite-sub">（勾选后会重建对应合同的节点与实绩，默认跳过已存在合同）</span>
            </n-checkbox>
            <n-checkbox v-model:checked="onlyDiff" :disabled="diffCount === 0">
              只看有差异（{{ diffCount }}）
            </n-checkbox>
          </div>

          <n-alert v-if="preview.warnings.length" type="warning" title="导入解析提示" class="warnings">
            <div class="warnings-list">
              <div v-for="(w, i) in preview.warnings" :key="i">{{ w }}</div>
            </div>
          </n-alert>

          <n-data-table
            :columns="columns"
            :data="filteredReconcile"
            :row-key="(r: ContractReconcile) => r.code"
            :summary="previewSummary"
            :scroll-x="860"
            :max-height="320"
            size="small"
            striped
          />
        </template>
      </div>

      <template #footer>
        <div class="foot">
          <span class="foot-hint">
            <template v-if="preview">
              待导入 {{ preview.contracts.length }} 份合同 / {{ preview.nodeCount }} 个节点{{ overwrite ? '（覆盖模式）' : '（增量跳过已有）' }}
            </template>
            <template v-else>
              请先选择工作簿并点击「核对预览」
            </template>
          </span>
          <div class="foot-actions">
            <n-button :disabled="busy" @click="emit('close')">取消</n-button>
            <n-button v-if="preview" type="primary" :loading="busy" @click="confirm">确认导入</n-button>
          </div>
        </div>
      </template>
    </n-card>
  </n-modal>
</template>
<style scoped>
.dialog {
  width: min(1020px, 96vw);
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
.hidden-input {
  display: none;
}
.dropzone {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px 16px;
  flex-wrap: wrap;
  padding: 14px 16px;
  border-radius: 10px;
  border: 1.5px dashed var(--n-border-color, #d1d5db);
  background: var(--n-action-color, #f8fafc);
  cursor: pointer;
  transition: border-color 0.2s ease, background-color 0.2s ease;
}
.dropzone:hover,
.dropzone.is-dragging {
  border-color: #18a058;
  background: rgba(24, 160, 88, 0.04);
}
.dropzone.has-file {
  border-style: solid;
  border-color: rgba(24, 160, 88, 0.45);
}
.dropzone-left {
  display: flex;
  align-items: center;
  gap: 12px;
  min-width: 0;
}
.upload-icon-box {
  width: 40px;
  height: 40px;
  border-radius: 10px;
  background: rgba(24, 160, 88, 0.1);
  color: #18a058;
  display: flex;
  align-items: center;
  justify-content: center;
  flex: 0 0 auto;
}
.dropzone-text {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}
.file-name {
  font-size: 13px;
  font-weight: 600;
  color: var(--n-text-color-1, #1f2937);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.file-meta {
  font-size: 12px;
  color: var(--n-text-color-3, #6b7280);
}
.dropzone-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}
.kpi-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 10px;
}
.kpi-card {
  padding: 10px 14px;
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
.kpi-value {
  font-size: 18px;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
}
.kpi-value small {
  font-size: 12px;
  font-weight: 400;
  color: var(--n-text-color-3, #6b7280);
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
.kpi-value.is-muted {
  color: var(--n-text-color-3, #9ca3af);
}
.option-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px 16px;
  flex-wrap: wrap;
  padding: 10px 14px;
  border-radius: 8px;
  background: rgba(240, 160, 32, 0.08);
  border: 1px solid rgba(240, 160, 32, 0.25);
}
.overwrite-label {
  font-weight: 600;
  font-size: 12.5px;
  color: var(--n-text-color-1, #1f2937);
}
.overwrite-sub {
  font-size: 12px;
  color: var(--n-text-color-3, #6b7280);
}
.warnings {
  font-size: 12px;
}
.warnings-list {
  max-height: 110px;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 3px;
}
.dialog :deep(.contract-code-pill) {
  display: inline-block;
  padding: 1px 7px;
  border-radius: 5px;
  background: rgba(24, 160, 88, 0.1);
  color: #18a058;
  font-weight: 600;
  font-size: 12px;
  font-variant-numeric: tabular-nums;
}
.dialog :deep(.num-cell) {
  font-variant-numeric: tabular-nums;
}
.dialog :deep(.summary-label) {
  font-weight: 600;
  color: var(--n-text-color-2, #374151);
}
.dialog :deep(.summary-num) {
  font-weight: 600;
}
.foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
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
@media (max-width: 720px) {
  .kpi-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
</style>

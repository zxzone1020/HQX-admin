<script setup lang="ts">
import { ref, computed } from 'vue'
import {
  NModal,
  NCard,
  NButton,
  NCheckbox,
  NAlert,
  NTag,
  NIcon,
  NTooltip,
  NDatePicker,
  useMessage,
} from 'naive-ui'
import { CloudUploadOutline, HelpCircleOutline } from '@vicons/ionicons5'
import { api, amount, type Preview } from '@/api/bimonth'

const emit = defineEmits<{ close: []; imported: [id: string] }>()
const file = ref<File | null>(null)
const asOf = ref<string | null>(null)
const preview = ref<Preview>()
const loading = ref(false)
const dragging = ref(false)
const absorbed = ref(false)
const fileInput = ref<HTMLInputElement | null>(null)
const message = useMessage()

const needsConfirm = computed(() => preview.value?.contracts.some((c) => c.absorbedActuals > 0))
const totalAbsorbed = computed(() => (preview.value?.contracts ?? []).reduce((s, c) => s + c.absorbedActuals, 0))
const changedCount = computed(() =>
  (preview.value?.contracts ?? []).filter(
    (c) =>
      c.previous &&
      (['amount', 'unbilled', 'payable', 'receivable'] as const).some((k) => c.previous?.[k] !== c.current[k]),
  ).length,
)
const issueCount = computed(() =>
  (preview.value?.contracts ?? []).filter((c) => c.warnings.length > 0 || !!c.conflict).length,
)
const hasConflict = computed(() => (preview.value?.contracts ?? []).some((c) => !!c.conflict))

function formatSize(bytes: number) {
  if (bytes < 1024) return `${bytes} B`
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`
  return `${(bytes / (1024 * 1024)).toFixed(2)} MB`
}

function triggerPick() {
  if (!loading.value) fileInput.value?.click()
}

function setFile(picked: File | null) {
  if (picked && !picked.name.toLowerCase().endsWith('.xlsx')) {
    message.warning('请上传 .xlsx 格式的工作簿文件')
    return
  }
  file.value = picked
  preview.value = undefined
  absorbed.value = false
  const m = picked?.name.match(/(20\d{2})[.年_-](\d{1,2})[.月_-](\d{1,2})/)
  asOf.value = m ? m[1] + '-' + m[2].padStart(2, '0') + '-' + m[3].padStart(2, '0') : null
}

function choose(e: Event) {
  const input = e.target as HTMLInputElement
  setFile(input.files?.[0] ?? null)
  input.value = ''
}

function onDrop(e: DragEvent) {
  dragging.value = false
  if (!loading.value) setFile(e.dataTransfer?.files?.[0] ?? null)
}

function clearPreview() {
  preview.value = undefined
  absorbed.value = false
}

async function check() {
  if (!file.value || !asOf.value) return
  loading.value = true
  try {
    preview.value = await api.preview(file.value, asOf.value)
    absorbed.value = false
  } catch {
  } finally {
    loading.value = false
  }
}

async function confirm() {
  if (!file.value || !preview.value || !asOf.value) return
  loading.value = true
  try {
    const id =
      preview.value.existing ?? (await api.import(file.value, asOf.value, preview.value, absorbed.value))
    message.success(preview.value.existing ? '已打开已有台账' : '台账已导入')
    emit('imported', String(id))
  } catch {
  } finally {
    loading.value = false
  }
}
</script>
<template>
  <n-modal :show="true" @update:show="(v) => !v && !loading && emit('close')">
    <n-card class="dialog" closable @close="!loading && emit('close')">
      <template #header>
        <div class="dialog-header">
          <span class="dialog-title">导入销售合同台账</span>
          <n-tag size="small" :bordered="false" type="success">.xlsx</n-tag>
          <n-tooltip trigger="hover" placement="bottom-start">
            <template #trigger>
              <n-icon class="help-icon" :component="HelpCircleOutline" />
            </template>
            读取“汇总表”的合同总计行。台账基准日用于区分台账余额与之后登记的实际业务。
          </n-tooltip>
        </div>
      </template>

      <div class="dialog-body">
        <input ref="fileInput" type="file" accept=".xlsx" class="hidden-input" @change="choose" />

        <div class="upload-grid">
          <div
            class="dropzone"
            :class="{ 'is-dragging': dragging, 'has-file': !!file }"
            @click="triggerPick"
            @dragover.prevent="dragging = true"
            @dragleave.prevent="dragging = false"
            @drop.prevent="onDrop"
          >
            <div class="upload-icon-box">
              <n-icon :size="20" :component="CloudUploadOutline" />
            </div>
            <div class="dropzone-text">
              <template v-if="file">
                <div class="file-name">{{ file.name }}</div>
                <div class="file-meta">{{ formatSize(file.size) }} · 点击或拖拽可更换</div>
              </template>
              <template v-else>
                <div class="file-name">点击选择或拖拽销售合同台账 (.xlsx)</div>
                <div class="file-meta">文件名含日期时会自动识别基准日</div>
              </template>
            </div>
          </div>

          <div class="asof-card">
            <span class="field-label">台账基准日</span>
            <n-date-picker
              v-model:formatted-value="asOf"
              type="date"
              value-format="yyyy-MM-dd"
              size="small"
              placeholder="请选择基准日"
              :disabled="loading"
              style="width: 100%"
              @update:formatted-value="clearPreview"
            />
            <span class="field-hint">用于区分台账余额与后续实绩</span>
          </div>
        </div>

        <template v-if="preview">
          <div class="kpi-grid">
            <div class="kpi-card">
              <span class="kpi-label">识别合同</span>
              <strong class="kpi-value">{{ preview.contracts.length }} <small>份</small></strong>
            </div>
            <div class="kpi-card">
              <span class="kpi-label">余额有变动</span>
              <strong class="kpi-value" :class="changedCount > 0 ? 'is-info' : 'is-muted'">
                {{ changedCount }} <small>份</small>
              </strong>
            </div>
            <div class="kpi-card">
              <span class="kpi-label">提示 / 冲突</span>
              <strong class="kpi-value" :class="hasConflict ? 'is-error' : issueCount > 0 ? 'is-warning' : 'is-success'">
                {{ hasConflict ? '存在冲突' : issueCount > 0 ? `${issueCount} 项提示` : '无异常' }}
              </strong>
            </div>
            <div class="kpi-card">
              <span class="kpi-label">基准日前实绩</span>
              <strong class="kpi-value" :class="totalAbsorbed > 0 ? 'is-warning' : 'is-muted'">
                {{ totalAbsorbed }} <small>笔</small>
              </strong>
            </div>
          </div>

          <n-alert v-for="n in preview.notices" :key="n" type="info">{{ n }}</n-alert>

          <div v-if="needsConfirm" class="confirm-bar">
            <n-checkbox v-model:checked="absorbed">
              已核对新余额包含基准日及以前登记的实际发生额（{{ totalAbsorbed }} 笔）
            </n-checkbox>
          </div>

          <div v-if="preview.contracts.length" class="tablewrap">
            <table class="preview-table">
              <thead>
                <tr>
                  <th>合同 / 来源行</th>
                  <th>合同金额</th>
                  <th>未开票</th>
                  <th>未付款</th>
                  <th>未收款</th>
                </tr>
              </thead>
              <tbody>
                <template v-for="c in preview.contracts" :key="c.current.code">
                  <tr>
                    <td class="col-contract">
                      <div class="contract-line">
                        <span class="contract-code-pill">{{ c.current.code }}</span>
                        <span class="contract-name">{{ c.current.name }}</span>
                      </div>
                      <small class="source-meta">来源第 {{ c.current.sourceRow }} 行</small>
                    </td>
                    <td v-for="k in ['amount', 'unbilled', 'payable', 'receivable'] as const" :key="k">
                      <div>{{ amount(c.current[k]) }}</div>
                      <small v-if="c.previous && c.previous[k] !== c.current[k]" class="diff-prev">
                        原 {{ amount(c.previous[k]) }}
                      </small>
                    </td>
                  </tr>
                  <tr v-if="c.previous" class="sub-row">
                    <td colspan="5">
                      未执行排期（开票 / 付款 / 收款）：
                      <b>{{ c.pendingBefore.map((v) => amount(v)).join(' / ') }}</b>
                      →
                      <b>{{ c.pendingAfter.map((v) => amount(v)).join(' / ') }}</b>
                    </td>
                  </tr>
                  <tr v-if="c.warnings.length" class="warn-row">
                    <td colspan="5">{{ c.warnings.join(' · ') }}</td>
                  </tr>
                  <tr v-if="c.conflict" class="error-row">
                    <td colspan="5">{{ c.conflict }}</td>
                  </tr>
                </template>
              </tbody>
            </table>
          </div>
        </template>
      </div>

      <template #footer>
        <div class="foot">
          <span class="foot-hint">
            <template v-if="preview">
              {{ preview.existing ? '检测到相同内容台账，可直接打开已有版本' : `已预览 ${preview.contracts.length} 份合同，核对无误后确认导入` }}
            </template>
            <template v-else>
              请选择台账文件并确认基准日后点击「预览导入」
            </template>
          </span>
          <div class="foot-actions">
            <n-button @click="emit('close')" :disabled="loading">取消</n-button>
            <n-button
              v-if="!preview"
              type="primary"
              :loading="loading"
              :disabled="!file || !asOf"
              @click="check"
            >
              预览导入
            </n-button>
            <n-button
              v-else
              type="primary"
              :loading="loading"
              :disabled="(needsConfirm && !absorbed) || hasConflict"
              @click="confirm"
            >
              {{ preview.existing ? '查看已有台账' : '确认导入' }}
            </n-button>
          </div>
        </div>
      </template>
    </n-card>
  </n-modal>
</template>
<style scoped>
.dialog {
  width: min(960px, 96vw);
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
.upload-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.8fr) minmax(220px, 1fr);
  gap: 12px;
}
.dropzone {
  display: flex;
  align-items: center;
  gap: 12px;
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
.upload-icon-box {
  width: 38px;
  height: 38px;
  border-radius: 9px;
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
.asof-card {
  padding: 10px 14px;
  border-radius: 10px;
  border: 1px solid var(--n-border-color, #ebedf0);
  background: var(--n-action-color, #f8fafc);
  display: flex;
  flex-direction: column;
  justify-content: center;
  gap: 5px;
}
.field-label {
  font-size: 12px;
  font-weight: 500;
  color: var(--n-text-color-2, #4b5563);
}
.field-hint {
  font-size: 11px;
  color: var(--n-text-color-3, #909399);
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
.kpi-value.is-info {
  color: #2080f0;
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
.confirm-bar {
  padding: 10px 14px;
  border-radius: 8px;
  background: rgba(240, 160, 32, 0.08);
  border: 1px solid rgba(240, 160, 32, 0.25);
}
.tablewrap {
  overflow: auto;
  max-height: 340px;
  border: 1px solid var(--n-border-color, #ebedf0);
  border-radius: 8px;
}
.preview-table {
  border-collapse: collapse;
  width: 100%;
  font-size: 12.5px;
  font-variant-numeric: tabular-nums;
}
.preview-table th,
.preview-table td {
  padding: 9px 10px;
  text-align: right;
  border-bottom: 1px solid var(--n-border-color, #f0f1f3);
  white-space: nowrap;
}
.preview-table thead th {
  position: sticky;
  top: 0;
  z-index: 1;
  background: var(--n-action-color, #f8fafc);
  font-weight: 600;
  color: var(--n-text-color-2, #4b5563);
  border-bottom-color: var(--n-border-color, #e5e7eb);
}
.preview-table td:first-child,
.preview-table th:first-child {
  text-align: left;
}
.col-contract {
  max-width: 340px;
  white-space: normal !important;
}
.contract-line {
  display: flex;
  align-items: center;
  gap: 8px;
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
.contract-name {
  color: var(--n-text-color-1, #1f2937);
  font-weight: 500;
}
.source-meta,
.diff-prev {
  display: block;
  font-size: 11.5px;
  color: var(--n-text-color-3, #909399);
  margin-top: 2px;
}
.diff-prev {
  color: #d97706;
}
.sub-row td {
  text-align: left !important;
  background: var(--n-action-color, #f8fafc);
  color: var(--n-text-color-2, #4b5563);
  font-size: 12px;
  padding: 6px 10px;
}
.warn-row td {
  text-align: left !important;
  background: rgba(240, 160, 32, 0.08);
  color: #b45309;
  font-size: 12px;
  padding: 6px 10px;
}
.error-row td {
  text-align: left !important;
  background: rgba(208, 48, 80, 0.08);
  color: #d03050;
  font-size: 12px;
  padding: 6px 10px;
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
  .upload-grid,
  .kpi-grid {
    grid-template-columns: 1fr;
  }
}
</style>

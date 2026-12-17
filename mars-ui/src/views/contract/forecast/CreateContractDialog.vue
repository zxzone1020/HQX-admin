<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useMessage } from 'naive-ui'
import { CloseOutline, FlashOutline, SaveOutline } from '@vicons/ionicons5'
import { api, money } from '@/api/forecast'

const emit = defineEmits<{ close: []; created: [code: string] }>()
const msg = useMessage()
const loading = ref(false)
const saving = ref(false)

const subprojectPresets = [
  '整体(不分批)',
  '第一批',
  '第二批',
  '第三批',
  '子项目A',
  '子项目B',
  '子项目C',
  '1#机组',
  '2#机组',
]

const form = reactive({
  code: '',
  name: '',
  subproject: '',
  amount: null as number | null,
  prepayRatio: 10,
  arrivalRatio: 30,
  acceptanceRatio: 55,
  warrantyRatio: 5,
  accountMonths: 2,
  warrantyMonths: 24,
  signDate: null as string | null,
  arrivalDate: null as string | null,
  acceptanceDate: null as string | null,
  accepted: false,
})

const subprojectOptions = computed(() => {
  const q = form.subproject.trim().toLowerCase()
  return subprojectPresets
    .filter((item) => !q || item.toLowerCase().includes(q))
    .map((item) => ({ label: item, value: item }))
})

const ratioTotal = computed(() => {
  const sum =
    (form.prepayRatio || 0) +
    (form.arrivalRatio || 0) +
    (form.acceptanceRatio || 0) +
    (form.warrantyRatio || 0)
  return Math.round(sum * 100) / 100
})

const ratioStatus = computed<'ok' | 'over' | 'under'>(() => {
  if (ratioTotal.value === 100) return 'ok'
  return ratioTotal.value > 100 ? 'over' : 'under'
})

function nodePreview(ratio: number) {
  if (!form.amount || !ratio) return '—'
  return `${money(Math.round(form.amount * ratio) / 100)} 元`
}

function autoFillAcceptance() {
  const rest =
    100 - (form.prepayRatio || 0) - (form.arrivalRatio || 0) - (form.warrantyRatio || 0)
  form.acceptanceRatio = Math.max(0, Math.round(rest * 100) / 100)
}

async function loadDefaults() {
  loading.value = true
  try {
    const s = await api.setting()
    form.prepayRatio = Number(s.prepayRatio ?? 10)
    form.arrivalRatio = Number(s.arrivalRatio ?? 30)
    form.acceptanceRatio = Number(s.acceptanceRatio ?? 55)
    form.warrantyRatio = Number(s.warrantyRatio ?? 5)
    form.accountMonths = s.accountMonths ?? 2
    form.warrantyMonths = s.warrantyMonths ?? 24
  } catch {
    // 保留表单内置默认值
  } finally {
    loading.value = false
  }
}

async function submit() {
  if (!form.code.trim()) {
    msg.warning('请填写合同编号')
    return
  }
  if (!form.name.trim()) {
    msg.warning('请填写合同名称')
    return
  }
  if (!form.amount || form.amount <= 0) {
    msg.warning('请填写大于 0 的合同含税金额')
    return
  }
  if (ratioTotal.value > 100) {
    msg.warning('各节点比例合计不能超过 100%')
    return
  }
  saving.value = true
  try {
    const code = form.code.trim()
    await api.createContract({
      code,
      name: form.name.trim(),
      subproject: form.subproject.trim(),
      amount: form.amount,
      prepayRatio: form.prepayRatio || 0,
      arrivalRatio: form.arrivalRatio || 0,
      acceptanceRatio: form.acceptanceRatio || 0,
      warrantyRatio: form.warrantyRatio || 0,
      accountMonths: form.accountMonths ?? 2,
      warrantyMonths: form.warrantyMonths ?? 24,
      signDate: form.signDate,
      arrivalDate: form.arrivalDate,
      acceptanceDate: form.acceptanceDate,
      accepted: form.accepted,
    })
    msg.success('合同已新增并生成初始收款节点')
    emit('created', code)
    emit('close')
  } catch (e: unknown) {
    msg.error((e as { message?: string })?.message || '新增失败')
  } finally {
    saving.value = false
  }
}

onMounted(loadDefaults)
</script>
<template>
  <n-modal :show="true" :mask-closable="false" @update:show="(v) => !v && emit('close')">
    <n-card
      class="create-dialog"
      :bordered="false"
      :segmented="{ content: true, footer: 'soft' }"
      content-style="padding: 16px 20px; overflow-y: auto; max-height: 72vh;"
    >
      <template #header>
        <div class="dialog-head">
          <span class="dialog-title">手动新增合同</span>
          <n-tag size="small" :bordered="false" type="info">保存后自动生成收款节点</n-tag>
        </div>
      </template>
      <template #header-extra>
        <n-button quaternary circle size="small" @click="emit('close')">
          <template #icon><n-icon :component="CloseOutline" /></template>
        </n-button>
      </template>

      <n-spin :show="loading">
        <div class="section-stack">
          <section class="section-box">
            <div class="section-head">
              <span class="section-title">合同基础信息</span>
              <span class="section-hint">带 * 为必填项，子项目/批次可下拉选择或直接手填</span>
            </div>
            <div class="base-grid">
              <div class="field">
                <label>合同编号 <span class="req">*</span></label>
                <n-input v-model:value="form.code" placeholder="如 7300000001" clearable />
              </div>
              <div class="field">
                <label>合同含税金额（元） <span class="req">*</span></label>
                <n-input-number
                  v-model:value="form.amount"
                  :min="0.01"
                  :precision="2"
                  :show-button="false"
                  placeholder="请输入含税总额"
                  style="width: 100%"
                />
              </div>
              <div class="field field-wide">
                <label>合同名称 <span class="req">*</span></label>
                <n-input v-model:value="form.name" placeholder="请输入项目或合同名称" clearable />
              </div>
              <div class="field">
                <label>子项目 / 批次</label>
                <n-auto-complete
                  v-model:value="form.subproject"
                  :options="subprojectOptions"
                  :get-show="() => true"
                  placeholder="留空或选整体(不分批)"
                  clearable
                />
              </div>
            </div>
          </section>

          <section class="section-box">
            <div class="section-head">
              <div>
                <span class="section-title">收款节点比例与账期</span>
                <span class="section-hint">填 0% 则不生成对应节点</span>
              </div>
              <div class="ratio-summary">
                <n-tag
                  size="small"
                  :bordered="false"
                  :type="ratioStatus === 'ok' ? 'success' : ratioStatus === 'over' ? 'error' : 'warning'"
                >
                  合计 {{ ratioTotal }}%
                </n-tag>
                <n-button
                  v-if="ratioTotal !== 100"
                  size="tiny"
                  quaternary
                  type="primary"
                  @click="autoFillAcceptance"
                >
                  <template #icon><n-icon :component="FlashOutline" /></template>
                  补齐验收比例
                </n-button>
              </div>
            </div>

            <div class="ratio-bar">
              <div class="seg seg-prepay" :style="{ width: `${Math.min(form.prepayRatio || 0, 100)}%` }" />
              <div class="seg seg-arrival" :style="{ width: `${Math.min(form.arrivalRatio || 0, 100)}%` }" />
              <div class="seg seg-accept" :style="{ width: `${Math.min(form.acceptanceRatio || 0, 100)}%` }" />
              <div class="seg seg-warranty" :style="{ width: `${Math.min(form.warrantyRatio || 0, 100)}%` }" />
            </div>

            <div class="ratio-grid">
              <div class="field">
                <label><span class="dot dot-prepay" />预付比例</label>
                <n-input-number v-model:value="form.prepayRatio" :min="0" :max="100" :precision="2" size="small">
                  <template #suffix>%</template>
                </n-input-number>
                <span class="amt-preview">{{ nodePreview(form.prepayRatio) }}</span>
              </div>
              <div class="field">
                <label><span class="dot dot-arrival" />到货比例</label>
                <n-input-number v-model:value="form.arrivalRatio" :min="0" :max="100" :precision="2" size="small">
                  <template #suffix>%</template>
                </n-input-number>
                <span class="amt-preview">{{ nodePreview(form.arrivalRatio) }}</span>
              </div>
              <div class="field">
                <label><span class="dot dot-accept" />验收比例</label>
                <n-input-number v-model:value="form.acceptanceRatio" :min="0" :max="100" :precision="2" size="small">
                  <template #suffix>%</template>
                </n-input-number>
                <span class="amt-preview">{{ nodePreview(form.acceptanceRatio) }}</span>
              </div>
              <div class="field">
                <label><span class="dot dot-warranty" />质保金比例</label>
                <n-input-number v-model:value="form.warrantyRatio" :min="0" :max="100" :precision="2" size="small">
                  <template #suffix>%</template>
                </n-input-number>
                <span class="amt-preview">{{ nodePreview(form.warrantyRatio) }}</span>
              </div>
            </div>

            <div class="term-grid">
              <div class="field">
                <label>收款账期</label>
                <n-input-number v-model:value="form.accountMonths" :min="0" :max="36" :precision="0" size="small">
                  <template #suffix>个月</template>
                </n-input-number>
              </div>
              <div class="field">
                <label>质保期限</label>
                <n-input-number v-model:value="form.warrantyMonths" :min="0" :max="120" :precision="0" size="small">
                  <template #suffix>个月</template>
                </n-input-number>
              </div>
            </div>
          </section>

          <section class="section-box">
            <div class="section-head">
              <span class="section-title">关键节点日期（选填）</span>
              <div class="accept-toggle">
                <span class="section-hint">已实际验收</span>
                <n-switch v-model:value="form.accepted" size="small" />
              </div>
            </div>
            <div class="date-grid">
              <div class="field">
                <label>签订日期</label>
                <n-date-picker
                  v-model:formatted-value="form.signDate"
                  type="date"
                  value-format="yyyy-MM-dd"
                  clearable
                  size="small"
                  style="width: 100%"
                />
              </div>
              <div class="field">
                <label>到货日期</label>
                <n-date-picker
                  v-model:formatted-value="form.arrivalDate"
                  type="date"
                  value-format="yyyy-MM-dd"
                  clearable
                  size="small"
                  style="width: 100%"
                />
              </div>
              <div class="field">
                <label>{{ form.accepted ? '实际验收日期' : '预计验收日期' }}</label>
                <n-date-picker
                  v-model:formatted-value="form.acceptanceDate"
                  type="date"
                  value-format="yyyy-MM-dd"
                  clearable
                  size="small"
                  style="width: 100%"
                />
              </div>
            </div>
          </section>
        </div>
      </n-spin>

      <template #footer>
        <div class="dialog-footer">
          <span class="footer-note">新增后可在合同详情中继续追加节点、登记开票或回款实绩</span>
          <n-space :size="10">
            <n-button :disabled="saving" @click="emit('close')">取消</n-button>
            <n-button type="primary" :loading="saving" @click="submit">
              <template #icon><n-icon :component="SaveOutline" /></template>
              保存新增
            </n-button>
          </n-space>
        </div>
      </template>
    </n-card>
  </n-modal>
</template>
<style scoped>
.create-dialog {
  width: min(720px, 95vw);
}
.dialog-head {
  display: flex;
  align-items: center;
  gap: 10px;
}
.dialog-title {
  font-size: 16px;
  font-weight: 600;
}
.section-stack {
  display: flex;
  flex-direction: column;
  gap: 14px;
}
.section-box {
  padding: 14px 16px;
  border-radius: 10px;
  background: var(--n-action-color, #f8fafc);
  border: 1px solid var(--n-border-color, #e5e7eb);
}
.section-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 10px;
  margin-bottom: 12px;
  flex-wrap: wrap;
}
.section-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--n-text-color-1, #0f172a);
  margin-right: 8px;
}
.section-hint {
  font-size: 12px;
  color: var(--n-text-color-3, #64748b);
}
.base-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}
.field-wide {
  grid-column: span 1;
}
.ratio-summary,
.accept-toggle {
  display: flex;
  align-items: center;
  gap: 8px;
}
.ratio-bar {
  height: 7px;
  border-radius: 999px;
  overflow: hidden;
  display: flex;
  background: rgba(148, 163, 184, 0.22);
  margin-bottom: 12px;
}
.seg {
  height: 100%;
  transition: width 0.2s ease;
}
.seg-prepay,
.dot-prepay {
  background: #3b82f6;
}
.seg-arrival,
.dot-arrival {
  background: #10b981;
}
.seg-accept,
.dot-accept {
  background: #8b5cf6;
}
.seg-warranty,
.dot-warranty {
  background: #f59e0b;
}
.ratio-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 10px;
}
.term-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
  margin-top: 12px;
}
.date-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 12px;
}
.field {
  display: flex;
  flex-direction: column;
  gap: 5px;
}
.field label {
  font-size: 12px;
  color: var(--n-text-color-2, #475569);
  display: flex;
  align-items: center;
  gap: 5px;
}
.req {
  color: #ef4444;
}
.dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  display: inline-block;
}
.amt-preview {
  font-size: 11px;
  color: var(--n-text-color-3, #64748b);
  font-variant-numeric: tabular-nums;
}
.dialog-footer {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
}
.footer-note {
  font-size: 12px;
  color: var(--n-text-color-3, #64748b);
}
@media (max-width: 640px) {
  .base-grid,
  .ratio-grid,
  .term-grid,
  .date-grid {
    grid-template-columns: 1fr;
  }
}
</style>

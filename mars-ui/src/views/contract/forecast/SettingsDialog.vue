<script setup lang="ts">
import { onMounted, ref, computed } from 'vue'
import { NModal, NCard, NButton, NInputNumber, NTag, NTooltip, NIcon, NSpin, useMessage } from 'naive-ui'
import { HelpCircleOutline } from '@vicons/ionicons5'
import { api, type Setting } from '@/api/forecast'

const emit = defineEmits<{ close: []; saved: [] }>()
const msg = useMessage()
const form = ref<Setting>({
  prepayRatio: 10,
  arrivalRatio: 30,
  acceptanceRatio: 55,
  warrantyRatio: 5,
  accountMonths: 2,
  warrantyMonths: 24,
  dueSoonDays: 30,
})
const loading = ref(false)
const busy = ref(false)

const suggested = computed(() => {
  const used =
    Number(form.value.prepayRatio ?? 0) +
    Number(form.value.arrivalRatio ?? 0) +
    Number(form.value.warrantyRatio ?? 0)
  return Math.max(0, Math.round((100 - used) * 100) / 100)
})

const totalRatio = computed(() => {
  const sum =
    Number(form.value.prepayRatio ?? 0) +
    Number(form.value.arrivalRatio ?? 0) +
    Number(form.value.acceptanceRatio ?? 0) +
    Number(form.value.warrantyRatio ?? 0)
  return Math.round(sum * 100) / 100
})

const ratioState = computed(() => {
  if (Math.abs(totalRatio.value - 100) < 0.005) return { label: '已配满 100%', type: 'success' as const, cls: 'is-success' }
  if (totalRatio.value > 100) return { label: `超出 ${Math.round((totalRatio.value - 100) * 100) / 100}%`, type: 'error' as const, cls: 'is-error' }
  return { label: `剩余 ${Math.round((100 - totalRatio.value) * 100) / 100}%`, type: 'warning' as const, cls: 'is-warning' }
})

const segments = computed(() => {
  const base = Math.max(totalRatio.value, 100)
  return [
    { key: 'prepay', label: '预付', value: Number(form.value.prepayRatio ?? 0), width: (Number(form.value.prepayRatio ?? 0) / base) * 100, color: '#2080f0' },
    { key: 'arrival', label: '到货', value: Number(form.value.arrivalRatio ?? 0), width: (Number(form.value.arrivalRatio ?? 0) / base) * 100, color: '#06b6d4' },
    { key: 'acceptance', label: '验收', value: Number(form.value.acceptanceRatio ?? 0), width: (Number(form.value.acceptanceRatio ?? 0) / base) * 100, color: '#18a058' },
    { key: 'warranty', label: '质保', value: Number(form.value.warrantyRatio ?? 0), width: (Number(form.value.warrantyRatio ?? 0) / base) * 100, color: '#f0a020' },
  ]
})

function applySuggested() {
  form.value.acceptanceRatio = suggested.value
}

async function load() {
  loading.value = true
  try {
    form.value = await api.setting()
  } catch (e) {
    msg.error(e instanceof Error ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
}

async function save() {
  busy.value = true
  try {
    await api.saveSetting(form.value)
    msg.success('默认参数已保存')
    emit('saved')
    emit('close')
  } catch (e) {
    msg.error(e instanceof Error ? e.message : '保存失败')
  } finally {
    busy.value = false
  }
}

onMounted(load)
</script>
<template>
  <n-modal :show="true" @update:show="(v) => !v && !busy && emit('close')">
    <n-card class="dialog" closable @close="!busy && emit('close')">
      <template #header>
        <div class="dialog-header">
          <span class="dialog-title">默认预测参数</span>
          <n-tag size="small" :bordered="false" type="info">全局生效</n-tag>
          <n-tooltip trigger="hover" placement="bottom-start">
            <template #trigger>
              <n-icon class="help-icon" :component="HelpCircleOutline" />
            </template>
            新建合同或导入时采用的默认比例与期限；各合同仍可在收付款详情节点里单独覆盖。
          </n-tooltip>
        </div>
      </template>

      <n-spin :show="loading">
        <div class="dialog-body">
          <div class="ratio-overview">
            <div class="ratio-head">
              <div class="ratio-title-group">
                <span class="ratio-label">默认收款比例合计</span>
                <strong class="ratio-total" :class="ratioState.cls">{{ totalRatio }}%</strong>
                <n-tag size="small" :bordered="false" :type="ratioState.type">{{ ratioState.label }}</n-tag>
              </div>
              <n-button
                v-if="Math.abs(Number(form.acceptanceRatio ?? 0) - suggested) >= 0.005"
                size="tiny"
                type="primary"
                secondary
                @click="applySuggested"
              >
                验收自动补齐为 {{ suggested }}%
              </n-button>
            </div>

            <div class="ratio-bar">
              <div
                v-for="seg in segments"
                :key="seg.key"
                class="ratio-seg"
                :style="{ width: seg.width + '%', background: seg.color }"
                :title="`${seg.label} ${seg.value}%`"
              />
            </div>

            <div class="ratio-legend">
              <span v-for="seg in segments" :key="seg.key" class="legend-item">
                <i class="legend-dot" :style="{ background: seg.color }" />
                {{ seg.label }} <b>{{ seg.value }}%</b>
              </span>
            </div>
          </div>

          <section class="section">
            <div class="section-head">
              <span class="section-title">收款节点默认比例</span>
              <span class="section-sub">验收建议值 = 100% − 预付 − 到货 − 质保（当前 {{ suggested }}%）</span>
            </div>
            <div class="ratio-grid">
              <div class="field-card">
                <span class="field-label"><i class="legend-dot" style="background: #2080f0" />预付比例</span>
                <n-input-number v-model:value="form.prepayRatio" size="small" :min="0" :max="100" :precision="2" :show-button="false">
                  <template #suffix>%</template>
                </n-input-number>
              </div>
              <div class="field-card">
                <span class="field-label"><i class="legend-dot" style="background: #06b6d4" />到货比例</span>
                <n-input-number v-model:value="form.arrivalRatio" size="small" :min="0" :max="100" :precision="2" :show-button="false">
                  <template #suffix>%</template>
                </n-input-number>
              </div>
              <div class="field-card">
                <span class="field-label"><i class="legend-dot" style="background: #18a058" />验收比例</span>
                <n-input-number v-model:value="form.acceptanceRatio" size="small" :min="0" :max="100" :precision="2" :show-button="false">
                  <template #suffix>%</template>
                </n-input-number>
              </div>
              <div class="field-card">
                <span class="field-label"><i class="legend-dot" style="background: #f0a020" />质保比例</span>
                <n-input-number v-model:value="form.warrantyRatio" size="small" :min="0" :max="100" :precision="2" :show-button="false">
                  <template #suffix>%</template>
                </n-input-number>
              </div>
            </div>
          </section>

          <section class="section">
            <div class="section-head">
              <span class="section-title">账期与质保到期规则</span>
              <span class="section-sub">用于自动推算预计收款日与质保金预警状态</span>
            </div>
            <div class="term-grid">
              <div class="field-card">
                <span class="field-label">默认账期</span>
                <n-input-number v-model:value="form.accountMonths" size="small" :min="0" :max="60" :precision="0" :show-button="false">
                  <template #suffix>个月</template>
                </n-input-number>
                <span class="field-hint">开票后顺延自然月</span>
              </div>
              <div class="field-card">
                <span class="field-label">质保期限</span>
                <n-input-number v-model:value="form.warrantyMonths" size="small" :min="0" :max="120" :precision="0" :show-button="false">
                  <template #suffix>个月</template>
                </n-input-number>
                <span class="field-hint">验收日起算质保到期</span>
              </div>
              <div class="field-card">
                <span class="field-label">临期提醒</span>
                <n-input-number v-model:value="form.dueSoonDays" size="small" :min="0" :max="180" :precision="0" :show-button="false">
                  <template #suffix>天</template>
                </n-input-number>
                <span class="field-hint">到期前自动标为即将到期</span>
              </div>
            </div>
          </section>
        </div>
      </n-spin>

      <template #footer>
        <div class="foot">
          <span class="foot-summary">
            开票后 +{{ form.accountMonths ?? 0 }} 月收款 · 验收后 +{{ form.warrantyMonths ?? 0 }} 月收质保 · 提前 {{ form.dueSoonDays ?? 0 }} 天预警
          </span>
          <div class="foot-actions">
            <n-button :disabled="busy" @click="emit('close')">取消</n-button>
            <n-button type="primary" :loading="busy" @click="save">保存参数</n-button>
          </div>
        </div>
      </template>
    </n-card>
  </n-modal>
</template>
<style scoped>
.dialog {
  width: min(720px, 96vw);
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
  gap: 16px;
}
.ratio-overview {
  padding: 14px 16px;
  border-radius: 10px;
  border: 1px solid var(--n-border-color, #ebedf0);
  background: var(--n-action-color, #f8fafc);
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.ratio-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  flex-wrap: wrap;
}
.ratio-title-group {
  display: flex;
  align-items: center;
  gap: 8px;
}
.ratio-label {
  font-size: 12.5px;
  color: var(--n-text-color-3, #6b7280);
}
.ratio-total {
  font-size: 20px;
  font-weight: 700;
  font-variant-numeric: tabular-nums;
}
.ratio-total.is-success {
  color: #18a058;
}
.ratio-total.is-warning {
  color: #d97706;
}
.ratio-total.is-error {
  color: #d03050;
}
.ratio-bar {
  display: flex;
  height: 8px;
  border-radius: 999px;
  overflow: hidden;
  background: rgba(148, 163, 184, 0.2);
}
.ratio-seg {
  transition: width 0.2s ease;
}
.ratio-legend {
  display: flex;
  align-items: center;
  gap: 14px;
  flex-wrap: wrap;
  font-size: 12px;
  color: var(--n-text-color-2, #4b5563);
}
.legend-item {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-variant-numeric: tabular-nums;
}
.legend-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  display: inline-block;
}
.section {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.section-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
  flex-wrap: wrap;
}
.section-title {
  font-size: 13.5px;
  font-weight: 600;
}
.section-sub {
  font-size: 12px;
  color: var(--n-text-color-3, #909399);
}
.ratio-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 10px;
}
.term-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 10px;
}
.field-card {
  padding: 10px 12px;
  border-radius: 8px;
  border: 1px solid var(--n-border-color, #ebedf0);
  background: var(--n-action-color, #f8fafc);
  display: flex;
  flex-direction: column;
  gap: 6px;
}
.field-label {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  font-weight: 500;
  color: var(--n-text-color-2, #4b5563);
}
.field-hint {
  font-size: 11px;
  color: var(--n-text-color-3, #909399);
}
.foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}
.foot-summary {
  font-size: 12px;
  color: var(--n-text-color-3, #6b7280);
  font-variant-numeric: tabular-nums;
}
.foot-actions {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
}
@media (max-width: 640px) {
  .ratio-grid,
  .term-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
</style>

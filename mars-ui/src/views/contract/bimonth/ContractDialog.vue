<script setup lang="ts">
import { ref, computed } from 'vue'
import {
  NModal,
  NCard,
  NButton,
  NInput,
  NInputNumber,
  NDatePicker,
  NTag,
  useMessage,
} from 'naive-ui'
import { api, amount, type Balance, type Batch } from '@/api/bimonth'

const props = defineProps<{
  mode: 'create' | 'edit'
  batch: Batch | null
  revision: string
  balance?: Balance | null
}>()

const emit = defineEmits<{ close: []; saved: [batchId?: string] }>()
const msg = useMessage()
const busy = ref(false)

function todayStr() {
  const now = new Date()
  const y = now.getFullYear()
  const m = String(now.getMonth() + 1).padStart(2, '0')
  const d = String(now.getDate()).padStart(2, '0')
  return `${y}-${m}-${d}`
}

const asOf = ref<string>(props.batch?.asOf ?? todayStr())
const code = ref<string>(props.balance?.code ?? '')
const name = ref<string>(props.balance?.name ?? '')
const contractAmount = ref<number | null>(
  props.balance?.amount != null ? Number(props.balance.amount) : null,
)
const unbilled = ref<number | null>(
  props.balance?.unbilled != null ? Number(props.balance.unbilled) : null,
)
const payable = ref<number | null>(
  props.balance?.payable != null ? Number(props.balance.payable) : null,
)
const receivable = ref<number | null>(
  props.balance?.receivable != null ? Number(props.balance.receivable) : null,
)

const invoicedPreview = computed(() => {
  if (contractAmount.value == null || unbilled.value == null) return null
  return Number((contractAmount.value - unbilled.value).toFixed(2))
})

async function submit() {
  const trimmedCode = code.value.trim()
  const trimmedName = name.value.trim()
  if (!trimmedCode) {
    msg.warning('请填写合同编号')
    return
  }
  if (!trimmedName) {
    msg.warning('请填写销售合同名称')
    return
  }
  busy.value = true
  try {
    const payload = {
      batchId: props.batch?.id ?? null,
      revision: props.revision,
      asOf: props.batch ? null : asOf.value,
      code: trimmedCode,
      name: trimmedName,
      amount: contractAmount.value,
      unbilled: unbilled.value,
      payable: payable.value,
      receivable: receivable.value,
    }
    if (props.mode === 'create') {
      const batchId = await api.createContract(payload)
      msg.success('合同已新增')
      emit('saved', batchId)
    } else {
      await api.updateContract(payload)
      msg.success('合同信息已更新')
      emit('saved')
    }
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
          <span class="dialog-title">{{ mode === 'create' ? '新增合同' : '编辑合同信息' }}</span>
          <n-tag v-if="batch" size="small" :bordered="false" type="info">
            当前台账 #{{ batch.id }} · 基准日 {{ batch.asOf }}
          </n-tag>
          <n-tag v-else size="small" :bordered="false" type="success">
            自动建立手动台账
          </n-tag>
        </div>
      </template>

      <div class="form-body">
        <div v-if="mode === 'create' && !batch" class="field">
          <label class="field-label">台账基准日 <span class="req">*</span></label>
          <n-date-picker
            v-model:formatted-value="asOf"
            type="date"
            value-format="yyyy-MM-dd"
            :clearable="false"
            style="width: 100%"
          />
          <span class="field-tip">首次手动新增合同时会自动创建一个台账版本。</span>
        </div>

        <div class="grid-2">
          <div class="field">
            <label class="field-label">合同编号 <span class="req">*</span></label>
            <n-input
              v-model:value="code"
              :disabled="mode === 'edit'"
              maxlength="100"
              placeholder="如 LY2026-001"
            />
          </div>
          <div class="field">
            <label class="field-label">合同金额（元）</label>
            <n-input-number
              v-model:value="contractAmount"
              :min="0"
              :precision="2"
              :show-button="false"
              placeholder="输入合同含税总额"
              style="width: 100%"
            />
          </div>
        </div>

        <div class="field">
          <label class="field-label">销售合同名称 <span class="req">*</span></label>
          <n-input
            v-model:value="name"
            maxlength="512"
            placeholder="输入完整合同名称或项目名称"
          />
        </div>

        <div class="section-label">当前台账余额（用于双月排期基数，可先留空后续补充）</div>

        <div class="grid-3">
          <div class="field">
            <label class="field-label">未开票余额（元）</label>
            <n-input-number
              v-model:value="unbilled"
              :min="0"
              :precision="2"
              :show-button="false"
              placeholder="待开票基数"
              style="width: 100%"
            />
          </div>
          <div class="field">
            <label class="field-label">应付供应商余额（元）</label>
            <n-input-number
              v-model:value="payable"
              :min="0"
              :precision="2"
              :show-button="false"
              placeholder="待付款基数"
              style="width: 100%"
            />
          </div>
          <div class="field">
            <label class="field-label">应收客户余额（元）</label>
            <n-input-number
              v-model:value="receivable"
              :min="0"
              :precision="2"
              :show-button="false"
              placeholder="待收款基数"
              style="width: 100%"
            />
          </div>
        </div>

        <div v-if="invoicedPreview != null" class="preview-strip">
          <span>自动推算累计已开票金额：</span>
          <strong>¥ {{ amount(invoicedPreview) }}</strong>
        </div>
      </div>

      <template #footer>
        <div class="foot">
          <n-button :disabled="busy" @click="emit('close')">取消</n-button>
          <n-button type="primary" :loading="busy" @click="submit">
            {{ mode === 'create' ? '确认新增' : '保存修改' }}
          </n-button>
        </div>
      </template>
    </n-card>
  </n-modal>
</template>

<style scoped>
.dialog {
  width: min(620px, 94vw);
  border-radius: 12px;
}
.dialog :deep(.n-card__footer) {
  border-top: 1px solid var(--n-border-color, #efeff5);
  padding: 12px 24px;
}
.dialog-header {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.dialog-title {
  font-size: 16px;
  font-weight: 600;
}
.form-body {
  display: flex;
  flex-direction: column;
  gap: 14px;
}
.grid-2 {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}
.grid-3 {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 12px;
}
.field {
  display: flex;
  flex-direction: column;
  gap: 5px;
}
.field-label {
  font-size: 12.5px;
  font-weight: 500;
  color: var(--n-text-color-2, #4b5563);
}
.req {
  color: #d03050;
}
.field-tip {
  font-size: 12px;
  color: var(--n-text-color-3, #909399);
}
.section-label {
  font-size: 12px;
  color: var(--n-text-color-3, #6b7280);
  padding-top: 4px;
  border-top: 1px dashed var(--n-border-color, #e5e7eb);
}
.preview-strip {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 10px 14px;
  border-radius: 8px;
  background: var(--n-action-color, #f8fafc);
  border: 1px solid var(--n-border-color, #ebedf0);
  font-size: 13px;
  color: var(--n-text-color-2, #4b5563);
}
.preview-strip strong {
  font-size: 15px;
  color: #18a058;
  font-variant-numeric: tabular-nums;
}
.foot {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
}
@media (max-width: 600px) {
  .grid-2,
  .grid-3 {
    grid-template-columns: 1fr;
  }
}
</style>

<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import EfDatePicker from '@/components/common/EfDatePicker.vue'
import EfSelect from '@/components/common/EfSelect.vue'
import { TASK_FIELDS, TASK_TYPE_LABELS, type BatchTask, type CompleteTaskInput } from '@/api/types/task'
import { FIELD_OPTION_LABELS } from '@/api/types/event'

const props = defineProps<{
  modelValue: boolean
  task: BatchTask | null
  isPending?: boolean
  error?: Error | null
}>()

const emit = defineEmits<{
  (e: 'update:modelValue', value: boolean): void
  (e: 'confirm', payload: CompleteTaskInput): void
}>()

const toLocalInput = (d: Date) => {
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`
}

const occurredAt = ref('')
const data = ref<Record<string, unknown>>({})
const notes = ref('')

const fields = computed(() => (props.task ? TASK_FIELDS[props.task.taskType] ?? [] : []))

const asOptions = (options?: string[]) =>
  (options ?? []).map((o) => ({ value: o, label: FIELD_OPTION_LABELS[o] ?? o }))

const numericError = (value: unknown) => {
  if (value === '' || value === undefined || value === null) return ''
  const n = Number(value)
  if (!Number.isFinite(n)) return 'Giá trị phải là số hợp lệ.'
  return n < 0 ? 'Không được nhập số âm.' : ''
}
const numericErrors = computed(() => {
  const errors: Record<string, string> = {}
  for (const f of fields.value) {
    if (f.type !== 'number') continue
    const msg = numericError(data.value[f.key])
    if (msg) errors[f.key] = msg
  }
  return errors
})
const invalidLabels = computed(() =>
  fields.value.filter((f) => numericErrors.value[f.key]).map((f) => f.label),
)
const missingFields = computed(() =>
  fields.value
    .filter((f) => {
      const value = data.value[f.key]
      return value === '' || value === undefined || value === null
    })
    .map((f) => f.label),
)
const canComplete = computed(
  () => missingFields.value.length === 0 && invalidLabels.value.length === 0,
)
const formHint = computed(() => {
  const parts: string[] = []
  if (missingFields.value.length) parts.push(`Còn thiếu: ${missingFields.value.join(', ')}.`)
  if (invalidLabels.value.length)
    parts.push(`Giá trị không hợp lệ: ${invalidLabels.value.join(', ')}.`)
  return parts.join(' ')
})
const title = computed(() =>
  props.task ? `Hoàn thành: ${TASK_TYPE_LABELS[props.task.taskType] ?? 'công việc'}` : 'Hoàn thành công việc',
)

watch(
  () => props.modelValue,
  (open) => {
    if (!open) return
    occurredAt.value = toLocalInput(new Date())
    data.value = {}
    notes.value = ''
  },
)

const onConfirm = () => {
  if (!canComplete.value) return
  const payload: Record<string, unknown> = {}
  for (const f of fields.value) {
    const value = data.value[f.key]
    if (value === '' || value === undefined || value === null) continue
    payload[f.key] = f.type === 'number' ? Number(value) : value
  }
  emit('confirm', {
    occurredAt: new Date(occurredAt.value).toISOString(),
    data: payload,
    notes: notes.value.trim() || undefined,
  })
}
</script>

<template>
  <BModal
    :model-value="modelValue"
    :title="title"
    ok-title="Hoàn thành"
    :ok-disabled="!canComplete"
    cancel-title="Hủy"
    :ok-loading="isPending"
    @ok.prevent="onConfirm"
    centered
    no-trap
    @update:model-value="emit('update:modelValue', $event)"
  >
    <div class="ef-stack">
      <div v-if="task?.description" class="ef-callout">{{ task.description }}</div>
      <div>
        <label for="task-occurred-at" class="ef-label">Thời điểm</label>
        <EfDatePicker
          id="task-occurred-at"
          v-model="occurredAt"
          mode="datetime"
          label="Thời điểm"
          placeholder="dd/mm/yyyy hh:mm"
        />
      </div>
      <div v-for="f in fields" :key="f.key">
        <label :for="`task-field-${f.key}`" class="ef-label">{{ f.label }}</label>
        <EfSelect
          v-if="f.type === 'select'"
          :id="`task-field-${f.key}`"
          :model-value="(data[f.key] ?? null) as string | number | null"
          @update:model-value="(v) => (data[f.key] = v)"
          :label="f.label"
          placeholder="Chọn"
          :options="asOptions(f.options)"
        />
        <input
          v-else
          :id="`task-field-${f.key}`"
          v-model="data[f.key]"
          :type="f.type"
          class="form-control"
          :class="{ 'is-invalid': numericErrors[f.key] }"
          :aria-invalid="numericErrors[f.key] ? 'true' : undefined"
          :min="f.type === 'number' ? '0' : undefined"
          :step="f.type === 'number' ? 'any' : undefined"
        />
        <div v-if="numericErrors[f.key]" class="invalid-feedback d-block">
          {{ numericErrors[f.key] }}
        </div>
      </div>
      <div>
        <label for="task-complete-notes" class="ef-label">Ghi chú hoàn thành</label>
        <textarea id="task-complete-notes" v-model="notes" class="form-control" rows="2" />
      </div>
      <div v-if="error" class="alert alert-danger mb-0">{{ error.message }}</div>
      <p v-else-if="formHint" class="ef-help mb-0">{{ formHint }}</p>
    </div>
  </BModal>
</template>

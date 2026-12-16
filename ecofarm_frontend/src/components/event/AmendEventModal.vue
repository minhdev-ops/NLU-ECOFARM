<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import EfDatePicker from '@/components/common/EfDatePicker.vue'
import EfSelect from '@/components/common/EfSelect.vue'
import { useAmendEventMutation, useEventQuery } from '@/composables/useEventReview'
import { toast } from '@/composables/useToast'
import {
  AMEND_REASONS_REOPENING_TASK,
  AMEND_REASONS_REQUIRING_NOTE,
  AMEND_REASON_LABELS,
  EVENT_FIELDS,
  EVENT_TYPE_LABELS,
  FIELD_OPTION_LABELS,
  type AmendReason,
  type CultivationEvent,
  type EventType,
} from '@/api/types/event'

const props = defineProps<{
  modelValue: boolean
  eventId: number
  defaultReason?: AmendReason
  taskContext?: { taskType: string; workerName?: string | null } | null
}>()

const emit = defineEmits<{
  (e: 'update:modelValue', value: boolean): void
  (e: 'amended'): void
}>()

const toLocalInput = (iso: string | number | null | undefined) => {
  const d = iso ? new Date(iso) : new Date()
  if (Number.isNaN(d.getTime())) return ''
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`
}

const eventIdRef = computed(() => (props.modelValue ? props.eventId : null))
const { data: event, isLoading: isEventLoading } = useEventQuery(eventIdRef)
const mutation = useAmendEventMutation()

const occurredAt = ref('')
const data = ref<Record<string, unknown>>({})
const reasonCode = ref<AmendReason>(props.defaultReason ?? 'WRONG_QUANTITY')
const note = ref('')

const fields = computed(() => (event.value ? EVENT_FIELDS[event.value.eventType] ?? [] : []))
const currentEntries = computed(() =>
  fields.value.map((f) => ({
    key: f.key,
    label: f.label,
    value: event.value?.data?.[f.key] ?? '—',
  })),
)
const formData = computed(() => data.value as Record<string, string | number | undefined>)
const setFormField = (key: string, value: unknown) => {
  if (typeof value === 'string' || typeof value === 'number') {
    data.value[key] = value
  } else {
    delete data.value[key]
  }
}

const reasonOptions = Object.entries(AMEND_REASON_LABELS) as [AmendReason, string][]
const reasonOptionItems = reasonOptions.map(([value, label]) => ({ value, label }))
const asOptions = (options?: string[]) => (options ?? []).map((o) => ({ value: o, label: FIELD_OPTION_LABELS[o] ?? o }))

const noteRequired = computed(() => AMEND_REASONS_REQUIRING_NOTE.has(reasonCode.value))
const willReopenTask = computed(() => AMEND_REASONS_REOPENING_TASK.has(reasonCode.value))

const missingFields = computed(() => {
  const missing: string[] = []
  if (!occurredAt.value) missing.push('Thời điểm')
  for (const f of fields.value) {
    const val = data.value[f.key]
    if (val === '' || val === undefined || val === null) {
      missing.push(f.label)
    }
  }
  if (noteRequired.value && !note.value.trim()) {
    missing.push('Ghi chú')
  }
  return missing
})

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
const canSubmit = computed(
  () =>
    !!event.value &&
    missingFields.value.length === 0 &&
    invalidLabels.value.length === 0 &&
    !mutation.isPending.value,
)

const hydrateFromEvent = (value: CultivationEvent) => {
  occurredAt.value = toLocalInput(value.occurredAt ?? value.recordedAt)
  const nextData: Record<string, unknown> = { ...(value.data ?? {}) }
  const defs = EVENT_FIELDS[value.eventType] ?? []
  for (const f of defs) {
    if (f.type === 'datetime-local') {
      const raw = nextData[f.key]
      nextData[f.key] = toLocalInput(typeof raw === 'string' || typeof raw === 'number' ? raw : value.occurredAt)
    }
  }
  data.value = nextData
}

watch(
  () => props.modelValue,
  (open) => {
    if (!open) return
    mutation.reset()
    occurredAt.value = ''
    data.value = {}
    reasonCode.value = props.defaultReason ?? (props.taskContext ? 'TASK_COMPLETED' : 'WRONG_QUANTITY')
    note.value = ''
    if (event.value) {
      hydrateFromEvent(event.value)
    }
  },
  { immediate: true },
)

watch(
  event,
  (value) => {
    if (!value || !props.modelValue) return
    hydrateFromEvent(value)
  },
  { immediate: true },
)

const onSubmit = () => {
  if (!canSubmit.value) return
  const cleaned: Record<string, unknown> = {}
  for (const f of fields.value) {
    const value = data.value[f.key]
    if (value === '' || value === undefined || value === null) continue
    if (f.type === 'number') {
      cleaned[f.key] = Number(value)
    } else if (f.type === 'datetime-local') {
      const parsed = new Date(String(value))
      cleaned[f.key] = Number.isNaN(parsed.getTime()) ? String(value) : parsed.toISOString()
    } else {
      cleaned[f.key] = value
    }
  }
  const reopened = willReopenTask.value && Boolean(props.taskContext)
  mutation.mutate(
    {
      id: props.eventId,
      input: {
        occurredAt: new Date(occurredAt.value).toISOString(),
        data: cleaned,
        amendReason: reasonCode.value,
        notes: note.value.trim() || undefined,
      },
    },
    {
      onSuccess: () => {
        toast.success(
          reopened || willReopenTask.value
            ? 'Đã đính chính nhật ký và cập nhật trạng thái công việc.'
            : 'Đã đính chính sự kiện canh tác.',
        )
        emit('amended')
        emit('update:modelValue', false)
      },
    },
  )
}
</script>

<template>
  <BModal
    :model-value="modelValue"
    :title="taskContext ? `Đính chính công việc: ${EVENT_TYPE_LABELS[taskContext.taskType as EventType] ?? taskContext.taskType}` : 'Đính chính sự kiện'"
    ok-title="Gửi đính chính"
    cancel-title="Hủy"
    :ok-loading="mutation.isPending.value"
    :ok-disabled="!canSubmit"
    @ok.prevent="onSubmit"
    centered
    @update:model-value="emit('update:modelValue', $event)"
  >
    <div v-if="isEventLoading && !event" class="ef-stack" aria-hidden="true">
      <div class="ef-skeleton" style="height: 72px"></div>
      <div class="ef-skeleton" style="height: 40px"></div>
      <div class="ef-skeleton" style="height: 40px"></div>
    </div>

    <div v-else class="ef-stack">
      <div v-if="taskContext" class="ef-callout">
        Công nhân thực hiện: <strong>{{ taskContext.workerName || 'Chưa phân công' }}</strong>
      </div>

      <div v-if="event" class="ef-ledger">
        <div class="ef-ledger__title mb-2">Giá trị hiện tại</div>
        <dl class="ef-data-list">
          <div v-for="entry in currentEntries" :key="entry.key" class="ef-data-list__row">
            <dt>{{ entry.label }}</dt>
            <dd>{{ String(entry.value) }}</dd>
          </div>
          <div class="ef-data-list__row">
            <dt>Người ghi</dt>
            <dd>{{ event.recordedByName ?? '—' }}</dd>
          </div>
        </dl>
      </div>

      <div>
        <span class="ef-label d-block">Thời điểm</span>
        <EfDatePicker
          id="amend-occurred-at"
          v-model="occurredAt"
          mode="datetime"
          label="Thời điểm"
          placeholder="dd/mm/yyyy hh:mm"
        />
      </div>

      <div v-for="f in fields" :key="f.key">
        <label :for="`amend-field-${f.key}`" class="ef-label">{{ f.label }}</label>
        <EfSelect
          v-if="f.type === 'select'"
          :id="`amend-field-${f.key}`"
          :model-value="(formData[f.key] ?? null) as string | number | null"
          :label="f.label"
          placeholder="Chọn"
          :options="asOptions(f.options)"
          @update:model-value="(v) => setFormField(f.key, v)"
        />
        <EfDatePicker
          v-else-if="f.type === 'datetime-local'"
          :id="`amend-field-${f.key}`"
          :model-value="String(formData[f.key] ?? '')"
          mode="datetime"
          :label="f.label"
          placeholder="dd/mm/yyyy hh:mm"
          @update:model-value="(v) => setFormField(f.key, v)"
        />
        <BFormInput
          v-else
          :id="`amend-field-${f.key}`"
          :model-value="formData[f.key]"
          :type="f.type"
          :min="f.type === 'number' ? '0' : undefined"
          :step="f.type === 'number' ? 'any' : undefined"
          :class="{ 'is-invalid': numericErrors[f.key] }"
          :aria-invalid="numericErrors[f.key] ? 'true' : undefined"
          @update:model-value="(v) => setFormField(f.key, v)"
        />
        <div v-if="numericErrors[f.key]" class="invalid-feedback d-block">
          {{ numericErrors[f.key] }}
        </div>
      </div>

      <div>
        <span class="ef-label d-block">Lý do đính chính</span>
        <EfSelect
          id="amend-reason"
          v-model="reasonCode"
          label="Lý do đính chính"
          placeholder="Chọn lý do"
          :options="reasonOptionItems"
        />
      </div>

      <BAlert v-if="willReopenTask" variant="warning" class="small mb-0">
        Lý do này sẽ tự động mở lại công việc liên kết (nếu có) về trạng thái
        <strong>Đang thực hiện</strong> để công nhân làm lại và báo cáo lại.
      </BAlert>

      <div>
        <label for="amend-note" class="ef-label">
          Ghi chú<span v-if="noteRequired" class="text-danger"> *</span>
        </label>
        <textarea
          id="amend-note"
          v-model="note"
          class="form-control"
          rows="2"
          :placeholder="noteRequired ? 'Nhập mô tả chi tiết tình trạng / lý do đính chính...' : 'Ghi chú bổ sung (tùy chọn)'"
        />
      </div>

      <p v-if="missingFields.length || invalidLabels.length" class="ef-help mb-0">
        <span v-if="missingFields.length">Còn thiếu: {{ missingFields.join(', ') }}.</span>
        <span v-if="invalidLabels.length">
          Giá trị không hợp lệ: {{ invalidLabels.join(', ') }}.
        </span>
      </p>

      <div v-if="mutation.isError.value" class="alert alert-danger mb-0">
        {{ mutation.error.value?.message }}
      </div>
    </div>
  </BModal>
</template>

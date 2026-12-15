<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import EfDatePicker from '@/components/common/EfDatePicker.vue'
import EfSelect from '@/components/common/EfSelect.vue'
import { dateInputToEpochMs, type BatchStatus } from '@/api/types/batch'
import {
  TASK_TYPE_LABELS,
  allowedTaskTypesForStatus,
  type CreateTaskInput,
  type TaskType,
} from '@/api/types/task'
import { useAssignedWorkersQuery } from '@/composables/useBatches'

const props = defineProps<{
  modelValue: boolean
  batchId: number
  batchStatus?: BatchStatus
  workers: { id: number; fullName: string }[]
  isPending?: boolean
  error?: Error | null
}>()

const emit = defineEmits<{
  (e: 'update:modelValue', value: boolean): void
  (e: 'confirm', payload: CreateTaskInput): void
}>()

const workerId = ref<number | null>(null)
const taskType = ref<TaskType | ''>('')
const selectedRole = ref<'FARMER' | 'QUALITY_CONTROL'>('FARMER')
const dueDate = ref('')
const description = ref('')

const roleRef = computed(() => selectedRole.value)
const batchIdRef = computed(() => props.batchId)
const { data: assignedWorkers } = useAssignedWorkersQuery(batchIdRef, roleRef)

const workerOptionItems = computed(() => {
  const source = assignedWorkers.value?.content ?? props.workers
  return source
    .filter((w) => !('roles' in w) || (w as { roles: string[] }).roles.includes(selectedRole.value))
    .map((w) => ({ value: w.id, label: w.fullName }))
})
const taskTypeOptions = computed(() => {
  const types = allowedTaskTypesForStatus(props.batchStatus, selectedRole.value)
  return types.map((t) => ({ value: t, label: TASK_TYPE_LABELS[t] ?? t }))
})
const canConfirm = computed(() => workerId.value !== null && taskType.value !== '')
const submitting = ref(false)
const isSubmitting = computed(() => Boolean(props.isPending) || submitting.value)

watch(selectedRole, () => {
  taskType.value = ''
  workerId.value = null
})

watch(
  () => props.batchStatus,
  () => {
    if (taskType.value && !taskTypeOptions.value.some((o) => o.value === taskType.value)) {
      taskType.value = ''
    }
  },
)

watch(
  () => props.modelValue,
  (open) => {
    submitting.value = false
    if (open) {
      workerId.value = null
      taskType.value = ''
      dueDate.value = ''
      description.value = ''
    }
  },
)

watch(
  () => props.isPending,
  (pending) => {
    if (!pending) submitting.value = false
  },
)

watch(
  () => props.error,
  () => {
    submitting.value = false
  },
)

const onConfirm = () => {
  if (isSubmitting.value || workerId.value === null || taskType.value === '') return
  submitting.value = true
  emit('confirm', {
    workerId: workerId.value,
    taskType: taskType.value,
    dueDate: dateInputToEpochMs(dueDate.value),
    description: description.value.trim() || undefined,
  })
}
</script>

<template>
  <BModal
    :model-value="modelValue"
    title="Giao việc"
    ok-title="Giao việc"
    cancel-title="Hủy"
    :ok-loading="isSubmitting"
    :ok-disabled="!canConfirm || isSubmitting"
    @ok.prevent="onConfirm"
    centered
    no-trap
    @update:model-value="emit('update:modelValue', $event)"
  >
    <div class="ef-stack">
      <div class="tcm-role-switch">
        <label>
          <input v-model="selectedRole" type="radio" value="FARMER" />
          Nông dân
        </label>
        <label>
          <input v-model="selectedRole" type="radio" value="QUALITY_CONTROL" />
          Kiểm định
        </label>
      </div>
      <div>
        <span class="ef-label d-block">Công nhân</span>
        <EfSelect
          id="task-worker"
          v-model="workerId"
          label="công nhân"
          placeholder="Chọn công nhân"
          :options="workerOptionItems"
        />
      </div>
      <div>
        <span class="ef-label d-block">Loại công việc</span>
        <EfSelect
          id="task-type"
          v-model="taskType"
          label="loại công việc"
          placeholder="Chọn loại công việc"
          :options="taskTypeOptions"
        />
        <p v-if="taskTypeOptions.length === 0" class="ef-help mb-0 mt-1">
          {{
            selectedRole === 'QUALITY_CONTROL'
              ? 'Kiểm định chỉ giao được khi lô ở giai đoạn Cách ly (PHI) hoặc Lấy mẫu & QC.'
              : 'Không có công việc phù hợp với trạng thái hiện tại của lô.'
          }}
        </p>
      </div>
      <div>
        <span class="ef-label d-block">Hạn hoàn thành (tuỳ chọn)</span>
        <EfDatePicker id="task-due-date" v-model="dueDate" label="hạn hoàn thành" />
      </div>
      <div>
        <label for="task-note" class="ef-label">Mô tả / Ghi chú</label>
        <textarea id="task-note" v-model="description" class="form-control" rows="2" />
      </div>
      <div v-if="error" class="alert alert-danger mb-0">{{ error.message }}</div>
    </div>
  </BModal>
</template>

<style scoped>
.tcm-role-switch {
  display: inline-flex;
  align-self: flex-start;
  gap: 4px;
  padding: 2px;
  border: 1px solid var(--line-strong);
  border-radius: var(--radius-md);
  background: var(--surface-2);
}

.tcm-role-switch label {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 4px 10px;
  border-radius: var(--radius-sm, 6px);
  font-size: var(--fs-xs);
  font-weight: 600;
  color: var(--ink-700);
  cursor: pointer;
}

.tcm-role-switch label:has(input:checked) {
  background: var(--surface);
  color: var(--ink-900);
  box-shadow: var(--shadow-xs);
}

.tcm-role-switch input {
  margin: 0;
  accent-color: var(--brand-600);
}
</style>

<script setup lang="ts">
import { computed, ref } from 'vue'
import { useQuery } from '@tanstack/vue-query'
import SoftBadge from '@/components/common/SoftBadge.vue'
import RejectEventModal from '@/components/event/RejectEventModal.vue'
import AmendEventModal from '@/components/event/AmendEventModal.vue'
import ReassignApproverModal from '@/components/event/ReassignApproverModal.vue'
import { attachmentService } from '@/api/services/attachment.service'
import { useApproveEventMutation, useConvertEventToTaskMutation, useEventQuery } from '@/composables/useEventReview'
import { useBatchQuery } from '@/composables/useBatches'
import { isLocked, type BatchStatus } from '@/api/types/batch'
import { useEventReviewStore, useUserStore } from '@/stores'
import {
  AMEND_REASON_LABELS,
  CHAIN_STATUS_LABELS,
  CHAIN_STATUS_TONES,
  EVENT_FIELDS,
  EVENT_TYPE_LABELS,
  REVIEW_STATUS_LABELS,
  REVIEW_STATUS_TONES,
  formatEventTime,
  isAmendableEvent,
  type EventType,
} from '@/api/types/event'

const props = defineProps<{ eventId: number }>()

const store = useEventReviewStore()
const userStore = useUserStore()
const isAdmin = computed(() => (userStore.user?.role ?? []).includes('ADMIN'))
const eventIdRef = computed(() => props.eventId)
const { data: event, isLoading, isError, error } = useEventQuery(eventIdRef)
const { data: attachments } = useQuery({
  queryKey: ['event-attachments', eventIdRef],
  queryFn: () => attachmentService.listByEvent(eventIdRef.value),
  enabled: () => eventIdRef.value > 0,
})
const isImageAttachment = (fileType?: string | null) =>
  Boolean(fileType && fileType.toLowerCase().startsWith('image/'))
const approveMutation = useApproveEventMutation()
const convertMutation = useConvertEventToTaskMutation()
const batchIdRef = computed(() => event.value?.batchId ?? 0)
const { data: batch } = useBatchQuery(batchIdRef)

const canConvertToTask = computed(() => {
  if (!event.value) return false
  return (
    event.value.reviewStatus === 'UNREVIEWED' &&
    !event.value.taskId &&
    !!batch.value &&
    !isLocked(batch.value.status as BatchStatus)
  )
})
const converted = ref(false)

const convertToTask = () => {
  converted.value = false
  convertMutation.mutate(props.eventId, { onSuccess: () => (converted.value = true) })
}

const typeLabel = (type: string) => EVENT_TYPE_LABELS[type as EventType] ?? type

const fields = computed(() => (event.value ? EVENT_FIELDS[event.value.eventType] ?? [] : []))

const entries = computed(() => {
  const data = event.value?.data ?? {}
  return Object.entries(data).map(([key, value]) => ({
    key,
    label: fields.value.find((f) => f.key === key)?.label ?? key,
    value: value === null || value === undefined ? '—' : String(value),
  }))
})

const amendLabel = computed(() => {
  const reason = event.value?.amendReason
  return reason ? AMEND_REASON_LABELS[reason as keyof typeof AMEND_REASON_LABELS] ?? reason : null
})

const showApproveConfirm = ref(false)
const approved = ref(false)
const showTech = ref(false)

const confirmApprove = () => {
  approved.value = false
  approveMutation.mutate(props.eventId, {
    onSuccess: () => {
      showApproveConfirm.value = false
      approved.value = true
    },
  })
}

const rejectOpen = computed({
  get: () => store.rejectTargetId === props.eventId,
  set: (open) => (open ? store.openReject(props.eventId) : store.closeReject()),
})

const amendOpen = computed({
  get: () => store.amendTargetId === props.eventId,
  set: (open) => (open ? store.openAmend(props.eventId) : store.closeAmend()),
})

const reassignOpen = ref(false)
const reassigned = ref(false)
</script>

<template>
  <div>
    <div v-if="isLoading" class="ef-skeleton-stack" aria-hidden="true">
      <div class="ef-skeleton" style="width: 45%"></div>
      <div class="ef-skeleton" style="width: 70%"></div>
      <div class="ef-skeleton" style="width: 100%"></div>
    </div>

    <BAlert v-else-if="isError" variant="danger" class="mb-0">
      Không tải được sự kiện: {{ error?.message }}
    </BAlert>

    <div v-else-if="event" class="ef-stack">
      <header class="ef-detail-head">
        <div class="ef-detail-head__row">
          <span class="ef-detail-head__code">{{ event.batchCode ?? `#${event.batchId}` }}</span>
          <SoftBadge
            :label="REVIEW_STATUS_LABELS[event.reviewStatus]"
            :variant="REVIEW_STATUS_TONES[event.reviewStatus]"
          />
          <SoftBadge
            v-if="event.status"
            :label="CHAIN_STATUS_LABELS[event.status]"
            :variant="CHAIN_STATUS_TONES[event.status]"
          />
        </div>
        <h2 class="ef-detail-head__title">{{ typeLabel(event.eventType) }}</h2>
        <p v-if="event.greenhouseName" class="ef-detail-head__sub">{{ event.greenhouseName }}</p>
      </header>

      <div class="ef-meta">
        <div>
          <div class="ef-meta__label">Người ghi</div>
          <div class="ef-meta__value">{{ event.recordedByName ?? '—' }}</div>
        </div>
        <div>
          <div class="ef-meta__label">Ghi lúc</div>
          <div class="ef-meta__value">{{ formatEventTime(event.recordedAt) }}</div>
        </div>
        <div>
          <div class="ef-meta__label">Thời điểm</div>
          <div class="ef-meta__value">{{ formatEventTime(event.occurredAt) }}</div>
        </div>
      </div>

      <section class="ef-panel">
        <div class="ef-panel__head">
          <h3 class="ef-panel__title">Dữ liệu</h3>
        </div>
        <div class="ef-panel__body">
          <p v-if="entries.length === 0" class="ef-muted mb-0">Không có dữ liệu</p>
          <dl v-else class="ef-data-list">
            <div v-for="entry in entries" :key="entry.key" class="ef-data-list__row">
              <dt>{{ entry.label }}</dt>
              <dd>{{ entry.value }}</dd>
            </div>
          </dl>
        </div>
      </section>

      <div>
        <BButton
          size="sm"
          variant="outline-secondary"
          :aria-expanded="showTech"
          @click="showTech = !showTech"
        >
          <FontAwesomeIcon :icon="showTech ? 'chevron-up' : 'chevron-down'" aria-hidden="true" />
          {{ showTech ? 'Ẩn thông tin kỹ thuật' : 'Thông tin kỹ thuật' }}
        </BButton>

        <div v-if="showTech" class="ef-panel mt-2">
          <div class="ef-panel__body ef-panel__body--tight">
            <div class="ef-kv">
              <span>Hash:</span>
              <span v-if="event.eventHash" class="ef-mono" :title="event.eventHash">
                {{ event.eventHash }}
              </span>
              <span v-else>—</span>
            </div>
            <div class="ef-kv">
              <span>Chuỗi:</span>
              <span>{{ event.status ? CHAIN_STATUS_LABELS[event.status] : '—' }}</span>
            </div>
            <div class="ef-kv">
              <span>Duyệt:</span>
              <span>{{ REVIEW_STATUS_LABELS[event.reviewStatus] }}</span>
            </div>
            <div class="ef-kv">
              <span>Ghi lúc:</span>
              <span>{{ formatEventTime(event.recordedAt) }}</span>
            </div>
            <div class="ef-kv">
              <span>Prev Hash:</span>
              <span v-if="event.prevHash" class="ef-mono" :title="event.prevHash">
                {{ event.prevHash }}
              </span>
              <span v-else>—</span>
            </div>
            <div class="ef-kv">
              <span>Merkle proof:</span>
              <span>{{ event.merkleProof ? 'Đã có Merkle proof' : 'Chưa neo Polygon' }}</span>
            </div>
          </div>
        </div>
      </div>

      <section v-if="attachments?.length" class="ef-panel">
        <div class="ef-panel__head">
          <h3 class="ef-panel__title">Tệp đính kèm ({{ attachments.length }})</h3>
        </div>
        <div class="ef-panel__body d-flex flex-wrap gap-3">
          <a
            v-for="att in attachments"
            :key="att.id"
            :href="att.fileUrl"
            target="_blank"
            rel="noopener noreferrer"
            class="text-decoration-none d-flex align-items-center gap-2 border rounded p-2"
          >
            <img
              v-if="isImageAttachment(att.fileType)"
              :src="att.fileUrl"
              :alt="att.description || `Attachment ${att.id}`"
              style="width: 48px; height: 48px; object-fit: cover; border-radius: 4px"
            />
            <FontAwesomeIcon v-else icon="file-lines" aria-hidden="true" />
            <span class="small text-body">{{ att.description || `Tệp #${att.id}` }}</span>
          </a>
        </div>
      </section>

      <p v-if="event.pendingApproverId" class="ef-help mb-0">
        Người duyệt được chỉ định: #{{ event.pendingApproverId }}
      </p>

      <BAlert v-if="approved" variant="success" class="mb-0">Đã duyệt sự kiện.</BAlert>
      <BAlert v-if="converted" variant="success" class="mb-0">Đã chuyển sự kiện thành công việc.</BAlert>
      <BAlert v-if="convertMutation.isError.value" variant="danger" class="mb-0">
        Chuyển thành công việc thất bại: {{ convertMutation.error.value?.message }}
      </BAlert>
      <BAlert v-if="reassigned" variant="success" class="mb-0">Đã chuyển người duyệt.</BAlert>
      <BAlert v-if="approveMutation.isError.value" variant="danger" class="mb-0">
        Duyệt thất bại: {{ approveMutation.error.value?.message }}
      </BAlert>

      <BAlert
        v-if="event.reviewStatus === 'REJECTED' && event.notes"
        variant="danger"
        class="mb-0"
      >
        Lý do từ chối: {{ event.notes }}
      </BAlert>

      <BAlert v-else-if="amendLabel" variant="warning" class="mb-0">
        Đính chính: {{ amendLabel }}<span v-if="event.notes"> — {{ event.notes }}</span>
      </BAlert>

      <p v-else-if="event.notes" class="ef-help mb-0">Ghi chú: {{ event.notes }}</p>

      <div v-if="event.reviewStatus === 'UNREVIEWED' || isAmendableEvent(event)" class="ef-action-row">
        <BButton
          v-if="canConvertToTask"
          variant="outline-secondary"
          :disabled="convertMutation.isPending.value"
          @click="convertToTask"
        >
          <FontAwesomeIcon icon="clipboard-check" aria-hidden="true" />
          {{ convertMutation.isPending.value ? 'Đang chuyển...' : 'Chuyển thành công việc' }}
        </BButton>
        <BButton v-if="event.reviewStatus === 'UNREVIEWED'" variant="primary" @click="showApproveConfirm = true">
          <FontAwesomeIcon icon="check" aria-hidden="true" /> Duyệt
        </BButton>
        <BButton v-if="event.reviewStatus === 'UNREVIEWED'" variant="outline-danger" @click="rejectOpen = true">
          <FontAwesomeIcon icon="xmark" aria-hidden="true" /> Từ chối
        </BButton>
        <BButton v-if="isAmendableEvent(event)" variant="outline-secondary" @click="amendOpen = true">
          <FontAwesomeIcon icon="pen-to-square" aria-hidden="true" /> Đính chính
        </BButton>
        <BButton
          v-if="event.reviewStatus === 'UNREVIEWED' && isAdmin && (event.assignerId === null || event.assignerActive === false)"
          variant="outline-primary"
          @click="reassignOpen = true"
        >
          <FontAwesomeIcon icon="user-group" aria-hidden="true" /> Chuyển người duyệt
        </BButton>
      </div>
    </div>

    <BModal v-model="showApproveConfirm" title="Duyệt sự kiện" centered>
      <p class="mb-0">Xác nhận duyệt sự kiện này?</p>
      <template #footer>
        <BButton variant="outline-secondary" @click="showApproveConfirm = false">Hủy</BButton>
        <BButton variant="primary" :disabled="approveMutation.isPending.value" @click="confirmApprove">
          {{ approveMutation.isPending.value ? 'Đang duyệt...' : 'Duyệt' }}
        </BButton>
      </template>
    </BModal>

    <RejectEventModal v-model="rejectOpen" :event-id="eventId" />
    <AmendEventModal v-model="amendOpen" :event-id="eventId" />
    <ReassignApproverModal
      v-model="reassignOpen"
      :event-id="eventId"
      @success="reassigned = true"
    />
  </div>
</template>

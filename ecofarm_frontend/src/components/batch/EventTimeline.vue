<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import SoftBadge from '@/components/common/SoftBadge.vue'
import AmendEventModal from '@/components/event/AmendEventModal.vue'
import { useEventsQuery } from '@/composables/useEvents'
import { useUserStore } from '@/stores'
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
  type AmendReason,
  type CultivationEvent,
} from '@/api/types/event'

const props = defineProps<{
  batchId: number
  /** Chỉ hiện N sự kiện gần nhất (dùng cho cột phụ). */
  limit?: number
  /** Chế độ gọn: bỏ bảng số liệu, chỉ còn loại việc + trạng thái + thời điểm.
      Cột phụ rộng ~250px không đủ chỗ cho bảng số liệu nên giá trị bị bẻ dòng. */
  compact?: boolean
  /** Lô đã khóa (ANCHORING / ACTIVE / SHIPPED / RECALLED) thì ẩn nút đính chính. */
  locked?: boolean
}>()

const userStore = useUserStore()
const isEngineer = computed(() => (userStore.user?.role ?? []).includes('ENGINEER'))

const batchIdRef = computed(() => props.batchId)
const { data, isLoading, isError, error } = useEventsQuery(batchIdRef)

const events = computed(() => {
  const list = data.value?.content ?? []
  return props.limit ? list.slice(0, props.limit) : list
})

const COLLAPSE_AFTER = 10
const expanded = ref(false)
const visibleEvents = computed(() =>
  !expanded.value && events.value.length > COLLAPSE_AFTER
    ? events.value.slice(0, COLLAPSE_AFTER)
    : events.value,
)

watch(
  () => props.batchId,
  () => {
    expanded.value = false
  },
)

const amendId = ref<number | null>(null)
const amendOpen = computed({
  get: () => amendId.value !== null,
  set: (open) => {
    if (!open) amendId.value = null
  },
})

const amendLabel = (reason?: string | null) =>
  reason ? AMEND_REASON_LABELS[reason as AmendReason] ?? reason : null

const openAmend = (event: CultivationEvent) => {
  amendId.value = event.id
}

const typeLabel = (type: string) => EVENT_TYPE_LABELS[type as keyof typeof EVENT_TYPE_LABELS] ?? type

/** Internal bookkeeping keys that add noise without informing the reader. */
const SKIP_KEYS = new Set([
  'eventHash',
  'seq',
  'status',
  'attemptNumber',
  'systemSuggestedPassed',
  'daysSinceSowing',
  'quarantineDaysDeficit',
])

const FIELD_LABELS: Record<string, string> = {
  avgBrix: 'Brix trung bình',
  avgWeightKg: 'Khối lượng TB (kg)',
  passed: 'Kết quả',
  quarantineDaysRequired: 'Số ngày cách ly',
  expectedHarvestDate: 'Thu hoạch dự kiến',
  note: 'Ghi chú',
  text: 'Nội dung',
}

const prettify = (key: string) =>
  key
    .replace(/([a-z0-9])([A-Z])/g, '$1 $2')
    .replace(/^./, (char) => char.toUpperCase())

const formatValue = (key: string, value: unknown): string => {
  if (typeof value === 'boolean') return value ? 'Đạt' : 'Không đạt'
  const text = String(value)
  if (/(Date|At)$/.test(key) && /^\d{4}-\d{2}-\d{2}/.test(text)) return formatEventTime(text)
  return text
}

const summary = (event: CultivationEvent) => {
  const defs = EVENT_FIELDS[event.eventType] ?? []
  const data = event.data ?? {}
  const rows: { key: string; label: string; value: string }[] = []

  for (const field of defs) {
    const value = data[field.key]
    if (value === null || value === undefined || value === '') continue
    rows.push({ key: field.key, label: field.label, value: formatValue(field.key, value) })
  }

  for (const [key, value] of Object.entries(data)) {
    if (defs.some((field) => field.key === key)) continue
    if (SKIP_KEYS.has(key)) continue
    if (value === null || value === undefined || typeof value === 'object') continue
    rows.push({ key, label: FIELD_LABELS[key] ?? prettify(key), value: formatValue(key, value) })
  }

  return rows.slice(0, 6)
}

const toneOf = (event: CultivationEvent): 'ok' | 'warn' | 'bad' | 'neutral' => {
  if (event.status === 'SUPERSEDED') return 'neutral'
  if (event.reviewStatus === 'APPROVED') return 'ok'
  if (event.reviewStatus === 'REJECTED') return 'bad'
  if (event.reviewStatus === 'UNREVIEWED') return 'warn'
  return 'neutral'
}
</script>

<template>
  <div>
    <div v-if="isLoading" class="d-flex flex-column gap-2">
      <div v-for="n in 3" :key="n" class="ef-skeleton" style="height: 64px" />
    </div>

    <BAlert v-else-if="isError" variant="danger" class="small mb-0">
      Không tải được sự kiện: {{ error?.message }}
    </BAlert>

    <p v-else-if="events.length === 0" class="small text-body-secondary mb-0">
      Chưa có sự kiện nào
    </p>

    <div v-else class="ef-timeline">
      <article
        v-for="event in visibleEvents"
        :key="event.id"
        class="ef-timeline__item"
        :data-tone="toneOf(event)"
        :class="{ 'is-muted': event.status === 'SUPERSEDED' }"
      >
        <div class="ef-timeline__head">
          <span class="ef-timeline__title">{{ typeLabel(event.eventType) }}</span>
          <SoftBadge
            :label="REVIEW_STATUS_LABELS[event.reviewStatus]"
            :variant="REVIEW_STATUS_TONES[event.reviewStatus]"
          />
          <!-- Chế độ gọn: mọi sự kiện đều "Chờ ghi chuỗi" nên nhãn đó chỉ thêm
               nhiễu; chỉ hiện khi trạng thái chuỗi thật sự khác thường. -->
          <SoftBadge
            v-if="event.status && (!compact || event.status !== 'PENDING')"
            :label="CHAIN_STATUS_LABELS[event.status]"
            :variant="CHAIN_STATUS_TONES[event.status]"
          />
          <SoftBadge
            v-if="event.merkleProof && !compact"
            label="Đã neo Merkle"
            variant="info"
          />
          <BButton
            v-if="isEngineer && !compact && !locked && isAmendableEvent(event)"
            size="sm"
            variant="link"
            class="ms-auto text-body-secondary"
            @click="openAmend(event)"
          >
            <FontAwesomeIcon icon="pen-to-square" aria-hidden="true" /> Đính chính
          </BButton>
        </div>

        <div class="ef-timeline__when mt-1">
          {{ formatEventTime(event.occurredAt ?? event.recordedAt) }} · {{ event.recordedByName ?? '—' }}
        </div>

        <p v-if="!compact && amendLabel(event.amendReason)" class="small text-warning-emphasis fw-medium mb-1 mt-1">
          Đính chính: {{ amendLabel(event.amendReason) }}<span v-if="event.notes"> — {{ event.notes }}</span>
        </p>

        <p v-else-if="!compact && event.notes" class="small text-body-secondary mb-1 mt-1">
          {{ event.notes }}
        </p>

        <div v-if="!compact && summary(event).length" class="ef-timeline__data">
          <template v-for="row in summary(event)" :key="row.key">
            <span class="ef-timeline__key">{{ row.label }}</span>
            <span class="ef-timeline__val" :class="{ 'ef-timeline__val--long': String(row.value).length > 40 }">{{ row.value }}</span>
          </template>
        </div>
      </article>
    </div>

    <div v-if="events.length > COLLAPSE_AFTER" class="d-flex justify-content-center mt-2">
      <BButton size="sm" variant="outline-secondary" @click="expanded = !expanded">
        {{ expanded ? 'Thu gọn' : `Xem tất cả (${events.length})` }}
      </BButton>
    </div>

    <AmendEventModal v-if="amendId !== null" v-model="amendOpen" :event-id="amendId" />
  </div>
</template>

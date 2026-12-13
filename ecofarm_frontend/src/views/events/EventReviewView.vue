<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import EfFilterPanel from '@/components/common/EfFilterPanel.vue'
import EfDatePicker from '@/components/common/EfDatePicker.vue'
import EfSelect from '@/components/common/EfSelect.vue'
import PageHeader from '@/components/common/PageHeader.vue'
import EfFocusStrip from '@/components/common/EfFocusStrip.vue'
import EfPagination from '@/components/common/EfPagination.vue'
import SoftBadge from '@/components/common/SoftBadge.vue'
import Modal from '@/components/common/Modal.vue'
import ConfirmModal from '@/components/common/ConfirmModal.vue'
import EventReviewDetail from '@/components/event/EventReviewDetail.vue'
import { useBatchLookupQuery } from '@/composables/useBatches'
import {
  useApproveEventMutation,
  useRejectEventMutation,
  useReviewCountQuery,
  useReviewQueueQuery,
  type ReviewQueueParams,
} from '@/composables/useEventReview'
import { toast } from '@/composables/useToast'
import { useEventReviewStore } from '@/stores'
import {
  EVENT_TYPE_LABELS,
  REVIEW_STATUS_LABELS,
  REVIEW_STATUS_TONES,
  formatEventTime,
  type CultivationEvent,
  type EventReviewStatus,
  type EventType,
} from '@/api/types/event'

type EventSortKey = 'occurredAt' | 'eventType' | 'status'
type SortDirection = 'asc' | 'desc'

const route = useRoute()
const router = useRouter()
const store = useEventReviewStore()

const queryString = (value: unknown) => (typeof value === 'string' ? value : '')
const queryNumber = (value: unknown) => {
  const parsed = Number(value)
  return Number.isFinite(parsed) && parsed > 0 ? parsed : undefined
}
const validType = (value: string): value is EventType => value in EVENT_TYPE_LABELS
const validStatus = (value: string): value is EventReviewStatus => value in REVIEW_STATUS_LABELS
const validSortKey = (value: string): value is EventSortKey =>
  value === 'occurredAt' || value === 'eventType' || value === 'status'

const statusParam = queryString(route.query.status)
const statusFilter = ref<EventReviewStatus | ''>(
  statusParam && validStatus(statusParam) ? statusParam : (store.filterStatus ?? 'UNREVIEWED'),
)
const greenhouseFilter = ref<number | ''>(
  queryNumber(route.query.greenhouseId) ?? store.filterGreenhouseId ?? '',
)
const typeParam = queryString(route.query.type)
const typeFilter = ref<EventType | ''>(typeParam && validType(typeParam) ? typeParam : '')
const dateFrom = ref(queryString(route.query.dateFrom))
const dateTo = ref(queryString(route.query.dateTo))
const sortParam = queryString(route.query.sort)
const sortKey = ref<EventSortKey>(validSortKey(sortParam) ? sortParam : 'occurredAt')
const sortDir = ref<SortDirection>(queryString(route.query.dir) === 'asc' ? 'asc' : 'desc')
const page = ref(Math.max(0, Number(route.query.page) || 0))
const pageSize = ref([10, 20, 50].includes(Number(route.query.size)) ? Number(route.query.size) : 10)

const params = computed<ReviewQueueParams>(() => ({
  reviewStatus: statusFilter.value || null,
  greenhouseId: greenhouseFilter.value || null,
}))

const { data, isLoading, isError, error, fetchNextPage, hasNextPage, isFetchingNextPage } =
  useReviewQueueQuery(params)
const { data: reviewCount } = useReviewCountQuery(params)
const lookups = useBatchLookupQuery()
const greenhouseOptions = computed(() => lookups.data.value?.greenhouses ?? [])

const loadedEvents = computed(() => data.value?.pages.flatMap((page) => page.content) ?? [])
const selectedId = computed(() => store.selectedEventId)
const reviewStatusOf = (event: CultivationEvent): EventReviewStatus =>
  event.reviewStatus ?? 'UNREVIEWED'
const eventStatusLabel = (event: CultivationEvent) => REVIEW_STATUS_LABELS[reviewStatusOf(event)]
const eventStatusTone = (event: CultivationEvent) => REVIEW_STATUS_TONES[reviewStatusOf(event)]

const statusOptions = Object.entries(REVIEW_STATUS_LABELS) as [EventReviewStatus, string][]
const statusFilterItems = [
  { value: '', label: 'Tất cả trạng thái' },
  ...statusOptions.map(([value, label]) => ({ value, label })),
]
const greenhouseFilterItems = computed(() => [
  { value: '', label: 'Tất cả nhà màng' },
  ...(greenhouseOptions.value ?? []).map((gh) => ({ value: gh.id, label: gh.name })),
])
const typeOptions = Object.entries(EVENT_TYPE_LABELS) as [EventType, string][]
const sortOptions: { value: string; label: string }[] = [
  { value: 'occurredAt:desc', label: 'Mới nhất trước' },
  { value: 'occurredAt:asc', label: 'Cũ nhất trước' },
  { value: 'eventType:asc', label: 'Loại A–Z' },
  { value: 'eventType:desc', label: 'Loại Z–A' },
  { value: 'status:asc', label: 'Trạng thái A–Z' },
  { value: 'status:desc', label: 'Trạng thái Z–A' },
]

const sortValue = computed({
  get: () => `${sortKey.value}:${sortDir.value}`,
  set: (value: string) => {
    const [key, direction] = value.split(':')
    if (key && validSortKey(key)) sortKey.value = key
    sortDir.value = direction === 'asc' ? 'asc' : 'desc'
  },
})

const eventDate = (event: CultivationEvent) => {
  const value = event.occurredAt ?? event.recordedAt
  if (value == null) return null
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? null : date
}

const compareValues = (left: unknown, right: unknown): number => {
  if (left == null && right == null) return 0
  if (left == null) return 1
  if (right == null) return -1
  if (left instanceof Date && right instanceof Date) return left.getTime() - right.getTime()
  return String(left).localeCompare(String(right), 'vi', { numeric: true, sensitivity: 'base' })
}

const sortValueFor = (event: CultivationEvent, key: EventSortKey): unknown => {
  if (key === 'occurredAt') return eventDate(event)
  if (key === 'eventType') return EVENT_TYPE_LABELS[event.eventType] ?? event.eventType
  return REVIEW_STATUS_LABELS[reviewStatusOf(event)]
}

/* Điểm nhắn: số sự kiện chờ duyệt là khối lượng việc của trang này. */
const focus = computed(() => {
  const list = loadedEvents.value
  return {
    total: list.length,
    pending: list.filter((e) => reviewStatusOf(e) === 'UNREVIEWED').length,
    approved: list.filter((e) => reviewStatusOf(e) === 'APPROVED').length,
    rejected: list.filter((e) => reviewStatusOf(e) === 'REJECTED').length,
  }
})

const filteredEvents = computed(() => {
  const filtered = loadedEvents.value.filter((event) => {
    if (typeFilter.value && event.eventType !== typeFilter.value) return false
    if (!dateFrom.value && !dateTo.value) return true
    const value = eventDate(event)
    if (!value) return false
    const date = value.toISOString().slice(0, 10)
    if (dateFrom.value && date < dateFrom.value) return false
    if (dateTo.value && date > dateTo.value) return false
    return true
  })

  return [...filtered].sort((left, right) => {
    const compared = compareValues(
      sortValueFor(left, sortKey.value),
      sortValueFor(right, sortKey.value),
    )
    return sortDir.value === 'asc' ? compared : -compared
  })
})

const pageRows = computed(() => {
  const start = page.value * pageSize.value
  return filteredEvents.value.slice(start, start + pageSize.value)
})

const hasFilters = computed(
  () =>
    Boolean(statusFilter.value) ||
    Boolean(greenhouseFilter.value) ||
    Boolean(typeFilter.value) ||
    Boolean(dateFrom.value) ||
    Boolean(dateTo.value),
)
/**
 * Bộ lọc do người dùng bật (khác trạng thái mặc định "Chờ duyệt"). Dùng cho nút
 * "Bộ lọc" trên điện thoại: mặc định phải gấp lại, nhưng hễ người dùng lọc thì
 * mở sẵn để thấy vì sao danh sách ngắn.
 */
const hasUserFilters = computed(
  () =>
    Boolean(greenhouseFilter.value) ||
    Boolean(typeFilter.value) ||
    Boolean(dateFrom.value) ||
    Boolean(dateTo.value) ||
    statusFilter.value !== 'UNREVIEWED',
)

const isDateRangeValid = computed(
  () => !dateFrom.value || !dateTo.value || dateFrom.value <= dateTo.value,
)

const typeLabel = (type: string) => EVENT_TYPE_LABELS[type as EventType] ?? type
const ariaSort = (key: EventSortKey) => {
  if (sortKey.value !== key) return 'none'
  return sortDir.value === 'asc' ? 'ascending' : 'descending'
}
const toggleSort = (key: EventSortKey) => {
  if (sortKey.value !== key) {
    sortKey.value = key
    sortDir.value = 'asc'
    return
  }
  sortDir.value = sortDir.value === 'asc' ? 'desc' : 'asc'
}

const mobileDetailOpen = ref(false)
const detailOpen = ref(false)
const isDesktop = ref(false)
let desktopQuery: MediaQueryList | null = null

const syncDesktop = (event: MediaQueryListEvent | MediaQueryList) => {
  isDesktop.value = event.matches
}

onMounted(() => {
  desktopQuery = window.matchMedia('(min-width: 992px)')
  syncDesktop(desktopQuery)
  desktopQuery.addEventListener('change', syncDesktop)
})

onUnmounted(() => {
  desktopQuery?.removeEventListener('change', syncDesktop)
})
const approveMutation = useApproveEventMutation()
const rejectMutation = useRejectEventMutation()
const rejectTarget = ref<CultivationEvent | null>(null)
const rejectReason = ref('')
const rejectReasonOpen = ref(false)
const rejectConfirmOpen = ref(false)

const openEvent = (id: number) => {
  store.select(id)
  if (isDesktop.value) {
    detailOpen.value = true
  } else {
    mobileDetailOpen.value = true
  }
}
const closeDetail = () => {
  detailOpen.value = false
  mobileDetailOpen.value = false
}
const requestReject = (event: CultivationEvent) => {
  rejectTarget.value = event
  rejectReason.value = ''
  rejectReasonOpen.value = true
}
const closeRejectReason = () => {
  rejectReasonOpen.value = false
  rejectTarget.value = null
  rejectReason.value = ''
}
const openRejectConfirm = () => {
  if (!rejectReason.value.trim()) return
  rejectReasonOpen.value = false
  rejectConfirmOpen.value = true
}
const closeRejectConfirm = () => {
  rejectConfirmOpen.value = false
}

const confirmReject = () => {
  if (!rejectTarget.value || !rejectReason.value.trim()) return
  rejectMutation.mutate(
    { id: rejectTarget.value.id, input: { reason: rejectReason.value.trim() } },
    {
      onSuccess: () => {
        toast.success('Đã từ chối sự kiện.')
        rejectConfirmOpen.value = false
        rejectTarget.value = null
        rejectReason.value = ''
      },
      onError: (error) => toast.error((error as Error)?.message || 'Từ chối thất bại.'),
    },
  )
}

const setType = (type: EventType | '') => {
  typeFilter.value = typeFilter.value === type ? '' : type
  page.value = 0
}

const clearFilters = () => {
  statusFilter.value = ''
  greenhouseFilter.value = ''
  typeFilter.value = ''
  dateFrom.value = ''
  dateTo.value = ''
  page.value = 0
}

const syncUrl = () => {
  const query: Record<string, string> = {}
  if (statusFilter.value) query.status = statusFilter.value
  if (greenhouseFilter.value) query.greenhouseId = String(greenhouseFilter.value)
  if (typeFilter.value) query.type = typeFilter.value
  if (dateFrom.value) query.dateFrom = dateFrom.value
  if (dateTo.value) query.dateTo = dateTo.value
  if (sortKey.value !== 'occurredAt' || sortDir.value !== 'desc') {
    query.sort = sortKey.value
    query.dir = sortDir.value
  }
  if (page.value > 0) query.page = String(page.value)
  if (pageSize.value !== 10) query.size = String(pageSize.value)
  void router.replace({ query })
}

watch(
  [statusFilter, greenhouseFilter, typeFilter, dateFrom, dateTo, sortKey, sortDir, page, pageSize],
  syncUrl,
)
watch([typeFilter, dateFrom, dateTo, sortKey, sortDir], () => {
  page.value = 0
})
watch(statusFilter, (value) => store.setStatusFilter(value || null))
watch(greenhouseFilter, (value) => store.setGreenhouseFilter(value || null))
watch(loadedEvents, (list) => {
  if (!list.length) {
    store.select(null)
    return
  }
  if (!list.some((event) => event.id === store.selectedEventId)) {
    store.select(list[0]?.id ?? null)
  }
})

onMounted(() => store.reset())
</script>

<template>
  <div>
    <PageHeader
      title="Duyệt nhật ký"
      subtitle="Xác nhận hoặc từ chối từng sự kiện canh tác trước khi nhật ký được neo chuỗi."
    >
      <template #actions>
        <!-- Số sự kiện chờ duyệt đã nằm ở dải điểm nhấn bên dưới; badge ở đây là lặp lại. -->
      </template>
    </PageHeader>

    <EfFocusStrip
      lead-label="Sự kiện chờ duyệt (toàn hệ thống)"
      :lead-value="reviewCount ?? focus.pending"
      :lead-hint="`Trong trang này: ${focus.pending}/${focus.total} đang chờ duyệt.`"
      :tone="focus.pending > 0 ? 'warn' : 'agri'"
      :items="[
        { label: 'Đã duyệt', value: focus.approved, tone: 'ok' },
        { label: 'Từ chối', value: focus.rejected, tone: 'danger' },
        { label: 'Tổng đã tải', value: focus.total },
      ]"
    />

    <EfFilterPanel :active="hasUserFilters" @reset="clearFilters">
      <section class="review-toolbar" aria-label="Bộ lọc danh sách sự kiện">
        <div class="review-toolbar__types" role="group" aria-label="Lọc theo loại sự kiện">
          <button
            type="button"
            class="review-chip"
            :class="{ 'is-active': typeFilter === '' }"
            :aria-pressed="typeFilter === ''"
            @click="setType('')"
          >
            Tất cả
          </button>
          <button
            v-for="[value, label] in typeOptions"
            :key="value"
            type="button"
            class="review-chip"
            :class="{ 'is-active': typeFilter === value }"
            :aria-pressed="typeFilter === value"
            @click="setType(value)"
          >
            {{ label }}
          </button>
        </div>

        <div class="review-toolbar__fields">
          <div>
            <span class="ef-label d-block">Từ ngày</span>
            <EfDatePicker id="review-date-from" v-model="dateFrom" label="từ ngày" :max="dateTo || ''" />
          </div>
          <div>
            <span class="ef-label d-block">Đến ngày</span>
            <EfDatePicker id="review-date-to" v-model="dateTo" label="đến ngày" :min="dateFrom || ''" />
          </div>
          <div>
            <span class="ef-label d-block">Trạng thái</span>
            <EfSelect
              id="review-status"
              v-model="statusFilter"
              label="trạng thái"
              placeholder="Tất cả trạng thái"
              :searchable="false"
              :options="statusFilterItems"
            />
          </div>
          <div>
            <span class="ef-label d-block">Nhà màng</span>
            <EfSelect
              id="review-greenhouse"
              v-model="greenhouseFilter"
              label="nhà màng"
              placeholder="Tất cả nhà màng"
              :options="greenhouseFilterItems"
            />
          </div>
          <div>
            <span class="ef-label d-block">Sắp xếp</span>
            <EfSelect
              id="review-sort"
              v-model="sortValue"
              label="sắp xếp"
              :searchable="false"
              :options="sortOptions"
            />
          </div>
        </div>

        <p v-if="!isDateRangeValid" class="review-toolbar__error" role="alert">
          Ngày bắt đầu phải trước hoặc bằng ngày kết thúc.
        </p>
      </section>
    </EfFilterPanel>

    <div v-if="isLoading" class="ef-stack">
      <div class="ef-skeleton" style="height: 96px" />
      <div class="ef-skeleton" style="height: 96px" />
      <div class="ef-skeleton" style="height: 96px" />
    </div>

    <BAlert v-else-if="isError" variant="danger">
      Không tải được danh sách duyệt: {{ error?.message }}
    </BAlert>

    <section v-else class="ef-panel">
      <div v-if="filteredEvents.length === 0" class="ef-empty">
        <span class="ef-empty__icon">
          <FontAwesomeIcon icon="list-check" aria-hidden="true" />
        </span>
        <p class="ef-panel__title">Không có sự kiện phù hợp</p>
        <p class="ef-empty__text">
          Không có kết quả trong dữ liệu đã tải — tải thêm để kiểm tra.
        </p>
        <BButton
          v-if="hasNextPage"
          size="sm"
          variant="outline-secondary"
          :disabled="isFetchingNextPage"
          @click="fetchNextPage()"
        >
          {{ isFetchingNextPage ? 'Đang tải...' : 'Tải thêm' }}
        </BButton>
      </div>

      <div v-else class="ef-table-wrap d-none d-xl-block">
        <table class="table">
          <caption class="visually-hidden">Danh sách sự kiện cần duyệt</caption>
          <thead>
            <tr>
              <th scope="col">Sự kiện</th>
              <th scope="col">Mã lô</th>
              <th scope="col" :aria-sort="ariaSort('occurredAt')">
                <button type="button" class="ef-sort" @click="toggleSort('occurredAt')">
                  Thời điểm
                  <FontAwesomeIcon
                    v-if="sortKey === 'occurredAt'"
                    :icon="sortDir === 'asc' ? 'sort-up' : 'sort-down'"
                    aria-hidden="true"
                  />
                </button>
              </th>
              <th scope="col" :aria-sort="ariaSort('status')">
                <button type="button" class="ef-sort" @click="toggleSort('status')">
                  Trạng thái
                  <FontAwesomeIcon
                    v-if="sortKey === 'status'"
                    :icon="sortDir === 'asc' ? 'sort-up' : 'sort-down'"
                    aria-hidden="true"
                  />
                </button>
              </th>
              <th scope="col" class="text-end">Thao tác</th>
            </tr>
          </thead>
          <tbody>
            <tr
              v-for="event in pageRows"
              :key="event.id"
              class="review-row"
              :class="{ 'is-active': event.id === selectedId }"
              :aria-current="event.id === selectedId ? 'true' : undefined"
              @click="openEvent(event.id)"
            >
              <td>
                <button type="button" class="review-row__open" @click="openEvent(event.id)">
                  {{ typeLabel(event.eventType) }}
                </button>
                <div class="small text-body-secondary">
                  {{ event.recordedByName ?? '—' }}
                </div>
              </td>
              <td class="ef-nowrap">
                <span class="ef-mono">{{ event.batchCode ?? `#${event.batchId}` }}</span>
                <div v-if="event.greenhouseName" class="small text-body-secondary">
                  {{ event.greenhouseName }}
                </div>
              </td>
              <td class="ef-nowrap">
                {{ formatEventTime(event.occurredAt ?? event.recordedAt) }}
              </td>
              <td>
                <SoftBadge
                  :label="eventStatusLabel(event)"
                  :variant="eventStatusTone(event)"
                />
              </td>
              <td class="text-end">
                <div class="review-row__actions" @click.stop>
                  <BButton
                    v-if="reviewStatusOf(event) === 'UNREVIEWED'"
                    size="sm"
                    variant="primary"
                    :disabled="approveMutation.isPending.value"
                    @click="approveMutation.mutate(event.id, {
                      onSuccess: () => toast.success('Đã duyệt sự kiện.'),
                      onError: (error) => toast.error((error as Error)?.message || 'Duyệt thất bại.'),
                    })"
                  >
                    Duyệt
                  </BButton>
                  <BButton
                    v-if="reviewStatusOf(event) === 'UNREVIEWED'"
                    size="sm"
                    variant="outline-danger"
                    @click="requestReject(event)"
                  >
                    Từ chối
                  </BButton>
                  <BButton size="sm" variant="outline-secondary" @click="openEvent(event.id)">
                    Xem
                  </BButton>
                </div>
              </td>
            </tr>
          </tbody>
        </table>
      </div>

      <!-- Điện thoại: bảng 5 cột ở 390px bị bóp còn mỗi cột vài ký tự (chữ rơi
           từng dòng, nút Duyệt/Từ chối bị đẩy ra ngoài màn hình). Dùng thẻ thay
           bảng để nội dung và nút bấm vẫn đọc và bấm được. -->
      <div v-if="!isLoading && pageRows.length" class="d-xl-none">
        <article
          v-for="event in pageRows"
          :key="`m-${event.id}`"
          class="ef-mcard ef-mcard--event"
        >
          <div class="ef-mcard__head">
            <div class="ef-mcard__id">
              <button type="button" class="ef-mcard__code ef-linklike" @click="openEvent(event.id)">
                {{ typeLabel(event.eventType) }}
              </button>
              <span class="ef-mcard__sub">
                {{ event.recordedByName ?? '—' }} · {{ formatEventTime(event.occurredAt ?? event.recordedAt) }}
              </span>
            </div>
            <SoftBadge :label="eventStatusLabel(event)" :variant="eventStatusTone(event)" />
          </div>

          <dl class="ef-mcard__meta">
            <div>
              <dt>Mã lô</dt>
              <dd>{{ event.batchCode ?? `#${event.batchId}` }}</dd>
            </div>
            <div v-if="event.greenhouseName">
              <dt>Nhà màng</dt>
              <dd>{{ event.greenhouseName }}</dd>
            </div>
          </dl>

          <div class="ef-mcard__actions">
            <BButton
              v-if="reviewStatusOf(event) === 'UNREVIEWED'"
              size="sm"
              variant="primary"
              :disabled="approveMutation.isPending.value"
              @click="approveMutation.mutate(event.id, {
                onSuccess: () => toast.success('Đã duyệt sự kiện.'),
                onError: (error) => toast.error((error as Error)?.message || 'Duyệt thất bại.'),
              })"
            >
              Duyệt
            </BButton>
            <BButton
              v-if="reviewStatusOf(event) === 'UNREVIEWED'"
              size="sm"
              variant="outline-danger"
              @click="requestReject(event)"
            >
              Từ chối
            </BButton>
            <BButton size="sm" variant="outline-secondary" @click="openEvent(event.id)">
              Xem
            </BButton>
          </div>
        </article>
      </div>

      <EfPagination
        :page="page"
        :size="pageSize"
        :total="filteredEvents.length"
        :sizes="[10, 25, 50]"
        :has-more="hasNextPage"
        :loading="isFetchingNextPage"
        unit="sự kiện"
        @update:page="(value) => (page = value)"
        @update:size="(value) => {
          pageSize = value
          page = 0
        }"
        @load-more="fetchNextPage()"
      />
    </section>

    <aside
      v-if="detailOpen && selectedId && isDesktop"
      class="review-detail-pane"
      aria-label="Chi tiết sự kiện"
    >
      <div class="review-detail-pane__head">
        <h2 class="ef-panel__title">Chi tiết sự kiện</h2>
        <BButton
          size="sm"
          variant="outline-secondary"
          aria-label="Đóng chi tiết sự kiện"
          @click="closeDetail"
        >
          <FontAwesomeIcon icon="xmark" aria-hidden="true" />
        </BButton>
      </div>
      <div class="review-detail-pane__body">
        <EventReviewDetail :key="selectedId" :event-id="selectedId" />
      </div>
    </aside>

    <Modal
      v-if="!isDesktop"
      v-model="mobileDetailOpen"
      title="Chi tiết sự kiện"
      max-width="720px"
    >
      <EventReviewDetail v-if="selectedId" :key="`mobile-${selectedId}`" :event-id="selectedId" />
    </Modal>

    <Modal
      :model-value="rejectReasonOpen"
      title="Từ chối sự kiện"
      max-width="520px"
      @update:model-value="(value) => {
        if (!value) closeRejectReason()
      }"
    >
      <div class="ef-stack">
        <div>
          <label class="ef-label" for="review-reject-reason">Lý do từ chối</label>
          <textarea
            id="review-reject-reason"
            v-model="rejectReason"
            class="form-control"
            rows="3"
            :disabled="rejectMutation.isPending.value"
          ></textarea>
        </div>
        <BAlert v-if="rejectMutation.isError.value" variant="danger" class="mb-0">
          {{ rejectMutation.error.value?.message }}
        </BAlert>
        <div class="ef-inline justify-content-end">
          <BButton
            variant="outline-secondary"
            :disabled="rejectMutation.isPending.value"
            @click="closeRejectReason"
          >
            Hủy
          </BButton>
          <BButton
            variant="danger"
            :disabled="!rejectReason.trim() || rejectMutation.isPending.value"
            @click="openRejectConfirm"
          >
            Tiếp tục
          </BButton>
        </div>
      </div>
    </Modal>

    <ConfirmModal
      v-model="rejectConfirmOpen"
      title="Xác nhận từ chối"
      message="Sự kiện sẽ bị từ chối và không thể hoàn tác. Tiếp tục?"
      confirm-text="Từ chối"
      :loading="rejectMutation.isPending.value"
      @cancel="closeRejectConfirm"
      @confirm="confirmReject"
    />
  </div>
</template>

<style scoped>
/* Core Modal dùng .modal-dialog; Bootstrap đặt pointer-events:none cho lớp này. */
:global(.modal-dialog > .modal-header),
:global(.modal-dialog > .modal-body),
:global(.modal-dialog > .modal-footer) {
  pointer-events: auto;
}

.review-toolbar {
  display: flex;
  flex-direction: column;
  gap: var(--space-3);
  margin-bottom: var(--space-4);
}

.review-toolbar__types {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-2);
}

.review-chip {
  min-height: 36px;
  padding: 6px 12px;
  border: 1px solid var(--color-border-strong);
  border-radius: var(--radius-full);
  background: var(--color-surface-card);
  color: var(--color-text-secondary);
  font: inherit;
  font-size: var(--fs-xs);
  font-weight: 600;
  cursor: pointer;
}

.review-chip:hover {
  border-color: var(--color-primary-teal);
  color: var(--color-primary-teal);
}

.review-chip.is-active {
  border-color: var(--color-primary-teal);
  background: var(--color-primary-teal);
  color: var(--color-text-inverse);
}

.review-chip:focus-visible,
.review-row__open:focus-visible {
  outline: var(--focus-ring);
  outline-offset: var(--focus-ring-offset);
}

.review-toolbar__fields {
  display: grid;
  grid-template-columns: repeat(5, minmax(140px, 1fr));
  gap: var(--space-3);
}

.review-toolbar__fields > div {
  min-width: 0;
}

.review-toolbar__error {
  margin: 0;
  color: var(--color-risk-high);
  font-size: var(--fs-xs);
}

.review-row {
  cursor: pointer;
}

.review-row.is-active {
  background: var(--color-primary-teal-soft);
  box-shadow: inset 3px 0 0 var(--color-primary-teal);
}

.review-row__open {
  padding: 0;
  border: 0;
  background: transparent;
  color: var(--color-text-primary);
  font: inherit;
  font-weight: 700;
  text-align: left;
  cursor: pointer;
}

.review-row__actions {
  display: flex;
  justify-content: flex-end;
  gap: var(--space-2);
}

.review-detail-pane {
  position: fixed;
  top: 0;
  right: 0;
  z-index: var(--z-drawer);
  width: min(480px, 42vw);
  height: 100dvh;
  flex-direction: column;
  border-left: 1px solid var(--color-border);
  background: var(--color-surface-card);
  box-shadow: var(--shadow-lg);
}

.review-detail-pane__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-3);
  padding: var(--space-4);
  border-bottom: 1px solid var(--color-border);
}

.review-detail-pane__body {
  flex: 1;
  min-height: 0;
  padding: var(--space-4);
  overflow-y: auto;
}

@media (max-width: 1199.98px) {
  .review-toolbar__fields {
    grid-template-columns: repeat(2, minmax(140px, 1fr));
  }
}

@media (max-width: 767.98px) {
  .review-toolbar__fields {
    grid-template-columns: 1fr;
  }

  .review-chip,
  .review-row__actions .btn {
    min-height: 44px;
  }
}
</style>

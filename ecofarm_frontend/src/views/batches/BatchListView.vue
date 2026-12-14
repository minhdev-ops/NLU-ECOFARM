<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import EfSearchSelect from '@/components/common/EfSearchSelect.vue'
import EfDatePicker from '@/components/common/EfDatePicker.vue'
import EfSelect from '@/components/common/EfSelect.vue'
import type { EfSelectOption } from '@/components/common/EfSelect.vue'
import EfFilterPanel from '@/components/common/EfFilterPanel.vue'
import PageHeader from '@/components/common/PageHeader.vue'
import { useDebounced } from '@/composables/useDebounced'
import EfFocusStrip from '@/components/common/EfFocusStrip.vue'
import EfPagination from '@/components/common/EfPagination.vue'
import SoftBadge from '@/components/common/SoftBadge.vue'
import StageRail from '@/components/common/StageRail.vue'
import { useBatchLookupQuery, useCreateBatchMutation } from '@/composables/useBatches'
import { useBatchCountQuery } from '@/composables/useListCounts'
import { batchService } from '@/api/services/batch.service'
import { useBatchFormStore, useUserStore } from '@/stores'
import {
  STATUS_META,
  dateInputToEpochMs,
  epochMsToDateInput,
  formatDate,
  isCultivatingStatus,
  previewBatchCode,
  type Batch,
  type BatchCreateInput,
  type BatchListParams,
  type BatchStatus,
  type Problem,
} from '@/api/types/batch'

type BatchSortKey =
  | 'createdAt'
  | 'batchCode'
  | 'greenhouseName'
  | 'varietyName'
  | 'startDate'
  | 'status'
  | 'workerCount'
type SortDirection = 'asc' | 'desc'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()
const form = useBatchFormStore()

const roles = computed(() => userStore.user?.role ?? [])
const isEngineer = computed(() => roles.value.includes('ENGINEER'))
const isAdmin = computed(() => roles.value.includes('ADMIN'))
const canManage = computed(() => isEngineer.value || isAdmin.value)

const queryString = (value: unknown) => (typeof value === 'string' ? value : '')
const queryNumber = (value: unknown) => {
  const parsed = Number(value)
  return Number.isFinite(parsed) && parsed > 0 ? parsed : undefined
}
const validSortKeys = new Set<BatchSortKey>([
  'createdAt',
  'batchCode',
  'greenhouseName',
  'varietyName',
  'startDate',
  'status',
  'workerCount',
])

const initialSortKey = queryString(route.query.sort) as BatchSortKey
const initialSortDir = queryString(route.query.dir) === 'asc' ? 'asc' : 'desc'
const initialSize = Number(route.query.size)

const searchText = ref(queryString(route.query.q) || queryString(route.query.batchCode))
const statusFilter = ref<BatchStatus | ''>(
  queryString(route.query.status) && STATUS_META[queryString(route.query.status) as BatchStatus]
    ? (queryString(route.query.status) as BatchStatus)
    : '',
)
const greenhouseFilter = ref<number | ''>(queryNumber(route.query.greenhouseId) ?? '')
const dateFrom = ref(queryString(route.query.dateFrom))
const dateTo = ref(queryString(route.query.dateTo))
const isDateRangeValid = computed(
  () => !dateFrom.value || !dateTo.value || dateFrom.value <= dateTo.value,
)
const sortKey = ref<BatchSortKey>(validSortKeys.has(initialSortKey) ? initialSortKey : 'createdAt')
const sortDir = ref<SortDirection>(initialSortDir)
const page = ref(Math.max(0, Number(route.query.page) || 0))
const pageSize = ref([10, 25, 50].includes(initialSize) ? initialSize : 10)

const loadedRows = ref<Batch[]>([])
const nextCursor = ref<number | null>(null)
const hasMore = ref(false)
const loading = ref(false)
const loadError = ref<Problem | null>(null)
let requestVersion = 0

const lookups = useBatchLookupQuery()
const createMutation = useCreateBatchMutation()
const greenhouseOptions = computed(() => lookups.data.value?.greenhouses ?? [])
const varietyOptions = computed(() => lookups.data.value?.varieties ?? [])

const statusFilterItems = computed<EfSelectOption[]>(() => {
  const group = (label: string, keys: BatchStatus[]): EfSelectOption[] =>
    keys.map((key) => ({
      value: key,
      label: STATUS_META[key].label,
      group: label,
    }))
  return [
    { value: '', label: 'Tất cả trạng thái' },
    ...group('Lô nháp', ['DRAFT']),
    ...group('Đang canh tác', ['SEEDED', 'TWO_LEAVES', 'SIX_LEAVES', 'VINE_TRAINING', 'TOPPING', 'FLOWER_SELECTION', 'POLLINATED', 'FRUIT_SELECTION', 'FRUIT_GROWING', 'NETTING', 'SWEETENING']),
    ...group('Kiểm định', ['QUARANTINE', 'SAMPLE_TESTING']),
    ...group('Thu hoạch & tem', ['HARVESTED', 'ANCHORING', 'ANCHOR_FAILED', 'ACTIVE', 'SHIPPED']),
    ...group('Khác', ['REJECTED', 'RECALLED']),
  ]
})

const greenhouseFilterItems = computed(() => [
  { value: '', label: 'Tất cả nhà màng' },
  ...greenhouseOptions.value.map((item) => ({ value: item.id, label: item.name, meta: item.location ?? undefined })),
])

const sortOptions: { value: string; label: string }[] = [
  { value: 'createdAt:desc', label: 'Mới nhất trước' },
  { value: 'createdAt:asc', label: 'Cũ nhất trước' },
  { value: 'batchCode:asc', label: 'Mã lô A–Z' },
  { value: 'batchCode:desc', label: 'Mã lô Z–A' },
  { value: 'startDate:desc', label: 'Ngày bắt đầu mới nhất' },
  { value: 'startDate:asc', label: 'Ngày bắt đầu cũ nhất' },
  { value: 'workerCount:desc', label: 'Nhiều công nhân nhất' },
  { value: 'workerCount:asc', label: 'Ít công nhân nhất' },
]

const sortValue = computed({
  get: () => `${sortKey.value}:${sortDir.value}`,
  set: (value: string) => {
    const [key, direction] = value.split(':')
    if (validSortKeys.has(key as BatchSortKey)) {
      sortKey.value = key as BatchSortKey
    }
    sortDir.value = direction === 'asc' ? 'asc' : 'desc'
  },
})

const serverFilters = computed<BatchListParams>(() => ({
  batchCode: searchText.value.trim() || undefined,
  status: statusFilter.value || undefined,
  greenhouseId: greenhouseFilter.value || undefined,
}))

const badgeTone = (status: BatchStatus) => STATUS_META[status].tone
const statusLabel = (status: BatchStatus) => STATUS_META[status].label
const expectedOf = (row: Batch) => formatDate(row.expectedHarvestDate)

const daysInCultivation = (row: Batch) => {
  if (!row.startDate) return null
  const days = Math.floor((Date.now() - row.startDate) / 86_400_000)
  return days >= 0 ? days : null
}

const compareValues = (left: unknown, right: unknown): number => {
  if (left == null && right == null) return 0
  if (left == null) return 1
  if (right == null) return -1
  if (typeof left === 'number' && typeof right === 'number') return left - right
  return String(left).localeCompare(String(right), 'vi', { numeric: true, sensitivity: 'base' })
}

const sortValueFor = (row: Batch, key: BatchSortKey): unknown => {
  if (key === 'status') return STATUS_META[row.status]?.label ?? row.status
  return (row as unknown as Record<string, unknown>)[key]
}

/* Điểm nhắn của trang: lô đang canh tác là nhóm lớn nhất và là việc hằng ngày. */
/* Dải điểm nhấn: số lớn là TỔNG TOÀN HỆ THỐNG (đếm ở server), còn dòng phụ nói rõ
   phần đang nhìn thấy trong trang — trước đây số lớn chỉ là số dòng đã tải. */
const { data: batchTotal } = useBatchCountQuery()
const systemTotal = computed(() => batchTotal.value ?? focus.value.total)
const totalIsSystem = computed(() => typeof batchTotal.value === 'number')
const leadHint = computed(() =>
  totalIsSystem.value
    ? `Trong trang này: ${focus.value.open}/${focus.value.total} lô chưa kích hoạt tem.`
    : `${focus.value.open}/${focus.value.total} lô đã tải chưa kích hoạt tem.`,
)

const focus = computed(() => {
  const list = loadedRows.value
  const count = (status: Batch['status']) => list.filter((r) => r.status === status).length
  return {
    total: list.length,
    cultivating: list.filter((r) => isCultivatingStatus(r.status)).length,
    draft: count('DRAFT'),
    testingOrHarvested: count('SAMPLE_TESTING') + count('HARVESTED'),
    active: count('ACTIVE') + count('SHIPPED'),
    open: list.filter((r) => !['ACTIVE', 'SHIPPED', 'RECALLED'].includes(r.status)).length,
  }
})

const filteredRows = computed(() => {
  const filtered = loadedRows.value.filter((row) => {
    if (!dateFrom.value && !dateTo.value) return true
    const value = epochMsToDateInput(row.startDate)
    if (!value) return false
    if (dateFrom.value && value < dateFrom.value) return false
    if (dateTo.value && value > dateTo.value) return false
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
  return filteredRows.value.slice(start, start + pageSize.value)
})

const hasFilters = computed(
  () =>
    Boolean(searchText.value.trim()) ||
    Boolean(statusFilter.value) ||
    Boolean(greenhouseFilter.value) ||
    Boolean(dateFrom.value) ||
    Boolean(dateTo.value),
)
const errorMessage = computed(() => loadError.value?.message ?? 'Đã xảy ra lỗi.')

const fetchChunk = async (reset = false): Promise<number> => {
  const version = ++requestVersion
  loading.value = true
  loadError.value = null
  try {
    const response = await batchService.listBatches({
      ...serverFilters.value,
      lastIndex: reset ? undefined : nextCursor.value ?? undefined,
    })
    if (version !== requestVersion) return 0
    if (reset) loadedRows.value = []
    const knownIds = new Set(loadedRows.value.map((row) => row.id))
    loadedRows.value = [
      ...loadedRows.value,
      ...response.content.filter((row) => !knownIds.has(row.id)),
    ]
    nextCursor.value = response.lastIndex
    hasMore.value = response.hasMore
    return response.content.length
  } catch (error) {
    if (version === requestVersion) loadError.value = error as Problem
    return 0
  } finally {
    if (version === requestVersion) loading.value = false
  }
}

const ensureLoaded = async () => {
  const required = (page.value + 1) * pageSize.value
  while (loadedRows.value.length < required && hasMore.value && !loading.value) {
    const added = await fetchChunk()
    if (added === 0) break
  }
}

const reload = async () => {
  nextCursor.value = null
  hasMore.value = false
  loadedRows.value = []
  await fetchChunk(true)
  await ensureLoaded()
}

const applyFilter = async () => {
  if (!isDateRangeValid.value) return
  page.value = 0
  await reload()
}

const applyDateFilter = () => {
  page.value = 0
}

/** Lọc tự động khi ngừng gõ — bỏ nút "Lọc dữ liệu". */
const debouncedSearch = useDebounced(searchText, 300)
watch(debouncedSearch, () => {
  void applyFilter()
})

const setStatus = async (value: string | number | boolean | null | (string | number)[]) => {
  statusFilter.value = (typeof value === 'string' ? value : '') as BatchStatus | ''
  await applyFilter()
}

const resetFilter = async () => {
  searchText.value = ''
  statusFilter.value = ''
  greenhouseFilter.value = ''
  dateFrom.value = ''
  dateTo.value = ''
  await applyFilter()
}

const handlePage = async (value: number) => {
  page.value = value
  await ensureLoaded()
}

const handleSize = async (value: number) => {
  pageSize.value = value
  page.value = 0
  await ensureLoaded()
}

const loadMore = async () => {
  if (!hasMore.value || loading.value) return
  await fetchChunk()
  await ensureLoaded()
}

const toggleSort = (key: BatchSortKey) => {
  if (sortKey.value !== key) {
    sortKey.value = key
    sortDir.value = 'asc'
    return
  }
  sortDir.value = sortDir.value === 'asc' ? 'desc' : 'asc'
}

const ariaSort = (key: BatchSortKey) => {
  if (sortKey.value !== key) return 'none'
  return sortDir.value === 'asc' ? 'ascending' : 'descending'
}

const syncUrl = () => {
  const query: Record<string, string> = {}
  if (searchText.value.trim()) query.q = searchText.value.trim()
  if (statusFilter.value) query.status = statusFilter.value
  if (greenhouseFilter.value) query.greenhouseId = String(greenhouseFilter.value)
  if (dateFrom.value) query.dateFrom = dateFrom.value
  if (dateTo.value) query.dateTo = dateTo.value
  if (sortKey.value !== 'createdAt' || sortDir.value !== 'desc') {
    query.sort = sortKey.value
    query.dir = sortDir.value
  }
  if (page.value > 0) query.page = String(page.value)
  if (pageSize.value !== 10) query.size = String(pageSize.value)
  void router.replace({ query })
}

watch(
  [
    searchText,
    statusFilter,
    greenhouseFilter,
    dateFrom,
    dateTo,
    sortKey,
    sortDir,
    page,
    pageSize,
  ],
  syncUrl,
)
watch([dateFrom, dateTo, sortKey, sortDir], applyDateFilter)

const showAdvanced = ref(false)
const advancedFilterCount = computed(
  () => (statusFilter.value ? 1 : 0) + (greenhouseFilter.value ? 1 : 0),
)
watch(
  advancedFilterCount,
  (count) => {
    if (count > 0) showAdvanced.value = true
  },
  { immediate: true },
)
const showCreate = ref(false)
const formErrors = ref<Record<string, string>>({})
const generalError = ref('')

const greenhouseOptionItems = computed(() =>
  greenhouseOptions.value.map((item) => ({
    value: item.id,
    label: item.code ? `${item.code} · ${item.name}` : item.name,
    meta: item.location ?? undefined,
  })),
)

const varietyOptionItems = computed(() =>
  varietyOptions.value.map((item) => {
    const days = item.growthCycleDays
    const brixLabel =
      item.minBrix != null && item.maxBrix != null
        ? `Brix ${item.minBrix}–${item.maxBrix}°`
        : item.minBrix != null
          ? `Brix ≥ ${item.minBrix}°`
          : null
    const weightLabel =
      item.minWeight != null && item.maxWeight != null
        ? `${item.minWeight}–${item.maxWeight} kg`
        : item.minWeight != null
          ? `≥ ${item.minWeight} kg`
          : null
    const parts = [
      days ? `${days} ngày` : null,
      brixLabel,
      weightLabel,
      item.minIsolationDays != null ? `Cách ly ${item.minIsolationDays} ngày` : null,
    ].filter(Boolean)
    return {
      value: item.id,
      label: item.code ? `${item.code} · ${item.name}` : item.name,
      meta: parts.length ? parts.join(' · ') : undefined,
    }
  }),
)

const selectedVariety = computed(() => varietyOptions.value.find((item) => item.id === form.varietyId))
const selectedGreenhouse = computed(() => greenhouseOptions.value.find((item) => item.id === form.greenhouseId))
const codePreview = computed(() => {
  if (!selectedGreenhouse.value || !form.startDate) return '—'
  return previewBatchCode(
    selectedGreenhouse.value.id,
    form.startDate,
    loadedRows.value.map((row) => row.batchCode),
  )
})

const openCreate = () => {
  form.reset()
  formErrors.value = {}
  generalError.value = ''
  showCreate.value = true
}

const mapProblem = (error: unknown) => {
  const problem = error as Problem
  generalError.value = problem?.message || 'Đã xảy ra lỗi. Vui lòng thử lại.'
  formErrors.value = { ...(problem?.details ?? {}) }
}

const submitCreate = () => {
  if (createMutation.isPending.value) return
  formErrors.value = {}
  generalError.value = ''
  const startMs = dateInputToEpochMs(form.startDate)
  if (!startMs) {
    formErrors.value = { startDate: 'Vui lòng chọn ngày bắt đầu.' }
    return
  }
  const qty = Number(form.quantityPlanted)
  const input: BatchCreateInput = {
    greenhouseId: Number(form.greenhouseId) || 0,
    varietyId: Number(form.varietyId) || 0,
    startDate: startMs,
    quantityPlanted: Number.isFinite(qty) && qty > 0 ? Math.trunc(qty) : null,
    notes: form.notes.trim() || null,
  }
  createMutation.mutate(input, {
    onSuccess: (batch) => {
      form.reset()
      showCreate.value = false
      void router.push({ name: 'batch-detail', params: { id: batch.id } })
    },
    onError: mapProblem,
  })
}

onMounted(reload)
</script>

<template>
  <div>
    <PageHeader
      title="Quản lý lô dưa"
      subtitle="Theo dõi vòng đời từng lô: canh tác, kiểm định, neo chuỗi và kích hoạt tem."
    >
      <template #actions>
        <BButton v-if="canManage" variant="primary" @click="openCreate">
          <FontAwesomeIcon icon="plus" aria-hidden="true" />
          Tạo lô mới
        </BButton>
      </template>
    </PageHeader>

    <EfFocusStrip
      lead-label="Lô dưa (toàn hệ thống)"
      :lead-value="systemTotal"
      :lead-hint="leadHint"
      :tone="focus.open > 0 ? 'agri' : 'tech'"
      :items="[
        { label: 'Bản nháp', value: focus.draft, tone: 'muted' },
        { label: 'Đang canh tác', value: focus.cultivating },
        { label: 'Kiểm định / Thu hoạch', value: focus.testingOrHarvested, tone: focus.testingOrHarvested > 0 ? 'warn' : 'muted' },
        { label: 'Đã kích hoạt tem', value: focus.active, tone: 'ok' },
      ]"
    />

    <EfFilterPanel :active="hasFilters" @reset="resetFilter">
      <section class="batch-toolbar" aria-label="Bộ lọc danh sách lô">
        <div class="batch-toolbar__search">
          <label class="ef-label" for="batch-search">Tìm kiếm</label>
          <BFormInput
            id="batch-search"
            v-model="searchText"
            placeholder="Tìm mã lô"
            @keyup.enter="applyFilter"
          />
        </div>

        <div class="batch-toolbar__dates">
          <div>
            <span class="ef-label d-block">Từ ngày</span>
            <EfDatePicker id="batch-date-from" v-model="dateFrom" label="từ ngày" :max="dateTo || ''" />
          </div>
          <div>
            <span class="ef-label d-block">Đến ngày</span>
            <EfDatePicker id="batch-date-to" v-model="dateTo" label="đến ngày" :min="dateFrom || ''" />
          </div>
          <p v-if="!isDateRangeValid" class="batch-date-error" role="alert">
            Ngày bắt đầu phải trước hoặc bằng ngày kết thúc.
          </p>
        </div>

        <div class="batch-toolbar__sort">
          <span class="ef-label d-block">Sắp xếp</span>
          <EfSelect
            id="batch-sort"
            v-model="sortValue"
            label="sắp xếp"
            :searchable="false"
            :options="sortOptions"
          />
        </div>

        <div class="batch-toolbar__actions">
          <BButton
            v-if="hasFilters"
            variant="outline-secondary"
            aria-label="Đặt lại bộ lọc"
            title="Đặt lại bộ lọc"
            @click="resetFilter"
          >
            <FontAwesomeIcon icon="arrow-rotate-left" aria-hidden="true" />
          </BButton>
          <BButton
            variant="outline-secondary"
            :aria-label="advancedFilterCount ? `Bộ lọc nâng cao (${advancedFilterCount})` : 'Bộ lọc nâng cao'"
            :title="advancedFilterCount ? `Bộ lọc nâng cao (${advancedFilterCount})` : 'Bộ lọc nâng cao'"
            :aria-expanded="showAdvanced"
            @click="showAdvanced = !showAdvanced"
          >
            <FontAwesomeIcon icon="sliders" aria-hidden="true" />
            <span v-if="advancedFilterCount" class="batch-toolbar__badge">{{ advancedFilterCount }}</span>
          </BButton>
        </div>
      </section>

      <div v-show="showAdvanced" class="batch-toolbar batch-toolbar--advanced">
        <div class="batch-toolbar__field">
          <span class="ef-label d-block">Trạng thái</span>
          <EfSelect
            id="batch-status"
            :model-value="statusFilter"
            label="trạng thái"
            placeholder="Tất cả trạng thái"
            :options="statusFilterItems"
            :searchable="false"
            @update:model-value="setStatus"
          />
        </div>
        <div class="batch-toolbar__field">
          <span class="ef-label d-block">Nhà màng</span>
          <EfSelect
            id="batch-greenhouse"
            v-model="greenhouseFilter"
            label="nhà màng"
            placeholder="Tất cả nhà màng"
            :options="greenhouseFilterItems"
          />
        </div>
      </div>
    </EfFilterPanel>

    <section class="ef-panel">
      <BAlert v-if="loadError" variant="danger" class="m-4 mb-0">
        <FontAwesomeIcon icon="circle-exclamation" aria-hidden="true" />
        <span class="flex-grow-1">Không tải được danh sách lô: {{ errorMessage }}</span>
        <BButton size="sm" variant="outline-danger" :disabled="loading" @click="reload">
          <FontAwesomeIcon icon="rotate" aria-hidden="true" /> Thử lại
        </BButton>
      </BAlert>

      <div v-if="loading && loadedRows.length === 0" class="ef-panel__body">
        <div v-for="index in 5" :key="index" class="ef-skeleton mb-2" style="height: 38px" />
      </div>

      <div v-else-if="filteredRows.length === 0" class="ef-empty">
        <span class="ef-empty__icon">
          <FontAwesomeIcon :icon="hasFilters ? 'magnifying-glass' : 'inbox'" aria-hidden="true" />
        </span>
        <p class="ef-empty__title">Không có lô phù hợp</p>
        <p class="ef-empty__text">
          Không có kết quả trong dữ liệu đã tải — tải thêm để kiểm tra.
        </p>
        <div class="ef-inline">
          <BButton v-if="hasMore" size="sm" variant="outline-secondary" :disabled="loading" @click="loadMore">
            {{ loading ? 'Đang tải...' : 'Tải thêm' }}
          </BButton>
          <BButton v-if="hasFilters" size="sm" variant="outline-secondary" @click="resetFilter">Xóa lọc</BButton>
        </div>
      </div>

      <template v-else>
        <div class="ef-workfield">
          <div class="ef-table-wrap d-none d-md-block">
            <table class="table">
              <caption class="visually-hidden">Danh sách lô dưa đã tải</caption>
              <thead>
                <tr>
                  <th scope="col" :aria-sort="ariaSort('batchCode')">
                    <button type="button" class="ef-sort" @click="toggleSort('batchCode')">
                      Mã lô
                      <FontAwesomeIcon
                        v-if="sortKey === 'batchCode'"
                        :icon="sortDir === 'asc' ? 'sort-up' : 'sort-down'"
                        aria-hidden="true"
                      />
                    </button>
                  </th>
                  <th scope="col" :aria-sort="ariaSort('greenhouseName')">
                    <button type="button" class="ef-sort" @click="toggleSort('greenhouseName')">
                      Nhà màng
                      <FontAwesomeIcon
                        v-if="sortKey === 'greenhouseName'"
                        :icon="sortDir === 'asc' ? 'sort-up' : 'sort-down'"
                        aria-hidden="true"
                      />
                    </button>
                  </th>
                  <th scope="col" :aria-sort="ariaSort('varietyName')">
                    <button type="button" class="ef-sort" @click="toggleSort('varietyName')">
                      Giống
                      <FontAwesomeIcon
                        v-if="sortKey === 'varietyName'"
                        :icon="sortDir === 'asc' ? 'sort-up' : 'sort-down'"
                        aria-hidden="true"
                      />
                    </button>
                  </th>
                  <th scope="col">Ngày canh tác</th>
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
                </tr>
              </thead>
              <tbody>
                <tr
                  v-for="row in pageRows"
                  :key="row.id"
                  :class="{ 'ef-row--draft': row.status === 'DRAFT' }"
                >
                  <td class="ef-nowrap">
                    <RouterLink
                      :to="{ name: 'batch-detail', params: { id: row.id } }"
                      class="ef-batch-code text-decoration-none"
                    >
                      {{ row.batchCode }}
                    </RouterLink>
                  </td>
                  <td class="ef-nowrap">{{ row.greenhouseName }}</td>
                  <td class="ef-variety-cell">{{ row.varietyName }}</td>
                  <td class="ef-nowrap">
                    <span v-if="daysInCultivation(row) !== null" class="ef-daycount">
                      {{ daysInCultivation(row) }} ngày
                    </span>
                    <span v-else class="text-body-secondary">—</span>
                    <div v-if="row.expectedHarvestDate" class="small text-body-secondary">
                      Dự kiến {{ expectedOf(row) }}
                    </div>
                  </td>
                  <td>
                    <SoftBadge :variant="badgeTone(row.status)" :label="statusLabel(row.status)" />
                  </td>
                </tr>
              </tbody>
            </table>
          </div>

                  </div>

        <div class="d-md-none">
          <div v-for="row in pageRows" :key="row.id" class="ef-mcard ef-mcard--link">
            <div class="ef-mcard__head">
              <div class="ef-mcard__id">
                <RouterLink
                  :to="{ name: 'batch-detail', params: { id: row.id } }"
                  class="ef-mcard__code"
                >
                  {{ row.batchCode }}
                </RouterLink>
                <span class="ef-mcard__sub">{{ row.varietyName }} · {{ row.greenhouseName }}</span>
              </div>
              <SoftBadge :variant="badgeTone(row.status)" :label="statusLabel(row.status)" />
            </div>

            <StageRail :status="row.status" />

            <dl class="ef-mcard__meta">
              <div>
                <dt>Ngày bắt đầu</dt>
                <dd>{{ formatDate(row.startDate) }}</dd>
              </div>
              <div>
                <dt>Thu hoạch dự kiến</dt>
                <dd>{{ expectedOf(row) }}</dd>
              </div>
              <div>
                <dt>Công nhân</dt>
                <dd>{{ row.workerCount }} người</dd>
              </div>
            </dl>

            <!-- Thao tác ngay trên thẻ: trước đây thẻ lô trên điện thoại không có
                 nút nào, muốn xem hay sửa phải đoán là bấm vào mã lô. -->
            <div class="ef-mcard__actions">
              <BButton
                size="sm"
                variant="primary"
                @click="$router.push({ name: 'batch-detail', params: { id: row.id } })"
              >
                <FontAwesomeIcon icon="eye" aria-hidden="true" /> Xem
              </BButton>
              <BButton
                size="sm"
                variant="outline-primary"
                @click="$router.push({ name: 'batch-detail', params: { id: row.id }, query: { edit: '1' } })"
              >
                <FontAwesomeIcon icon="pen-to-square" aria-hidden="true" /> Sửa
              </BButton>
              <BButton
                size="sm"
                variant="outline-secondary"
                @click="$router.push({ name: 'batch-log', params: { id: row.id } })"
              >
                <FontAwesomeIcon icon="file-lines" aria-hidden="true" /> Nhật ký
              </BButton>
            </div>
          </div>
        </div>
      </template>

      <EfPagination
        :page="page"
        :size="pageSize"
        :total="filteredRows.length"
        :sizes="[10, 25, 50]"
        :has-more="hasMore"
        :loading="loading"
        unit="lô"
        @update:page="handlePage"
        @update:size="handleSize"
        @load-more="loadMore"
      />
    </section>

    <BModal v-model="showCreate" title="Tạo lô dưa mới" centered>
      <BAlert v-if="generalError" variant="danger" dismissible @close="generalError = ''">{{ generalError }}</BAlert>
      <form class="d-flex flex-column gap-3" novalidate @submit.prevent="submitCreate">
        <div>
          <span class="form-label d-block" id="new-gh-label">Nhà màng</span>
          <!-- 1.226 nhà màng: <select> gốc vừa không tìm được vừa không dùng nổi
               trên điện thoại, nên dùng ô chọn có tìm kiếm. -->
          <EfSearchSelect
            v-model="form.greenhouseId"
            label="nhà màng"
            placeholder="Chọn nhà màng"
            :loading="lookups.isLoading.value"
            :options="greenhouseOptionItems"
          />
          <p v-if="formErrors.greenhouseId" class="ef-error">{{ formErrors.greenhouseId }}</p>
        </div>
        <div>
          <span class="form-label d-block" id="new-variety-label">Giống dưa</span>
          <EfSearchSelect
            v-model="form.varietyId"
            label="giống dưa"
            placeholder="Chọn giống dưa"
            :loading="lookups.isLoading.value"
            :options="varietyOptionItems"
          />
          <p v-if="selectedVariety" class="ef-help">
            <template v-if="selectedVariety.growthCycleDays">
              Chu kỳ sinh trưởng: {{ selectedVariety.growthCycleDays }} ngày
            </template>
            <template v-if="selectedVariety.minBrix != null && selectedVariety.maxBrix != null">
              · Độ Brix: {{ selectedVariety.minBrix }}–{{ selectedVariety.maxBrix }}°Bx
            </template>
            <template v-else-if="selectedVariety.minBrix != null">
              · Độ Brix tối thiểu: {{ selectedVariety.minBrix }}°Bx
            </template>
            <template v-if="selectedVariety.minWeight != null && selectedVariety.maxWeight != null">
              · Khối lượng: {{ selectedVariety.minWeight }}–{{ selectedVariety.maxWeight }} kg
            </template>
            <template v-if="selectedVariety.minIsolationDays != null">
              · Cách ly tối thiểu: {{ selectedVariety.minIsolationDays }} ngày
            </template>
          </p>
          <p v-if="formErrors.varietyId" class="ef-error">{{ formErrors.varietyId }}</p>
        </div>
        <div>
          <span class="form-label d-block">Ngày bắt đầu</span>
          <EfDatePicker id="new-start" v-model="form.startDate" label="ngày bắt đầu" />
          <p v-if="formErrors.startDate" class="ef-error">{{ formErrors.startDate }}</p>
        </div>
        <div>
          <label class="form-label" for="new-qty">Số lượng cây trồng</label>
          <BFormInput id="new-qty" v-model="form.quantityPlanted" type="number" min="1" placeholder="Tuỳ chọn" />
          <p v-if="formErrors.quantityPlanted" class="ef-error">{{ formErrors.quantityPlanted }}</p>
        </div>
        <div>
          <label class="form-label" for="new-notes">Ghi chú</label>
          <BFormTextarea id="new-notes" v-model="form.notes" rows="2" placeholder="Ghi chú thêm (tuỳ chọn)" />
        </div>
        <div>
          <label class="form-label" for="new-code">Mã lô (dự kiến)</label>
          <BFormInput id="new-code" :model-value="codePreview" readonly />
          <p class="ef-help">Mã chính thức do hệ thống cấp sau khi lưu.</p>
        </div>
      </form>
      <template #footer>
        <BButton variant="outline-secondary" :disabled="createMutation.isPending.value" @click="showCreate = false">
          Hủy
        </BButton>
        <BButton variant="primary" :disabled="createMutation.isPending.value" @click="submitCreate">
          {{ createMutation.isPending.value ? 'Đang lưu...' : 'Lưu' }}
        </BButton>
      </template>
    </BModal>
  </div>
</template>

<style scoped>
.batch-toolbar {
  display: grid;
  grid-template-columns: minmax(220px, 1.4fr) minmax(280px, 1fr) minmax(180px, 220px) auto;
  align-items: end;
  gap: var(--space-3);
  margin-bottom: var(--space-3);
}

.batch-toolbar--advanced {
  grid-template-columns: repeat(2, minmax(200px, 240px));
}

.batch-toolbar__search,
.batch-toolbar__field,
.batch-toolbar__sort,
.batch-toolbar__dates > div {
  min-width: 0;
}

.batch-toolbar__dates {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: var(--space-2);
}

.batch-toolbar__actions {
  display: flex;
  align-items: center;
  gap: var(--space-2);
}

.batch-date-error {
  grid-column: 1 / -1;
  margin: 0;
  color: var(--color-risk-high);
  font-size: var(--fs-xs);
}

.batch-toolbar__badge {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 18px;
  height: 18px;
  padding: 0 5px;
  border-radius: var(--radius-full);
  background: var(--brand-600);
  color: var(--color-text-inverse);
  font-size: var(--fs-2xs);
  font-weight: 700;
  line-height: 1;
}

.batch-shoulder-toggle:focus-visible {
  outline: var(--focus-ring);
  outline-offset: var(--focus-ring-offset);
}

.ef-panel__head-actions {
  display: flex;
  align-items: center;
  gap: var(--space-2);
}

.batch-shoulder-toggle {
  display: none;
}

@media (min-width: 1440px) {
  .batch-shoulder-toggle {
    display: inline-flex;
  }

  .ef-workfield.is-shoulder-collapsed .ef-shoulder {
    flex: 0 0 44px;
    padding-left: var(--space-2);
    margin-left: var(--space-2);
  }

  .ef-workfield.is-shoulder-collapsed .ef-plate__list,
  .ef-workfield.is-shoulder-collapsed .ef-plate__note,
  .ef-workfield.is-shoulder-collapsed .ef-plate__title {
    display: none;
  }
}

@media (max-width: 1199.98px) {
  .batch-toolbar {
    grid-template-columns: minmax(220px, 1fr) minmax(280px, 1fr);
  }

  .batch-toolbar__actions {
    grid-column: 1 / -1;
  }
}

@media (max-width: 767.98px) {
  .batch-toolbar,
  .batch-toolbar--advanced {
    grid-template-columns: 1fr;
  }

  .batch-toolbar__dates {
    grid-template-columns: 1fr 1fr;
  }
}
</style>

<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import EfBadge from '@/components/common/EfBadge.vue'
import EfDatePicker from '@/components/common/EfDatePicker.vue'
import EfSelect from '@/components/common/EfSelect.vue'
import SoftBadge from '@/components/common/SoftBadge.vue'
import TaskList from '@/components/batch/TaskList.vue'
import EventTimeline from '@/components/batch/EventTimeline.vue'
import QrCodeListModal from '@/components/batch/QrCodeListModal.vue'
import {
  useBatchQuery,
  useDeleteBatchMutation,
  useTransitionBatchStatusMutation,
  useUpdateBatchMutation,
} from '@/composables/useBatches'
import { useBatchShipmentsQuery } from '@/composables/useShipments'
import { useAssignedWorkersStore, useUserStore, useWorkerLookupStore } from '@/stores'
import {
  BATCH_EVENT_LABELS,
  CULTIVATION_STAGES,
  STATUS_META,
  dateInputToEpochMs,
  epochMsToDateInput,
  formatDate,
  type BatchEvent,
  type BatchStatus,
  type Problem,
  type WorkerSummary,
} from '@/api/types/batch'
import { describeProblem } from '@/api/problem'
import { useQuery } from '@tanstack/vue-query'
import { qcService } from '@/api/services/qc.service'
import { batchService } from '@/api/services/batch.service'
import { batchActionLabel, type BatchHistoryEntry } from '@/api/types/qr'
import { formatShipmentTime, shipmentStatusMeta } from '@/api/types/shipment'
import { catalogService } from '@/api/services/catalog.service'
import { CERT_TYPE_LABELS, type Certificate } from '@/api/types/catalog'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()
const assignedStore = useAssignedWorkersStore()
const workerStore = useWorkerLookupStore()

const id = computed(() => Number(route.params.id) || 0)
const { data, isLoading, isError, error, refetch } = useBatchQuery(id)

const assigned = computed(() => assignedStore.workers)

const roles = computed(() => userStore.user?.role ?? [])
const isEngineer = computed(() => roles.value.includes('ENGINEER'))
const isFarmer = computed(() => roles.value.includes('FARMER'))
const isAdmin = computed(() => roles.value.includes('ADMIN'))
const canManage = computed(() => isEngineer.value)
const canViewShipments = computed(
  () =>
    isAdmin.value ||
    isEngineer.value ||
    roles.value.includes('PACKER') ||
    roles.value.includes('QUALITY_CONTROL'),
)
const { data: batchShipments } = useBatchShipmentsQuery(id, () => canViewShipments.value)

/*
 * "Theo dõi dữ liệu của lô" gồm hai phần trước đây phải đi màn hình khác mới thấy:
 * kết quả kiểm định chất lượng (API đã có) và lịch sử thao tác trên lô (audit log).
 *
 * Mỗi khối chỉ gọi API khi vai trò hiện tại thực sự có quyền đọc — trước đây gọi
 * tràn cho mọi vai trò nên PACKER nhận 403 ngay khi mở lô.
 */
const canViewQc = computed(
  () =>
    isAdmin.value ||
    isEngineer.value ||
    roles.value.includes('QUALITY_CONTROL') ||
    roles.value.includes('USER'),
)
const canViewHistory = computed(
  () =>
    isAdmin.value ||
    isEngineer.value ||
    roles.value.includes('PACKER') ||
    roles.value.includes('QUALITY_CONTROL'),
)

const { data: latestQc, isLoading: qcLoading } = useQuery({
  queryKey: ['batch-latest-qc', id],
  queryFn: () => qcService.getLatestQc(id.value),
  enabled: computed(() => id.value > 0 && canViewQc.value),
  retry: false,
})

const { data: history, isLoading: historyLoading } = useQuery({
  queryKey: ['batch-history', id],
  queryFn: () => batchService.listBatchHistory(id.value),
  enabled: computed(() => id.value > 0 && canViewHistory.value),
  retry: false,
})

const formatHistoryMoment = (ms: number | null): string => {
  if (!ms) return '—'
  const d = new Date(ms)
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${pad(d.getDate())}/${pad(d.getMonth() + 1)}/${d.getFullYear()} ${pad(d.getHours())}:${pad(d.getMinutes())}`
}

const certificates = ref<Certificate[]>([])
const certificatesLoading = ref(false)
const certificatesError = ref('')
const showQrCodes = ref(false)

const loadCertificates = async () => {
  if (!data.value) return
  certificatesLoading.value = true
  certificatesError.value = ''
  try {
    const response = await catalogService.listCertificates({ greenhouseId: data.value.greenhouseId })
    certificates.value = response.content
  } catch (error) {
    certificatesError.value = (error as Problem)?.message || 'Không tải được chứng nhận.'
  } finally {
    certificatesLoading.value = false
  }
}

watch(
  () => data.value?.greenhouseId,
  (greenhouseId) => {
    if (greenhouseId) void loadCertificates()
  },
  { immediate: true },
)

const problem = computed(() => error.value as (Error & { status?: number } & Partial<Problem>) | null)
const errorStatus = computed(() => problem.value?.status ?? 0)
const locked = computed(() => data.value?.locked ?? false)
const statusMeta = computed(() => (data.value ? STATUS_META[data.value.status] : null))
const forwardNextEvent = computed<BatchEvent | null>(
  () => data.value?.allowedNextEvents?.find((ev) => ev !== 'REJECT') ?? null,
)
const canRejectBatch = computed(() => data.value?.allowedNextEvents?.includes('REJECT') ?? false)
const canOpenQc = computed(
  () =>
    canViewQc.value &&
    (data.value?.status === 'QUARANTINE' || data.value?.status === 'SAMPLE_TESTING'),
)

const logOpen = ref(true)
const tasksOpen = ref(true)
const showAdd = ref(false)
const addSelected = ref<number[]>([])
const addError = ref('')
const addPending = ref(false)
const removePending = ref(false)
const workerOptions = computed(() => workerStore.workers)
const workerOptionItems = computed(() =>
  workerOptions.value.map((w) => ({ value: w.id, label: w.fullName })),
)

onMounted(() => {
  if (id.value) assignedStore.load(id.value)
})

/* Đến từ nút "Sửa" trên thẻ lô ở điện thoại (`?edit=1`): mở thẳng hộp thoại sửa
 * khi dữ liệu lô đã tải xong, để bấm "Sửa" là thấy ngay biểu mẫu. */
watch(
  () => [route.query.edit, data.value?.id] as const,
  ([edit, loadedId]) => {
    if (edit === '1' && loadedId) openEdit()
  },
  { immediate: true },
)

watch(id, (value) => {
  if (value) assignedStore.load(value)
})

const openAdd = () => {
  addSelected.value = []
  addError.value = ''
  showAdd.value = true
  workerStore.load()
}

const saveAdd = async () => {
  if (!data.value || addSelected.value.length === 0) return
  addError.value = ''
  addPending.value = true
  try {
    await assignedStore.add(addSelected.value)
    showAdd.value = false
    addSelected.value = []
  } catch (err) {
    addError.value = describeProblem(err, 'Không phân công được. Vui lòng thử lại.')
  } finally {
    addPending.value = false
  }
}

const removeWorker = async (worker: WorkerSummary) => {
  if (!data.value) return
  removePending.value = true
  try {
    await assignedStore.remove(worker.id)
  } finally {
    removePending.value = false
  }
}

const showRemove = ref(false)
const removeTarget = ref<WorkerSummary | null>(null)
const taskListRef = ref<{ openCreate: () => void } | null>(null)

const askRemove = (worker: WorkerSummary) => {
  removeTarget.value = worker
  showRemove.value = true
}

const confirmRemove = async () => {
  if (!removeTarget.value) return
  await removeWorker(removeTarget.value)
  showRemove.value = false
  removeTarget.value = null
}

const showEdit = ref(false)
const editStartDate = ref('')
const editExpectedHarvestDate = ref('')
const editQuantityPlanted = ref('')
const editNotes = ref('')
const editError = ref('')
const showDelete = ref(false)
const deleteError = ref('')
const updateMutation = useUpdateBatchMutation(id)
const deleteMutation = useDeleteBatchMutation()
const transitionMutation = useTransitionBatchStatusMutation(id)

const showTransition = ref(false)
const transitionEvent = ref<BatchEvent | null>(null)
const transitionNotes = ref('')
const transitionError = ref('')

const openTransition = (event: BatchEvent) => {
  transitionEvent.value = event
  transitionNotes.value = ''
  transitionError.value = ''
  showTransition.value = true
}

const confirmTransition = () => {
  if (!transitionEvent.value) return
  transitionError.value = ''
  transitionMutation.mutate(
    { event: transitionEvent.value, notes: transitionNotes.value.trim() || undefined },
    {
      onSuccess: () => {
        showTransition.value = false
        transitionEvent.value = null
      },
      onError: (err) => {
        transitionError.value = describeProblem(err, 'Chuyển giai đoạn thất bại.')
      },
    },
  )
}

const openEdit = () => {
  editStartDate.value = epochMsToDateInput(data.value?.startDate)
  editExpectedHarvestDate.value = epochMsToDateInput(data.value?.expectedHarvestDate)
  editQuantityPlanted.value = data.value?.quantityPlanted != null ? String(data.value.quantityPlanted) : ''
  editNotes.value = data.value?.notes ?? ''
  editError.value = ''
  showEdit.value = true
}

const submitEdit = () => {
  if (!data.value) return
  editError.value = ''
  const qty = Number(editQuantityPlanted.value)
  updateMutation.mutate(
    {
      startDate: dateInputToEpochMs(editStartDate.value),
      expectedHarvestDate: dateInputToEpochMs(editExpectedHarvestDate.value),
      quantityPlanted: Number.isFinite(qty) && qty > 0 ? Math.trunc(qty) : null,
      notes: editNotes.value.trim() || null,
      version: data.value.version,
    },
    {
      onSuccess: () => (showEdit.value = false),
      onError: (err) => (editError.value = describeProblem(err, 'Cập nhật lô thất bại.')),
    },
  )
}

/**
 * Backend chỉ xoá được lô DRAFT, chưa có nhật ký và chưa phân công công nhân
 * (`BATCH_LOCKED` 2010 / `CATALOG_DELETE_LOCKED` 1015). Kiểm tra trước ở client
 * để nút Xoá không dẫn người dùng vào ngõ cụt 409.
 */
const canDeleteBatch = computed(() => {
  if (!data.value) return false
  return data.value.status === 'DRAFT' && Number(data.value.eventCount ?? 0) === 0 && assigned.value.length === 0
})

const deleteBlockedReason = computed(() => {
  if (!data.value) return ''
  if (Number(data.value.eventCount ?? 0) > 0) return 'Lô đã có nhật ký canh tác nên không xoá được.'
  if (assigned.value.length > 0) return 'Lô đã phân công công nhân nên không xoá được.'
  return 'Chỉ xoá được lô ở trạng thái Nháp.'
})

const confirmDelete = () => {
  if (!data.value) return
  deleteError.value = ''
  deleteMutation.mutate(data.value.id, {
    onSuccess: () => router.push({ name: 'batches' }),
    onError: (err) => (deleteError.value = describeProblem(err, 'Xóa lô thất bại.')),
  })
}

const stages: { key: BatchStatus; label: string }[] = [
  { key: 'DRAFT', label: 'Nháp' },
  { key: 'SEEDED', label: 'Canh tác' },
  { key: 'QUARANTINE', label: 'Cách ly' },
  { key: 'SAMPLE_TESTING', label: 'Kiểm định' },
  { key: 'HARVESTED', label: 'Thu hoạch' },
  { key: 'ACTIVE', label: 'Kích hoạt' },
]

const stageIndex: Record<BatchStatus, number> = {
  DRAFT: 0,
  SEEDED: 1,
  TWO_LEAVES: 1,
  SIX_LEAVES: 1,
  VINE_TRAINING: 1,
  TOPPING: 1,
  FLOWER_SELECTION: 1,
  POLLINATED: 1,
  FRUIT_SELECTION: 1,
  FRUIT_GROWING: 1,
  NETTING: 1,
  SWEETENING: 1,
  QUARANTINE: 2,
  SAMPLE_TESTING: 3,
  HARVESTED: 4,
  REJECTED: 3,
  ANCHORING: 5,
  ANCHOR_FAILED: 5,
  ACTIVE: 5,
  SHIPPED: 5,
  RECALLED: 5,
}

const stageState = (index: number) => {
  if (!data.value) return 'todo'
  const current = stageIndex[data.value.status]
  if (index < current) return 'done'
  if (index === current) return 'current'
  return 'todo'
}

const growthStages = CULTIVATION_STAGES.slice(1, -3)
const growthIndex = computed(() =>
  data.value ? CULTIVATION_STAGES.indexOf(data.value.status) - 1 : -1,
)
const currentGrowthStage = computed(() =>
  data.value && growthIndex.value >= 0 && growthIndex.value < growthStages.length
    ? STATUS_META[data.value.status].label
    : null,
)

/** Ngày gắn với mốc — chỉ trả về khi có dữ liệu thật, không bịa mốc trống. */
const stageDate = (key: BatchStatus): string => {
  if (!data.value) return ''
  const b = data.value
  switch (key) {
    case 'DRAFT':
      return toIsoDate(b.createdAt) ? fmt(b.createdAt) : ''
    case 'SEEDED':
      return toIsoDate(b.startDate) ? fmt(b.startDate) : ''
    case 'HARVESTED':
      return toIsoDate(b.actualHarvestDate) ? fmt(b.actualHarvestDate) : ''
    case 'ACTIVE':
      return toIsoDate(b.updatedAt) ? fmt(b.updatedAt) : ''
    default:
      return ''
  }
}

const DAY_MS = 86_400_000

const toIsoDate = (value: unknown): string | null => {
  if (typeof value === 'number') {
    const iso = epochMsToDateInput(value)
    return iso || null
  }
  if (typeof value === 'string' && value.length >= 10) return value.slice(0, 10)
  if (Array.isArray(value) && value.length >= 3) {
    const [y, m, d] = value as number[]
    return `${y}-${String(m).padStart(2, '0')}-${String(d).padStart(2, '0')}`
  }
  return null
}

/** Ngày an toàn cho mọi kiểu dữ liệu thời gian từ API. */
const fmt = (value: unknown): string => {
  const iso = toIsoDate(value)
  return iso ? formatDate(iso) : '—'
}

const startOfDay = (iso: string) => {
  const [y = 1970, m = 1, d = 1] = iso.slice(0, 10).split('-').map(Number)
  return new Date(y, m - 1, d).getTime()
}
const daysBetween = (from: string, to: string) =>
  Math.round((startOfDay(to) - startOfDay(from)) / DAY_MS)

/** Số ngày đã canh tác: từ ngày bắt đầu tới thu hoạch thực tế (hoặc hôm nay). */
const cultivationDays = computed(() => {
  const b = data.value
  const start = toIsoDate(b?.startDate)
  if (!start) return null
  const endIso = toIsoDate(b?.actualHarvestDate) ?? new Date().toISOString().slice(0, 10)
  const days = daysBetween(start, endIso)
  return days >= 0 ? days : null
})

/** Còn bao nhiêu ngày tới thu hoạch dự kiến (chỉ khi chưa thu hoạch). */
const harvestCountdown = computed(() => {
  const b = data.value
  const expected = toIsoDate(b?.expectedHarvestDate)
  if (!expected || b?.actualHarvestDate) return null
  return daysBetween(new Date().toISOString().slice(0, 10), expected)
})

/** Trạng thái neo chuỗi — tách khỏi trạng thái canh tác để người dùng thấy ngay. */
const anchorMeta = computed<{ label: string; variant: 'low' | 'med' | 'high' | 'teal' }>(() => {
  switch (data.value?.status) {
    case 'ANCHOR_FAILED':
      return { label: 'Neo lỗi', variant: 'high' }
    case 'ANCHORING':
      return { label: 'Đang neo', variant: 'med' }
    case 'ACTIVE':
    case 'SHIPPED':
    case 'RECALLED':
      return { label: 'Đã neo chuỗi', variant: 'teal' }
    default:
      return { label: 'Chưa neo', variant: 'med' }
  }
})

/** Mức khẩn của hạn thu hoạch: quá hạn / sắp tới (≤7 ngày) / còn xa. */
const harvestUrgency = computed<'over' | 'soon' | 'normal'>(() => {
  const c = harvestCountdown.value
  if (c === null) return 'normal'
  if (c < 0) return 'over'
  return c <= 7 ? 'soon' : 'normal'
})

/** Chỉ lô đã kích hoạt mới có trang truy xuất công khai. */
const traceable = computed(() =>
  ['ACTIVE', 'SHIPPED', 'RECALLED'].includes(data.value?.status ?? ''),
)
</script>

<template>
  <div>
    <RouterLink :to="{ name: 'batches' }" class="ef-breadcrumb text-decoration-none">
      <FontAwesomeIcon icon="arrow-left" aria-hidden="true" />
      <span>Danh sách lô</span>
    </RouterLink>

    <div v-if="isLoading" class="ef-stack">
      <div class="ef-skeleton" style="height: 28px; width: 240px" />
      <div class="ef-skeleton" style="height: 120px" />
      <div class="ef-skeleton" style="height: 240px" />
    </div>

    <template v-else-if="isError">
      <div v-if="errorStatus === 403" class="ef-empty">
        <span class="ef-empty__icon"><FontAwesomeIcon icon="lock" aria-hidden="true" /></span>
        <p class="ef-empty__title">Bạn không có quyền xem lô này</p>
        <RouterLink :to="{ name: 'batches' }" class="small">Quay lại danh sách lô</RouterLink>
      </div>
      <div v-else-if="errorStatus === 404" class="ef-empty">
        <span class="ef-empty__icon"><FontAwesomeIcon icon="inbox" aria-hidden="true" /></span>
        <p class="ef-empty__title">Không tìm thấy lô</p>
        <RouterLink :to="{ name: 'batches' }" class="small">Quay lại danh sách lô</RouterLink>
      </div>
      <BAlert v-else variant="danger">
        <FontAwesomeIcon icon="circle-exclamation" aria-hidden="true" />
        <span class="flex-grow-1">Không tải được lô: {{ problem?.message }}</span>
        <BButton size="sm" variant="outline-secondary" @click="refetch()">Thử lại</BButton>
      </BAlert>
    </template>

    <template v-else-if="data">
      <!-- HERO: gộp mã lô + trạng thái + hành động + tiến trình + mốc chính vào MỘT khối.
           Trước đây là 3 khối rời: page-head, một panel stepper dọc cao 272px chỉ dùng
           150px bên trái (80% trống), và panel "Thông tin lô" lặp lại giống/nhà màng. -->
      <section class="bdt-hero" :data-tone="statusMeta?.tone ?? 'muted'">
        <div class="bdt-hero__top">
          <div class="bdt-hero__id">
            <h1 class="bdt-hero__code">{{ data.batchCode }}</h1>
            <div class="bdt-hero__tags">
              <SoftBadge v-if="statusMeta" :variant="statusMeta.tone" :label="statusMeta.label" />
              <span class="bdt-chip">
                <FontAwesomeIcon icon="warehouse" aria-hidden="true" />
                {{ data.greenhouseName }}
              </span>
              <span class="bdt-chip bdt-chip--variety">
                <FontAwesomeIcon icon="seedling" aria-hidden="true" />
                {{ data.varietyName }}
              </span>
              <span v-if="locked" class="bdt-chip bdt-chip--lock">
                <FontAwesomeIcon icon="lock" aria-hidden="true" /> Đã khóa
              </span>
            </div>
          </div>

          <div class="bdt-hero__actions">
            <BButton
              v-if="isEngineer && !locked && forwardNextEvent"
              size="sm"
              variant="success"
              @click="openTransition(forwardNextEvent)"
            >
              <FontAwesomeIcon icon="arrow-right" aria-hidden="true" />
              {{ BATCH_EVENT_LABELS[forwardNextEvent] }}
            </BButton>
            <BButton
              v-if="canOpenQc"
              size="sm"
              variant="outline-primary"
              @click="router.push({ name: 'batch-qc', params: { id } })"
            >
              <FontAwesomeIcon icon="clipboard-check" aria-hidden="true" /> Kiểm định &amp; thu hoạch
            </BButton>
            <BButton
              v-if="(isEngineer || isFarmer) && !locked"
              size="sm"
              variant="primary"
              @click="router.push({ name: 'batch-log', params: { id } })"
            >
              <FontAwesomeIcon icon="plus" aria-hidden="true" /> Ghi nhật ký
            </BButton>
            <BButton v-if="isEngineer && !locked" size="sm" variant="outline-secondary" @click="openEdit">
              <FontAwesomeIcon icon="pen-to-square" aria-hidden="true" /> Sửa lô
            </BButton>
            <BButton
              v-if="isEngineer && !locked && canRejectBatch"
              size="sm"
              variant="outline-danger"
              @click="openTransition('REJECT')"
            >
              <FontAwesomeIcon icon="ban" aria-hidden="true" /> Hủy lô
            </BButton>
            <BButton
              v-if="isEngineer && data.status === 'DRAFT'"
              size="sm"
              variant="outline-danger"
              :disabled="!canDeleteBatch"
              :title="canDeleteBatch ? 'Xóa lô nháp này' : deleteBlockedReason"
              @click="showDelete = true"
            >
              <FontAwesomeIcon icon="trash-can" aria-hidden="true" /> Xóa
            </BButton>
          </div>
        </div>

        <ol class="bdt-steps" aria-label="Tiến trình lô dưa">
          <li
            v-for="(stage, index) in stages"
            :key="stage.key"
            class="bdt-steps__step"
            :data-state="stageState(index)"
            :aria-current="stageState(index) === 'current' ? 'step' : undefined"
          >
            <span class="bdt-steps__dot" aria-hidden="true">
              <FontAwesomeIcon v-if="stageState(index) === 'done'" icon="check" />
            </span>
            <span class="bdt-steps__label">{{ stage.label }}</span>
            <span v-if="stage.key === 'SEEDED' && currentGrowthStage" class="bdt-steps__sub">
              {{ currentGrowthStage }}
              <button
                v-if="(isEngineer || isFarmer) && !locked"
                type="button"
                class="bdt-steps__quick"
                aria-label="Ghi nhật ký nhanh"
                title="Ghi nhật ký"
                @click.stop="router.push({ name: 'batch-log', params: { id } })"
              >
                <FontAwesomeIcon icon="plus" aria-hidden="true" />
              </button>
            </span>
            <span class="bdt-steps__date">{{ stageDate(stage.key) }}</span>
          </li>
        </ol>

        <dl class="bdt-facts">
          <div class="bdt-facts__cell">
            <dt>Ngày bắt đầu</dt>
            <dd>{{ fmt(data.startDate) }}</dd>
          </div>
          <div class="bdt-facts__cell">
            <dt>Thụ phấn</dt>
            <dd>{{ fmt(data.pollinationDate) }}</dd>
          </div>
          <div class="bdt-facts__cell bdt-facts__cell--metric">
            <dt>Ngày canh tác</dt>
            <dd>{{ cultivationDays !== null ? `${cultivationDays} ngày` : '—' }}</dd>
          </div>
          <div class="bdt-facts__cell">
            <dt>Thu hoạch dự kiến</dt>
            <dd>
              {{ fmt(data.expectedHarvestDate) }}
              <span
                v-if="harvestCountdown !== null"
                class="bdt-facts__hint"
                :data-urgency="harvestUrgency"
              >
                {{ harvestCountdown >= 0 ? `còn ${harvestCountdown} ngày` : `trễ ${-harvestCountdown} ngày` }}
              </span>
            </dd>
          </div>
          <div class="bdt-facts__cell bdt-facts__cell--metric">
            <dt>Nhật ký / Cây trồng</dt>
            <dd>
              {{ data.eventCount }} sự kiện
              <span v-if="data.quantityPlanted" class="bdt-facts__hint">
                {{ data.quantityPlanted.toLocaleString('vi-VN') }} cây
              </span>
            </dd>
          </div>
        </dl>
      </section>

      <BAlert v-if="data.status === 'ANCHOR_FAILED'" variant="danger" class="mb-3">
        <FontAwesomeIcon icon="triangle-exclamation" aria-hidden="true" />
        <span class="fw-semibold">Neo blockchain lỗi.</span>
        <span class="flex-grow-1">Dữ liệu lô chưa được ghi nhận trên chuỗi.</span>
        <BButton v-if="isAdmin" size="sm" variant="outline-secondary" disabled>Thử lại</BButton>
      </BAlert>
      <BAlert v-else-if="data.status === 'RECALLED'" variant="danger" class="mb-3">
        <FontAwesomeIcon icon="ban" aria-hidden="true" />
        <span class="fw-semibold">Lô đã bị thu hồi.</span>
      </BAlert>
      <BAlert v-else-if="locked" variant="warning" class="mb-3">
        <FontAwesomeIcon icon="lock" aria-hidden="true" />
        <span class="flex-grow-1">
          Lô đã khóa dữ liệu. Không thể thêm hoặc sửa nhật ký canh tác.
        </span>
      </BAlert>

      <div class="row g-4">
        <div class="col-12 col-lg-8">
          <section class="ef-panel mb-4">
            <div class="ef-panel__head">
              <div>
                <h2 class="ef-panel__title">Nhật ký canh tác</h2>
                <p class="ef-panel__sub">Sự kiện đã ghi, kèm trạng thái duyệt và neo chuỗi.</p>
              </div>
              <BButton
                size="sm"
                variant="outline-secondary"
                :aria-label="logOpen ? 'Thu gọn nhật ký' : 'Mở rộng nhật ký'"
                @click="logOpen = !logOpen"
              >
                <FontAwesomeIcon :icon="logOpen ? 'chevron-up' : 'chevron-down'" aria-hidden="true" />
              </BButton>
            </div>
            <div v-show="logOpen" class="ef-panel__body log-scroll">
              <EventTimeline :batch-id="id" :locked="locked" />
            </div>
          </section>

          <section class="ef-panel">
            <div class="ef-panel__head">
              <div>
                <h2 class="ef-panel__title">Công việc</h2>
                <p class="ef-panel__sub">Việc được giao cho công nhân của lô.</p>
              </div>
              <div class="d-flex align-items-center gap-2">
                <BButton
                  size="sm"
                  variant="outline-secondary"
                  :aria-label="tasksOpen ? 'Thu gọn công việc' : 'Mở rộng công việc'"
                  @click="tasksOpen = !tasksOpen"
                >
                  <FontAwesomeIcon :icon="tasksOpen ? 'chevron-up' : 'chevron-down'" aria-hidden="true" />
                </BButton>
                <BButton
                  v-if="isEngineer && !locked"
                  size="sm"
                  variant="outline-primary"
                  @click="taskListRef?.openCreate()"
                >
                  <FontAwesomeIcon icon="plus" aria-hidden="true" /> Giao việc
                </BButton>
              </div>
            </div>
            <div v-show="tasksOpen" class="ef-panel__body">
              <TaskList
                ref="taskListRef"
                :batch-id="id"
                :is-engineer="isEngineer"
                :is-farmer="isFarmer"
                :locked="locked"
                :workers="assigned"
              />
            </div>
          </section>
        </div>

        <div class="col-12 col-lg-4">
          <!-- Truy xuất & blockchain: gộp trạng thái neo, thời điểm kích hoạt, tem QR.
               Panel "Hành động" cũ chỉ chứa nút disabled của module khác → đã bỏ. -->
          <section class="ef-panel ef-panel--tech mb-4">
            <div class="ef-panel__head">
              <div>
                <h2 class="ef-panel__title">Truy xuất &amp; blockchain</h2>
                <p class="ef-panel__sub">Tem QR in từ dữ liệu đã neo trên chuỗi.</p>
              </div>
              <EfBadge :label="anchorMeta.label" :variant="anchorMeta.variant" />
            </div>
            <div class="ef-panel__body">
              <div class="ef-kv-list">
                <div class="ef-kv">
                  <dt>Ngày thu hoạch thực tế</dt>
                  <dd>{{ fmt(data.actualHarvestDate) }}</dd>
                </div>
                <div class="ef-kv">
                  <dt>Mã lô trên tem</dt>
                  <dd class="ef-mono">{{ data.batchCode }}</dd>
                </div>
              </div>
              <div class="d-flex flex-wrap gap-2 mt-3">
                <BButton size="sm" variant="outline-secondary" @click="showQrCodes = true">
                  <FontAwesomeIcon icon="qrcode" aria-hidden="true" /> Xem tem QR
                </BButton>
                <RouterLink
                  v-if="traceable"
                  :to="{ name: 'customer-trace', query: { code: data.batchCode } }"
                  target="_blank"
                  class="btn btn-sm btn-outline-secondary"
                >
                  <FontAwesomeIcon icon="up-right-from-square" aria-hidden="true" /> Trang công khai
                </RouterLink>
              </div>
            </div>
          </section>

          <section class="ef-panel mb-4">
            <div class="ef-panel__head">
              <div>
                <h2 class="ef-panel__title">Chứng nhận nhà màng</h2>
                <p class="ef-panel__sub">Chứng nhận đang hiệu lực của nhà màng.</p>
              </div>
            </div>
            <div class="ef-panel__body">
              <div v-if="certificatesLoading" class="ef-skeleton" style="height: 36px"></div>
              <BAlert v-else-if="certificatesError" variant="danger" class="mb-0">
                {{ certificatesError }}
              </BAlert>
              <p v-else-if="certificates.length === 0" class="ef-help mb-0">
                Nhà màng chưa có chứng nhận.
              </p>
              <ul v-else class="ef-cert-list">
                <li v-for="certificate in certificates" :key="certificate.id">
                  <div>
                    <EfBadge
                      :label="CERT_TYPE_LABELS[certificate.certType] ?? certificate.certType"
                      :variant="certificate.certType === 'ORGANIC_INTERNAL' ? 'teal' : 'info'"
                    />
                    <span class="ef-cert-list__number">{{ certificate.certNo }}</span>
                  </div>
                  <span class="ef-cert-list__expiry">
                    Hết hạn {{ formatDate(certificate.validTo) }}
                  </span>
                </li>
              </ul>
            </div>
          </section>

          <section class="ef-panel mb-4">
            <div class="ef-panel__head">
              <div>
                <h2 class="ef-panel__title">Công nhân phụ trách</h2>
                <p class="ef-panel__sub">
                  {{ assigned.length > 0 ? `${assigned.length} người được phân công` : 'Chưa phân công' }}
                </p>
              </div>
              <BButton v-if="canManage && !locked" size="sm" variant="outline-secondary" @click="openAdd">
                <FontAwesomeIcon icon="plus" aria-hidden="true" /> Thêm
              </BButton>
            </div>
            <div class="ef-panel__body worker-scroll">
              <p v-if="assigned.length === 0" class="small text-body-secondary mb-0">
                Chưa phân công công nhân.
              </p>
              <ul v-else class="ef-people">
                <li v-for="u in assigned" :key="u.id" class="ef-people__item">
                  <span class="ef-avatar" aria-hidden="true">
                    {{ u.fullName.slice(0, 2).toUpperCase() }}
                  </span>
                  <span class="ef-people__name">{{ u.fullName }}</span>
                  <BButton
                    v-if="canManage && !locked"
                    size="sm"
                    variant="link"
                    class="text-body-secondary"
                    :disabled="removePending"
                    :aria-label="`Gỡ ${u.fullName}`"
                    @click="askRemove(u)"
                  >
                    <FontAwesomeIcon icon="xmark" aria-hidden="true" />
                  </BButton>
                </li>
              </ul>
              <BButton
                v-if="assignedStore.hasMore"
                size="sm"
                variant="outline-secondary"
                class="mt-3"
                :disabled="assignedStore.loading"
                @click="assignedStore.loadMore()"
              >
                {{ assignedStore.loading ? 'Đang tải...' : 'Tải thêm' }}
              </BButton>
            </div>
          </section>

          <section v-if="canViewShipments" class="ef-panel">
            <div class="ef-panel__head">
              <div>
                <h2 class="ef-panel__title">Phiếu xuất kho</h2>
                <p class="ef-panel__sub">Các phiếu đã lập cho lô này.</p>
              </div>
            </div>
            <div class="ef-panel__body">
              <p v-if="!batchShipments?.length" class="ef-help mb-0">
                Chưa có phiếu xuất kho nào cho lô này.
              </p>
              <ul v-else class="ef-people">
                <li v-for="shipment in batchShipments" :key="shipment.id" class="ef-people__item">
                  <span class="ef-people__name">#{{ shipment.id }} · {{ shipment.destination }}</span>
                  <SoftBadge
                    :variant="shipmentStatusMeta(shipment.status).tone"
                    :label="shipmentStatusMeta(shipment.status).label"
                  />
                </li>
              </ul>
            </div>
          </section>

          <!-- Kiểm định chất lượng: trước đây chỉ xem được ở màn hình QC riêng. -->
          <section v-if="canViewQc" class="ef-panel">
            <div class="ef-panel__head">
              <div>
                <h2 class="ef-panel__title">Kiểm định chất lượng</h2>
                <p class="ef-panel__sub">Kết quả đo mẫu gần nhất của lô.</p>
              </div>
              <SoftBadge
                v-if="latestQc"
                :variant="latestQc.passed ? 'success' : 'danger'"
                :label="latestQc.passed ? 'Đạt' : 'Không đạt'"
              />
            </div>
            <div class="ef-panel__body">
              <p v-if="qcLoading" class="ef-help mb-0">Đang tải kết quả kiểm định…</p>
              <p v-else-if="!latestQc" class="ef-help mb-0">
                Lô chưa được kiểm định chất lượng.
              </p>
              <div v-else class="ef-meta">
                <div>
                  <div class="ef-meta__label">Độ ngọt trung bình</div>
                  <div class="ef-meta__value">{{ latestQc.avgBrix }} °Bx</div>
                </div>
                <div>
                  <div class="ef-meta__label">Cân nặng trung bình</div>
                  <div class="ef-meta__value">{{ latestQc.avgWeightKg }} kg</div>
                </div>
                <div>
                  <div class="ef-meta__label">Lần kiểm định</div>
                  <div class="ef-meta__value">Lần {{ latestQc.attemptNumber }}</div>
                </div>
                <div>
                  <div class="ef-meta__label">Thời điểm</div>
                  <div class="ef-meta__value">{{ formatHistoryMoment(latestQc.inspectedAt ?? null) }}</div>
                </div>
                <div v-if="latestQc.failureReason">
                  <div class="ef-meta__label">Lý do không đạt</div>
                  <div class="ef-meta__value">{{ latestQc.failureReason }}</div>
                </div>
              </div>
            </div>
          </section>

          <!-- Lịch sử thao tác: audit_logs đã ghi nhưng trước đây không có màn hình nào đọc. -->
          <section v-if="canViewHistory" class="ef-panel">
            <div class="ef-panel__head">
              <div>
                <h2 class="ef-panel__title">Lịch sử thay đổi của lô</h2>
                <p class="ef-panel__sub">Ai đã sửa dữ liệu gì, vào lúc nào.</p>
              </div>
            </div>
            <div class="ef-panel__body">
              <p v-if="historyLoading" class="ef-help mb-0">Đang tải lịch sử…</p>
              <p v-else-if="!history?.length" class="ef-help mb-0">
                Chưa ghi nhận thao tác nào trên lô này.
              </p>
              <ol v-else class="bdt-history">
                <li v-for="entry in (history as BatchHistoryEntry[])" :key="entry.id" class="bdt-history__item">
                  <span class="bdt-history__action">{{ batchActionLabel(entry.action) }}</span>
                  <span class="bdt-history__meta">
                    {{ entry.actorName || entry.actorEmail || 'Hệ thống' }} ·
                    {{ formatHistoryMoment(entry.createdAt) }}
                  </span>
                </li>
              </ol>
            </div>
          </section>
        </div>
      </div>
    </template>

    <QrCodeListModal
      v-if="data"
      v-model="showQrCodes"
      :batch-id="data.id"
      :batch-code="data.batchCode"
    />

    <BModal v-model="showEdit" title="Sửa lô" centered>
      <BAlert v-if="editError" variant="danger">{{ editError }}</BAlert>
      <div class="d-flex flex-column gap-3">
        <div>
          <span class="form-label d-block">Ngày bắt đầu</span>
          <EfDatePicker id="edit-start" v-model="editStartDate" label="ngày bắt đầu" />
        </div>
        <div>
          <span class="form-label d-block">Ngày thu hoạch dự kiến</span>
          <EfDatePicker id="edit-expected-harvest" v-model="editExpectedHarvestDate" label="ngày thu hoạch dự kiến" />
        </div>
        <div>
          <label class="form-label" for="edit-qty">Số lượng cây trồng</label>
          <BFormInput id="edit-qty" v-model="editQuantityPlanted" type="number" min="1" />
        </div>
        <div>
          <label class="form-label" for="edit-notes">Ghi chú</label>
          <BFormTextarea id="edit-notes" v-model="editNotes" rows="2" />
        </div>
      </div>
      <template #footer>
        <BButton variant="outline-secondary" @click="showEdit = false">Hủy</BButton>
        <BButton variant="primary" :disabled="updateMutation.isPending.value" @click="submitEdit">
          {{ updateMutation.isPending.value ? 'Đang lưu...' : 'Lưu' }}
        </BButton>
      </template>
    </BModal>

    <BModal
      v-model="showTransition"
      :title="transitionEvent === 'REJECT' ? 'Hủy / Loại lô canh tác' : 'Chuyển giai đoạn canh tác'"
      centered
    >
      <BAlert v-if="transitionError" variant="danger">{{ transitionError }}</BAlert>
      <p v-if="transitionEvent" class="mb-3">
        Xác nhận thực hiện <strong>{{ BATCH_EVENT_LABELS[transitionEvent] }}</strong> cho lô
        <strong>{{ data?.batchCode }}</strong>?
      </p>
      <div>
        <label class="form-label" for="transition-notes">Ghi chú</label>
        <BFormTextarea
          id="transition-notes"
          v-model="transitionNotes"
          rows="2"
          placeholder="Ghi chú chuyển giai đoạn (tuỳ chọn)"
        />
      </div>
      <template #footer>
        <BButton variant="outline-secondary" :disabled="transitionMutation.isPending.value" @click="showTransition = false">
          Hủy
        </BButton>
        <BButton
          :variant="transitionEvent === 'REJECT' ? 'danger' : 'primary'"
          :disabled="transitionMutation.isPending.value"
          @click="confirmTransition"
        >
          {{ transitionMutation.isPending.value ? 'Đang xử lý...' : 'Xác nhận' }}
        </BButton>
      </template>
    </BModal>

    <BModal v-model="showDelete" title="Xóa lô" centered>
      <BAlert v-if="deleteError" variant="danger">{{ deleteError }}</BAlert>
      <p class="mb-0">
        Xóa lô <strong>{{ data?.batchCode }}</strong>? Hành động này không thể hoàn tác.
      </p>
      <template #footer>
        <BButton variant="outline-secondary" @click="showDelete = false">Hủy</BButton>
        <BButton variant="danger" :disabled="deleteMutation.isPending.value" @click="confirmDelete">Xóa</BButton>
      </template>
    </BModal>

    <BModal v-model="showRemove" title="Gỡ công nhân" centered>
      <p class="mb-0">Gỡ {{ removeTarget?.fullName }} khỏi lô?</p>
      <template #footer>
        <BButton variant="outline-secondary" @click="showRemove = false">Hủy</BButton>
        <BButton variant="danger" :disabled="removePending" @click="confirmRemove">Gỡ</BButton>
      </template>
    </BModal>

    <BModal v-model="showAdd" title="Thêm công nhân" centered>
      <BAlert v-if="addError" variant="danger">{{ addError }}</BAlert>
      <span class="form-label d-block">Công nhân phụ trách</span>
      <EfSelect
        id="add-workers"
        v-model="addSelected"
        multiple
        clearable
        label="công nhân"
        placeholder="Chọn công nhân"
        :options="workerOptionItems"
      />
      <p class="ef-help">Bấm từng người để chọn hoặc bỏ chọn.</p>
      <BButton
        v-if="workerStore.hasMore"
        size="sm"
        variant="outline-secondary"
        class="mt-2"
        :disabled="workerStore.loading"
        @click="workerStore.loadMore()"
      >
        {{ workerStore.loading ? 'Đang tải...' : 'Tải thêm' }}
      </BButton>
      <template #footer>
        <BButton variant="outline-secondary" :disabled="addPending" @click="showAdd = false">
          Hủy
        </BButton>
        <BButton variant="primary" :disabled="addPending" @click="saveAdd">
          {{ addPending ? 'Đang lưu...' : 'Thêm' }}
        </BButton>
      </template>
    </BModal>
  </div>
</template>

<style scoped>
/* ===== HERO khối thông tin lô ===== */
.bdt-hero {
  background: var(--color-surface-card);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-xs);
  margin-bottom: var(--space-5);
  overflow: hidden;
}

.bdt-hero__top {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--space-4);
  padding: var(--space-5);
}

.bdt-hero__id {
  min-width: 0;
}

.bdt-hero__code {
  margin: 0;
  font-size: var(--fs-2xl); /* 24px — mã lô là thứ phải nhận ra đầu tiên */
  font-weight: 700;
  letter-spacing: -0.02em;
  color: var(--color-text-primary);
  overflow-wrap: anywhere;
}

.bdt-hero__tags {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--space-2) var(--space-3);
  margin-top: var(--space-2);
}

.bdt-chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 3px 10px;
  border-radius: 999px;
  background: var(--color-surface-muted);
  border: 1px solid var(--color-border);
  font-size: var(--fs-xs);
  font-weight: 500;
  color: var(--color-text-secondary);
}

.bdt-chip--variety {
  background: var(--color-primary-teal-soft);
  border-color: color-mix(in srgb, var(--color-primary-teal) 22%, transparent);
  color: var(--color-primary-teal-hover);
}

.bdt-chip--lock {
  background: var(--color-risk-med-bg);
  border-color: var(--color-risk-med-border);
  color: var(--color-risk-med-hover);
}

.bdt-hero__actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--space-2);
}

/* ===== Tiến trình ngang, dùng hết chiều rộng ===== */
.bdt-steps {
  display: grid;
  grid-template-columns: repeat(6, 1fr);
  gap: 0;
  margin: 0;
  padding: 0 var(--space-5) var(--space-4);
  list-style: none;
  counter-reset: step;
}

.bdt-steps__step {
  position: relative;
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 4px;
  padding-top: var(--space-4);
  min-width: 0;
}

/* Đường nối giữa các mốc, nằm ngang trên hàng dot. */
.bdt-steps__step::before {
  content: '';
  position: absolute;
  top: calc(var(--space-4) + 6px);
  left: 16px;
  right: 0;
  height: 2px;
  background: var(--color-border);
}

.bdt-steps__step:last-child::before {
  display: none;
}

.bdt-steps__step[data-state='done']::before,
.bdt-steps__step[data-state='current']::before {
  background: color-mix(in srgb, var(--color-primary-teal) 45%, var(--color-border));
}

.bdt-steps__dot {
  position: relative;
  z-index: 1;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 14px;
  height: 14px;
  border-radius: 50%;
  border: 2px solid var(--color-border-strong);
  background: var(--color-surface-card);
  color: #fff;
  font-size: 8px;
}

.bdt-steps__step[data-state='done'] .bdt-steps__dot {
  border-color: var(--color-primary-teal);
  background: var(--color-primary-teal);
}

.bdt-steps__step[data-state='current'] .bdt-steps__dot {
  border-color: var(--color-primary-teal);
  background: var(--color-primary-teal);
  box-shadow: 0 0 0 4px color-mix(in srgb, var(--color-primary-teal) 16%, transparent);
}

.bdt-steps__label {
  font-size: var(--fs-sm);
  color: var(--color-text-muted);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  max-width: 100%;
}

.bdt-steps__step[data-state='done'] .bdt-steps__label {
  color: var(--color-text-secondary);
}

.bdt-steps__step[data-state='current'] .bdt-steps__label {
  color: var(--color-text-primary);
  font-weight: 700;
}

.bdt-steps__date {
  font-size: var(--fs-xs);
  color: var(--color-text-muted);
  font-variant-numeric: tabular-nums;
  min-height: 1em;
}

/* ===== Hàng mốc số liệu ===== */
.bdt-facts {
  display: grid;
  grid-template-columns: repeat(5, 1fr);
  gap: 1px;
  margin: 0;
  background: var(--color-border);
  border-top: 1px solid var(--color-border);
}

.bdt-facts__cell {
  padding: var(--space-4) var(--space-5);
  background: var(--color-surface-card);
}

.bdt-facts__cell dt {
  font-size: var(--fs-xs);
  font-weight: 500;
  color: var(--color-text-muted);
  text-transform: uppercase;
  letter-spacing: 0.04em;
}

.bdt-facts__cell dd {
  margin: 4px 0 0;
  font-size: var(--fs-sm);
  font-weight: 600;
  color: var(--color-text-primary);
  font-variant-numeric: tabular-nums;
}

.bdt-facts__hint {
  display: block;
  font-size: var(--fs-xs);
  font-weight: 500;
  color: var(--color-text-muted);
}

@media (max-width: 991px) {
  .bdt-steps {
    grid-template-columns: repeat(3, 1fr);
    row-gap: var(--space-3);
  }

  .bdt-steps__step:nth-child(3n)::before {
    display: none;
  }

  .bdt-facts {
    grid-template-columns: repeat(2, 1fr);
  }

  .bdt-facts__cell:last-child {
    grid-column: span 2;
  }
}

.ef-cert-list {
  display: flex;
  flex-direction: column;
  gap: var(--space-3);
  margin: 0;
  padding: 0;
  list-style: none;
}

.ef-cert-list li {
  display: flex;
  flex-direction: column;
  gap: var(--space-1);
}

.ef-cert-list li > div {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: var(--space-2);
}

.ef-cert-list__number {
  color: var(--color-text-primary);
  font-family: var(--font-mono);
  font-size: var(--fs-xs);
}

.ef-cert-list__expiry {
  color: var(--color-text-muted);
  font-size: var(--fs-xs);
}

@media (min-width: 992px) {
  .log-scroll {
    max-height: 62vh;
    overflow-y: auto;
  }

  .worker-scroll {
    max-height: 18rem;
    overflow-y: auto;
  }
}

.ef-people {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.ef-people__item {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 6px 0;
  border-bottom: 1px solid var(--line);
}

.ef-people__item:last-child {
  border-bottom: 0;
}

.ef-people__name {
  flex: 1 1 auto;
  min-width: 0;
  font-size: var(--fs-xs);
  font-weight: 500;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.ef-people__item .ef-avatar {
  width: 26px;
  height: 26px;
  font-size: 0.625rem;
}

/* ===== Điểm nhấn màu của khối mở đầu =====
   Viền trái + nền pha màu theo trạng thái lô, số liệu chính tô theo đúng màu đó:
   trước đây cả khối trắng, số liệu xám nên không có chỗ nào bắt mắt. */
.bdt-hero {
  position: relative;
  --bdt-accent: var(--color-border-strong);
  background: linear-gradient(
    180deg,
    color-mix(in srgb, var(--bdt-accent) 8%, var(--color-surface-card)) 0%,
    var(--color-surface-card) 52%
  );
  border-left: 4px solid var(--bdt-accent);
}

.bdt-hero[data-tone='success'] {
  --bdt-accent: var(--color-primary-teal);
}

.bdt-hero[data-tone='info'] {
  --bdt-accent: #2563eb;
}

.bdt-hero[data-tone='warning'] {
  --bdt-accent: var(--color-risk-med-hover);
}

.bdt-hero[data-tone='danger'] {
  --bdt-accent: var(--color-risk-high-hover);
}

.bdt-hero::before {
  content: '';
  position: absolute;
  inset: 0 auto 0 0;
  width: 0;
}

.bdt-hero[data-tone='success'] .bdt-hero__code {
  color: var(--color-primary-teal-hover);
}

/* Số liệu quyết định (ngày canh tác, số sự kiện): cỡ lớn hơn và tô màu nhấn. */
.bdt-facts__cell--metric dd {
  font-size: var(--fs-md);
  color: var(--bdt-accent);
}

/* Mốc đang diễn ra: nhãn thành viên thuốc màu nhấn để mắt dừng lại. */
.bdt-steps__step[data-state='current'] .bdt-steps__label {
  padding: 1px 8px;
  border-radius: 999px;
  background: color-mix(in srgb, var(--bdt-accent) 14%, transparent);
  color: var(--bdt-accent);
}

/* Hạn thu hoạch: vàng khi ≤ 7 ngày, đỏ khi trễ. */
.bdt-facts__hint[data-urgency='soon'] {
  color: var(--color-risk-med-hover);
  font-weight: 600;
}

.bdt-facts__hint[data-urgency='over'] {
  color: var(--color-risk-high-hover);
  font-weight: 600;
}

/* Panel công nghệ (blockchain): viền teal để tách khỏi nhóm dữ liệu canh tác. */
.ef-panel--tech {
  border-left: 3px solid var(--tech-600, #0f766e);
}

.ef-panel--tech .ef-panel__title {
  color: var(--tech-600, #0f766e);
}

/* Điện thoại nhỏ: nhãn bước dài hơn ô (đo ở 320px: "Kiểm định" cần 84px trong
   81px) nên cắt mất chữ. Cho xuống 2 dòng thay vì ellipsis. */
@media (max-width: 575.98px) {
  .bdt-steps__label {
    white-space: normal;
    overflow: visible;
    text-overflow: clip;
    line-height: 1.2;
  }
}

/* Lịch sử thao tác trên lô */
.bdt-history {
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin: 0;
  padding: 0;
  list-style: none;
}

.bdt-history__item {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  justify-content: space-between;
  gap: 4px 12px;
  padding: 8px 12px;
  border: 1px solid var(--line);
  border-radius: var(--r-md);
  background: var(--surface-2, var(--surface));
}

.bdt-history__action {
  font-size: var(--fs-sm);
  font-weight: 600;
  color: var(--ink-900);
}

.bdt-history__meta {
  font-size: var(--fs-xs);
  color: var(--ink-600);
}

.bdt-steps__sub {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: var(--fs-xs);
  font-weight: 600;
  color: var(--color-primary-teal-hover);
  min-width: 0;
  max-width: 100%;
}

.bdt-steps__quick {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 18px;
  height: 18px;
  padding: 0;
  border: 1px solid color-mix(in srgb, var(--color-primary-teal) 35%, transparent);
  border-radius: var(--radius-full);
  background: var(--color-primary-teal-soft);
  color: var(--color-primary-teal-hover);
  font-size: 9px;
  cursor: pointer;
}

.bdt-steps__quick:hover {
  background: var(--color-primary-teal);
  color: var(--color-text-inverse);
}

.bdt-steps__quick:focus-visible {
  outline: var(--focus-ring);
  outline-offset: var(--focus-ring-offset);
}
</style>

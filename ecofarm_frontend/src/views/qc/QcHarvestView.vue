<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import EfSearchSelect from '@/components/common/EfSearchSelect.vue'
import PageHeader from '@/components/common/PageHeader.vue'
import SoftBadge from '@/components/common/SoftBadge.vue'
import EfDatePicker from '@/components/common/EfDatePicker.vue'
import { batchService } from '@/api/services/batch.service'
import { attachmentService } from '@/api/services/attachment.service'
import {
  dateInputToEpochMs,
  epochMsToDateInput,
  type Batch,
  type Problem,
} from '@/api/types/batch'
import type { HarvestResponse } from '@/api/types/qc'
import {
  useHarvestMutation,
  useLatestQcQuery,
  useRecordQcMutation,
  useReviewQcMutation,
} from '@/composables/useQc'
import { useUserStore } from '@/stores'

interface SampleRow {
  brix: number | null
  weight: number | null
  morphology: string
}

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()

const roles = computed(() => userStore.user?.role ?? [])
const canReviewQc = computed(() => roles.value.includes('ADMIN') || roles.value.includes('ENGINEER'))
const isQc = computed(() => roles.value.includes('QUALITY_CONTROL'))

// Batch selection
const selectedBatchId = ref<number | null>(null)
const batchList = ref<Batch[]>([])

/** Lựa chọn cho ô tìm lô: mã lô + giống/nhà màng để phân biệt các lô giống nhau. */
const batchOptionItems = computed(() =>
  batchList.value.map((b) => ({
    value: b.id,
    label: b.batchCode,
    meta: [b.varietyName, b.greenhouseName].filter(Boolean).join(' · '),
  })),
)
const isLoadingBatches = ref(false)

// Tab: 'qc' | 'harvest'
const activeTab = ref<'qc' | 'harvest'>('qc')

// Batch details & QC Query
const {
  data: latestQc,
  isLoading: isLoadingQc,
  refetch: refetchQc,
} = useLatestQcQuery(selectedBatchId)

// Selected batch object
const currentBatch = computed(() =>
  batchList.value.find((b) => b.id === selectedBatchId.value) ?? null,
)

// 5 Sample inputs
const sampleRows = ref<SampleRow[]>([
  { brix: null, weight: null, morphology: 'Lưới nổi đều >90%, vân gân sâu' },
  { brix: null, weight: null, morphology: 'Lưới kín cuống, cuống khô đạt chuẩn' },
  { brix: null, weight: null, morphology: 'Lưới mịn, nền vỏ ngả vàng cam đều' },
  { brix: null, weight: null, morphology: 'Hương thơm đặc trưng, vỏ căng chắc' },
  { brix: null, weight: null, morphology: 'Thịt quả giòn chặt, ruột cam đậm màu' },
])

// Engineer decision form
const engineerPassed = ref(true)
const harvestDate = ref('')
const qcNote = ref('')
const photoFiles = ref<File[]>([])
const photoHashes = ref<string[]>([])
const isHashingPhotos = ref(false)

// Toast / alert feedback
const submitSuccessMessage = ref('')
const submitErrorMessage = ref('')

// Admin Review state
const adminDecision = ref<'APPROVED' | 'REJECTED'>('APPROVED')
const adminNote = ref('')
const adminReviewError = ref('')

// Harvest Form state
const harvestDateTime = ref(new Date().toISOString().slice(0, 16))
const harvestQuantity = ref<number | null>(150)
const harvestArea = ref('Khu A - nhà màng 3')
const harvestNote = ref('')
const harvestSuccess = ref<HarvestResponse | null>(null)
const harvestError = ref('')

// Mutations
const recordQcMutation = useRecordQcMutation()
const reviewQcMutation = useReviewQcMutation()
const harvestMutation = useHarvestMutation()

const extractError = (err: unknown, fallback: string) => {
  if (err && typeof err === 'object' && 'response' in err) {
    const resp = (err as { response?: { data?: Problem } }).response
    if (resp?.data?.message) return resp.data.message
  }
  return err instanceof Error && err.message ? err.message : fallback
}

// Load batches for dropdown
const loadBatches = async () => {
  isLoadingBatches.value = true
  try {
    const [quarantineRes, testingRes, harvestedRes] = await Promise.all([
      batchService.listBatches({ status: 'QUARANTINE' }),
      batchService.listBatches({ status: 'SAMPLE_TESTING' }),
      batchService.listBatches({ status: 'HARVESTED' }),
    ])
    const combined = [
      ...(quarantineRes?.content ?? []),
      ...(testingRes?.content ?? []),
      ...(harvestedRes?.content ?? []),
    ]
    const map = new Map<number, Batch>()
    combined.forEach((b) => map.set(b.id, b))
    batchList.value = Array.from(map.values())
  } catch (err) {
    console.error('Failed to load batch list', err)
  } finally {
    isLoadingBatches.value = false
  }
}

// Initial route param handling
onMounted(async () => {
  await loadBatches()
  // Nhận cả `?batchId=` (các trang khác link tới bằng query) lẫn `/batches/:id/qc`.
  const queryId = route.query.batchId ? Number(route.query.batchId) : null
  const routeBatchId = route.params.id ? Number(route.params.id) : queryId
  if (routeBatchId) {
    selectedBatchId.value = routeBatchId
    if (!batchList.value.some((b) => b.id === routeBatchId)) {
      try {
        const direct = await batchService.getBatch(routeBatchId)
        if (direct) batchList.value.push(direct)
      } catch (err) {
        console.error('Failed to load direct batch', err)
      }
    }
  } else if (batchList.value.length > 0) {
    selectedBatchId.value = batchList.value[0]?.id ?? null
  }
})

watch(
  () => route.params.id,
  (newId) => {
    if (newId) selectedBatchId.value = Number(newId)
  },
)

// Pre-fill form when latest QC loads
watch(
  latestQc,
  (qc) => {
    if (qc) {
      if (qc.brixSamples && qc.brixSamples.length === 5) {
        qc.brixSamples.forEach((val, idx) => {
          if (sampleRows.value[idx]) sampleRows.value[idx].brix = val
        })
      }
      if (qc.weightSamples && qc.weightSamples.length === 5) {
        qc.weightSamples.forEach((val, idx) => {
          if (sampleRows.value[idx]) sampleRows.value[idx].weight = val
        })
      }
      if (qc.passed !== undefined && qc.passed !== null) {
        engineerPassed.value = qc.passed
      }
      if (qc.expectedHarvestDate != null) {
        harvestDate.value = epochMsToDateInput(qc.expectedHarvestDate)
      }
      if (qc.adminNote) {
        adminNote.value = qc.adminNote
      }
      if (qc.notes) {
        qcNote.value = qc.notes
      }
    }
  },
  { immediate: true },
)

// Compute stats
const filledBrixCount = computed(
  () =>
    sampleRows.value.filter(
      (r) => typeof r.brix === 'number' && !isNaN(r.brix) && r.brix >= 0 && r.brix <= 30,
    ).length,
)

const filledWeightCount = computed(
  () =>
    sampleRows.value.filter(
      (r) => typeof r.weight === 'number' && !isNaN(r.weight) && r.weight > 0 && r.weight <= 20,
    ).length,
)

const filledSampleCount = computed(() => Math.min(filledBrixCount.value, filledWeightCount.value))

const avgBrix = computed(() => {
  if (filledBrixCount.value !== 5) return null
  const sum = sampleRows.value.reduce((acc, r) => acc + (r.brix ?? 0), 0)
  return Math.round((sum / 5) * 10) / 10
})

const avgWeight = computed(() => {
  if (filledWeightCount.value !== 5) return null
  const sum = sampleRows.value.reduce((acc, r) => acc + (r.weight ?? 0), 0)
  return Math.round((sum / 5) * 100) / 100
})

const varietyMinBrix = computed(() => latestQc.value?.minBrix ?? 13.0)
const varietyMaxBrix = computed(() => latestQc.value?.maxBrix ?? 15.0)
const varietyMinWeight = computed(() => latestQc.value?.minWeight ?? 1.2)
const varietyMaxWeight = computed(() => latestQc.value?.maxWeight ?? 1.8)
const requiredQuarantineDays = computed(
  () => latestQc.value?.quarantineDaysRequired ?? latestQc.value?.minIsolationDays ?? 15,
)

// Evaluation standard checks from batch variety
const brixCriteriaPassed = computed(() => {
  if (avgBrix.value === null) return null
  return avgBrix.value >= varietyMinBrix.value && avgBrix.value <= varietyMaxBrix.value
})

const weightCriteriaPassed = computed(() => {
  if (avgWeight.value === null) return null
  return avgWeight.value >= varietyMinWeight.value && avgWeight.value <= varietyMaxWeight.value
})

// Quarantine PHI
const quarantineDays = computed<number | null>(() => {
  return latestQc.value?.quarantineDaysActual ?? null
})

const quarantinePassed = computed<boolean | null>(() => {
  if (latestQc.value?.quarantineDaysDeficit !== undefined && latestQc.value?.quarantineDaysDeficit !== null) {
    return latestQc.value.quarantineDaysDeficit <= 0
  }
  return null
})

// System suggestion
const systemSuggestedPassed = computed(() => {
  if (brixCriteriaPassed.value === null || weightCriteriaPassed.value === null) return null
  return brixCriteriaPassed.value && weightCriteriaPassed.value && (quarantinePassed.value ?? true)
})

const samplesRef = ref<HTMLElement | null>(null)

/** Cuộn tới bảng nhập liệu (dùng cho liên kết ở tiêu đề trang). */
const scrollToSamples = () => {
  samplesRef.value?.scrollIntoView({ behavior: 'smooth', block: 'start' })
}

/** Vì sao chưa lưu được — hiện ngay trong thanh lưu để nút không "im lặng". */
const notReadyReason = computed(() => {
  if (selectedBatchId.value === null) return 'Chọn lô canh tác trước khi lưu.'
  const missingBrix = 5 - filledBrixCount.value
  const missingWeight = 5 - filledWeightCount.value
  if (missingBrix <= 0 && missingWeight <= 0) return ''
  const parts: string[] = []
  if (missingBrix > 0) parts.push(`độ ngọt còn ${missingBrix} mẫu`)
  if (missingWeight > 0) parts.push(`khối lượng còn ${missingWeight} mẫu`)
  return `Chưa lưu được: ${parts.join(', ')} (giá trị phải trong khoảng hợp lệ).`
})

const isFormReady = computed(() => {
  return (
    selectedBatchId.value !== null &&
    filledBrixCount.value === 5 &&
    filledWeightCount.value === 5 &&
    !recordQcMutation.isPending.value
  )
})

// Photo upload & SHA-256 hash
const handlePhotoUpload = async (event: Event) => {
  const input = event.target as HTMLInputElement
  if (!input.files || input.files.length === 0) return

  isHashingPhotos.value = true
  try {
    const files = Array.from(input.files)
    photoFiles.value = files
    const hashes: string[] = []

    for (const file of files) {
      const buffer = await file.arrayBuffer()
      const hashBuffer = await crypto.subtle.digest('SHA-256', buffer)
      const hashArray = Array.from(new Uint8Array(hashBuffer))
      const hashHex = hashArray.map((b) => b.toString(16).padStart(2, '0')).join('')
      hashes.push(`sha256:${hashHex}`)
    }
    photoHashes.value = hashes
  } catch (err) {
    console.error('Error generating photo hash', err)
  } finally {
    isHashingPhotos.value = false
  }
}

// Submit QC Record
const handleSubmitQc = async () => {
  if (!selectedBatchId.value || !isFormReady.value) return

  submitSuccessMessage.value = ''
  submitErrorMessage.value = ''

  const brixSamples = sampleRows.value.map((r) => r.brix!)
  const weightSamples = sampleRows.value.map((r) => r.weight!)

  try {
    const result = await recordQcMutation.mutateAsync({
      batchId: selectedBatchId.value,
      data: {
        brixSamples,
        weightSamples,
        ...(canReviewQc.value ? { passed: engineerPassed.value } : {}),
        harvestDate: dateInputToEpochMs(harvestDate.value),
        notes: qcNote.value.trim() || null,
        photoHashes: photoHashes.value.length > 0 ? photoHashes.value : undefined,
        occurredAt: Date.now(),
      },
    })

    const uploadedCount = photoFiles.value.length
    if (uploadedCount > 0 && result.eventId) {
      for (const file of photoFiles.value) {
        try {
          await attachmentService.createAttachment({
            eventId: result.eventId,
            file,
            description: 'Ảnh minh chứng QC',
          })
        } catch (uploadErr) {
          console.error('Lỗi tải ảnh minh chứng qua module attachment:', uploadErr)
        }
      }
    }

    submitSuccessMessage.value = `Ghi nhận QC lần ${result.attemptNumber || 1} thành công! Trạng thái: ${result.status}${uploadedCount > 0 ? ` (Đã tải ${uploadedCount} ảnh qua module attachment)` : ''}`
    photoFiles.value = []
    photoHashes.value = []
    await refetchQc()
    await loadBatches()
  } catch (err: unknown) {
    submitErrorMessage.value = extractError(err, 'Có lỗi xảy ra khi lưu kết quả QC. Vui lòng thử lại.')
  }
}

// Admin Review Action
const handleAdminReview = async () => {
  if (!selectedBatchId.value || !adminNote.value.trim()) {
    adminReviewError.value = 'Vui lòng nhập ghi chú duyệt'
    return
  }

  adminReviewError.value = ''
  try {
    await reviewQcMutation.mutateAsync({
      batchId: selectedBatchId.value,
      data: {
        decision: adminDecision.value,
        notes: adminNote.value.trim(),
      },
    })
    await refetchQc()
    await loadBatches()
  } catch (err: unknown) {
    adminReviewError.value = extractError(err, 'Có lỗi khi duyệt kết quả QC. Vui lòng kiểm tra lại.')
  }
}

// Harvest submission
const handleHarvest = async () => {
  if (!selectedBatchId.value) return

  harvestError.value = ''
  harvestSuccess.value = null

  try {
    const result = await harvestMutation.mutateAsync({
      batchId: selectedBatchId.value,
      data: {
        harvestedAt: harvestDateTime.value ? new Date(harvestDateTime.value).getTime() : Date.now(),
        estimatedQuantity: harvestQuantity.value || null,
        area: harvestArea.value.trim() || null,
        notes: harvestNote.value.trim() || null,
      },
    })
    harvestSuccess.value = result
    await loadBatches()
  } catch (err: unknown) {
    harvestError.value = extractError(err, 'Không thể thực hiện thu hoạch. Vui lòng thử lại.')
  }
}

const selectBatch = (id: number) => {
  selectedBatchId.value = id
  router.replace({ query: { ...route.query, batchId: id } })
}
</script>

<template>
  <div>
    <PageHeader
      title="Kiểm định & thu hoạch"
    >
      <template #actions>
        <!-- Nút chốt kết quả nằm ở thanh lưu dính đáy form (luôn trong tầm nhìn),
             không đặt ở tiêu đề trang nữa: form dài hơn một màn hình nên nút
             ở tiêu đề bị cuộn mất và người dùng tưởng "không có nút lưu". -->
        <BButton
          v-if="activeTab === 'qc'"
          variant="outline-secondary"
          class="d-none d-xl-inline-flex"
          @click="scrollToSamples"
        >
          <FontAwesomeIcon icon="chevron-down" aria-hidden="true" /> Xuống phần nhập liệu
        </BButton>
      </template>
    </PageHeader>

    <!-- Một hàng duy nhất: chọn lô (trái) + hai bước (phải). Trước đây là hai dải
         xếp chồng, mỗi dải chỉ dùng ~25% chiều rộng nên trang có hai mảng trống lớn. -->
    <div class="ef-toolbar qc-toolbar">
      <div class="ef-toolbar__field qc-toolbar__batch">
        <span class="ef-label d-block">Lô canh tác</span>
        <!-- Danh sách lô đã hơn 20 dòng và sẽ còn tăng: <select> gốc không tìm
             kiếm được và trên điện thoại danh sách gốc hiện rời khỏi khung trang.
             Ô chọn có tìm kiếm giữ mọi thứ trong trang. -->
        <EfSearchSelect
          :model-value="selectedBatchId"
          label="lô canh tác"
          placeholder="Chọn lô canh tác"
          :loading="isLoadingBatches"
          :options="batchOptionItems"
          @update:model-value="(value) => value !== null && selectBatch(Number(value))"
        />
      </div>

      <div class="ef-tabs qc-toolbar__tabs" aria-label="Bước kiểm định">
        <button
          type="button"
          class="ef-tabs__btn"
          :aria-pressed="activeTab === 'qc'"
          :class="{ 'is-active': activeTab === 'qc' }"
          @click="activeTab = 'qc'"
        >
          1. Ghi nhận QC
        </button>
        <button
          type="button"
          class="ef-tabs__btn"
          :aria-pressed="activeTab === 'harvest'"
          :class="{ 'is-active': activeTab === 'harvest' }"
          @click="activeTab = 'harvest'"
        >
          2. Thu hoạch
        </button>
      </div>
    </div>

    <BAlert v-if="!selectedBatchId" :model-value="true" variant="info" class="mb-4">
      <FontAwesomeIcon icon="circle-info" aria-hidden="true" />
      <span>Vui lòng chọn lô canh tác để bắt đầu quy trình.</span>
    </BAlert>

    <div v-else-if="isLoadingQc" class="ef-stack">
      <div class="ef-skeleton" style="height: 96px" />
      <div class="ef-skeleton" style="height: 260px" />
    </div>

    <div v-else-if="activeTab === 'qc'">
      <section v-if="latestQc" class="ef-panel mb-4">
        <div class="ef-panel__head">
          <div>
            <h2 class="ef-panel__title">Kết quả kiểm định gần nhất</h2>
            <p class="ef-panel__sub">
              Cập nhật lần cuối:
              {{ latestQc.inspectedAt ? new Date(latestQc.inspectedAt).toLocaleString('vi-VN') : '—' }}
            </p>
          </div>
          <div class="d-flex flex-wrap align-items-center gap-2">
            <SoftBadge
              v-if="latestQc.status === 'QC_PASSED'"
              variant="success"
              label="Đã đạt kiểm định"
            />
            <SoftBadge
              v-else-if="latestQc.status === 'PENDING_REVIEW'"
              variant="warning"
              label="Chờ quản trị viên duyệt"
            />
            <SoftBadge
              v-else-if="latestQc.status === 'FAILED'"
              variant="danger"
              label="Chưa đạt"
            />
            <SoftBadge
              v-else-if="latestQc.status === 'REJECTED'"
              variant="danger"
              label="Bị loại"
            />
            <SoftBadge v-else variant="muted" :label="latestQc.status" />
            <SoftBadge
              variant="brand"
              :label="`Lần kiểm tra #${latestQc.attemptNumber}/3`"
              :dot="false"
            />
          </div>
        </div>

        <div v-if="latestQc.failureReason" class="ef-panel__body py-3">
          <p class="small mb-0">
            <span class="fw-semibold text-danger">Lý do chưa đạt:</span>
            {{ latestQc.failureReason }}
          </p>
        </div>

        <div v-if="latestQc.status === 'PENDING_REVIEW' && canReviewQc" class="ef-panel__body border-top">
          <h3 class="ef-panel__title mb-1">Phê duyệt QC</h3>
          <p class="ef-panel__sub mb-3">
            Lô dưa thiếu sự kiện ghi nhận cách ly hoặc cần xác nhận thủ công từ Quản trị viên.
          </p>

          <div class="row g-2 align-items-end">
            <div class="col-12 col-md-auto">
              <span class="ef-label">Quyết định</span>
              <div class="btn-group w-100" role="group" aria-label="Quyết định duyệt QC">
                <input
                  id="decisionApprove"
                  v-model="adminDecision"
                  type="radio"
                  class="btn-check"
                  value="APPROVED"
                />
                <label class="btn btn-sm btn-outline-success" for="decisionApprove">Duyệt đạt</label>

                <input
                  id="decisionReject"
                  v-model="adminDecision"
                  type="radio"
                  class="btn-check"
                  value="REJECTED"
                />
                <label class="btn btn-sm btn-outline-danger" for="decisionReject">Từ chối</label>
              </div>
            </div>

            <div class="col-12 col-md">
              <label class="ef-label" for="adminNoteInput">Ghi chú</label>
              <input
                id="adminNoteInput"
                v-model="adminNote"
                type="text"
                class="form-control form-control-sm"
                placeholder="Nhập lý do duyệt / ghi chú (3–1000 ký tự)..."
              />
            </div>

            <div class="col-12 col-md-auto">
              <button
                class="btn btn-sm btn-primary"
                :disabled="reviewQcMutation.isPending.value || !adminNote.trim()"
                @click="handleAdminReview"
              >
                {{ reviewQcMutation.isPending.value ? 'Đang duyệt...' : 'Xác nhận duyệt' }}
              </button>
            </div>
          </div>
          <p v-if="adminReviewError" class="ef-error">{{ adminReviewError }}</p>
        </div>
      </section>

      <BAlert v-if="submitSuccessMessage" :model-value="true" variant="success" class="alert-success mb-4" dismissible @close="submitSuccessMessage = ''">
        {{ submitSuccessMessage }}
      </BAlert>
      <BAlert v-if="submitErrorMessage" :model-value="true" variant="danger" class="alert-danger mb-4" dismissible @close="submitErrorMessage = ''">
        {{ submitErrorMessage }}
      </BAlert>

      <div class="ef-kpi-row ef-kpi-row--3 mb-4">
        <div class="ef-kpi">
          <div class="ef-kpi__label">Độ ngọt trung bình</div>
          <div class="ef-kpi__value">
            {{ avgBrix !== null ? avgBrix.toFixed(1) : '—' }}<small> °Bx</small>
          </div>
          <div
            class="ef-kpi__note"
            :class="{ 'ef-kpi__note--ok': brixCriteriaPassed === true, 'ef-kpi__note--warn': brixCriteriaPassed === false }"
          >
            <template v-if="brixCriteriaPassed === true">Đạt chuẩn {{ varietyMinBrix }} – {{ varietyMaxBrix }} °Bx</template>
            <template v-else-if="brixCriteriaPassed === false">Ngoài chuẩn {{ varietyMinBrix }} – {{ varietyMaxBrix }} °Bx</template>
            <template v-else>Đã nhập độ ngọt {{ filledBrixCount }}/5 mẫu</template>
          </div>
        </div>

        <div class="ef-kpi">
          <div class="ef-kpi__label">Trọng lượng trung bình</div>
          <div class="ef-kpi__value">
            {{ avgWeight !== null ? avgWeight.toFixed(2) : '—' }}<small> kg/quả</small>
          </div>
          <div
            class="ef-kpi__note"
            :class="{ 'ef-kpi__note--ok': weightCriteriaPassed === true, 'ef-kpi__note--warn': weightCriteriaPassed === false }"
          >
            <template v-if="weightCriteriaPassed === true">Chuẩn hạng A {{ varietyMinWeight }} – {{ varietyMaxWeight }} kg</template>
            <template v-else-if="weightCriteriaPassed === false">Ngoài chuẩn {{ varietyMinWeight }} – {{ varietyMaxWeight }} kg</template>
            <template v-else>Đã nhập khối lượng {{ filledWeightCount }}/5 mẫu</template>
          </div>
        </div>

        <div class="ef-kpi">
          <div class="ef-kpi__label">Cách ly phân thuốc (PHI)</div>
          <div class="ef-kpi__value">{{ quarantineDays !== null ? quarantineDays : '—' }}<small v-if="quarantineDays !== null"> ngày</small></div>
          <div
            class="ef-kpi__note"
            :class="{
              'ef-kpi__note--ok': quarantinePassed === true,
              'ef-kpi__note--warn': quarantinePassed === false,
            }"
          >
            <template v-if="quarantinePassed === true">An toàn xuất vườn (≥ {{ requiredQuarantineDays }} ngày)</template>
            <template v-else-if="quarantinePassed === false">Chưa đủ điều kiện (≥ {{ requiredQuarantineDays }} ngày)</template>
            <template v-else>Hệ thống sẽ tính khi lưu kết quả QC</template>
          </div>
        </div>
      </div>

      <div class="row g-4 align-items-start qc-main">
        <div class="col-12 col-lg-8">
          <section ref="samplesRef" class="ef-panel h-100">
            <div class="ef-panel__head">
              <div>
                <h2 class="ef-panel__title">Số liệu đo đạc thực địa</h2>
                <p class="ef-panel__sub">Kiểm tra ngẫu nhiên 5 mẫu quả.</p>
              </div>
              <SoftBadge variant="brand" :label="`${filledSampleCount}/5 mẫu hợp lệ`" :dot="false" />
            </div>

            <!-- Điện thoại: 5 thẻ mẫu thay cho bảng 4 cột (ô nhập trong bảng bị bóp
                 còn vài chục px, gõ số rất dễ sai). -->
            <div class="qc-samples d-lg-none">
              <article
                v-for="(row, idx) in sampleRows"
                :key="`m-${idx}`"
                class="qc-sample"
                :class="{ 'is-filled': row.brix !== null && row.weight !== null }"
              >
                <div class="qc-sample__head">
                  <span class="qc-sample__no">Mẫu #0{{ idx + 1 }}</span>
                  <span
                    class="qc-sample__state"
                    :class="row.brix !== null && row.weight !== null ? 'is-ok' : 'is-empty'"
                  >
                    {{ row.brix !== null && row.weight !== null ? 'Đã nhập' : 'Chưa nhập' }}
                  </span>
                </div>

                <div class="qc-sample__fields">
                  <label class="qc-field">
                    <span class="qc-field__label">Độ ngọt (°Bx)</span>
                    <input
                      v-model.number="row.brix"
                      type="number"
                      inputmode="decimal"
                      step="0.1"
                      min="0"
                      max="30"
                      class="form-control"
                      :class="{
                        'is-valid': row.brix !== null && row.brix >= 13.0 && row.brix <= 15.0,
                        'is-warn': row.brix !== null && (row.brix < 13.0 || row.brix > 15.0) && row.brix >= 0 && row.brix <= 30,
                        'is-invalid': row.brix !== null && (row.brix < 0 || row.brix > 30 || isNaN(row.brix)),
                      }"
                      placeholder="14.0"
                    />
                  </label>

                  <label class="qc-field">
                    <span class="qc-field__label">Khối lượng (kg)</span>
                    <input
                      v-model.number="row.weight"
                      type="number"
                      inputmode="decimal"
                      step="0.01"
                      min="0.1"
                      max="20"
                      class="form-control"
                      :class="{
                        'is-valid': row.weight !== null && row.weight >= 1.2 && row.weight <= 1.8,
                        'is-warn': row.weight !== null && (row.weight < 1.2 || row.weight > 1.8) && row.weight > 0 && row.weight <= 20,
                        'is-invalid': row.weight !== null && (row.weight <= 0 || row.weight > 20 || isNaN(row.weight)),
                      }"
                      placeholder="1.6"
                    />
                  </label>
                </div>

                <label class="qc-field qc-field--wide">
                  <span class="qc-field__label">Đặc điểm vỏ lưới &amp; hình thái</span>
                  <input
                    v-model="row.morphology"
                    type="text"
                    class="form-control"
                    placeholder="Vỏ lưới đều, cuống tươi…"
                  />
                </label>
              </article>
            </div>

            <div class="ef-table-wrap d-none d-lg-block">
              <table class="table ef-samples">
                <thead>
                  <tr>
                    <th scope="col" style="width: 68px">Mẫu</th>
                    <th scope="col" style="width: 150px">Độ ngọt (°Bx)</th>
                    <th scope="col" style="width: 150px">Khối lượng (kg)</th>
                    <th scope="col">Đặc điểm vỏ lưới &amp; hình thái</th>
                  </tr>
                </thead>
                <tbody>
                  <tr v-for="(row, idx) in sampleRows" :key="idx">
                    <td class="ef-cell-strong" data-label="Mẫu">#0{{ idx + 1 }}</td>
                    <td data-label="Độ ngọt (°Bx)">
                      <input
                        v-model.number="row.brix"
                        type="number"
                        step="0.1"
                        min="0"
                        max="30"
                        class="form-control form-control-sm"
                        :class="{
                          'is-valid': row.brix !== null && row.brix >= 13.0 && row.brix <= 15.0,
                          'is-warn': row.brix !== null && (row.brix < 13.0 || row.brix > 15.0) && row.brix >= 0 && row.brix <= 30,
                          'is-invalid': row.brix !== null && (row.brix < 0 || row.brix > 30 || isNaN(row.brix)),
                        }"
                        :aria-invalid="row.brix !== null && (row.brix < 0 || row.brix > 30)"
                        placeholder="14.0"
                      />
                    </td>
                    <td data-label="Khối lượng (kg)">
                      <input
                        v-model.number="row.weight"
                        type="number"
                        step="0.01"
                        min="0.1"
                        max="20"
                        class="form-control form-control-sm"
                        :class="{
                          'is-valid': row.weight !== null && row.weight >= 1.2 && row.weight <= 1.8,
                          'is-warn': row.weight !== null && (row.weight < 1.2 || row.weight > 1.8) && row.weight > 0 && row.weight <= 20,
                          'is-invalid': row.weight !== null && (row.weight <= 0 || row.weight > 20 || isNaN(row.weight)),
                        }"
                        :aria-invalid="row.weight !== null && (row.weight <= 0 || row.weight > 20)"
                        placeholder="1.6"
                      />
                    </td>
                    <td data-label="Đặc điểm vỏ lưới &amp; hình thái">
                      <input
                        v-model="row.morphology"
                        type="text"
                        class="form-control form-control-sm"
                        placeholder="Mô tả vỏ lưới, cuống..."
                      />
                    </td>
                  </tr>
                </tbody>
              </table>
            </div>

            <div class="ef-panel__foot qc-foot">
              <div class="qc-legend">
                <span class="qc-legend__item qc-legend__item--ok">Đạt chuẩn</span>
                <span class="qc-legend__item qc-legend__item--warn">Ngoài chuẩn (vẫn lưu được)</span>
                <span class="qc-legend__item qc-legend__item--bad">Sai khoảng: °Bx 0–30 · kg 0,1–20</span>
              </div>
              <strong class="text-primary">{{ filledSampleCount }}/5 MẪU HỢP LỆ</strong>
            </div>
          </section>
        </div>

        <div class="col-12 col-lg-4">
          <div class="d-flex flex-column gap-4">
            <section class="ef-panel">
              <div class="ef-panel__head">
                <h2 class="ef-panel__title">Gợi ý hệ thống</h2>
              </div>
              <div class="ef-panel__body">
                <div v-if="systemSuggestedPassed === true" class="ef-suggest ef-suggest--ok">
                  <span class="ef-suggest__verdict">Gợi ý: ĐẠT</span>
                  <span class="ef-suggest__note">Đủ 3 điều kiện Brix, cân nặng và cách ly.</span>
                </div>
                <div v-else-if="systemSuggestedPassed === false" class="ef-suggest ef-suggest--bad">
                  <span class="ef-suggest__verdict">Gợi ý: CHƯA ĐẠT</span>
                  <span class="ef-suggest__note">Một hoặc nhiều tiêu chí không thoả mãn.</span>
                </div>
                <div v-else class="ef-suggest">
                  <span class="ef-suggest__verdict">Nhập đủ 5 mẫu đo để nhận gợi ý</span>
                </div>

                <ul class="ef-criteria">
                  <li class="ef-criteria__row">
                    <span>Độ Brix (13–15 °Bx)</span>
                    <SoftBadge
                      v-if="brixCriteriaPassed === true"
                      variant="success"
                      :label="`${avgBrix} °Bx`"
                    />
                    <SoftBadge
                      v-else-if="brixCriteriaPassed === false"
                      variant="danger"
                      :label="`${avgBrix} °Bx`"
                    />
                    <span v-else class="text-body-secondary small">Chưa đủ mẫu</span>
                  </li>
                  <li class="ef-criteria__row">
                    <span>Cân nặng (1,2–1,8 kg)</span>
                    <SoftBadge
                      v-if="weightCriteriaPassed === true"
                      variant="success"
                      :label="`${avgWeight} kg`"
                    />
                    <SoftBadge
                      v-else-if="weightCriteriaPassed === false"
                      variant="danger"
                      :label="`${avgWeight} kg`"
                    />
                    <span v-else class="text-body-secondary small">Chưa đủ mẫu</span>
                  </li>
                  <li class="ef-criteria__row">
                    <span>Cách ly (≥ 15 ngày)</span>
                    <SoftBadge
                      v-if="quarantinePassed !== null && quarantineDays !== null"
                      :variant="quarantinePassed ? 'success' : 'danger'"
                      :label="`${quarantineDays} ngày`"
                    />
                    <span v-else class="text-body-secondary small">Kiểm tra khi lưu</span>
                  </li>
                </ul>

                <p class="ef-help mt-3 mb-0">
                  Gợi ý chỉ mang tính tham khảo. Quyết định cuối cùng thuộc về kỹ sư phụ trách.
                </p>
              </div>
            </section>

            <section v-if="canReviewQc || isQc" class="ef-panel">
              <div class="ef-panel__head">
                <h2 class="ef-panel__title">{{ canReviewQc ? 'Kết luận của kỹ sư' : 'Minh chứng kiểm định' }}</h2>
              </div>
              <div class="ef-panel__body">
                <label v-if="canReviewQc" class="ef-switch" for="passedSwitch">
                  <input
                    id="passedSwitch"
                    v-model="engineerPassed"
                    class="form-check-input"
                    type="checkbox"
                    role="switch"
                  />
                  <span>
                    <span class="ef-switch__title">Xác nhận nghiệm thu lô</span>
                    <span class="ef-switch__note">
                      {{ engineerPassed ? 'Đạt quy chuẩn kỹ thuật cho phép thu hoạch' : 'Chưa đạt — không cho phép thu hoạch' }}
                    </span>
                  </span>
                </label>

                <div v-if="canReviewQc" class="mt-3">
                  <span class="ef-label d-block">Ngày thu hoạch dự kiến</span>
                  <EfDatePicker id="harvestDateInput" v-model="harvestDate" label="ngày thu hoạch dự kiến" size="sm" />
                </div>

                <div class="mt-3">
                  <span class="ef-label">Ảnh minh chứng đo đạc</span>
                  <label class="ef-file">
                    <FontAwesomeIcon icon="camera" aria-hidden="true" />
                    <span>
                      {{ photoFiles.length > 0 ? `Đã chọn ${photoFiles.length} ảnh` : 'Đính kèm ảnh khúc xạ kế & cân điện tử' }}
                    </span>
                    <input type="file" multiple accept="image/*" class="d-none" @change="handlePhotoUpload" />
                  </label>
                  <div v-if="photoFiles.length > 0" class="mt-2 small text-body-secondary">
                    <div v-for="f in photoFiles" :key="f.name" class="text-truncate">
                      {{ f.name }} ({{ Math.round(f.size / 1024) }} KB)
                    </div>
                  </div>
                </div>

                <div class="mt-3">
                  <label class="ef-label" for="qcNoteInput">Ghi chú bổ sung</label>
                  <textarea
                    id="qcNoteInput"
                    v-model="qcNote"
                    rows="3"
                    class="form-control form-control-sm"
                    placeholder="Mẫu đồng đều, thịt giòn ngọt đậm đà, độ đường ổn định, không vết nấm cuống..."
                  ></textarea>
                </div>

                <p class="qc-submit-hint">
                  <FontAwesomeIcon icon="circle-info" aria-hidden="true" />
                  <template v-if="canReviewQc">Kết quả được neo vào nhật ký lô sau khi lưu; lô chỉ được phép thu hoạch khi đạt.</template>
                  <template v-else>Số liệu đo đạc được gửi để kỹ sư phụ trách kết luận đạt/không đạt.</template>
                </p>
              </div>
            </section>
          </div>
        </div>
      </div>

      <!-- Thanh lưu dính đáy: luôn nhìn thấy dù form dài hơn màn hình.
           Nút chính duy nhất của trang nằm ở đây, kèm lý do nếu chưa lưu được. -->
      <div class="qc-actionbar">
        <div class="qc-actionbar__info">
          <span class="qc-actionbar__count">
            <FontAwesomeIcon :icon="isFormReady ? 'circle-check' : 'circle-info'" aria-hidden="true" />
            {{ isFormReady ? 'Đủ 5/5 mẫu hợp lệ — sẵn sàng lưu' : notReadyReason }}
          </span>
          <span class="qc-actionbar__sub">
            <template v-if="canReviewQc">{{ engineerPassed ? 'Kết luận: ĐẠT — cho phép thu hoạch' : 'Kết luận: CHƯA ĐẠT' }}</template>
            <template v-else>Ghi nhận số liệu đo đạc</template>
            <span class="qc-actionbar__sep">·</span>
            {{ filledSampleCount }}/5 mẫu
          </span>
        </div>
        <div class="qc-actionbar__actions">
          <BButton variant="outline-secondary" @click="scrollToSamples">
            <FontAwesomeIcon icon="chevron-up" aria-hidden="true" /> Nhập liệu
          </BButton>
          <BButton
            v-if="canReviewQc || isQc"
            variant="primary"
            :disabled="recordQcMutation.isPending.value"
            @click="isFormReady ? handleSubmitQc() : scrollToSamples()"
          >
            <BSpinner v-if="recordQcMutation.isPending.value" small />
            <template v-else>
              <FontAwesomeIcon icon="floppy-disk" aria-hidden="true" /> Lưu kết quả QC
            </template>
          </BButton>
        </div>
      </div>
    </div>

    <div v-else-if="activeTab === 'harvest'">
      <BAlert
        v-if="currentBatch?.status === 'HARVESTED' && !harvestSuccess"
        :model-value="true"
        variant="success"
        class="mb-4"
      >
        <FontAwesomeIcon icon="circle-check" aria-hidden="true" />
        <div class="flex-grow-1">
          <p class="fw-semibold mb-1">Lô {{ currentBatch.batchCode }} đã được thu hoạch</p>
          <p class="mb-0">Bạn có thể chuyển sang bước Kích hoạt &amp; in tem QR để đóng gói phân phối.</p>
        </div>
      </BAlert>

      <BAlert
        v-else-if="currentBatch?.status !== 'HARVESTED' && (currentBatch?.status !== 'SAMPLE_TESTING' || latestQc?.status !== 'QC_PASSED')"
        :model-value="true"
        variant="warning"
        class="mb-4"
      >
        <FontAwesomeIcon icon="triangle-exclamation" aria-hidden="true" />
        <div class="flex-grow-1">
          <p class="fw-semibold mb-1">Chưa đủ điều kiện thu hoạch</p>
          <p class="mb-2">
            Lô dưa cần ở trạng thái <strong>SAMPLE_TESTING</strong> và có kết quả kiểm định
            <strong>QC_PASSED</strong> trước khi thực hiện thu hoạch.
          </p>
          <BButton size="sm" variant="outline-warning" @click="activeTab = 'qc'">
            Quay lại bước Ghi nhận QC
          </BButton>
        </div>
      </BAlert>

      <section v-else class="ef-panel">
        <div class="ef-panel__head">
          <div>
            <h2 class="ef-panel__title">Xác nhận Thu hoạch Lô</h2>
            <p class="ef-panel__sub">Dữ liệu thu hoạch sẽ được neo lên blockchain cùng nhật ký lô.</p>
          </div>
        </div>

        <div class="ef-panel__body">
          <BAlert v-if="harvestSuccess" :model-value="true" variant="success" class="mb-4">
            <FontAwesomeIcon icon="circle-check" aria-hidden="true" />
            <div class="flex-grow-1">
              <p class="fw-semibold mb-1">Thu hoạch thành công! Dữ liệu đã được neo lên blockchain.</p>
              <div class="small">
                <div>Mã lô: <strong>{{ harvestSuccess.batchCode }}</strong></div>
                <div>Trạng thái: <strong>{{ harvestSuccess.status }}</strong></div>
                <div v-if="harvestSuccess.besuTxHash" class="mt-2">
                  <span>Tx Hash: </span>
                  <code class="text-break">{{ harvestSuccess.besuTxHash }}</code>
                </div>
                <div v-if="harvestSuccess.explorerUrl" class="mt-1">
                  <a :href="harvestSuccess.explorerUrl" target="_blank" rel="noopener noreferrer" class="fw-semibold">
                    Xem trên Blockchain Explorer ↗
                  </a>
                </div>
              </div>
            </div>
          </BAlert>

          <BAlert v-if="harvestError" :model-value="true" variant="danger" class="mb-4">{{ harvestError }}</BAlert>

          <div v-if="!harvestSuccess" class="row g-3">
            <div class="col-12 col-md-6">
              <span class="ef-label d-block">Thời gian thu hoạch</span>
              <EfDatePicker
                id="harvestDateTimeInput"
                v-model="harvestDateTime"
                mode="datetime"
                label="thời điểm thu hoạch"
                placeholder="dd/mm/yyyy hh:mm"
              />
            </div>

            <div class="col-12 col-md-6">
              <label class="ef-label" for="harvestQuantityInput">Sản lượng ước tính (kg/quả)</label>
              <input
                id="harvestQuantityInput"
                v-model.number="harvestQuantity"
                type="number"
                min="1"
                class="form-control"
                placeholder="150"
              />
            </div>

            <div class="col-12">
              <label class="ef-label" for="harvestAreaInput">Khu vực thu hoạch</label>
              <input id="harvestAreaInput" v-model="harvestArea" type="text" class="form-control" placeholder="Khu A - nhà màng 3" />
            </div>

            <div class="col-12">
              <label class="ef-label" for="harvestNoteInput">Ghi chú thu hoạch</label>
              <textarea
                id="harvestNoteInput"
                v-model="harvestNote"
                rows="3"
                class="form-control"
                placeholder="Thu hoạch sáng sớm, độ ẩm mát, cuống quả ráo..."
              ></textarea>
            </div>

            <div class="col-12 mt-2">
              <button
                class="btn btn-primary"
                :disabled="harvestMutation.isPending.value"
                @click="handleHarvest"
              >
                <BSpinner v-if="harvestMutation.isPending.value" small />
                <span v-else>Xác nhận Thu hoạch & Neo Blockchain Besu</span>
              </button>
            </div>
          </div>
        </div>
      </section>
    </div>
  </div>
</template>


<style scoped>
.qc-harvest-container {
  max-width: 1200px;
  margin: 0 auto;
}

.table > :not(caption) > * > * {
  padding: 0.75rem 0.5rem;
}

/* Tabs: Nền màu trắng, chữ đen, khi hover / active mới màu xanh dương */
.qc-nav-tab {
  background-color: #ffffff;
  color: #1a2332 !important;
  border: 1.5px solid #cbd5e1;
  border-radius: 8px;
  padding: 8px 20px;
  font-weight: 600;
  font-size: 0.875rem;
  cursor: pointer;
  transition: all 0.2s ease-in-out;
}

.qc-nav-tab:hover {
  color: #1d4ed8 !important;
  border-color: #1d4ed8;
  background-color: #eff6ff;
}

.qc-nav-tab.active {
  color: #1d4ed8 !important;
  border-color: #1d4ed8;
  background-color: #eff6ff;
  box-shadow: 0 0 0 1px #1d4ed8;
}

/* Hành động chốt kết quả dính đáy vùng nội dung: form QC dài hơn một màn hình
   nên nếu để cuối trang thì người dùng phải cuộn mới thấy nút quyết định. */
.qc-submit-hint {
  display: flex;
  align-items: center;
  gap: var(--space-2);
  margin: var(--space-3) 0 0;
  padding: var(--space-2) var(--space-3);
  border-radius: var(--radius-md);
  background: var(--color-primary-teal-soft);
  border: 1px solid #C3E3D0;
  font-size: var(--fs-xs);
  color: var(--color-primary-teal-hover);
}

/* Hàng chọn lô + bước: chọn lô chiếm phần lớn, hai bước dồn sang phải. */
.qc-toolbar {
  align-items: flex-end;
  justify-content: space-between;
}

.qc-toolbar__batch {
  /* Cho ô chọn lô giãn hết phần còn lại: trước đây nó dừng ở ~520px nên giữa
     hàng là một mảng trắng lớn. */
  flex: 1 1 auto;
  max-width: none;
}

.qc-toolbar__tabs {
  margin-left: auto;
}

/* Thanh lưu dính đáy: nằm trong luồng nhưng bám mép dưới vùng cuộn. */
.qc-actionbar {
  position: sticky;
  bottom: 0;
  z-index: 2;
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-3) var(--space-4);
  margin-top: var(--space-4);
  padding: var(--space-3) var(--space-4);
  background: var(--color-surface-card);
  border: 1px solid var(--color-border);
  border-left: 3px solid var(--color-primary-teal);
  border-radius: var(--radius-lg);
  box-shadow: 0 -6px 16px rgba(15, 23, 42, 0.07);
}

.qc-actionbar__info {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.qc-actionbar__count {
  display: inline-flex;
  align-items: center;
  gap: var(--space-2);
  font-size: var(--fs-sm);
  font-weight: 600;
  color: var(--color-text-primary);
}

.qc-actionbar__sub {
  font-size: var(--fs-xs);
  color: var(--color-text-muted);
}

.qc-actionbar__sep {
  margin: 0 4px;
}

.qc-actionbar__actions {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-2);
}

/* Chú giải màu ô nhập: vàng = ngoài chuẩn nhưng vẫn lưu, đỏ = sai khoảng. */
.qc-foot {
  align-items: center;
  gap: var(--space-3);
}

.qc-legend {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-3);
}

.qc-legend__item {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: var(--fs-xs);
  color: var(--color-text-muted);
}

.qc-legend__item::before {
  content: '';
  width: 10px;
  height: 10px;
  border-radius: 3px;
  border: 1px solid transparent;
}

.qc-legend__item--ok::before {
  background: var(--color-primary-teal-soft);
  border-color: var(--color-primary-teal);
}

.qc-legend__item--warn::before {
  background: var(--color-risk-med-bg);
  border-color: var(--color-risk-med-border);
}

.qc-legend__item--bad::before {
  background: var(--color-risk-high-bg);
  border-color: var(--color-risk-high-border);
}

/* ---------------- Điện thoại: mẫu đo dạng thẻ ---------------- */
.qc-samples {
  display: flex;
  flex-direction: column;
  gap: var(--space-3);
  padding: var(--space-3);
}

.qc-sample {
  display: flex;
  flex-direction: column;
  gap: var(--space-2);
  padding: var(--space-3);
  border: 1px solid var(--line);
  border-radius: var(--radius-md);
  background: var(--surface);
}

.qc-sample.is-filled {
  border-color: var(--brand-300, var(--brand-600));
}

.qc-sample__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-2);
}

.qc-sample__no {
  font-size: var(--fs-sm);
  font-weight: 700;
  color: var(--ink-900);
}

.qc-sample__state {
  font-size: var(--fs-xs);
  font-weight: 600;
}

.qc-sample__state.is-ok {
  color: var(--color-risk-low-hover, var(--brand-700));
}

.qc-sample__state.is-empty {
  color: var(--ink-500);
}

.qc-sample__fields {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: var(--space-2);
}

.qc-field {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
}

.qc-field__label {
  font-size: var(--fs-xs);
  color: var(--ink-600);
}

@media (max-width: 1199.98px) {
  /* Ba chỉ số trên điện thoại: xếp dọc, nhãn bên trái - số bên phải, ghi chú
     xuống dòng riêng; trước đây ô hẹp làm "°Bx"/"kg" rơi xuống dòng một mình. */
  .ef-kpi-row--3 {
    grid-template-columns: 1fr;
  }

  .ef-kpi {
    display: grid;
    grid-template-columns: 1fr auto;
    align-items: baseline;
    gap: 2px var(--space-3);
    padding: var(--space-3) var(--space-4);
  }

  .ef-kpi__label {
    grid-column: 1;
  }

  .ef-kpi__value {
    grid-column: 2;
    grid-row: 1;
    font-size: 1.286rem;
    white-space: nowrap;
  }

  .ef-kpi__note {
    grid-column: 1 / -1;
  }

  /* Thanh lưu luôn trong tầm tay; chỉ giữ 1 nút chính, bỏ nút "Nhập liệu" phụ. */
  .qc-actionbar {
    position: fixed;
    left: 0;
    right: 0;
    bottom: 0;
    margin: 0;
    border-radius: 0;
    border-left: 0;
    border-top: 1px solid var(--color-border);
    padding: 10px 16px calc(10px + env(safe-area-inset-bottom, 0px));
    z-index: 30;
  }

  .qc-actionbar__actions {
    width: 100%;
  }

  .qc-actionbar__actions .btn {
    flex: 1 1 auto;
    min-height: 44px;
  }

  .qc-actionbar__actions .btn-outline-secondary {
    display: none;
  }
  /* Chừa chỗ để thanh lưu không che thẻ mẫu cuối. */
  .qc-main {
    padding-bottom: 104px;
  }

  /* Hai bước QC / Thu hoạch: chia đôi bề ngang thay vì dồn sang phải rồi để
     nửa hàng trống bên trái. */
  .qc-toolbar {
    align-items: stretch;
    flex-direction: column;
    gap: var(--space-2);
  }

  .qc-toolbar__tabs {
    margin-left: 0;
    display: grid;
    grid-template-columns: 1fr 1fr;
    gap: var(--space-2);
  }

  .qc-toolbar__tabs .ef-tabs__btn {
    justify-content: center;
    min-height: 44px;
  }
}
</style>

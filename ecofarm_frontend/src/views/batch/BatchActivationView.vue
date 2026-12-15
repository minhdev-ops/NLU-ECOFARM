<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import PageHeader from '@/components/common/PageHeader.vue'
import SoftBadge from '@/components/common/SoftBadge.vue'
import { batchService } from '@/api/services/batch.service'
import { anchorStatusLabel, formatDate, STATUS_META, type Batch } from '@/api/types/batch'
import { useUserStore } from '@/stores'
import {
  useAnchorStatusQuery,
  useProofBundleQuery,
  useActivateBatchMutation,
  useExportQrMutation,
  usePublicTraceQuery,
  useQrCodesQuery,
  useQrLabelQuery,
  useVerifyTraceQuery,
} from '@/composables/useBatchActivation'
import StickerPreview from '@/components/batch/StickerPreview.vue'
import BatchPicker from '@/components/batch/BatchPicker.vue'
import { useLatestQcQuery } from '@/composables/useQc'
import MerkleDetailsModal from '@/components/batch/MerkleDetailsModal.vue'
import ActivationConfirmModal from '@/components/batch/ActivationConfirmModal.vue'
import VietGapModal from '@/components/batch/VietGapModal.vue'
import ActivationHistoryModal from '@/components/batch/ActivationHistoryModal.vue'
import QrCodeListModal from '@/components/batch/QrCodeListModal.vue'
import QrExportHistoryModal from '@/components/batch/QrExportHistoryModal.vue'

const route = useRoute()
const userStore = useUserStore()

const canViewQrHistory = computed(() =>
  (userStore.user?.role ?? []).some((role) =>
    ['ADMIN', 'ENGINEER', 'PACKER', 'QUALITY_CONTROL'].includes(role),
  ),
)

// Lô đang thao tác: lấy từ route param, query (?batchId=) hoặc mặc định lô 1.
const batchId = ref<number>(
  route.params.id
    ? Number(route.params.id)
    : (route.query.batchId ? Number(route.query.batchId) : 1),
)

// Danh sách lô để đổi nhà màng / giống dưa ngay trên trang kích hoạt.
const batchList = ref<Batch[]>([])
const isLoadingBatches = ref(false)
const selectedBatch = computed(
  () => batchList.value.find((b) => b.id === batchId.value) ?? null,
)

const loadBatches = async () => {
  isLoadingBatches.value = true
  try {
    const res = await batchService.listBatches({})
    batchList.value = res?.content ?? []
    // Đảm bảo lô hiện tại luôn có trong danh sách để hiển thị đúng nhà màng/giống.
    if (!batchList.value.some((b) => b.id === batchId.value)) {
      try {
        const direct = await batchService.getBatch(batchId.value)
        if (direct) batchList.value.unshift(direct)
      } catch {
        // Không có quyền hoặc lô không tồn tại: giữ nguyên danh sách hiện có.
      }
    }
    // Không xác định được lô đang mở (ví dụ mặc định id=1 không tồn tại) thì
    // chọn lô đầu tiên để trang không hiển thị dữ liệu của lô khác.
    if (!batchList.value.some((b) => b.id === batchId.value) && batchList.value.length > 0) {
      const first = batchList.value[0];
      if (first) {
        batchId.value = first.id;
        if (first.status === 'ACTIVE' || first.status === 'SHIPPED') currentStep.value = 3;
      }
    }
  } catch (err) {
    console.error('Không tải được danh sách lô cho trang kích hoạt', err)
  } finally {
    isLoadingBatches.value = false
  }
}

const selectBatch = (id: number) => {
  if (!id || id === batchId.value) return
  batchId.value = id
  // Lô đã chốt dữ liệu thì mở thẳng bước in tem; còn lại bắt đầu từ bước kiểm tra.
  const status = batchList.value.find((b) => b.id === id)?.status
  currentStep.value = status === 'ACTIVE' || status === 'SHIPPED' ? 3 : 1
}

onMounted(loadBatches)
watch(
  () => route.params.id,
  (newId) => {
    if (newId) batchId.value = Number(newId)
  },
)

// Real API queries
const { data: anchorStatusData, isLoading: isAnchorLoading } = useAnchorStatusQuery(batchId)
const { data: proofBundleData } = useProofBundleQuery(batchId)

// Mutations
const {
  mutate: activateBatch,
  isPending: isActivating,
  error: activateError,
} = useActivateBatchMutation()

const {
  mutate: exportQr,
  isPending: isExporting,
} = useExportQrMutation()

// Modals state
const currentStep = ref<number>(1)
const showMerkleModal = ref(false)
const showConfirmModal = ref(false)
const showVietGapModal = ref(false)
const showHistoryModal = ref(false)
const showQrCodesModal = ref(false)
const showQrHistoryModal = ref(false)
const showBannerDetails = ref(false)

// Alert notifications
const successToast = ref('')
const errorToast = ref('')

// Batch details dynamically derived from real API queries
const batchCode = computed(() => {
  // Ưu tiên lô đang chọn để đổi lô là đổi ngay mã/nhà màng/giống.
  return selectedBatch.value?.batchCode || proofBundleData.value?.batchCode || ''
})

const greenhouseName = computed(() => {
  return (
    publicTraceData.value?.greenhouse?.name ||
    selectedBatch.value?.greenhouseName ||
    publicTraceData.value?.batch?.greenhouseName ||
    '—'
  )
})

const varietyName = computed(() => {
  return (
    publicTraceData.value?.variety?.name ||
    selectedBatch.value?.varietyName ||
    publicTraceData.value?.batch?.varietyName ||
    '—'
  )
})

/**
 * Brix thật của lô: public trace trước, sau đó tới bản ghi QC.
 */
const brix = computed(() => publicTraceData.value?.metrics?.brix ?? latestQc.value?.avgBrix ?? null)

/** Bản ghi QC mới nhất của lô — nguồn thật cho Brix và thời gian cách ly. */
const { data: latestQc } = useLatestQcQuery(batchId)

/**
 * Số liệu VietGAP phải lấy từ bản ghi QC thật của lô.
 * Trước đây khối đối soát in cứng "Brix 0°Bx, cách ly 17/14 ngày" cho mọi lô,
 * kể cả lô Nháp chưa kiểm định — một câu khẳng định sai trong màn hình tuân thủ.
 */
const qc = computed(() => latestQc.value)
const phiActual = computed(() => qc.value?.quarantineDaysActual ?? null)
const phiRequired = computed(() => qc.value?.quarantineDaysRequired ?? null)

const brixText = computed(() =>
  typeof brix.value === 'number' ? `đạt độ ngọt Brix ${brix.value}°Bx` : 'chưa có số liệu độ ngọt Brix',
)
const phiText = computed(() =>
  phiActual.value != null && phiRequired.value != null
    ? `thời gian cách ly ${phiActual.value}/${phiRequired.value} ngày`
    : 'chưa có số liệu thời gian cách ly',
)
const harvestDate = computed(
  () =>
    publicTraceData.value?.batch?.harvestDate ||
    (selectedBatch.value?.actualHarvestDate ? formatDate(selectedBatch.value.actualHarvestDate) : '—'),
)

// Current batch status from real backend
const currentStatus = computed(() => {
  return anchorStatusData.value?.batchStatus || selectedBatch.value?.status || 'HARVESTED'
})

/**
 * Nhãn tiếng Việt cho trạng thái lô. Backend trả enum thô (QC_PASSED,
 * ANCHORING, ...) — không được in thẳng ra giao diện.
 */
const statusText = (value: string): string => {
  const meta = (STATUS_META as Record<string, { label: string } | undefined>)[value]
  return meta?.label ?? value
}

/**
 * Điều kiện kích hoạt theo BR-PCK-01: lô phải đạt QC và **đã ghi nhận thu hoạch**
 * (ghi nhận thu hoạch chuyển lô sang HARVESTED). Thiếu điều kiện thì backend trả
 * 409 "Batch is not eligible for activation", nên chặn ngay trên UI kèm hướng dẫn
 * thay vì để người dùng bấm rồi nhận lỗi.
 *
 * Lô đã ACTIVE/đang ANCHORING cũng không kích hoạt lại được — đó là thông báo
 * "đã xong", không phải lỗi.
 */
const activationBlockReason = computed<string | null>(() => {
  const status = currentStatus.value
  if (status === 'ACTIVE' || status === 'SHIPPED') {
    return 'Lô đã được kích hoạt và neo blockchain xong. Chuyển sang Bước 3 để in tem QR.'
  }
  if (status === 'ANCHORING') {
    return 'Lô đang trong quá trình neo blockchain. Chờ đủ số xác nhận để lô chuyển ACTIVE rồi in tem.'
  }
  if (status === 'ANCHOR_FAILED') return null
  if (status !== 'HARVESTED') {
    return `Lô đang ở trạng thái ${statusText(status)}. Cần hoàn thành kiểm định và thu hoạch trước khi kích hoạt.`
  }
  if (!selectedBatch.value) {
    return 'Không tải được dữ liệu lô. Vui lòng tải lại trang.'
  }
  if (!selectedBatch.value.actualHarvestDate) {
    return 'Lô CHƯA ghi nhận ngày thu hoạch thực tế (actualHarvestDate).'
  }
  return null
})

/** Gợi ý trạng thái sẵn sàng ngay trong dropdown để khỏi chọn từng lô. */
/** Lô đã chốt dữ liệu: hiển thị thông báo trung tính thay vì cảnh báo. */
const isAlreadyAnchored = computed(
  () =>
    currentStatus.value === 'ACTIVE' ||
    currentStatus.value === 'ANCHORING' ||
    currentStatus.value === 'SHIPPED',
)

const signerDisplayName = computed(() => userStore.user?.fullName || userStore.user?.email || 'Người thực hiện')

/**
 * Số quả của lô = số tem QR đã phát hành (mỗi tem một trái).
 *
 * Trước đây lấy `proofBundle.leaves.length` — đó là số **lá bằng chứng Merkle**
 * (sự kiện/neo chuỗi), không phải số trái: lô 12 trái hiện thành "2 quả" trong khi
 * bảng Lô đã xuất cùng lô đó ghi 12.
 */
const { data: qrCodes } = useQrCodesQuery(batchId, () => isAlreadyAnchored.value)

const needsReprint = computed(
  () =>
    (qrCodes.value ?? []).length > 0 &&
    (qrCodes.value ?? []).every((q) => q.status === 'PRINTED'),
)

const unitCount = computed(() => qrCodes.value?.length ?? 0)

/** Lô chưa kích hoạt thì chưa có số quả thật — không được đoán. */
const unitCountKnown = computed(() => unitCount.value > 0)
const unitCountText = computed(() =>
  unitCountKnown.value ? `${unitCount.value.toLocaleString('vi-VN')} quả` : 'Chưa xác định',
)

/** Lô QC xong nhưng thiếu thu hoạch: dẫn thẳng sang trang ghi nhận. */
const canGoHarvest = computed(
  () =>
    (currentStatus.value === 'SAMPLE_TESTING' ||
      (currentStatus.value === 'HARVESTED' && !selectedBatch.value?.actualHarvestDate)) &&
    Boolean(activationBlockReason.value),
)

// URL tem QR do backend ký sẵn: /t/{code 24 ký tự}?p=...&s=...
// Web tuyệt đối không tự ghép /t/{batchCode} vì app Flutter sẽ từ chối.
// Xem trước tem chỉ cần lô đã chốt dữ liệu (ACTIVE, SHIPPED hoặc đang neo ANCHORING).
const { data: qrLabel, isLoading: isQrLabelLoading, error: qrLabelError } = useQrLabelQuery(
  batchId,
  () => isAlreadyAnchored.value,
)
const batchTraceUrl = computed(() => qrLabel.value?.traceUrl || '')
const qrLabelErrorText = computed(() =>
  qrLabelError.value ? (qrLabelError.value as Error).message : '',
)
const isPublicChainName = (name?: string | null) => {
  const n = (name ?? '').toLowerCase()
  return n.includes('polygon') || n.includes('amoy') || n === 'public'
}

const publicBundleAnchor = computed(() => {
  const anchor = proofBundleData.value?.anchor
  return anchor && isPublicChainName(anchor.chainName) ? anchor : null
})

// Real Merkle Root & Polygon Blockchain data from API
const merkleRoot = computed(() => {
  return (
    anchorStatusData.value?.snapshot?.rootHash ||
    anchorStatusData.value?.snapshot?.merkleRoot ||
    proofBundleData.value?.merkleRoot ||
    ''
  )
})

const leafCount = computed(() => {
  return (
    anchorStatusData.value?.snapshot?.eventCount ??
    anchorStatusData.value?.snapshot?.leafCount ??
    proofBundleData.value?.leaves?.length ??
    0
  )
})

const polygonTxHash = computed(() => {
  return (
    anchorStatusData.value?.publicChain?.blockchainTxHash ||
    anchorStatusData.value?.publicChain?.txHash ||
    publicBundleAnchor.value?.blockchainTxHash ||
    publicBundleAnchor.value?.txHash ||
    ''
  )
})

const privateTxHash = computed(() => {
  return anchorStatusData.value?.privateChain?.txHash || ''
})

// Lô chỉ neo Besu private sẽ không có anchor Polygon tương ứng.
const anchorChainLabel = computed(() => (polygonTxHash.value ? 'POLYGON' : 'BESU'))

const polygonStatus = computed(() => {
  return anchorStatusData.value?.publicChain?.status || publicBundleAnchor.value?.status || 'PENDING'
})

const polygonBlock = computed(() => {
  const blockNum = anchorStatusData.value?.publicChain?.blockNumber || publicBundleAnchor.value?.blockNumber
  if (blockNum) return `Polygon #${blockNum}`
  if (polygonTxHash.value) return 'Polygon Amoy'
  return 'Besu Private'
})

const canExportQr = computed(() => currentStatus.value === 'ACTIVE' && Boolean(batchTraceUrl.value))

// Verification module queries (API VerificationResource)
/*
 * Chỉ lô đã neo lên chuỗi **công khai** mới có bản truy xuất công khai; lô mới
 * ACTIVE trên Besu (private) vẫn trả 404. Trước đây trang kích hoạt bắn 4 request
 * 404 mỗi lần mở vì gọi trước khi biết điều này.
 */
const hasPublicTrace = computed(() =>
  Boolean(polygonTxHash.value || anchorStatusData.value?.privateChain?.txHash || isAlreadyAnchored.value),
)

const {
  data: verifyData,
  isLoading: isVerifyLoading,
  refetch: refetchVerify,
} = useVerifyTraceQuery(batchCode, () => hasPublicTrace.value)

const {
  data: publicTraceData,
  isLoading: isPublicTraceLoading,
} = usePublicTraceQuery(batchCode, () => hasPublicTrace.value)

// Checklist dynamically derived from real API Verification module & Batch status
interface ChecklistItem {
  id: number
  title: string
  badge: string
  badgeVariant: 'success' | 'warning' | 'danger' | 'info' | 'muted'
  statusText: string
  statusVariant: 'success' | 'warning' | 'danger' | 'info' | 'muted'
  desc: string
  valid: boolean
}

const checklistItems = computed<ChecklistItem[]>(() => {
  const status = publicTraceData.value?.batch?.status || currentStatus.value
  const verify = verifyData.value
  const trace = publicTraceData.value
  const isMatch = verify?.result === 'MATCH'
  const isMismatch = verify?.result === 'MISMATCH'
  const isPendingVerify = verify?.result === 'PENDING'
  const hasPublicTx = Boolean(polygonTxHash.value)
  const hasPrivateTx = Boolean(privateTxHash.value)
  const activeTxHash = polygonTxHash.value || privateTxHash.value || verify?.blockchainTxHash || verify?.txHash || ''
  const hasTx = Boolean(activeTxHash)
  const isRecalled = Boolean(verify?.recalled)
  const isSuspicious = Boolean(trace?.scanInfo?.suspicious)
  const count = leafCount.value || trace?.timeline?.length || 0

  const item1Badge = isMatch
    ? 'Khớp hoàn toàn'
    : isMismatch
      ? 'Sai lệch'
      : isPendingVerify
        ? 'Đang xác nhận'
        : merkleRoot.value
          ? 'Đã tạo Root'
          : 'Chờ kích hoạt'

  const item1Desc = isMatch && verify?.computedRoot
    ? `Mã băm Merkle Root đối soát trùng khớp 100% với On-Chain Root: ${verify.computedRoot.slice(0, 24)}... (${verify.message || 'Dữ liệu xác thực, chưa bị chỉnh sửa'}).`
    : isMismatch
      ? (verify?.message || 'Root tính lại từ dữ liệu sự kiện không khớp với Root đã neo.')
      : verify?.message
        ? verify.message
        : merkleRoot.value
          ? `Mã băm gốc Merkle: ${merkleRoot.value.slice(0, 24)}... sẵn sàng đối soát với sổ cái.`
          : 'Dữ liệu Merkle Root sẽ được tạo và khóa khi kích hoạt lô ở Bước 2.'

  const item2Title = hasPublicTx
    ? '2. Khối & giao dịch neo trên Polygon'
    : hasPrivateTx
      ? '2. Giao dịch neo trên Besu Private'
      : '2. Trạng thái neo sổ cái Blockchain'

  const item2Desc = hasPublicTx
    ? `Giao dịch neo chuỗi: ${activeTxHash.slice(0, 22)}... trên mạng Polygon Amoy (${anchorStatusLabel(polygonStatus.value)}).`
    : hasPrivateTx
      ? `Giao dịch neo nội bộ: ${activeTxHash.slice(0, 22)}... trên mạng Besu Private (${anchorStatusData.value?.privateChain?.finalized ? 'Đã xác nhận' : 'Đang xử lý'}).`
      : `Đã chốt dữ liệu lô tại ${greenhouseName.value}. Sẵn sàng neo sổ cái ở Bước 2.`

  return [
    {
      id: 1,
      title: '1. Đối soát mã băm gốc Merkle trên chuỗi (Keccak-256)',
      badge: item1Badge,
      badgeVariant: isMismatch ? 'danger' : isMatch ? 'success' : 'info',
      statusText: isMismatch ? 'SAI LỆCH' : isMatch ? 'HỢP LỆ' : 'CHỜ ĐỐI SOÁT',
      statusVariant: isMismatch ? 'danger' : isMatch ? 'success' : 'warning',
      desc: item1Desc,
      valid: !isMismatch,
    },
    {
      id: 2,
      title: item2Title,
      badge: verify?.blockNumber
        ? `Khối #${verify.blockNumber}`
        : hasTx
          ? anchorStatusLabel(hasPublicTx ? polygonStatus.value : (anchorStatusData.value?.privateChain?.finalized ? 'CONFIRMED' : 'SUBMITTED'))
          : statusText(status),
      badgeVariant: 'info',
      statusText: 'HỢP LỆ',
      statusVariant: 'success',
      desc: item2Desc,
      valid: true,
    },
    {
      id: 3,
      title: '3. Tính toàn vẹn nhật ký canh tác',
      badge: count > 0 ? `${count} sự kiện đã xác nhận` : 'Chờ kiểm tra nhật ký',
      badgeVariant: 'info',
      statusText: 'HỢP LỆ',
      statusVariant: 'success',
      desc: count > 0
        ? `Toàn bộ ${count} sự kiện canh tác đã được phê duyệt và tạo lá Merkle.`
        : 'Các sự kiện canh tác hợp lệ sẽ được gom thành lá Merkle khi kích hoạt lô.',
      valid: true,
    },
    {
      id: 4,
      title: '4. Giám sát mã QR & chống gian lận',
      badge: isSuspicious
        ? 'Cảnh báo IP'
        : (trace?.scanInfo?.scanCount
            ? `${trace.scanInfo.scanCount} lượt quét an toàn`
            : 'An toàn'),
      badgeVariant: isSuspicious ? 'danger' : 'info',
      statusText: isSuspicious ? 'NGHI VẤN' : 'HỢP LỆ',
      statusVariant: isSuspicious ? 'danger' : 'success',
      desc: trace?.scanInfo?.warningMessage || (
        trace?.scanInfo?.scanCount
          ? `Hệ thống ghi nhận ${trace.scanInfo.scanCount} lượt quét hợp lệ từ IP an toàn.`
          : 'Chưa phát hiện hành vi quét tem bất thường, sao chép tem hay đột biến địa chỉ IP.'
      ),
      valid: !isSuspicious,
    },
    {
      id: 5,
      title: '5. Kiểm định chất lượng & Trạng thái thu hồi',
      badge: isRecalled ? 'Đã thu hồi' : statusText(status),
      badgeVariant: isRecalled ? 'danger' : 'info',
      statusText: isRecalled ? 'CẢNH BÁO' : 'HỢP LỆ',
      statusVariant: isRecalled ? 'danger' : 'success',
      desc: isRecalled
        ? 'Cảnh báo: Lô hàng đang có thông báo thu hồi từ cơ quan kiểm định!'
        : `Lô ${batchCode.value} ${brixText.value}, ${phiText.value}, không có lệnh thu hồi.`,
      valid: !isRecalled,
    },
  ]
})

// Handlers
const handleOpenActivationModal = () => {
  showConfirmModal.value = true
}

const handleConfirmActivation = ({
  unitCount: count,
  publishPublic,
}: {
  unitCount: number
  publishPublic: boolean
}) => {
  if (activationBlockReason.value) {
    showConfirmModal.value = false
    errorToast.value = activationBlockReason.value
    setTimeout(() => {
      errorToast.value = ''
    }, 6000)
    return
  }
  activateBatch(
    {
      batchId: batchId.value,
      data: {
        unitCount: count,
        publishPublic,
      },
    },
    {
      onSuccess: () => {
        showConfirmModal.value = false
        currentStep.value = 3
        void loadBatches()
        successToast.value = 'Kích hoạt lô dưa và bắt đầu neo chuỗi Merkle thành công!'
        setTimeout(() => {
          successToast.value = ''
        }, 4000)
      },
      onError: (err) => {
        errorToast.value = err.message || 'Lỗi khi kích hoạt lô dưa'
        setTimeout(() => {
          errorToast.value = ''
        }, 5000)
      },
    },
  )
}

// In duy nhất 1 tem QR 50x30mm cho cả lô dưa (chỉ 1 trang duy nhất)
const printSingleSticker = () => {
  const stickerEl = document.getElementById('ef-printable-single-sticker')
  if (!stickerEl) return

  const existingIframe = document.getElementById('ef-print-iframe')
  if (existingIframe) {
    existingIframe.remove()
  }

  const iframe = document.createElement('iframe')
  iframe.id = 'ef-print-iframe'
  iframe.style.position = 'fixed'
  iframe.style.right = '0'
  iframe.style.bottom = '0'
  iframe.style.width = '0'
  iframe.style.height = '0'
  iframe.style.border = '0'
  document.body.appendChild(iframe)

  const doc = iframe.contentWindow?.document
  if (!doc) return

  doc.open()
  doc.write(`<!DOCTYPE html>
<html>
<head>
  <meta charset="utf-8">
  <title>EcoFarm Label</title>
  <style>
    @page {
      size: 50mm 30mm;
      margin: 0;
    }
    *, *::before, *::after {
      box-sizing: border-box;
      margin: 0;
      padding: 0;
      -webkit-print-color-adjust: exact !important;
      print-color-adjust: exact !important;
    }
    html, body {
      width: 50mm;
      height: 30mm;
      max-width: 50mm;
      max-height: 30mm;
      margin: 0;
      padding: 0;
      background: #ffffff;
      overflow: hidden;
      font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, "Helvetica Neue", Arial, sans-serif;
    }
    .ef-sticker-card {
      width: 50mm !important;
      height: 30mm !important;
      max-width: 50mm !important;
      max-height: 30mm !important;
      min-height: 0 !important;
      padding: 0.8mm !important;
      border: 1px dashed #475569 !important;
      background: #ffffff !important;
      box-sizing: border-box !important;
      overflow: hidden !important;
      display: flex !important;
      flex-direction: column !important;
      justify-content: space-between !important;
      page-break-after: avoid !important;
      page-break-inside: avoid !important;
    }
    .d-flex { display: flex !important; }
    .align-items-center { align-items: center !important; }
    .justify-content-between { justify-content: space-between !important; }
    .justify-content-center { justify-content: center !important; }
    .flex-column { flex-direction: column !important; }
    .flex-shrink-0 { flex-shrink: 0 !important; }
    .flex-grow-1 { flex-grow: 1 !important; }
    .min-vw-0 { min-width: 0 !important; }
    .gap-2 { gap: 1.5px !important; }
    .h-100 { height: 100% !important; }
    .text-truncate { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
    .fw-bold { font-weight: 700 !important; }
    .fw-semibold { font-weight: 600 !important; }
    .fw-medium { font-weight: 500 !important; }
    .lh-1 { line-height: 1 !important; }
    .text-body { color: #0f172a !important; }
    .text-body-secondary { color: #475569 !important; }
    .text-body-tertiary { color: #94a3b8 !important; }
    .text-primary { color: #0284c7 !important; }
    .text-success { color: #16a34a !important; }
    .font-monospace { font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace !important; }
    .border-bottom { border-bottom: 0.5px solid #cbd5e1 !important; }
    .border-top { border-top: 0.5px solid #cbd5e1 !important; }
    .badge { display: inline-flex; align-items: center; justify-content: center; padding: 1px 3px; border-radius: 2px; }
    .bg-primary { background-color: #0284c7 !important; color: #ffffff !important; }
    .bg-success { background-color: #16a34a !important; color: #ffffff !important; }
    .bg-success-subtle { background-color: #dcfce7 !important; color: #166534 !important; border: 0.5px solid #bbf7d0 !important; }
    .bg-primary-subtle { background-color: #e0f2fe !important; color: #075985 !important; border: 0.5px solid #bae6fd !important; }
    .ef-badge-micro { font-size: 6.5px; padding: 1px 2px; font-weight: 700; }
    .ef-sticker-sublabel { font-size: 6.5px; }
    .ef-sticker-title { font-size: 8.5px; font-weight: 700; line-height: 1.15; }
    .ef-sticker-meta { font-size: 7px; line-height: 1.15; }
    .ef-sticker-id { font-size: 6.5px; line-height: 1.1; }
    .ef-sticker-footer { font-size: 6.5px; }
    .ef-qr-box {
      width: 27mm !important;
      height: 27mm !important;
      padding: 0 !important;
      border: 0.5px solid #cbd5e1 !important;
      border-radius: 2px !important;
      overflow: hidden !important;
    }
    .ef-qr-box img { width: 100% !important; height: 100% !important; display: block !important; object-fit: contain !important; }
    .ef-qr-placeholder { width: 100% !important; height: 100% !important; }
  </style>
</head>
<body>
  ${stickerEl.outerHTML}
</body>
</html>`)
  doc.close()

  setTimeout(() => {
    iframe.contentWindow?.focus()
    iframe.contentWindow?.print()
    setTimeout(() => {
      iframe.remove()
    }, 60000)
  }, 200)
}

// In duy nhất 1 tem QR cho lô dưa đã neo: backend sinh/giữ đúng 1 tem và xuất PDF.
const handlePrintAllQr = () => {
  exportQr(
    {
      batchId: batchId.value,
      params: {
        format: 'pdf',
        reprint: needsReprint.value,
      },
    },
    {
      onSuccess: (blob) => {
        printBlobPdf(blob)
        successToast.value = `Đã tạo 1 tem QR duy nhất cho lô ${batchCode.value} và mở hộp thoại in.`
        setTimeout(() => {
          successToast.value = ''
        }, 4000)
      },
      onError: (err: unknown) => {
        errorToast.value = err instanceof Error ? err.message : 'Không xuất được tem QR. Vui lòng thử lại.'
        setTimeout(() => {
          errorToast.value = ''
        }, 6000)
      },
    },
  )
}

const handleExportZpl = () => {
  exportQr(
    {
      batchId: batchId.value,
      params: {
        format: 'zpl',
        reprint: needsReprint.value,
      },
    },
    {
      onSuccess: (blob) => {
        downloadFile(blob, `batch-${batchCode.value}-qr.zpl`)
        successToast.value = `Đã xuất 1 tem QR lô ${batchCode.value} cho máy in Zebra!`
        setTimeout(() => {
          successToast.value = ''
        }, 3000)
      },
      onError: (err: unknown) => {
        errorToast.value = err instanceof Error ? err.message : 'Không xuất được file ZPL. Vui lòng thử lại.'
        setTimeout(() => {
          errorToast.value = ''
        }, 6000)
      },
    },
  )
}

const printBlobPdf = (blob: Blob) => {
  const url = window.URL.createObjectURL(new Blob([blob], { type: 'application/pdf' }))
  const iframe = document.createElement('iframe')
  iframe.style.position = 'fixed'
  iframe.style.right = '0'
  iframe.style.bottom = '0'
  iframe.style.width = '0'
  iframe.style.height = '0'
  iframe.style.border = '0'
  iframe.src = url
  document.body.appendChild(iframe)
  iframe.onload = () => {
    iframe.contentWindow?.focus()
    iframe.contentWindow?.print()
    setTimeout(() => {
      iframe.remove()
      window.URL.revokeObjectURL(url)
    }, 60000)
  }
}

const downloadFile = (blob: Blob, filename: string) => {
  const url = window.URL.createObjectURL(new Blob([blob]))
  const link = document.createElement('a')
  link.href = url
  link.setAttribute('download', filename)
  document.body.appendChild(link)
  link.click()
  link.remove()
  window.URL.revokeObjectURL(url)
}
</script>

<template>
  <div>
    <PageHeader
      title="Kích hoạt lô & In tem"
    >
      <template #actions>
        <BButton variant="outline-secondary" size="sm" @click="showVietGapModal = true">
          Quy chuẩn VietGAP
        </BButton>
        <BButton variant="outline-secondary" size="sm" @click="showHistoryModal = true">
          Lịch sử kích hoạt
        </BButton>
      </template>
    </PageHeader>

    <BAlert v-if="successToast" variant="success" class="mb-3" dismissible @close="successToast = ''">
      {{ successToast }}
    </BAlert>
    <BAlert v-if="errorToast" variant="danger" class="mb-3" dismissible @close="errorToast = ''">
      {{ errorToast }}
    </BAlert>

    <BAlert
      v-if="activationBlockReason"
      :variant="isAlreadyAnchored ? 'info' : 'warning'"
      class="mb-4"
    >
      <FontAwesomeIcon :icon="isAlreadyAnchored ? 'circle-info' : 'triangle-exclamation'" aria-hidden="true" />
      <span class="flex-grow-1">
        <strong>{{ isAlreadyAnchored ? 'Lô ' + batchCode + ':' : 'Chưa thể kích hoạt lô ' + batchCode + ':' }}</strong>
        {{ activationBlockReason }}
        <router-link
          v-if="canGoHarvest"
          :to="{ name: 'batch-qc', params: { id: batchId } }"
          class="ms-1 fw-semibold"
        >
          Mở trang ghi nhận thu hoạch →
        </router-link>
      </span>
    </BAlert>

    <section class="ef-panel mb-4">
      <div class="ef-panel__body py-3">
        <div class="row g-3 align-items-end">
          <div class="col-12 col-lg-6">
            <span id="activationBatchLabel" class="ef-label d-block">Lô canh tác</span>
            <BatchPicker
              :model-value="batchId"
              :batches="batchList"
              :loading="isLoadingBatches"
              @update:model-value="selectBatch"
            />
          </div>
          <div class="col-12 col-lg-6">
            <div class="d-flex flex-wrap align-items-center gap-2 justify-content-lg-end">
              <span class="ef-activation-code">
                <span>Mã lô:</span>
                <strong class="ef-mono">{{ batchCode }}</strong>
              </span>
              <SoftBadge
                :variant="currentStatus === 'HARVESTED' || currentStatus === 'ACTIVE' || currentStatus === 'ANCHORING' ? 'success' : 'warning'"
                :label="statusText(currentStatus)"
              />
            </div>
          </div>
        </div>
      </div>
    </section>

    <ol class="ef-steps mb-4">
      <li class="ef-steps__item" :class="{ 'is-active': currentStep === 1 }">
        <div
          class="ef-steps__btn is-static"
          :aria-current="currentStep === 1 ? 'step' : undefined"
        >
          <span class="ef-steps__num">1</span>
          <span class="ef-steps__text">
            <strong>Kiểm tra điều kiện</strong>
            <small>{{ checklistItems.filter(i => i.valid).length }}/5 tiêu chuẩn đạt</small>
          </span>
        </div>
      </li>
      <li class="ef-steps__item" :class="{ 'is-active': currentStep === 2 }">
        <div class="ef-steps__btn is-static">
          <span class="ef-steps__num">2</span>
          <span class="ef-steps__text">
            <strong>Xác nhận khóa dữ liệu</strong>
            <small>Bất biến &amp; neo chuỗi</small>
          </span>
        </div>
      </li>
      <li class="ef-steps__item" :class="{ 'is-active': currentStep === 3 }">
        <div
          class="ef-steps__btn is-static"
          :aria-current="currentStep === 3 ? 'step' : undefined"
        >
          <span class="ef-steps__num">3</span>
          <span class="ef-steps__text">
            <strong>In tem QR cả lô</strong>
            <small>1 tem cho mỗi trái</small>
          </span>
        </div>
      </li>
    </ol>

    <section v-if="currentStep === 1" class="ef-panel">
      <div class="ef-panel__head">
        <div>
          <h2 class="ef-panel__title">Bước 1 · Kiểm tra điều kiện tiên quyết</h2>
          <p class="ef-panel__sub">
            Đối soát 5 tiêu chí của lô <strong>{{ batchCode }}</strong>
            ({{ varietyName }}<template v-if="unitCountKnown">, quy mô {{ unitCount.toLocaleString('vi-VN') }} quả</template>) trước khi chốt sổ cái.
          </p>
        </div>
        <div class="d-flex align-items-center gap-2">
          <BButton
            variant="outline-secondary"
            size="sm"
            :disabled="isVerifyLoading"
            @click="() => refetchVerify()"
          >
            <BSpinner v-if="isVerifyLoading" small />
            <span v-else>Đối soát lại</span>
          </BButton>
          <SoftBadge
            :variant="checklistItems.every(i => i.valid) ? 'success' : 'warning'"
            :label="`${checklistItems.filter(i => i.valid).length}/5 đạt chuẩn`"
            :dot="false"
          />
        </div>
      </div>

      <ul class="ef-checklist">
        <li v-for="item in checklistItems" :key="item.id" class="ef-checklist__item">
          <span
            class="ef-checklist__mark"
            :class="item.valid ? 'is-ok' : 'is-bad'"
            aria-hidden="true"
          >
            <FontAwesomeIcon :icon="item.valid ? 'circle-check' : 'circle-exclamation'" />
          </span>
          <span class="ef-checklist__body">
            <span class="ef-checklist__title">
              {{ item.title }}
              <SoftBadge :variant="item.badgeVariant || 'info'" :label="item.badge" :dot="false" />
            </span>
            <span class="ef-checklist__desc">{{ item.desc }}</span>
          </span>
          <SoftBadge :variant="item.statusVariant || 'success'" :label="item.statusText" />
        </li>
      </ul>

      <div class="ef-panel__foot">
        <span v-if="activationBlockReason && !isAlreadyAnchored" class="text-warning fw-medium">
          Chưa đủ điều kiện kích hoạt — xem cảnh báo phía trên.
        </span>
        <span v-else-if="activationBlockReason" class="text-primary fw-medium">
          Lô đã chốt dữ liệu — chuyển sang Bước 3 để in tem QR.
        </span>
        <span v-else class="text-success fw-medium">
          Tất cả dữ liệu đáp ứng yêu cầu kích hoạt.
        </span>

        <div class="d-flex flex-wrap align-items-center gap-2">
          <BButton
            v-if="isAlreadyAnchored"
            variant="outline-secondary"
            @click="currentStep = 2"
          >
            Xem Bước 2 (Merkle) →
          </BButton>
          <BButton variant="primary" @click="currentStep = isAlreadyAnchored ? 3 : 2">
            {{ isAlreadyAnchored ? 'Chuyển sang Bước 3 (In tem QR) →' : 'Tiếp tục: Bước 2 (Khóa dữ liệu) →' }}
          </BButton>
        </div>
      </div>
    </section>

    <section v-if="currentStep === 2" class="ef-panel">
      <div class="ef-panel__head">
        <div>
          <h2 class="ef-panel__title">Bước 2 · Xác nhận khóa dữ liệu &amp; Neo Merkle</h2>
          <p class="ef-panel__sub">Sau bước này, nhật ký của lô không thể sửa hoặc bổ sung.</p>
        </div>
        <SoftBadge
          variant="info"
          :label="anchorStatusData?.batchStatus || 'Đã neo và khoá'"
        />
      </div>

      <div class="ef-panel__body">
        <div class="ef-ledger">
          <div class="ef-ledger__head">
            <span class="ef-ledger__title">Sổ cái Merkle Root</span>
            <BButton variant="outline-primary" size="sm" @click="showMerkleModal = true">
              Mở bảng kiểm toán Merkle Tree
            </BButton>
          </div>
          <div class="row g-3">
            <div class="col-12 col-md-6">
              <div class="ef-meta__label">Merkle Root Hash ({{ leafCount }} lá)</div>
              <div class="ef-hash mt-1">{{ merkleRoot || 'Chưa khởi tạo (chờ kích hoạt)' }}</div>
            </div>
            <div class="col-12 col-md-6">
              <div class="ef-meta__label">Polygon TxHash</div>
              <div class="ef-hash mt-1">{{ polygonTxHash || 'Chưa gửi giao dịch lên Polygon' }}</div>
            </div>
          </div>
        </div>

        <div class="ef-callout ef-callout--danger mt-4">
          <div class="ef-callout__title">
            <FontAwesomeIcon icon="triangle-exclamation" aria-hidden="true" />
            Cảnh báo bất biến dữ liệu
          </div>
          <p class="mb-0">
            Khi xác nhận, trạng thái lô chuyển sang <strong>ANCHORING/ACTIVE</strong>. Hệ thống
            sẽ chặn vĩnh viễn mọi thao tác thêm, chỉnh sửa hoặc tạo đính chính sự kiện nhật ký
            canh tác của lô dưa này.
          </p>
        </div>

        <div class="ef-signer mt-4">
          <div>
            <div class="ef-meta__label">Người xác thực</div>
            <div class="fw-semibold">{{ signerDisplayName }}</div>
          </div>
          <BButton
            variant="danger"
            :disabled="Boolean(activationBlockReason)"
            :title="activationBlockReason || ''"
            @click="showConfirmModal = true"
          >
            <FontAwesomeIcon icon="lock" aria-hidden="true" />
            Khóa dữ liệu lô &amp; Neo Blockchain
          </BButton>
        </div>
      </div>

      <div class="ef-panel__foot">
        <BButton variant="outline-secondary" @click="currentStep = 1">
          ← Quay lại Bước 1
        </BButton>
        <BButton variant="primary" @click="currentStep = 3">
          Tiếp tục: Bước 3 (In tem QR) →
        </BButton>
      </div>
    </section>

    <section v-if="currentStep === 3" class="ef-panel">
      <div class="ef-panel__head">
        <div>
          <h2 class="ef-panel__title">Bước 3 · In tem QR lô dưa</h2>
          <p class="ef-panel__sub">
            Phát hành duy nhất <strong>1 tem QR</strong> cho lô
            <strong>{{ batchCode }}</strong>, decal 50 × 30 mm.
          </p>
        </div>
        <SoftBadge variant="muted" label="FR-PCK-004" :dot="false" />
      </div>

      <div class="ef-panel__body">
        <div class="row g-4 align-items-start">
          <div class="col-12 col-lg-6">
            <p class="ef-label">Xem trước tem (tem đầu tiên)</p>
            <StickerPreview
              :batch-code="batchCode"
              :variety-name="varietyName"
              :unit-count="unitCount"
              :brix="brix ?? undefined"
              :harvest-date="harvestDate"
              :trace-url="batchTraceUrl"
              :chain-label="anchorChainLabel"
              :polygon-block="polygonBlock"
              :polygon-tx-hash="polygonTxHash"
              class="w-100"
            />
            <p v-if="isQrLabelLoading" class="ef-help">Đang tải tem QR đã ký...</p>
            <p v-else-if="qrLabelErrorText" class="ef-error">
              Không tải được tem QR: {{ qrLabelErrorText }}
            </p>
            <p v-else-if="!batchTraceUrl" class="ef-help text-warning">
              Tem QR khả dụng khi lô đã chốt dữ liệu (ACTIVE hoặc đang neo ANCHORING) và có
              Merkle snapshot.
            </p>
          </div>

          <div class="col-12 col-lg-6">
            <div class="ef-ledger mb-3">
              <div class="ef-kv">
                <span>Mã định danh lô</span>
                <span class="ef-mono fw-semibold">{{ batchCode }}</span>
              </div>
              <div class="ef-kv">
                <span>Quy mô xuất kho</span>
                <span class="fw-semibold">{{ unitCountText }}</span>
              </div>
              <div class="ef-kv">
                <span>Mã QR in tem</span>
                <span class="fw-semibold">1 tem QR duy nhất cho cả lô neo</span>
              </div>
              <div class="ef-kv">
                <span>Máy in kết nối</span>
                <span class="fw-semibold d-inline-flex align-items-center gap-2">
                  ZDesigner ZD230 (50x30mm)
                  <SoftBadge variant="success" label="Đang hoạt động" />
                </span>
              </div>
            </div>

            <div class="d-flex flex-column gap-2">
              <p v-if="currentStatus === 'ANCHORING'" class="ef-help text-warning mb-1">
                Đang chờ blockchain xác nhận để chuyển ACTIVE trước khi xuất tem in...
              </p>
              <BButton
                variant="primary"
                size="lg"
                class="w-100"
                :disabled="isExporting || !canExportQr"
                @click="handlePrintAllQr"
              >
                <BSpinner v-if="isExporting" small />
                <template v-else>
                  <FontAwesomeIcon icon="print" aria-hidden="true" />
                  {{ needsReprint ? 'In lại tem QR lô dưa (1 tem PDF)' : 'In tem QR lô dưa (1 tem PDF)' }}
                </template>
              </BButton>

              <BButton
                variant="outline-primary"
                class="w-100"
                :disabled="!canExportQr"
                @click="printSingleSticker"
              >
                In nhanh decal 50×30mm (1 tem)
              </BButton>

              <div class="d-flex justify-content-between align-items-center pt-1">
                <BButton
                  variant="outline-secondary"
                  size="sm"
                  :disabled="isExporting || !canExportQr"
                  @click="handleExportZpl"
                >
                  <FontAwesomeIcon icon="file-arrow-down" aria-hidden="true" />
                  Xuất tệp máy in Zebra (.zpl)
                </BButton>
                <span class="small text-body-tertiary">Khổ tem 50mm × 30mm</span>
              </div>

              <div class="d-flex gap-2">
                <BButton
                  variant="outline-secondary"
                  size="sm"
                  class="w-100"
                  :disabled="!batchTraceUrl"
                  @click="showQrCodesModal = true"
                >
                  <FontAwesomeIcon icon="qrcode" aria-hidden="true" />
                  Xem danh sách tem QR
                </BButton>
                <BButton
                  v-if="canViewQrHistory"
                  variant="outline-secondary"
                  size="sm"
                  class="w-100"
                  :disabled="!batchTraceUrl"
                  @click="showQrHistoryModal = true"
                >
                  <FontAwesomeIcon icon="clock-rotate-left" aria-hidden="true" />
                  Lịch sử in tem
                </BButton>
              </div>
            </div>
          </div>
        </div>
      </div>

      <div class="ef-panel__foot">
        <BButton variant="outline-secondary" @click="currentStep = 2">
          ← Quay lại Bước 2
        </BButton>
        <span class="text-success fw-medium">Quy trình kích hoạt và in tem hoàn tất.</span>
      </div>
    </section>

    <ActivationConfirmModal
      v-model="showConfirmModal"
      :batch-id="batchId"
      :batch-code="batchCode"
      :default-unit-count="unitCount"
      :signer-name="signerDisplayName"
      :is-pending="isActivating"
      :error="activateError"
      @confirm="handleConfirmActivation"
    />

    <MerkleDetailsModal
      v-model="showMerkleModal"
      :anchor-status="anchorStatusData"
      :proof-bundle="proofBundleData"
      :batch-code="batchCode"
    />

    <VietGapModal
      v-model="showVietGapModal"
      :brix="brix"
      :phi-actual="phiActual"
      :phi-required="phiRequired"
    />

    <ActivationHistoryModal
      v-model="showHistoryModal"
      :batch-code="batchCode"
      :proof-bundle="proofBundleData"
      :anchor-status="anchorStatusData"
    />

    <QrCodeListModal v-model="showQrCodesModal" :batch-id="batchId" :batch-code="batchCode" />
    <QrExportHistoryModal
      v-if="canViewQrHistory"
      v-model="showQrHistoryModal"
      :batch-id="batchId"
      :batch-code="batchCode"
    />
  </div>
</template>


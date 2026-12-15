<script setup lang="ts">
import { ref, computed, onMounted, onUnmounted, watch } from 'vue'
import { useRoute } from 'vue-router'
import { batchService } from '@/api/services/batch.service'
import type {
  PublicTrace,
  TimelineEvent,
  VerifyResult,
} from '@/api/types/batch'
import { STATUS_META } from '@/api/types/batch'
import { EVENT_TYPE_LABELS } from '@/api/types/event'
import { useUserStore } from '@/stores'
import { useLogoutMutation } from '@/composables/useAuth'
import { hasSessionHint } from '@/utils/session'

const route = useRoute()
const userStore = useUserStore()
const { mutate: logout, isPending: isLoggingOut } = useLogoutMutation()
const isLoggedIn = computed(() => Boolean(userStore.user) || hasSessionHint())

const isBlockchainOpen = ref(true)
const inputCode = ref('')
const currentCode = ref('')
const traceData = ref<PublicTrace | null>(null)

/**
 * Nhãn trạng thái lô cho người tiêu dùng.
 * Trước đây mẫu tự viết `traceData?.batch?.status || 'ACTIVE'`, nên trang luôn
 * hiện chữ tiếng Anh "ACTIVE" bất kể lô thật đang ở trạng thái nào — và backend
 * còn không gửi trường này (xem TraceFacadeImpl).
 */
const batchStatusLabel = computed(() => {
  const status = traceData.value?.batch?.status
  if (!status) return 'Đã kích hoạt'
  return (STATUS_META as Record<string, { label: string } | undefined>)[status]?.label ?? status
})
const verifyData = ref<VerifyResult | null>(null)
const isLoading = ref(false)
const errorMessage = ref('')
const showCertModal = ref(false)

const fetchTrace = async (codeToFetch: string) => {
  const code = codeToFetch.trim()
  if (!code) return

  isLoading.value = true
  errorMessage.value = ''

  try {
    const res = await batchService.getPublicTrace(code)
    traceData.value = res.data
    currentCode.value = code

    const [verifyRes] = await Promise.allSettled([
      batchService.verifyTrace(code),
    ])
    verifyData.value = verifyRes.status === 'fulfilled' ? verifyRes.value.data : null
  } catch (err: any) {
    errorMessage.value =
      err?.response?.data?.detail ||
      err?.response?.data?.message ||
      'Không tìm thấy thông tin cho mã tem dưa này hoặc hệ thống máy chủ đang bận.'
  } finally {
    isLoading.value = false
  }
}

const handleSearch = () => {
  if (inputCode.value.trim()) {
    fetchTrace(inputCode.value.trim())
  }
}

const formatDate = (val?: string | number | null) => {
  if (!val) return '—'
  try {
    const d = typeof val === 'number' ? new Date(val) : new Date(val)
    if (isNaN(d.getTime())) return String(val)
    const day = String(d.getDate()).padStart(2, '0')
    const m = String(d.getMonth() + 1).padStart(2, '0')
    const y = d.getFullYear()
    return `${day}/${m}/${y}`
  } catch {
    return String(val)
  }
}

const formatDateTime = (val?: string | number | null) => {
  if (!val) return '—'
  try {
    const d = typeof val === 'number' ? new Date(val) : new Date(val)
    if (isNaN(d.getTime())) return String(val)
    const day = String(d.getDate()).padStart(2, '0')
    const m = String(d.getMonth() + 1).padStart(2, '0')
    const y = String(d.getFullYear()).slice(-2)
    const hh = String(d.getHours()).padStart(2, '0')
    const mm = String(d.getMinutes()).padStart(2, '0')
    return `${day}/${m}/${y} ${hh}:${mm}`
  } catch {
    return String(val)
  }
}

const formatCertYear = (val?: string | number | null) => {
  if (!val) return '—'
  try {
    const d = typeof val === 'number' ? new Date(val) : new Date(val)
    return isNaN(d.getTime()) ? '—' : String(d.getFullYear())
  } catch {
    return '—'
  }
}

const parsedQcResults = computed<Record<string, unknown> | null>(() => {
  const raw = traceData.value?.metrics?.testResults
  if (!raw) return null
  try {
    return JSON.parse(raw) as Record<string, unknown>
  } catch {
    return null
  }
})

const displayVarietyName = computed(() => {
  return traceData.value?.variety?.name || traceData.value?.batch?.varietyName || '—'
})

const displayVarietyCode = computed(() => {
  const c = traceData.value?.variety?.code
  return c ? `Giống ${c}` : ''
})

const displayBatchCode = computed(() => {
  return traceData.value?.batch?.batchCode || currentCode.value || '—'
})

const displayBrix = computed(() => {
  const parsed = parsedQcResults.value?.avgBrix
  const b = typeof parsed === 'number' ? parsed : traceData.value?.metrics?.brix
  return b !== undefined && b !== null ? `${b}°` : '—'
})

const displayWeight = computed(() => {
  const parsed = parsedQcResults.value?.avgWeightKg
  const w = typeof parsed === 'number' ? parsed : traceData.value?.metrics?.avgWeightKg
  return w !== undefined && w !== null ? `${w}` : '—'
})

const displayLocation = computed(() => {
  return traceData.value?.greenhouse?.location || traceData.value?.greenhouse?.name || '—'
})

const displayCertNo = computed(() => {
  const cert = traceData.value?.certificates?.[0]
  return cert?.certNo || cert?.issuer || cert?.certificateType || '—'
})

const displayCertValidYear = computed(() => {
  const cert = traceData.value?.certificates?.[0]
  return formatCertYear(cert?.expiryDate ?? cert?.validTo)
})

const STEP_LABELS: Record<string, string> = {
  SOWING: 'Xuống giống & Ươm mầm',
  GROWTH_MILESTONE: 'Kiểm tra giai đoạn ra lá',
  VINE_TRAINING: 'Quấn dây leo',
  TOPPING_PRUNING: 'Bấm ngọn & Tỉa cành',
  FLOWER_SELECTION: 'Tuyển bông',
  POLLINATION: 'Thụ phấn',
  FRUIT_SELECTION: 'Tuyển trái',
  FRUIT_GROWTH_CHECK: 'Kiểm tra sinh trưởng trái',
  NETTING: 'Lên lưới tạo vân',
  SWEETENING_START: 'Bắt đầu tạo ngọt',
  IRRIGATE: 'Tưới nước nhỏ giọt',
  FERTILIZE_IRRIGATE: 'Bón phân & Chăm sóc dinh dưỡng',
  SPRAY_PESTICIDE: 'Phun thuốc bảo vệ thực vật',
  PRUNE_SHOOTS: 'Tỉa chồi',
  POLLINATION_ISOLATION: 'Ngừng bón phân cách ly (PHI)',
  BRIX_MEASUREMENT: 'Đo độ ngọt Brix',
  START_SAMPLE_TESTING: 'Lấy mẫu kiểm định chất lượng',
  QC: 'Kiểm định chất lượng QC',
  HARVEST: 'Thu hoạch',
  NOTE: 'Ghi chú canh tác',
}

const IGNORED_SYSTEM_EVENTS = new Set([
  'EVENT_APPROVED',
  'EVENT_REJECTED',
  'TASK_ASSIGNED',
])

const getStepTitle = (eventType?: string) => {
  if (!eventType) return 'Ghi nhận canh tác'
  const key = eventType.toUpperCase()
  return (
    STEP_LABELS[key] ||
    (EVENT_TYPE_LABELS as Record<string, string | undefined>)[key] ||
    eventType
  )
}

const resolveEventDate = (ev: TimelineEvent): string => {
  if (ev.eventData) {
    try {
      const parsed = JSON.parse(ev.eventData) as { occurredAt?: unknown }
      const rawOccurredAt = parsed?.occurredAt
      if (
        (typeof rawOccurredAt === 'number' || typeof rawOccurredAt === 'string') &&
        rawOccurredAt !== ''
      ) {
        const formatted = formatDate(rawOccurredAt)
        if (formatted !== '—') return formatted
      }
    } catch {
      // fallback to recordedAt
    }
  }
  return formatDate(ev.recordedAt)
}

const growthSteps = computed(() => {
  const events = (traceData.value?.timeline || []).filter(
    (ev) => !IGNORED_SYSTEM_EVENTS.has((ev.eventType || '').toUpperCase()),
  )
  return events.map((ev: TimelineEvent, idx: number) => ({
    id: ev.seq ?? idx + 1,
    step: idx + 1,
    title: getStepTitle(ev.eventType),
    date: resolveEventDate(ev),
  }))
})

const displayBlockNumber = computed(() => {
  const num = verifyData.value?.blockNumber ?? traceData.value?.blockchain?.blockNumber
  return num ? `#${num.toLocaleString('en-US')}` : '—'
})

const displayAnchoredTime = computed(() => {
  const time = verifyData.value?.anchoredAt || traceData.value?.blockchain?.anchoredAt
  return time ? formatDateTime(time) : '—'
})

const fullTxHash = computed(
  () =>
    traceData.value?.blockchain?.publicTxHash ||
    verifyData.value?.blockchainTxHash ||
    verifyData.value?.txHash ||
    traceData.value?.blockchain?.blockchainTxHash ||
    traceData.value?.blockchain?.txHash ||
    '—',
)

/**
 * Hash dài 66 ký tự: hiển thị rút gọn `0x3341…92f3` để không bị bẻ dòng giữa
 * chừng (trước đây ký tự cuối rơi xuống dòng một mình). Giá trị đầy đủ vẫn nằm
 * trong `title` và trong liên kết tới Polygonscan.
 */
const displayTxHash = computed(() => {
  const tx = fullTxHash.value
  if (!tx || tx === '—' || tx.length <= 20) return tx
  return `${tx.slice(0, 10)}…${tx.slice(-6)}`
})

const displayExplorerUrl = computed(() => {
  const explicitPublic = traceData.value?.blockchain?.publicExplorerUrl
  if (explicitPublic && /^https?:\/\//i.test(explicitPublic)) {
    return explicitPublic
  }
  const explicit = verifyData.value?.explorerUrl || traceData.value?.blockchain?.explorerUrl
  if (explicit && /^https?:\/\//i.test(explicit)) {
    return explicit
  }
  const chainName = (verifyData.value?.chainName || traceData.value?.blockchain?.chainName || '').toLowerCase()
  const tx = fullTxHash.value
  if (
    tx &&
    tx !== '—' &&
    (Boolean(traceData.value?.blockchain?.publicTxHash) ||
      chainName.includes('polygon') ||
      chainName.includes('amoy'))
  ) {
    return `https://amoy.polygonscan.com/tx/${tx}`
  }
  return ''
})

const isVerifiedMatch = computed(() => {
  return verifyData.value?.result?.toUpperCase() === 'MATCH'
})

const verifyStatusText = computed(() => {
  if (!verifyData.value) return 'Đang cập nhật'
  if (verifyData.value.result?.toUpperCase() === 'MATCH') return 'Khớp 100% (Match)'
  return verifyData.value.result || 'Chưa đối soát'
})

/*
 * Trang công khai này cuộn theo DOCUMENT. Ứng dụng bên trong thì ngược lại:
 * `html, body { overflow: hidden }` và chỉ `.ef-main-content` cuộn. Nếu không
 * mở khoá, phần dưới của trang (chân trang, nửa cuối bảng blockchain) không
 * bao giờ cuộn tới được — đo được: nội dung 998px trong màn 844px.
 */
const SCROLL_CLASS = 'ef-doc-scroll'

const unlockDocumentScroll = () => {
  document.documentElement.classList.add(SCROLL_CLASS)
  document.body.classList.add(SCROLL_CLASS)
}

const relockDocumentScroll = () => {
  document.documentElement.classList.remove(SCROLL_CLASS)
  document.body.classList.remove(SCROLL_CLASS)
}

onMounted(() => {
  unlockDocumentScroll()
  const codeParam = (route.params.code as string) || (route.query.code as string)
  if (codeParam) {
    inputCode.value = codeParam.trim()
    fetchTrace(codeParam.trim())
  }
})

onUnmounted(relockDocumentScroll)

watch(
  () => route.params.code,
  (newCode) => {
    if (newCode && typeof newCode === 'string') {
      inputCode.value = newCode.trim()
      fetchTrace(newCode.trim())
    }
  }
)
</script>

<template>
  <div class="trace-page-bg">
    <div class="trace-mobile-container">
      <header class="app-header">
        <div class="brand-left">
          <div class="brand-avatar">
            <svg viewBox="0 0 24 24" fill="none" class="brand-leaf-icon">
              <path
                d="M12 3C7.03 3 3 7.03 3 12c0 2.22.81 4.25 2.15 5.82L15.82 7.15C14.25 5.81 12.22 3 12 3zm6.85 3.18L8.18 16.85C9.75 18.19 11.78 21 12 21c4.97 0 9-4.03 9-9 0-2.22-.81-4.25-2.15-5.82z"
                fill="currentColor"
              />
            </svg>
          </div>
          <div class="brand-info">
            <div class="brand-name-row">
              <span class="brand-title">EcoFarm</span>
              <svg viewBox="0 0 24 24" fill="currentColor" class="verify-check-icon">
                <path d="M12 2C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm-2 15l-5-5 1.41-1.41L10 14.17l6.59-6.59L18 9l-8 8z" />
              </svg>
            </div>
            <span class="brand-sub">MELON ORIGIN PASS</span>
          </div>
        </div>

        <div class="brand-actions">
          <span class="pass-status-pill">
            <svg viewBox="0 0 24 24" fill="currentColor" class="pass-shield-icon">
              <path d="M12 1L3 5v6c0 5.55 3.84 10.74 9 12 5.16-1.26 9-6.45 9-12V5l-9-4zm-2 16l-4-4 1.41-1.41L10 14.17l6.59-6.59L18 9l-8 8z" />
            </svg>
            Minh bạch chuỗi
          </span>
          <button
            v-if="isLoggedIn"
            type="button"
            class="trace-logout-btn"
            :disabled="isLoggingOut"
            @click="logout()"
          >
            {{ isLoggingOut ? 'Đang thoát...' : 'Đăng xuất' }}
          </button>
        </div>
      </header>

      <div v-if="errorMessage" class="error-banner">
        <span>{{ errorMessage }}</span>
        <button type="button" class="btn-retry" @click="handleSearch">Thử lại</button>
      </div>

      <main class="page-content">
        <div v-if="!currentCode && !isLoading" class="search-box-card">
          <div class="search-box-title">Tra cứu nguồn gốc dưa lưới</div>
          <div class="search-input-group">
            <input
              v-model="inputCode"
              type="text"
              placeholder="Nhập mã lô hoặc mã tem (VD: DL-NM01-141126)..."
              class="search-input"
              @keyup.enter="handleSearch"
            />
            <button
              type="button"
              class="btn-search-main"
              :disabled="isLoading || !inputCode.trim()"
              @click="handleSearch"
            >
              Tra cứu
            </button>
          </div>
        </div>

        <article class="hero-product-card">
          <div class="hero-top-badge-row">
            <div class="verified-badge-pill">
              <svg viewBox="0 0 24 24" fill="currentColor" class="badge-check-svg">
                <path d="M12 2C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm-2 15l-5-5 1.41-1.41L10 14.17l6.59-6.59L18 9l-8 8z" />
              </svg>
              <span>{{ isVerifiedMatch ? 'Đã xác thực nguồn gốc' : 'Nguồn gốc chuẩn EcoFarm' }}</span>
            </div>
            <span class="active-status-tag">{{ batchStatusLabel }}</span>
          </div>

          <div class="hero-details">
            <h1 class="melon-title">{{ displayVarietyName }}</h1>
            <div class="melon-meta">
              <span class="meta-batch">Mã lô: <strong>{{ displayBatchCode }}</strong></span>
              <template v-if="displayVarietyCode">
                <span class="meta-dot">•</span>
                <span class="meta-seed">{{ displayVarietyCode }}</span>
              </template>
            </div>

            <div class="metrics-grid">
              <div class="metric-box">
                <span class="metric-label">ĐỘ NGỌT BRIX</span>
                <div class="metric-value-row">
                  <span class="metric-number text-blue">{{ displayBrix }}</span>
                  <span v-if="displayBrix !== '—'" class="metric-unit text-blue">Bx</span>
                </div>
                <span class="metric-desc">Đạt chuẩn xuất khẩu</span>
              </div>

              <div class="metric-box">
                <span class="metric-label">CÂN NẶNG</span>
                <div class="metric-value-row">
                  <span class="metric-number text-dark">{{ displayWeight }}</span>
                  <span v-if="displayWeight !== '—'" class="metric-unit text-dark">kg</span>
                </div>
                <span class="metric-desc">Chuẩn quả tuyển chọn</span>
              </div>
            </div>

            <div class="farm-location-row">
              <svg viewBox="0 0 24 24" fill="#64748b" class="row-icon">
                <path d="M12 3L2 12h3v8h14v-8h3L12 3zm0 4.5l5 4.5h-2v6h-6v-6H7l5-4.5z" />
              </svg>
              <span class="farm-name">{{ displayLocation }}</span>
            </div>

            <button type="button" class="vietgap-cert-row" @click="showCertModal = true">
              <div class="cert-left">
                <svg viewBox="0 0 24 24" fill="currentColor" class="cert-shield-icon">
                  <path d="M12 1L3 5v6c0 5.55 3.84 10.74 9 12 5.16-1.26 9-6.45 9-12V5l-9-4zm-2 16l-4-4 1.41-1.41L10 14.17l6.59-6.59L18 9l-8 8z" />
                </svg>
                <span class="cert-text">
                  Chứng nhận VietGAP <strong>#{{ displayCertNo }}</strong>
                </span>
              </div>
              <span class="cert-valid-tag">Hiệu lực {{ displayCertValidYear }}</span>
            </button>
          </div>
        </article>

        <section class="growth-journey-card">
          <div class="journey-header">
            <div class="journey-title-wrap">
              <h2 class="journey-heading">Hành Trình Sinh Trưởng</h2>
              <p class="journey-sub">
                {{ growthSteps.length > 0 ? `${growthSteps.length} giai đoạn chăm sóc minh bạch tại nhà màng` : 'Nhật ký chăm sóc minh bạch tại nhà màng' }}
              </p>
            </div>
            <svg viewBox="0 0 24 24" class="journey-header-leaf" aria-hidden="true">
              <path
                d="M12 3C7.03 3 3 7.03 3 12c0 2.22.81 4.25 2.15 5.82L15.82 7.15C14.25 5.81 12.22 3 12 3zm6.85 3.18L8.18 16.85C9.75 18.19 11.78 21 12 21c4.97 0 9-4.03 9-9 0-2.22-.81-4.25-2.15-5.82z"
              />
            </svg>
          </div>

          <div v-if="growthSteps.length > 0" class="steps-timeline">
            <div v-for="st in growthSteps" :key="st.id" class="timeline-step-item">
              <div class="step-meta-head">
                <div class="step-title-left">
                  <span class="step-badge-num">{{ st.step }}</span>
                  <span class="step-name">{{ st.title }}</span>
                </div>
                <span class="step-date">{{ st.date }}</span>
              </div>
            </div>
          </div>
          <div v-else class="empty-timeline-hint">
            <span>Chưa ghi nhận nhật ký canh tác cho lô này.</span>
          </div>
        </section>

        <section class="blockchain-card">
          <button
            type="button"
            class="blockchain-accordion-btn"
            @click="isBlockchainOpen = !isBlockchainOpen"
          >
            <div class="btn-inner-left">
              <svg viewBox="0 0 24 24" fill="currentColor" class="bc-shield-icon">
                <path d="M12 1L3 5v6c0 5.55 3.84 10.74 9 12 5.16-1.26 9-6.45 9-12V5l-9-4zm-2 16l-4-4 1.41-1.41L10 14.17l6.59-6.59L18 9l-8 8z" />
              </svg>
              <span>Xác thực dữ liệu Blockchain</span>
            </div>
            <svg
              viewBox="0 0 24 24"
              fill="currentColor"
              class="arrow-icon"
              :class="{ rotated: isBlockchainOpen }"
            >
              <path d="M7.41 8.59L12 13.17l4.59-4.58L18 10l-6 6-6-6 1.41-1.41z" />
            </svg>
          </button>

          <div v-show="isBlockchainOpen" class="blockchain-body">
            <div class="verify-status-row">
              <span class="status-title-label">TRẠNG THÁI KIỂM TRA</span>
              <span class="status-match-badge" :class="{ 'status-badge-pending': !isVerifiedMatch }">
                <svg v-if="isVerifiedMatch" viewBox="0 0 24 24" fill="currentColor" class="check-tiny">
                  <path d="M9 16.17L4.83 12l-1.42 1.41L9 19 21 7l-1.41-1.41z" />
                </svg>
                {{ verifyStatusText }}
              </span>
            </div>

            <div class="bc-meta-row">
              <div class="bc-meta-col">
                <span class="meta-label-dim">Số khối:</span>
                <span class="meta-val-bold">{{ displayBlockNumber }}</span>
              </div>
              <div class="bc-meta-col text-end">
                <span class="meta-label-dim">Thời điểm:</span>
                <span class="meta-val-bold">{{ displayAnchoredTime }}</span>
              </div>
            </div>

            <div class="bc-tx-row">
              <span class="meta-label-dim">TxHash Polygon:</span>
              <div class="d-flex align-items-center flex-wrap gap-2">
                <a
                  v-if="displayExplorerUrl"
                  :href="displayExplorerUrl"
                  target="_blank"
                  rel="noopener noreferrer"
                  class="tx-link-text"
                  :title="fullTxHash"
                >
                  {{ displayTxHash }}
                  <span class="tx-open-hint">Xem trên Polygonscan ↗</span>
                </a>
                <span v-else class="tx-link-text text-muted" :title="fullTxHash">{{ displayTxHash }}</span>
              </div>
            </div>
          </div>
        </section>

        <footer class="consumer-footer">
          <div class="footer-divider"></div>
          <div class="footer-center">
            <div class="footer-title-row">
              <svg viewBox="0 0 24 24" fill="currentColor" class="footer-shield-svg">
                <path d="M12 1L3 5v6c0 5.55 3.84 10.74 9 12 5.16-1.26 9-6.45 9-12V5l-9-4zm-2 16l-4-4 1.41-1.41L10 14.17l6.59-6.59L18 9l-8 8z" />
              </svg>
              <span class="footer-title">CHỨNG NHẬN NLU ECOFARM</span>
            </div>
            <p class="footer-desc">
              Bảo hộ dữ liệu chuỗi cung ứng nông sản thông minh. Quét mã QR chính hãng để ngăn chặn hàng giả.
            </p>
            <p class="footer-copyright">
              © 2026 NLU EcoFarm Project. All rights reserved.
            </p>
          </div>
        </footer>
      </main>
    </div>

    <div v-if="showCertModal" class="modal-overlay" @click.self="showCertModal = false">
      <div class="modal-card">
        <div class="modal-head">
          <h3 class="modal-title">Giấy chứng nhận VietGAP</h3>
          <button type="button" class="btn-close-modal" @click="showCertModal = false">✕</button>
        </div>
        <div class="modal-body">
          <div class="cert-card-badge-preview">
            <svg viewBox="0 0 24 24" fill="currentColor" class="cert-modal-shield">
              <path d="M12 1L3 5v6c0 5.55 3.84 10.74 9 12 5.16-1.26 9-6.45 9-12V5l-9-4zm-2 16l-4-4 1.41-1.41L10 14.17l6.59-6.59L18 9l-8 8z" />
            </svg>
            <div class="cert-badge-headline">TIÊU CHUẨN VIETGAP CHÍNH THỨC</div>
            <div class="cert-badge-sub">Mã số: {{ displayCertNo }}</div>
          </div>
          <div class="modal-cert-meta">
            <p><strong>Mã chứng nhận:</strong> {{ displayCertNo }}</p>
            <p><strong>Loại chứng nhận:</strong> VietGAP Trồng trọt dưa lưới</p>
            <p><strong>Hiệu lực đến:</strong> Năm {{ displayCertValidYear }}</p>
            <p><strong>Đơn vị xác thực:</strong> NLU EcoFarm Smart Agriculture</p>
          </div>
        </div>
      </div>
    </div>

  </div>
</template>

<style scoped>
/* Public trace page — the consumer view of the same record.
   One column, generous type, no blue/green mix, no decorative shadow. */

.trace-page-bg {
  min-height: 100vh;
  display: flex;
  justify-content: center;
  background: var(--ground);
  color: var(--ink-900);
  font-family: var(--font-sans);
}

.trace-mobile-container {
  width: 100%;
  max-width: 460px;
  min-height: 100vh;
  display: flex;
  flex-direction: column;
  background: var(--surface);
}

@media (min-width: 768px) {
  .trace-mobile-container {
    max-width: 520px;
    margin: 24px auto;
    min-height: calc(100vh - 48px);
    border: 1px solid var(--line);
    border-radius: var(--r-xl);
    overflow: hidden;
  }
}

.app-header {
  position: sticky;
  top: 0;
  z-index: 30;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 12px 16px;
  background: var(--surface);
  border-bottom: 1px solid var(--line);
}

.brand-left {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}

.brand-avatar {
  display: grid;
  place-items: center;
  width: 34px;
  height: 34px;
  border-radius: 9px;
  background: var(--brand-600);
  color: #fff;
  flex: 0 0 auto;
}

.brand-leaf-icon {
  width: 18px;
  height: 18px;
  fill: currentColor;
}

.brand-info {
  display: flex;
  flex-direction: column;
  min-width: 0;
}

.brand-name-row {
  display: flex;
  align-items: center;
  gap: 5px;
}

.brand-title {
  font-size: 0.9375rem;
  font-weight: 600;
  letter-spacing: -0.01em;
  line-height: 1.2;
}

.verify-check-icon {
  width: 13px;
  height: 13px;
  fill: var(--brand-500);
}

.brand-sub {
  font-size: 0.6875rem;
  font-weight: 600;
  letter-spacing: 0.09em;
  color: var(--ink-500);
}

.brand-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex: 0 0 auto;
}

.trace-logout-btn {
  padding: 4px 10px;
  border: 1px solid var(--line);
  border-radius: 999px;
  background: var(--surface);
  color: var(--ink-700);
  font-size: 0.6875rem;
  font-weight: 600;
  cursor: pointer;
  white-space: nowrap;
}

.trace-logout-btn:hover:not(:disabled) {
  border-color: var(--danger);
  color: var(--danger);
}

.pass-status-pill {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 4px 9px;
  border: 1px solid var(--brand-100);
  border-radius: 999px;
  background: var(--brand-050);
  color: var(--brand-700);
  font-size: 0.6875rem;
  font-weight: 600;
  white-space: nowrap;
}

.pass-shield-icon {
  width: 12px;
  height: 12px;
  fill: currentColor;
}

.error-banner {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin: 12px 16px 0;
  padding: 10px 12px;
  border: 1px solid #f0d2cf;
  border-radius: var(--r-md);
  background: var(--bad-050);
  color: var(--bad-700);
  font-size: 0.8125rem;
}

.btn-retry {
  padding: 4px 10px;
  border: 1px solid #e0b6b2;
  border-radius: var(--r-xs);
  background: var(--surface);
  color: var(--bad-700);
  font-size: var(--fs-xs);
  font-weight: 600;
  cursor: pointer;
}

.page-content {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 0;
  padding: 0 16px 16px;
}

/* Search --------------------------------------------------------------- */

.search-box-card {
  padding: 16px 0;
  border-bottom: 1px solid var(--line);
}

.search-box-title {
  margin-bottom: 8px;
  font-size: 0.8125rem;
  font-weight: 600;
  color: var(--ink-700);
}

.search-input-group {
  display: flex;
  gap: 8px;
}

.search-input {
  flex: 1;
  min-width: 0;
  padding: 9px 12px;
  border: 1px solid var(--line-strong);
  border-radius: var(--r-sm);
  background: var(--surface);
  color: var(--ink-900);
  font-size: 0.875rem;
  outline: none;
}

.search-input::placeholder {
  color: var(--ink-500);
}

.search-input:focus {
  border-color: var(--brand-500);
  box-shadow: 0 0 0 3px rgb(27 122 75 / 0.14);
}

.btn-search-main {
  padding: 9px 16px;
  border: 0;
  border-radius: var(--r-sm);
  background: var(--brand-600);
  color: #fff;
  font-size: 0.8125rem;
  font-weight: 600;
  cursor: pointer;
  white-space: nowrap;
}

.btn-search-main:hover:not(:disabled) {
  background: var(--brand-700);
}

.btn-search-main:disabled {
  background: var(--surface-3);
  color: var(--ink-500);
  cursor: not-allowed;
}

/* Hero ----------------------------------------------------------------- */

.hero-product-card {
  padding: 16px 0;
  border-bottom: 1px solid var(--line);
}

.hero-top-badge-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 12px;
}

.verified-badge-pill {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 4px 9px;
  border: 1px solid var(--brand-100);
  border-radius: 999px;
  background: var(--brand-050);
  color: var(--brand-700);
  font-size: 0.6875rem;
  font-weight: 600;
}

.badge-check-svg {
  width: 13px;
  height: 13px;
  fill: currentColor;
}

.active-status-tag {
  padding: 4px 8px;
  border: 1px solid var(--line);
  border-radius: var(--r-xs);
  background: var(--surface-3);
  color: var(--ink-500);
  font-family: var(--font-mono);
  font-size: 0.6875rem;
  font-weight: 600;
  letter-spacing: 0.02em;
}

.hero-details {
  display: flex;
  flex-direction: column;
}

.melon-title {
  margin: 0 0 4px;
  font-size: 1.375rem;
  font-weight: 600;
  letter-spacing: -0.02em;
  color: var(--ink-900);
}

.melon-meta {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
  margin-bottom: 14px;
  font-size: 0.8125rem;
  color: var(--ink-500);
}

.meta-batch strong {
  color: var(--ink-900);
  font-family: var(--font-mono);
  font-size: 0.8125rem;
}

.meta-dot {
  color: var(--ink-500);
}

.metrics-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px;
  margin-bottom: 14px;
}

.metric-box {
  padding: 10px 12px;
  border-radius: var(--r-sm);
  background: var(--surface-2);
}

.metric-label {
  display: block;
  font-size: 0.6875rem;
  font-weight: 600;
  letter-spacing: 0.06em;
  text-transform: uppercase;
  color: var(--ink-500);
}

.metric-value-row {
  display: flex;
  align-items: baseline;
  gap: 3px;
  margin: 2px 0;
}

.metric-number {
  font-size: 1.5rem;
  font-weight: 600;
  letter-spacing: -0.02em;
  line-height: 1.1;
  font-variant-numeric: tabular-nums;
}

.metric-unit {
  font-size: var(--fs-xs);
  font-weight: 500;
  color: var(--ink-500);
}

.metric-desc {
  display: block;
  font-size: 0.6875rem;
  color: var(--ink-500);
}

.text-blue {
  color: var(--brand-700);
}

.text-dark {
  color: var(--ink-900);
}

.farm-location-row {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 9px 0;
  border-top: 1px solid var(--line);
  font-size: 0.8125rem;
  color: var(--ink-700);
}

.row-icon {
  width: 15px;
  height: 15px;
  fill: var(--ink-400);
  flex: 0 0 auto;
}

.farm-name {
  min-width: 0;
}

.vietgap-cert-row {
  display: flex;
  width: 100%;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 10px 12px;
  border: 1px solid var(--brand-100);
  border-radius: var(--r-md);
  background: var(--brand-050);
  font: inherit;
  text-align: left;
  cursor: pointer;
}

.vietgap-cert-row:hover {
  border-color: var(--brand-300);
}

.cert-left {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.cert-shield-icon {
  width: 15px;
  height: 15px;
  fill: var(--brand-600);
  flex: 0 0 auto;
}

.cert-text {
  font-size: 0.8125rem;
  color: var(--brand-800);
}

.cert-text strong {
  font-weight: 600;
}

.cert-valid-tag {
  font-size: 0.6875rem;
  color: var(--brand-700);
  white-space: nowrap;
}

/* Journey -------------------------------------------------------------- */

.growth-journey-card {
  padding: 16px 0;
  border-bottom: 1px solid var(--line);
}

.journey-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 10px;
  margin-bottom: 12px;
}

.journey-heading {
  margin: 0;
  font-size: 1rem;
  font-weight: 600;
  letter-spacing: -0.01em;
}

.journey-sub {
  margin: 2px 0 0;
  font-size: var(--fs-xs);
  color: var(--ink-500);
}

.journey-header-leaf {
  width: 18px;
  height: 18px;
  fill: var(--brand-300);
  flex: 0 0 auto;
}

.steps-timeline {
  position: relative;
  display: flex;
  flex-direction: column;
  padding-left: 18px;
}

.steps-timeline::before {
  content: '';
  position: absolute;
  left: 6px;
  top: 8px;
  bottom: 8px;
  width: 1px;
  background: var(--line);
}

.timeline-step-item {
  position: relative;
  padding: 8px 0 10px;
}

.timeline-step-item::before {
  content: '';
  position: absolute;
  left: -15px;
  top: 14px;
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: var(--brand-500);
  box-shadow: 0 0 0 2px var(--brand-050);
}

.step-meta-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
}

.step-title-left {
  display: flex;
  align-items: center;
  gap: 7px;
  min-width: 0;
}

.step-badge-num {
  display: grid;
  place-items: center;
  width: 18px;
  height: 18px;
  border-radius: 50%;
  background: var(--surface-3);
  color: var(--ink-500);
  font-size: 0.6875rem;
  font-weight: 600;
  flex: 0 0 auto;
}

.step-name {
  font-size: 0.8125rem;
  font-weight: 600;
  color: var(--ink-900);
}

.step-date {
  font-size: 0.6875rem;
  color: var(--ink-500);
  white-space: nowrap;
}

.empty-timeline-hint {
  padding: 12px;
  border: 1px dashed var(--line-strong);
  border-radius: var(--r-md);
  font-size: 0.8125rem;
  color: var(--ink-500);
  text-align: center;
}

/* Blockchain ----------------------------------------------------------- */

.blockchain-card {
  padding-top: 8px;
}

.blockchain-accordion-btn {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  width: 100%;
  padding: 12px 16px;
  border: 0;
  background: transparent;
  font: inherit;
  font-size: 0.8125rem;
  font-weight: 600;
  color: var(--ink-900);
  cursor: pointer;
  text-align: left;
}

.blockchain-accordion-btn:hover {
  background: var(--surface-2);
}

.btn-inner-left {
  display: flex;
  align-items: center;
  gap: 7px;
}

.bc-shield-icon {
  width: 15px;
  height: 15px;
  fill: var(--brand-600);
}

.arrow-icon {
  width: 16px;
  height: 16px;
  fill: var(--ink-400);
  transition: transform 0.18s var(--ease-out);
}

.arrow-icon.rotated {
  transform: rotate(180deg);
}

.blockchain-body {
  padding: 0 16px 14px;
  border-top: 1px solid var(--line);
}

.verify-status-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 10px 0;
}

.status-title-label {
  font-size: 0.6875rem;
  font-weight: 600;
  letter-spacing: 0.06em;
  color: var(--ink-500);
}

.status-match-badge {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 4px 8px;
  border: 1px solid #c7e7dd;
  border-radius: 999px;
  background: var(--ok-050);
  color: var(--ok-700);
  font-size: 0.6875rem;
  font-weight: 600;
}

.status-badge-pending {
  border-color: #efdcc0;
  background: var(--warn-050);
  color: var(--warn-700);
}

.check-tiny {
  width: 11px;
  height: 11px;
  fill: currentColor;
}

.bc-meta-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding-top: 8px;
  border-top: 1px solid var(--line);
}

.bc-meta-col {
  display: flex;
  flex-direction: column;
}

.meta-label-dim {
  font-size: 0.75rem;
  color: var(--ink-700);
}

.meta-val-bold {
  font-size: var(--fs-xs);
  font-weight: 600;
  color: var(--ink-900);
}

.bc-tx-row {
  display: flex;
  align-items: baseline;
  gap: 6px;
  margin-top: 8px;
  font-size: 0.6875rem;
}

.tx-link-text {
  font-family: var(--font-mono);
  color: var(--brand-600);
  overflow-wrap: anywhere;
}

.text-muted {
  color: var(--ink-500) !important;
}

.text-end {
  text-align: right;
}

/* Footer --------------------------------------------------------------- */

.consumer-footer {
  padding: 4px 0 8px;
  text-align: center;
}

.footer-divider {
  height: 1px;
  background: var(--line);
  margin-bottom: 14px;
}

.footer-center {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
}

.footer-title-row {
  display: flex;
  align-items: center;
  gap: 6px;
}

.footer-shield-svg {
  width: 13px;
  height: 13px;
  fill: var(--brand-500);
}

.footer-title {
  font-size: 0.6875rem;
  font-weight: 600;
  letter-spacing: 0.07em;
  color: var(--ink-500);
}

.footer-desc {
  max-width: 34ch;
  margin: 0;
  font-size: 0.75rem;
  line-height: 1.55;
  color: var(--ink-700);
}

.footer-copyright {
  margin: 0;
  font-size: 0.6875rem;
  color: var(--ink-500);
}

/* Certificate modal ---------------------------------------------------- */

.modal-overlay {
  position: fixed;
  inset: 0;
  z-index: 1000;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 16px;
  background: rgb(13 26 20 / 0.45);
}

.modal-card {
  width: 100%;
  max-width: 380px;
  max-height: 86vh;
  overflow-y: auto;
  border-radius: var(--r-lg);
  background: var(--surface);
  box-shadow: var(--shadow-pop);
}

.modal-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: var(--space-3) var(--space-4);
  border-bottom: 1px solid var(--line);
}

.modal-title {
  margin: 0;
  font-size: 0.9375rem;
  font-weight: 600;
}

.btn-close-modal {
  width: 28px;
  height: 28px;
  border: 1px solid var(--line);
  border-radius: var(--r-xs);
  background: var(--surface);
  color: var(--ink-500);
  font-size: 0.8125rem;
  cursor: pointer;
}

.btn-close-modal:hover {
  background: var(--surface-3);
  color: var(--ink-900);
}

.modal-body {
  padding: 16px;
}

.cert-card-badge-preview {
  padding: var(--space-3);
  border: 1px solid var(--brand-100);
  border-radius: var(--r-md);
  background: var(--brand-050);
  text-align: center;
}

.cert-modal-shield {
  width: 26px;
  height: 26px;
  fill: var(--brand-600);
}

.cert-badge-headline {
  margin-top: 6px;
  font-size: 0.6875rem;
  font-weight: 600;
  letter-spacing: 0.05em;
  color: var(--brand-800);
}

.cert-badge-sub {
  margin-top: 2px;
  font-size: 0.8125rem;
  color: var(--brand-700);
}

.modal-cert-meta {
  margin-top: 14px;
  font-size: 0.8125rem;
  color: var(--ink-700);
}

.modal-cert-meta p {
  margin: 0 0 6px;
}

.modal-cert-meta strong {
  color: var(--ink-900);
}

/* ======================================================================
   Responsive: tablet & desktop
   ----------------------------------------------------------------------
   Trước đây trang chỉ có một cột 460px ở mọi bề ngang, nên trên laptop
   1440px có tới ~55% màn hình là nền trống và các chuỗi hash dài bị bẻ
   dòng trong hộp hẹp. Nay:
     • ≥768px  : khung rộng 720px, mỗi khối thành một "panel" có viền —
                 vẫn một cột vì đây là trang khách hàng quét QR trên máy
                 tính bảng.
     • ≥1200px : khung 1080px, chia 2 cột: trái = sản phẩm + xác thực
                 blockchain, phải = hành trình sinh trưởng. Nội dung dùng
                 hết bề ngang thay vì bỏ trống hai bên.
   ====================================================================== */

@media (min-width: 768px) {
  .trace-mobile-container {
    max-width: 720px;
  }

  .page-content {
    padding: 0 24px 24px;
    gap: 16px;
  }

  /* Mỗi khối là một panel riêng: viền + bo góc + đệm, bỏ đường kẻ chân. */
  .hero-product-card,
  .growth-journey-card,
  .blockchain-card {
    padding: 20px;
    border: 1px solid var(--line);
    border-bottom: 1px solid var(--line);
    border-radius: var(--r-lg);
    background: var(--surface);
  }

  .blockchain-card {
    padding-top: 20px;
  }

  .metrics-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 14px;
  }

  .metric-number {
    font-size: 1.75rem;
  }

  .search-box-card {
    margin-top: 16px;
    border: 1px solid var(--line);
    border-radius: var(--r-lg);
    background: var(--surface);
    padding: 16px 20px;
  }
}

/* Máy tính bảng nằm ngang (1024–1199px) đã đủ chỗ cho một cột rộng hơn:
   khung 720px để lại gần 300px nền trống hai bên. */
@media (min-width: 1000px) and (max-width: 1199.98px) {
  .trace-mobile-container {
    max-width: 880px;
  }
}

@media (min-width: 1200px) {
  .trace-mobile-container {
    max-width: 1080px;
  }
  .page-content {
    display: grid;
    grid-template-columns: minmax(0, 1.12fr) minmax(0, 1fr);
    align-items: start;
    gap: 20px;
    padding: 0 28px 28px;
  }

  .search-box-card {
    grid-column: 1 / -1;
    margin-top: 20px;
  }

  /* Bố cục: trái = sản phẩm + hành trình (nội dung chính), phải = khối xác
     thực blockchain (nội dung tra cứu sâu, đứng riêng một cột cho dễ đọc). */
  .hero-product-card {
    grid-column: 1;
    grid-row: 2;
  }

  .growth-journey-card {
    grid-column: 2;
    grid-row: 2;
    align-self: stretch;
  }

  /* Blockchain xuống dưới, trải hết bề ngang: chuỗi hash 66 ký tự nằm gọn một
     dòng, và cột trái/phải phía trên không còn mảng trống lệch nhau. */
  .blockchain-card {
    grid-column: 1 / -1;
    grid-row: 3;
  }

  .consumer-footer {
    grid-column: 1 / -1;
    grid-row: 4;
  }

  .melon-title {
    font-size: 1.75rem;
  }

  /* Cột trái rộng hơn: 2 chỉ số đứng cạnh nhau đọc tốt hơn, không cần đổi. */
  .metric-box {
    padding: 14px 16px;
  }
}

@media (min-width: 1440px) {
  .trace-mobile-container {
    max-width: 1160px;
  }

  .page-content {
    grid-template-columns: minmax(0, 1.2fr) minmax(0, 1fr);
  }
}

/* Gợi ý mở explorer đi kèm hash rút gọn — chỉ hiện từ tablet trở lên để dòng
   TxHash trên điện thoại vẫn gọn một hàng. */
.tx-open-hint {
  display: none;
  margin-left: 8px;
  font-size: 0.75rem;
  font-weight: 600;
  color: var(--brand-700);
  white-space: nowrap;
}

@media (min-width: 768px) {
  .tx-open-hint {
    display: inline;
  }

  .bc-tx-row {
    flex-wrap: wrap;
    row-gap: 4px;
  }
}
</style>

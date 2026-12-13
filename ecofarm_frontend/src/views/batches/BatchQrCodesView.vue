<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useQuery, useQueryClient } from '@tanstack/vue-query'
import PageHeader from '@/components/common/PageHeader.vue'
import EfFocusStrip from '@/components/common/EfFocusStrip.vue'
import EfPagination from '@/components/common/EfPagination.vue'
import Modal from '@/components/common/Modal.vue'
import SoftBadge from '@/components/common/SoftBadge.vue'
import QrExportHistoryModal from '@/components/batch/QrExportHistoryModal.vue'
import { batchService } from '@/api/services/batch.service'
import { useBatchQuery } from '@/composables/useBatches'
import { useUserStore } from '@/stores'
import { useToast } from '@/composables/useToast'
import { describeProblem } from '@/api/problem'
import { STATUS_META } from '@/api/types/batch'

/**
 * Danh sách mã QR đã tạo của một lô (1 tem = 1 đơn vị đóng gói).
 *
 * Đây là màn hình để trả lời "lô này đã phát hành những mã nào?" và là nơi DUY NHẤT
 * tạo thêm tem khi phát sinh (bán thêm trái, tem hỏng…) — trước đây API tạo thêm tem
 * đã có nhưng không màn hình nào gọi tới.
 */
const route = useRoute()
const router = useRouter()
const userStore = useUserStore()
const toast = useToast()
const queryClient = useQueryClient()

const batchId = computed(() => Number(route.params.id) || 0)
const batchIdRef = computed(() => batchId.value)

const { data: batch } = useBatchQuery(batchIdRef)

const page = ref(0)
const size = ref(20)
const keyword = ref('')

const { data, isLoading, isError, error, refetch } = useQuery({
  queryKey: ['qr-codes-page', batchId, page, size, keyword],
  queryFn: () =>
    batchService.listQrCodesPage(batchId.value, {
      page: page.value,
      size: size.value,
      keyword: keyword.value.trim() || undefined,
    }),
  enabled: computed(() => batchId.value > 0),
})

const items = computed(() => data.value?.page.content ?? [])
const total = computed(() => data.value?.page.totalElements ?? 0)
const status = computed(() => (batch.value ? STATUS_META[batch.value.status] : null))

let searchTimer: ReturnType<typeof setTimeout> | undefined
watch(keyword, () => {
  clearTimeout(searchTimer)
  searchTimer = setTimeout(() => {
    page.value = 0
  }, 300)
})

const changePage = (value: number) => {
  page.value = value
}
const changeSize = (value: number) => {
  size.value = value
  page.value = 0
}

/** Chỉ bộ phận đóng gói được tạo thêm tem (backend chặn bằng @RequireRoles). */
const canAddCodes = computed(() => (userStore.user?.role ?? []).includes('PACKER'))

/* ------------------------------------------------------- tạo thêm mã tem */

const extraOpen = ref(false)
const extraCount = ref(5)
const extraReason = ref('')
const extraError = ref('')
const saving = ref(false)

const openExtra = () => {
  extraCount.value = 5
  extraReason.value = ''
  extraError.value = ''
  extraOpen.value = true
}

const submitExtra = async () => {
  if (saving.value) return
  extraError.value = ''
  if (!Number.isInteger(extraCount.value) || extraCount.value < 1) {
    extraError.value = 'Số tem thêm phải là số nguyên từ 1 trở lên.'
    return
  }
  if (extraReason.value.trim().length < 5) {
    extraError.value = 'Cần ghi lý do cụ thể (ít nhất 5 ký tự) để lưu vào nhật ký hệ thống.'
    return
  }
  saving.value = true
  try {
    const res = await batchService.generateExtraQrCodes(batchId.value, {
      extraCount: extraCount.value,
      reason: extraReason.value.trim(),
    })
    const body = res.data.data
    toast.success(
      `Đã tạo thêm ${body.addedCount} tem (serial ${body.fromSerial}–${body.toSerial}). Tổng ${body.totalUnitCount} tem.`,
    )
    extraOpen.value = false
    await queryClient.invalidateQueries({ queryKey: ['qr-codes-page', batchId] })
    await refetch()
  } catch (err) {
    extraError.value = describeProblem(err, 'Không tạo được tem mới. Vui lòng thử lại.')
  } finally {
    saving.value = false
  }
}

/* --------------------------------------------------------------- tiện ích */

const historyOpen = ref(false)
const copiedCode = ref<string | null>(null)

const copyCode = async (code: string) => {
  try {
    await navigator.clipboard.writeText(code)
    copiedCode.value = code
    setTimeout(() => (copiedCode.value = null), 1500)
  } catch {
    toast.error('Trình duyệt không cho phép sao chép. Hãy chọn mã và sao chép thủ công.')
  }
}

const formatMoment = (ms: number | null): string => {
  if (!ms) return '—'
  const d = new Date(ms)
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${pad(d.getDate())}/${pad(d.getMonth() + 1)}/${d.getFullYear()} ${pad(d.getHours())}:${pad(d.getMinutes())}`
}

const focus = computed(() => ({
  leadLabel: 'Tem đã tạo',
  leadValue: String(data.value?.totalCodes ?? 0),
  leadHint:
    data.value && data.value.declaredUnitCount > 0
      ? `khai báo ${data.value.declaredUnitCount} tem · serial ${data.value.fromSerial}–${data.value.toSerial}`
      : 'chưa phát hành tem',
  tone: 'tech' as const,
  items: [
    { label: 'Đã in', value: String(data.value?.printedCodes ?? 0) },
    { label: 'Lượt quét tem', value: String(data.value?.totalScans ?? 0) },
  ],
}))

const statusBadge = (value: string | null | undefined) => {
  switch (value) {
    case 'PRINTED':
      return { variant: 'success' as const, label: 'Đã in' }
    case 'SUPERSEDED':
      return { variant: 'muted' as const, label: 'Đã thay thế' }
    default:
      return { variant: 'warning' as const, label: 'Chưa in' }
  }
}

const goPrint = () => {
  router.push({ name: 'batch-activation-detail', params: { id: batchId.value } })
}

onMounted(() => {
  if (!batchId.value) router.replace({ name: 'exported-batches' })
})
</script>

<template>
  <div class="ef-page">
    <PageHeader
      :title="batch?.batchCode ? `Mã QR của lô ${batch.batchCode}` : 'Danh sách mã QR'"
      subtitle="Mỗi tem tương ứng một đơn vị đóng gói. Tạo thêm tem khi phát sinh, có ghi lý do."
      :breadcrumb="['Lô đã xuất kho', 'Mã QR']"
    >
      <template #actions>
        <div class="qr-head-actions">
          <button type="button" class="btn btn-outline-secondary" @click="historyOpen = true">
            Lịch sử in tem
          </button>
          <button type="button" class="btn btn-outline-secondary" @click="goPrint">
            In tem
          </button>
          <button
            v-if="canAddCodes"
            type="button"
            class="btn btn-primary"
            @click="openExtra"
          >
            + Tạo thêm mã
          </button>
        </div>
      </template>
    </PageHeader>

    <div class="qr-meta">
      <RouterLink :to="{ name: 'exported-batches' }" class="ef-back">
        <FontAwesomeIcon icon="arrow-left" aria-hidden="true" /> Lô đã xuất kho
      </RouterLink>
      <SoftBadge v-if="status" :variant="status.tone" :label="status.label" />
    </div>

    <EfFocusStrip
      v-if="!isLoading && !isError"
      :lead-label="focus.leadLabel"
      :lead-value="focus.leadValue"
      :lead-hint="focus.leadHint"
      :items="focus.items"
      :tone="focus.tone"
    />

    <div class="qr-tools">
      <div class="qr-search">
        <FontAwesomeIcon icon="magnifying-glass" class="qr-search__icon" aria-hidden="true" />
        <input
          v-model="keyword"
          class="ef-input qr-search__input"
          type="search"
          placeholder="Tìm theo mã tem hoặc số thứ tự…"
          aria-label="Tìm tem QR"
        />
      </div>
      <span v-if="keyword.trim()" class="qr-count">{{ total }} tem khớp</span>
    </div>

    <div v-if="isError" class="ef-alert ef-alert--danger" role="alert">
      {{ describeProblem(error, 'Không tải được danh sách tem.') }}
      <button type="button" class="btn btn-sm btn-outline-secondary ms-2" @click="refetch()">
        Thử lại
      </button>
    </div>

    <div v-else-if="isLoading" class="ef-skeleton-stack" aria-hidden="true">
      <div v-for="n in 5" :key="n" class="ef-skeleton" style="height: 56px"></div>
    </div>

    <div v-else-if="!items.length" class="ef-empty">
      <div class="ef-empty__icon"><FontAwesomeIcon icon="qrcode" aria-hidden="true" /></div>
      <p class="ef-empty__title">Chưa có tem nào</p>
      <p class="ef-empty__text">
        Tem được tạo khi bấm “In tem” ở bước phát hành, hoặc bấm “Tạo thêm mã” nếu cần in bổ sung.
      </p>
    </div>

    <template v-else>
      <!-- Từ 1200px: bảng -->
      <div class="qr-table">
        <table class="table align-middle">
          <thead>
            <tr>
              <th scope="col">STT</th>
              <th scope="col">Mã tem</th>
              <th scope="col">Trạng thái</th>
              <th scope="col">Lượt quét</th>
              <th scope="col">Ngày kích hoạt</th>
              <th scope="col" class="text-end">Truy xuất</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="item in items" :key="item.qrCode">
              <td class="qr-serial">{{ item.serial }}</td>
              <td>
                <button type="button" class="qr-code" :title="item.qrCode" @click="copyCode(item.qrCode)">
                  {{ item.qrCode }}
                  <span class="qr-code__hint">{{
                    copiedCode === item.qrCode ? 'Đã sao chép' : 'Sao chép'
                  }}</span>
                </button>
              </td>
              <td>
                <SoftBadge
                  :variant="statusBadge(item.status).variant"
                  :label="statusBadge(item.status).label"
                />
              </td>
              <td class="qr-scan">
                {{ item.scanCount ?? 0 }}
                <span v-if="item.lastScannedAt" class="qr-scan__time">{{
                  formatMoment(item.lastScannedAt)
                }}</span>
              </td>
              <td>{{ formatMoment(item.activatedAt) }}</td>
              <td class="text-end">
                <a :href="item.traceUrl" target="_blank" rel="noopener noreferrer" class="qr-open">
                  Mở trang tra cứu
                </a>
              </td>
            </tr>
          </tbody>
        </table>
      </div>

      <!-- Dưới 1200px: thẻ -->
      <div class="qr-cards">
        <article v-for="item in items" :key="item.qrCode" class="ef-mcard">
          <div class="ef-mcard__head">
            <span class="ef-mcard__code">Tem #{{ item.serial }}</span>
            <SoftBadge
              :variant="statusBadge(item.status).variant"
              :label="statusBadge(item.status).label"
            />
          </div>
          <div class="ef-mcard__meta">
            <div><dt>Mã tem</dt><dd class="qr-code-text">{{ item.qrCode }}</dd></div>
            <div>
              <dt>Lượt quét</dt>
              <dd>
                {{ item.scanCount ?? 0 }}
                <span v-if="item.lastScannedAt" class="qr-scan__time">{{
                  formatMoment(item.lastScannedAt)
                }}</span>
              </dd>
            </div>
          </div>
          <div class="ef-mcard__actions">
            <button type="button" class="btn btn-sm btn-outline-secondary" @click="copyCode(item.qrCode)">
              {{ copiedCode === item.qrCode ? 'Đã sao chép' : 'Sao chép mã' }}
            </button>
            <a
              :href="item.traceUrl"
              target="_blank"
              rel="noopener noreferrer"
              class="btn btn-sm btn-outline-secondary"
            >
              Mở tra cứu
            </a>
          </div>
        </article>
      </div>

      <EfPagination
        :page="page"
        :size="size"
        :total="total"
        unit="tem"
        :loading="isLoading"
        @update:page="changePage"
        @update:size="changeSize"
      />
    </template>

    <Modal v-model="extraOpen" title="Tạo thêm tem QR" max-width="520px">
      <p class="qr-modal-hint">
        Tem mới được sinh tiếp số thứ tự và ký bằng khoá của hệ thống. Lý do được ghi vào
        nhật ký để tra cứu sau này.
      </p>

      <label class="ef-label" for="extra-count">Số tem cần thêm</label>
      <input
        id="extra-count"
        v-model.number="extraCount"
        class="ef-input"
        type="number"
        min="1"
        max="10000"
      />

      <label class="ef-label mt-3" for="extra-reason">Lý do</label>
      <textarea
        id="extra-reason"
        v-model="extraReason"
        class="ef-input"
        rows="3"
        maxlength="500"
        placeholder="vd: bán thêm 5 trái cho khách lẻ, tem bị hỏng khi dán…"
      />

      <p v-if="extraError" class="qr-modal-error">{{ extraError }}</p>

      <div class="qr-modal-actions">
        <button type="button" class="btn btn-outline-secondary" @click="extraOpen = false">
          Huỷ
        </button>
        <button type="button" class="btn btn-primary" :disabled="saving" @click="submitExtra">
          {{ saving ? 'Đang tạo…' : `Tạo ${extraCount || 0} tem` }}
        </button>
      </div>
    </Modal>

    <QrExportHistoryModal v-model="historyOpen" :batch-id="batchId" :batch-code="batch?.batchCode" />
  </div>
</template>

<style scoped>
.qr-head-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.qr-head-actions .btn {
  min-height: 40px;
}

.qr-meta {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 8px;
}

.qr-tools {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 12px;
}

.qr-search {
  position: relative;
  flex: 1 1 auto;
  max-width: 420px;
}

.qr-search__icon {
  position: absolute;
  left: 12px;
  top: 50%;
  transform: translateY(-50%);
  font-size: 0.85rem;
  color: var(--ink-400);
  pointer-events: none;
}

.qr-search__input {
  padding-left: 34px;
  min-height: 44px;
}

.qr-count {
  font-size: var(--fs-sm);
  color: var(--ink-600);
}

.qr-table {
  display: none;
  width: 100%;
  padding: 4px 12px;
  border: 1px solid var(--line);
  border-radius: var(--r-lg);
  background: var(--surface);
  overflow-x: auto;
}

.qr-table table {
  width: 100%;
  min-width: 760px;
  margin: 0;
  font-size: var(--fs-sm);
}

.qr-table thead th {
  padding: 12px 10px;
  font-size: var(--fs-xs);
  text-transform: uppercase;
  letter-spacing: 0.04em;
  color: var(--ink-500);
  border-bottom: 1px solid var(--line);
}

.qr-table tbody td {
  padding: 10px;
  border-bottom: 1px solid var(--line);
}

.qr-table tbody tr:last-child td {
  border-bottom: 0;
}

.qr-serial {
  font-variant-numeric: tabular-nums;
  color: var(--ink-600);
  width: 64px;
}

.qr-code {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  /* Vùng bấm của "mã tem + Sao chép": trước đây cao 17px, quá nhỏ để trỏ vào. */
  min-height: 36px;
  padding: 4px 0;
  border: 0;
  background: none;
  font-family: var(--font-mono);
  font-size: 0.8125rem;
  color: var(--ink-900);
  text-align: left;
  overflow-wrap: anywhere;
}

.qr-code__hint {
  font-family: var(--font-sans);
  font-size: var(--fs-xs);
  color: var(--brand-700);
  text-decoration: underline;
  white-space: nowrap;
}

.qr-code-text {
  font-family: var(--font-mono);
  font-size: 0.75rem;
  overflow-wrap: anywhere;
}

.qr-scan__time {
  display: block;
  font-size: var(--fs-xs);
  color: var(--ink-500);
}

.qr-open {
  color: var(--brand-700);
  font-size: var(--fs-sm);
}

.qr-cards {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.ef-mcard__meta dt {
  font-size: var(--fs-xs);
  color: var(--ink-500);
}

.ef-mcard__meta dd {
  margin: 2px 0 0;
  font-size: var(--fs-sm);
}

.ef-mcard__actions {
  display: flex;
  gap: 8px;
  padding-top: 10px;
  border-top: 1px solid var(--line);
}

.ef-mcard__actions .btn {
  flex: 1 1 auto;
  min-height: 40px;
}

.qr-modal-hint {
  margin: 0 0 12px;
  font-size: var(--fs-sm);
  color: var(--ink-600);
}

.qr-modal-error {
  margin: 10px 0 0;
  font-size: var(--fs-sm);
  color: var(--bad-700);
}

.qr-modal-actions {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
  margin-top: 16px;
}

.qr-modal-actions .btn {
  min-height: 40px;
}

@media (min-width: 1200px) {
  .qr-table {
    display: block;
  }

  .qr-cards {
    display: none;
  }
}
</style>

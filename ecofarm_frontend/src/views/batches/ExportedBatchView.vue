<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import EfFilterPanel from '@/components/common/EfFilterPanel.vue'
import EfDatePicker from '@/components/common/EfDatePicker.vue'
import EfSelect from '@/components/common/EfSelect.vue'
import PageHeader from '@/components/common/PageHeader.vue'
import { useDebounced } from '@/composables/useDebounced'
import EfFocusStrip from '@/components/common/EfFocusStrip.vue'
import SoftBadge from '@/components/common/SoftBadge.vue'
import PagerBar from '@/components/common/PagerBar.vue'
import SortHeader from '@/components/common/SortHeader.vue'
import { useSortable } from '@/composables/useSortable'
import { useTablePage } from '@/composables/useTablePage'
import QrExportHistoryModal from '@/components/batch/QrExportHistoryModal.vue'
import { useExportedBatchesQuery } from '@/composables/useExportedBatches'
import { formatDate, type ExportedBatch, type ExportedBatchParams } from '@/api/types/batch'

const router = useRouter()

const keyword = ref('')
const params = ref<ExportedBatchParams>({})

/** Bộ lọc phía client: neo chuỗi, khoảng ngày xuất tem, tình trạng in tem. */
const anchorFilter = ref('')
const printFilter = ref('')
const dateFrom = ref('')
const dateTo = ref('')

/**
 * Trạng thái neo phải lấy từ chuỗi công khai (publicTxHash).
 * `anchorStatus = CONFIRMED` chỉ nói sổ cái nội bộ đã xác nhận — lô vẫn có thể
 * chưa hề được neo lên public chain, nên lọc theo nó cho ra bảng rỗng dù
 * dải điểm nhấn vẫn báo "chưa neo".
 */
type AnchorState = 'PUBLIC' | 'PRIVATE_ONLY' | 'FAILED'

type ExportedRow = ExportedBatch & { anchorState: AnchorState }

const anchorStateOf = (row: ExportedBatch): AnchorState => {
  const status = (row.anchorStatus ?? '').trim().toUpperCase()
  if (status === 'FAILED' || status === 'ANCHOR_FAILED') return 'FAILED'
  return row.publicTxHash?.trim() ? 'PUBLIC' : 'PRIVATE_ONLY'
}

const ANCHOR_STATE_META: Record<AnchorState, { label: string; tone: 'success' | 'warning' | 'danger' }> = {
  PUBLIC: { label: 'Đã neo chuỗi', tone: 'success' },
  PRIVATE_ONLY: { label: 'Chưa neo', tone: 'warning' },
  FAILED: { label: 'Neo lỗi', tone: 'danger' },
}

const ANCHOR_OPTIONS = [
  { value: 'PUBLIC', label: 'Đã neo chuỗi công khai' },
  { value: 'PRIVATE_ONLY', label: 'Chưa neo chuỗi công khai' },
  { value: 'FAILED', label: 'Neo lỗi' },
]

const PRINT_OPTIONS = [
  { value: 'done', label: 'Đã in đủ tem' },
  { value: 'partial', label: 'Còn tem chưa in' },
]

const {
  data,
  isPending,
  isError,
  error,
  refetch,
  fetchNextPage,
  hasNextPage,
  isFetchingNextPage,
} = useExportedBatchesQuery(params)

const rows = computed<ExportedBatch[]>(
  () => data.value?.pages.flatMap((page) => page.content) ?? [],
)

/** Mỗi dòng mang theo trạng thái neo đã suy ra, để lọc và sắp xếp dùng chung một nguồn. */
const allRows = computed<ExportedRow[]>(() =>
  rows.value.map((row) => ({ ...row, anchorState: anchorStateOf(row) })),
)

/** Áp bộ lọc phía client lên dữ liệu đã tải (API chỉ hỗ trợ lọc theo mã lô). */
const filteredRows = computed(() => {
  const anchor = anchorFilter.value
  return allRows.value.filter((row) => {
    if (anchor) {
      if (row.anchorState !== anchor) return false
    }
    if (printFilter.value) {
      const missing = (row.qrTotal ?? 0) - (row.qrPrinted ?? 0)
      if (printFilter.value === 'done' && missing > 0) return false
      if (printFilter.value === 'partial' && missing <= 0) return false
    }
    const date = row.activatedAt ? new Date(row.activatedAt).toISOString().slice(0, 10) : null
    if (dateFrom.value || dateTo.value) {
      if (!date) return false
      if (dateFrom.value && date < dateFrom.value) return false
      if (dateTo.value && date > dateTo.value) return false
    }
    return true
  })
})
// Sắp xếp 3 trạng thái + phân trang phía client.
const { sortKey, sortDir, toggle: toggleSort, sorted } = useSortable<ExportedRow>(() => filteredRows.value)
const pager = useTablePage(() => sorted.value, { initialSize: 10 })
const pageRows = pager.rows

const hasFilters = computed(() =>
  Boolean(keyword.value.trim() || anchorFilter.value || printFilter.value || dateFrom.value || dateTo.value),
)

/* Điểm nhắn: tem QR đã in so với tổng tem phát hành — biết ngay lô nào còn thiếu tem. */
const focus = computed(() => {
  const list = allRows.value
  const qrTotal = list.reduce((sum, r) => sum + (r.qrTotal ?? 0), 0)
  const qrPrinted = list.reduce((sum, r) => sum + (r.qrPrinted ?? 0), 0)
  return {
    total: list.length,
    qrTotal,
    qrPrinted,
    missing: Math.max(0, qrTotal - qrPrinted),
    anchored: list.filter((r) => r.anchorState === 'PUBLIC').length,
    unanchored: list.filter((r) => r.anchorState === 'PRIVATE_ONLY').length,
  }
})
const errorMessage = computed(() => (error.value as Error | null)?.message ?? 'Đã xảy ra lỗi.')

/** Lọc tự động khi ngừng gõ — bỏ nút "Lọc dữ liệu". */
const applyFilter = () => {
  const next = keyword.value.trim() || undefined
  if (next === params.value.batchCode) return
  params.value = { batchCode: next }
}

const debouncedKeyword = useDebounced(keyword, 300)
watch(debouncedKeyword, applyFilter)

const resetFilter = () => {
  keyword.value = ''
  anchorFilter.value = ''
  printFilter.value = ''
  dateFrom.value = ''
  dateTo.value = ''
  applyFilter()
}

/** Nhãn hiển thị của cột Neo blockchain, kèm tx hash để đối chiếu được. */
const anchorMeta = (row: ExportedRow) => {
  const meta = ANCHOR_STATE_META[row.anchorState]
  const tx = row.publicTxHash?.trim()
  return {
    label: meta.label,
    tone: meta.tone,
    title: tx ? `Public tx: ${tx}` : 'Chưa có giao dịch trên chuỗi công khai',
  }
}

const showHistory = ref(false)
const selected = ref<ExportedBatch | null>(null)

/**
 * Mở màn hình "Danh sách mã QR đã tạo" của lô.
 * Trước đây chỉ mở một hộp thoại xem tem (tải hết mọi tem một lần, không thao tác
 * được); nay là một màn hình riêng có phân trang và nút tạo thêm tem.
 */
const openCodes = (row: ExportedBatch) => {
  router.push({ name: 'batch-qr-codes', params: { id: row.batchId } })
}

const openHistory = (row: ExportedBatch) => {
  selected.value = row
  showHistory.value = true
}
</script>

<template>
  <div>
    <PageHeader
      title="Lô đã xuất"
      subtitle="Tình trạng tem QR và blockchain của các lô đã kích hoạt, đưa ra thị trường."
    />

    <EfFocusStrip
      lead-label="Tem QR còn chưa in"
      :lead-value="focus.missing"
      :lead-hint="`${focus.qrPrinted}/${focus.qrTotal} tem đã in trên ${focus.total} lô đã tải.`"
      :tone="focus.missing > 0 ? 'warn' : 'tech'"
      :items="[
        { label: 'Đã neo chuỗi', value: focus.anchored, tone: 'ok' },
        { label: 'Chưa neo', value: focus.unanchored, tone: focus.unanchored > 0 ? 'warn' : 'muted' },
        { label: 'Tổng tem phát hành', value: focus.qrTotal },
      ]"
    />

    <EfFilterPanel :active="hasFilters" @reset="resetFilter">
      <div class="ef-toolbar">
        <div class="ef-toolbar__field ef-toolbar__field--grow">
          <label class="ef-label" for="exported-search">Mã lô</label>
          <BFormInput
            id="exported-search"
            v-model="keyword"
            placeholder="Tìm mã lô"
          />
        </div>
        <div class="ef-toolbar__field">
          <span class="ef-label d-block">Neo blockchain</span>
          <EfSelect
            id="exported-anchor"
            v-model="anchorFilter"
            label="trạng thái neo blockchain"
            placeholder="Tất cả trạng thái"
            :searchable="false"
            :options="[{ value: '', label: 'Tất cả trạng thái' }, ...ANCHOR_OPTIONS]"
          />
        </div>
        <div class="ef-toolbar__field">
          <span class="ef-label d-block">Tem QR</span>
          <EfSelect
            id="exported-print"
            v-model="printFilter"
            label="trạng thái tem QR"
            placeholder="Tất cả"
            :searchable="false"
            :options="[{ value: '', label: 'Tất cả' }, ...PRINT_OPTIONS]"
          />
        </div>
        <div class="ef-toolbar__field">
          <span class="ef-label d-block">Xuất tem từ</span>
          <EfDatePicker id="exported-from" v-model="dateFrom" label="xuất tem từ" :max="dateTo || ''" />
        </div>
        <div class="ef-toolbar__field">
          <span class="ef-label d-block">Đến</span>
          <EfDatePicker id="exported-to" v-model="dateTo" label="đến ngày" :min="dateFrom || ''" />
        </div>
        <div v-if="hasFilters" class="ef-toolbar__actions">
          <BButton variant="outline-secondary" @click="resetFilter">
            <FontAwesomeIcon icon="arrow-rotate-left" aria-hidden="true" /> Đặt lại
          </BButton>
        </div>
      </div>
    </EfFilterPanel>

    <section class="ef-panel">
      <BAlert v-if="isError" variant="danger" class="m-4 mb-0">
        <FontAwesomeIcon icon="circle-exclamation" aria-hidden="true" />
        <span class="flex-grow-1">Không tải được danh sách: {{ errorMessage }}</span>
        <BButton size="sm" variant="outline-secondary" @click="refetch()">
          <FontAwesomeIcon icon="rotate" aria-hidden="true" /> Thử lại
        </BButton>
      </BAlert>

      <div v-if="isPending" class="ef-panel__body">
        <div v-for="n in 4" :key="n" class="ef-skeleton mb-2" style="height: 38px" />
      </div>

      <div v-else-if="filteredRows.length === 0" class="ef-empty">
        <span class="ef-empty__icon">
          <FontAwesomeIcon :icon="rows.length === 0 && !hasFilters ? 'inbox' : 'magnifying-glass'" aria-hidden="true" />
        </span>
        <p class="ef-empty__title">
          {{ rows.length === 0 ? 'Chưa có lô nào xuất kho' : 'Không lô nào khớp bộ lọc' }}
        </p>
        <p class="ef-empty__text">
          {{
            rows.length === 0
              ? 'Lô sẽ xuất hiện sau khi kích hoạt và in tem QR.'
              : 'Bộ lọc đang loại bỏ toàn bộ lô đã tải. Nới điều kiện hoặc tải thêm dữ liệu rồi lọc lại.'
          }}
        </p>
      </div>

      <template v-else>
        <div class="ef-table-wrap d-none d-md-block">
          <table class="table">
            <thead>
              <tr>
                <SortHeader field="batchCode" :sort-key="sortKey" :sort-dir="sortDir" @toggle="toggleSort">Mã lô</SortHeader>
                <th scope="col">Nhà màng / Giống</th>
                <th scope="col">Tem QR</th>
                <SortHeader field="reprintTotal" :sort-key="sortKey" :sort-dir="sortDir" numeric @toggle="toggleSort">In lại</SortHeader>
                <SortHeader field="anchorState" :sort-key="sortKey" :sort-dir="sortDir" @toggle="toggleSort">Neo blockchain</SortHeader>
                <th scope="col" class="text-end">Thao tác</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="row in pageRows" :key="row.batchId">
                <td>
                  <RouterLink
                    :to="{ name: 'batch-activation-detail', params: { id: row.batchId } }"
                    class="fw-semibold text-decoration-none"
                  >
                    {{ row.batchCode }}
                  </RouterLink>
                  <div class="small text-body-secondary">{{ formatDate(row.actualHarvestDate) }}</div>
                </td>
                <td>
                  {{ row.greenhouseName }}
                  <div class="small text-body-secondary">{{ row.varietyName }}</div>
                </td>
                <td class="ef-nowrap">
                  {{ row.qrPrinted }}/{{ row.qrTotal }} đã in
                  <div class="small text-body-secondary">{{ row.qrGenerated }} chưa in</div>
                </td>
                <td class="text-end">{{ row.reprintTotal ?? 0 }}</td>
                <td>
                  <span :title="anchorMeta(row).title">
                    <SoftBadge :variant="anchorMeta(row).tone" :label="anchorMeta(row).label" />
                  </span>
                </td>
                <td>
                  <div class="d-flex justify-content-end gap-1">
                    <BButton size="sm" variant="outline-secondary" @click="openCodes(row)">
                      <FontAwesomeIcon icon="qrcode" aria-hidden="true" /> Tem
                    </BButton>
                    <BButton size="sm" variant="outline-secondary" @click="openHistory(row)">
                      <FontAwesomeIcon icon="clock-rotate-left" aria-hidden="true" /> Lịch sử
                    </BButton>
                  </div>
                </td>
              </tr>
            </tbody>
          </table>
        </div>

        <div class="d-md-none">
          <div v-for="row in pageRows" :key="row.batchId" class="ef-mcard">
            <div class="ef-mcard__head">
              <div class="ef-mcard__id">
                <RouterLink
                  :to="{ name: 'batch-activation-detail', params: { id: row.batchId } }"
                  class="ef-mcard__code"
                >
                  {{ row.batchCode }}
                </RouterLink>
                <span class="ef-mcard__sub">{{ row.greenhouseName }} · {{ row.varietyName }}</span>
              </div>
              <span :title="anchorMeta(row).title">
                <SoftBadge :variant="anchorMeta(row).tone" :label="anchorMeta(row).label" />
              </span>
            </div>
            <dl class="ef-mcard__meta">
              <div>
                <dt>Tem đã in</dt>
                <dd>{{ row.qrPrinted }}/{{ row.qrTotal }}</dd>
              </div>
              <div>
                <dt>In lại</dt>
                <dd>{{ row.reprintTotal }} lần</dd>
              </div>
            </dl>
            <div class="d-flex gap-2">
              <BButton size="sm" variant="outline-secondary" @click="openCodes(row)">Tem QR</BButton>
              <BButton size="sm" variant="outline-secondary" @click="openHistory(row)">
                Lịch sử
              </BButton>
            </div>
          </div>
        </div>
      </template>

      <PagerBar
        v-if="rows.length > 0"
        :page="pager.page.value"
        :size="pager.size.value"
        :total="pager.total.value"
        :has-more="hasNextPage"
        :loading="isFetchingNextPage"
        unit="lô đã xuất"
        @update:page="pager.goTo"
        @update:size="(value: number) => (pager.size.value = value)"
        @load-more="fetchNextPage()"
      />
    </section>

    <QrExportHistoryModal
      v-model="showHistory"
      :batch-id="selected?.batchId ?? 0"
      :batch-code="selected?.batchCode"
    />
  </div>
</template>

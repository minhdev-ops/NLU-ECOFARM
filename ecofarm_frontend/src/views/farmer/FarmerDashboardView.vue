<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'
import SoftBadge from '@/components/common/SoftBadge.vue'
import StageRail from '@/components/common/StageRail.vue'
import EfFocusStrip from '@/components/common/EfFocusStrip.vue'
import { useMyBatchesQuery } from '@/composables/useBatches'
import {
  STATUS_META,
  formatDate,
  isCultivatingStatus,
  type Batch,
  type BatchStatus,
} from '@/api/types/batch'

/**
 * Trang "Lô của tôi" của công nhân.
 *
 * Ưu tiên của người dùng ở đây rất cụ thể: mở điện thoại ra, thấy lô mình phụ
 * trách và ghi nhật ký ngay tại ruộng. Vì vậy:
 *   • một dải số liệu ngắn ở đầu (không phải dashboard thu nhỏ),
 *   • tìm nhanh + lọc theo trạng thái,
 *   • thẻ lô gọn, mỗi thẻ có nút "Ghi nhật ký" là hành động chính.
 */
const router = useRouter()
const { data, isLoading, isError, error, refetch } = useMyBatchesQuery()

const batches = computed<Batch[]>(() => data.value?.content ?? [])
const statusOf = (batch: Batch) => STATUS_META[batch.status]

const openBatch = (batch: Batch) => {
  router.push({ name: 'farmer-batch-detail', params: { id: batch.id } })
}

const openLog = (batch: Batch) => {
  router.push({ name: 'batch-log', params: { id: batch.id } })
}

/* ------------------------------------------------------------ tìm & lọc */

const keyword = ref('')
const statusFilter = ref<BatchStatus | 'ALL' | 'CULTIVATING'>('ALL')

/** Nhóm trạng thái để lọc — chỉ hiện nút cho trạng thái thật sự có trong danh sách. */
const FILTER_GROUPS: { key: BatchStatus | 'ALL' | 'CULTIVATING'; label: string }[] = [
  { key: 'ALL', label: 'Tất cả' },
  { key: 'CULTIVATING', label: 'Đang canh tác' },
  { key: 'QUARANTINE', label: 'Cách ly (PHI)' },
  { key: 'SAMPLE_TESTING', label: 'Lấy mẫu & QC' },
  { key: 'HARVESTED', label: 'Đã thu hoạch' },
  { key: 'ACTIVE', label: 'Đã kích hoạt' },
  { key: 'SHIPPED', label: 'Đã xuất kho' },
  { key: 'DRAFT', label: 'Nháp' },
]

const availableStatuses = computed(() => {
  const present = new Set(batches.value.map((batch) => batch.status))
  const hasCultivating = batches.value.some((batch) => isCultivatingStatus(batch.status))
  return FILTER_GROUPS.filter((group) => {
    if (group.key === 'ALL') return true
    if (group.key === 'CULTIVATING') return hasCultivating
    return present.has(group.key as BatchStatus)
  })
})

const filtered = computed(() => {
  const term = keyword.value.trim().toLowerCase()
  return batches.value.filter((batch) => {
    if (statusFilter.value === 'CULTIVATING') {
      if (!isCultivatingStatus(batch.status)) return false
    } else if (statusFilter.value !== 'ALL' && batch.status !== statusFilter.value) {
      return false
    }
    if (!term) return true
    return `${batch.batchCode} ${batch.greenhouseName} ${batch.varietyName}`
      .toLowerCase()
      .includes(term)
  })
})

const isFiltering = computed(() => statusFilter.value !== 'ALL' || Boolean(keyword.value.trim()))

const clearFilters = () => {
  keyword.value = ''
  statusFilter.value = 'ALL'
}

/* --------------------------------------------------------- dải số liệu */

/** Thu hoạch dự kiến trong 14 ngày tới — việc sắp phải làm. */
const soonHarvest = computed(() => {
  const now = Date.now()
  const twoWeeks = now + 14 * 24 * 3600 * 1000
  return batches.value.filter((batch) => {
    if (!batch.expectedHarvestDate) return false
    const at = new Date(batch.expectedHarvestDate).getTime()
    return at >= now && at <= twoWeeks
  }).length
})

const focus = computed(() => {
  const total = batches.value.length
  const draft = batches.value.filter((b) => b.status === 'DRAFT').length
  const cultivating = batches.value.filter(
    (b) => isCultivatingStatus(b.status) || b.status === 'QUARANTINE' || b.status === 'SAMPLE_TESTING',
  ).length
  const afterHarvest = total - draft - cultivating
  return {
    leadLabel: 'Lô tôi phụ trách',
    leadValue: String(total),
    leadHint: soonHarvest.value
      ? `${soonHarvest.value} lô sắp thu hoạch trong 14 ngày`
      : 'được kỹ sư phân công',
    tone: 'agri' as const,
    items: [
      { label: 'Đang canh tác', value: String(cultivating) },
      { label: 'Còn nháp', value: String(draft) },
      { label: 'Đã qua thu hoạch', value: String(afterHarvest) },
    ],
  }
})

/** Một dòng ngày cho thẻ lô: bắt đầu → dự kiến thu hoạch. */
const dateLine = (batch: Batch): string => {
  const start = batch.startDate ? formatDate(batch.startDate) : null
  const harvest = batch.expectedHarvestDate ? formatDate(batch.expectedHarvestDate) : null
  if (start && harvest) return `Bắt đầu ${start} · Thu hoạch dự kiến ${harvest}`
  if (start) return `Bắt đầu ${start}`
  if (harvest) return `Thu hoạch dự kiến ${harvest}`
  return 'Chưa có ngày'
}
</script>

<template>
  <div class="ef-page">
    <header class="ef-page-head">
      <div>
        <h1 class="ef-page-title">Lô của tôi</h1>
        <p class="ef-page-sub">Chọn lô để xem chi tiết hoặc ghi nhật ký ngay tại ruộng.</p>
      </div>
      <div class="ef-page-actions">
        <SoftBadge variant="muted" :dot="false" :label="`${batches.length} lô`" />
      </div>
    </header>

    <EfFocusStrip
      v-if="!isLoading && batches.length"
      :lead-label="focus.leadLabel"
      :lead-value="focus.leadValue"
      :lead-hint="focus.leadHint"
      :items="focus.items"
      :tone="focus.tone"
    />

    <div v-if="isLoading" class="ef-batch-grid" aria-hidden="true">
      <div v-for="n in 3" :key="n" class="ef-skeleton" style="height: 150px"></div>
    </div>

    <BAlert v-else-if="isError" variant="danger" class="d-flex flex-wrap gap-2 align-items-center">
      <span class="flex-grow-1">Không tải được danh sách lô: {{ error?.message }}</span>
      <BButton size="sm" variant="outline-secondary" @click="refetch()">Thử lại</BButton>
    </BAlert>

    <div v-else-if="batches.length === 0" class="ef-empty">
      <div class="ef-empty__icon">
        <FontAwesomeIcon icon="inbox" aria-hidden="true" />
      </div>
      <p class="ef-empty__title">Bạn chưa được phân công lô nào</p>
      <p class="ef-empty__text">Kỹ sư sẽ gán lô cho bạn khi công việc được giao.</p>
    </div>

    <template v-else>
      <!-- Tìm + lọc: giữ sát trên danh sách để không phải cuộn lên đầu trang. -->
      <div class="mine-tools">
        <div class="mine-search">
          <FontAwesomeIcon icon="magnifying-glass" aria-hidden="true" class="mine-search__icon" />
          <input
            v-model="keyword"
            class="ef-input mine-search__input"
            type="search"
            placeholder="Tìm mã lô, nhà màng…"
            aria-label="Tìm lô"
          />
        </div>
        <div class="mine-chips" role="group" aria-label="Lọc theo trạng thái">
          <button
            v-for="group in availableStatuses"
            :key="group.key"
            type="button"
            class="mine-chip"
            :class="{ 'is-on': statusFilter === group.key }"
            :aria-pressed="statusFilter === group.key"
            @click="statusFilter = group.key"
          >
            {{ group.label }}
          </button>
        </div>
      </div>

      <p v-if="isFiltering" class="mine-count">
        {{ filtered.length }} lô khớp
        <button type="button" class="mine-count__clear" @click="clearFilters">Xoá lọc</button>
      </p>

      <div v-if="!filtered.length" class="ef-empty">
        <div class="ef-empty__icon"><FontAwesomeIcon icon="filter" aria-hidden="true" /></div>
        <p class="ef-empty__title">Không có lô nào khớp</p>
        <p class="ef-empty__text">Thử từ khoá khác hoặc chọn “Tất cả”.</p>
      </div>

      <div v-else class="ef-batch-grid">
        <article v-for="batch in filtered" :key="batch.id" class="mine-card">
          <button
            type="button"
            class="mine-card__link"
            :aria-label="`Xem chi tiết lô ${batch.batchCode}`"
            @click="openBatch(batch)"
          >
            <span class="mine-card__head">
              <span class="mine-card__code" :title="batch.batchCode">{{ batch.batchCode }}</span>
              <SoftBadge :variant="statusOf(batch).tone" :label="statusOf(batch).label" />
            </span>

            <StageRail :status="batch.status" />

            <span class="mine-card__meta">
              <span class="mine-card__row">
                <FontAwesomeIcon icon="warehouse" aria-hidden="true" />
                {{ batch.greenhouseName }}
              </span>
              <span class="mine-card__row">
                <FontAwesomeIcon icon="leaf" aria-hidden="true" />
                {{ batch.varietyName }}
              </span>
              <span class="mine-card__row mine-card__row--date">
                <FontAwesomeIcon icon="calendar-days" aria-hidden="true" />
                {{ dateLine(batch) }}
              </span>
            </span>
          </button>

          <div class="mine-card__actions">
            <button
              type="button"
              class="btn btn-sm btn-primary mine-card__cta"
              :disabled="batch.locked"
              :title="batch.locked ? 'Lô đã khoá dữ liệu nên không ghi nhật ký được' : 'Ghi nhật ký canh tác'"
              @click="openLog(batch)"
            >
              <FontAwesomeIcon icon="pen-to-square" aria-hidden="true" /> Ghi nhật ký
            </button>
            <button
              type="button"
              class="btn btn-sm btn-outline-secondary"
              @click="openBatch(batch)"
            >
              Chi tiết
            </button>
          </div>
        </article>
      </div>
    </template>
  </div>
</template>

<style scoped>
.mine-tools {
  display: flex;
  flex-direction: column;
  gap: 10px;
  margin-bottom: 12px;
}

.mine-search {
  position: relative;
  display: flex;
  align-items: center;
}

.mine-search__icon {
  position: absolute;
  left: 12px;
  font-size: 0.85rem;
  color: var(--ink-400);
  pointer-events: none;
}

.mine-search__input {
  padding-left: 34px;
  /* Ô tìm kiếm là điểm chạm chính trên điện thoại: cao 30px (mặc định của
     .ef-input) là quá nhỏ để bấm chính xác. */
  min-height: 44px;
}

/* Chip lọc cuộn ngang trên điện thoại: 6 nhóm không vừa một hàng 358px. */
.mine-chips {
  display: flex;
  gap: 8px;
  overflow-x: auto;
  padding-bottom: 2px;
  scrollbar-width: none;
}

.mine-chips::-webkit-scrollbar {
  display: none;
}

.mine-chip {
  flex: 0 0 auto;
  min-height: 36px;
  padding: 6px 14px;
  border: 1px solid var(--line-strong);
  border-radius: 999px;
  background: var(--surface);
  color: var(--ink-700);
  font-size: var(--fs-sm);
  white-space: nowrap;
}

.mine-chip.is-on {
  border-color: var(--brand-500);
  background: var(--brand-050);
  color: var(--brand-800);
  font-weight: 600;
}

.mine-count {
  display: flex;
  align-items: center;
  gap: 10px;
  margin: 0 0 10px;
  font-size: var(--fs-sm);
  color: var(--ink-600);
}

.mine-count__clear {
  padding: 0;
  border: 0;
  background: none;
  color: var(--brand-700);
  font-size: var(--fs-sm);
  font-weight: 600;
  text-decoration: underline;
}

/* ---- thẻ lô ---- */

.mine-card {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 14px;
  border: 1px solid var(--line);
  border-radius: var(--radius-md, var(--r-lg));
  background: var(--surface);
}

.mine-card__link {
  display: flex;
  flex-direction: column;
  gap: 8px;
  width: 100%;
  padding: 0;
  border: 0;
  background: none;
  text-align: left;
}

.mine-card__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 8px;
}

.mine-card__code {
  font-family: var(--font-mono);
  font-size: 0.9375rem;
  font-weight: 700;
  color: var(--ink-900);
  /* Mã lô là định danh: không được ngắt giữa chừng. Trình duyệt coi dấu "-"
     là điểm ngắt dòng nên trước đây mã bị bẻ thành "DL-GMWZ4B" / "G1Q-100926". */
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.mine-card__meta {
  display: flex;
  flex-direction: column;
  gap: 4px;
  font-size: var(--fs-sm);
  color: var(--ink-700);
}

.mine-card__row {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
  /* Tên nhà màng / giống dài thì xuống dòng, không đẩy thẻ rộng ra. */
  overflow-wrap: anywhere;
}

.mine-card__row :deep(svg),
.mine-card__row svg {
  flex: 0 0 auto;
  font-size: 0.8rem;
  color: var(--ink-400);
}

.mine-card__row--date {
  color: var(--ink-600);
}

.mine-card__actions {
  display: flex;
  gap: 8px;
  padding-top: 10px;
  border-top: 1px solid var(--line);
}

.mine-card__actions .btn {
  flex: 1 1 auto;
  min-height: 40px;
}

.mine-card__cta {
  flex: 1 1 60%;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
}

@media (pointer: coarse) {
  .mine-search__input {
    font-size: 16px;
  }

  .mine-chip {
    min-height: 40px;
  }
}

/* Từ máy tính bảng trở lên, ô tìm kiếm và các chip lọc nằm chung một hàng:
   tách hai hàng làm mất một dải dọc vô ích. */
@media (min-width: 768px) {
  .mine-tools {
    flex-direction: row;
    align-items: center;
    justify-content: flex-start;
    gap: 16px;
  }

  .mine-search {
    flex: 0 0 300px;
  }

  .mine-chips {
    flex: 0 1 auto;
    justify-content: flex-start;
    overflow-x: visible;
  }
}

@media (min-width: 992px) {
  .mine-search {
    flex: 0 0 340px;
  }
}
</style>

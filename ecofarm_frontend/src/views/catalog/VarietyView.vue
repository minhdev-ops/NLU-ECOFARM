<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import EfFilterPanel from '@/components/common/EfFilterPanel.vue'
import EfSelect from '@/components/common/EfSelect.vue'
import PageHeader from '@/components/common/PageHeader.vue'
import EfFocusStrip from '@/components/common/EfFocusStrip.vue'
import SoftBadge from '@/components/common/SoftBadge.vue'
import { useDebounced } from '@/composables/useDebounced'
import PagerBar from '@/components/common/PagerBar.vue'
import SortHeader from '@/components/common/SortHeader.vue'
import { useSortable } from '@/composables/useSortable'
import { useTablePage } from '@/composables/useTablePage'
import { useDeleteVarietyMutation, useSaveVarietyMutation, useVarietyList } from '@/composables/useVarieties'
import { useVarietyCountQuery } from '@/composables/useListCounts'
import type { Variety, VarietyInput, VarietyQuery } from '@/api/types/catalog'

const activeFilter = ref<'' | 'true' | 'false'>('')
const params = ref<VarietyQuery>({ active: 'all' })

const { items, hasMore, loading, error, load, loadMore } = useVarietyList(params)

const statusFilterItems = [
  { value: '', label: 'Tất cả trạng thái' },
  { value: 'true', label: 'Đang sử dụng' },
  { value: 'false', label: 'Đã ẩn' },
]
const activeItems = [
  { value: true, label: 'Đang sử dụng' },
  { value: false, label: 'Đã ẩn' },
]

const filteredItems = computed(() => {
  if (!activeFilter.value) return items.value
  const want = activeFilter.value === 'true'
  return items.value.filter((v) => Boolean(v.active) === want)
})

const { sortKey, sortDir, toggle: toggleSort, sorted } = useSortable(() => filteredItems.value)
const pager = useTablePage(() => sorted.value, { initialSize: 10 })
const pageRows = pager.rows
const { save, isSaving, saveError, resetSaveError } = useSaveVarietyMutation()
const { remove, isDeleting, deleteError, resetDeleteError } = useDeleteVarietyMutation()

onMounted(load)

const { data: varietyTotal } = useVarietyCountQuery()
const focus = computed(() => {
  const list = items.value ?? []
  return {
    total: list.length,
    inUse: list.filter((v) => v.batchCount > 0).length,
    active: list.filter((v) => v.active).length,
    hidden: list.filter((v) => !v.active).length,
  }
})

const showModal = ref(false)
const editing = ref<Variety | null>(null)
const formError = ref<string | null>(null)
const showDeleteModal = ref(false)
const deleteTarget = ref<Variety | null>(null)
const searchText = ref('')
const form = reactive({
  code: '',
  name: '',
  growthCycleDays: '',
  minBrix: '',
  maxBrix: '',
  minWeight: '',
  maxWeight: '',
  minIsolationDays: '',
  toleranceMinBrix: '',
  toleranceMaxBrix: '',
  toleranceMinWeight: '',
  toleranceMaxWeight: '',
  description: '',
  active: true,
})

const resetForm = () => {
  form.code = ''
  form.name = ''
  form.growthCycleDays = ''
  form.minBrix = ''
  form.maxBrix = ''
  form.minWeight = ''
  form.maxWeight = ''
  form.minIsolationDays = ''
  form.toleranceMinBrix = ''
  form.toleranceMaxBrix = ''
  form.toleranceMinWeight = ''
  form.toleranceMaxWeight = ''
  form.description = ''
  form.active = true
}

const openCreate = () => {
  editing.value = null
  resetForm()
  formError.value = null
  resetSaveError()
  showModal.value = true
}

const openEdit = (row: Variety) => {
  editing.value = row
  form.code = row.code ?? ''
  form.name = row.name
  form.growthCycleDays = row.growthCycleDays?.toString() ?? ''
  form.minBrix = row.minBrix?.toString() ?? ''
  form.maxBrix = row.maxBrix?.toString() ?? ''
  form.minWeight = row.minWeight?.toString() ?? ''
  form.maxWeight = row.maxWeight?.toString() ?? ''
  form.minIsolationDays = row.minIsolationDays?.toString() ?? ''
  form.toleranceMinBrix = row.toleranceMinBrix?.toString() ?? ''
  form.toleranceMaxBrix = row.toleranceMaxBrix?.toString() ?? ''
  form.toleranceMinWeight = row.toleranceMinWeight?.toString() ?? ''
  form.toleranceMaxWeight = row.toleranceMaxWeight?.toString() ?? ''
  form.description = row.description ?? ''
  form.active = row.active
  formError.value = null
  resetSaveError()
  showModal.value = true
}

const toNumberOrNull = (value: string): number | null => {
  const trimmed = value.trim()
  if (trimmed === '') return null
  const num = Number(trimmed)
  return Number.isFinite(num) ? num : Number.NaN
}

const submit = async () => {
  formError.value = null
  const code = form.code.trim().toUpperCase()
  const name = form.name.trim()
  if (!code) {
    formError.value = 'Vui lòng nhập mã giống.'
    return
  }
  if (code.length > 32) {
    formError.value = 'Mã giống tối đa 32 ký tự.'
    return
  }
  if (!name) {
    formError.value = 'Vui lòng nhập tên giống.'
    return
  }
  if (name.length > 128) {
    formError.value = 'Tên giống tối đa 128 ký tự.'
    return
  }

  const growthCycleDays = toNumberOrNull(form.growthCycleDays)
  if (
    growthCycleDays != null &&
    (!Number.isInteger(growthCycleDays) || growthCycleDays < 1 || growthCycleDays > 365)
  ) {
    formError.value = 'Chu kỳ sinh trưởng phải là số nguyên từ 1 đến 365 ngày.'
    return
  }

  const minIsolationDays = toNumberOrNull(form.minIsolationDays)
  if (
    minIsolationDays != null &&
    (!Number.isInteger(minIsolationDays) || minIsolationDays < 0 || minIsolationDays > 180)
  ) {
    formError.value = 'Số ngày cách ly tối thiểu phải là số nguyên từ 0 đến 180.'
    return
  }

  const minBrix = toNumberOrNull(form.minBrix)
  const maxBrix = toNumberOrNull(form.maxBrix)
  if (minBrix == null || Number.isNaN(minBrix) || minBrix < 0 || minBrix > 30) {
    formError.value = 'Vui lòng nhập độ Brix tối thiểu hợp lệ (0.0 – 30.0).'
    return
  }
  if (maxBrix == null || Number.isNaN(maxBrix) || maxBrix < 0 || maxBrix > 30) {
    formError.value = 'Vui lòng nhập độ Brix tối đa hợp lệ (0.0 – 30.0).'
    return
  }
  if (minBrix > maxBrix) {
    formError.value = 'Độ Brix tối thiểu không được lớn hơn độ Brix tối đa.'
    return
  }

  const minWeight = toNumberOrNull(form.minWeight)
  const maxWeight = toNumberOrNull(form.maxWeight)
  if (minWeight == null || Number.isNaN(minWeight) || minWeight < 0.1 || minWeight > 10) {
    formError.value = 'Vui lòng nhập khối lượng tối thiểu hợp lệ (0.1 – 10.0 kg).'
    return
  }
  if (maxWeight == null || Number.isNaN(maxWeight) || maxWeight < 0.1 || maxWeight > 10) {
    formError.value = 'Vui lòng nhập khối lượng tối đa hợp lệ (0.1 – 10.0 kg).'
    return
  }
  if (minWeight > maxWeight) {
    formError.value = 'Khối lượng tối thiểu không được lớn hơn khối lượng tối đa.'
    return
  }

  const toleranceMinBrix = toNumberOrNull(form.toleranceMinBrix)
  const toleranceMaxBrix = toNumberOrNull(form.toleranceMaxBrix)
  if (
    toleranceMinBrix != null &&
    (Number.isNaN(toleranceMinBrix) || toleranceMinBrix < 0 || toleranceMinBrix > 30)
  ) {
    formError.value = 'Dung sai độ Brix tối thiểu phải từ 0.0 đến 30.0.'
    return
  }
  if (
    toleranceMaxBrix != null &&
    (Number.isNaN(toleranceMaxBrix) || toleranceMaxBrix < 0 || toleranceMaxBrix > 30)
  ) {
    formError.value = 'Dung sai độ Brix tối đa phải từ 0.0 đến 30.0.'
    return
  }
  if (
    toleranceMinBrix != null &&
    toleranceMaxBrix != null &&
    toleranceMinBrix > toleranceMaxBrix
  ) {
    formError.value = 'Dung sai độ Brix tối thiểu không được lớn hơn dung sai độ Brix tối đa.'
    return
  }

  const toleranceMinWeight = toNumberOrNull(form.toleranceMinWeight)
  const toleranceMaxWeight = toNumberOrNull(form.toleranceMaxWeight)
  if (
    toleranceMinWeight != null &&
    (Number.isNaN(toleranceMinWeight) || toleranceMinWeight < 0.1 || toleranceMinWeight > 10)
  ) {
    formError.value = 'Dung sai khối lượng tối thiểu phải từ 0.1 đến 10.0 kg.'
    return
  }
  if (
    toleranceMaxWeight != null &&
    (Number.isNaN(toleranceMaxWeight) || toleranceMaxWeight < 0.1 || toleranceMaxWeight > 10)
  ) {
    formError.value = 'Dung sai khối lượng tối đa phải từ 0.1 đến 10.0 kg.'
    return
  }
  if (
    toleranceMinWeight != null &&
    toleranceMaxWeight != null &&
    toleranceMinWeight > toleranceMaxWeight
  ) {
    formError.value = 'Dung sai khối lượng tối thiểu không được lớn hơn dung sai khối lượng tối đa.'
    return
  }

  const payload: VarietyInput = {
    code,
    name,
    description: form.description.trim() || null,
    growthCycleDays,
    minBrix,
    maxBrix,
    minWeight,
    maxWeight,
    minIsolationDays,
    toleranceMinBrix,
    toleranceMaxBrix,
    toleranceMinWeight,
    toleranceMaxWeight,
  }
  if (editing.value) {
    payload.active = form.active
    payload.version = editing.value.version
  }
  try {
    await save({ id: editing.value?.id, data: payload })
    showModal.value = false
    await load()
  } catch {
    // Lỗi đã được gán vào saveError để hiển thị trong modal
  }
}

const applyFilter = () => {
  const nextKeyword = searchText.value.trim() || undefined
  const nextActive = activeFilter.value || 'all'
  if (nextKeyword === params.value.keyword && nextActive === params.value.active) return
  params.value = { keyword: nextKeyword, active: nextActive }
  load()
}

const debouncedSearch = useDebounced(searchText, 300)
watch(debouncedSearch, applyFilter)
watch(activeFilter, applyFilter)

const hasFilters = computed(() => Boolean(searchText.value.trim() || activeFilter.value))

const stopTarget = ref<Variety | null>(null)
const showStopModal = ref(false)
const stopError = ref<string | null>(null)

const openStop = (row: Variety) => {
  stopTarget.value = row
  stopError.value = null
  showStopModal.value = true
}

const confirmStop = async () => {
  const row = stopTarget.value
  if (!row) return
  if (
    row.minBrix == null ||
    row.maxBrix == null ||
    row.minWeight == null ||
    row.maxWeight == null
  ) {
    stopError.value =
      'Giống này chưa có đủ ngưỡng độ Brix / khối lượng. Vui lòng nhấn "Sửa" để cập nhật thông số và chọn trạng thái "Đã ẩn".'
    return
  }
  try {
    await save({
      id: row.id,
      data: {
        code: row.code ?? `VAR-${row.id}`,
        name: row.name,
        description: row.description,
        growthCycleDays: row.growthCycleDays,
        minBrix: row.minBrix,
        maxBrix: row.maxBrix,
        minWeight: row.minWeight,
        maxWeight: row.maxWeight,
        minIsolationDays: row.minIsolationDays,
        toleranceMinBrix: row.toleranceMinBrix,
        toleranceMaxBrix: row.toleranceMaxBrix,
        toleranceMinWeight: row.toleranceMinWeight,
        toleranceMaxWeight: row.toleranceMaxWeight,
        active: false,
        version: row.version,
      },
    })
    showStopModal.value = false
    stopTarget.value = null
    await load()
  } catch (err) {
    stopError.value = err instanceof Error ? err.message : 'Không ngừng dùng được giống này.'
  }
}

const openDelete = (row: Variety) => {
  deleteTarget.value = row
  resetDeleteError()
  showDeleteModal.value = true
}

const confirmRemove = async () => {
  if (!deleteTarget.value) return
  try {
    await remove(deleteTarget.value.id)
    showDeleteModal.value = false
    deleteTarget.value = null
    await load()
  } catch {
    // Lỗi đã được gán vào deleteError để hiển thị trong modal
  }
}

const resetFilter = () => {
  searchText.value = ''
  activeFilter.value = ''
  params.value = { active: 'all' }
  load()
}

const formatDays = (value: number | null | undefined) => (value == null ? '—' : `${value} ngày`)
const formatRange = (
  min: number | null | undefined,
  max: number | null | undefined,
  unit: string,
) => {
  if (min != null && max != null) return `${min}–${max}${unit}`
  if (min != null) return `≥ ${min}${unit}`
  if (max != null) return `≤ ${max}${unit}`
  return '—'
}
const formatBrixRange = (min: number | null | undefined, max: number | null | undefined) =>
  formatRange(min, max, '°Bx')
const formatWeightRange = (min: number | null | undefined, max: number | null | undefined) =>
  formatRange(min, max, ' kg')
const hasTolerance = (min: number | null | undefined, max: number | null | undefined) =>
  min != null || max != null
const codeLocked = computed(() => Boolean(editing.value && (editing.value.batchCount ?? 0) > 0 && editing.value.code))
const modalError = computed(() => formError.value || saveError.value)
</script>

<template>
  <div>
    <PageHeader
      title="Quản lý giống dưa"
      subtitle="Mã giống, tên giống, chu kỳ sinh trưởng, ngưỡng độ Brix, khối lượng, thời gian cách ly và số lô."
    >
      <template #actions>
        <BButton variant="primary" aria-label="+ Thêm giống" @click="openCreate">
          <FontAwesomeIcon icon="plus" aria-hidden="true" /> Thêm giống
        </BButton>
      </template>
    </PageHeader>

    <EfFocusStrip
      lead-label="Giống dưa đang dùng (toàn hệ thống)"
      :lead-value="varietyTotal ?? focus.active"
      :lead-hint="typeof varietyTotal === 'number'
        ? `Trong trang này: ${focus.inUse}/${focus.total} giống đang có lô canh tác.`
        : `${focus.inUse}/${focus.total} giống đã tải đang có lô canh tác.`"
      tone="agri"
      :items="[
        { label: 'Đang sử dụng', value: focus.active, tone: 'ok' },
        { label: 'Đã ẩn', value: focus.hidden, tone: 'muted' },
        { label: 'Tổng đã tải', value: focus.total },
      ]"
    />

    <EfFilterPanel :active="hasFilters" @reset="resetFilter">
      <div class="ef-toolbar">
        <div class="ef-toolbar__field ef-toolbar__field--grow">
          <label class="ef-label" for="v-search">Tìm kiếm</label>
          <BFormInput
            id="v-search"
            v-model="searchText"
            placeholder="Nhập mã hoặc tên giống"
          />
        </div>
        <div class="ef-toolbar__field">
          <span class="ef-label d-block">Trạng thái</span>
          <EfSelect
            id="v-status-filter"
            v-model="activeFilter"
            label="trạng thái"
            placeholder="Tất cả trạng thái"
            :searchable="false"
            :options="statusFilterItems"
          />
        </div>
        <div v-if="hasFilters" class="ef-toolbar__actions">
          <BButton variant="outline-secondary" @click="resetFilter">
            <FontAwesomeIcon icon="arrow-rotate-left" aria-hidden="true" /> Đặt lại
          </BButton>
        </div>
      </div>
    </EfFilterPanel>

    <section class="ef-panel">
      <BAlert v-if="error" :model-value="true" variant="danger" class="m-4 mb-0">
        <FontAwesomeIcon icon="circle-exclamation" aria-hidden="true" />
        <span class="flex-grow-1">Không tải được danh sách giống: {{ error }}</span>
        <BButton size="sm" variant="outline-secondary" @click="load()">Thử lại</BButton>
      </BAlert>

      <div v-if="loading && items.length === 0" class="ef-panel__body">
        <div v-for="n in 4" :key="n" class="ef-skeleton mb-2" style="height: 38px" />
      </div>

      <div v-else-if="!error" class="ef-table-wrap d-none d-xl-block">
        <table class="table">
          <thead>
            <tr>
              <SortHeader field="code" :sort-key="sortKey" :sort-dir="sortDir" @toggle="toggleSort">Mã giống</SortHeader>
              <SortHeader field="name" :sort-key="sortKey" :sort-dir="sortDir" @toggle="toggleSort">Tên giống</SortHeader>
              <SortHeader field="growthCycleDays" :sort-key="sortKey" :sort-dir="sortDir" class="text-end ef-nowrap" numeric @toggle="toggleSort">Chu kỳ sinh trưởng</SortHeader>
              <SortHeader field="minBrix" :sort-key="sortKey" :sort-dir="sortDir" class="text-end ef-nowrap" numeric @toggle="toggleSort">Độ Brix</SortHeader>
              <SortHeader field="minWeight" :sort-key="sortKey" :sort-dir="sortDir" class="text-end ef-nowrap" numeric @toggle="toggleSort">Khối lượng</SortHeader>
              <SortHeader field="minIsolationDays" :sort-key="sortKey" :sort-dir="sortDir" class="text-end ef-nowrap" numeric @toggle="toggleSort">Cách ly</SortHeader>
              <SortHeader field="batchCount" :sort-key="sortKey" :sort-dir="sortDir" class="text-end" numeric @toggle="toggleSort">Số lô</SortHeader>
              <th scope="col">Trạng thái</th>
              <th scope="col" class="text-end">Thao tác</th>
            </tr>
          </thead>
          <tbody>
            <tr v-if="pageRows.length === 0">
              <td colspan="9">
                <div class="ef-empty">
                  <span class="ef-empty__icon">
                    <FontAwesomeIcon icon="seedling" aria-hidden="true" />
                  </span>
                  <template v-if="hasFilters">
                    <p class="ef-empty__title">Không tìm thấy giống dưa phù hợp</p>
                    <p class="ef-empty__text">Thử từ khoá khác hoặc xoá bộ lọc.</p>
                    <BButton size="sm" variant="outline-secondary" @click="resetFilter">Xóa lọc</BButton>
                  </template>
                  <template v-else>
                    <p class="ef-empty__title">Chưa có giống dưa nào</p>
                    <p class="ef-empty__text">Thêm giống đầu tiên để tạo lô canh tác.</p>
                  </template>
                </div>
              </td>
            </tr>
            <tr v-for="row in pageRows" :key="row.id">
              <td class="ef-mono fw-semibold">{{ row.code || '—' }}</td>
              <td>
                <div class="ef-cell-strong">{{ row.name }}</div>
                <div v-if="row.description" class="small text-body-secondary text-truncate" style="max-width: 260px">
                  {{ row.description }}
                </div>
              </td>
              <td class="ef-cell-num">{{ formatDays(row.growthCycleDays) }}</td>
              <td class="ef-cell-num">
                <div>{{ formatBrixRange(row.minBrix, row.maxBrix) }}</div>
                <div
                  v-if="hasTolerance(row.toleranceMinBrix, row.toleranceMaxBrix)"
                  class="small text-body-secondary"
                >
                  Dung sai: {{ formatBrixRange(row.toleranceMinBrix, row.toleranceMaxBrix) }}
                </div>
              </td>
              <td class="ef-cell-num">
                <div>{{ formatWeightRange(row.minWeight, row.maxWeight) }}</div>
                <div
                  v-if="hasTolerance(row.toleranceMinWeight, row.toleranceMaxWeight)"
                  class="small text-body-secondary"
                >
                  Dung sai: {{ formatWeightRange(row.toleranceMinWeight, row.toleranceMaxWeight) }}
                </div>
              </td>
              <td class="ef-cell-num">{{ formatDays(row.minIsolationDays) }}</td>
              <td class="ef-cell-num">{{ row.batchCount ?? 0 }}</td>
              <td>
                <SoftBadge
                  :variant="row.active ? 'success' : 'muted'"
                  :label="row.active ? 'Đang sử dụng' : 'Đã ẩn'"
                />
              </td>
              <td class="ef-cell-actions">
                <BButton size="sm" variant="outline-primary" @click="openEdit(row)">Sửa</BButton>
                <BButton
                  v-if="row.batchCount > 0"
                  size="sm"
                  variant="outline-danger"
                  class="ms-1"
                  :title="`Đang có ${row.batchCount} lô dùng giống này — chỉ có thể ngừng dùng`"
                  @click="openStop(row)"
                >
                  Ngừng dùng
                </BButton>
                <BButton
                  v-else
                  size="sm"
                  variant="outline-danger"
                  class="ms-1"
                  title="Xóa giống dưa này"
                  @click="openDelete(row)"
                >
                  Xóa
                </BButton>
              </td>
            </tr>
          </tbody>
        </table>
      </div>

      <div v-if="!error && !loading && pageRows.length === 0" class="d-xl-none ef-empty">
        <span class="ef-empty__icon">
          <FontAwesomeIcon icon="seedling" aria-hidden="true" />
        </span>
        <template v-if="hasFilters">
          <p class="ef-empty__title">Không tìm thấy giống dưa phù hợp</p>
          <p class="ef-empty__text">Thử từ khoá khác hoặc xoá bộ lọc.</p>
          <BButton size="sm" variant="outline-secondary" @click="resetFilter">Xóa lọc</BButton>
        </template>
        <template v-else>
          <p class="ef-empty__title">Chưa có giống dưa nào</p>
          <p class="ef-empty__text">Thêm giống đầu tiên để tạo lô canh tác.</p>
        </template>
      </div>

      <div v-else-if="!error && pageRows.length" class="d-xl-none">
        <article v-for="row in pageRows" :key="`m-${row.id}`" class="ef-mcard">
          <div class="ef-mcard__head">
            <div class="ef-mcard__id">
              <span class="ef-mcard__code">{{ row.code || '—' }} · {{ row.name }}</span>
              <span v-if="row.description" class="ef-mcard__sub">{{ row.description }}</span>
            </div>
            <SoftBadge
              :variant="row.active ? 'success' : 'muted'"
              :label="row.active ? 'Đang sử dụng' : 'Đã ẩn'"
            />
          </div>

          <dl class="ef-mcard__meta">
            <div>
              <dt>Chu kỳ sinh trưởng</dt>
              <dd>{{ formatDays(row.growthCycleDays) }}</dd>
            </div>
            <div>
              <dt>Độ Brix</dt>
              <dd>
                {{ formatBrixRange(row.minBrix, row.maxBrix) }}
                <span
                  v-if="hasTolerance(row.toleranceMinBrix, row.toleranceMaxBrix)"
                  class="d-block small text-body-secondary"
                >
                  Dung sai: {{ formatBrixRange(row.toleranceMinBrix, row.toleranceMaxBrix) }}
                </span>
              </dd>
            </div>
            <div>
              <dt>Khối lượng</dt>
              <dd>
                {{ formatWeightRange(row.minWeight, row.maxWeight) }}
                <span
                  v-if="hasTolerance(row.toleranceMinWeight, row.toleranceMaxWeight)"
                  class="d-block small text-body-secondary"
                >
                  Dung sai: {{ formatWeightRange(row.toleranceMinWeight, row.toleranceMaxWeight) }}
                </span>
              </dd>
            </div>
            <div>
              <dt>Số ngày cách ly</dt>
              <dd>{{ formatDays(row.minIsolationDays) }}</dd>
            </div>
            <div>
              <dt>Số lô</dt>
              <dd>{{ row.batchCount ?? 0 }}</dd>
            </div>
          </dl>

          <div class="ef-mcard__actions">
            <BButton size="sm" variant="outline-primary" @click="openEdit(row)">Sửa</BButton>
            <BButton
              v-if="row.batchCount > 0"
              size="sm"
              variant="outline-danger"
              @click="openStop(row)"
            >
              Ngừng dùng
            </BButton>
            <BButton v-else size="sm" variant="outline-danger" @click="openDelete(row)">Xóa</BButton>
          </div>
        </article>
      </div>

      <PagerBar
        :page="pager.page.value"
        :size="pager.size.value"
        :total="pager.total.value"
        :has-more="hasMore"
        :loading="loading"
        unit="giống"
        @update:page="pager.goTo"
        @update:size="(value: number) => (pager.size.value = value)"
        @load-more="loadMore"
      />
    </section>

    <BModal v-model="showModal" :title="editing ? 'Sửa giống dưa' : 'Thêm giống dưa'" size="lg" centered>
      <BAlert v-if="modalError" :model-value="true" variant="danger" dismissible>
        {{ modalError }}
      </BAlert>
      <form class="d-flex flex-column gap-3" novalidate @submit.prevent="submit">
        <div class="row g-3">
          <div class="col-12 col-sm-5">
            <label class="form-label" for="v-code">Mã giống <span class="text-danger">*</span></label>
            <BFormInput
              id="v-code"
              v-model="form.code"
              required
              maxlength="32"
              placeholder="VD: DL-NHAT01"
              :disabled="codeLocked"
            />
            <div v-if="codeLocked" class="form-text">Không thể đổi mã khi đã có lô sử dụng.</div>
          </div>
          <div class="col-12 col-sm-7">
            <label class="form-label" for="v-name">Tên giống <span class="text-danger">*</span></label>
            <BFormInput id="v-name" v-model="form.name" required maxlength="128" placeholder="VD: Dưa lưới Ichiba" />
          </div>
        </div>
        <div class="row g-3">
          <div class="col-12 col-sm-6">
            <label class="form-label" for="v-cycle">Chu kỳ sinh trưởng (ngày)</label>
            <BFormInput id="v-cycle" v-model="form.growthCycleDays" type="number" min="1" max="365" placeholder="VD: 75" />
          </div>
          <div class="col-12 col-sm-6">
            <label class="form-label" for="v-iso">Cách ly tối thiểu (ngày)</label>
            <BFormInput id="v-iso" v-model="form.minIsolationDays" type="number" min="0" max="180" placeholder="VD: 14" />
          </div>
        </div>

        <div class="border-top pt-3">
          <div class="fw-semibold small text-body-secondary mb-2">Tiêu chuẩn QC (bắt buộc)</div>
          <div class="row g-3">
            <div class="col-6 col-sm-3">
              <label class="form-label" for="v-min-brix">Brix tối thiểu (°Bx) <span class="text-danger">*</span></label>
              <BFormInput id="v-min-brix" v-model="form.minBrix" type="number" step="0.1" min="0" max="30" required placeholder="VD: 14.0" />
            </div>
            <div class="col-6 col-sm-3">
              <label class="form-label" for="v-max-brix">Brix tối đa (°Bx) <span class="text-danger">*</span></label>
              <BFormInput id="v-max-brix" v-model="form.maxBrix" type="number" step="0.1" min="0" max="30" required placeholder="VD: 16.5" />
            </div>
            <div class="col-6 col-sm-3">
              <label class="form-label" for="v-min-weight">KL tối thiểu (kg) <span class="text-danger">*</span></label>
              <BFormInput id="v-min-weight" v-model="form.minWeight" type="number" step="0.05" min="0.1" max="10" required placeholder="VD: 1.2" />
            </div>
            <div class="col-6 col-sm-3">
              <label class="form-label" for="v-max-weight">KL tối đa (kg) <span class="text-danger">*</span></label>
              <BFormInput id="v-max-weight" v-model="form.maxWeight" type="number" step="0.05" min="0.1" max="10" required placeholder="VD: 2.0" />
            </div>
          </div>
        </div>

        <div class="border-top pt-3">
          <div class="fw-semibold small text-body-secondary mb-2">Khoảng dung sai QC (tuỳ chọn)</div>
          <div class="row g-3">
            <div class="col-6 col-sm-3">
              <label class="form-label" for="v-tol-min-brix">Dung sai Brix min (°Bx)</label>
              <BFormInput id="v-tol-min-brix" v-model="form.toleranceMinBrix" type="number" step="0.1" min="0" max="30" placeholder="VD: 13.0" />
            </div>
            <div class="col-6 col-sm-3">
              <label class="form-label" for="v-tol-max-brix">Dung sai Brix max (°Bx)</label>
              <BFormInput id="v-tol-max-brix" v-model="form.toleranceMaxBrix" type="number" step="0.1" min="0" max="30" placeholder="VD: 17.0" />
            </div>
            <div class="col-6 col-sm-3">
              <label class="form-label" for="v-tol-min-weight">Dung sai KL min (kg)</label>
              <BFormInput id="v-tol-min-weight" v-model="form.toleranceMinWeight" type="number" step="0.05" min="0.1" max="10" placeholder="VD: 1.0" />
            </div>
            <div class="col-6 col-sm-3">
              <label class="form-label" for="v-tol-max-weight">Dung sai KL max (kg)</label>
              <BFormInput id="v-tol-max-weight" v-model="form.toleranceMaxWeight" type="number" step="0.05" min="0.1" max="10" placeholder="VD: 2.2" />
            </div>
          </div>
        </div>

        <div>
          <label class="form-label" for="v-desc">Mô tả</label>
          <BFormTextarea id="v-desc" v-model="form.description" rows="2" maxlength="1000" />
        </div>
        <div v-if="editing">
          <span class="form-label d-block">Trạng thái</span>
          <EfSelect
            id="v-active"
            v-model="form.active"
            label="trạng thái"
            :searchable="false"
            :options="activeItems"
          />
        </div>
      </form>
      <template #footer>
        <BButton variant="outline-secondary" :disabled="isSaving" @click="showModal = false">
          Hủy
        </BButton>
        <BButton variant="primary" :disabled="isSaving" @click="submit">
          {{ isSaving ? 'Đang lưu...' : 'Lưu' }}
        </BButton>
      </template>
    </BModal>

    <BModal v-model="showDeleteModal" title="Xóa giống dưa" centered>
      <BAlert v-if="deleteError" :model-value="true" variant="danger" dismissible>
        {{ deleteError }}
      </BAlert>
      <p class="mb-0">
        Bạn có chắc muốn xóa giống <strong>{{ deleteTarget?.name }}</strong>?
      </p>
      <template #footer>
        <BButton variant="outline-secondary" :disabled="isDeleting" @click="showDeleteModal = false">
          Hủy
        </BButton>
        <BButton variant="danger" :disabled="isDeleting" @click="confirmRemove">
          {{ isDeleting ? 'Đang xóa...' : 'Xóa' }}
        </BButton>
      </template>
    </BModal>

    <BModal v-model="showStopModal" title="Ngừng dùng giống dưa" centered>
      <BAlert v-if="stopError" :model-value="true" variant="danger" dismissible>{{ stopError }}</BAlert>
      <p class="mb-2">
        Giống <strong>{{ stopTarget?.name }}</strong> đang được
        <strong>{{ stopTarget?.batchCount }}</strong> lô sử dụng nên không thể xóa.
      </p>
      <p class="mb-0 text-body-secondary">
        Chuyển sang <strong>ngừng dùng</strong> để giống không còn xuất hiện khi tạo lô mới.
        Các lô đã có vẫn giữ nguyên lịch sử.
      </p>
      <template #footer>
        <BButton variant="outline-secondary" :disabled="isSaving" @click="showStopModal = false">
          Hủy
        </BButton>
        <BButton variant="danger" :disabled="isSaving" @click="confirmStop">
          {{ isSaving ? 'Đang lưu...' : 'Ngừng dùng' }}
        </BButton>
      </template>
    </BModal>
  </div>
</template>

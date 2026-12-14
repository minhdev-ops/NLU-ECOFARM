<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import EfFilterPanel from '@/components/common/EfFilterPanel.vue'
import EfSelect from '@/components/common/EfSelect.vue'
import PageHeader from '@/components/common/PageHeader.vue'
import EfFocusStrip from '@/components/common/EfFocusStrip.vue'
import PagerBar from '@/components/common/PagerBar.vue'
import SortHeader from '@/components/common/SortHeader.vue'
import { useDebounced } from '@/composables/useDebounced'
import { useSortable } from '@/composables/useSortable'
import { useTablePage } from '@/composables/useTablePage'
import SoftBadge from '@/components/common/SoftBadge.vue'
import { useDeleteGreenhouseMutation, useGreenhouseList, useSaveGreenhouseMutation } from '@/composables/useGreenhouses'
import { useGreenhouseCountQuery } from '@/composables/useListCounts'
import {
  GREENHOUSE_STATUS_LABELS,
  type Greenhouse,
  type GreenhouseInput,
  type GreenhouseQuery,
  type GreenhouseStatus,
} from '@/api/types/catalog'

const params = ref<GreenhouseQuery>({})

const { items, hasMore, loading, error, load, loadMore } = useGreenhouseList(params)

const { sortKey, sortDir, toggle: toggleSort, sorted } = useSortable(() => items.value)
const pager = useTablePage(() => sorted.value, { initialSize: 10 })
const pageRows = pager.rows
const { save, isSaving, saveError, resetSaveError } = useSaveGreenhouseMutation()
const { remove, isDeleting, deleteError, resetDeleteError } = useDeleteGreenhouseMutation()

onMounted(load)

const { data: greenhouseTotal } = useGreenhouseCountQuery()
const focus = computed(() => {
  const list = items.value ?? []
  return {
    total: list.length,
    active: list.filter((g) => g.status === 'ACTIVE').length,
    maintenance: list.filter((g) => g.status === 'MAINTENANCE').length,
    inactive: list.filter((g) => g.status === 'INACTIVE').length,
    areaSqm: list.reduce((sum, g) => sum + (g.areaSqm ?? 0), 0),
  }
})

const showModal = ref(false)
const editing = ref<Greenhouse | null>(null)
const formError = ref<string | null>(null)
const showDeleteModal = ref(false)
const deleteTarget = ref<Greenhouse | null>(null)
const searchText = ref('')
const statusFilter = ref('')
const form = reactive({
  code: '',
  name: '',
  location: '',
  gpsLat: '',
  gpsLng: '',
  areaSqm: '',
  status: 'ACTIVE' as GreenhouseStatus,
  active: true,
})

const statuses = Object.entries(GREENHOUSE_STATUS_LABELS) as [GreenhouseStatus, string][]

const statusItems = [
  { value: '', label: 'Tất cả trạng thái' },
  ...statuses.map(([value, label]) => ({ value, label })),
]
const badgeVariant: Record<GreenhouseStatus, 'success' | 'muted' | 'warning'> = {
  ACTIVE: 'success',
  INACTIVE: 'muted',
  MAINTENANCE: 'warning',
}

const resetForm = () => {
  form.code = ''
  form.name = ''
  form.location = ''
  form.gpsLat = ''
  form.gpsLng = ''
  form.areaSqm = ''
  form.status = 'ACTIVE'
  form.active = true
}

const openCreate = () => {
  editing.value = null
  resetForm()
  formError.value = null
  resetSaveError()
  showModal.value = true
}

const openEdit = (row: Greenhouse) => {
  editing.value = row
  form.code = row.code ?? ''
  form.name = row.name
  form.location = row.location ?? ''
  form.gpsLat = row.gpsLat?.toString() ?? ''
  form.gpsLng = row.gpsLng?.toString() ?? ''
  form.areaSqm = row.areaSqm?.toString() ?? ''
  form.status = row.status
  form.active = row.active
  formError.value = null
  resetSaveError()
  showModal.value = true
}

const toNumberOrNull = (value: string) => (value.trim() === '' ? null : Number(value))

const submit = async () => {
  formError.value = null
  const code = form.code.trim().toUpperCase()
  const name = form.name.trim()
  if (!code) {
    formError.value = 'Vui lòng nhập mã nhà màng.'
    return
  }
  if (!name) {
    formError.value = 'Vui lòng nhập tên nhà màng.'
    return
  }
  const payload: GreenhouseInput = {
    code,
    name,
    location: form.location.trim() || null,
    gpsLat: toNumberOrNull(form.gpsLat),
    gpsLng: toNumberOrNull(form.gpsLng),
    areaSqm: toNumberOrNull(form.areaSqm),
    status: form.status,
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

const hasFilters = computed(() => Boolean(searchText.value.trim() || statusFilter.value))

const applyFilter = () => {
  const next = {
    keyword: searchText.value.trim() || undefined,
    status: statusFilter.value || undefined,
  }
  if (next.keyword === params.value.keyword && next.status === params.value.status) return
  params.value = next
  load()
}

const debouncedSearch = useDebounced(searchText, 300)
watch(debouncedSearch, applyFilter)
watch(statusFilter, applyFilter)

const stopTarget = ref<Greenhouse | null>(null)
const showStopModal = ref(false)
const stopError = ref<string | null>(null)

const openStop = (row: Greenhouse) => {
  stopTarget.value = row
  stopError.value = null
  showStopModal.value = true
}

const confirmStop = async () => {
  const row = stopTarget.value
  if (!row) return
  try {
    await save({
      id: row.id,
      data: {
        code: row.code ?? `GH-${row.id}`,
        name: row.name,
        location: row.location,
        gpsLat: row.gpsLat,
        gpsLng: row.gpsLng,
        areaSqm: row.areaSqm,
        status: 'INACTIVE',
        version: row.version,
      },
    })
    showStopModal.value = false
    stopTarget.value = null
    await load()
  } catch (err) {
    stopError.value = err instanceof Error ? err.message : 'Không ngừng canh tác được nhà màng này.'
  }
}

const openDelete = (row: Greenhouse) => {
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
  statusFilter.value = ''
  params.value = {}
  load()
}

const formatArea = (value: number | null) =>
  value == null ? '—' : `${value.toLocaleString('vi-VN')} m²`
const isNum = (v: number | null): v is number => v != null && Number.isFinite(v)
const hasGps = (row: Greenhouse) => isNum(row.gpsLat) && isNum(row.gpsLng)
const formatGps = (row: Greenhouse) =>
  hasGps(row) ? `${row.gpsLat}, ${row.gpsLng}` : '—'
const mapsUrl = (row: Greenhouse) => `https://www.google.com/maps/search/?api=1&query=${row.gpsLat},${row.gpsLng}`
const codeLocked = computed(() => Boolean(editing.value && (editing.value.batchCount ?? 0) > 0 && editing.value.code))
const modalError = computed(() => formError.value || saveError.value)
</script>

<template>
  <div>
    <PageHeader
      title="Quản lý nhà màng"
    >
      <template #actions>
        <BButton variant="primary" aria-label="+ Thêm nhà màng" @click="openCreate">
          <FontAwesomeIcon icon="plus" aria-hidden="true" /> Thêm nhà màng
        </BButton>
      </template>
    </PageHeader>

    <EfFocusStrip
      lead-label="Nhà màng"
      :lead-value="greenhouseTotal ?? focus.total"
      :lead-hint="typeof greenhouseTotal === 'number'
        ? `Trong trang này: ${focus.active}/${focus.total} đang canh tác.`
        : `${focus.active}/${focus.total} nhà màng đã tải đang canh tác.`"
      :tone="focus.active === 0 ? 'danger' : 'agri'"
      :items="[
        { label: 'Bảo trì', value: focus.maintenance, tone: 'warn' },
        { label: 'Ngừng canh tác', value: focus.inactive, tone: 'muted' },
        { label: 'Tổng diện tích', value: `${(focus.areaSqm / 10_000).toLocaleString('vi-VN', { maximumFractionDigits: 2 })} ha` },
      ]"
    />

    <EfFilterPanel :active="hasFilters" @reset="resetFilter">
      <div class="ef-toolbar">
        <div class="ef-toolbar__field ef-toolbar__field--grow">
          <label class="ef-label" for="gh-search">Tìm kiếm</label>
          <BFormInput
            id="gh-search"
            v-model="searchText"
            placeholder="Nhập mã, tên hoặc vị trí nhà màng"
          />
        </div>
        <div class="ef-toolbar__field">
          <span class="ef-label d-block">Trạng thái</span>
          <EfSelect
            id="gh-status-filter"
            v-model="statusFilter"
            label="trạng thái"
            placeholder="Tất cả trạng thái"
            :searchable="false"
            :options="statusItems"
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
      <BAlert v-if="error" variant="danger" class="m-4 mb-0">
        <FontAwesomeIcon icon="circle-exclamation" aria-hidden="true" />
        <span class="flex-grow-1">Không tải được danh sách nhà màng: {{ error }}</span>
        <BButton size="sm" variant="outline-secondary" @click="load()">Thử lại</BButton>
      </BAlert>

      <div v-if="loading && items.length === 0" class="ef-panel__body">
        <div v-for="n in 4" :key="n" class="ef-skeleton mb-2" style="height: 38px" />
      </div>

      <div v-else-if="!error" class="ef-table-wrap d-none d-xl-block">
        <table class="table">
          <thead>
            <tr>
              <SortHeader field="code" :sort-key="sortKey" :sort-dir="sortDir" @toggle="toggleSort">Mã nhà màng</SortHeader>
              <SortHeader field="name" :sort-key="sortKey" :sort-dir="sortDir" @toggle="toggleSort">Nhà màng</SortHeader>
              <th scope="col">Vị trí / GPS</th>
              <SortHeader field="areaSqm" :sort-key="sortKey" :sort-dir="sortDir" class="text-end" numeric @toggle="toggleSort">Diện tích</SortHeader>
              <SortHeader field="batchCount" :sort-key="sortKey" :sort-dir="sortDir" class="text-end" numeric @toggle="toggleSort">Số lô</SortHeader>
              <SortHeader field="status" :sort-key="sortKey" :sort-dir="sortDir" @toggle="toggleSort">Trạng thái</SortHeader>
              <th scope="col" class="text-end">Thao tác</th>
            </tr>
          </thead>
          <tbody>
            <tr v-if="pageRows.length === 0">
              <td colspan="7">
                <div class="ef-empty">
                  <span class="ef-empty__icon">
                    <FontAwesomeIcon icon="warehouse" aria-hidden="true" />
                  </span>
                  <template v-if="hasFilters">
                    <p class="ef-empty__title">Không tìm thấy nhà màng phù hợp</p>
                    <p class="ef-empty__text">Thử từ khoá khác hoặc xoá bộ lọc.</p>
                    <BButton size="sm" variant="outline-secondary" @click="resetFilter">Xóa lọc</BButton>
                  </template>
                  <template v-else>
                    <p class="ef-empty__title">Chưa có nhà màng nào</p>
                    <p class="ef-empty__text">Thêm nhà màng đầu tiên để tạo lô canh tác.</p>
                  </template>
                </div>
              </td>
            </tr>
            <tr v-for="row in pageRows" :key="row.id">
              <td class="ef-mono fw-semibold">{{ row.code || '—' }}</td>
              <td class="ef-cell-strong">{{ row.name }}</td>
              <td class="text-body-secondary">
                <div v-if="hasGps(row)">
                  <a :href="mapsUrl(row)" target="_blank" rel="noopener noreferrer" :title="`GPS: ${formatGps(row)}`">
                    <FontAwesomeIcon icon="location-dot" />
                    {{ row.location || 'Xem trên Google Maps' }}
                  </a>
                </div>
                <div v-else>{{ row.location || '—' }}</div>
              </td>
              <td class="ef-cell-num">{{ formatArea(row.areaSqm) }}</td>
              <td class="ef-cell-num">{{ row.batchCount ?? 0 }}</td>
              <td>
                <SoftBadge
                  :variant="badgeVariant[row.status]"
                  :label="GREENHOUSE_STATUS_LABELS[row.status] ?? row.status"
                />
              </td>
              <td class="ef-cell-actions">
                <BButton size="sm" variant="outline-primary" @click="openEdit(row)">Sửa</BButton>
                <BButton
                  v-if="row.batchCount > 0"
                  size="sm"
                  variant="outline-danger"
                  class="ms-1"
                  :title="`Đang có ${row.batchCount} lô tại nhà màng này — chỉ có thể ngừng canh tác`"
                  @click="openStop(row)"
                >
                  Ngừng canh tác
                </BButton>
                <BButton
                  v-else
                  size="sm"
                  variant="outline-danger"
                  class="ms-1"
                  title="Xóa nhà màng này"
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
          <FontAwesomeIcon icon="warehouse" aria-hidden="true" />
        </span>
        <template v-if="hasFilters">
          <p class="ef-empty__title">Không tìm thấy nhà màng phù hợp</p>
          <p class="ef-empty__text">Thử từ khoá khác hoặc xoá bộ lọc.</p>
          <BButton size="sm" variant="outline-secondary" @click="resetFilter">Xóa lọc</BButton>
        </template>
        <template v-else>
          <p class="ef-empty__title">Chưa có nhà màng nào</p>
          <p class="ef-empty__text">Thêm nhà màng đầu tiên để tạo lô canh tác.</p>
        </template>
      </div>

      <div v-else-if="!error && pageRows.length" class="d-xl-none">
        <article v-for="row in pageRows" :key="`m-${row.id}`" class="ef-mcard">
          <div class="ef-mcard__head">
            <div class="ef-mcard__id">
              <span class="ef-mcard__code">{{ row.code || '—' }} · {{ row.name }}</span>
              <span v-if="hasGps(row)" class="ef-mcard__sub">
                <a :href="mapsUrl(row)" target="_blank" rel="noopener noreferrer" :title="`GPS: ${formatGps(row)}`">
                  <FontAwesomeIcon icon="location-dot" />
                  {{ row.location || 'Xem trên Google Maps' }}
                </a>
              </span>
              <span v-else-if="row.location" class="ef-mcard__sub">{{ row.location }}</span>
            </div>
            <SoftBadge
              :variant="badgeVariant[row.status]"
              :label="GREENHOUSE_STATUS_LABELS[row.status] ?? row.status"
            />
          </div>

          <dl class="ef-mcard__meta">
            <div>
              <dt>Diện tích</dt>
              <dd>{{ formatArea(row.areaSqm) }}</dd>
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
              Ngừng canh tác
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
        unit="nhà màng"
        @update:page="pager.goTo"
        @update:size="(value: number) => (pager.size.value = value)"
        @load-more="loadMore"
      />
    </section>

    <BModal v-model="showModal" :title="editing ? 'Sửa nhà màng' : 'Thêm nhà màng'" centered>
      <BAlert v-if="modalError" :model-value="true" variant="danger" dismissible>
        {{ modalError }}
      </BAlert>
      <form class="d-flex flex-column gap-3" novalidate @submit.prevent="submit">
        <div class="row g-3">
          <div class="col-12 col-sm-5">
            <label class="form-label" for="gh-code">Mã nhà màng</label>
            <BFormInput
              id="gh-code"
              v-model="form.code"
              required
              maxlength="32"
              placeholder="VD: GH-01"
              :disabled="codeLocked"
            />
            <div v-if="codeLocked" class="form-text">Không thể đổi mã khi đã có lô sử dụng.</div>
          </div>
          <div class="col-12 col-sm-7">
            <label class="form-label" for="gh-name">Tên nhà màng</label>
            <BFormInput id="gh-name" v-model="form.name" required maxlength="255" placeholder="VD: Nhà màng số 1" />
          </div>
        </div>
        <div>
          <label class="form-label" for="gh-location">Vị trí</label>
          <BFormInput id="gh-location" v-model="form.location" maxlength="500" placeholder="VD: Khu A, Trại thực nghiệm NLU" />
        </div>
        <div class="row g-3">
          <div class="col-12 col-sm-6">
            <label class="form-label" for="gh-lat">Vĩ độ (GPS Lat)</label>
            <BFormInput id="gh-lat" v-model="form.gpsLat" type="number" step="any" min="-90" max="90" placeholder="VD: 10.8712" />
          </div>
          <div class="col-12 col-sm-6">
            <label class="form-label" for="gh-lng">Kinh độ (GPS Lng)</label>
            <BFormInput id="gh-lng" v-model="form.gpsLng" type="number" step="any" min="-180" max="180" placeholder="VD: 106.7915" />
          </div>
        </div>
        <div class="row g-3">
          <div class="col-12 col-sm-6">
            <label class="form-label" for="gh-area">Diện tích (m²)</label>
            <BFormInput id="gh-area" v-model="form.areaSqm" type="number" step="any" min="0" />
          </div>
          <div class="col-12 col-sm-6">
            <span class="form-label d-block">Trạng thái</span>
            <EfSelect
              id="gh-status"
              v-model="form.status"
              label="trạng thái nhà màng"
              :searchable="false"
              :options="statusItems.filter((s) => s.value !== '')"
            />
          </div>
        </div>
        <div v-if="editing">
          <span class="form-label d-block">Trạng thái hiển thị</span>
          <EfSelect
            id="gh-active"
            v-model="form.active"
            label="trạng thái hiển thị"
            :searchable="false"
            :options="[{ value: true, label: 'Đang sử dụng' }, { value: false, label: 'Đã xóa' }]"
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

    <BModal v-model="showDeleteModal" title="Xóa nhà màng" centered>
      <BAlert v-if="deleteError" variant="danger" dismissible>
        {{ deleteError }}
      </BAlert>
      <p class="mb-0">
        Bạn có chắc muốn xóa nhà màng <strong>{{ deleteTarget?.name }}</strong>?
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

    <BModal v-model="showStopModal" title="Ngừng canh tác nhà màng" centered>
      <BAlert v-if="stopError" variant="danger" dismissible>{{ stopError }}</BAlert>
      <p class="mb-2">
        Nhà màng <strong>{{ stopTarget?.name }}</strong> đang có
        <strong>{{ stopTarget?.batchCount }}</strong> lô nên không thể xóa.
      </p>
      <p class="mb-0 text-body-secondary">
        Chuyển sang <strong>ngừng canh tác</strong> để nhà màng không còn được chọn khi tạo lô mới.
        Các lô hiện có vẫn giữ nguyên.
      </p>
      <template #footer>
        <BButton variant="outline-secondary" :disabled="isSaving" @click="showStopModal = false">
          Hủy
        </BButton>
        <BButton variant="danger" :disabled="isSaving" @click="confirmStop">
          {{ isSaving ? 'Đang lưu...' : 'Ngừng canh tác' }}
        </BButton>
      </template>
    </BModal>
  </div>
</template>

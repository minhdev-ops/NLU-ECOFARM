<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import EfFilterPanel from '@/components/common/EfFilterPanel.vue'
import EfDatePicker from '@/components/common/EfDatePicker.vue'
import EfSelect from '@/components/common/EfSelect.vue'
import PageHeader from '@/components/common/PageHeader.vue'
import EfFocusStrip from '@/components/common/EfFocusStrip.vue'
import PagerBar from '@/components/common/PagerBar.vue'
import SortHeader from '@/components/common/SortHeader.vue'
import { useSortable } from '@/composables/useSortable'
import { useTablePage } from '@/composables/useTablePage'
import SoftBadge from '@/components/common/SoftBadge.vue'
import { catalogService } from '@/api/services/catalog.service'
import { formatDate } from '@/api/types/batch'
import { useCertificateList, useSaveCertificateMutation } from '@/composables/useCertificates'
import {
  CERT_TYPE_LABELS,
  type Certificate,
  type CertificateInput,
  type CertificateQuery,
  type Greenhouse,
} from '@/api/types/catalog'

const params = ref<CertificateQuery>({})

const { items, hasMore, loading, error, load, loadMore } = useCertificateList(params)

const searchText = ref('')

/** Lọc theo số chứng nhận / loại ở client — phải khai báo TRƯỚC useSortable
 *  vì useSortable gọi getter ngay lập tức (nếu không sẽ lỗi TDZ). */
const filteredItems = computed(() => {
  const term = searchText.value.trim().toLowerCase()
  if (!term) return items.value
  return items.value.filter((c) => `${c.certNo} ${c.certType}`.toLowerCase().includes(term))
})

// Sắp xếp 3 trạng thái + phân trang phía client.
const { sortKey, sortDir, toggle: toggleSort, sorted } = useSortable(() => filteredItems.value)
const pager = useTablePage(() => sorted.value, { initialSize: 10 })
const pageRows = pager.rows
const { save, isSaving, saveError, resetSaveError } = useSaveCertificateMutation()

/**
 * Xem chứng nhận: mở hồ sơ của một dòng (kể cả tệp đính kèm).
 * Trước đây ô "Tệp" chỉ in khoá tệp thô, không bấm được nên người dùng không xem
 * được chứng chỉ đã lưu.
 */
const detailRow = ref<Certificate | null>(null)
const showDetail = ref(false)

const openDetail = (row: Certificate) => {
  detailRow.value = row
  showDetail.value = true
}

const greenhouses = ref<Greenhouse[]>([])

/* Điểm nhắn: chứng nhận sắp hết hạn là việc phải xử lý — hiện lên đầu tiên. */
const focus = computed(() => {
  const list = items.value ?? []
  const within = (lo: number, hi: number) =>
    list.filter((c) => {
      const d = daysLeft(c.validTo)
      return d !== null && d >= lo && d <= hi
    }).length

  const expiring = within(0, 60)
  const expired = list.filter((c) => {
    const d = daysLeft(c.validTo)
    return d !== null && d < 0
  }).length
  return {
    total: list.length,
    expiring,
    soon: within(0, 30),
    expired,
    valid: list.filter((c) => {
      const d = daysLeft(c.validTo)
      return d === null || d > 30
    }).length,
  }
})

onMounted(async () => {
  load()
  try {
    greenhouses.value = await catalogService.fetchAllGreenhouses()
  } catch {
    // Bỏ qua — danh sách nhà màng để trống, bảng vẫn hiển thị bình thường
  }
})

const showModal = ref(false)
const editing = ref<Certificate | null>(null)
const greenhouseFilter = ref('')
const expiringFilter = ref('')

const hasFilters = computed(() =>
  Boolean(greenhouseFilter.value || expiringFilter.value || searchText.value.trim()),
)
const form = reactive({
  greenhouseId: '',
  certType: 'VIETGAP',
  certNo: '',
  validFrom: '',
  validTo: '',
  fileKey: '',
  active: true,
})

const certTypes = Object.entries(CERT_TYPE_LABELS)
const certTypeItems = certTypes.map(([value, label]) => ({ value, label }))

const greenhouseFilterItems = computed(() => [
  { value: '', label: 'Tất cả nhà màng' },
  ...greenhouses.value.map((item) => ({ value: String(item.id), label: item.name, meta: item.location ?? undefined })),
])

const expiringItems = [
  { value: '', label: 'Tất cả thời hạn' },
  { value: '30', label: 'Sắp hết hạn (30 ngày tới)' },
  { value: '90', label: 'Sắp hết hạn (90 ngày tới)' },
]

const missingGreenhouseId = computed(() => {
  const id = editing.value?.greenhouseId
  return id != null && !greenhouses.value.some((item) => item.id === id) ? id : null
})

/** Nhà màng trong form, kèm mục dự phòng khi chứng nhận trỏ tới nhà màng cũ. */
const certGreenhouseItems = computed(() => {
  const items = greenhouses.value.map((item) => ({
    value: String(item.id),
    label: item.name,
    meta: item.location ?? undefined,
  }))
  const missing = missingGreenhouseId.value
  if (missing != null && !items.some((item) => item.value === String(missing))) {
    items.unshift({
      value: String(missing),
      label: `#${missing}`,
      meta: 'Nhà màng hiện tại (không có trong danh sách đang sử dụng)',
    })
  }
  return items
})

const daysLeft = (validTo: string | null): number | null => {
  if (!validTo) return null
  const to = new Date(`${validTo}T00:00:00`)
  const now = new Date()
  now.setHours(0, 0, 0, 0)
  return Math.round((to.getTime() - now.getTime()) / 86_400_000)
}

const expiryBadge = (validTo: string | null) => {
  const days = daysLeft(validTo)
  if (days == null) return { variant: 'muted' as const, label: '—' }
  if (days < 0) return { variant: 'danger' as const, label: 'Hết hạn' }
  // Còn nhiều ngày = thông tin trung tính. Chỉ ≤30 ngày mới là "cần chú ý",
  // nếu tô xanh success thì người đọc hiểu nhầm 33 ngày là "tốt".
  if (days <= 30) return { variant: 'warning' as const, label: `Còn ${days} ngày` }
  return { variant: 'muted' as const, label: `Còn ${days} ngày` }
}

const greenhouseLabel = (id: number | null): string => {
  if (id == null) return '—'
  const greenhouse = greenhouses.value.find((item) => item.id === id)
  return greenhouse ? greenhouse.name : `#${id}`
}

const openCreate = () => {
  editing.value = null
  form.greenhouseId = ''
  form.certType = 'VIETGAP'
  form.certNo = ''
  form.validFrom = ''
  form.validTo = ''
  form.fileKey = ''
  form.active = true
  resetSaveError()
  showModal.value = true
}

const openEdit = (row: Certificate) => {
  editing.value = row
  form.greenhouseId = row.greenhouseId?.toString() ?? ''
  form.certType = row.certType
  form.certNo = row.certNo
  form.validFrom = row.validFrom ?? ''
  form.validTo = row.validTo ?? ''
  form.fileKey = row.fileKey ?? ''
  form.active = row.active
  resetSaveError()
  showModal.value = true
}

const submit = async () => {
  const payload: CertificateInput = {
    greenhouseId: form.greenhouseId === '' ? null : Number(form.greenhouseId),
    certType: form.certType,
    certNo: form.certNo.trim(),
    validFrom: form.validFrom,
    validTo: form.validTo,
    fileKey: form.fileKey.trim() || undefined,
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

watch(greenhouseFilter, () => {
  params.value = {
    ...params.value,
    greenhouseId: greenhouseFilter.value === '' ? undefined : Number(greenhouseFilter.value),
  }
  load()
})

watch(expiringFilter, () => {
  params.value = {
    ...params.value,
    expiringInDays: expiringFilter.value === '' ? undefined : Number(expiringFilter.value),
  }
  load()
})

const resetFilter = () => {
  searchText.value = ''
  greenhouseFilter.value = ''
  expiringFilter.value = ''
  params.value = {}
  load()
}
</script>

<template>
  <div>
    <PageHeader
      title="Quản lý chứng nhận"
      subtitle="VietGAP, GlobalGAP và Organic — theo dõi hiệu lực và cảnh báo gia hạn."
    >
      <template #actions>
        <BButton variant="primary" aria-label="+ Thêm chứng nhận" @click="openCreate">
          <FontAwesomeIcon icon="plus" aria-hidden="true" /> Thêm chứng nhận
        </BButton>
      </template>
    </PageHeader>

    <EfFocusStrip
      lead-label="Chứng nhận còn hiệu lực"
      :lead-value="focus.valid"
      :lead-hint="focus.expiring > 0 || focus.expired > 0
        ? `${focus.soon} trong 30 ngày · ${focus.expiring - focus.soon} trong 31–60 ngày · ${focus.expired} đã hết hạn.`
        : 'Không có chứng nhận nào hết hạn trong 60 ngày tới.'"
      :tone="focus.expired > 0 ? 'danger' : focus.expiring > 0 ? 'warn' : 'agri'"
      :items="[
        { label: 'Hết hạn ≤30 ngày', value: focus.soon, tone: focus.soon > 0 ? 'warn' : 'muted' },
        { label: '31–60 ngày', value: focus.expiring - focus.soon, tone: 'warn' },
        { label: 'Đã hết hạn', value: focus.expired, tone: focus.expired > 0 ? 'danger' : 'muted' },
        { label: 'Tổng đã tải', value: focus.total },
      ]"
    />

    <EfFilterPanel :active="hasFilters" @reset="resetFilter">
      <div class="ef-toolbar">
        <div class="ef-toolbar__field ef-toolbar__field--grow">
          <label class="ef-label" for="c-search">Tìm kiếm</label>
          <BFormInput id="c-search" v-model="searchText" placeholder="Số chứng nhận hoặc loại" />
        </div>
        <div class="ef-toolbar__field">
          <span class="ef-label d-block">Nhà màng</span>
          <EfSelect
            id="c-greenhouse"
            v-model="greenhouseFilter"
            label="nhà màng"
            placeholder="Tất cả nhà màng"
            :options="greenhouseFilterItems"
          />
        </div>
        <div class="ef-toolbar__field">
          <span class="ef-label d-block">Thời hạn</span>
          <EfSelect
            id="c-expiring"
            v-model="expiringFilter"
            label="thời hạn"
            placeholder="Tất cả thời hạn"
            :searchable="false"
            :options="expiringItems"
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
        <span class="flex-grow-1">Không tải được danh sách chứng nhận: {{ error }}</span>
        <BButton size="sm" variant="outline-secondary" @click="load()">Thử lại</BButton>
      </BAlert>

      <div v-if="loading && items.length === 0" class="ef-panel__body">
        <div v-for="n in 4" :key="n" class="ef-skeleton mb-2" style="height: 38px" />
      </div>

      <div v-else-if="!error" class="ef-table-wrap d-none d-xl-block">
        <table class="table">
          <thead>
            <tr>
              <SortHeader field="certificateNumber" :sort-key="sortKey" :sort-dir="sortDir" @toggle="toggleSort">Số chứng nhận</SortHeader>
              <SortHeader field="certType" :sort-key="sortKey" :sort-dir="sortDir" @toggle="toggleSort">Loại</SortHeader>
              <SortHeader field="greenhouseCode" :sort-key="sortKey" :sort-dir="sortDir" @toggle="toggleSort" class="d-none d-md-table-cell">Nhà màng</SortHeader>
              <SortHeader field="validTo" :sort-key="sortKey" :sort-dir="sortDir" @toggle="toggleSort" class="d-none d-md-table-cell">Hiệu lực</SortHeader>
              <th scope="col">Còn lại</th>
              <th scope="col" class="d-none d-md-table-cell">Tệp</th>
              <th scope="col" class="text-end">Thao tác</th>
            </tr>
          </thead>
          <tbody>
            <tr v-if="items.length === 0">
              <td colspan="7">
                <div class="ef-empty">
                  <span class="ef-empty__icon">
                    <FontAwesomeIcon icon="shield-halved" aria-hidden="true" />
                  </span>
                  <template v-if="greenhouseFilter || expiringFilter">
                    <p class="ef-empty__title">Không tìm thấy chứng nhận phù hợp</p>
                    <p class="ef-empty__text">Thử bộ lọc khác hoặc xoá bộ lọc.</p>
                    <BButton size="sm" variant="outline-secondary" @click="resetFilter">Xóa lọc</BButton>
                  </template>
                  <template v-else>
                    <p class="ef-empty__title">Chưa có chứng nhận nào</p>
                    <p class="ef-empty__text">Thêm chứng nhận VietGAP đầu tiên cho nhà màng.</p>
                  </template>
                </div>
              </td>
            </tr>
            <tr v-for="row in pageRows" :key="row.id">
              <td class="ef-cell-strong">
                <button type="button" class="ef-linklike" :title="`Xem chứng nhận ${row.certNo}`" @click="openDetail(row)">
                  {{ row.certNo }}
                </button>
              </td>
              <td>
                <SoftBadge
                  variant="brand"
                  :label="CERT_TYPE_LABELS[row.certType] ?? row.certType"
                  :dot="false"
                />
              </td>
              <td class="d-none d-md-table-cell">{{ greenhouseLabel(row.greenhouseId) }}</td>
              <td class="ef-nowrap text-body-secondary d-none d-md-table-cell">
                {{ formatDate(row.validFrom) }} → {{ formatDate(row.validTo) }}
              </td>
              <td>
                <SoftBadge
                  :variant="expiryBadge(row.validTo).variant"
                  :label="expiryBadge(row.validTo).label"
                />
              </td>
              <td class="d-none d-md-table-cell">
                <a
                  v-if="row.downloadUrl"
                  :href="row.downloadUrl"
                  target="_blank"
                  rel="noopener"
                  class="small fw-semibold text-decoration-none"
                >
                  Tải PDF
                </a>
                <button
                  v-else-if="row.fileKey"
                  type="button"
                  class="ef-linklike ef-linklike--sm text-break"
                  title="Xem chi tiết chứng nhận và tệp đính kèm"
                  @click="openDetail(row)"
                >
                  {{ row.fileKey }}
                </button>
                <span v-else class="small text-body-secondary">—</span>
              </td>
              <td class="ef-cell-actions">
                <BButton size="sm" variant="outline-primary" @click="openEdit(row)">Sửa</BButton>
              </td>
            </tr>
          </tbody>
        </table>
      </div>

      <!-- Điện thoại: bảng 7 cột (413px+) không vừa màn 360px. -->
      <div v-if="!error && pageRows.length" class="d-xl-none">
        <article v-for="row in pageRows" :key="`m-${row.id}`" class="ef-mcard">
          <div class="ef-mcard__head">
            <div class="ef-mcard__id">
              <button type="button" class="ef-mcard__code ef-linklike" @click="openDetail(row)">
                {{ row.certNo }}
              </button>
              <span class="ef-mcard__sub">{{ greenhouseLabel(row.greenhouseId) }}</span>
            </div>
            <SoftBadge :variant="expiryBadge(row.validTo).variant" :label="expiryBadge(row.validTo).label" />
          </div>

          <dl class="ef-mcard__meta">
            <div>
              <dt>Loại</dt>
              <dd>{{ CERT_TYPE_LABELS[row.certType] ?? row.certType }}</dd>
            </div>
            <div>
              <dt>Hiệu lực</dt>
              <dd>{{ formatDate(row.validFrom) }} → {{ formatDate(row.validTo) }}</dd>
            </div>
            <div>
              <dt>Tệp</dt>
              <dd>
                <a
                  v-if="row.downloadUrl"
                  :href="row.downloadUrl"
                  target="_blank"
                  rel="noopener"
                  class="ef-linklike"
                >
                  Tải PDF
                </a>
                <button
                  v-else-if="row.fileKey"
                  type="button"
                  class="ef-linklike"
                  @click="openDetail(row)"
                >
                  Xem tệp
                </button>
                <span v-else>—</span>
              </dd>
            </div>
          </dl>

          <div class="ef-mcard__actions">
            <BButton size="sm" variant="outline-primary" @click="openEdit(row)">Sửa</BButton>
          </div>
        </article>
      </div>

      <PagerBar
        :page="pager.page.value"
        :size="pager.size.value"
        :total="pager.total.value"
        :has-more="hasMore"
        :loading="loading"
        unit="chứng nhận"
        @update:page="pager.goTo"
        @update:size="(value: number) => (pager.size.value = value)"
        @load-more="loadMore"
      />
    </section>

    <BModal v-model="showModal" :title="editing ? 'Sửa chứng nhận' : 'Thêm chứng nhận'" centered>
      <BAlert v-if="saveError" :model-value="true" variant="danger" dismissible>
        {{ saveError }}
      </BAlert>
      <form class="d-flex flex-column gap-3" novalidate @submit.prevent="submit">
        <div>
          <span class="form-label d-block">Nhà màng</span>
          <EfSelect
            id="cert-greenhouse"
            v-model="form.greenhouseId"
            label="nhà màng"
            placeholder="Chọn nhà màng"
            :options="certGreenhouseItems"
          />
        </div>
        <div>
          <span class="form-label d-block">Loại chứng nhận</span>
          <EfSelect
            id="cert-type"
            v-model="form.certType"
            label="loại chứng nhận"
            :searchable="false"
            :options="certTypeItems"
          />
        </div>
        <div>
          <label class="form-label" for="cert-no">Số chứng nhận</label>
          <BFormInput id="cert-no" v-model="form.certNo" required maxlength="64" placeholder="VD: VG-DL-2026-001" />
        </div>
        <div class="row g-3">
          <div class="col-6">
            <span class="form-label d-block">Ngày hiệu lực</span>
            <EfDatePicker id="cert-from" v-model="form.validFrom" label="ngày hiệu lực" />
          </div>
          <div class="col-6">
            <span class="form-label d-block">Ngày hết hạn</span>
            <EfDatePicker id="cert-to" v-model="form.validTo" label="ngày hết hạn" :min="form.validFrom ?? ''" />
          </div>
        </div>
        <div>
          <label class="form-label" for="cert-file">Tệp PDF</label>
          <BFormInput
            id="cert-file"
            v-model="form.fileKey"
            maxlength="255"
            placeholder="Khóa tệp PDF đã tải lên MinIO (nếu có)"
          />
          <p class="ef-help">Tải tệp lên MinIO trước, sau đó nhập khoá tệp (fileKey) vào đây.</p>
        </div>
        <div v-if="editing">
          <span class="form-label d-block">Trạng thái hiển thị</span>
          <EfSelect
            id="cert-active"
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
    <BModal v-model="showDetail" title="Chi tiết chứng nhận" centered ok-only ok-title="Đóng">
      <div v-if="detailRow" class="ef-kv-list mb-0">
        <div class="ef-kv">
          <dt>Số chứng nhận</dt>
          <dd class="ef-mono fw-semibold">{{ detailRow.certNo }}</dd>
        </div>
        <div class="ef-kv">
          <dt>Loại</dt>
          <dd>{{ CERT_TYPE_LABELS[detailRow.certType] ?? detailRow.certType }}</dd>
        </div>
        <div class="ef-kv">
          <dt>Nhà màng</dt>
          <dd>{{ greenhouseLabel(detailRow.greenhouseId) }}</dd>
        </div>
        <div class="ef-kv">
          <dt>Hiệu lực</dt>
          <dd>{{ formatDate(detailRow.validFrom) }} → {{ formatDate(detailRow.validTo) }}</dd>
        </div>
        <div class="ef-kv">
          <dt>Trạng thái</dt>
          <dd class="d-flex align-items-center gap-2">
            <SoftBadge
              :variant="expiryBadge(detailRow.validTo).variant"
              :label="expiryBadge(detailRow.validTo).label"
            />
            <SoftBadge
              :variant="detailRow.active ? 'success' : 'muted'"
              :label="detailRow.active ? 'Đang sử dụng' : 'Đã xóa'"
            />
          </dd>
        </div>
        <div class="ef-kv">
          <dt>Tệp đính kèm</dt>
          <dd>
            <a
              v-if="detailRow.downloadUrl"
              :href="detailRow.downloadUrl"
              target="_blank"
              rel="noopener"
              class="fw-semibold"
            >
              <FontAwesomeIcon icon="arrow-up-right-from-square" aria-hidden="true" />
              Mở tệp chứng nhận
            </a>
            <span v-else class="text-body-secondary">
              {{ detailRow.fileKey || '—' }}<br />
              <span class="small">Tệp chưa có liên kết tải trên máy chủ.</span>
            </span>
          </dd>
        </div>
      </div>
    </BModal>
  </div>
</template>

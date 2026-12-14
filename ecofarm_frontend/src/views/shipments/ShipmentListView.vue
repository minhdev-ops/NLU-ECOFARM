<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import EfFilterPanel from '@/components/common/EfFilterPanel.vue'
import EfDatePicker from '@/components/common/EfDatePicker.vue'
import EfSelect from '@/components/common/EfSelect.vue'
import PageHeader from '@/components/common/PageHeader.vue'
import EfFocusStrip from '@/components/common/EfFocusStrip.vue'
import SoftBadge from '@/components/common/SoftBadge.vue'
import PagerBar from '@/components/common/PagerBar.vue'
import SortHeader from '@/components/common/SortHeader.vue'
import { useSortable } from '@/composables/useSortable'
import { useTablePage } from '@/composables/useTablePage'
import ShipmentFormModal from '@/components/shipment/ShipmentFormModal.vue'
import { useUserStore } from '@/stores'
import {
  useCreateShipmentMutation,
  useShipmentBatchOptionsQuery,
  useShipmentTransitionMutation,
  useShipmentsQuery,
  useUpdateShipmentMutation,
} from '@/composables/useShipments'
import {
  formatShipmentTime,
  shipmentStatusMeta,
  SHIPMENT_STATUS_META,
  type Shipment,
  type ShipmentCreateInput,
  type ShipmentListParams,
  type ShipmentStatus,
  type ShipmentUpdateInput,
} from '@/api/types/shipment'

const userStore = useUserStore()
const roles = computed(() => userStore.user?.role ?? [])
const canCreate = computed(() =>
  roles.value.some((role) => ['ADMIN', 'ENGINEER', 'PACKER'].includes(role)),
)
const canCancel = computed(() =>
  roles.value.some((role) => ['ADMIN', 'ENGINEER'].includes(role)),
)

const batchFilter = ref<number | ''>('')
const statusFilter = ref<ShipmentStatus | ''>('')
const params = ref<ShipmentListParams>({})

const {
  data,
  isPending,
  isError,
  error,
  refetch,
  fetchNextPage,
  hasNextPage,
  isFetchingNextPage,
} = useShipmentsQuery(params)
const batchOptionsQuery = useShipmentBatchOptionsQuery()

const rows = computed<Shipment[]>(() => data.value?.pages.flatMap((page) => page.content) ?? [])

/** Lọc phía client: API chỉ lọc theo lô/trạng thái, còn từ khoá và ngày thì lọc tại đây. */
const keyword = ref('')
const dateFrom = ref('')
const dateTo = ref('')

const filteredRows = computed(() => {
  const term = keyword.value.trim().toLowerCase()
  return rows.value.filter((row) => {
    if (term) {
      const haystack =
        `${row.batchCode} ${row.destination} ${row.vehiclePlate} ${row.greenhouseName}`.toLowerCase()
      if (!haystack.includes(term)) return false
    }
    if (dateFrom.value || dateTo.value) {
      if (!row.shippedAt) return false
      const day = new Date(row.shippedAt).toISOString().slice(0, 10)
      if (dateFrom.value && day < dateFrom.value) return false
      if (dateTo.value && day > dateTo.value) return false
    }
    return true
  })
})

/* Điểm nhắn: số phiếu còn đang trên đường — việc cần theo dõi tiếp. */
const focus = computed(() => {
  const list = rows.value
  return {
    total: list.length,
    transit: list.filter((s) => s.status === 'SHIPPED').length,
    pending: list.filter((s) => s.status === 'PENDING').length,
    delivered: list.filter((s) => s.status === 'DELIVERED').length,
  }
})

// Sắp xếp 3 trạng thái + phân trang phía client.
const { sortKey, sortDir, toggle: toggleSort, sorted } = useSortable(() => filteredRows.value)
const pager = useTablePage(() => sorted.value, { initialSize: 10 })
const pageRows = pager.rows
const batchOptions = computed(() => batchOptionsQuery.data.value ?? [])
const statuses = Object.entries(SHIPMENT_STATUS_META) as [ShipmentStatus, { label: string }][]
const batchFilterItems = computed(() => [
  { value: '', label: 'Tất cả lô' },
  ...(batchOptions.value ?? []).map((batch) => ({ value: batch.id, label: batch.batchCode })),
])
const statusFilterItems = [
  { value: '', label: 'Tất cả trạng thái' },
  ...statuses.map(([value, meta]) => ({ value, label: meta.label })),
]
const hasFilters = computed(() =>
  Boolean(
    batchFilter.value ||
      statusFilter.value ||
      keyword.value.trim() ||
      dateFrom.value ||
      dateTo.value,
  ),
)
const queryError = computed(() => (error.value as Error | null)?.message ?? 'Đã xảy ra lỗi.')

/** Lọc tự động: chọn dropdown là áp dụng ngay, không cần bấm "Lọc dữ liệu". */
const applyFilter = () => {
  const next = {
    batchId: batchFilter.value || undefined,
    status: statusFilter.value || undefined,
  }
  if (next.batchId === params.value.batchId && next.status === params.value.status) return
  params.value = next
}

watch([batchFilter, statusFilter], applyFilter)

const resetFilter = () => {
  batchFilter.value = ''
  statusFilter.value = ''
  keyword.value = ''
  dateFrom.value = ''
  dateTo.value = ''
  applyFilter()
}

const detailRow = ref<Shipment | null>(null)
const showDetail = ref(false)
const openDetail = (row: Shipment) => {
  detailRow.value = row
  showDetail.value = true
}

const createMutation = useCreateShipmentMutation()
const updateMutation = useUpdateShipmentMutation()
const transitionMutation = useShipmentTransitionMutation()

const showForm = ref(false)
const editing = ref<Shipment | null>(null)
const formError = ref<Error | null>(null)
const actionError = ref('')
const isFormPending = computed(
  () => createMutation.isPending.value || updateMutation.isPending.value,
)

const openCreate = () => {
  editing.value = null
  formError.value = null
  showForm.value = true
}

const openEdit = (row: Shipment) => {
  editing.value = row
  formError.value = null
  showForm.value = true
}

const saveShipment = (payload: {
  id?: number
  input: ShipmentCreateInput | ShipmentUpdateInput
}) => {
  formError.value = null
  const onSuccess = () => {
    showForm.value = false
  }
  if (payload.id) {
    updateMutation.mutate(
      { id: payload.id, input: payload.input as ShipmentUpdateInput },
      { onSuccess, onError: (err) => (formError.value = err) },
    )
    return
  }
  createMutation.mutate(payload.input as ShipmentCreateInput, {
    onSuccess,
    onError: (err) => (formError.value = err),
  })
}

const transition = (id: number, action: 'dispatch' | 'receive') => {
  actionError.value = ''
  transitionMutation.mutate(
    { id, action },
    { onError: (err) => (actionError.value = err.message) },
  )
}

const showCancelConfirm = ref(false)
const cancelTarget = ref<Shipment | null>(null)
const cancelError = ref('')

const askCancel = (row: Shipment) => {
  cancelTarget.value = row
  cancelError.value = ''
  showCancelConfirm.value = true
}

const confirmCancel = () => {
  if (!cancelTarget.value) return
  cancelError.value = ''
  transitionMutation.mutate(
    { id: cancelTarget.value.id, action: 'cancel' },
    {
      onSuccess: () => {
        showCancelConfirm.value = false
        cancelTarget.value = null
      },
      onError: (err) => (cancelError.value = err.message),
    },
  )
}
</script>

<template>
  <div>
    <PageHeader
      title="Quản lý phiếu xuất kho"
    >
      <template #actions>
        <BButton v-if="canCreate" variant="primary" @click="openCreate">
          <FontAwesomeIcon icon="plus" aria-hidden="true" />
          Tạo phiếu xuất kho
        </BButton>
      </template>
    </PageHeader>

    <EfFocusStrip
      lead-label="Phiếu đang trên đường"
      :lead-value="focus.transit"
      :lead-hint="focus.pending > 0 ? `${focus.pending} phiếu chờ xuất kho.` : 'Không có phiếu nào chờ xuất kho.'"
      tone="tech"
      :items="[
        { label: 'Chờ xuất kho', value: focus.pending, tone: focus.pending > 0 ? 'warn' : 'muted' },
        { label: 'Đã đến nơi', value: focus.delivered, tone: 'ok' },
        { label: 'Tổng đã tải', value: focus.total },
      ]"
    />

    <EfFilterPanel :active="hasFilters" @reset="resetFilter">
      <div class="ef-toolbar">
        <div class="ef-toolbar__field ef-toolbar__field--grow">
          <label class="ef-label" for="shipment-search">Tìm kiếm</label>
          <BFormInput
            id="shipment-search"
            v-model="keyword"
            placeholder="Mã lô, điểm đến hoặc biển số xe"
          />
        </div>
        <div class="ef-toolbar__field">
          <span class="ef-label d-block">Lô dưa</span>
          <EfSelect
            id="shipment-batch-filter"
            v-model="batchFilter"
            label="lô dưa"
            placeholder="Tất cả lô"
            :options="batchFilterItems"
          />
        </div>
        <div class="ef-toolbar__field">
          <span class="ef-label d-block">Trạng thái</span>
          <EfSelect
            id="shipment-status-filter"
            v-model="statusFilter"
            label="trạng thái"
            placeholder="Tất cả trạng thái"
            :searchable="false"
            :options="statusFilterItems"
          />
        </div>
        <div class="ef-toolbar__field">
          <span class="ef-label d-block">Xuất từ ngày</span>
          <EfDatePicker id="shipment-from" v-model="dateFrom" label="xuất từ ngày" :max="dateTo || ''" />
        </div>
        <div class="ef-toolbar__field">
          <span class="ef-label d-block">Đến ngày</span>
          <EfDatePicker id="shipment-to" v-model="dateTo" label="đến ngày" :min="dateFrom || ''" />
        </div>
        <div v-if="hasFilters" class="ef-toolbar__actions">
          <BButton variant="outline-secondary" @click="resetFilter">
            <FontAwesomeIcon icon="arrow-rotate-left" aria-hidden="true" /> Đặt lại
          </BButton>
        </div>
      </div>
    </EfFilterPanel>

    <section class="ef-panel">
      <BAlert v-if="actionError" variant="danger" dismissible @close="actionError = ''">
        {{ actionError }}
      </BAlert>

      <BAlert v-if="isError" variant="danger" class="m-4 mb-0">
        <FontAwesomeIcon icon="circle-exclamation" aria-hidden="true" />
        <span class="flex-grow-1">Không tải được phiếu xuất kho: {{ queryError }}</span>
        <BButton size="sm" variant="outline-secondary" @click="refetch()">
          <FontAwesomeIcon icon="rotate" aria-hidden="true" /> Thử lại
        </BButton>
      </BAlert>

      <div v-if="isPending" class="ef-panel__body">
        <div v-for="n in 4" :key="n" class="ef-skeleton mb-2" style="height: 38px" />
      </div>

      <div v-else-if="filteredRows.length === 0" class="ef-empty">
        <span class="ef-empty__icon">
          <FontAwesomeIcon :icon="hasFilters ? 'magnifying-glass' : 'inbox'" aria-hidden="true" />
        </span>
        <p class="ef-empty__title">
          {{ hasFilters ? 'Không tìm thấy phiếu phù hợp' : 'Chưa có phiếu xuất kho' }}
        </p>
        <p class="ef-empty__text">
          {{ hasFilters ? 'Thử đổi bộ lọc để xem các phiếu khác.' : 'Tạo phiếu đầu tiên cho lô đã kích hoạt.' }}
        </p>
      </div>

      <template v-else>
        <div class="ef-table-wrap d-none d-xl-block">
          <table class="table">
            <thead>
              <tr>
                <th scope="col">Phiếu</th>
                <SortHeader field="batchCode" :sort-key="sortKey" :sort-dir="sortDir" @toggle="toggleSort">Mã lô</SortHeader>
                <SortHeader field="destination" :sort-key="sortKey" :sort-dir="sortDir" @toggle="toggleSort">Điểm đến</SortHeader>
                <SortHeader field="vehiclePlate" :sort-key="sortKey" :sort-dir="sortDir" @toggle="toggleSort">Biển số xe</SortHeader>
                <SortHeader field="status" :sort-key="sortKey" :sort-dir="sortDir" @toggle="toggleSort">Trạng thái</SortHeader>
                <SortHeader field="exportedAt" :sort-key="sortKey" :sort-dir="sortDir" numeric @toggle="toggleSort">Ngày xuất</SortHeader>
                <th scope="col" class="text-end">Thao tác</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="row in pageRows" :key="row.id">
                <td class="fw-semibold">#{{ row.id }}</td>
                <td>
                  {{ row.batchCode }}
                  <div class="small text-body-secondary">{{ row.greenhouseName }}</div>
                </td>
                <td>{{ row.destination }}</td>
                <td class="ef-nowrap">{{ row.vehiclePlate }}</td>
                <td>
                  <SoftBadge
                    :variant="shipmentStatusMeta(row.status).tone"
                    :label="shipmentStatusMeta(row.status).label"
                  />
                </td>
                <td class="ef-nowrap">{{ formatShipmentTime(row.shippedAt) }}</td>
                <td>
                  <div class="d-flex justify-content-end gap-1 flex-wrap">
                    <BButton
                      v-if="canCreate && row.status === 'PENDING'"
                      size="sm"
                      variant="outline-secondary"
                      @click="openEdit(row)"
                    >
                      Sửa
                    </BButton>
                    <BButton
                      v-if="canCreate && row.status === 'PENDING'"
                      size="sm"
                      variant="outline-primary"
                      :disabled="transitionMutation.isPending.value"
                      @click="transition(row.id, 'dispatch')"
                    >
                      Xuất kho
                    </BButton>
                    <BButton
                      v-if="canCreate && row.status === 'SHIPPED'"
                      size="sm"
                      variant="outline-success"
                      :disabled="transitionMutation.isPending.value"
                      @click="transition(row.id, 'receive')"
                    >
                      Xác nhận nhận hàng
                    </BButton>
                    <BButton
                      v-if="canCancel && (row.status === 'PENDING' || row.status === 'SHIPPED')"
                      size="sm"
                      variant="outline-danger"
                      :disabled="transitionMutation.isPending.value"
                      @click="askCancel(row)"
                    >
                      Huỷ
                    </BButton>
                    <!-- Luôn có ít nhất một thao tác: phiếu đã đến nơi / đã huỷ
                         trước đây không hiện nút nào, cột thao tác trống trơn. -->
                    <BButton
                      size="sm"
                      variant="outline-secondary"
                      :aria-label="`Xem chi tiết phiếu ${row.id}`"
                      @click="openDetail(row)"
                    >
                      Chi tiết
                    </BButton>
                  </div>
                </td>
              </tr>
            </tbody>
          </table>
        </div>

        <div class="d-xl-none">
          <div v-for="row in pageRows" :key="row.id" class="ef-mcard">
            <div class="ef-mcard__head">
              <div class="ef-mcard__id">
                <span class="ef-mcard__code">Phiếu #{{ row.id }}</span>
                <span class="ef-mcard__sub">{{ row.batchCode }} · {{ row.destination }}</span>
              </div>
              <SoftBadge
                :variant="shipmentStatusMeta(row.status).tone"
                :label="shipmentStatusMeta(row.status).label"
              />
            </div>
            <dl class="ef-mcard__meta">
              <div>
                <dt>Biển số xe</dt>
                <dd>{{ row.vehiclePlate }}</dd>
              </div>
              <div>
                <dt>Ngày xuất</dt>
                <dd>{{ formatShipmentTime(row.shippedAt) }}</dd>
              </div>
            </dl>
            <div class="d-flex gap-2 flex-wrap">
              <BButton
                v-if="canCreate && row.status === 'PENDING'"
                size="sm"
                variant="outline-primary"
                @click="transition(row.id, 'dispatch')"
              >
                Xuất kho
              </BButton>
              <BButton
                v-if="canCreate && row.status === 'SHIPPED'"
                size="sm"
                variant="outline-success"
                @click="transition(row.id, 'receive')"
              >
                Xác nhận nhận hàng
              </BButton>
              <BButton
                v-if="canCancel && (row.status === 'PENDING' || row.status === 'SHIPPED')"
                size="sm"
                variant="outline-danger"
                @click="askCancel(row)"
              >
                Huỷ
              </BButton>
              <BButton size="sm" variant="outline-secondary" @click="openDetail(row)">
                Chi tiết
              </BButton>
            </div>
          </div>
        </div>
      </template>

      <PagerBar
        :page="pager.page.value"
        :size="pager.size.value"
        :total="pager.total.value"
        :has-more="hasNextPage"
        :loading="isFetchingNextPage"
        unit="phiếu xuất"
        @update:page="pager.goTo"
        @update:size="(value: number) => (pager.size.value = value)"
        @load-more="fetchNextPage()"
      />
    </section>

    <ShipmentFormModal
      v-model="showForm"
      :shipment="editing"
      :batch-options="batchOptions"
      :is-pending="isFormPending"
      :error="formError"
      @save="saveShipment"
    />

    <!-- Chi tiết phiếu: chỉ đọc, để cột thao tác luôn có việc bấm kể cả khi
         phiếu đã đến nơi hoặc đã huỷ (không còn chuyển trạng thái nào). -->
    <BModal v-model="showDetail" title="Chi tiết phiếu xuất kho" centered>
      <div v-if="detailRow" class="ship-detail__head">
        <div>
          <p class="ship-detail__code">Phiếu #{{ detailRow.id }}</p>
          <p class="ship-detail__sub">{{ detailRow.batchCode }} · {{ detailRow.greenhouseName }}</p>
        </div>
        <SoftBadge
          :variant="shipmentStatusMeta(detailRow.status).tone"
          :label="shipmentStatusMeta(detailRow.status).label"
        />
      </div>

      <dl v-if="detailRow" class="ef-kv-list">
        <div class="ef-kv">
          <dt>Điểm đến</dt>
          <dd>{{ detailRow.destination }}</dd>
        </div>
        <div class="ef-kv">
          <dt>Biển số xe</dt>
          <dd>{{ detailRow.vehiclePlate }}</dd>
        </div>
        <div class="ef-kv">
          <dt>Ngày xuất kho</dt>
          <dd>{{ formatShipmentTime(detailRow.shippedAt) }}</dd>
        </div>
        <div class="ef-kv">
          <dt>Ngày nhận hàng</dt>
          <dd>{{ formatShipmentTime(detailRow.receivedAt) }}</dd>
        </div>
        <div v-if="detailRow.note" class="ef-kv">
          <dt>Ghi chú</dt>
          <dd>{{ detailRow.note }}</dd>
        </div>
      </dl>

      <template #footer>
        <BButton variant="outline-secondary" @click="showDetail = false">Đóng</BButton>
      </template>
    </BModal>

    <BModal v-model="showCancelConfirm" title="Huỷ phiếu xuất kho" centered>
      <BAlert v-if="cancelError" variant="danger">{{ cancelError }}</BAlert>

      <p class="mb-2">
        Huỷ phiếu <strong>#{{ cancelTarget?.id }}</strong> của lô
        <strong>{{ cancelTarget?.batchCode }}</strong>?
      </p>
      <p class="ef-help mb-0">
        Điểm đến: {{ cancelTarget?.destination }} · Xe: {{ cancelTarget?.vehiclePlate }}.
        Nếu đây là phiếu cuối của lô đã xuất, lô sẽ trở về trạng thái ACTIVE.
      </p>

      <template #footer>
        <BButton
          variant="outline-secondary"
          :disabled="transitionMutation.isPending.value"
          @click="showCancelConfirm = false"
        >
          Không huỷ
        </BButton>
        <BButton
          variant="danger"
          :disabled="transitionMutation.isPending.value"
          @click="confirmCancel"
        >
          {{ transitionMutation.isPending.value ? 'Đang huỷ...' : 'Huỷ phiếu' }}
        </BButton>
      </template>
    </BModal>
  </div>
</template>

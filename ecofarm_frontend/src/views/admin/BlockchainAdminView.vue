<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { BButton, BFormCheckbox } from 'bootstrap-vue-next'
import PageHeader from '@/components/common/PageHeader.vue'
import SoftBadge from '@/components/common/SoftBadge.vue'
import EfPagination from '@/components/common/EfPagination.vue'
import { blockchainService } from '@/api/services/blockchain.service'
import { anchorStatusLabel } from '@/api/types/batch'
import type {
  AnchorAdminRow,
  ChainNodeStatus,
  ReconciliationItem,
} from '@/api/types/blockchain'
import { describeProblem } from '@/api/problem'
import { useToast } from '@/composables/useToast'

const toast = useToast()

const activeTab = ref<'anchors' | 'reconciliation'>('anchors')

const besuStatus = ref<ChainNodeStatus | null>(null)
const polygonStatus = ref<ChainNodeStatus | null>(null)
const statusLoading = ref(false)

const anchors = ref<AnchorAdminRow[]>([])
const anchorPage = ref(0)
const anchorSize = ref(20)
const anchorTotal = ref(0)
const anchorLoading = ref(false)
const anchorError = ref('')
const retryingId = ref<number | null>(null)

const reconciliations = ref<ReconciliationItem[]>([])
const recPage = ref(0)
const recSize = ref(20)
const recTotal = ref(0)
const recCheckedAt = ref<number | null>(null)
const onlyMismatch = ref(false)
const recLoading = ref(false)
const recError = ref('')

const runningDailyAnchor = ref(false)
const processingOutbox = ref(false)

const loadNodeStatuses = async () => {
  statusLoading.value = true
  try {
    const [besu, polygon] = await Promise.all([
      blockchainService.getBesuStatus(),
      blockchainService.getPolygonStatus(),
    ])
    besuStatus.value = besu
    polygonStatus.value = polygon
  } catch (error) {
    toast.error(describeProblem(error, 'Không kiểm tra được trạng thái node Blockchain.'))
  } finally {
    statusLoading.value = false
  }
}

const loadAnchors = async () => {
  anchorLoading.value = true
  anchorError.value = ''
  try {
    const res = await blockchainService.getAnchors(anchorPage.value, anchorSize.value)
    anchors.value = res.content ?? []
    anchorTotal.value = res.totalElements ?? 0
  } catch (error) {
    anchorError.value = describeProblem(error, 'Không tải được danh sách anchor.')
    anchors.value = []
    anchorTotal.value = 0
  } finally {
    anchorLoading.value = false
  }
}

const loadReconciliation = async () => {
  recLoading.value = true
  recError.value = ''
  try {
    const res = await blockchainService.getReconciliation(
      recPage.value,
      recSize.value,
      onlyMismatch.value,
    )
    reconciliations.value = res.content ?? []
    recTotal.value = res.totalElements ?? 0
    recCheckedAt.value = res.checkedAt ?? null
  } catch (error) {
    recError.value = describeProblem(error, 'Không tải được dữ liệu đối soát.')
    reconciliations.value = []
    recTotal.value = 0
  } finally {
    recLoading.value = false
  }
}

const refreshAll = async () => {
  await Promise.all([loadNodeStatuses(), loadAnchors(), loadReconciliation()])
}

onMounted(() => {
  refreshAll()
})

const handleRunDailyAnchor = async () => {
  runningDailyAnchor.value = true
  try {
    const res = await blockchainService.triggerDailyAnchor()
    if (res.batchesAnchored > 0) {
      toast.success(
        `Đã gom ${res.totalEventsAnchored} sự kiện từ ${res.batchesAnchored} lô thành Merkle snapshot để neo lên Polygon.`,
      )
    } else {
      toast.info('Không có sự kiện mới nào cần gom Merkle.')
    }
    await Promise.all([loadAnchors(), loadReconciliation()])
  } catch (error) {
    toast.error(describeProblem(error, 'Lỗi khi chạy tiến trình gom Merkle hằng ngày.'))
  } finally {
    runningDailyAnchor.value = false
  }
}

const handleProcessOutbox = async () => {
  processingOutbox.value = true
  try {
    const res = await blockchainService.triggerOutboxProcess()
    toast.success(`Đã kích hoạt Outbox Worker (${res.elapsedMs}ms).`)
    await Promise.all([loadAnchors(), loadReconciliation()])
  } catch (error) {
    toast.error(describeProblem(error, 'Không chạy được Outbox Worker.'))
  } finally {
    processingOutbox.value = false
  }
}

const handleRetryAnchor = async (anchorId: number) => {
  retryingId.value = anchorId
  try {
    await blockchainService.retryAnchor(anchorId)
    toast.success(`Đã đưa Anchor #${anchorId} về hàng đợi thử lại.`)
    await loadAnchors()
  } catch (error) {
    toast.error(describeProblem(error, `Không thử lại được Anchor #${anchorId}.`))
  } finally {
    retryingId.value = null
  }
}

const changeAnchorPage = (page: number) => {
  anchorPage.value = page
  loadAnchors()
}

const changeAnchorSize = (size: number) => {
  anchorSize.value = size
  anchorPage.value = 0
  loadAnchors()
}

const changeRecPage = (page: number) => {
  recPage.value = page
  loadReconciliation()
}

const changeRecSize = (size: number) => {
  recSize.value = size
  recPage.value = 0
  loadReconciliation()
}

const toggleOnlyMismatch = (checked: boolean) => {
  onlyMismatch.value = checked
  recPage.value = 0
  loadReconciliation()
}

const formatTime = (ms?: number | null) => {
  if (!ms) return '—'
  return new Date(ms).toLocaleString('vi-VN')
}

const shortenHash = (val?: string | null) => {
  if (!val) return '—'
  if (val.length <= 20) return val
  return `${val.slice(0, 10)}…${val.slice(-8)}`
}

const isPublicChain = (chainName?: string | null) => {
  const n = (chainName ?? '').toLowerCase()
  return n.includes('polygon') || n.includes('amoy') || n === 'public'
}

const anchorBadgeVariant = (status?: string | null) => {
  if (status === 'CONFIRMED') return 'success'
  if (status === 'FAILED') return 'danger'
  if (status === 'SUBMITTED') return 'info'
  return 'warning'
}

const reconciliationLabel = (result: string) => {
  if (result === 'OK') return 'Khớp toàn vẹn'
  if (result === 'MISMATCH_DB_PRIVATE') return 'Lệch DB / Besu'
  if (result === 'MISMATCH_DB_PUBLIC') return 'Lệch DB / Polygon'
  return result
}
</script>

<template>
  <div class="ef-page">
    <PageHeader
      title="Quản trị Sổ cái Blockchain"
      subtitle="Theo dõi kết nối Besu Private (QBFT) & Polygon Amoy, gom Merkle hằng ngày và đối soát tính toàn vẹn."
      :breadcrumb="['Quản trị', 'Sổ cái Blockchain']"
    >
      <template #actions>
        <div class="d-flex flex-wrap gap-2">
          <BButton
            variant="outline-secondary"
            size="sm"
            :disabled="statusLoading"
            @click="refreshAll"
          >
            {{ statusLoading ? 'Đang kiểm tra...' : 'Làm mới trạng thái' }}
          </BButton>
          <BButton
            variant="outline-primary"
            size="sm"
            :disabled="processingOutbox"
            @click="handleProcessOutbox"
          >
            {{ processingOutbox ? 'Đang xử lý Outbox...' : 'Xử lý Outbox ngay' }}
          </BButton>
          <BButton
            variant="primary"
            size="sm"
            :disabled="runningDailyAnchor"
            @click="handleRunDailyAnchor"
          >
            {{ runningDailyAnchor ? 'Đang gom Merkle...' : 'Gom Merkle & Neo Polygon' }}
          </BButton>
        </div>
      </template>
    </PageHeader>

    <div class="ef-grid-2 mb-3">
      <div class="ef-panel">
        <div class="ef-panel__head">
          <h2 class="ef-panel__title">Hyperledger Besu — Chuỗi riêng tư (Private)</h2>
          <SoftBadge
            :label="besuStatus?.connected ? 'Đang kết nối' : 'Chưa kết nối'"
            :variant="besuStatus?.connected ? 'success' : 'danger'"
          />
        </div>
        <div class="ef-kv">
          <span>Chain ID</span>
          <span class="ef-mono">{{ besuStatus?.chainId ?? '—' }}</span>
        </div>
        <div class="ef-kv">
          <span>Block hiện tại</span>
          <span class="ef-mono">
            {{ besuStatus?.currentBlockNumber != null ? `#${besuStatus.currentBlockNumber}` : '—' }}
          </span>
        </div>
        <p v-if="besuStatus?.error" class="text-danger small mt-2 mb-0">
          {{ besuStatus.error }}
        </p>
      </div>

      <div class="ef-panel">
        <div class="ef-panel__head">
          <h2 class="ef-panel__title">Polygon Amoy — Chuỗi công khai (Public)</h2>
          <SoftBadge
            :label="polygonStatus?.connected ? 'Đang kết nối' : 'Chưa kết nối'"
            :variant="polygonStatus?.connected ? 'success' : 'warning'"
          />
        </div>
        <div class="ef-kv">
          <span>Chain ID</span>
          <span class="ef-mono">{{ polygonStatus?.chainId ?? '—' }}</span>
        </div>
        <div class="ef-kv">
          <span>Block hiện tại</span>
          <span class="ef-mono">
            {{ polygonStatus?.currentBlockNumber != null ? `#${polygonStatus.currentBlockNumber}` : '—' }}
          </span>
        </div>
        <p v-if="polygonStatus?.error" class="text-danger small mt-2 mb-0">
          {{ polygonStatus.error }}
        </p>
      </div>
    </div>

    <div class="ef-panel">
      <div class="ef-panel__head d-flex flex-wrap justify-content-between align-items-center gap-2">
        <div class="d-flex gap-2">
          <BButton
            :variant="activeTab === 'anchors' ? 'primary' : 'outline-secondary'"
            size="sm"
            @click="activeTab = 'anchors'"
          >
            Danh sách Anchor ({{ anchorTotal }})
          </BButton>
          <BButton
            :variant="activeTab === 'reconciliation' ? 'primary' : 'outline-secondary'"
            size="sm"
            @click="activeTab = 'reconciliation'"
          >
            Đối soát sổ cái ({{ recTotal }})
          </BButton>
        </div>

        <div v-if="activeTab === 'reconciliation'" class="d-flex align-items-center gap-3">
          <BFormCheckbox
            :model-value="onlyMismatch"
            @update:model-value="(v) => toggleOnlyMismatch(Boolean(v))"
          >
            Chỉ hiện bản ghi sai lệch
          </BFormCheckbox>
          <span v-if="recCheckedAt" class="ef-help">
            Kiểm tra lúc: {{ formatTime(recCheckedAt) }}
          </span>
        </div>
      </div>

      <div v-if="activeTab === 'anchors'">
        <div v-if="anchorError" class="alert alert-danger">{{ anchorError }}</div>
        <div class="ef-table-wrap">
          <table class="table">
            <thead>
              <tr>
                <th>ID</th>
                <th>Mạng chuỗi</th>
                <th>Trạng thái</th>
                <th>Block</th>
                <th>TxHash</th>
                <th>Thời điểm xác nhận</th>
                <th class="text-end">Thao tác</th>
              </tr>
            </thead>
            <tbody>
              <tr v-if="anchorLoading">
                <td colspan="7" class="text-center py-4">Đang tải danh sách Anchor...</td>
              </tr>
              <tr v-else-if="anchors.length === 0">
                <td colspan="7" class="text-center py-4 text-muted">Chưa có bản ghi Anchor nào.</td>
              </tr>
              <tr v-for="row in anchors" :key="row.id">
                <td class="ef-cell-num">#{{ row.id }}</td>
                <td>{{ row.chainName || '—' }}</td>
                <td>
                  <SoftBadge
                    :label="anchorStatusLabel(row.status)"
                    :variant="anchorBadgeVariant(row.status)"
                  />
                </td>
                <td class="ef-mono">{{ row.blockNumber != null ? `#${row.blockNumber}` : '—' }}</td>
                <td class="ef-mono" :title="row.blockchainTxHash || ''">
                  <a
                    v-if="row.blockchainTxHash && isPublicChain(row.chainName)"
                    :href="`https://amoy.polygonscan.com/tx/${row.blockchainTxHash}`"
                    target="_blank"
                    rel="noopener noreferrer"
                  >
                    {{ shortenHash(row.blockchainTxHash) }} ↗
                  </a>
                  <span v-else>{{ shortenHash(row.blockchainTxHash) }}</span>
                </td>
                <td>{{ formatTime(row.anchoredAt) }}</td>
                <td class="text-end">
                  <BButton
                    v-if="row.status === 'FAILED'"
                    variant="outline-warning"
                    size="sm"
                    :disabled="retryingId === row.id"
                    @click="handleRetryAnchor(row.id)"
                  >
                    {{ retryingId === row.id ? 'Đang xếp hàng...' : 'Thử lại' }}
                  </BButton>
                  <span v-else class="text-muted small">—</span>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
        <EfPagination
          :page="anchorPage"
          :size="anchorSize"
          :total="anchorTotal"
          unit="anchor"
          :loading="anchorLoading"
          @update:page="changeAnchorPage"
          @update:size="changeAnchorSize"
        />
      </div>

      <div v-else>
        <div v-if="recError" class="alert alert-danger">{{ recError }}</div>
        <div class="ef-table-wrap">
          <table class="table">
            <thead>
              <tr>
                <th>Mã lô</th>
                <th>DB Merkle Root</th>
                <th>Besu Private Root</th>
                <th>Polygon Public Root</th>
                <th>Kết quả</th>
              </tr>
            </thead>
            <tbody>
              <tr v-if="recLoading">
                <td colspan="5" class="text-center py-4">Đang đối soát giữa DB và On-chain...</td>
              </tr>
              <tr v-else-if="reconciliations.length === 0">
                <td colspan="5" class="text-center py-4 text-muted">
                  {{ onlyMismatch ? 'Không có sai lệch nào.' : 'Chưa có snapshot để đối soát.' }}
                </td>
              </tr>
              <tr v-for="item in reconciliations" :key="`${item.batchId}-${item.dbRoot}`">
                <td class="ef-cell-strong">{{ item.batchCode || `Lô #${item.batchId}` }}</td>
                <td class="ef-mono" :title="item.dbRoot || ''">{{ shortenHash(item.dbRoot) }}</td>
                <td class="ef-mono" :title="item.privateRoot || ''">{{ shortenHash(item.privateRoot) }}</td>
                <td class="ef-mono" :title="item.publicRoot || ''">{{ shortenHash(item.publicRoot) }}</td>
                <td>
                  <SoftBadge
                    :label="reconciliationLabel(item.result)"
                    :variant="item.result === 'OK' ? 'success' : 'danger'"
                  />
                </td>
              </tr>
            </tbody>
          </table>
        </div>
        <EfPagination
          :page="recPage"
          :size="recSize"
          :total="recTotal"
          unit="lô"
          :loading="recLoading"
          @update:page="changeRecPage"
          @update:size="changeRecSize"
        />
      </div>
    </div>
  </div>
</template>

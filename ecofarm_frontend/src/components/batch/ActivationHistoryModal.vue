<script setup lang="ts">
import { computed } from 'vue'
import type { AnchorStatus, ProofBundle } from '@/api/types/batch'
import { anchorStatusLabel } from '@/api/types/batch'
import type { ProofEvent } from '@/api/types/batch'
import { EVENT_TYPE_LABELS } from '@/api/types/event'

/** Loại sự kiện từ payload nếu có, không thì lấy chính `eventType` của bản ghi. */
const eventTypeLabel = (ev: ProofEvent): string => {
  const type = ev.payload?.eventType || ev.eventType
  return EVENT_TYPE_LABELS[type as keyof typeof EVENT_TYPE_LABELS] ?? type
}

const props = defineProps<{
  modelValue: boolean
  batchCode?: string
  proofBundle?: ProofBundle | null
  anchorStatus?: AnchorStatus | null
}>()

const isPublicChainName = (name?: string | null) => {
  const n = (name ?? '').toLowerCase()
  return n.includes('polygon') || n.includes('amoy') || n === 'public'
}

const publicBundleAnchor = computed(() => {
  const anchor = props.proofBundle?.anchor
  return anchor && isPublicChainName(anchor.chainName) ? anchor : null
})

const publicStatus = computed(
  () => props.anchorStatus?.publicChain?.status || publicBundleAnchor.value?.status,
)

const publicTxHash = computed(
  () =>
    props.anchorStatus?.publicChain?.blockchainTxHash ||
    props.anchorStatus?.publicChain?.txHash ||
    publicBundleAnchor.value?.blockchainTxHash ||
    publicBundleAnchor.value?.txHash ||
    '',
)

const publicBlockNumber = computed(
  () => props.anchorStatus?.publicChain?.blockNumber || publicBundleAnchor.value?.blockNumber,
)

const emit = defineEmits<{
  (e: 'update:modelValue', value: boolean): void
}>()

const formatTime = (ts?: number) => {
  if (!ts) return '—'
  return new Date(ts).toLocaleString('vi-VN')
}
</script>

<template>
  <BModal
    :model-value="modelValue"
    size="lg"
    title="Lịch sử kích hoạt & nhật ký kiểm toán"
    ok-only
    ok-title="Đóng"
    centered
    @update:model-value="emit('update:modelValue', $event)"
  >
    <div class="ef-stack">
      <p class="ef-help mb-0">
        Lịch sử sự kiện kích hoạt và neo chuỗi của lô
        <strong>{{ batchCode || 'Chưa chọn lô' }}</strong>:
      </p>

      <ul class="ef-anchor-list">
        <li class="ef-anchor-list__item">
          <div class="ef-anchor-list__head">
            <span class="ef-anchor-list__name">Neo lên Polygon — chuỗi công khai</span>
            <SoftBadge
              :label="anchorStatusLabel(publicStatus)"
              :variant="
                publicStatus === 'CONFIRMED' ||
                publicStatus === 'SUCCESS'
                  ? 'success'
                  : 'warning'
              "
            />
          </div>
          <div class="ef-anchor-list__line">
            TxHash:
            <span class="ef-mono">{{ publicTxHash || 'Chưa gửi giao dịch lên Polygon' }}</span>
          </div>
          <div class="ef-anchor-list__meta">
            <span>
              Khối:
              {{ publicBlockNumber ? '#' + publicBlockNumber : '—' }}
            </span>
            <span>Mạng: Polygon Amoy (Chain ID 80002)</span>
          </div>
        </li>

        <li class="ef-anchor-list__item">
          <div class="ef-anchor-list__head">
            <span class="ef-anchor-list__name">Neo lên Besu — sổ cái nội bộ</span>
            <SoftBadge
              :label="anchorStatusLabel(anchorStatus?.privateChain?.finalized ? 'FINALIZED' : 'PENDING')"
              :variant="anchorStatus?.privateChain?.finalized ? 'success' : 'muted'"
            />
          </div>
          <div class="ef-anchor-list__line">
            TxHash:
            <span class="ef-mono">{{
              anchorStatus?.privateChain?.txHash || 'Chưa gửi giao dịch lên Besu'
            }}</span>
          </div>
          <div class="ef-anchor-list__meta">
            <span>Sổ cái nội bộ: QBFT Consensus</span>
          </div>
        </li>

        <template v-if="proofBundle?.events?.length">
          <li v-for="ev in proofBundle.events" :key="ev.seq" class="ef-anchor-list__item">
            <div class="ef-anchor-list__head">
              <span class="ef-anchor-list__name">
                Sự kiện #{{ ev.seq }} · {{ eventTypeLabel(ev) }}
              </span>
              <SoftBadge
                :label="anchorStatusLabel(ev.payload?.status || 'CONFIRMED')"
                variant="success"
              />
            </div>
            <div class="ef-anchor-list__line ef-mono">{{ ev.payload?.eventHash || '—' }}</div>
            <div class="ef-anchor-list__meta">
              <span>Thời gian: {{ formatTime(ev.payload?.recordedAt) }}</span>
              <span>Thực hiện: {{ ev.payload?.actorRef || 'Hệ thống' }}</span>
            </div>
          </li>
        </template>
      </ul>
    </div>
  </BModal>
</template>

<script setup lang="ts">
import { ref } from 'vue'

const props = defineProps<{
  modelValue: boolean
  batchId: number
  batchCode: string
  defaultUnitCount?: number
  signerName?: string
  isPending?: boolean
  error?: Error | null
}>()

const emit = defineEmits<{
  (e: 'update:modelValue', value: boolean): void
  (e: 'confirm', payload: { unitCount: number; publishPublic: boolean }): void
}>()

const unitCount = ref(props.defaultUnitCount || 1)
const publishPublic = ref(false)

const onConfirm = () => {
  emit('confirm', { unitCount: unitCount.value, publishPublic: publishPublic.value })
}
</script>

<template>
  <BModal
    :model-value="modelValue"
    title="Xác nhận Khóa dữ liệu lô & Neo Blockchain"
    ok-title="Xác nhận & Khóa dữ liệu"
    cancel-title="Hủy"
    :ok-loading="isPending"
    centered
    @ok.prevent="onConfirm"
    @update:model-value="emit('update:modelValue', $event)"
  >
    <div class="ef-stack">
      <div class="ef-callout ef-callout--danger">
        <div class="ef-callout__title">
          <FontAwesomeIcon icon="triangle-exclamation" aria-hidden="true" />
          Cảnh báo bất biến dữ liệu (Quy định FR-BAT-007):
        </div>
        <p class="mb-0">
          Khi xác nhận, trạng thái lô chuyển sang <strong>ANCHORING/ACTIVE</strong>. Hệ thống sẽ
          chặn vĩnh viễn mọi thao tác thêm, chỉnh sửa hoặc tạo đính chính sự kiện nhật ký canh tác
          của lô dưa này.
        </p>
      </div>

      <div class="ef-ledger">
        <div class="ef-kv">
          <span>Mã định danh lô</span>
          <span class="ef-mono">{{ batchCode }}</span>
        </div>
        <div class="ef-kv">
          <span>Tem QR phát hành</span>
          <span>Duy nhất 1 tem QR cho toàn bộ lô {{ batchCode }}</span>
        </div>
        <div class="ef-kv">
          <span>Người thực hiện</span>
          <span>{{ signerName || 'Đang xác thực phiên' }}</span>
        </div>
        <div class="ef-kv">
          <label for="unitCountInput" class="mb-0">Số lượng quả trong lô (tham khảo)</label>
          <input
            id="unitCountInput"
            v-model.number="unitCount"
            type="number"
            min="1"
            max="100000"
            class="form-control form-control-sm ef-input--num"
          />
        </div>
      </div>

      <div>
        <div class="form-check">
          <input
            id="publishPublicInput"
            v-model="publishPublic"
            class="form-check-input"
            type="checkbox"
          />
          <label class="form-check-label" for="publishPublicInput">
            Công khai lô này lên Polygon
          </label>
        </div>
        <p class="ef-help mb-0 mt-1">
          Bỏ trống: dữ liệu chỉ neo trên Besu private, người tiêu dùng xác thực qua hệ thống
          EcoFarm. Chọn: neo thêm lên Polygon để bất kỳ ai cũng kiểm chứng được on-chain.
        </p>
      </div>

      <div v-if="error" class="alert alert-danger mb-0">{{ error.message }}</div>
    </div>
  </BModal>
</template>

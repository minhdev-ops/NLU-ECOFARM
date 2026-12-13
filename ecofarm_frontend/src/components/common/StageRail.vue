<script setup lang="ts">
import { computed } from 'vue'
import { STATUS_META, type BatchStatus } from '@/api/types/batch'

/**
 * Stage rail — the batch lifecycle as one segmented track.
 * It is the same object in the list, the detail header and the activation
 * stepper, so "where is this batch" is answered the same way everywhere.
 */
const props = withDefaults(
  defineProps<{
    status: BatchStatus | string
    labels?: boolean
    size?: 'sm' | 'lg'
  }>(),
  { labels: false, size: 'sm' },
)

const STAGES: { key: string; label: string }[] = [
  { key: 'DRAFT', label: 'Nháp' },
  { key: 'SEEDED', label: 'Canh tác' },
  { key: 'QUARANTINE', label: 'Cách ly' },
  { key: 'SAMPLE_TESTING', label: 'Kiểm định' },
  { key: 'HARVESTED', label: 'Thu hoạch' },
  { key: 'ACTIVE', label: 'Kích hoạt' },
]

const INDEX: Record<string, number> = {
  DRAFT: 0,
  SEEDED: 1,
  TWO_LEAVES: 1,
  SIX_LEAVES: 1,
  VINE_TRAINING: 1,
  TOPPING: 1,
  FLOWER_SELECTION: 1,
  POLLINATED: 1,
  FRUIT_SELECTION: 1,
  FRUIT_GROWING: 1,
  NETTING: 1,
  SWEETENING: 1,
  QUARANTINE: 2,
  SAMPLE_TESTING: 3,
  HARVESTED: 4,
  ANCHORING: 5,
  ACTIVE: 5,
  SHIPPED: 5,
  REJECTED: 3,
  ANCHOR_FAILED: 5,
  RECALLED: 5,
}

const FAILED = new Set(['REJECTED', 'ANCHOR_FAILED', 'RECALLED'])

const current = computed(() => INDEX[String(props.status)] ?? 0)
const failed = computed(() => FAILED.has(String(props.status)))
const pending = computed(() => String(props.status) === 'ANCHORING')

const label = computed(() => {
  const meta = STATUS_META[props.status as BatchStatus]
  return meta?.label ?? String(props.status)
})

const stateOf = (index: number): 'done' | 'current' | 'todo' => {
  if (index < current.value) return 'done'
  if (index === current.value) return 'current'
  return 'todo'
}

const cellClass = (index: number) => {
  const state = stateOf(index)
  if (state === 'done') return 'ef-rail__seg--done'
  if (state === 'current') {
    if (failed.value) return 'ef-rail__seg--fail'
    if (pending.value) return 'ef-rail__seg--warn'
    return 'ef-rail__seg--current'
  }
  return ''
}

const ariaLabel = computed(
  () => `Trạng thái lô: ${label.value}, bước ${current.value + 1} trên ${STAGES.length}`,
)
</script>

<template>
  <div class="ef-rail-wrap" :class="{ 'ef-rail-wrap--labels': labels }">
    <div
      class="ef-rail"
      :class="{ 'ef-rail--lg': size === 'lg' }"
      role="img"
      :aria-label="ariaLabel"
      :title="labels ? undefined : ariaLabel"
    >
      <span
        v-for="(stage, index) in STAGES"
        :key="stage.key"
        class="ef-rail__seg"
        :class="cellClass(index)"
        :data-stage="stage.key"
      />
    </div>
    <div v-if="labels" class="ef-rail-labels" aria-hidden="true">
      <span
        v-for="(stage, index) in STAGES"
        :key="stage.key"
        :data-state="stateOf(index)"
      >
        {{ stage.label }}
      </span>
    </div>
    <!--
      Điện thoại 390px không đủ chỗ cho 6 nhãn: chúng xuống 2 dòng so le, trông
      nghiêng và khó quét. Dưới 576px thay bằng một câu ngắn gọn.
    -->
    <p v-if="labels" class="ef-rail-caption">
      Bước {{ current + 1 }}/{{ STAGES.length }} · {{ label }}
    </p>
  </div>
</template>

<style scoped>
.ef-rail-wrap--labels {
  width: 100%;
}

/* Ensure labels are 12px as per DESIGN.md §5.14 */
.ef-rail-labels {
  /* Lưới 6 cột trùng đúng 6 đoạn của thanh, cùng gap 4px, chữ căn giữa ô.
     Trước đây `justify-content: space-between` chia theo bề rộng chữ nên nhãn
     "Kiểm định" lệch hẳn sang phải so với đoạn của nó. */
  display: grid;
  grid-template-columns: repeat(6, minmax(0, 1fr));
  gap: 4px;
  font-size: var(--fs-xs); /* 12px */
  color: var(--ink-400);
  letter-spacing: 0.01em;
  text-align: center;
}

.ef-rail-labels span {
  display: flex;
  align-items: flex-start;
  justify-content: center;
  min-width: 0;
  line-height: 1.25;
  /* Nhãn dài ("Thu hoạch", "Kích hoạt") xuống 2 dòng thay vì tràn sang ô bên. */
  overflow-wrap: anywhere;
  /* Mọi nhãn cao đúng 2 dòng: trước đây "Nhập" chỉ 1 dòng nên lơ lửng cao hơn
     hẳn 5 nhãn còn lại, mắt đọc lệch hẳn. */
  min-height: 2.5em;
}

.ef-rail-caption {
  display: none;
  margin: 6px 0 0;
  font-size: var(--fs-sm);
  color: var(--ink-700);
}

/* Điện thoại: bỏ 6 nhãn, chỉ giữ một câu "Bước 4/6 · Kiểm định". */
@media (max-width: 575.98px) {
  .ef-rail-labels {
    display: none;
  }

  .ef-rail-caption {
    display: block;
  }
}

/* Accent bar on active label */
.ef-rail-labels span[data-state='current'] {
  color: var(--brand-700);
  font-weight: 600;
  position: relative;
}

.ef-rail-labels span[data-state='current']::after {
  content: '';
  position: absolute;
  bottom: -4px;
  left: 50%;
  transform: translateX(-50%);
  width: 100%;
  max-width: 48px;
  height: 2px;
  background: var(--color-primary-teal);
  border-radius: 1px;
}
</style>
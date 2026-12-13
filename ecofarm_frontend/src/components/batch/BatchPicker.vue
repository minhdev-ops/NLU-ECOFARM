<script setup lang="ts">
/**
 * Ô chọn lô có tìm kiếm cho trang Kích hoạt & In tem.
 *
 * Vì sao không dùng <select>: danh sách lô đã lên hơn 20 dòng, trình duyệt chỉ vẽ
 * được mã lô trần nên người dùng phải mò từng dòng và không thấy lô nào neo được.
 * Ở đây mỗi dòng hiện mã lô, giống/nhà màng, trạng thái và kết luận "neo được hay
 * chưa", gõ vài ký tự là lọc ra ngay.
 */
import { computed, nextTick, ref, watch } from 'vue'
import { STATUS_META, type Batch, type BatchStatus } from '@/api/types/batch'
import SoftBadge from '@/components/common/SoftBadge.vue'

const props = withDefaults(
  defineProps<{
    modelValue: number
    batches: Batch[]
    loading?: boolean
    /** Nhãn cho trình đọc màn hình — ô chọn không dùng <label for> vì là combobox. */
    label?: string
  }>(),
  { loading: false, label: 'Lô canh tác' },
)

const emit = defineEmits<{ (e: 'update:modelValue', id: number): void }>()

/** Bỏ dấu tiếng Việt để "da kiem dinh" vẫn tìm ra "Đạt kiểm định". */
const normalize = (value: string) =>
  value
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .replace(/đ/g, 'd')
    .replace(/Đ/g, 'D')
    .toLowerCase()
    .trim()

interface Row {
  batch: Batch
  code: string
  meta: string
  status: string
  tone: 'success' | 'warning' | 'danger' | 'info' | 'muted'
  hint: string
  hintTone: 'ok' | 'warn' | 'muted'
}

/** Trả lời câu hỏi người dùng thật sự hỏi: "lô này neo được chưa?". */
const anchorHint = (batch: Batch): { hint: string; hintTone: Row['hintTone'] } => {
  const status = (batch.status ?? '') as BatchStatus
  if (status === 'ACTIVE') return { hint: 'Đã neo xong', hintTone: 'ok' }
  if (status === 'ANCHORING') return { hint: 'Đang neo', hintTone: 'ok' }
  if (status === 'ANCHOR_FAILED') return { hint: 'Neo lỗi — neo lại', hintTone: 'warn' }
  if (status === 'HARVESTED') {
    return batch.actualHarvestDate
      ? { hint: 'Sẵn sàng neo', hintTone: 'ok' }
      : { hint: 'Thiếu ngày thu hoạch', hintTone: 'warn' }
  }
  if (status === 'SHIPPED' || status === 'RECALLED') return { hint: 'Đã xuất kho', hintTone: 'muted' }
  if (status === 'SAMPLE_TESTING') return { hint: 'Đang kiểm định — chưa thu hoạch', hintTone: 'warn' }
  return { hint: 'Chưa thu hoạch', hintTone: 'warn' }
}

const rows = computed<Row[]>(() =>
  props.batches.map((batch) => {
    const status = (batch.status ?? 'DRAFT') as BatchStatus
    const meta = STATUS_META[status]
    const { hint, hintTone } = anchorHint(batch)
    return {
      batch,
      code: batch.batchCode ?? `#${batch.id}`,
      meta: [batch.varietyName, batch.greenhouseName].filter(Boolean).join(' · ') || '—',
      status: meta?.label ?? status,
      tone: meta?.tone ?? 'muted',
      hint,
      hintTone,
    }
  }),
)

const selected = computed(() => rows.value.find((row) => row.batch.id === props.modelValue) ?? null)

const open = ref(false)
const query = ref('')
const activeIndex = ref(0)
const root = ref<HTMLElement | null>(null)
const input = ref<HTMLInputElement | null>(null)

const filtered = computed(() => {
  const q = normalize(query.value)
  if (!q) return rows.value
  return rows.value.filter((row) =>
    [row.code, row.meta, row.status, row.hint].some((field) => normalize(field).includes(q)),
  )
})

/** Ưu tiên lô dùng được lên đầu khi không tìm kiếm: việc chính là chọn lô để neo. */
const ordered = computed(() => {
  if (normalize(query.value)) return filtered.value
  const weight = (row: Row) => (row.hintTone === 'ok' ? 0 : row.hintTone === 'warn' ? 1 : 2)
  return [...filtered.value].sort((a, b) => weight(a) - weight(b))
})

const openList = async () => {
  if (props.loading) return
  open.value = true
  query.value = ''
  activeIndex.value = Math.max(
    0,
    ordered.value.findIndex((row) => row.batch.id === props.modelValue),
  )
  await nextTick()
  input.value?.focus()
}

const close = () => {
  open.value = false
  query.value = ''
}

const choose = (row: Row) => {
  emit('update:modelValue', row.batch.id)
  close()
}

const move = (delta: number) => {
  if (!ordered.value.length) return
  const next = (activeIndex.value + delta + ordered.value.length) % ordered.value.length
  activeIndex.value = next
}

const onKeydown = (event: KeyboardEvent) => {
  if (event.key === 'ArrowDown') {
    event.preventDefault()
    move(1)
  } else if (event.key === 'ArrowUp') {
    event.preventDefault()
    move(-1)
  } else if (event.key === 'Home') {
    event.preventDefault()
    activeIndex.value = 0
  } else if (event.key === 'End') {
    event.preventDefault()
    activeIndex.value = Math.max(0, ordered.value.length - 1)
  } else if (event.key === 'Enter') {
    event.preventDefault()
    const row = ordered.value[activeIndex.value]
    if (row) choose(row)
  } else if (event.key === 'Escape') {
    event.preventDefault()
    close()
  }
}

watch(
  () => open.value,
  (value, _old, onCleanup) => {
    if (!value) return
    const onDocClick = (event: MouseEvent) => {
      if (root.value && !root.value.contains(event.target as Node)) close()
    }
    document.addEventListener('mousedown', onDocClick)
    onCleanup(() => document.removeEventListener('mousedown', onDocClick))
  },
)
</script>

<template>
  <div ref="root" class="ef-bpicker">
    <button
      type="button"
      class="ef-bpicker__trigger"
      :disabled="loading"
      :aria-label="`${label}: ${selected?.code ?? 'chưa chọn'}`"
      aria-haspopup="listbox"
      :aria-expanded="open"
      @click="open ? close() : openList()"
    >
      <span class="ef-bpicker__value">
        <span class="ef-bpicker__code">{{ selected?.code ?? (loading ? 'Đang tải danh sách lô…' : 'Chọn lô') }}</span>
        <span v-if="selected" class="ef-bpicker__meta">{{ selected.meta }}</span>
      </span>
      <span class="ef-bpicker__aside">
        <SoftBadge v-if="selected" :variant="selected.tone" :label="selected.status" />
        <span v-if="selected" class="ef-bpicker__hint" :class="`is-${selected.hintTone}`">{{
          selected.hint
        }}</span>
        <span class="ef-bpicker__caret" aria-hidden="true">›</span>
      </span>
    </button>

    <div v-if="open" class="ef-bpicker__pop">
      <div class="ef-bpicker__search">
        <input
          ref="input"
          v-model="query"
          type="search"
          class="ef-bpicker__input"
          :aria-label="`Tìm ${label.toLowerCase()}`"
          placeholder="Gõ mã lô, giống, nhà màng hoặc trạng thái…"
          role="combobox"
          aria-autocomplete="list"
          aria-controls="ef-bpicker-list"
          :aria-expanded="true"
          @keydown="onKeydown"
        />
        <span class="ef-bpicker__count">{{ ordered.length }} lô</span>
      </div>

      <ul v-if="ordered.length" id="ef-bpicker-list" class="ef-bpicker__list" role="listbox">
        <li
          v-for="(row, index) in ordered"
          :key="row.batch.id"
          role="option"
          :aria-selected="row.batch.id === modelValue"
          class="ef-bpicker__opt"
          :class="{ 'is-active': index === activeIndex, 'is-selected': row.batch.id === modelValue }"
          @mouseenter="activeIndex = index"
          @click="choose(row)"
        >
          <span class="ef-bpicker__opt-main">
            <span class="ef-bpicker__code">{{ row.code }}</span>
            <span class="ef-bpicker__meta">{{ row.meta }}</span>
          </span>
          <span class="ef-bpicker__opt-aside">
            <SoftBadge :variant="row.tone" :label="row.status" />
            <span class="ef-bpicker__hint" :class="`is-${row.hintTone}`">{{ row.hint }}</span>
          </span>
        </li>
      </ul>

      <p v-else class="ef-bpicker__none">Không lô nào khớp “{{ query }}”.</p>
    </div>
  </div>
</template>

<style scoped>
.ef-bpicker {
  position: relative;
}

.ef-bpicker__trigger {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-3);
  width: 100%;
  min-height: 44px;
  padding: 6px var(--space-3);
  background: var(--bg-surface);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  text-align: left;
  cursor: pointer;
}

.ef-bpicker__trigger:hover:not(:disabled) {
  border-color: var(--color-primary-teal);
}

.ef-bpicker__trigger:disabled {
  cursor: progress;
  opacity: 0.75;
}

.ef-bpicker__value {
  display: flex;
  flex-direction: column;
  min-width: 0;
}

.ef-bpicker__code {
  font-family: var(--font-mono);
  font-size: var(--fs-sm);
  font-weight: 600;
  color: var(--ink-900);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.ef-bpicker__meta {
  font-size: var(--fs-xs);
  color: var(--ink-500);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

/* Điện thoại: mã lô (DL-NM01-141126) và dòng "Nhà màng … Củ Chi" bị cắt cụt vì
   mỗi dòng buộc một hàng. Cho xuống dòng — mã lô là thông tin không được mất. */
.ef-bpicker__aside {
  display: flex;
  align-items: center;
  gap: var(--space-2);
  flex-shrink: 0;
}

.ef-bpicker__hint {
  font-size: var(--fs-xs);
  font-weight: 600;
}

.ef-bpicker__hint.is-ok {
  color: var(--color-primary-teal);
}

.ef-bpicker__hint.is-warn {
  color: var(--color-warning-ink, #a3610a);
}

.ef-bpicker__hint.is-muted {
  color: var(--ink-400);
}

.ef-bpicker__caret {
  color: var(--ink-400);
  font-size: 18px;
  line-height: 1;
  transform: rotate(90deg);
}

.ef-bpicker__pop {
  position: absolute;
  z-index: 30;
  top: calc(100% + 6px);
  left: 0;
  right: 0;
  background: var(--bg-surface);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  box-shadow: var(--shadow-lg, 0 12px 28px rgba(16, 40, 32, 0.16));
  overflow: hidden;
}

.ef-bpicker__search {
  display: flex;
  align-items: center;
  gap: var(--space-2);
  padding: var(--space-2) var(--space-3);
  border-bottom: 1px solid var(--color-border);
}

.ef-bpicker__input {
  flex: 1;
  min-width: 0;
  border: 0;
  outline: none;
  font-size: var(--fs-sm);
  background: transparent;
  color: var(--ink-900);
}

.ef-bpicker__count {
  font-size: var(--fs-xs);
  color: var(--ink-500);
  white-space: nowrap;
}

.ef-bpicker__list {
  list-style: none;
  margin: 0;
  padding: 4px;
  max-height: 320px;
  overflow-y: auto;
}

.ef-bpicker__opt {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-3);
  padding: 8px var(--space-2);
  border-radius: var(--radius-sm, 6px);
  cursor: pointer;
}

.ef-bpicker__opt.is-active {
  background: var(--bg-subtle, #f2f7f4);
}

.ef-bpicker__opt.is-selected .ef-bpicker__code {
  color: var(--color-primary-teal);
}

.ef-bpicker__opt-main {
  display: flex;
  flex-direction: column;
  min-width: 0;
}

.ef-bpicker__opt-aside {
  display: flex;
  align-items: center;
  gap: var(--space-2);
  flex-shrink: 0;
}

.ef-bpicker__none {
  margin: 0;
  padding: var(--space-3);
  font-size: var(--fs-sm);
  color: var(--ink-500);
}
@media (max-width: 575.98px) {
  .ef-bpicker__code {
    white-space: normal;
    overflow-wrap: anywhere;
  }

  .ef-bpicker__meta {
    white-space: normal;
    overflow: visible;
  }

  .ef-bpicker__aside {
    display: none;
  }
}

</style>

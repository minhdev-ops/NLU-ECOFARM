<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import SoftBadge from '@/components/common/SoftBadge.vue'
import EventTimeline from '@/components/batch/EventTimeline.vue'
import EfDatePicker from '@/components/common/EfDatePicker.vue'
import EfSelect from '@/components/common/EfSelect.vue'
import { eventService } from '@/api/services/event.service'
import { useBatchQuery, useAssignedWorkersQuery } from '@/composables/useBatches'
import { useCreateEventMutation } from '@/composables/useEvents'
import { useEventFormStore, useUserStore } from '@/stores'
import {
  EVENT_FIELDS,
  EVENT_TYPE_ICONS,
  EVENT_TYPE_LABELS,
  FIELD_OPTION_LABELS,
  LOG_EVENT_TYPES,
  allowedEventTypesForStatus,
  type EventType,
} from '@/api/types/event'
import { STATUS_META, formatDate } from '@/api/types/batch'

const route = useRoute()
const router = useRouter()
const form = useEventFormStore()
const userStore = useUserStore()

const roles = computed(() => userStore.user?.role ?? [])
const isFarmerOnly = computed(() => roles.value.includes('FARMER') && !roles.value.includes('ENGINEER'))

const id = computed(() => Number(route.params.id) || 0)
const { data: batch, isLoading, isError, error } = useBatchQuery(id)
const mutation = useCreateEventMutation(id)

const saved = ref(false)
const data = computed(() => form.data as Record<string, string | number | undefined>)
const setFieldValue = (key: string, value: unknown) => {
  if (typeof value === 'string' || typeof value === 'number') {
    form.data[key] = value
  } else {
    delete form.data[key]
  }
}

const locked = computed(() => batch.value?.locked ?? false)
const statusMeta = computed(() => (batch.value ? STATUS_META[batch.value.status] : null))
const allowedTypes = computed(() =>
  batch.value ? allowedEventTypesForStatus(batch.value.status) : [],
)
const isTypeAllowed = (type: EventType) => allowedTypes.value.includes(type)
const fields = computed(() => (form.eventType ? EVENT_FIELDS[form.eventType] ?? [] : []))

/** Trường văn bản dài cần ô nhiều dòng (textarea) thay vì input một dòng. */
const LONG_TEXT_KEYS = ['text', 'note', 'reason', 'description', 'remark']

/** Danh sách chuỗi trong EVENT_FIELDS → options của EfSelect. */
const asOptions = (options?: string[]) =>
  (options ?? []).map((o) => ({ value: o, label: FIELD_OPTION_LABELS[o] ?? o }))

/** Nhãn các trường còn trống — hiện ngay trên nút lưu (backend đòi đủ mọi trường). */
const missingLabels = computed(() =>
  fields.value
    .filter((f) => {
      const value = data.value[f.key]
      return value === '' || value === undefined || value === null
    })
    .map((f) => f.label),
)
const numericError = (value: unknown) => {
  if (value === '' || value === undefined || value === null) return ''
  const n = Number(value)
  if (!Number.isFinite(n)) return 'Giá trị phải là số hợp lệ.'
  return n < 0 ? 'Không được nhập số âm.' : ''
}
const numericErrors = computed(() => {
  const errors: Record<string, string> = {}
  for (const f of fields.value) {
    if (f.type !== 'number') continue
    const msg = numericError(data.value[f.key])
    if (msg) errors[f.key] = msg
  }
  return errors
})
const invalidLabels = computed(() =>
  fields.value.filter((f) => numericErrors.value[f.key]).map((f) => f.label),
)
const occurredAtValid = computed(() => {
  if (!form.occurredAt) return false
  return !Number.isNaN(new Date(form.occurredAt).getTime())
})
const canSave = computed(
  () =>
    !!form.eventType &&
    !locked.value &&
    !mutation.isPending.value &&
    !isUploading.value &&
    missingLabels.value.length === 0 &&
    invalidLabels.value.length === 0 &&
    occurredAtValid.value,
)

const pad = (n: number) => String(n).padStart(2, '0')
const toLocalInput = (d: Date) =>
  `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`

const chipIcon = (type: string) => EVENT_TYPE_ICONS[type] ?? 'seedling'
const chipLabel = (type: string) => EVENT_TYPE_LABELS[type as EventType] ?? type

const FREQUENT_EVENT_TYPES: EventType[] = ['IRRIGATE', 'FERTILIZE_IRRIGATE', 'SPRAY_PESTICIDE', 'PRUNE_SHOOTS', 'NOTE']
const frequentTypes = computed(() =>
  LOG_EVENT_TYPES.filter((t) => FREQUENT_EVENT_TYPES.includes(t) && isTypeAllowed(t)),
)
const cultivationTypes = computed(() =>
  LOG_EVENT_TYPES.filter((t) => !FREQUENT_EVENT_TYPES.includes(t) && isTypeAllowed(t)),
)

const detailTarget = computed(() =>
  isFarmerOnly.value
    ? { name: 'farmer-batch-detail', params: { id: id.value } }
    : { name: 'batch-detail', params: { id: id.value } },
)

/* ---------------- Đính kèm ảnh thực địa ---------------- */
/** Backend nhận đúng 4 định dạng này (`AllowedMimeType`) và ≤ 20MB. */
const ACCEPTED_TYPES = ['image/jpeg', 'image/png', 'image/webp', 'application/pdf']
const MAX_FILE_SIZE = 20 * 1024 * 1024

/**
 * Chỉ người được phân công vào lô mới tải được ảnh (`BATCH_NOT_ASSIGNED` 403),
 * nên phần chọn ảnh chỉ hiện khi đúng điều kiện — không để người dùng chọn xong
 * mới nhận lỗi.
 */
const { data: assignedWorkers } = useAssignedWorkersQuery(id)
const currentUserId = computed(() => userStore.user?.id ?? null)
const canUploadPhotos = computed(
  () =>
    roles.value.includes('ADMIN') ||
    roles.value.includes('ENGINEER') ||
    roles.value.includes('QUALITY_CONTROL') ||
    (assignedWorkers.value?.content ?? []).some((worker) => worker.id === currentUserId.value),
)

interface PendingPhoto {
  id: string
  file: File
  previewUrl: string | null
}

const photos = ref<PendingPhoto[]>([])
const photoError = ref('')
const isUploading = ref(false)

const onPickPhotos = (event: Event) => {
  const input = event.target as HTMLInputElement
  const picked = Array.from(input.files ?? [])
  photoError.value = ''

  for (const file of picked) {
    if (!ACCEPTED_TYPES.includes(file.type)) {
      photoError.value = `${file.name}: chỉ nhận ảnh JPG/PNG/WEBP hoặc PDF.`
      continue
    }
    if (file.size > MAX_FILE_SIZE) {
      photoError.value = `${file.name}: vượt quá 20MB.`
      continue
    }
    if (photos.value.length >= 5) {
      photoError.value = 'Tối đa 5 tệp cho một lần ghi.'
      break
    }
    photos.value.push({
      id: `${file.name}-${file.size}-${Math.random().toString(36).slice(2, 8)}`,
      file,
      previewUrl: file.type.startsWith('image/') ? URL.createObjectURL(file) : null,
    })
  }
  // Cho phép chọn lại đúng tệp vừa xoá.
  input.value = ''
}

const removePhoto = (photo: PendingPhoto) => {
  if (photo.previewUrl) URL.revokeObjectURL(photo.previewUrl)
  photos.value = photos.value.filter((item) => item.id !== photo.id)
  photoError.value = ''
}

const humanSize = (bytes: number) =>
  bytes >= 1024 * 1024 ? `${(bytes / (1024 * 1024)).toFixed(1)} MB` : `${Math.round(bytes / 1024)} KB`

const selectType = (type: EventType) => {
  if (!isTypeAllowed(type)) return
  saved.value = false
  form.setEventType(type)
  if (type === 'SOWING' && batch.value) {
    form.data.varietyId = batch.value.varietyId
    form.data.sowDate = toLocalInput(new Date())
  }
}

const adjustFlowerCount = (delta: number) => {
  const current = Number(form.data.flowerCount) || 0
  form.data.flowerCount = Math.max(0, current + delta)
}

const save = () => {
  if (!canSave.value || !form.eventType) return
  saved.value = false
  const cleaned: Record<string, unknown> = {}
  for (const f of fields.value) {
    const value = form.data[f.key]
    if (value === '' || value === undefined || value === null) continue
    if (f.type === 'number') {
      cleaned[f.key] = Number(value)
    } else if (f.type === 'datetime-local') {
      const parsed = new Date(String(value))
      cleaned[f.key] = Number.isNaN(parsed.getTime()) ? String(value) : parsed.toISOString()
    } else {
      cleaned[f.key] = value
    }
  }
  mutation.mutate(
    {
      eventType: form.eventType,
      schemaVersion: 1,
      occurredAt: new Date(form.occurredAt).toISOString(),
      data: cleaned,
      notes: form.notes.trim() || undefined,
    },
    {
      onSuccess: async (created) => {
        // Ảnh chỉ đính kèm được sau khi sự kiện có id: tạo sự kiện → tải từng tệp.
        if (photos.value.length && created?.id) {
          isUploading.value = true
          const failed: string[] = []
          for (const photo of photos.value) {
            try {
              await eventService.uploadAttachment(created.id, photo.file)
            } catch (err) {
              failed.push(`${photo.file.name}: ${err instanceof Error ? err.message : 'lỗi tải lên'}`)
            }
          }
          isUploading.value = false
          if (failed.length) {
            photoError.value = `Nhật ký đã lưu nhưng ${failed.length} tệp chưa tải lên được → ${failed.join('; ')}`
            return
          }
        }
        saved.value = true
        form.reset()
        router.push(detailTarget.value)
      },
    },
  )
}

onMounted(() => {
  form.reset()
  form.occurredAt = toLocalInput(new Date())
})
</script>

<template>
  <div>
    <div v-if="isLoading" class="ef-stack">
      <div class="ef-skeleton" style="height: 80px" />
      <div class="ef-skeleton" style="height: 260px" />
    </div>

    <BAlert v-else-if="isError" variant="danger">
      Không tải được lô: {{ error?.message }}
    </BAlert>

    <template v-else-if="batch">
      <div class="row g-4">
        <!-- Cột phụ chỉ có ở desktop: nhận diện lô + 3 sự kiện gần nhất.
             Trước đây cột này nhồi cả timeline dài 400px, chiếm chỗ mà không
             giúp gì cho việc đang làm là ghi nhật ký mới. -->
        <div class="d-none d-lg-block col-lg-3">
          <section class="ef-panel mb-4">
            <div class="ef-panel__body">
              <p class="ef-batchcard__label">Lô đang ghi nhật ký</p>
              <div class="d-flex flex-wrap align-items-center gap-2 mb-3">
                <span class="ef-mono fw-semibold ef-batchcard__code">{{ batch.batchCode }}</span>
                <SoftBadge v-if="statusMeta" :variant="statusMeta.tone" :label="statusMeta.label" />
              </div>
              <div class="ef-meta">
                <div>
                  <div class="ef-meta__label">Nhà màng</div>
                  <div class="ef-meta__value">{{ batch.greenhouseName }}</div>
                </div>
                <div>
                  <div class="ef-meta__label">Giống</div>
                  <div class="ef-meta__value">{{ batch.varietyName }}</div>
                </div>
                <div>
                  <div class="ef-meta__label">Ngày bắt đầu</div>
                  <div class="ef-meta__value">{{ formatDate(batch.startDate) }}</div>
                </div>
              </div>
            </div>
          </section>

          <section class="ef-panel">
            <div class="ef-panel__head">
              <h2 class="ef-panel__title">Nhật ký gần đây</h2>
              <RouterLink :to="detailTarget" class="small fw-semibold text-decoration-none">
                Xem tất cả
              </RouterLink>
            </div>
            <div class="ef-panel__body">
              <EventTimeline :batch-id="id" :limit="3" compact />
            </div>
          </section>
        </div>

        <div class="col-12 col-lg-9 ef-logcol">
          <!-- Băng nhận diện lô: một dòng gọn thay cho card 95px trên điện thoại. -->
          <div class="ef-logstrip d-lg-none">
            <span class="ef-mono fw-semibold">{{ batch.batchCode }}</span>
            <SoftBadge v-if="statusMeta" :variant="statusMeta.tone" :label="statusMeta.label" />
            <span class="ef-logstrip__meta">
              {{ batch.varietyName }} · <span class="ef-nowrap">{{ batch.greenhouseName }}</span> ·
              {{ formatDate(batch.startDate) }}
            </span>
          </div>

          <BAlert v-if="locked" variant="warning" class="mb-4">
            <FontAwesomeIcon icon="lock" aria-hidden="true" />
            <span>Lô đã khóa, không thể ghi nhật ký.</span>
          </BAlert>

          <!-- Bước 1: việc bắt buộc. Chọn xong mới mở biểu mẫu chi tiết. -->
          <section class="ef-panel mb-4">
            <div class="ef-panel__head">
              <div>
                <h2 class="ef-panel__title">
                  <span class="ef-stepnum">1</span>
                  Loại công việc
                  <SoftBadge variant="warning" label="Bắt buộc" :dot="false" class="ms-1" />
                </h2>
              </div>
            </div>
            <div class="ef-panel__body">
              <div v-if="frequentTypes.length" class="mb-3">
                <span class="ef-chip-group-label">Thường xuyên</span>
                <div class="ef-chips">
                  <button
                    v-for="type in frequentTypes"
                    :key="type"
                    type="button"
                    class="ef-chip-btn"
                    :class="{ 'is-active': form.eventType === type }"
                    :disabled="!isTypeAllowed(type)"
                    :title="isTypeAllowed(type) ? chipLabel(type) : `Không khả dụng ở giai đoạn ${statusMeta?.label ?? batch.status}`"
                    :aria-pressed="form.eventType === type"
                    @click="selectType(type)"
                  >
                    <FontAwesomeIcon :icon="chipIcon(type)" aria-hidden="true" />
                    <span>{{ chipLabel(type) }}</span>
                  </button>
                </div>
              </div>
              <div v-if="cultivationTypes.length">
                <span class="ef-chip-group-label">Canh tác</span>
                <div class="ef-chips">
                  <button
                    v-for="type in cultivationTypes"
                    :key="type"
                    type="button"
                    class="ef-chip-btn"
                    :class="{ 'is-active': form.eventType === type }"
                    :disabled="!isTypeAllowed(type)"
                    :title="isTypeAllowed(type) ? chipLabel(type) : `Không khả dụng ở giai đoạn ${statusMeta?.label ?? batch.status}`"
                    :aria-pressed="form.eventType === type"
                    @click="selectType(type)"
                  >
                    <FontAwesomeIcon :icon="chipIcon(type)" aria-hidden="true" />
                    <span>{{ chipLabel(type) }}</span>
                  </button>
                </div>
              </div>
            </div>
          </section>

          <!-- Bước 2: chỉ mở khi đã chọn loại việc. Trước khi chọn thì chỉ một dải
               nhắc gọn, không bày ô nhập trống. -->
          <!-- Chưa chọn loại công việc: bước 2–3 chưa mở. Thay vì để trống một
               mảng ~460px ở màn rộng, hiện gợi ý để người dùng biết phải làm gì. -->
          <div v-if="!form.eventType" class="ef-logempty">
            <FontAwesomeIcon icon="circle-info" aria-hidden="true" />
            <p>
              Chọn loại công việc ở bước 1 để mở biểu mẫu nhập số liệu, thời điểm và ảnh thực địa.
            </p>
          </div>

          <section v-if="form.eventType" class="ef-panel mb-4">
            <div class="ef-panel__head">
              <div>
                <h2 class="ef-panel__title">
                  <span class="ef-stepnum">2</span>
                  Thời điểm &amp; chi tiết
                </h2>
              </div>
            </div>
            <div class="ef-panel__body">
              <div class="row g-3">
                <div class="col-12" :class="{ 'col-md-6': fields.length > 1 }">
                  <span class="ef-label d-block">Thời điểm ghi nhận</span>
                  <EfDatePicker
                    id="event-occurred-at"
                    v-model="form.occurredAt"
                    mode="datetime"
                    label="thời điểm ghi nhận"
                    placeholder="dd/mm/yyyy hh:mm"
                  />
                </div>

                <div
                  v-for="f in fields"
                  :key="f.key"
                  class="col-12"
                  :class="{ 'col-md-6': f.type !== 'text' || !LONG_TEXT_KEYS.includes(f.key) }"
                >
                  <label :for="`event-field-${f.key}`" class="ef-label">{{ f.label }}</label>
                  <EfSelect
                    v-if="f.type === 'select'"
                    :id="`event-field-${f.key}`"
                    :model-value="(data[f.key] ?? null) as string | number | null"
                    :label="f.label"
                    placeholder="Chọn"
                    :searchable="false"
                    :options="asOptions(f.options)"
                    @update:model-value="(v) => setFieldValue(f.key, v)"
                  />
                  <div
                    v-else-if="form.eventType === 'POLLINATION' && f.key === 'flowerCount'"
                    class="d-flex align-items-center gap-2"
                  >
                    <BButton variant="secondary" class="flex-shrink-0" @click="adjustFlowerCount(-50)">−</BButton>
                    <BFormInput
                      :id="`event-field-${f.key}`"
                      :model-value="data[f.key]"
                      type="number"
                      step="any"
                      min="0"
                      class="text-center"
                      :class="{ 'is-invalid': numericErrors[f.key] }"
                      :aria-invalid="numericErrors[f.key] ? 'true' : undefined"
                      @update:model-value="(v) => setFieldValue(f.key, v)"
                    />
                    <BButton variant="secondary" class="flex-shrink-0" @click="adjustFlowerCount(50)">+</BButton>
                  </div>
                  <BFormTextarea
                    v-else-if="f.type === 'text' && LONG_TEXT_KEYS.includes(f.key)"
                    :id="`event-field-${f.key}`"
                    :model-value="data[f.key] != null ? String(data[f.key]) : ''"
                    rows="3"
                    placeholder="Ghi ngắn gọn việc đã làm, tình trạng cây…"
                    @update:model-value="(v) => setFieldValue(f.key, v)"
                  />
                  <BFormInput
                    v-else
                    :id="`event-field-${f.key}`"
                    :model-value="data[f.key]"
                    :type="f.type"
                    :min="f.type === 'number' ? '0' : undefined"
                    :step="f.type === 'number' ? 'any' : undefined"
                    :class="{ 'is-invalid': numericErrors[f.key] }"
                    :aria-invalid="numericErrors[f.key] ? 'true' : undefined"
                    @update:model-value="(v) => setFieldValue(f.key, v)"
                  />
                  <div v-if="numericErrors[f.key]" class="invalid-feedback d-block">
                    {{ numericErrors[f.key] }}
                  </div>
                </div>

                <div class="col-12">
                  <label for="event-notes" class="ef-label">Ghi chú bổ sung</label>
                  <BFormTextarea
                    id="event-notes"
                    v-model="form.notes"
                    rows="2"
                    placeholder="Ghi chú thêm về lần thực hiện (tuỳ chọn)"
                  />
                </div>

                <!-- Đính kèm ảnh thực địa: chỉ người được phân công vào lô mới tải được. -->
                <div class="col-12">
                  <div class="ef-photos">
                <div class="ef-photos__head">
                  <span class="ef-label mb-0">Ảnh / chứng từ thực địa</span>
                  <span class="ef-photos__hint">Tối đa 5 tệp · JPG/PNG/WEBP/PDF · ≤ 20MB</span>
                </div>

                <template v-if="canUploadPhotos">

                <ul v-if="photos.length" class="ef-photos__list" role="list">
                  <li v-for="photo in photos" :key="photo.id" class="ef-photos__item">
                    <img
                      v-if="photo.previewUrl"
                      :src="photo.previewUrl"
                      :alt="photo.file.name"
                      class="ef-photos__thumb"
                    />
                    <span v-else class="ef-photos__file">
                      <FontAwesomeIcon icon="file-lines" aria-hidden="true" />
                    </span>
                    <span class="ef-photos__meta">
                      <span class="ef-photos__name">{{ photo.file.name }}</span>
                      <span class="ef-photos__size">{{ humanSize(photo.file.size) }}</span>
                    </span>
                    <button
                      type="button"
                      class="ef-photos__remove"
                      :aria-label="`Xoá ${photo.file.name}`"
                      @click="removePhoto(photo)"
                    >
                      <FontAwesomeIcon icon="xmark" aria-hidden="true" />
                    </button>
                  </li>
                </ul>

                <label class="ef-photos__pick">
                  <input
                    type="file"
                    multiple
                    accept="image/jpeg,image/png,image/webp,application/pdf"
                    class="visually-hidden"
                    @change="onPickPhotos"
                  />
                  <FontAwesomeIcon icon="camera" aria-hidden="true" />
                  {{ photos.length ? 'Thêm tệp khác' : 'Chọn ảnh / tệp đính kèm' }}
                </label>

                <p v-if="photoError" class="ef-error small mb-0">{{ photoError }}</p>
                </template>

                <p v-else class="ef-photos__locked">
                  <FontAwesomeIcon icon="lock" aria-hidden="true" />
                  Bạn chưa được phân công vào lô này nên không tải được ảnh. Nhật ký vẫn
                  ghi được bình thường.
                </p>
                  </div>
                </div>
              </div>
            </div>
          </section>

          <!-- Chưa chọn loại việc: chỗ trống bên dưới được lấp bằng nhật ký gần đây
               (cột phụ chỉ có ở desktop) thay vì một khoảng trắng lớn. -->
          <section v-if="!form.eventType" class="ef-panel mb-4 d-lg-none">
            <div class="ef-panel__head">
              <h2 class="ef-panel__title">Nhật ký gần đây</h2>
              <RouterLink :to="detailTarget" class="small fw-semibold text-decoration-none">
                Xem tất cả
              </RouterLink>
            </div>
            <div class="ef-panel__body">
              <EventTimeline :batch-id="id" :limit="3" compact />
            </div>
          </section>

          <BAlert v-if="saved" variant="success" class="mb-3">Đã lưu nhật ký canh tác.</BAlert>
          <BAlert v-if="mutation.isError.value" variant="danger" class="mb-3">
            Lưu thất bại: {{ mutation.error.value?.message }}
          </BAlert>

          <!-- Bước 3 gộp vào một thẻ có viền để nút chính không bị lơ lửng giữa nền. -->
          <div class="ef-logform__actions">
            <div class="ef-logform__meta">
              <p class="ef-logform__hint" :class="{ 'is-blocked': !canSave }">
                <template v-if="!form.eventType">Chọn loại công việc ở bước 1 để lưu.</template>
                <template v-else-if="missingLabels.length || invalidLabels.length || !occurredAtValid">
                  <span v-if="missingLabels.length">Còn thiếu: {{ missingLabels.join(', ') }}.</span>
                  <span v-if="invalidLabels.length">
                    Giá trị không hợp lệ: {{ invalidLabels.join(', ') }}.
                  </span>
                  <span v-if="!occurredAtValid">Thời điểm ghi nhận không hợp lệ.</span>
                </template>
                <template v-else>Đủ thông tin, bấm lưu để ghi vào nhật ký lô.</template>
              </p>
            </div>
            <BButton
              variant="primary"
              size="lg"
              class="ef-logform__save"
              :disabled="!canSave"
              @click="save"
            >
              <BSpinner v-if="isUploading" small />
              <FontAwesomeIcon v-else icon="floppy-disk" aria-hidden="true" />
              {{
                isUploading
                  ? 'Đang tải ảnh lên...'
                  : mutation.isPending.value
                    ? 'Đang lưu...'
                    : 'Lưu nhật ký canh tác'
              }}
            </BButton>
          </div>
          <!-- Chỗ trống bằng chiều cao thanh dính để trường cuối không bị che. -->
          <div class="ef-logform__gap" aria-hidden="true" />
        </div>
      </div>
    </template>
  </div>
</template>

<style scoped>
/* Một dòng nhận diện lô cho điện thoại: mã + trạng thái + nguồn gốc. */
.ef-logstrip {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-bottom: var(--space-3);
  padding: 8px 12px;
  border: 1px solid var(--line);
  border-radius: var(--r-md);
  background: var(--surface);
}

.ef-logstrip__meta {
  flex-basis: 100%;
  font-size: var(--fs-xs);
  color: var(--ink-500);
}

/* Mã lô là thứ nhận diện duy nhất của trang này: cho nó cỡ chữ lớn hơn hẳn
   các dòng meta để mắt bám vào đó trước. */
.ef-batchcard__label {
  margin: 0 0 4px;
  font-size: var(--fs-xs);
  font-weight: 600;
  letter-spacing: 0.04em;
  text-transform: uppercase;
  color: var(--ink-500);
}

.ef-batchcard__code {
  font-size: 1rem;
  letter-spacing: 0.01em;
}

.ef-logform__note {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: 0;
  font-size: var(--fs-xs);
  color: var(--ink-500);
}

/* ---------------- Đính kèm ảnh ---------------- */
.ef-photos {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding-top: var(--space-3);
  border-top: 1px dashed var(--line);
}

.ef-photos__head {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.ef-photos__hint {
  font-size: var(--fs-xs);
  color: var(--ink-500);
}

.ef-photos__list {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  margin: 0;
  padding: 0;
  list-style: none;
}

.ef-photos__item {
  position: relative;
  display: flex;
  align-items: center;
  gap: 8px;
  max-width: 260px;
  padding: 6px 28px 6px 6px;
  border: 1px solid var(--line);
  border-radius: var(--r-md);
  background: var(--surface);
}

.ef-photos__thumb {
  width: 44px;
  height: 44px;
  object-fit: cover;
  border-radius: var(--r-sm, 4px);
}

.ef-photos__file {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 44px;
  height: 44px;
  border-radius: var(--r-sm, 4px);
  background: var(--surface-2);
  color: var(--ink-500);
}

.ef-photos__meta {
  display: flex;
  flex-direction: column;
  min-width: 0;
}

.ef-photos__name {
  font-size: var(--fs-xs);
  font-weight: 600;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.ef-photos__size {
  font-size: var(--fs-xs);
  color: var(--ink-500);
}

.ef-photos__remove {
  position: absolute;
  top: 4px;
  right: 4px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 20px;
  height: 20px;
  border: 0;
  border-radius: 50%;
  background: var(--surface-2);
  color: var(--ink-500);
  cursor: pointer;
}

.ef-photos__pick {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  align-self: flex-start;
  min-height: 44px;
  padding: 0 14px;
  border: 1px dashed var(--line-strong);
  border-radius: var(--r-md);
  font-size: var(--fs-sm);
  font-weight: 500;
  color: var(--ink-700);
  cursor: pointer;
}

.ef-photos__pick:hover {
  border-color: var(--brand-400, var(--brand-600));
  color: var(--brand-700);
}

.ef-photos__locked {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: 0;
  font-size: var(--fs-xs);
  color: var(--ink-500);
}

/* Số thứ tự bước: cho biểu mẫu một đường đi rõ (1 chọn việc → 2 số liệu → 3 lưu)
   thay vì ba thẻ ngang hàng không biết bắt đầu từ đâu. */
.ef-stepnum {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 22px;
  height: 22px;
  margin-right: 8px;
  border-radius: 999px;
  background: var(--brand-100);
  color: var(--brand-800);
  font-size: var(--fs-xs);
  font-weight: 700;
  vertical-align: 1px;
}

.ef-chip-group-label {
  display: block;
  margin-bottom: 8px;
  font-size: var(--fs-xs);
  font-weight: 600;
  letter-spacing: 0.04em;
  text-transform: uppercase;
  color: var(--ink-500);
}

.ef-chip-btn:disabled {
  opacity: 0.5;
  cursor: not-allowed;
  filter: blur(0.5px);
}

.ef-logform__actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 10px 16px;
  /* Là chân của biểu mẫu: có viền + nền riêng để nút chính không lơ lửng. */
  padding: var(--space-3) var(--space-4);
  border: 1px solid var(--line);
  border-radius: var(--r-md);
  background: var(--surface-2, var(--surface));
}

.ef-logform__meta {
  flex: 1 1 260px;
  min-width: 0;
}

.ef-logform__hint {
  margin: 0;
  font-size: var(--fs-sm);
  color: var(--ink-600);
}

.ef-logform__hint.is-blocked {
  color: var(--ink-500);
}

/* Nút Lưu không kéo hết bề ngang cột 800px: rộng quá thì khó nhận ra là một nút. */
.ef-logform__save {
  width: auto;
  min-width: 280px;
}

/* Trạng thái chờ (chưa chọn loại việc): giữ viền và chữ đủ rõ để vẫn đọc ra là
   nút bấm được, thay vì một khối xám mờ như bị vô hiệu hoàn toàn. */
.ef-logform__save:disabled {
  background: var(--surface-2);
  border: 1px solid var(--line-strong);
  color: var(--ink-500);
  opacity: 1;
}

.ef-logform__hint {
  margin: 0;
  font-size: var(--fs-xs);
  color: var(--ink-500);
}

.ef-logform__gap {
  display: none;
}

/* Gợi ý khi chưa chọn loại công việc: giữ chỗ cho bước 2–3 để cột phải không
   bị hụt giữa trang. */
.ef-logempty {
  display: flex;
  align-items: center;
  gap: 10px;
  min-height: 140px;
  margin-bottom: 16px;
  padding: 16px;
  border: 1px dashed var(--line-strong);
  border-radius: var(--r-md);
  background: var(--surface-2, var(--surface));
  color: var(--ink-600);
  font-size: var(--fs-sm);
}

.ef-logempty p {
  margin: 0;
  max-width: 46ch;
}

/* Cột biểu mẫu: cho thanh Lưu bám đáy trên màn rộng (trước đây nút nằm ngay
   dưới bước 1, để trống ~60% chiều cao bên phải). */
@media (min-width: 992px) {
  .ef-logcol {
    display: flex;
    flex-direction: column;
  }

  .ef-logcol .ef-logform__actions {
    margin-top: auto;
  }
}

@media (max-width: 991.98px) {
  /* Cố định đáy + chừa chỗ: nếu để sticky, thanh sẽ đè lên trường cuối khi
     nội dung ngắn hơn màn hình (đo được: nhãn cuối bị che 36px). */
  .ef-logform__actions {
    position: fixed;
    left: 0;
    right: 0;
    bottom: 0;
    z-index: 25;
    display: block;
    margin-top: 0;
    padding: 8px 16px calc(8px + env(safe-area-inset-bottom, 0px));
    background: var(--surface);
    border: 0;
    border-top: 1px solid var(--line);
    border-radius: 0;
  }

  .ef-logform__save {
    width: 100%;
  }

  /* Trên điện thoại vẫn phải thấy "Còn thiếu …" — đó là lý do nút bị mờ. */
  .ef-logform__hint {
    margin-bottom: 6px;
    font-size: var(--fs-xs);
  }

  .ef-logform__gap {
    display: block;
    height: 104px;
  }
}
</style>

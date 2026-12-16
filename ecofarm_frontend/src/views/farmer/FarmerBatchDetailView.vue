<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import SoftBadge from '@/components/common/SoftBadge.vue'
import StageRail from '@/components/common/StageRail.vue'
import TaskList from '@/components/batch/TaskList.vue'
import EventTimeline from '@/components/batch/EventTimeline.vue'
import { useBatchQuery } from '@/composables/useBatches'
import { useUserStore } from '@/stores'
import { STATUS_META, formatDate, type Problem } from '@/api/types/batch'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()

const id = computed(() => Number(route.params.id) || 0)
const { data, isLoading, isError, error, refetch } = useBatchQuery(id)

const roles = computed(() => userStore.user?.role ?? [])
const isFarmer = computed(() => roles.value.includes('FARMER'))

const problem = computed(() => error.value as (Error & { status?: number } & Partial<Problem>) | null)
const errorStatus = computed(() => problem.value?.status ?? 0)
const locked = computed(() => data.value?.locked ?? false)
const statusMeta = computed(() => (data.value ? STATUS_META[data.value.status] : null))

const logOpen = ref(true)
const tasksOpen = ref(true)
</script>

<template>
  <div class="ef-page">
    <RouterLink :to="{ name: 'farmer-home' }" class="ef-back">
      <FontAwesomeIcon icon="arrow-left" aria-hidden="true" /> Lô của tôi
    </RouterLink>

    <div v-if="isLoading" class="ef-skeleton-stack" aria-hidden="true">
      <div class="ef-skeleton" style="width: 40%; height: 26px"></div>
      <div class="ef-skeleton" style="height: 120px"></div>
      <div class="ef-skeleton" style="height: 220px"></div>
    </div>

    <template v-else-if="isError">
      <div v-if="errorStatus === 403 || errorStatus === 404" class="ef-empty">
        <div class="ef-empty__icon">
          <FontAwesomeIcon :icon="errorStatus === 404 ? 'inbox' : 'lock'" aria-hidden="true" />
        </div>
        <p class="ef-empty__title">
          {{ errorStatus === 404 ? 'Không tìm thấy lô' : 'Bạn không có quyền xem lô này' }}
        </p>
        <RouterLink :to="{ name: 'farmer-home' }" class="btn btn-outline-secondary btn-sm">
          <FontAwesomeIcon icon="arrow-left" aria-hidden="true" /> Lô của tôi
        </RouterLink>
      </div>
      <BAlert v-else variant="danger" class="d-flex flex-wrap gap-2 align-items-center">
        <span class="flex-grow-1">Không tải được lô: {{ problem?.message }}</span>
        <BButton size="sm" variant="outline-secondary" @click="refetch()">Thử lại</BButton>
      </BAlert>
    </template>

    <template v-else-if="data">
      <header class="ef-page-head">
        <div>
          <div class="ef-detail-head__row">
            <h1 class="ef-page-title">{{ data.batchCode }}</h1>
            <SoftBadge v-if="statusMeta" :variant="statusMeta.tone" :label="statusMeta.label" />
          </div>
          <p class="ef-page-sub">
            {{ data.varietyName }} · <span class="ef-nowrap">{{ data.greenhouseName }}</span>
          </p>
        </div>

        <!-- Việc chính của công nhân là ghi nhật ký: để nút ở đầu trang thay vì
             nằm cuối một khối dài phải cuộn mới thấy. -->
        <div v-if="isFarmer" class="ef-page-actions">
          <button
            type="button"
            class="btn btn-primary bdt-cta"
            :disabled="locked"
            :title="locked ? 'Lô đã khoá dữ liệu' : 'Ghi nhật ký canh tác'"
            @click="router.push({ name: 'batch-log', params: { id } })"
          >
            <FontAwesomeIcon icon="pen-to-square" aria-hidden="true" /> Ghi nhật ký
          </button>
        </div>
      </header>

      <BAlert v-if="locked" variant="warning">
        <FontAwesomeIcon icon="lock" aria-hidden="true" />
        Lô đã khóa dữ liệu. Không thể thêm hoặc sửa nhật ký canh tác.
      </BAlert>

      <section class="ef-panel">
        <div class="ef-panel__body">
          <StageRail :status="data.status" size="lg" labels />
        </div>
      </section>

      <section class="ef-panel">
        <div class="ef-panel__head">
          <h2 class="ef-panel__title">Thông tin lô</h2>
        </div>
        <div class="ef-panel__body">
          <div class="ef-meta">
            <div>
              <div class="ef-meta__label">Nhà màng</div>
              <div class="ef-meta__value">{{ data.greenhouseName }}</div>
            </div>
            <div>
              <div class="ef-meta__label">Giống</div>
              <div class="ef-meta__value">{{ data.varietyName }}</div>
            </div>
            <div>
              <div class="ef-meta__label">Ngày bắt đầu</div>
              <div class="ef-meta__value">{{ formatDate(data.startDate) }}</div>
            </div>
            <div>
              <div class="ef-meta__label">Ngày thụ phấn</div>
              <div class="ef-meta__value">{{ formatDate(data.pollinationDate) }}</div>
            </div>
            <div>
              <div class="ef-meta__label">Thu hoạch dự kiến</div>
              <div class="ef-meta__value">{{ formatDate(data.expectedHarvestDate) }}</div>
            </div>
            <div>
              <div class="ef-meta__label">Ngày thu hoạch thực tế</div>
              <div class="ef-meta__value">{{ formatDate(data.actualHarvestDate) }}</div>
            </div>
            <div>
              <div class="ef-meta__label">Số sự kiện</div>
              <div class="ef-meta__value">{{ data.eventCount }}</div>
            </div>
          </div>
        </div>
      </section>

      <section class="ef-panel">
        <div class="ef-panel__head">
          <h2 class="ef-panel__title">Nhật ký canh tác</h2>
          <div class="d-flex align-items-center gap-2">
            <BButton
              v-if="isFarmer && !locked"
              size="sm"
              variant="primary"
              @click="router.push({ name: 'batch-log', params: { id } })"
            >
              <FontAwesomeIcon icon="plus" aria-hidden="true" /> Ghi nhật ký
            </BButton>
            <BButton
              size="sm"
              variant="outline-secondary"
              :aria-label="logOpen ? 'Thu gọn nhật ký' : 'Mở rộng nhật ký'"
              :aria-expanded="logOpen"
              @click="logOpen = !logOpen"
            >
              <FontAwesomeIcon :icon="logOpen ? 'chevron-up' : 'chevron-down'" aria-hidden="true" />
            </BButton>
          </div>
        </div>
        <div v-show="logOpen" class="ef-panel__body log-scroll">
          <!-- Màn hình nhỏ chỉ cần vài dòng gần nhất; xem đầy đủ ở trang ghi nhật ký. -->
          <EventTimeline :batch-id="id" :limit="5" :locked="locked" />
          <RouterLink
            :to="{ name: 'batch-log', params: { id } }"
            class="bdt-seeall"
          >
            Xem toàn bộ nhật ký
            <FontAwesomeIcon icon="arrow-right" aria-hidden="true" />
          </RouterLink>
        </div>
      </section>

      <section class="ef-panel">
        <div class="ef-panel__head">
          <h2 class="ef-panel__title">Công việc</h2>
          <BButton
            size="sm"
            variant="outline-secondary"
            :aria-label="tasksOpen ? 'Thu gọn công việc' : 'Mở rộng công việc'"
            :aria-expanded="tasksOpen"
            @click="tasksOpen = !tasksOpen"
          >
            <FontAwesomeIcon :icon="tasksOpen ? 'chevron-up' : 'chevron-down'" aria-hidden="true" />
          </BButton>
        </div>
        <div v-show="tasksOpen" class="ef-panel__body log-scroll">
          <TaskList
            :batch-id="id"
            :batch-status="data.status"
            :is-engineer="false"
            :is-farmer="isFarmer"
            :is-qc="false"
            :locked="locked"
            :workers="[]"
          />
        </div>
      </section>
    </template>
  </div>
</template>

<style scoped>
/* Nút ghi nhật ký ở đầu trang: trên điện thoại chiếm trọn bề ngang vì đó là
   việc chính của công nhân; từ máy tính bảng trở lên thu lại vừa phải. */
.bdt-cta {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  min-height: 40px;
}

.bdt-seeall {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  margin-top: 12px;
  min-height: 40px;
  color: var(--brand-700);
  font-size: var(--fs-sm);
  font-weight: 600;
  text-decoration: none;
}

.bdt-seeall:hover {
  text-decoration: underline;
}

@media (max-width: 575.98px) {
  .ef-page-actions .bdt-cta {
    width: 100%;
  }
}

@media (min-width: 992px) {
  .log-scroll {
    max-height: 60vh;
    overflow-y: auto;
  }
}
</style>

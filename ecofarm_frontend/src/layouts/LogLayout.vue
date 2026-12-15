<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import { useUserStore } from '@/stores'
import { useLogoutMutation } from '@/composables/useAuth'

const route = useRoute()
const userStore = useUserStore()
const { mutate: logout, isPending: isLoggingOut } = useLogoutMutation()

const displayName = computed(() => userStore.user?.fullName || userStore.user?.email || 'Người dùng')
const initials = computed(() =>
  displayName.value
    .split(' ')
    .filter(Boolean)
    .slice(-2)
    .map((part) => part.charAt(0).toUpperCase())
    .join(''),
)
const isFarmer = computed(() => {
  const roles = userStore.user?.role ?? []
  return roles.includes('FARMER') && !roles.includes('ENGINEER')
})
const detailTarget = computed(() =>
  isFarmer.value
    ? { name: 'farmer-batch-detail', params: { id: route.params.id } }
    : { name: 'batch-detail', params: { id: route.params.id } },
)
</script>

<template>
  <div class="ef-log">
    <header class="ef-log__top">
      <div class="ef-log__bar">
        <RouterLink
          :to="detailTarget"
          class="btn btn-sm btn-outline-secondary d-inline-flex align-items-center gap-2"
          aria-label="Quay lại chi tiết lô"
        >
          <FontAwesomeIcon icon="arrow-left" aria-hidden="true" />
          <!-- Desktop: nói rõ nút dẫn đi đâu, vì thanh nav đáy đã bỏ (nó chỉ lặp lại
               đúng đường đi này). -->
          <span class="d-none d-lg-inline">Chi tiết lô</span>
        </RouterLink>

        <div class="lh-1 ms-1">
          <!-- Tiêu đề trang là h1 thật: trước đây là div nên cây tiêu đề bắt đầu từ h2. -->
          <h1 class="ef-log__title">Ghi nhật ký canh tác</h1>
          <div class="ef-brand-sub">EcoFarm</div>
        </div>

        <div class="ms-auto d-flex align-items-center gap-2">
          <span class="ef-avatar d-none d-sm-inline-flex justify-content-center" :title="displayName" aria-hidden="true">{{ initials }}</span>
          <span class="ef-user d-none d-md-flex">
            <span class="ef-user-name">{{ displayName }}</span>
            <span class="ef-user-role">{{ isFarmer ? 'Công nhân' : 'Kỹ sư' }}</span>
          </span>
          <!-- Đăng xuất là việc phụ: để nút trung tính, không tô đỏ tranh chỗ với
               nút Lưu màu xanh. Trên điện thoại chỉ còn biểu tượng. -->
          <BButton
            size="sm"
            variant="outline-secondary"
            :disabled="isLoggingOut"
            aria-label="Đăng xuất"
            @click="logout()"
          >
            <FontAwesomeIcon icon="right-from-bracket" class="d-sm-none" aria-hidden="true" />
            <span class="d-none d-sm-inline">Đăng xuất</span>
          </BButton>
        </div>
      </div>
    </header>

    <main class="ef-log__main">
      <RouterView />
    </main>
  </div>
</template>

<style scoped>
.ef-log {
  min-height: 100vh;
  /* Toàn app đặt `html, body { overflow: hidden }` cho app shell, nên layout
     ghi nhật ký phải tự làm vùng cuộn. Trước đây thiếu chỗ này: nội dung cao
     1046px trong màn 844px nhưng không cuộn được → các trường cuối bị cắt. */
  height: 100dvh;
  overflow-y: auto;
  overscroll-behavior: contain;
  display: flex;
  flex-direction: column;
  background: var(--ground);
}

.ef-log__top {
  position: sticky;
  top: 0;
  z-index: 20;
  background: var(--surface);
  border-bottom: 1px solid var(--line);
}

.ef-log__bar {
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
  max-width: 1100px;
  margin: 0 auto;
  padding: 10px 16px;
}

@media (max-width: 575.98px) {
  .ef-log__bar {
    padding: 8px 12px;
    gap: 8px;
  }
}

.ef-log__title {
  margin: 0;
  font-size: var(--fs-base);
  font-weight: 600;
  line-height: 1.2;
}

/* Vùng chạm tối thiểu 44px cho hai nút chỉ có biểu tượng. */
.ef-log__bar .btn {
  min-width: 44px;
}

.ef-log__main {
  flex: 1 1 auto;
  width: 100%;
  max-width: 1100px;
  margin: 0 auto;
  padding: 20px 16px 28px;
  /* Cho lưới bên trong cao bằng vùng còn lại: nhờ vậy chân biểu mẫu (nút Lưu)
     bám đáy khung thay vì lơ lửng giữa trang khi mới chọn bước 1. */
  display: flex;
  flex-direction: column;
}

.ef-log__main > .row {
  flex: 1 1 auto;
}

@media (min-width: 992px) {
  .ef-log__main {
    padding-bottom: 32px;
  }
}
</style>

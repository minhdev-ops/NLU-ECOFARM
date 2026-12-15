<script setup lang="ts">
import { ref } from 'vue'
import QuickSearchPalette from '@/components/layout/QuickSearchPalette.vue'
import { useRoute } from 'vue-router'

const route = useRoute()

const mobileMenuOpen = ref(false)

defineEmits<{
  toggleMenu: []
}>()

const toggleMenu = () => {
  mobileMenuOpen.value = !mobileMenuOpen.value
  // Emit to parent for drawer control
}
</script>

<template>
  <header class="ef-header" role="banner">
    <div class="ef-header__inner">
      <!-- Hamburger (mobile) -->
      <button
        type="button"
        class="ef-header__hamburger btn btn-icon btn-ghost d-xl-none"
        aria-label="Mở menu điều hướng"
        aria-expanded="false"
        aria-controls="app-sidebar"
        @click="$emit('toggleMenu')"
      >
        <FontAwesomeIcon icon="bars" aria-hidden="true" />
      </button>

      <!-- Brand: chỉ hiện khi sidebar đã ẩn (<1200px), tránh lặp logo -->
      <div class="ef-header__brand d-xl-none">
        <RouterLink :to="{ name: 'dashboard' }" class="ef-brand" aria-label="EcoFarm - Trang chủ">
          <span class="ef-brand__mark" aria-hidden="true">
            <img src="@/assets/logo.png" alt="" width="40" height="40" />
          </span>
          <div class="ef-brand__text">
            <span class="ef-brand__title">EcoFarm</span>
          </div>
        </RouterLink>
      </div>

      <!-- Không còn ô/nút tìm kiếm trên topbar: mỗi trang đã có bộ lọc riêng.
           Bảng lệnh tra cứu vẫn mở được bằng ⌘K / Ctrl+K (không chiếm chỗ). -->
      <QuickSearchPalette :show-trigger="false" />

      <!-- Actions (right side) -->
      <div class="ef-header__actions">
        <!-- Thông tin người dùng đã chuyển xuống đáy sidebar: topbar chỉ còn
             điều hướng, tránh hai vùng cùng hiển thị "tôi là ai". -->
      </div>
    </div>
  </header>
</template>

<style scoped>
.ef-header {
  position: sticky;
  top: 0;
  z-index: var(--z-header);
  height: var(--header-height);
  background: var(--bg-surface);
  border-bottom: 1px solid var(--color-border);
}

.ef-header__inner {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-4);
  height: 100%;
  max-width: none;
  margin: 0 auto;
  padding: 0 var(--space-4);
}

/* Căn lề trái của header trùng với content column (24px) ở desktop,
   để ô tìm kiếm và breadcrumb/card không lệch nhau 8px. */
@media (min-width: 1200px) {
  .ef-header__inner {
    padding: 0 var(--space-6);
  }
}

/* Desktop: sidebar luôn hiện nên header không còn gì để chứa (hamburger đã ẩn).
   Bỏ hẳn dải 64px trống này, trả lại chiều cao cho nội dung;
   breadcrumb phía dưới vẫn cho biết đang ở đâu. */
@media (min-width: 1200px) {
  .ef-header {
    display: none;
  }
}

.ef-header__hamburger {
  flex-shrink: 0;
  width: 40px;
  height: 40px;
  color: var(--color-text-secondary);
  border-color: var(--color-border);
}

.ef-header__hamburger:hover {
  background: var(--color-surface-muted);
  border-color: var(--color-border-strong);
  color: var(--color-text-primary);
}

.ef-header__brand {
  flex-shrink: 0;
}

.ef-brand {
  display: flex;
  align-items: center;
  gap: var(--space-3);
  text-decoration: none;
  color: var(--color-text-inverse);
}

.ef-brand__mark {
  flex-shrink: 0;
}

.ef-brand__text {
  display: flex;
  flex-direction: column;
  line-height: 1.1;
}

.ef-brand__title {
  font-size: var(--fs-lg);
  font-weight: 700;
  letter-spacing: -0.02em;
  color: var(--color-text-primary);
}

.ef-brand__subtitle {
  font-size: var(--fs-xs);
  font-weight: 600;
  color: var(--color-text-muted);
  letter-spacing: 0.02em;
  text-transform: uppercase;
}

.ef-header__title {
  display: none;
}

.ef-header__title-text {
  display: none;
}

.ef-header__search {
  flex: 1 1 auto;
  max-width: 480px;
  min-width: 280px;
}

.ef-search {
  position: relative;
  width: 100%;
}

.ef-search__icon {
  position: absolute;
  left: var(--space-3);
  top: 50%;
  transform: translateY(-50%);
  color: var(--color-text-muted);
  font-size: var(--fs-base);
  pointer-events: none;
}

.ef-search__input {
  width: 100%;
  padding-left: 40px;
  /* Nền sáng hơn header một bậc + viền rõ: trước đây trùng màu header nên
     ô tìm kiếm trông như mảng chết. */
  background: var(--bg-surface);
  border: 1px solid var(--color-border-strong);
  color: var(--color-text-primary);
}

.ef-search__input::placeholder {
  color: var(--color-text-muted);
}

.ef-search__input:hover {
  border-color: var(--color-primary-teal);
  background: var(--bg-surface);
}

.ef-search__input:focus {
  border-color: var(--tech-600);
  box-shadow: 0 0 0 3px rgba(15, 118, 110, 0.16);
  background: var(--bg-surface);
  color: var(--color-text-primary);
}

.ef-header__actions {
  display: flex;
  align-items: center;
  gap: var(--space-2);
  flex-shrink: 0;
}

.ef-header__lang {
  margin-right: var(--space-2);
}

.ef-lang-select {
  width: auto;
  min-width: 140px;
  padding: 4px 32px 4px 10px;
  font-size: var(--fs-xs);
  background: var(--bg-surface);
  border: 1px solid var(--color-border-strong);
  color: var(--color-text-primary);
}

.ef-lang-select:focus {
  border-color: var(--color-accent-on-dark);
  box-shadow: 0 0 0 3px rgba(224, 138, 75, 0.28);
}

.ef-header__logout {
  width: 40px;
  height: 40px;
  color: var(--color-text-secondary);
  border-color: transparent;
}

.ef-header__logout:hover:not(:disabled) {
  background: var(--color-surface-muted);
  color: var(--color-text-primary);
}

.ef-header__noti {
  position: relative;
  width: 40px;
  height: 40px;
  color: var(--color-text-secondary);
}

.ef-header__noti:hover {
  background: var(--color-surface-muted);
  color: var(--color-text-primary);
}

.ef-header__badge {
  position: absolute;
  top: 4px;
  right: 4px;
  min-width: 16px;
  height: 16px;
  padding: 0 4px;
  border-radius: var(--radius-full);
  background: var(--color-risk-high);
  color: #fff;
  font-size: var(--fs-xs);
  font-weight: 700;
  line-height: 16px;
  text-align: center;
}

.ef-header__user {
  margin-left: var(--space-2);
}

.ef-user-chip {
  display: flex;
  align-items: center;
  gap: var(--space-2);
  padding: var(--space-1) var(--space-2) var(--space-1) var(--space-1);
  border-radius: var(--radius-full);
  text-decoration: none;
  color: var(--color-text-primary);
  background: var(--color-surface-muted);
  transition: background var(--transition-fast);
}

.ef-user-chip:hover {
  background: var(--color-border);
  color: var(--color-text-primary);
}

.ef-user-chip__info {
  display: flex;
  flex-direction: column;
  line-height: 1.2;
}

.ef-user-chip__name {
  font-size: var(--fs-sm);
  font-weight: 600;
  color: var(--color-text-primary);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  max-width: 18ch;
}

.ef-user-chip__role {
  font-size: var(--fs-xs);
  font-weight: 500;
  color: var(--color-text-muted);
  text-transform: uppercase;
  letter-spacing: 0.02em;
}

.ef-header__user-mobile {
  flex-shrink: 0;
}

.ef-avatar-btn {
  width: 40px;
  height: 40px;
  padding: 0;
}

.ef-avatar {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 36px;
  height: 36px;
  border-radius: var(--radius-full);
  background: var(--color-primary-teal);
  color: var(--color-text-inverse);
  font-size: var(--fs-sm);
  font-weight: 700;
  line-height: 1;
}

.ef-avatar--sm {
  width: 32px;
  height: 32px;
  font-size: var(--fs-xs);
}

/* Focus visible */
.ef-header__hamburger:focus-visible,
.ef-lang-select:focus-visible,
.ef-header__noti:focus-visible,
.ef-user-chip:focus-visible,
.ef-avatar-btn:focus-visible,
.ef-search__input:focus-visible {
  outline: var(--focus-ring);
  outline-offset: var(--focus-ring-offset);
}

/* Reduced motion */
@media (prefers-reduced-motion: reduce) {
  .ef-brand,
  .ef-search__input,
  .ef-user-chip,
  .ef-header__noti,
  .ef-lang-select {
    transition-duration: 0.01ms !important;
  }
}
</style>
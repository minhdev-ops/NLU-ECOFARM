<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { BButton } from 'bootstrap-vue-next'
import ConfirmModal from '@/components/common/ConfirmModal.vue'
import { useUserStore } from '@/stores'
import { useLogoutMutation } from '@/composables/useAuth'

interface NavItem {
  name: string
  label: string
  /** Một câu nói rõ màn hình này để làm gì — dùng cho title/aria-label. */
  description: string
  icon: string
  roles?: string[]
  section: 'main' | 'catalog' | 'quality' | 'admin'
  badge?: number | string
}

const props = defineProps<{
  modelValue: boolean
}>()

const emit = defineEmits<{
  'update:modelValue': [value: boolean]
  close: []
}>()

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()

const { mutate: logout, isPending: isLoggingOut } = useLogoutMutation()

/** Đăng xuất là thao tác rời phiên: phải hỏi lại trước khi làm. */
const showLogoutConfirm = ref(false)
const handleLogout = () => {
  showLogoutConfirm.value = false
  logout()
}

const ROLE_LABELS: Record<string, string> = {
  ADMIN: 'Quản trị viên',
  ENGINEER: 'Kỹ sư nông nghiệp',
  QUALITY_CONTROL: 'Kiểm định chất lượng',
  PACKER: 'Đóng gói',
  FARMER: 'Nông dân',
  USER: 'Người dùng',
}
const ROLE_PRIORITY = ['ADMIN', 'ENGINEER', 'QUALITY_CONTROL', 'PACKER', 'FARMER', 'USER']

const displayName = computed(
  () => userStore.user?.fullName || userStore.user?.email || 'Người dùng',
)

const roleSummary = computed(() => {
  const primary = ROLE_PRIORITY.find((role) => userRoles.value.includes(role))
  return primary ? ROLE_LABELS[primary] : 'Người dùng'
})

const initials = computed(() =>
  displayName.value
    .split(' ')
    .filter(Boolean)
    .slice(-2)
    .map((part) => part.charAt(0).toUpperCase())
    .join(''),
)

const userRoles = computed(() => userStore.user?.role ?? [])

const NAV_ITEMS: NavItem[] = [
  { name: 'dashboard', label: 'Tổng quan nông trại', description: 'Số liệu danh mục và chứng nhận sắp hết hạn', icon: 'gauge', roles: ['ADMIN', 'ENGINEER'], section: 'main' },
  { name: 'batches', label: 'Quản lý lô dưa', description: 'Xem toàn bộ lô, tiến trình canh tác và trạng thái', icon: 'seedling', roles: ['ENGINEER', 'ADMIN', 'FARMER', 'USER'], section: 'main' },

  { name: 'greenhouses', label: 'Quản lý nhà màng', description: 'Sổ nhà màng: mã, toạ độ, diện tích', icon: 'warehouse', roles: ['ADMIN', 'ENGINEER', 'FARMER', 'USER'], section: 'catalog' },
  { name: 'varieties', label: 'Quản lý giống dưa', description: 'Thời gian sinh trưởng, ngưỡng Brix, cách ly thuốc', icon: 'leaf', roles: ['ADMIN', 'ENGINEER', 'FARMER', 'USER'], section: 'catalog' },
  { name: 'certificates', label: 'Chứng nhận VietGAP', description: 'Hiệu lực chứng nhận và cảnh báo gia hạn', icon: 'certificate', roles: ['ADMIN', 'ENGINEER', 'FARMER', 'USER'], section: 'catalog' },

  { name: 'qc-harvest', label: 'Kiểm định & thu hoạch', description: 'Đo mẫu quả, đối chiếu VietGAP, chốt thu hoạch', icon: 'clipboard-check', roles: ['ENGINEER', 'ADMIN', 'QUALITY_CONTROL'], section: 'quality' },
  { name: 'event-review', label: 'Duyệt nhật ký canh tác', description: 'Xác nhận hoặc từ chối sự kiện trước khi neo chuỗi', icon: 'list-check', roles: ['ENGINEER', 'ADMIN'], section: 'quality' },
  { name: 'exported-batches', label: 'Lô đã xuất kho', description: 'Tem QR và blockchain của lô đã đưa ra thị trường', icon: 'boxes-stacked', roles: ['ADMIN', 'ENGINEER', 'PACKER', 'QUALITY_CONTROL'], section: 'quality' },
  { name: 'shipments', label: 'Phiếu xuất kho', description: 'Lập phiếu, xuất kho, xác nhận hàng đến nơi', icon: 'truck', roles: ['ADMIN', 'ENGINEER', 'PACKER', 'QUALITY_CONTROL'], section: 'quality' },
  { name: 'batch-activation', label: 'Kích hoạt & in tem QR', description: 'Chốt dữ liệu lô, neo Merkle, phát hành tem QR', icon: 'qrcode', roles: ['PACKER', 'ENGINEER', 'ADMIN', 'USER'], section: 'quality' },

  { name: 'users', label: 'Quản lý người dùng', description: 'Tạo tài khoản, gán vai trò, khoá và cấp lại mật khẩu', icon: 'users', roles: ['ADMIN'], section: 'admin' },
  { name: 'audit-logs', label: 'Nhật ký hệ thống', description: 'Ai đã làm gì, trên bản ghi nào, lúc nào', icon: 'file-lines', roles: ['ADMIN'], section: 'admin' },
  { name: 'blockchain-admin', label: 'Sổ cái Blockchain', description: 'Theo dõi Besu & Polygon, gom Merkle và đối soát dữ liệu', icon: 'shield-halved', roles: ['ADMIN', 'ENGINEER'], section: 'admin' },
]

const canAccess = (roles?: string[]) =>
  !roles?.length || userRoles.value.some((r) => roles.includes(r))

const visibleItems = computed(() => NAV_ITEMS.filter((item) => canAccess(item.roles)))

const sections = computed(() => [
  // Nhóm chỉ được phân cách bằng một đường kẻ mảnh, không dùng tiêu đề nhóm:
  // mỗi nhãn mục đã tự nói rõ nó là gì (Danh mục … / Duyệt … / Phiếu …).
  { key: 'main', divider: false, items: visibleItems.value.filter((i) => i.section === 'main') },
  { key: 'catalog', divider: true, items: visibleItems.value.filter((i) => i.section === 'catalog') },
  { key: 'quality', divider: true, items: visibleItems.value.filter((i) => i.section === 'quality') },
  { key: 'admin', divider: true, items: visibleItems.value.filter((i) => i.section === 'admin') },
].filter((s) => s.items.length > 0))

const isActive = (name: string) => {
  if (route.name === name) return true
  if (name === 'batches' && (route.name === 'batch-detail' || route.name === 'batch-log')) return true
  if (name === 'batch-activation' && route.name === 'batch-activation-detail') return true
  if (name === 'qc-harvest' && route.name === 'batch-qc') return true
  return false
}

const closeSidebar = () => {
  emit('update:modelValue', false)
  emit('close')
}

const navigate = (name: string) => {
  router.push({ name })
  closeSidebar()
}
</script>

<template>
  <div class="ef-sidebar-wrapper">
    <!-- Backdrop (mobile) -->
    <div
      v-if="modelValue"
      class="ef-sidebar-backdrop"
      aria-hidden="true"
      @click="closeSidebar"
    />

    <!-- Sidebar -->
    <aside
      id="app-sidebar"
      class="ef-sidebar"
      :class="{ 'is-open': modelValue }"
      aria-label="Điều hướng chính"
      role="navigation"
    >
      <!-- Header -->
      <div class="ef-sidebar__header">
        <RouterLink :to="{ name: 'dashboard' }" class="ef-brand" @click="closeSidebar">
          <span class="ef-brand__mark" aria-hidden="true">
            <img src="@/assets/logo.svg" alt="" width="32" height="28" />
          </span>
          <div class="ef-brand__text">
            <span class="ef-brand__title">EcoFarm</span>
            <span class="ef-brand__subtitle">Truy xuất nguồn gốc</span>
          </div>
        </RouterLink>

        <button
          type="button"
          class="ef-sidebar__close btn btn-icon btn-ghost d-xl-none"
          aria-label="Đóng menu"
          @click="closeSidebar"
        >
          <FontAwesomeIcon icon="xmark" aria-hidden="true" />
        </button>
      </div>

      <!-- Navigation -->
      <nav class="ef-sidebar__nav" aria-label="Chức năng">
        <div v-for="section in sections" :key="section.key" class="ef-sidebar__section">
          <div v-if="section.divider" class="ef-sidebar__divider" role="separator" aria-hidden="true" />
          <ul class="ef-sidebar__list" role="list">
            <li v-for="item in section.items" :key="item.name" class="ef-sidebar__item">
              <RouterLink
                :to="{ name: item.name }"
                class="ef-sidebar__link"
                :class="{ 'is-active': isActive(item.name) }"
                :title="item.description"
                :aria-label="`${item.label} — ${item.description}`"
                :aria-current="isActive(item.name) ? 'page' : undefined"
                @click="navigate(item.name)"
              >
                <span
                  class="ef-sidebar__icon"
                  :class="item.section === 'quality' ? 'is-tech' : 'is-agri'"
                  aria-hidden="true"
                >
                  <FontAwesomeIcon :icon="item.icon" fixed-width />
                </span>
                <span class="ef-sidebar__label">{{ item.label }}</span>
                <span v-if="item.badge !== undefined" class="ef-sidebar__badge" :aria-label="`${item.badge} mục mới`">
                  {{ item.badge }}
                </span>
              </RouterLink>
            </li>
          </ul>
        </div>
      </nav>

      <!-- Footer: thông tin người dùng nằm ở đây (đáy sidebar) thay vì trên topbar —
           topbar chỉ còn việc điều hướng, đáy sidebar là chỗ tự nhiên cho "tôi là ai". -->
      <div class="ef-sidebar__footer">
        <div class="ef-user-chip ef-user-chip--sidebar">
          <span class="ef-avatar" aria-hidden="true">{{ initials }}</span>
          <div class="ef-user-chip__info">
            <span class="ef-user-chip__name">{{ displayName }}</span>
            <span class="ef-user-chip__role">{{ roleSummary }}</span>
          </div>
          <BButton
            class="ef-sidebar__logout"
            variant="link"
            size="sm"
            :disabled="isLoggingOut"
            aria-label="Đăng xuất"
            title="Đăng xuất"
            @click="showLogoutConfirm = true"
          >
            <FontAwesomeIcon icon="right-from-bracket" aria-hidden="true" />
          </BButton>
        </div>

        <div class="ef-sidebar__version">
          <span>EcoFarm 2.0.0</span>
        </div>
      </div>
    </aside>

    <Teleport to="body">
      <!-- Teleport ra ngoài .ef-sidebar-wrapper: wrapper có pointer-events: none nên
           hộp thoại đặt bên trong sẽ không bấm được (chỉ nhìn thấy). -->
      <ConfirmModal
        v-model="showLogoutConfirm"
        title="Đăng xuất?"
        message="Phiên làm việc hiện tại sẽ kết thúc và bạn cần đăng nhập lại để tiếp tục."
        confirm-text="Đăng xuất"
        cancel-text="Ở lại"
        variant="danger"
        :loading="isLoggingOut"
        @confirm="handleLogout"
        @cancel="showLogoutConfirm = false"
      />
    </Teleport>
  </div>
</template>

<style scoped>
.ef-sidebar-wrapper {
  position: fixed;
  top: 0;
  left: 0;
  bottom: 0;
  z-index: var(--z-drawer);
  display: flex;
  pointer-events: none;
}

.ef-sidebar-backdrop {
  position: fixed;
  inset: 0;
  z-index: var(--z-backdrop);
  background: rgba(15, 23, 42, 0.6);
  backdrop-filter: blur(3px);
  opacity: 0;
  visibility: hidden;
  transition: opacity var(--transition-base), visibility var(--transition-base);
  pointer-events: auto;
}

.ef-sidebar-wrapper:has(.is-open) .ef-sidebar-backdrop {
  opacity: 1;
  visibility: visible;
}

.ef-sidebar {
  position: relative;
  z-index: 1;
  pointer-events: auto;
  width: var(--sidebar-width);
  height: 100vh;
  height: 100dvh;
  background: var(--bg-sidebar);
  border-right: 1px solid #0A1710;
  display: flex;
  flex-direction: column;
  pointer-events: auto;
  transform: translateX(-100%);
  transition: transform var(--transition-base) cubic-bezier(0.4, 0, 0.2, 1);
}

@media (min-width: 1200px) {
  .ef-sidebar {
    position: sticky;
    top: 0;
    transform: none;
    z-index: var(--z-base);
    flex-shrink: 0;
  }

  .ef-sidebar-wrapper {
    position: static;
    height: auto;
  }
}

.ef-sidebar.is-open {
  transform: translateX(0);
}

.ef-sidebar__header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-3);
  padding: var(--space-4);
  border-bottom: 1px solid var(--border-on-dark);
  flex-shrink: 0;
}

.ef-brand {
  display: flex;
  align-items: center;
  gap: var(--space-3);
  text-decoration: none;
  color: var(--text-on-dark-strong);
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
  color: var(--text-on-dark-strong);
}

.ef-brand__subtitle {
  font-size: var(--fs-xs);
  font-weight: 600;
  color: var(--text-on-dark-muted);
  letter-spacing: 0.02em;
  text-transform: uppercase;
}

.ef-sidebar__close {
  flex-shrink: 0;
  width: 40px;
  height: 40px;
  color: var(--text-on-dark);
  border-color: var(--border-on-dark);
}

.ef-sidebar__close:hover {
  background: rgba(255, 255, 255, 0.08);
  border-color: rgba(255, 255, 255, 0.24);
  color: var(--text-on-dark-strong);
}

.ef-sidebar__nav {
  flex: 1 1 auto;
  overflow-y: auto;
  padding: var(--space-3) var(--space-2);
}

.ef-sidebar__section {
  margin-bottom: var(--space-4);
}

.ef-sidebar__section:last-child {
  margin-bottom: 0;
}

/* Phân nhóm bằng đường kẻ thay cho tiêu đề nhóm: bớt một tầng chữ phải đọc
   mà vẫn giữ được nhịp tách nhóm. */
.ef-sidebar__divider {
  height: 1px;
  margin: 0 var(--space-2) var(--space-3);
  background: var(--border-on-dark);
}

.ef-sidebar__list {
  list-style: none;
  margin: 0;
  padding: 0;
}

.ef-sidebar__item {
  margin-bottom: var(--space-1);
}

.ef-sidebar__link {
  position: relative;
  display: flex;
  align-items: center;
  gap: var(--space-3);
  padding: var(--space-2) var(--space-3);
  border-radius: var(--radius-md);
  text-decoration: none;
  color: var(--text-on-dark);
  font-size: var(--fs-sm);
  font-weight: 500;
  transition: background var(--transition-fast), color var(--transition-fast);
}

.ef-sidebar__link:hover {
  background: rgba(255, 255, 255, 0.07);
  color: var(--text-on-dark-strong);
}

/* Điểm nhấn DUY NHẤT của khung điều hướng: mục đang chọn là nơi màu được phép
   "to tiếng", mọi mục khác giữ trung tính → mắt luôn biết mình đang ở đâu. */
.ef-sidebar__link.is-active {
  background: var(--color-primary-teal);
  color: #FFFFFF;
  font-weight: 600;
  box-shadow: inset 0 0 0 1px rgba(255, 255, 255, 0.14);
}

.ef-sidebar__link.is-active::before {
  content: '';
  position: absolute;
  left: 0;
  top: 50%;
  transform: translateY(-50%);
  width: 3px;
  height: calc(100% - 8px);
  min-height: 24px;
  border-radius: 0 3px 3px 0;
  background: var(--accent-bright);
}

.ef-sidebar__link.is-active .ef-sidebar__icon {
  background: rgba(21, 128, 61, 0.12);
}

/* Icon chip tô nhạt theo tầng nghiệp vụ: canh tác (xanh lá) / công nghệ (teal).
   Học từ nhịp thị giác của trang tham chiếu: mỗi mục có một "ô icon" riêng. */
.ef-sidebar__icon.is-agri {
  background: var(--accent-on-dark-soft);
  color: var(--accent-bright);
}

.ef-sidebar__icon.is-tech {
  background: var(--tech-on-dark-soft);
  color: var(--tech-on-dark);
}

.ef-sidebar__icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 36px;
  height: 36px;
  border-radius: var(--radius-md);
  background: rgba(255, 255, 255, 0.07);
  color: var(--text-on-dark);
  font-size: var(--fs-base);
  flex-shrink: 0;
  transition: background var(--transition-fast), color var(--transition-fast);
}

.ef-sidebar__link.is-active .ef-sidebar__icon {
  background: rgba(255, 255, 255, 0.20);
  color: #FFFFFF;
}

.ef-sidebar__label {
  flex: 1 1 auto;
  min-width: 0;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

/* Badge đếm việc chờ: cố tình GIỮ NHỎ TIẾNG (nền mờ, chữ xanh nhạt) để mục
   đang chọn vẫn là điểm nhấn duy nhất của sidebar. */
.ef-sidebar__badge {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 20px;
  height: 20px;
  padding: 0 6px;
  border-radius: var(--radius-full);
  background: rgba(255, 255, 255, 0.12);
  color: #DCFCE7;
  box-shadow: inset 0 0 0 1px rgba(74, 222, 128, 0.35);
  font-size: var(--fs-2xs);
  font-weight: 700;
  line-height: 1;
  flex-shrink: 0;
}

.ef-sidebar__link.is-active .ef-sidebar__badge {
  background: #FFFFFF;
  color: var(--color-primary-teal-hover);
}

.ef-sidebar__footer {
  padding: var(--space-4) var(--space-4) var(--space-5);
  border-top: 1px solid var(--border-on-dark);
  flex-shrink: 0;
}

.ef-user-chip--sidebar {
  display: flex;
  align-items: center;
  gap: var(--space-2);
  width: 100%;
  margin-bottom: var(--space-3);
  padding: var(--space-2);
  border-radius: var(--radius-md);
  background: rgba(255, 255, 255, 0.06);
  border: 1px solid var(--border-on-dark);
}

.ef-user-chip--sidebar .ef-avatar {
  flex-shrink: 0;
  width: 34px;
  height: 34px;
  border-radius: var(--radius-full);
  display: inline-flex;
  align-items: center;
  justify-content: center;
  background: var(--accent-bright);
  color: #0E1F17;
  font-size: var(--fs-xs);
  font-weight: 700;
}

.ef-user-chip--sidebar .ef-user-chip__info {
  display: flex;
  flex-direction: column;
  min-width: 0;
  line-height: 1.25;
}

.ef-user-chip--sidebar .ef-user-chip__name {
  font-size: var(--fs-sm);
  font-weight: 600;
  color: var(--text-on-dark-strong);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.ef-user-chip--sidebar .ef-user-chip__role {
  font-size: var(--fs-2xs);
  font-weight: 600;
  letter-spacing: 0.02em;
  text-transform: uppercase;
  color: var(--text-on-dark-muted);
  /* "KIỂM ĐỊNH CHẤT LƯỢNG" dài hơn 200px bề ngang còn lại của chip: cho xuống
     dòng thay vì cắt cụt thành "KIỂM ĐỊNH CHẤT LƯỢ…". */
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  line-height: 1.3;
}

.ef-sidebar__logout {
  flex-shrink: 0;
  width: 32px;
  height: 32px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  margin-left: auto;
  padding: 0;
  border-radius: var(--radius-md);
  color: var(--text-on-dark);
  text-decoration: none;
  transition: background var(--transition-fast), color var(--transition-fast);
}

.ef-sidebar__logout:hover:not(:disabled),
.ef-sidebar__logout:focus-visible {
  /* Đăng xuất là hành động phá huỷ nhẹ: hover chuyển ĐỎ để người dùng nhận ra
     trước khi bấm, thay vì sáng trắng như một nút bình thường. */
  background: var(--color-risk-high-bg);
  color: var(--color-risk-high-hover);
}

.ef-sidebar__version {
  display: flex;
  flex-direction: column;
  gap: var(--space-2);
  font-size: var(--fs-2xs);
  color: var(--text-on-dark-muted);
  text-align: center;
}

.ef-sidebar__link-external {
  display: inline-flex;
  align-items: center;
  gap: var(--space-1);
  color: var(--text-on-dark-muted);
  text-decoration: none;
  transition: color var(--transition-fast);
}

.ef-sidebar__link-external:hover {
  color: var(--text-on-dark-strong);
}

/* Focus visible */
.ef-sidebar__close:focus-visible,
.ef-sidebar__link:focus-visible,
.ef-sidebar__logout:focus-visible,
.ef-sidebar__link-external:focus-visible {
  outline: var(--focus-ring);
  outline-offset: var(--focus-ring-offset);
}

/* Reduced motion */
/* Dưới 1200px sidebar là drawer nổi trên một lớp backdrop phủ toàn màn hình.
   Trước đây backdrop có z-index 40 còn sidebar chỉ 1, nên MỌI cú chạm vào mục
   menu đều rơi vào backdrop: drawer đóng lại mà không chuyển trang — menu điện
   thoại/máy tính bảng không dùng được. Đưa drawer lên trên backdrop. */
@media (max-width: 1199.98px) {
  .ef-sidebar {
    z-index: calc(var(--z-backdrop) + 5);
  }
}

@media (prefers-reduced-motion: reduce) {
  .ef-sidebar,
  .ef-sidebar-backdrop,
  .ef-sidebar__link,
  .ef-sidebar__icon,
  .ef-sidebar__close,
  .ef-sidebar__logout,
  .ef-sidebar__link-external {
    transition-duration: 0.01ms !important;
  }
}

/* Scrollbar styling */
.ef-sidebar__nav::-webkit-scrollbar {
  width: 6px;
}

.ef-sidebar__nav::-webkit-scrollbar-track {
  background: transparent;
}

.ef-sidebar__nav::-webkit-scrollbar-thumb {
  background: rgba(255, 255, 255, 0.18);
  border-radius: 3px;
}

.ef-sidebar__nav::-webkit-scrollbar-thumb:hover {
  background: rgba(255, 255, 255, 0.30);
}
</style>
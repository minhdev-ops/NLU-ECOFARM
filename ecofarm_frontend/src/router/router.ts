import { createRouter, createWebHistory } from 'vue-router'
import { authService } from '@/api/services'
import { useUserStore } from '@/stores'
import type { User } from '@/api/types/auth'
import { clearSessionHint, hasSessionHint, markSession } from '@/utils/session'

declare module 'vue-router' {
  interface RouteMeta {
    requiresAuth?: boolean
    guestOnly?: boolean
    roles?: string[]
    title?: string
    adminArea?: boolean
    farmerArea?: boolean
    breadcrumb?: string[]
  }
}

/** Các role nội bộ được phép truy cập hệ thống quản trị / canh tác */
const STAFF_ROLES = ['ADMIN', 'ENGINEER', 'FARMER', 'PACKER', 'QUALITY_CONTROL']
const FARMER_HOME = 'farmer-home'
const PUBLIC_HOME = 'customer-trace'

export const isPublicUserOnly = (user: User) =>
  !user.role.some((role) => STAFF_ROLES.includes(role))

const isFarmerOnly = (user: User) =>
  user.role.includes('FARMER') && !user.role.includes('ENGINEER') && !user.role.includes('ADMIN')

export const homeFor = (user: User) => {
  if (isPublicUserOnly(user)) return PUBLIC_HOME
  if (isFarmerOnly(user)) return FARMER_HOME
  if (user.role.includes('ADMIN') || user.role.includes('ENGINEER')) return 'dashboard'
  if (user.role.includes('PACKER')) return 'batch-activation'
  if (user.role.includes('QUALITY_CONTROL')) return 'qc-harvest'
  return PUBLIC_HOME
}

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes: [
    {
      path: '/login',
      name: 'login',
      component: () => import('@/views/auth/LoginView.vue'),
      meta: { guestOnly: true, title: 'Đăng nhập' },
    },
    {
      path: '/activation/success',
      name: 'activation-success',
      component: () => import('@/views/auth/ActivationSuccess.vue'),
      meta: { title: 'Kích hoạt thành công' },
    },
    {
      path: '/activation/failure',
      name: 'activation-failure',
      component: () => import('@/views/auth/ActivationFailure.vue'),
      meta: { title: 'Kích hoạt thất bại' },
    },
    {
      path: '/forgot-password',
      name: 'forgot-password',
      component: () => import('@/views/auth/ForgotPasswordView.vue'),
      meta: { guestOnly: true, title: 'Quên mật khẩu' },
    },
    {
      path: '/reset-password',
      name: 'reset-password',
      component: () => import('@/views/auth/ResetPasswordView.vue'),
      meta: { guestOnly: true, title: 'Đặt lại mật khẩu' },
    },
    {
      path: '/trace/:code?',
      name: 'customer-trace',
      component: () => import('@/views/trace/CustomerTraceView.vue'),
      meta: { title: 'Truy xuất nguồn gốc', breadcrumb: ['Truy xuất nguồn gốc'] },
    },
    {
      path: '/t/:code',
      name: 'customer-trace-short',
      component: () => import('@/views/trace/CustomerTraceView.vue'),
      meta: { title: 'Truy xuất nguồn gốc', breadcrumb: ['Truy xuất nguồn gốc'] },
    },
    {
      path: '/',
      component: () => import('@/layouts/PublicLayout.vue'),
      meta: { guestOnly: true },
      children: [
        {
          // Mặc định vào /login. Người đã đăng nhập sẽ được guard guestOnly
          // chuyển tiếp về đúng trang theo role.
          path: '',
          redirect: (to) => {
          const userStore = useUserStore();
          const user = userStore.user;
          return user ? { name: homeFor(user) } : { name: 'login' };
        },
        },
        {
          path: 'register',
          name: 'register',
          component: () => import('@/views/auth/LoginView.vue'),
          meta: { title: 'Đăng ký' },
        },
      ],
    },
    {
      path: '/',
      component: () => import('@/layouts/DefaultLayout.vue'),
      meta: { requiresAuth: true, adminArea: true },
      children: [
        {
          path: '',
          redirect: { name: 'dashboard' },
        },
        {
          path: 'dashboard',
          name: 'dashboard',
          component: () => import('@/views/DashboardView.vue'),
          meta: { title: 'Tổng quan nông trại', roles: ['ADMIN', 'ENGINEER'], breadcrumb: ['Tổng quan nông trại'] },
        },
        {
          path: 'batch-activation',
          name: 'batch-activation',
          component: () => import('@/views/batch/BatchActivationView.vue'),
          meta: { title: 'Kích hoạt & in tem QR', roles: ['PACKER', 'ENGINEER', 'ADMIN'], breadcrumb: ['Kích hoạt & in tem QR'] },
        },
        {
          path: 'batches/:id/activation',
          name: 'batch-activation-detail',
          component: () => import('@/views/batch/BatchActivationView.vue'),
          meta: { title: 'Kích hoạt & in tem QR', roles: ['PACKER', 'ENGINEER', 'ADMIN'], breadcrumb: ['Kích hoạt & in tem QR'] },
        },
        {
          path: 'qc-harvest',
          name: 'qc-harvest',
          component: () => import('@/views/qc/QcHarvestView.vue'),
          meta: { title: 'Kiểm định & thu hoạch', roles: ['ENGINEER', 'ADMIN', 'QUALITY_CONTROL'], breadcrumb: ['Kiểm định & thu hoạch'] },
        },
        {
          path: 'batches/:id/qc',
          name: 'batch-qc',
          component: () => import('@/views/qc/QcHarvestView.vue'),
          meta: { title: 'Kiểm định & thu hoạch', roles: ['ENGINEER', 'ADMIN', 'QUALITY_CONTROL'], breadcrumb: ['Kiểm định & thu hoạch'] },
        },
        {
          path: 'batches',
          name: 'batches',
          component: () => import('@/views/batches/BatchListView.vue'),
          meta: { title: 'Quản lý lô dưa', roles: ['ENGINEER', 'ADMIN', 'FARMER'], breadcrumb: ['Quản lý lô dưa'] },
        },
        {
          path: 'batches/exported',
          name: 'exported-batches',
          component: () => import('@/views/batches/ExportedBatchView.vue'),
          meta: {
            title: 'Lô đã xuất',
            roles: ['ADMIN', 'ENGINEER', 'PACKER', 'QUALITY_CONTROL'],
            breadcrumb: ['Lô đã xuất kho'],
          },
        },
        {
          path: 'shipments',
          name: 'shipments',
          component: () => import('@/views/shipments/ShipmentListView.vue'),
          meta: {
            title: 'Phiếu xuất kho',
            roles: ['ADMIN', 'ENGINEER', 'PACKER', 'QUALITY_CONTROL'],
            breadcrumb: ['Phiếu xuất kho'],
          },
        },
        {
          path: 'batches/:id',
          name: 'batch-detail',
          component: () => import('@/views/batches/BatchDetailView.vue'),
          meta: { title: 'Chi tiết lô', roles: ['ENGINEER', 'ADMIN', 'FARMER', 'USER', 'QUALITY_CONTROL'], breadcrumb: ['Quản lý lô dưa', 'Chi tiết lô'] },
        },
        {
          // Danh sách mã QR đã tạo của một lô — nơi tạo thêm tem khi phát sinh.
          path: 'batches/:id/qr-codes',
          name: 'batch-qr-codes',
          component: () => import('@/views/batches/BatchQrCodesView.vue'),
          meta: {
            title: 'Mã QR của lô',
            roles: ['PACKER', 'ENGINEER', 'ADMIN', 'QUALITY_CONTROL'],
            breadcrumb: ['Lô đã xuất kho', 'Mã QR'],
          },
        },
        {
          path: 'events/review',
          name: 'event-review',
          component: () => import('@/views/events/EventReviewView.vue'),
          meta: { title: 'Duyệt nhật ký canh tác', roles: ['ENGINEER', 'ADMIN'], breadcrumb: ['Duyệt nhật ký canh tác'] },
        },
        {
          path: 'farms',
          name: 'farms',
          component: () => import('@/views/PlaceholderView.vue'),
          meta: { title: 'Trang trại', roles: ['ADMIN', 'ENGINEER'], breadcrumb: ['Trang trại'] },
        },
        {
          path: 'greenhouses',
          name: 'greenhouses',
          component: () => import('@/views/catalog/GreenhouseView.vue'),
          meta: { title: 'Quản lý nhà màng', roles: ['ADMIN', 'ENGINEER', 'FARMER'], breadcrumb: ['Quản lý nhà màng'] },
        },
        {
          path: 'varieties',
          name: 'varieties',
          component: () => import('@/views/catalog/VarietyView.vue'),
          meta: { title: 'Quản lý giống dưa', roles: ['ADMIN', 'ENGINEER', 'FARMER'], breadcrumb: ['Quản lý giống dưa'] },
        },
        {
          path: 'certificates',
          name: 'certificates',
          component: () => import('@/views/catalog/CertificateView.vue'),
          meta: { title: 'Chứng nhận VietGAP', roles: ['ADMIN', 'ENGINEER', 'FARMER'], breadcrumb: ['Chứng nhận VietGAP'] },
        },
        {
          path: 'users',
          name: 'users',
          component: () => import('@/views/admin/UserListView.vue'),
          meta: { title: 'Quản lý người dùng', roles: ['ADMIN'], breadcrumb: ['Quản trị', 'Người dùng'] },
        },
        {
          path: 'audit-logs',
          name: 'audit-logs',
          component: () => import('@/views/admin/AuditLogView.vue'),
          meta: { title: 'Nhật ký hệ thống', roles: ['ADMIN'], breadcrumb: ['Quản trị', 'Nhật ký hệ thống'] },
        },
        {
          path: 'blockchain',
          name: 'blockchain-admin',
          component: () => import('@/views/admin/BlockchainAdminView.vue'),
          meta: { title: 'Quản trị sổ cái Blockchain', roles: ['ADMIN', 'ENGINEER'], breadcrumb: ['Quản trị', 'Sổ cái Blockchain'] },
        },
      ],
    },
    {
      path: '/farmer',
      component: () => import('@/layouts/FarmerLayout.vue'),
      meta: { requiresAuth: true, farmerArea: true },
      children: [
        {
          path: '',
          name: 'farmer-home',
          component: () => import('@/views/farmer/FarmerDashboardView.vue'),
          meta: { title: 'Lô của tôi', breadcrumb: ['Lô của tôi'] },
        },
        {
          path: 'batches/:id',
          name: 'farmer-batch-detail',
          component: () => import('@/views/farmer/FarmerBatchDetailView.vue'),
          meta: { title: 'Chi tiết lô', breadcrumb: ['Lô của tôi', 'Chi tiết lô'] },
        },
      ],
    },
    {
      path: '/batches/:id/log',
      component: () => import('@/layouts/LogLayout.vue'),
      meta: { requiresAuth: true, roles: ['ADMIN', 'ENGINEER', 'FARMER'] },
      children: [
        {
          path: '',
          name: 'batch-log',
          component: () => import('@/views/batches/BatchLogView.vue'),
          meta: { title: 'Ghi nhật ký canh tác', breadcrumb: ['Ghi nhật ký canh tác'] },
        },
      ],
    },
    {
      path: '/:pathMatch(.*)*',
      name: 'not-found',
      component: () => import('@/views/NotFoundView.vue'),
    },
  ],
})

const hasRequiredRole = (user: User, roles?: string[]) =>
  !roles?.length || user.role.some((role) => roles.includes(role))

let profileRequest: Promise<User | null> | null = null

/** Lấy hồ sơ người dùng hiện tại (dùng lại session cookie khi tải lại trang) */
const resolveUser = async (force = false): Promise<User | null> => {
  const userStore = useUserStore()
  if (userStore.user) return userStore.user

  // Khách chưa từng đăng nhập: bỏ qua lời gọi /auths/profile để không tạo
  // request 401/400 (console trình duyệt sẽ báo lỗi đỏ) ở các trang guest-only.
  // Các trang cần đăng nhập vẫn luôn kiểm tra để không đá người đang có session ra.
  if (!force && !hasSessionHint()) return null

  profileRequest ??= authService
    .getProfile()
    .then((response) => {
      markSession()
      userStore.setUser(response.data.data)
      return response.data.data
    })
    .catch(() => {
      clearSessionHint()
      userStore.clearUser()
      return null
    })
    .finally(() => {
      profileRequest = null
    })

  return profileRequest
}

router.beforeEach(async (to) => {
  const requiresAuth = to.matched.some((route) => route.meta.requiresAuth)
  const guestOnly = to.matched.some((route) => route.meta.guestOnly)

  if (!requiresAuth && !guestOnly) return true

  const userStore = useUserStore();
  // resolveUser(false) returns null without hitting the API when there is no
  // session hint, so guest-only routes stay request-free for real guests while
  // an existing session still redirects /login to the role home.
  const user = userStore.user ?? (await resolveUser(requiresAuth));


  if (requiresAuth && !user) {
    return { name: 'login', query: { redirect: to.fullPath } }
  }

  if (guestOnly && user) {
    return redirectHome(user)
  }

  if (user && isPublicUserOnly(user) && requiresAuth) {
    return { name: PUBLIC_HOME }
  }

  const inAdminArea = to.matched.some((route) => route.meta.adminArea)
  const inFarmerArea = to.matched.some((route) => route.meta.farmerArea)

  if (user && isFarmerOnly(user) && inAdminArea) {
    return redirectHome(user)
  }

  if (user && !isFarmerOnly(user) && inFarmerArea) {
    return redirectHome(user)
  }

  const requiredRoles = to.matched.flatMap((route) => route.meta.roles ?? [])
  if (user && !hasRequiredRole(user, requiredRoles)) {
    return redirectHome(user)
  }

  return true

  /**
   * Điều hướng về trang chủ của vai trò — nhưng có hai chốt chặn để không bao
   * giờ tạo vòng lặp vô hạn (VUE_ROUTER_R0009):
   *   1. Không trỏ về chính trang đang mở.
   *   2. Không trỏ tới trang mà vai trò này cũng không được vào (ví dụ tài khoản
   *      có vai trò lạ, `homeFor` trả về `batch-activation` trong khi trang đó
   *      lại từ chối vai trò đó → A → B → A mãi mãi).
   * Trong cả hai trường hợp cho đi tiếp; trang sẽ báo "không có quyền" thay vì
   * treo trắng cả ứng dụng.
   */
  function redirectHome(account: User): true | { name: string } {
    const name = homeFor(account)
    if (to.name === name) return true

    const targetRoles = router.resolve({ name }).meta.roles
    if (targetRoles?.length && !hasRequiredRole(account, targetRoles)) return true

    return { name }
  }
})

router.afterEach((to) => {
  document.title = to.meta.title ? `${to.meta.title} | EcoFarm` : 'EcoFarm'
})

export default router

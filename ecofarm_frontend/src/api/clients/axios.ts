import axios from 'axios'
import type { AxiosInstance, InternalAxiosRequestConfig } from 'axios'
import type { ApiResponse } from '@/api/types/common'
import { API_V1 } from '@/api/constants'
import { clearSessionHint, hasSessionHint } from '@/utils/session'
import { useUserStore } from '@/stores'
import router from '@/router/router.ts'

type RetryConfig = InternalAxiosRequestConfig & { _retry?: boolean }

let refreshPromise: Promise<unknown> | null = null

const isAuthUrl = (url?: string) =>
  url?.includes('/auths/login') || url?.includes('/auths/refresh-token')

const redirectToLogin = () => {
  // Phiên đã chết (refresh token thất bại) — bỏ dấu hiệu để lần sau vào /login
  // không gọi /auths/profile nữa.
  clearSessionHint()
  // PHẢI xoá cả hồ sơ trong bộ nhớ. Trước đây chỉ xoá dấu hiệu phiên, nên
  // `userStore.user` vẫn còn: guard thấy "đã đăng nhập" và đá /login về
  // trang chủ, trang chủ gọi API lại 401, lại đá về /login… lặp vô hạn
  // (VUE_ROUTER_R0009: /login ⇄ /batch-activation).
  try {
    useUserStore().clearUser()
  } catch {
    // Pinia chưa được cài (ví dụ lúc chạy unit test) — bỏ qua.
  }
  const currentPath = router.currentRoute.value.fullPath
  router.push({
    name: 'login',
    query: { redirect: currentPath !== '/login' ? currentPath : undefined },
  })
}

/**
 * Backend trả lỗi validate dạng `{ details: { field: "message" }, isSuccess: false }`
 * (không có `message`), nên nếu đưa nguyên object vào `new Error(...)` sẽ hiển thị
 * "[object Object]". Hàm này trích ra chuỗi dễ đọc để hiển thị trên UI.
 *
 * Với lỗi nghiệp vụ (ví dụ kích hoạt lô trả 409) backend gửi kèm `errors[]` liệt kê
 * việc cần làm; chỉ hiển thị `message` chung chung sẽ không giúp người dùng sửa được,
 * nên nối thêm danh sách đó vào sau `message`.
 */
const extractErrorMessage = (data: unknown, fallback: string): string => {
  if (typeof data === 'string' && data.trim()) return data
  if (data && typeof data === 'object') {
    const body = data as Record<string, unknown>
    const detailList = Array.isArray(body.errors)
      ? body.errors.map((item) => String(item)).filter((item) => item.trim())
      : []
    const summary =
      (typeof body.message === 'string' && body.message.trim()) ||
      (typeof body.detail === 'string' && body.detail.trim()) ||
      ''

    if (summary && detailList.length) return `${summary}: ${detailList.join('; ')}`
    if (summary) return summary
    if (detailList.length) return detailList.join('; ')
    if (body.details && typeof body.details === 'object') {
      const parts = Object.entries(body.details as Record<string, unknown>).map(
        ([field, value]) => `${field}: ${String(value)}`,
      )
      if (parts.length) return parts.join('; ')
    }
    if (typeof body.error === 'string' && body.error.trim()) return body.error
  }
  return fallback
}

const applyInterceptors = (instance: AxiosInstance) => {
  instance.interceptors.request.use(
    (config) => {
      return config
    },
    (error) => {
      return Promise.reject(error)
    }
  )

  instance.interceptors.response.use(
    (response) => {
      const data = response.data as ApiResponse

      if (data.isSuccess === false) {
        return Promise.reject(new Error(extractErrorMessage(data, 'Request failed')))
      }

      return response
    },
    async (error) => {
      const config = error.config as RetryConfig | undefined
      const isRefreshable =
        error.response?.status === 401 &&
        config &&
        !config._retry &&
        !isAuthUrl(config.url) &&
        // Sau khi đăng xuất, các request đang bay có thể trả 401. Không được
        // gọi /auths/refresh-token lúc này vì refresh cookie đã bị xóa và
        // backend sẽ ném lỗi 500 thay vì 401.
        hasSessionHint()

      if (isRefreshable) {
        config._retry = true

        try {
          refreshPromise ??= instance
            .post(`${API_V1}/auths/refresh-token`)
            .finally(() => {
              refreshPromise = null
            })
          await refreshPromise
          return instance(config)
        } catch {
          redirectToLogin()
        }
      } else if (error.response?.status === 401 && !isAuthUrl(config?.url)) {
        redirectToLogin()
      }

      let errorBody: unknown = error.response?.data
      if (errorBody instanceof Blob && (!errorBody.type || errorBody.type.includes('json') || errorBody.type.includes('text'))) {
        try {
          const text = await errorBody.text()
          try {
            errorBody = JSON.parse(text)
          } catch {
            errorBody = text
          }
        } catch {
          // Ignore blob read failure and fall back to status message
        }
      }

      const message = extractErrorMessage(
        errorBody,
        error.message || 'An unexpected error occurred',
      )

      return Promise.reject(new Error(message))
    }
  )

  return instance
}

// Mặc định mọi request đi tương đối (`/api/v1/...`) để Vite dev server (proxy /api)
// và nginx ở production đều phục vụ cùng origin — không cần CORS, cookie session
// không bị SameSite chặn. Chỉ khi thật sự phục vụ frontend tách host khỏi backend
// (không có proxy) mới đặt VITE_API_ABSOLUTE=1 và VITE_BACKEND=https://...; khi đó
// backend phải khai báo origin trong `cors.allowed.origins`.
const backendURL = (
  import.meta.env.VITE_API_ABSOLUTE === '1' ? (import.meta.env.VITE_BACKEND ?? '') : ''
).replace(/\/+$/, '');

export const createClient = () =>
  applyInterceptors(
    axios.create({
      baseURL: `${backendURL}`,
      timeout: 30000,
      headers: {
        'Content-Type': 'application/json',
      },
      withCredentials: true,
    })
  )

const instance = createClient()

export default instance

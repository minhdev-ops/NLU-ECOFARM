import { useMutation, useQueryClient } from '@tanstack/vue-query'
import { authService } from '@/api/services'
import { useUserStore } from '@/stores'
import { homeFor, isPublicUserOnly } from '@/router/router'
import { clearSessionHint, markSession } from '@/utils/session'
import { useRoute, useRouter } from 'vue-router'
import type { ChangePasswordRequest, ForgotPasswordRequest, LoginRequest, ProfileResponse, RegisterRequest, ResendActivationRequest } from '@/api/types/auth'

export const useLoginMutation = () => {
  const router = useRouter()
  const route = useRoute()
  const userStore = useUserStore()

  return useMutation<ProfileResponse, Error, LoginRequest>({
    mutationFn: async (data: LoginRequest) => {
      await authService.login(data)
      const profile = await authService.getProfile()
      markSession()
      userStore.setUser(profile.data.data)
      return profile.data.data
    },
    onSuccess: (user) => {
      if (isPublicUserOnly(user)) {
        router.push({ name: homeFor(user) })
        return
      }
      // Chỉ chấp nhận đường dẫn nội bộ — tránh lợi dụng ?redirect để đưa
      // người dùng tới một trang ngoài sau khi đăng nhập.
      const redirect = route.query.redirect
      const safeRedirect =
        typeof redirect === 'string' && redirect.startsWith('/') && !redirect.startsWith('//')
          ? redirect
          : null
      router.push(safeRedirect ?? { name: homeFor(user) })
    },
  })
}

export const useRegisterMutation = () => {
  return useMutation({
    mutationFn: (data: RegisterRequest) => authService.register(data),
    // Không tự điều hướng ở đây: RegisterForm cần hiển thị trạng thái
    // "Đã gửi yêu cầu" trước khi người dùng quay lại trang đăng nhập.
  })
}

export const useResendActivationMutation = () => {
  return useMutation({
    mutationFn: (data: ResendActivationRequest) => authService.resendActivation(data),
  })
}

export const useLogoutMutation = () => {
  const userStore = useUserStore()
  const router = useRouter()
  const queryClient = useQueryClient()

  const doLogout = async () => {
    try {
      await authService.logout()
    } catch (e) {
      // Backend logout failed (cookie already expired, network error, etc.)
      // Continue with local cleanup — UI must not stay "logged in"
      console.warn('[Auth] Logout API failed, clearing local state anyway:', e)
    } finally {
      clearSessionHint()
      userStore.clearUser()
      queryClient.clear()
      await router.push('/login')
    }
  }

  return useMutation({
    mutationFn: doLogout,
  })
}

export const useForgotPasswordMutation = () => {
  return useMutation({
    mutationFn: (data: ForgotPasswordRequest) => authService.forgotPassword(data),
  })
}

export const useChangePasswordMutation = () => {
  const router = useRouter()

  return useMutation({
    mutationFn: (data: ChangePasswordRequest) => authService.changePassword(data),
    onSuccess: () => {
      router.push('/login')
    },
  })
}

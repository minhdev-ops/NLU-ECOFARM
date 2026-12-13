import axios from '@/api/clients/axios'
import type { ApiResponse } from '@/api/types/common'
import type { ChangePasswordRequest, ForgotPasswordRequest, LoginRequest, ProfileResponse, RegisterRequest, ResendActivationRequest } from '@/api/types/auth'
import { API_V1 } from '@/api/constants'

export const authService = {
  login: (data: LoginRequest) =>
    axios.post<ApiResponse<void>>(`${API_V1}/auths/login`, data),

  getProfile: () =>
    axios.get<ApiResponse<ProfileResponse>>(`${API_V1}/auths/profile`),

  register: (data: RegisterRequest) =>
    axios.post<ApiResponse<void>>(`${API_V1}/auths/sign-up`, data),

  resendActivation: (data: ResendActivationRequest) =>
    axios.post<ApiResponse<boolean>>(`${API_V1}/auths/resend-activation`, data),

  logout: () =>
    axios.post<ApiResponse<void>>(`${API_V1}/auths/logout`),

  forgotPassword: (data: ForgotPasswordRequest) =>
    axios.post<ApiResponse<void>>(`${API_V1}/auths/forgot-password`, data),

  changePassword: (data: ChangePasswordRequest) =>
    axios.post<ApiResponse<boolean>>(`${API_V1}/auths/change-password`, data),
}

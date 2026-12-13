<script setup lang="ts">
import { ref } from 'vue'
import BrandHeader from '@/components/common/BrandHeader.vue'
import { useResendActivationMutation } from '@/composables/useAuth'
import { authErrorMessage } from '@/utils/authError'

const email = ref('')
const emailError = ref('')
const emailRegex = /^[^\s@]+@[^\s@]+\.[^\s@]+$/

const { mutate: resendActivation, isPending, isSuccess, isError, error } = useResendActivationMutation()

const submit = () => {
  const trimmed = email.value.trim()
  if (!trimmed) {
    emailError.value = 'Vui lòng nhập email'
    return
  }
  if (!emailRegex.test(trimmed)) {
    emailError.value = 'Email không hợp lệ'
    return
  }
  emailError.value = ''
  resendActivation({ email: trimmed })
}
</script>

<template>
  <main class="ef-gate">
    <div class="ef-gate__card">
      <BrandHeader title="Kích hoạt thất bại" subtitle="Hệ thống truy xuất nguồn gốc dưa lưới" />

      <div class="ef-gate__icon ef-gate__icon--bad">
        <FontAwesomeIcon icon="xmark" aria-hidden="true" />
      </div>

      <p class="ef-help text-center mb-3">
        Kích hoạt tài khoản thất bại. Token không hợp lệ hoặc đã hết hạn sau 15 phút.
      </p>

      <BAlert v-if="isSuccess" :model-value="true" variant="success" class="mb-3 small">
        Nếu tài khoản chưa kích hoạt tồn tại, liên kết mới đã được gửi tới email của bạn.
      </BAlert>
      <BAlert v-else-if="isError" :model-value="true" variant="danger" class="mb-3 small">
        {{ authErrorMessage(error, 'register') }}
      </BAlert>

      <form class="ef-stack mb-3" novalidate @submit.prevent="submit">
        <div>
          <label class="ef-label" for="resend-email">Gửi lại email kích hoạt</label>
          <BFormInput
            id="resend-email"
            v-model="email"
            type="email"
            placeholder="Nhập email đã đăng ký"
            @input="emailError = ''"
          />
          <p v-if="emailError" class="ef-error">{{ emailError }}</p>
        </div>
        <BButton variant="outline-primary" class="w-100" type="submit" :disabled="isPending">
          {{ isPending ? 'Đang gửi...' : 'Gửi lại email kích hoạt' }}
        </BButton>
      </form>

      <BButton to="/login" variant="primary" class="w-100">Về trang đăng nhập</BButton>
      <p class="ef-gate__note">
        Cần hỗ trợ? <a href="#">Liên hệ quản trị viên</a>
      </p>
    </div>
  </main>
</template>

<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import BrandHeader from '@/components/common/BrandHeader.vue'
import { useForgotPasswordMutation } from '@/composables/useAuth'
import { authErrorMessage } from '@/utils/authError'
import type { ForgotPasswordRequest } from '@/api/types/auth'

const form = reactive<ForgotPasswordRequest>({ email: '' })
const errors = reactive({ email: '' })
const sent = ref(false)

const { mutate: forgotPassword, isPending, isError, error, reset } = useForgotPasswordMutation()
const serverError = computed(() =>
  isError.value ? authErrorMessage(error.value, 'forgot-password') : '',
)

const emailRegex = /^[^\s@]+@[^\s@]+\.[^\s@]+$/

const validate = () => {
  errors.email = !form.email
      ? 'Vui lòng nhập email'
      : !emailRegex.test(form.email) ? 'Email không hợp lệ' : ''
  return !errors.email
}

const submit = () => {
  if (!validate()) return
  forgotPassword(form, { onSuccess: () => { sent.value = true } })
}

watch(() => form.email, () => { errors.email = '' })

watch(form, () => {
  if (isError.value) reset()
})
</script>

<template>
  <main class="ef-gate">
    <div class="ef-gate__card">
      <BrandHeader title="Quên mật khẩu" subtitle="Nhập email để nhận liên kết đặt lại mật khẩu" />

      <div v-if="sent" class="text-center mt-4">
        <div class="ef-gate__icon ef-gate__icon--ok">
          <FontAwesomeIcon icon="check" aria-hidden="true" />
        </div>
        <h2 class="ef-gate__title">Đã gửi email</h2>
        <p class="ef-help mb-4">
          Nếu email tồn tại trong hệ thống, liên kết đặt lại mật khẩu đã được gửi tới hộp thư của
          bạn. Liên kết có hiệu lực trong 5 phút.
        </p>
        <BButton to="/login" variant="secondary" class="w-100">Quay lại đăng nhập</BButton>
      </div>

      <template v-else>
        <form class="ef-stack mt-4" novalidate @submit.prevent="submit">
          <p v-if="serverError" class="ef-error ef-server-error text-danger" role="alert">
            <FontAwesomeIcon icon="circle-exclamation" aria-hidden="true" />
            <span>{{ serverError }}</span>
          </p>

          <div>
            <label class="ef-label" for="email">Email</label>
            <BFormInput
              id="email"
              v-model="form.email"
              name="email"
              placeholder="Nhập email"
              type="text"
              required
            />
            <p v-if="errors.email" class="ef-error">{{ errors.email }}</p>
          </div>

          <BButton variant="primary" class="w-100" type="submit" :disabled="isPending">
            {{ isPending ? 'Đang gửi...' : 'Gửi liên kết' }}
          </BButton>
        </form>

        <p class="ef-gate__note">
          <RouterLink to="/login">Quay lại đăng nhập</RouterLink>
        </p>
      </template>
    </div>
  </main>
</template>

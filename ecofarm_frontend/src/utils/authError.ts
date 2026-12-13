/**
 * Backend có thể trả về chuỗi lỗi kỹ thuật (JDBC, stack trace, 500...) khi hạ
 * tầng sự cố. Không được đưa nguyên những chuỗi đó lên UI — vừa khó hiểu với
 * người vận hành nông trại, vừa lộ chi tiết hệ thống.
 *
 * Hàm này chỉ trả về các thông báo tiếng Việt, kèm hướng dẫn hành động tiếp
 * theo. Giữ nguyên thông báo validate ngắn gọn do backend gửi về nếu nó an toàn.
 */

export type AuthErrorContext = 'login' | 'register' | 'forgot-password' | 'change-password'

const TECHNICAL =
  /jdbc|datasource|resourceexception|unable to acquire|ecofarmds|hibernate|jboss|wildfly|\bexception\b|internal server error|\b500\b|connection refused|sql grammar|nullpointer|stack\s*trace/i

const NETWORK = /network error|failed to fetch|load failed|timeout|timed out|econnrefused|offline/i

const CREDENTIALS =
  /\b401\b|unauthori[sz]ed|invalid credentials|bad credentials|incorrect.{0,20}(email|password)|sai.{0,20}(email|mật khẩu)|mật khẩu không đúng|tài khoản không tồn tại/i

const INACTIVE_ACCOUNT = /must be activated|require_active_user|chưa được kích hoạt/i

const DUPLICATE = /duplicate|already exists|already registered|đã tồn tại|đã được đăng ký|\b409\b/i

const FALLBACKS: Record<AuthErrorContext, string> = {
  login: 'Email hoặc mật khẩu chưa đúng. Vui lòng kiểm tra lại.',
  register: 'Không thể gửi yêu cầu lúc này. Vui lòng thử lại sau ít phút.',
  'forgot-password': 'Không thể gửi email lúc này. Vui lòng thử lại sau ít phút.',
  'change-password': 'Không thể đổi mật khẩu lúc này. Vui lòng thử lại sau ít phút.',
}

const SERVICE_DOWN =
  'Hệ thống đang bảo trì hoặc không kết nối được cơ sở dữ liệu. Vui lòng thử lại sau ít phút; nếu vẫn lỗi, liên hệ quản trị viên.'

const NETWORK_DOWN =
  'Không kết nối được máy chủ. Kiểm tra mạng rồi thử lại; nếu vẫn lỗi, liên hệ quản trị viên.'

const rawMessage = (error: unknown): string => {
  if (error instanceof Error) return error.message?.trim() ?? ''
  if (typeof error === 'string') return error.trim()
  return ''
}

export const authErrorMessage = (error: unknown, context: AuthErrorContext): string => {
  const message = rawMessage(error)
  if (!message || message === '[object Object]') return FALLBACKS[context]

  if (NETWORK.test(message)) return NETWORK_DOWN
  if (TECHNICAL.test(message)) return SERVICE_DOWN
  if (INACTIVE_ACCOUNT.test(message)) {
    return 'Tài khoản chưa được kích hoạt. Vui lòng kiểm tra email hoặc gửi lại liên kết kích hoạt.'
  }
  if (CREDENTIALS.test(message)) {
    return context === 'login'
      ? FALLBACKS.login
      : 'Yêu cầu không được chấp nhận. Vui lòng kiểm tra thông tin và thử lại.'
  }
  if (DUPLICATE.test(message)) {
    return 'Email này đã được đăng ký hoặc tồn tại trong hệ thống. Vui lòng dùng email khác.'
  }

  // Thông báo validate của backend thường ngắn, tiếng Việt và không chứa mã
  // kỹ thuật — có thể hiển thị nguyên cho người dùng.
  const looksSafe = message.length <= 140 && !/[\r\n]/.test(message) && !/\b\w+\.[\w.]+\b/.test(message)
  if (looksSafe && context !== 'login') return message

  return FALLBACKS[context]
}

import axios from 'axios'
import { showToast } from 'vant'
import { clientTag } from '@/utils/client'

/**
 * 统一请求层：拆 {code,message,data}，token 注入，401 跳登录。
 * baseURL 走 /api，由 dev proxy 或 nginx 反代到后端 /v1（后端本身不带 /api 前缀）。
 * 打包 APK 时把 VITE_API_BASE 设为 https://你的域名，即可直连后端。
 */
const request = axios.create({
  baseURL: import.meta.env.VITE_API_BASE || '/api',
  timeout: 20000
})

const TOKEN_KEY = 'tl_token'
const USER_KEY = 'tl_user'
const SCHOOL_KEY = 'tl_school_id'

// 这些列表接口统一按「当前浏览的学校」过滤；详情页/写入接口不受影响
const SCHOOL_SCOPED = ['/v1/listings', '/v1/courses', '/v1/textbooks', '/v1/recommend']

request.interceptors.request.use((config) => {
  const token = localStorage.getItem(TOKEN_KEY)
  if (token) config.headers.Authorization = `Bearer ${token}`
  // 后端按「PC 出二维码 / 移动端跳转收银台」分流支付，统一带客户端类型头
  config.headers['X-Cloud-Client'] = clientTag()
  const method = (config.method || 'get').toLowerCase()
  const path = (config.url || '').split('?')[0]
  if (method === 'get' && SCHOOL_SCOPED.includes(path)) {
    const schoolId = Number(localStorage.getItem(SCHOOL_KEY)) || 0
    if (schoolId) {
      config.params = { ...(config.params || {}) }
      if (config.params.schoolId == null) config.params.schoolId = schoolId
    }
  }
  return config
})

request.interceptors.response.use(
  (res) => {
    const body = res.data
    if (body && typeof body === 'object' && 'code' in body) {
      if (body.code === 0) return body.data
      const error = new Error(body.message || '请求失败')
      error.code = body.code
      if (body.code === 40100) {
        localStorage.removeItem(TOKEN_KEY)
        localStorage.removeItem(USER_KEY)
        location.hash = '#/login'
      }
      showToast(body.message || '请求失败')
      return Promise.reject(error)
    }
    return body
  },
  (err) => {
    const status = err?.response?.status
    if (status === 401 || status === 403) {
      localStorage.removeItem(TOKEN_KEY)
      localStorage.removeItem(USER_KEY)
      location.hash = '#/login'
    }
    const msg =
      err?.response?.data?.message ||
      (status === 413 ? '文件太大，视频请控制在 100MB、图片 10MB 以内' : null) ||
      (err.code === 'ECONNABORTED' ? '上传超时了，视频大时请换 Wi-Fi 或压缩后再试' : '网络异常，请稍后重试')
    showToast(msg)
    return Promise.reject(err)
  }
)

export { TOKEN_KEY, USER_KEY }
export default request

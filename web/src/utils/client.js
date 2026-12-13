/**
 * 客户端判定与支付跳转：
 * PC 网页只展示微信扫码二维码；移动网页 / App 才允许跳到微信 H5 或支付宝收银台。
 */
const APP_UA = /TBApp|Capacitor/i

const PENDING_KEY = 'tl_pending_pay'

export function isApp() {
  if (typeof window === 'undefined') return false
  try {
    if (window.Capacitor && typeof window.Capacitor.isNativePlatform === 'function') {
      return Boolean(window.Capacitor.isNativePlatform())
    }
  } catch (e) {
    /* 忽略环境探测失败 */
  }
  return APP_UA.test(navigator.userAgent || '')
}

export function isMobile() {
  if (typeof window === 'undefined') return false
  if (isApp()) return true
  const ua = navigator.userAgent || ''
  if (/Android|iPhone|iPad|iPod|HarmonyOS|Mobile/i.test(ua)) return true
  return typeof window.matchMedia === 'function' && window.matchMedia('(max-width: 768px)').matches
}

/** 交给后端的客户端类型：PC / MOBILE / APP（PC 强制出二维码） */
export function clientTag() {
  if (isApp()) return 'APP'
  return isMobile() ? 'MOBILE' : 'PC'
}

export function isWechatBrowser() {
  return typeof navigator !== 'undefined' && /MicroMessenger/i.test(navigator.userAgent || '')
}

/**
 * 跳到收银台（微信 H5 / 支付宝手机网站支付）。
 * 记下待验证的支付，用户付完回到页面时由调用方补查一次最终状态。
 */
export function jumpToPay(url, meta) {
  if (!url || typeof window === 'undefined') return false
  try {
    sessionStorage.setItem(PENDING_KEY, JSON.stringify(meta || {}))
  } catch (e) {
    /* 隐私模式下写不进去也不影响主流程 */
  }
  window.location.href = url
  return true
}

/** 取走并清空「跳转支付未回跳验证」标记，返回值形如 { type: 'order', id: '…' } */
export function takePendingPay() {
  if (typeof window === 'undefined') return null
  try {
    const raw = sessionStorage.getItem(PENDING_KEY)
    if (!raw) return null
    sessionStorage.removeItem(PENDING_KEY)
    return JSON.parse(raw)
  } catch (e) {
    return null
  }
}

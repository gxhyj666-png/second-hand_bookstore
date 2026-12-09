export const money = (n) => `¥${Number(n ?? 0).toFixed(2)}`

export const CONDITION_LABEL = {
  NEW: '全新',
  LIKE_NEW: '几乎全新',
  GOOD: '良好',
  FAIR: '一般',
  POOR: '有笔记'
}

export const CONDITION_OPTIONS = Object.entries(CONDITION_LABEL).map(([value, text]) => ({ value, text }))

export const ORDER_STATUS = {
  PENDING_PAY: { text: '待卖家确认', tone: 'warn' },
  MEET_PENDING: { text: '地点时间待确认', tone: 'warn' },
  WAIT_VERIFY: { text: '待核销', tone: 'info' },
  WAIT_CONFIRM: { text: '待确认完成', tone: 'warn' },
  COMPLETED: { text: '已完成', tone: 'ok' },
  REFUNDING: { text: '退款中', tone: 'warn' },
  REFUND_AGREED: { text: '退款已同意', tone: 'warn' },
  REFUNDED: { text: '已退款', tone: 'muted' },
  ARBITRATING: { text: '平台介入中', tone: 'danger' },
  CLOSED: { text: '已关闭', tone: 'muted' },
  // 兼容历史数据
  FROZEN: { text: '已支付·待交付', tone: 'info' },
  VERIFIED: { text: '已核销', tone: 'ok' },
  SETTLED: { text: '已完成', tone: 'ok' }
}

export const MEET_STATUS = {
  PROPOSED: { text: '待确认', tone: 'warn' },
  CONFIRMED: { text: '已确认', tone: 'ok' },
  CANCELED: { text: '已取消', tone: 'muted' }
}

export const MEET_TYPE = { TRADE: '交易约见', RETURN: '退货约见' }

export const meetStatusText = (s) => MEET_STATUS[s]?.text || s || '未知'

export const LISTING_STATUS = {
  ON_SALE: { text: '在售', tone: 'ok' },
  LOCKED: { text: '已锁定', tone: 'warn' },
  SOLD: { text: '已售出', tone: 'muted' },
  OFFLINE: { text: '已下架', tone: 'muted' },
  REJECTED: { text: '审核未过', tone: 'danger' }
}

export const CLOSE_TYPE_TEXT = {
  TIMEOUT: '超时取消',
  BUYER_CANCEL: '买家取消',
  SELLER_CANCEL: '卖家取消',
  PAID_CANCEL: '付款后取消'
}

export const orderStatusText = (s, closeType) => {
  if (s === 'CLOSED' && closeType) return CLOSE_TYPE_TEXT[closeType] || '已关闭'
  return ORDER_STATUS[s]?.text || s || '未知'
}
export const listingStatusText = (s) => LISTING_STATUS[s]?.text || s || '未知'
export const conditionText = (c) => CONDITION_LABEL[c] || c || '未标注'

export function relTime(input) {
  if (!input) return ''
  const t = new Date(String(input).replace(' ', 'T')).getTime()
  if (Number.isNaN(t)) return String(input)
  const diff = Date.now() - t
  const min = 60 * 1000
  if (diff < min) return '刚刚'
  if (diff < 60 * min) return `${Math.floor(diff / min)} 分钟前`
  if (diff < 24 * 60 * min) return `${Math.floor(diff / (60 * min))} 小时前`
  if (diff < 30 * 24 * 60 * min) return `${Math.floor(diff / (24 * 60 * min))} 天前`
  return shortDate(input)
}

export function shortDate(input) {
  if (!input) return ''
  const d = new Date(String(input).replace(' ', 'T'))
  if (Number.isNaN(d.getTime())) return String(input)
  const p = (n) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}`
}

export function remainText(expireAt) {
  if (!expireAt) return ''
  const t = new Date(String(expireAt).replace(' ', 'T')).getTime()
  if (Number.isNaN(t)) return ''
  const left = t - Date.now()
  if (left <= 0) return '已超时'
  const m = Math.floor(left / 60000)
  return m >= 60 ? `${Math.floor(m / 60)} 小时 ${m % 60} 分` : `${m} 分钟`
}

/** 生成一次性的幂等键，避免重复提交产生重复订单 */
export function newRequestId() {
  const rnd = Math.random().toString(36).slice(2, 10)
  return `web-${Date.now().toString(36)}-${rnd}`
}

export const maskPhone = (p) => (p ? String(p).replace(/^(\d{3})\d{4}(\d{4})$/, '$1****$2') : '')

/**
 * 把后端返回的媒体地址规范化成浏览器能直接用的 src。
 *
 * 三种历史来源都要兼容：
 *  1. 相对路径 `demo/books/1/cover.jpg` —— 演示种子数据，文件放在 `web/public` 下，
 *     补上前导 `/` 就能按站点根目录访问（Vite 构建会把 public 原样拷进 dist）。
 *  2. 后端上传接口返回的 `/api/v1/files/202612/xxx.jpg` —— 走 Nginx 的 /api 反代。
 *  3. 早期上传返回的绝对地址 `http://127.0.0.1:8088/v1/files/...` —— 线上必然打不开，
 *     统一改写成本站的 `/api/v1/files/...`。
 * 认不出来的（空值、乱七八糟的字符串）返回空串，交给首字占位兜底。
 */
export function mediaUrl(url) {
  if (!url) return ''
  let s = String(url).trim()
  if (!s) return ''
  s = s.replace(/^https?:\/\/[^/]+\/v1\/files\//i, '/api/v1/files/')
  // 历史上传接口返回过带域名的绝对地址，统一收敛成站内 /api 路径，避免换域名/换协议后裂图
  s = s.replace(/^https?:\/\/[^/]+\/api\/v1\/files\//i, '/api/v1/files/')
  if (/^https?:\/\//i.test(s)) {
    // HTTPS 页面里加载 http 资源会被浏览器当混合内容拦掉（视频表现为「打不开」），能升级就升级
    if (typeof window !== 'undefined' && window.location?.protocol === 'https:' && s.startsWith('http://')) {
      return s.replace(/^http:\/\//i, 'https://')
    }
    return s
  }
  // APK（Capacitor WebView，origin 是 https://localhost）里没有 /api 反代：
  // VITE_API_BASE 配成绝对地址时，把 /api 开头的媒体地址补上后端源站。
  const absoluteBase = String(import.meta.env.VITE_API_BASE || '')
  if (s.startsWith('/api/') && /^https?:\/\//i.test(absoluteBase)) {
    return absoluteBase.replace(/\/api\/?$/i, '') + s
  }
  if (s.startsWith('/')) return s
  if (/^[a-z0-9._-]+\//i.test(s)) return `/${s}`
  return ''
}

/**
 * 封面地址是否可用。历史上多处（我的发布、店铺页、同款推荐）直接拿它当 src 用，
 * 所以这里直接返回规范化后的地址；不可用时返回空串，由首字占位兜底。
 */
export function usableCover(url) {
  return mediaUrl(url)
}

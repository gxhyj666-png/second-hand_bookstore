import request from './request'

/** 认证 */
export const authApi = {
  // 注册页已下架：未注册手机号走 smsLogin 自动建号，前端不再调用 /v1/auth/register
  login: (data) => request.post('/v1/auth/login', data), // { account, password, loginType? 'STUDENT' | 'MERCHANT' }
  smsCode: (data) => request.post('/v1/auth/sms-code', data), // { phone, purpose? 'LOGIN' | 'BIND_PHONE' }
  smsLogin: (data) => request.post('/v1/auth/sms-login', data), // { phone, code, loginType? 'STUDENT' | 'MERCHANT' }
  roles: () => request.get('/v1/auth/roles'), // 当前账号全部身份 [MERCHANT, OPERATOR]...
  wechat: (code) => request.post('/v1/auth/wechat', { code }),
  me: () => request.get('/v1/auth/me'),
  updateProfile: (data) => request.put('/v1/auth/profile', data),
  setPassword: (data) => request.post('/v1/auth/password', data), // { oldPassword, newPassword }
  verifyStudent: (data) => request.post('/v1/auth/verify-student', data), // { studentNo, realName }
  payAccounts: () => request.get('/v1/auth/pay-accounts'),
  savePayAccounts: (data) => request.put('/v1/auth/pay-accounts', data) // { wechat, alipay }
}

/** 实名 / 学生认证（人脸核身已下架） */
export const verifyApi = {
  status: () => request.get('/v1/verify/status'),
  idCard: (data) => request.post('/v1/verify/id-card', data), // { realName, idNo, frontUrl, backUrl }
  student: (data) => request.post('/v1/verify/student', data) // { schoolName, studentNo, coverUrl, infoUrl }
}

/** ISBN 查询 */
export const isbnApi = {
  lookup: (isbn, params) => request.get(`/v1/isbn/${encodeURIComponent(isbn)}`, { params }),
  /** 拍照识别书背 EAN-13 条码（后端本地 ZXing 解码 + 第三方图书库补书名） */
  scan: (file) => {
    const form = new FormData()
    form.append('file', file)
    return request.post('/v1/isbn/scan', form, { timeout: 40000 })
  }
}

/** 学校：多校切换（P1） */
export const schoolApi = {
  list: (params) => request.get('/v1/schools', { params }),
  detail: (id) => request.get(`/v1/schools/${id}`)
}

/** 课程与教材 */
export const catalogApi = {
  /** 逐级定位：学校 → 学院 → 专业 → 年级 的目录（带编码） */
  directory: (params) => request.get('/v1/directory', { params }),
  /** 逐级定位：按学院/专业/年级筛选课程，每门课带在售数量 */
  directoryCourses: (params) => request.get('/v1/directory/courses', { params }),
  courses: (params) => request.get('/v1/courses', { params }),
  course: (id) => request.get(`/v1/courses/${id}`),
  courseTextbooks: (id) => request.get(`/v1/courses/${id}/textbooks`),
  textbooks: (params) => request.get('/v1/textbooks', { params }),
  textbook: (id) => request.get(`/v1/textbooks/${id}`),
  priceIndex: (id) => request.get(`/v1/textbooks/${id}/price-index`),
  /** 按 ISBN 落成教材库条目（幂等），识别到库外新书时用，返回 { textbookId, created } */
  textbookFromIsbn: (isbn) => request.post('/v1/textbooks/from-isbn', { isbn }),
  /** 第三方图书库没收录、或识别有误时，按用户手填的书背信息落库（幂等），返回 textbookId */
  manualBook: (data) => request.post('/v1/textbooks/manual', data),
  recommend: (limit = 8) => request.get('/v1/recommend', { params: { limit } }),
  /** 图书类别（平台基础数据，公开） */
  categories: () => request.get('/v1/categories')
}

/** 商品 */
export const listingApi = {
  publish: (data) => request.post('/v1/listings', data),
  search: (params) => request.get('/v1/listings', { params }),
  mine: (params) => request.get('/v1/listings/mine', { params }),
  detail: (id) => request.get(`/v1/listings/${id}`),
  update: (id, data) => request.put(`/v1/listings/${id}`, data),
  offline: (id) => request.post(`/v1/listings/${id}/offline`),
  online: (id) => request.post(`/v1/listings/${id}/online`),
  favorite: (id) => request.post(`/v1/listings/${id}/favorite`),
  favorites: () => request.get('/v1/favorites'),
  track: (data) => request.post('/v1/track', data),
  photos: (id) => request.get(`/v1/listings/${id}/photos`),
  savePhotos: (id, photos) => request.post(`/v1/listings/${id}/photos`, { photos }) // [{ type, url }]
}

/** 订单（PENDING_PAY → WAIT_VERIFY → COMPLETED，另有退款/介入/关闭） */
export const orderApi = {
  create: (data) => request.post('/v1/orders', data), // { listingId, pointId, requestId }
  list: (params) => request.get('/v1/orders', { params }), // { role: buyer|seller, status, page, size }
  actionCount: () => request.get('/v1/orders/action-count'), // 底部订单角标：进行中订单数
  detail: (orderNo) => request.get(`/v1/orders/${orderNo}`),
  refunds: (orderNo) => request.get(`/v1/orders/${orderNo}/refunds`),
  confirm: (orderNo, channel, client) =>
    request.post(`/v1/orders/${orderNo}/confirm`, {
      ...(channel ? { channel } : {}),
      ...(client ? { client } : {})
    }), // 卖家确认并支付服务费：PC 出微信二维码，移动端 / App 走跳转支付
  payQr: (orderNo) => request.get(`/v1/orders/${orderNo}/pay/qr`), // 微信服务费二维码（base64 PNG）
  payStatus: (orderNo) => request.get(`/v1/orders/${orderNo}/pay/status`), // 轮询服务费支付状态
  changeMeet: (orderNo, data) => request.post(`/v1/orders/${orderNo}/meet/change`, data), // 卖家 { type, place, time }
  confirmMeetChange: (orderNo) => request.post(`/v1/orders/${orderNo}/meet/confirm`), // 买家确认地点时间
  payments: (orderNo) => request.get(`/v1/orders/${orderNo}/payments`),
  cancel: (orderNo) => request.post(`/v1/orders/${orderNo}/cancel`),
  verifyCode: (orderNo) => request.get(`/v1/orders/${orderNo}/verify-code`),
  regenerateVerifyCode: (orderNo) => request.post(`/v1/orders/${orderNo}/verify-code/regenerate`),
  verify: (orderNo, data) => request.post(`/v1/orders/${orderNo}/verify`, data), // 卖家 { code, signPhotoUrl }
  collect: (orderNo, channel) =>
    request.post(`/v1/orders/${orderNo}/collect`, channel ? { channel } : undefined), // 卖家发起货款收款
  confirmCollect: (orderNo) => request.post(`/v1/orders/${orderNo}/collect/confirm`), // 买家/卖家各自确认货款结清
  buyerSign: (orderNo, data) => request.post(`/v1/orders/${orderNo}/buyer-sign`, data), // 买家 { photoUrl, lat, lng }
  confirmComplete: (orderNo) => request.post(`/v1/orders/${orderNo}/confirm-complete`), // 双方各自确认完成
  meets: (orderNo) => request.get(`/v1/orders/${orderNo}/meets`),
  createMeet: (orderNo, data) => request.post(`/v1/orders/${orderNo}/meets`, data), // { type, place, time }
  confirmMeet: (meetId, data) => request.post(`/v1/orders/meets/${meetId}/confirm`, data), // { agreed, note }
  refund: (orderNo, data) => request.post(`/v1/orders/${orderNo}/refund`, data), // { reason, photoUrl, refundType }
  agreeRefund: (refundId) => request.post(`/v1/orders/refunds/${refundId}/agree`),
  rejectRefund: (refundId, data) => request.post(`/v1/orders/refunds/${refundId}/reject`, data), // { reason }
  finishRefund: (refundId) => request.post(`/v1/orders/refunds/${refundId}/finish`),
  arbitrateRefund: (refundId, data) => request.post(`/v1/orders/refunds/${refundId}/arbitrate`, data), // { note }
  reportNoShow: (orderNo, data) => request.post(`/v1/orders/${orderNo}/no-show`, data) // { note }
}

/** 私信 */
export const conversationApi = {
  create: (listingId) => request.post('/v1/conversations', { listingId }),
  createByOrder: (orderNo) => request.post('/v1/conversations/by-order', { orderNo }),
  list: (params) => request.get('/v1/conversations', { params }),
  unreadCount: () => request.get('/v1/conversations/unread-count'),
  messages: (id, afterId = 0) => request.get(`/v1/conversations/${id}/messages`, { params: { afterId } }),
  // 发起对话前查一下这条商品/订单信息是否已经发过
  cardSent: (id, type, refId) => request.get(`/v1/conversations/${id}/card-sent`, { params: { type, refId } }),
  send: (id, data) => request.post(`/v1/conversations/${id}/messages`, data) // { type, content, extra }
}

/** 商户端 */
export const merchantApi = {
  apply: (data) => request.post('/v1/merchant/apply', data), // { shopName, licenseUrl, contact }
  my: () => request.get('/v1/merchant/my'),
  stats: () => request.get('/v1/merchant/stats'),
  batch: (listings) => request.post('/v1/merchant/listings/batch', { listings }),
  offline: (listingIds) => request.post('/v1/merchant/listings/offline', { listingIds }),
  // 商户工作台
  dashboard: () => request.get('/v1/merchant/dashboard'),
  listings: (params) => request.get('/v1/merchant/listings', { params }),
  toggle: (id, online) => request.post(`/v1/merchant/listings/${id}/toggle`, { online }),
  update: (id, draft) => request.put(`/v1/merchant/listings/${id}`, draft),
  price: (listingIds, value, mode) => request.post('/v1/merchant/listings/price', { listingIds, value, mode }),
  orders: (params) => request.get('/v1/merchant/orders', { params }),
  orderActionCount: () => request.get('/v1/merchant/orders/action-count'), // 商户端订单角标
  settlements: (params) => request.get('/v1/merchant/settlements', { params })
}

/** 店铺主页（游客可看） */
export const shopApi = {
  get: (merchantId, params) => request.get(`/v1/shops/${merchantId}`, { params })
}

/** 评价与信用 */
export const socialApi = {
  createReview: (data) => request.post('/v1/reviews', data), // { orderNo, rating, content, anonymous }
  userReviews: (userId, params) => request.get(`/v1/users/${userId}/reviews`, { params }),
  userCredit: (userId, params) => request.get(`/v1/users/${userId}/credit-logs`, { params }),
  myCredit: (params) => request.get('/v1/me/credit-logs', { params })
}

/** 个人中心：我的数据 / 我的评价 / 换绑手机号 */
export const meApi = {
  stats: () => request.get('/v1/my/stats'),
  reviews: (params) => request.get('/v1/my/reviews', { params }), // { type: received|sent, page, size }
  changePhone: (data) => request.put('/v1/me/phone', data) // { phone, code }
}

/** 公开用户主页（他人资料 + 在售 + 评价） */
export const userApi = {
  profile: (id) => request.get(`/v1/users/${id}/profile`)
}

/** 字典：学院 / 专业 / 年级 */
export const metaApi = {
  profileOptions: (params) => request.get('/v1/meta/profile-options', { params })
}

/** 工单 */
export const ticketApi = {
  create: (data) => request.post('/v1/tickets', data),
  mine: (params) => request.get('/v1/tickets/mine', { params }),
  messages: (id) => request.get(`/v1/tickets/${id}/messages`),
  reply: (id, content) => request.post(`/v1/tickets/${id}/messages`, { content })
}

/** 班级接龙 */
export const groupBuyApi = {
  create: (data) => request.post('/v1/group-buys', data),
  list: (params) => request.get('/v1/group-buys', { params }),
  detail: (inviteCode) => request.get(`/v1/group-buys/${inviteCode}`),
  join: (inviteCode, data) => request.post(`/v1/group-buys/${inviteCode}/join`, data),
  close: (inviteCode) => request.post(`/v1/group-buys/${inviteCode}/close`)
}

/** 自提点 */
export const pickupApi = {
  list: (params) => request.get('/v1/pickup-points', { params }),
  get: (id) => request.get(`/v1/pickup-points/${id}`),
  mine: () => request.get('/v1/pickup-points/mine'),
  /** 卖家自己的取书点（发布书籍时的「取书地点」下拉选项） */
  myPoints: () => request.get('/v1/my-pickup-points'),
  addMyPoint: (data) => request.post('/v1/my-pickup-points', data),
  removeMyPoint: (id) => request.delete(`/v1/my-pickup-points/${id}`)
}

/** 通知 */
export const noticeApi = {
  page: (params) => request.get('/v1/notices', { params }),
  unreadCount: () => request.get('/v1/notices/unread-count'),
  read: (id) => request.post(`/v1/notices/${id}/read`),
  readAll: () => request.post('/v1/notices/read-all')
}

/** 校园广场（类似 QQ 频道：公共频道 + 各校专属频道，可加入其他学校频道） */
export const plazaApi = {
  /** 我的频道列表：公共频道 + 本校频道 + 已加入的其他学校频道（游客只返回公共频道） */
  mineChannels: () => request.get('/v1/plaza/channels/mine'),
  /** 可加入的学校频道列表（含 own/followed 标记） */
  channels: () => request.get('/v1/plaza/channels'),
  follow: (id) => request.post(`/v1/plaza/channels/${id}/follow`),
  unfollow: (id) => request.delete(`/v1/plaza/channels/${id}/follow`),
  /** 动态列表：不传 channelId（或传公共频道 id）= 公共聚合流；传学校频道 id = 该频道动态 */
  posts: (params) => request.get('/v1/plaza/posts', { params }),
  /** 动态详情（每次进入详情页浏览量 +1） */
  detail: (id) => request.get(`/v1/plaza/posts/${id}`),
  publish: (data) => request.post('/v1/plaza/posts', data), // { channelId, content, images }
  deletePost: (id) => request.delete(`/v1/plaza/posts/${id}`),
  like: (id) => request.post(`/v1/plaza/posts/${id}/like`),
  unlike: (id) => request.delete(`/v1/plaza/posts/${id}/like`),
  comments: (id, params) => request.get(`/v1/plaza/posts/${id}/comments`, { params }),
  /** 发评论或回复：data = { content, parentId? }，parentId 为目标评论/回复 ID */
  comment: (id, data) => request.post(`/v1/plaza/posts/${id}/comments`, data),
  likeComment: (postId, commentId) => request.post(`/v1/plaza/posts/${postId}/comments/${commentId}/like`),
  unlikeComment: (postId, commentId) => request.delete(`/v1/plaza/posts/${postId}/comments/${commentId}/like`),
  hideComment: (postId, commentId) => request.post(`/v1/plaza/posts/${postId}/comments/${commentId}/hide`)
}

export const healthApi = () => request.get('/v1/health')

/** 存储：图片与视频统一上传，返回可访问 URL */
export const fileApi = {
  /**
   * 上传图片/视频。视频动辄几十 MB，默认 20s 超时会在手机上直接断，
   * 所以单独给 5 分钟；真正的体积上限由后端按 kind 判定（视频 100MB、图片 10MB）。
   */
  upload: (file, kind = 'image') => {
    const form = new FormData()
    form.append('file', file)
    form.append('kind', kind)
    return request.post('/v1/files/upload', form, { timeout: 300000 })
  }
}

/** 进阶：个体 → 商户 / 运营 */
export const upgradeApi = {
  redeem: (data) => request.post('/v1/upgrade/redeem', data) // { code, shopName, contact }
}

/** 运营端 */
export const operatorApi = {
  overview: () => request.get('/v1/operator/overview'),
  invitees: (params) => request.get('/v1/operator/invitees', { params }),
  commissions: (params) => request.get('/v1/operator/commissions', { params }),
  rewards: (params) => request.get('/v1/operator/rewards', { params }),
  /** 收入趋势：granularity=week|month，count=桶数量 */
  earnings: (params) => request.get('/v1/operator/earnings', { params }),
  complaints: (params) => request.get('/v1/operator/complaints', { params }),
  handleComplaint: (id, data) => request.post(`/v1/operator/complaints/${id}/handle`, data),
  offlineVerifies: (params) => request.get('/v1/operator/offline-verifies', { params }),
  reviewOffline: (id, data) => request.post(`/v1/operator/offline-verifies/${id}/review`, data),
  /** 推广二维码 { promoCode, link, qrImage(dataURL) } */
  promoQr: () => request.get('/v1/operator/promo-qr'),
  /** 下线用户审核 */
  reviewInvitee: (inviteeId, data) => request.post(`/v1/operator/invitees/${inviteeId}/review`, data),
  /** 提现设置 / 申请 / 记录 */
  withdrawSettings: () => request.get('/v1/operator/withdraw/settings'),
  saveWithdrawSettings: (data) => request.put('/v1/operator/withdraw/settings', data),
  withdrawals: (params) => request.get('/v1/operator/withdrawals', { params }),
  applyWithdrawal: (data) => request.post('/v1/operator/withdrawals', data)
}

/** 推广关系绑定（普通用户填运营推广码） */
export const promotionApi = {
  bind: (promoCode) => request.post('/v1/promotion/bind', { promoCode }),
  /** 公开查询推广码由哪位运营持有（绑定前展示；无需登录） */
  lookup: (code) => request.get(`/v1/promotion/${encodeURIComponent(code)}`),
  /** 当前用户已绑定的推广关系 */
  mine: () => request.get('/v1/promotion/mine')
}

/** 线下认证材料提交 */
export const offlineVerifyApi = {
  apply: (data) => request.post('/v1/verify/offline', data) // { verifyType, materialUrl, note }
}

/** P2 增长与变现：钱包 / 提现 / 分销 */
export const walletApi = {
  summary: () => request.get('/v1/wallet'),
  flows: (params) => request.get('/v1/wallet/flows', { params }),
  withdraw: (data) => request.post('/v1/withdrawals', data),
  myWithdrawals: (params) => request.get('/v1/withdrawals/mine', { params })
}

export const referralApi = {
  mine: () => request.get('/v1/referral/mine'),
  bind: (code) => request.post('/v1/referral/bind', { code }),
  commissions: (params) => request.get('/v1/referral/commissions', { params })
}

/** 商户会员 */
export const membershipApi = {
  mine: () => request.get('/v1/merchant/membership'),
  buy: (data) => request.post('/v1/merchant/membership/buy', data)
}

/** 收书：商户发布需求、学生报名交书 */
export const recycleApi = {
  demands: (params) => request.get('/v1/recycle/demands', { params }),
  myDemands: (params) => request.get('/v1/recycle/demands/mine', { params }),
  publish: (data) => request.post('/v1/recycle/demands', data),
  close: (id) => request.post(`/v1/recycle/demands/${id}/close`),
  apply: (id, data) => request.post(`/v1/recycle/demands/${id}/apply`, data),
  myOrders: (params) => request.get('/v1/recycle/orders/mine', { params }),
  merchantOrders: (params) => request.get('/v1/recycle/orders/merchant', { params }),
  accept: (id) => request.post(`/v1/recycle/orders/${id}/accept`),
  complete: (id) => request.post(`/v1/recycle/orders/${id}/complete`),
  cancel: (id) => request.post(`/v1/recycle/orders/${id}/cancel`)
}

/** 推广手记 */
export const promoNoteApi = {
  list: (params) => request.get('/v1/promo-notes', { params }),
  latest: (limit = 3) => request.get('/v1/promo-notes/latest', { params: { limit } }),
  mine: (params) => request.get('/v1/promo-notes/mine', { params }),
  create: (data) => request.post('/v1/promo-notes', data),
  update: (id, data) => request.put(`/v1/promo-notes/${id}`, data),
  remove: (id) => request.delete(`/v1/promo-notes/${id}`)
}

/** 求购：买家发需求、卖家应征 */
export const wantApi = {
  list: (params) => request.get('/v1/wants', { params }),
  mine: (params) => request.get('/v1/wants/mine', { params }),
  publish: (data) => request.post('/v1/wants', data),
  payQr: (id) => request.get(`/v1/wants/${id}/pay/qr`), // 待支付求购的服务费二维码
  payStatus: (id) => request.get(`/v1/wants/${id}/pay/status`), // 轮询支付结果（顺带查单）
  pay: (id, channel, client) => request.post(`/v1/wants/${id}/pay`, { ...(channel ? { channel } : {}), ...(client ? { client } : {}) }), // 重新发起支付
  close: (id) => request.post(`/v1/wants/${id}/close`),
  /** 自动匹配：返回当前卖家在售且与该求购匹配的商品（ISBN 优先、书名兜底） */
  matches: (id) => request.get(`/v1/wants/${id}/matches`),
  reply: (id, data) => request.post(`/v1/wants/${id}/reply`, data),
  replies: (id) => request.get(`/v1/wants/${id}/replies`),
  myReplies: (params) => request.get('/v1/wants/replies/mine', { params }),
  accept: (id) => request.post(`/v1/wants/replies/${id}/accept`),
  reject: (id) => request.post(`/v1/wants/replies/${id}/reject`)
}

/** 支付方式探测（微信扫码是否真的可用） */
export const payApi = {
  methods: () => request.get('/v1/pay/methods'),
  status: (payNo) => request.get(`/v1/pay/${payNo}/status`)
}

/** 教务申请：选择学校 + 校级/院级 + 二级学院，提交平台审核 */
export const academicApplyApi = {
  options: () => request.get('/v1/academic-applies/options'),
  submit: (data) => request.post('/v1/academic-applies', data),
  mine: () => request.get('/v1/academic-applies/mine')
}

/** 加急置顶 */
export const boostApi = {
  buy: (listingId, data) => request.post(`/v1/listings/${listingId}/boost`, data),
  active: (listingId) => request.get(`/v1/listings/${listingId}/boost`)
}

/** 榜单与智能推荐 */
export const discoveryApi = {
  rankings: (params) => request.get('/v1/rankings', { params }),
  recommend: (params) => request.get('/v1/recommend/ai', { params })
}

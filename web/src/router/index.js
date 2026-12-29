import { createRouter, createWebHashHistory } from 'vue-router'
import { showToast } from 'vant'
import { peekPendingPay } from '@/utils/client'

/**
 * 用 hash 路由：① 静态托管不需要 history fallback；② 将来 Capacitor 打包 APK 时本地加载不会 404。
 */
const routes = [
  { path: '/', redirect: '/home' },
  { path: '/home', name: 'home', component: () => import('@/views/HomeView.vue'), meta: { title: '同窗书' } },
  { path: '/search', name: 'search', component: () => import('@/views/SearchView.vue'), meta: { title: '找书' } },
  { path: '/plaza', name: 'plaza', component: () => import('@/views/PlazaView.vue'), meta: { title: '校园广场' } },
  { path: '/plaza/post/:id', name: 'plazaPost', component: () => import('@/views/PlazaPostDetailView.vue'), meta: { title: '动态详情' } },
  { path: '/find', name: 'find', component: () => import('@/views/FindView.vue'), meta: { title: '逐级找书' } },
  { path: '/listing/:id', name: 'listing', component: () => import('@/views/ListingDetailView.vue'), meta: { title: '教材详情' } },
  { path: '/publish', name: 'publish', component: () => import('@/views/PublishView.vue'), meta: { title: '发布教材', auth: true } },
  { path: '/orders', name: 'orders', component: () => import('@/views/OrdersView.vue'), meta: { title: '我的订单', auth: true } },
  { path: '/order/:orderNo', name: 'order', component: () => import('@/views/OrderDetailView.vue'), meta: { title: '订单详情', auth: true } },
  { path: '/review/:orderNo', name: 'review', component: () => import('@/views/ReviewView.vue'), meta: { title: '发表评价', auth: true } },
  { path: '/mine', name: 'mine', component: () => import('@/views/MineView.vue'), meta: { title: '我的' } },
  { path: '/my/listings', name: 'myListings', component: () => import('@/views/MyListingsView.vue'), meta: { title: '我的发布', auth: true } },
  { path: '/my/reviews', name: 'myReviews', component: () => import('@/views/MyReviewsView.vue'), meta: { title: '我的评价', auth: true } },
  { path: '/user/:id', name: 'userProfile', component: () => import('@/views/UserProfileView.vue'), meta: { title: '同学主页' } },
  { path: '/login', name: 'login', component: () => import('@/views/LoginView.vue'), meta: { title: '登录' } },
  // 注册页已下架：未注册手机号走短信登录时自动建号；旧链接（含推广链接 ?promo=）统一回到登录页
  { path: '/register', redirect: (to) => ({ path: '/login', query: to.query }) },
  { path: '/verify', name: 'verify', component: () => import('@/views/VerifyStudentView.vue'), meta: { title: '学号认证', auth: true } },
  { path: '/verify-center', name: 'verifyCenter', component: () => import('@/views/VerifyView.vue'), meta: { title: '实名认证', auth: true } },
  { path: '/messages', name: 'messages', component: () => import('@/views/MessagesView.vue'), meta: { title: '消息', auth: true } },
  { path: '/conversations', name: 'conversations', component: () => import('@/views/ConversationsView.vue'), meta: { title: '私信', auth: true } },
  { path: '/chat/:id', name: 'chat', component: () => import('@/views/ChatView.vue'), meta: { title: '聊天', auth: true } },
  { path: '/merchant', name: 'merchant', component: () => import('@/views/MerchantApplyView.vue'), meta: { title: '商户中心', auth: true } },
  { path: '/merchant/workbench', name: 'merchantWorkbench', component: () => import('@/views/merchant/MerchantHome.vue'), meta: { title: '商户工作台', auth: true, merchantVerified: true } },
  { path: '/merchant/listings', name: 'merchantListings', component: () => import('@/views/merchant/MerchantListings.vue'), meta: { title: '商品管理', auth: true, merchantVerified: true } },
  { path: '/merchant/listings/:id/edit', name: 'merchantListingEdit', component: () => import('@/views/merchant/MerchantListingEdit.vue'), meta: { title: '编辑商品', auth: true, merchantVerified: true } },
  { path: '/merchant/orders', name: 'merchantOrders', component: () => import('@/views/merchant/MerchantOrders.vue'), meta: { title: '商户订单', auth: true, merchantVerified: true } },
  { path: '/merchant/settlements', name: 'merchantSettlements', component: () => import('@/views/merchant/MerchantSettlements.vue'), meta: { title: '结算与佣金', auth: true, merchantVerified: true } },
  { path: '/merchant/membership', name: 'merchantMembership', component: () => import('@/views/merchant/MerchantMembership.vue'), meta: { title: '商户会员', auth: true, merchantVerified: true } },
  { path: '/wallet', name: 'wallet', component: () => import('@/views/WalletView.vue'), meta: { title: '我的钱包', auth: true } },
  { path: '/pay-accounts', name: 'payAccounts', component: () => import('@/views/PayAccountsView.vue'), meta: { title: '绑定交易账户', auth: true } },
  { path: '/distribution', name: 'distribution', component: () => import('@/views/DistributionView.vue'), meta: { title: '分销中心', auth: true } },
  { path: '/promo-bind', name: 'promoBind', component: () => import('@/views/PromoBindView.vue'), meta: { title: '绑定运营推广码', auth: true } },
  { path: '/recycle', name: 'recycle', component: () => import('@/views/RecycleView.vue'), meta: { title: '校园收书', auth: true } },
  { path: '/notes', name: 'notes', component: () => import('@/views/PromoNotesView.vue'), meta: { title: '推广手记' } },
  { path: '/wants', name: 'wants', component: () => import('@/views/WantsView.vue'), meta: { title: '求购广场', auth: true } },
  { path: '/rankings', name: 'rankings', component: () => import('@/views/RankingsView.vue'), meta: { title: '校园榜单' } },
  { path: '/shop/:id', name: 'shop', component: () => import('@/views/ShopView.vue'), meta: { title: '店铺主页' } },
  { path: '/upgrade', name: 'upgrade', component: () => import('@/views/UpgradeView.vue'), meta: { title: '进阶运营', auth: true } },
  { path: '/academic-apply', name: 'academicApply', component: () => import('@/views/AcademicApplyView.vue'), meta: { title: '教务申请', auth: true } },
  { path: '/operator', name: 'operator', component: () => import('@/views/OperatorView.vue'), meta: { title: '运营中心', auth: true } },
  { path: '/profile', name: 'profile', component: () => import('@/views/ProfileView.vue'), meta: { title: '个人资料', auth: true } },
  { path: '/favorites', name: 'favorites', component: () => import('@/views/FavoritesView.vue'), meta: { title: '我的收藏', auth: true } },
  { path: '/notices', name: 'notices', component: () => import('@/views/NoticesView.vue'), meta: { title: '消息通知', auth: true } },
  { path: '/credit', name: 'credit', component: () => import('@/views/CreditLogView.vue'), meta: { title: '信用记录', auth: true } },
  { path: '/tickets', name: 'tickets', component: () => import('@/views/TicketsView.vue'), meta: { title: '纠纷工单', auth: true } },
  { path: '/group-buys', name: 'groupBuys', component: () => import('@/views/GroupBuysView.vue'), meta: { title: '班级接龙' } },
  { path: '/group-buys/:inviteCode', name: 'groupBuyDetail', component: () => import('@/views/GroupBuyDetailView.vue'), meta: { title: '接龙详情' } },
  { path: '/pickup', name: 'pickup', component: () => import('@/views/PickupPointsView.vue'), meta: { title: '自提点' } },
  { path: '/courses', name: 'courses', component: () => import('@/views/CoursesView.vue'), meta: { title: '课程教材' } },
  { path: '/:pathMatch(.*)*', name: 'notFound', component: () => import('@/views/NotFoundView.vue'), meta: { title: '页面不存在' } }
]

const router = createRouter({
  history: createWebHashHistory(),
  routes,
  scrollBehavior: () => ({ top: 0 })
})

router.beforeEach(async (to) => {
  document.title = to.meta.title ? `${to.meta.title} · 同窗书` : '同窗书 · 校园教材循环'
  // 跳转收银台支付完回到站点根地址时，按待回跳标记送回对应订单详情页（由订单页挂载后补查支付结果）
  const pending = peekPendingPay()
  if (pending && pending.type === 'order' && pending.id) {
    const target = `/order/${pending.id}`
    if (to.path !== target) return { path: target }
  }
  if (to.meta.auth && !localStorage.getItem('tl_token')) {
    return { path: '/login', query: { redirect: to.fullPath } }
  }
  // 商户工作台是经营入口：没实名认证的人点了就拦下来，先去认证再说
  if (to.meta.merchantVerified) {
    try {
      const { verifyApi } = await import('@/api')
      const st = await verifyApi.status()
      if (!st || !st.idVerified) {
        showToast('进入商户工作台需要先完成实名认证')
        return { path: '/verify-center', query: { redirect: to.fullPath } }
      }
    } catch (e) {
      if (e && e.code === 40100) return { path: '/login', query: { redirect: to.fullPath } }
      // 网络异常不在这里卡死，交给页面自己的加载态与错误提示
    }
  }
  return true
})

export default router

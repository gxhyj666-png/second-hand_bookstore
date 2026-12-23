import { createRouter, createWebHashHistory } from 'vue-router'
import Layout from '@/layout/index.vue'

const routes = [
  {
    path: '/login',
    name: 'Login',
    component: () => import('@/views/login/index.vue'),
    meta: { title: '登录', public: true }
  },
  {
    path: '/',
    component: Layout,
    redirect: '/dashboard',
    children: [
      {
        path: 'dashboard',
        name: 'Dashboard',
        component: () => import('@/views/dashboard/index.vue'),
        meta: { title: '数据看板', icon: 'DataLine' }
      },
      {
        path: 'textbook',
        name: 'Textbook',
        component: () => import('@/views/textbook/index.vue'),
        meta: { title: '教材库', icon: 'Reading' }
      },
      {
        path: 'listing',
        name: 'Listing',
        component: () => import('@/views/listing/index.vue'),
        meta: { title: '商品审核', icon: 'Goods' }
      },
      {
        path: 'order',
        name: 'Order',
        component: () => import('@/views/order/index.vue'),
        meta: { title: '订单管理', icon: 'Tickets' }
      },
      {
        path: 'user',
        name: 'User',
        component: () => import('@/views/user/index.vue'),
        meta: { title: '用户管理', icon: 'User' }
      },
      {
        path: 'ticket',
        name: 'Ticket',
        component: () => import('@/views/ticket/index.vue'),
        meta: { title: '纠纷工单', icon: 'Service' }
      },
      {
        path: 'groupbuy',
        name: 'GroupBuy',
        component: () => import('@/views/groupbuy/index.vue'),
        meta: { title: '班级接龙', icon: 'Share' }
      },
      {
        path: 'merchants',
        name: 'Merchant',
        component: () => import('@/views/merchant/Index.vue'),
        meta: { title: '商户审核', icon: 'Shop', group: '平台管理' }
      },
      {
        path: 'refunds',
        name: 'Refund',
        component: () => import('@/views/refund/Index.vue'),
        meta: { title: '纠纷仲裁', icon: 'Warning', group: '平台管理' }
      },
      {
        path: 'upgrade-codes',
        name: 'UpgradeCodes',
        component: () => import('@/views/upgrade/index.vue'),
        meta: { title: '进阶码管理', icon: 'Key', group: '平台管理' }
      },
      {
        path: 'operators',
        name: 'Operators',
        component: () => import('@/views/operator/index.vue'),
        meta: { title: '运营人员', icon: 'Avatar', group: '平台管理' }
      },
      {
        path: 'withdrawals',
        name: 'Withdrawals',
        component: () => import('@/views/withdraw/Index.vue'),
        meta: { title: '提现审核', icon: 'Wallet', group: '平台管理' }
      },
      {
        path: 'distributions',
        name: 'Distributions',
        component: () => import('@/views/distribution/Index.vue'),
        meta: { title: '分销明细', icon: 'Share', group: '平台管理' }
      },
      {
        path: 'memberships',
        name: 'Memberships',
        component: () => import('@/views/membership/Index.vue'),
        meta: { title: '商户会员', icon: 'Medal', group: '平台管理' }
      },
      {
        path: 'promo-notes',
        name: 'PromoNotes',
        component: () => import('@/views/promonote/Index.vue'),
        meta: { title: '手记审核', icon: 'Document', group: '平台管理' }
      },
      {
        path: 'audits',
        name: 'Audits',
        component: () => import('@/views/audit/Index.vue'),
        meta: { title: '内容审核', icon: 'Warning', group: '平台管理' }
      },
      {
        path: 'bans',
        name: 'Bans',
        component: () => import('@/views/ban/Index.vue'),
        meta: { title: '封禁管理', icon: 'Lock', group: '平台管理' }
      },
      {
        path: 'logs',
        name: 'Logs',
        component: () => import('@/views/log/Index.vue'),
        meta: { title: '操作日志', icon: 'Tickets', group: '平台管理' }
      },
      {
        path: 'basedata',
        name: 'BaseData',
        component: () => import('@/views/basedata/Index.vue'),
        meta: { title: '基础数据', icon: 'Collection', group: '平台管理' }
      },
      {
        path: 'risk',
        name: 'RiskControl',
        component: () => import('@/views/risk/Index.vue'),
        meta: { title: '风控管理', icon: 'Warning', group: '平台管理' }
      },
      {
        path: 'applies',
        name: 'AcademicApplies',
        component: () => import('@/views/applies/Index.vue'),
        meta: { title: '教务申请审批', icon: 'Stamp', group: '平台管理' }
      },
      {
        path: 'academic/overview',
        name: 'AcademicOverview',
        component: () => import('@/views/academic/Overview.vue'),
        meta: { title: '教务概览', icon: 'School', group: '教务端', academic: true }
      },
      {
        path: 'academic/school-info',
        name: 'AcademicSchoolInfo',
        component: () => import('@/views/academic/SchoolInfo.vue'),
        meta: { title: '学校信息', icon: 'OfficeBuilding', group: '教务端', academic: true }
      },
      {
        path: 'academic/grades',
        name: 'AcademicGrades',
        component: () => import('@/views/academic/Grades.vue'),
        meta: { title: '年级管理', icon: 'Calendar', group: '教务端', academic: true }
      },
      {
        path: 'academic/finance',
        name: 'AcademicFinance',
        component: () => import('@/views/academic/FinanceView.vue'),
        meta: { title: '财务收益', icon: 'TrendCharts', group: '教务端', academic: true }
      },
      {
        path: 'academic/verifies',
        name: 'AcademicVerifies',
        component: () => import('@/views/academic/Verifies.vue'),
        meta: { title: '学生认证审核', icon: 'Stamp', group: '教务端', academic: true }
      },
      {
        path: 'academic/colleges',
        name: 'AcademicColleges',
        component: () => import('@/views/academic/Colleges.vue'),
        meta: { title: '院系专业', icon: 'Collection', group: '教务端', academic: true }
      },
      {
        path: 'academic/textbooks',
        name: 'AcademicTextbooks',
        component: () => import('@/views/academic/Textbooks.vue'),
        meta: { title: '教材与课程绑定', icon: 'Notebook', group: '教务端', academic: true }
      },
      {
        path: 'academic/orders',
        name: 'AcademicOrders',
        component: () => import('@/views/academic/Orders.vue'),
        meta: { title: '本校成交明细', icon: 'Money', group: '教务端', academic: true }
      }
    ]
  },
  {
    path: '/:pathMatch(.*)*',
    redirect: '/dashboard'
  }
]

const router = createRouter({
  history: createWebHashHistory(),
  routes
})

router.beforeEach((to, from, next) => {
  const token = localStorage.getItem('ts_admin_token')
  if (to.meta.public) {
    if (token && to.path === '/login') {
      next('/dashboard')
      return
    }
    next()
    return
  }
  if (!token) {
    next({ path: '/login', query: { redirect: to.fullPath } })
    return
  }
  let roles = []
  try {
    roles = JSON.parse(localStorage.getItem('ts_admin_roles') || '[]')
  } catch (e) {
    roles = []
  }
  const isAdmin = roles.includes('ADMIN')
  const isAcademic = roles.includes('ACADEMIC')
  if (to.meta.academic && !isAcademic && !isAdmin) {
    next('/dashboard')
    return
  }
  // 教务员只有教务数据权限，进平台页面只会满屏 403，直接送回教务概览
  if (isAcademic && !isAdmin && !to.path.startsWith('/academic')) {
    next('/academic/overview')
    return
  }
  next()
})

router.afterEach((to) => {
  const title = to.meta && to.meta.title
  document.title = title ? `${title} · 同窗书管理后台` : '同窗书 · 管理后台'
})

export default router

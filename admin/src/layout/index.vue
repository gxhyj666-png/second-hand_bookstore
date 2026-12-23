<template>
  <el-container class="layout">
    <!-- 桌面端侧边栏 -->
    <el-aside v-if="!isMobile" :width="collapsed ? '64px' : '220px'" class="layout-aside">
      <div class="logo">
        <div class="logo-mark">书</div>
        <div v-show="!collapsed" class="logo-text">
          <strong>同窗书</strong>
          <span>校园教材循环平台</span>
        </div>
      </div>
      <el-menu
        :default-active="activeMenu"
        :collapse="collapsed"
        :collapse-transition="false"
        router
        class="layout-menu"
        background-color="#10231b"
        text-color="#b9c3d6"
        active-text-color="#ffffff"
      >
        <template v-for="item in menus" :key="item.path">
          <el-sub-menu v-if="item.children && item.children.length" :index="item.path">
            <template #title>
              <el-icon><component :is="item.icon" /></el-icon>
              <span>{{ item.title }}</span>
            </template>
            <el-menu-item v-for="child in item.children" :key="child.path" :index="child.path">
              <el-icon><component :is="child.icon" /></el-icon>
              <template #title>{{ child.title }}</template>
            </el-menu-item>
          </el-sub-menu>
          <el-menu-item v-else :index="item.path">
            <el-icon><component :is="item.icon" /></el-icon>
            <template #title>{{ item.title }}</template>
          </el-menu-item>
        </template>
      </el-menu>
      <div v-show="!collapsed" class="aside-footer">v1.0 · 毕业设计演示</div>
    </el-aside>

    <!-- 移动端抽屉导航 -->
    <el-drawer
      v-model="drawerOpen"
      direction="ltr"
      size="240px"
      :with-header="false"
      class="mobile-nav-drawer"
    >
      <div class="logo">
        <div class="logo-mark">书</div>
        <div class="logo-text">
          <strong>同窗书</strong>
          <span>校园教材循环平台</span>
        </div>
      </div>
      <el-menu
        :default-active="activeMenu"
        :collapse="false"
        :collapse-transition="false"
        router
        class="layout-menu"
        background-color="#10231b"
        text-color="#b9c3d6"
        active-text-color="#ffffff"
      >
        <template v-for="item in menus" :key="`m-${item.path}`">
          <el-sub-menu v-if="item.children && item.children.length" :index="item.path">
            <template #title>
              <el-icon><component :is="item.icon" /></el-icon>
              <span>{{ item.title }}</span>
            </template>
            <el-menu-item v-for="child in item.children" :key="child.path" :index="child.path">
              <el-icon><component :is="child.icon" /></el-icon>
              <template #title>{{ child.title }}</template>
            </el-menu-item>
          </el-sub-menu>
          <el-menu-item v-else :index="item.path">
            <el-icon><component :is="item.icon" /></el-icon>
            <template #title>{{ item.title }}</template>
          </el-menu-item>
        </template>
      </el-menu>
    </el-drawer>

    <el-container>
      <el-header class="layout-header">
        <div class="header-left">
          <el-button
            v-if="isMobile"
            text
            class="collapse-btn"
            aria-label="打开导航菜单"
            @click="drawerOpen = true"
          >
            <el-icon :size="20"><component :is="'Expand'" /></el-icon>
          </el-button>
          <el-button v-else text class="collapse-btn" @click="collapsed = !collapsed">
            <el-icon :size="18"><component :is="collapsed ? 'Expand' : 'Fold'" /></el-icon>
          </el-button>
          <el-breadcrumb separator="/" class="layout-breadcrumb">
            <el-breadcrumb-item :to="{ path: userStore.isAcademic && !userStore.isAdmin ? '/academic/overview' : '/dashboard' }">
            首页
          </el-breadcrumb-item>
            <el-breadcrumb-item v-if="currentTitle">{{ currentTitle }}</el-breadcrumb-item>
          </el-breadcrumb>
        </div>
        <div class="header-right">
          <el-tag type="info" effect="plain" round class="role-tag">{{ userStore.roleLabel }}</el-tag>
          <el-dropdown trigger="click" @command="handleCommand">
            <span class="user-trigger">
              <el-avatar :size="30" class="user-avatar">{{ avatarText }}</el-avatar>
              <span class="user-name">{{ userStore.nickname }}</span>
              <el-icon><ArrowDown /></el-icon>
            </span>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item command="profile" disabled>账号：{{ userStore.user?.nickname || '管理员' }}</el-dropdown-item>
                <el-dropdown-item divided command="logout">退出登录</el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </el-header>

      <el-main class="layout-main">
        <router-view v-slot="{ Component }">
          <component :is="Component" />
        </router-view>
      </el-main>
    </el-container>
  </el-container>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessageBox } from 'element-plus'
import { useUserStore } from '@/store/user'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()

const collapsed = ref(false)
const isMobile = ref(false)
const drawerOpen = ref(false)
let mediaQuery = null

function syncMobile() {
  const matched = mediaQuery ? mediaQuery.matches : window.innerWidth <= 768
  isMobile.value = matched
  if (!matched) drawerOpen.value = false
}

onMounted(() => {
  if (typeof window !== 'undefined' && window.matchMedia) {
    mediaQuery = window.matchMedia('(max-width: 768px)')
    syncMobile()
    mediaQuery.addEventListener?.('change', syncMobile)
  }
})

onBeforeUnmount(() => {
  mediaQuery?.removeEventListener?.('change', syncMobile)
})

watch(
  () => route.path,
  () => {
    drawerOpen.value = false
  }
)

const PLATFORM_MENUS = [
  { path: '/dashboard', title: '数据看板', icon: 'DataLine' },
  { path: '/textbook', title: '教材库', icon: 'Reading' },
  { path: '/listing', title: '商品审核', icon: 'Goods' },
  { path: '/order', title: '订单管理', icon: 'Tickets' },
  { path: '/user', title: '用户管理', icon: 'User' },
  { path: '/ticket', title: '纠纷工单', icon: 'Service' },
  { path: '/groupbuy', title: '班级接龙', icon: 'Share' },
  {
    path: '/platform',
    title: '平台管理',
    icon: 'Setting',
    children: [
      { path: '/merchants', title: '商户审核', icon: 'Shop' },
      { path: '/refunds', title: '纠纷仲裁', icon: 'Warning' },
      { path: '/upgrade-codes', title: '进阶码管理', icon: 'Key' },
      { path: '/operators', title: '运营人员', icon: 'Avatar' },
      { path: '/withdrawals', title: '提现审核', icon: 'Wallet' },
      { path: '/distributions', title: '分销明细', icon: 'Share' },
      { path: '/memberships', title: '商户会员', icon: 'Medal' },
      { path: '/promo-notes', title: '手记审核', icon: 'Document' },
      { path: '/audits', title: '内容审核', icon: 'Warning' },
      { path: '/bans', title: '封禁管理', icon: 'Lock' },
      { path: '/logs', title: '操作日志', icon: 'Tickets' },
      { path: '/basedata', title: '基础数据', icon: 'Collection' },
      { path: '/risk', title: '风控管理', icon: 'Warning' },
      { path: '/applies', title: '教务申请审批', icon: 'Stamp' }
    ]
  }
]
const ACADEMIC_MENUS = [
  {
    path: '/academic',
    title: '教务端',
    icon: 'School',
    children: [
      { path: '/academic/overview', title: '教务概览', icon: 'DataLine' },
      { path: '/academic/school-info', title: '学校信息', icon: 'OfficeBuilding' },
      { path: '/academic/grades', title: '年级管理', icon: 'Calendar' },
      { path: '/academic/finance', title: '财务收益', icon: 'TrendCharts' },
      { path: '/academic/verifies', title: '学生认证审核', icon: 'Stamp' },
      { path: '/academic/colleges', title: '院系专业', icon: 'Collection' },
      { path: '/academic/textbooks', title: '教材与课程', icon: 'Notebook' },
      { path: '/academic/orders', title: '本校成交', icon: 'Money' }
    ]
  }
]

// 教务员只看教务端；管理员两种菜单都给
const menus = computed(() => (userStore.isAcademic && !userStore.isAdmin ? ACADEMIC_MENUS : [...PLATFORM_MENUS, ...ACADEMIC_MENUS]))

const activeMenu = computed(() => route.path)
const currentTitle = computed(() => route.meta?.title || '')
const avatarText = computed(() => (userStore.nickname || '管').slice(0, 1))

async function handleCommand(command) {
  if (command !== 'logout') return
  try {
    await ElMessageBox.confirm('确定退出当前管理员账号吗？', '退出登录', {
      confirmButtonText: '退出',
      cancelButtonText: '取消',
      type: 'warning'
    })
  } catch (e) {
    return
  }
  userStore.logout()
  router.replace('/login')
}
</script>

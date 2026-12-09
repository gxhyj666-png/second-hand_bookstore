<template>
  <div class="app-shell">
    <router-view v-slot="{ Component }">
      <keep-alive :include="['HomeView']">
        <component :is="Component" />
      </keep-alive>
    </router-view>

    <van-tabbar
      v-if="showTabbar"
      class="app-tabbar"
      :model-value="activeTab"
      active-color="#1f6a4d"
      inactive-color="#9aa29c"
      safe-area-inset-bottom
      @change="onTabChange"
    >
      <van-tabbar-item icon="wap-home-o" name="/home">首页</van-tabbar-item>
      <van-tabbar-item icon="search" name="/search">找书</van-tabbar-item>
      <van-tabbar-item icon="plus" name="/publish">发布</van-tabbar-item>
      <van-tabbar-item icon="orders-o" name="/orders">订单</van-tabbar-item>
      <van-tabbar-item icon="user-o" name="/mine" :badge="unreadBadge">我的</van-tabbar-item>
    </van-tabbar>
  </div>
</template>

<script setup>
import { computed, onMounted, onUnmounted, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useUserStore } from '@/store/user'
import { useSchoolStore } from '@/store/school'

const route = useRoute()
const router = useRouter()
const store = useUserStore()
const school = useSchoolStore()

const TABS = ['/home', '/search', '/publish', '/orders', '/mine']
const showTabbar = computed(() => TABS.includes(route.path))
const activeTab = computed(() => (TABS.includes(route.path) ? route.path : '/home'))
const unreadBadge = computed(() => {
  if (!store.isLogin || !store.unread) return ''
  return store.unread > 99 ? '99+' : String(store.unread)
})

function onTabChange(name) {
  if (name !== route.path) router.push(name)
}

// 消息中心未读轮询：新订单 / 退款 / 平台通知不必等用户手动刷新才出现
const UNREAD_POLL_MS = 60000
let timer = null

function stopPolling() {
  if (timer) {
    clearInterval(timer)
    timer = null
  }
}

function startPolling() {
  stopPolling()
  if (!store.isLogin) return
  store.refreshUnread()
  timer = setInterval(() => {
    // 后台标签页不轮询，切回来时由 visibilitychange 补一次
    if (!document.hidden) store.refreshUnread()
  }, UNREAD_POLL_MS)
}

function onVisibilityChange() {
  if (!document.hidden && store.isLogin) store.refreshUnread()
}

watch(
  () => store.isLogin,
  (loggedIn) => (loggedIn ? startPolling() : stopPolling())
)

onMounted(() => {
  // 浏览学校跟着账号走：先按缓存资料对齐，再拉一次最新资料（换设备/改资料都能同步）
  school.adoptUserSchool(store.user)
  if (store.isLogin) store.fetchMe().catch(() => {})
  startPolling()
  document.addEventListener('visibilitychange', onVisibilityChange)
})

onUnmounted(() => {
  stopPolling()
  document.removeEventListener('visibilitychange', onVisibilityChange)
})
</script>

<style scoped>
.app-shell {
  min-height: 100vh;
  padding-bottom: env(safe-area-inset-bottom, 0);
}

.app-tabbar :deep(.van-tabbar-item) {
  padding-top: 4px;
}

.app-tabbar :deep(.van-tabbar-item__icon) {
  font-size: 22px;
  margin-bottom: 2px;
}

.app-tabbar :deep(.van-tabbar-item--active .van-tabbar-item__icon) {
  transform: translateY(-1px);
  transition: transform 0.18s ease;
}

/* 中间「发布」做成凸起的品牌色按钮，和次要 tab 拉开层级 */
.app-tabbar :deep(.van-tabbar-item:nth-child(3) .van-tabbar-item__icon) {
  width: 36px;
  height: 36px;
  margin-top: -12px;
  margin-bottom: 2px;
  display: grid;
  place-items: center;
  border-radius: 50%;
  color: #fff;
  background: linear-gradient(135deg, var(--brand-2), var(--brand));
  box-shadow: 0 8px 18px -8px rgba(31, 106, 77, 0.9);
  font-size: 20px;
}

.app-tabbar :deep(.van-tabbar-item:nth-child(3) .van-tabbar-item__text) {
  margin-top: 2px;
}

.app-tabbar :deep(.van-tabbar-item__badge) {
  box-shadow: 0 0 0 2px #fff;
}
</style>

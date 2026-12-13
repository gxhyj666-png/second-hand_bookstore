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
      <van-tabbar-item icon="orders-o" name="/orders" :badge="orderBadge">订单</van-tabbar-item>
      <van-tabbar-item icon="plus" name="/publish">发布</van-tabbar-item>
      <van-tabbar-item icon="chat-o" name="/messages" :badge="messageBadge">消息</van-tabbar-item>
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

const TABS = ['/home', '/orders', '/publish', '/messages', '/mine']
const showTabbar = computed(() => TABS.includes(route.path))
const activeTab = computed(() => (TABS.includes(route.path) ? route.path : '/home'))
const badgeText = (n) => (n > 0 ? (n > 99 ? '99+' : String(n)) : '')
const unreadBadge = computed(() => (store.isLogin ? badgeText(store.unread) : ''))
/** 消息 = 私信未读 + 通知未读，任意一边有新内容就在右上角出数字 */
const messageBadge = computed(() => (store.isLogin ? badgeText(store.msgUnread + store.unread) : ''))
/** 订单 = 我买到的 + 我卖出的进行中订单数 */
const orderBadge = computed(() => (store.isLogin ? badgeText(store.orderAction) : ''))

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

function refreshAll() {
  store.refreshUnread()
  store.refreshBadges()
}

function startPolling() {
  stopPolling()
  if (!store.isLogin) return
  refreshAll()
  timer = setInterval(() => {
    // 后台标签页不轮询，切回来时由 visibilitychange 补一次
    if (!document.hidden) refreshAll()
  }, UNREAD_POLL_MS)
}

function onVisibilityChange() {
  if (!document.hidden && store.isLogin) refreshAll()
}

watch(
  () => store.isLogin,
  (loggedIn) => (loggedIn ? startPolling() : stopPolling())
)

// 进到消息 / 订单页时立刻刷新一次，看完内容后角标不用等 60 秒轮询才消失
watch(
  () => route.path,
  (path) => {
    if (store.isLogin && (path === '/orders' || path === '/messages')) refreshAll()
  }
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

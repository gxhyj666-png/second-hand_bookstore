<template>
  <div class="app-shell">
    <router-view v-slot="{ Component }">
      <keep-alive :include="['HomeView']">
        <component :is="Component" />
      </keep-alive>
    </router-view>

    <van-tabbar
      v-if="showTabbar"
      :model-value="activeTab"
      active-color="#2f7d5a"
      inactive-color="#9aa0a6"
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

const route = useRoute()
const router = useRouter()
const store = useUserStore()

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
</style>

<template>
  <nav class="mch-tabbar">
    <router-link
      v-for="t in tabs"
      :key="t.path"
      :to="t.path"
      class="tab"
      :class="{ active: isActive(t) }"
    >
      <span class="icon-wrap">
        <van-icon :name="t.icon" size="20" />
        <em v-if="t.badge" class="badge">{{ t.badge }}</em>
      </span>
      <span>{{ t.text }}</span>
    </router-link>
  </nav>
</template>

<script setup>
import { computed, onMounted } from 'vue'
import { useRoute } from 'vue-router'
import { useUserStore } from '@/store/user'

const route = useRoute()
const store = useUserStore()

const badgeText = (n) => (n > 0 ? (n > 99 ? '99+' : String(n)) : '')

const tabs = computed(() => [
  { text: '工作台', icon: 'wap-home-o', path: '/merchant/workbench', prefix: '/merchant/workbench' },
  { text: '商品', icon: 'goods-collect-o', path: '/merchant/listings', prefix: '/merchant/listings' },
  {
    text: '订单',
    icon: 'orders-o',
    path: '/merchant/orders',
    prefix: '/merchant/orders',
    badge: badgeText(store.merchantOrderAction)
  },
  {
    text: '消息',
    icon: 'chat-o',
    path: '/messages',
    prefix: '/messages',
    badge: badgeText(store.msgUnread + store.unread)
  },
  { text: '结算', icon: 'balance-o', path: '/merchant/settlements', prefix: '/merchant/settlements' }
])

onMounted(() => store.refreshBadges())

function isActive(t) {
  const p = route.path
  if (t.prefix === '/shop/') return p.startsWith('/shop/')
  return p === t.path || p.startsWith(`${t.prefix}/`)
}
</script>

<style scoped>
.mch-tabbar {
  position: fixed;
  left: 0;
  right: 0;
  bottom: 0;
  z-index: 20;
  display: flex;
  background: rgba(255, 255, 255, 0.94);
  backdrop-filter: saturate(160%) blur(14px);
  border-top: 1px solid rgba(22, 32, 28, 0.06);
  box-shadow: 0 -6px 20px -16px rgba(16, 32, 24, 0.42);
  padding-bottom: env(safe-area-inset-bottom);
}
.tab {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 3px;
  padding: 8px 0 7px;
  font-size: 11px;
  color: #9aa29c;
  text-decoration: none;
  transition: color 0.15s ease;
}
.tab :deep(.van-icon) {
  font-size: 21px;
}
.icon-wrap {
  position: relative;
  display: inline-flex;
  line-height: 0;
}
.badge {
  position: absolute;
  top: -6px;
  right: -12px;
  min-width: 16px;
  height: 16px;
  padding: 0 4px;
  border-radius: 999px;
  background: var(--accent);
  color: #fff;
  font-size: 10px;
  line-height: 16px;
  text-align: center;
  font-style: normal;
  box-shadow: 0 0 0 2px #fff;
}
.tab.active {
  color: var(--brand);
  font-weight: 700;
}
.tab.active :deep(.van-icon) {
  transform: translateY(-1px);
}
</style>
<template>
  <div class="page chat-page">
    <van-nav-bar :title="title" left-arrow fixed placeholder safe-area-inset-top @click-left="router.back()" />

    <div ref="bodyRef" class="chat-body">
      <div v-if="loading && !messages.length" class="loading-wrap">
        <van-loading size="20">加载消息中</van-loading>
      </div>

      <EmptyState
        v-else-if="!messages.length"
        text="还没有消息，先打个招呼、约个时间吧"
        icon="💬"
      />

      <div v-for="m in messages" :key="m.id" class="msg" :class="{ mine: isMine(m) }">
        <div class="bubble" :class="{ card: isCard(m) }">
          <template v-if="isCard(m)">
            <div class="card-head">
              <van-icon :name="cardIcon(m)" size="15" />
              <strong>{{ cardTitle(m) }}</strong>
            </div>
            <p class="card-text">{{ m.content || '点击查看详情' }}</p>
            <p v-if="m.refId && isRefCard(m)" class="card-ref">关联单号 #{{ m.refId }}</p>
          </template>
          <p v-else class="text">{{ m.content }}</p>
        </div>
        <div
          v-if="riskLevel(m)"
          class="risk-tip"
          :class="riskLevel(m) === 'HIGH' ? 'high' : 'mid'"
        >
          <van-icon name="warning-o" size="12" />
          <span>{{ riskText(m) }}</span>
        </div>
        <span class="msg-time">{{ relTime(m.createdAt) }}</span>
      </div>
    </div>

    <div class="composer">
      <p class="composer-tip">请勿在聊天中留联系方式，平台会脱敏并提示风险</p>
      <div class="composer-inner">
        <van-field
          v-model="draft"
          class="input"
          type="textarea"
          rows="1"
          autosize
          maxlength="500"
          placeholder="输入消息…"
          @keyup.enter.exact.prevent="send"
        />
        <van-button
          round
          type="primary"
          size="small"
          :loading="sending"
          :disabled="!draft.trim()"
          @click="send"
        >
          发送
        </van-button>
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { showToast } from 'vant'
import { conversationApi } from '@/api'
import { relTime } from '@/utils/format'
import { useUserStore } from '@/store/user'
import EmptyState from '@/components/EmptyState.vue'

const route = useRoute()
const router = useRouter()
const store = useUserStore()

const conversationId = String(route.params.id || '')
const listingId = route.query.listingId || ''
const title = computed(() => String(route.query.name || '聊天'))

const messages = ref([])
const loading = ref(false)
const sending = ref(false)
const draft = ref('')
const bodyRef = ref(null)
let timer = null
let polling = false

const lastId = computed(() => {
  if (!messages.value.length) return 0
  return messages.value.reduce((max, m) => Math.max(max, Number(m.id) || 0), 0)
})

function isMine(m) {
  return Number(m.senderId) === Number(store.userId)
}

function isCard(m) {
  return ['MEET_CARD', 'REFUND_CARD', 'SIGN_CARD', 'LISTING_CARD', 'ORDER_CARD'].includes(m.msgType)
}

/** 只有约见/退款/签到卡片显示「关联单号」，商品/订单信息卡已经在正文里写清楚了。 */
function isRefCard(m) {
  return ['MEET_CARD', 'REFUND_CARD', 'SIGN_CARD'].includes(m.msgType)
}

function cardTitle(m) {
  return {
    MEET_CARD: '约见卡片',
    REFUND_CARD: '退款卡片',
    SIGN_CARD: '签到卡片',
    LISTING_CARD: '商品信息',
    ORDER_CARD: '订单信息'
  }[m.msgType] || '卡片消息'
}

function cardIcon(m) {
  return {
    MEET_CARD: 'calendar-o',
    REFUND_CARD: 'refund-o',
    SIGN_CARD: 'passed',
    LISTING_CARD: 'bookmark-o',
    ORDER_CARD: 'orders-o'
  }[m.msgType] || 'card'
}

/** 私信风控级别：只对 MID/HIGH 显示风险提示（自己发的也展示，刷新后仍可见） */
function riskLevel(m) {
  const lv = String(m?.riskLevel || '').toUpperCase()
  return lv === 'HIGH' ? 'HIGH' : lv === 'MID' ? 'MID' : ''
}

function riskText(m) {
  const base = '平台已对联系方式做脱敏处理，请勿脱离平台交易，私下交易无维权凭据'
  return riskLevel(m) === 'HIGH' ? `高风险提醒：${base}` : base
}

async function scrollToBottom() {
  await nextTick()
  const el = bodyRef.value
  if (el) el.scrollTop = el.scrollHeight
}

async function fetchMessages(afterId = 0, replace = false) {
  const list = await conversationApi.messages(conversationId, afterId)
  const incoming = Array.isArray(list) ? list : list?.records || []
  if (replace) {
    messages.value = incoming
  } else {
    const known = new Set(messages.value.map((m) => Number(m.id)))
    messages.value = messages.value.concat(incoming.filter((m) => !known.has(Number(m.id))))
  }
  if (incoming.length) scrollToBottom()
}

async function init() {
  loading.value = true
  try {
    await fetchMessages(0, true)
  } catch {
    // 请求层已经提示
  } finally {
    loading.value = false
  }
  timer = setInterval(async () => {
    if (polling || document.hidden) return
    polling = true
    try {
      await fetchMessages(lastId.value, false)
    } catch {
      // 轮询失败静默重试，不打断输入
    } finally {
      polling = false
    }
  }, 5000)
}

async function send() {
  const text = draft.value.trim()
  if (!text || sending.value) return
  sending.value = true
  try {
    const msg = await conversationApi.send(conversationId, { type: 'TEXT', content: text, extra: null })
    if (msg?.id) messages.value.push(msg)
    draft.value = ''
    scrollToBottom()
  } catch {
    // 请求层已经提示，保留输入
  } finally {
    sending.value = false
  }
}

function goListing() {
  if (listingId) router.push(`/listing/${listingId}`)
}

onMounted(init)
onBeforeUnmount(() => {
  if (timer) clearInterval(timer)
  timer = null
})
</script>

<style scoped>
.chat-page {
  background: var(--bg);
  padding-bottom: 112px;
}
.chat-body {
  max-width: 1120px;
  margin: 0 auto;
  padding: 14px 12px 20px;
  min-height: calc(100vh - 160px);
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.loading-wrap {
  padding: 40px 0;
  display: grid;
  place-items: center;
}
.msg {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  max-width: 80%;
}
.msg.mine {
  align-self: flex-end;
  align-items: flex-end;
}
.bubble {
  background: #fff;
  border-radius: 12px 12px 12px 4px;
  padding: 9px 12px;
  box-shadow: var(--shadow);
  color: var(--ink);
}
.msg.mine .bubble {
  background: var(--brand);
  color: #fff;
  border-radius: 12px 12px 4px 12px;
}
.text {
  margin: 0;
  font-size: 14px;
  line-height: 1.55;
  white-space: pre-wrap;
  word-break: break-word;
}
.bubble.card {
  min-width: 210px;
  background: #fff;
  border: 1px solid var(--brand);
  color: var(--ink);
}
.msg.mine .bubble.card {
  background: #fff;
  color: var(--ink);
}
.card-head {
  display: flex;
  align-items: center;
  gap: 4px;
  color: var(--brand);
  font-size: 13px;
}
.card-text {
  margin: 6px 0 0;
  font-size: 13px;
  line-height: 1.5;
  white-space: pre-wrap;
  word-break: break-word;
}
.card-ref {
  margin: 6px 0 0;
  font-size: 11px;
  color: var(--muted);
}
.msg-time {
  font-size: 10px;
  color: var(--muted);
  margin-top: 3px;
}
.risk-tip {
  display: flex;
  align-items: flex-start;
  gap: 4px;
  max-width: 100%;
  margin-top: 4px;
  padding: 4px 8px;
  border-radius: 8px;
  font-size: 10px;
  line-height: 1.45;
  text-align: left;
  word-break: break-word;
  background: #fff7e6;
  color: #b26a00;
  border: 1px solid #ffe4b5;
}
.risk-tip :deep(.van-icon) {
  flex: none;
  margin-top: 1px;
}
.risk-tip.high {
  background: #fff1f0;
  color: #cf1322;
  border-color: #ffccc7;
  font-weight: 600;
}
.composer {
  position: fixed;
  left: 0;
  right: 0;
  bottom: 0;
  background: #fff;
  border-top: 1px solid var(--line);
  padding: 8px 12px calc(8px + env(safe-area-inset-bottom, 0px));
  z-index: 20;
}
.composer-tip {
  max-width: 1120px;
  margin: 0 auto 6px;
  font-size: 11px;
  line-height: 1.4;
  color: var(--muted);
}
.composer-inner {
  max-width: 1120px;
  margin: 0 auto;
  display: flex;
  align-items: flex-end;
  gap: 8px;
}
.input {
  flex: 1;
  background: var(--bg);
  border-radius: 18px;
  padding: 4px 12px;
}
.input :deep(.van-field__control) {
  max-height: 92px;
}
</style>

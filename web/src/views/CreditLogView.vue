<template>
  <div class="page credit-page">
    <van-nav-bar title="信用记录" left-arrow fixed placeholder safe-area-inset-top @click-left="router.back()" />

    <div class="container">
      <section class="score-card">
        <p class="label">当前信用分</p>
        <strong class="score">{{ store.creditScore }}</strong>
        <p class="desc">
          按时履约、完成交易会提升信用分；被取消或产生纠纷会影响信用分。100 分为初始分。
        </p>
      </section>

      <h2 class="section-title">变动明细</h2>

      <van-list
        v-model:loading="loading"
        :finished="finished"
        :finished-text="logs.length ? '没有更多记录了' : ''"
        :immediate-check="false"
        @load="loadMore"
      >
        <div v-for="(log, idx) in logs" :key="log.id || idx" class="card log">
          <div class="between">
            <strong class="reason">{{ reasonText(log.reason) }}</strong>
            <span class="change" :class="changeTone(log.changeVal)">{{ changeText(log.changeVal) }}</span>
          </div>
          <div class="between foot">
            <span class="muted">{{ shortDate(log.createdAt) }}</span>
            <span class="muted">变动后 {{ log.scoreAfter ?? '--' }} 分</span>
          </div>
        </div>

        <EmptyState v-if="loadedOnce && !logs.length" :text="loadError || '还没有信用变动记录'" icon="📈">
          <van-button v-if="loadError" size="small" round type="primary" @click="reload">重新加载</van-button>
        </EmptyState>
      </van-list>
    </div>
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { socialApi } from '@/api'
import { useUserStore } from '@/store/user'
import { shortDate } from '@/utils/format'
import EmptyState from '@/components/EmptyState.vue'

const router = useRouter()
const store = useUserStore()

const PAGE_SIZE = 15
const logs = ref([])
const page = ref(1)
const loading = ref(false)
const finished = ref(false)
const loadedOnce = ref(false)
const loadError = ref('')

const recordsOf = (res) => (Array.isArray(res) ? res : res?.records || [])

const REASON_TEXT = {
  DEAL_DONE: '完成一笔交易',
  REVIEW_GOOD: '收到好评',
  REVIEW_BAD: '收到差评',
  CANCEL_BY_BUYER: '买家取消订单',
  CANCEL_BY_SELLER: '卖家取消订单',
  NO_SHOW: '爽约未到场',
  REFUND_AGREED: '同意买家退款',
  SELLER_FAULT: '仲裁判定卖家责任',
  ARBITRATION_WIN: '仲裁胜诉',
  REGISTER: '完成注册',
  ID_VERIFIED: '完成实名认证',
  STUDENT_VERIFIED: '完成学生认证',
}

function reasonText(reason) {
  if (!reason) return '信用分变动'
  return REASON_TEXT[reason] || reason
}

function changeText(val) {
  const n = Number(val) || 0
  return n > 0 ? `+${n}` : String(n)
}

function changeTone(val) {
  const n = Number(val) || 0
  if (n > 0) return 'up'
  if (n < 0) return 'down'
  return ''
}

async function fetchPage(reset) {
  if (reset) {
    page.value = 1
    finished.value = false
    loadError.value = ''
  }
  loading.value = true
  try {
    const res = await socialApi.myCredit({ page: page.value, size: PAGE_SIZE })
    const records = recordsOf(res)
    logs.value = reset ? records : logs.value.concat(records)
    finished.value = records.length < PAGE_SIZE
    page.value += 1
    loadedOnce.value = true
  } catch {
    finished.value = true
    loadError.value = '信用记录加载失败，请稍后重试'
    loadedOnce.value = true
  } finally {
    loading.value = false
  }
}

function loadMore() {
  fetchPage(false)
}

function reload() {
  logs.value = []
  loadedOnce.value = false
  fetchPage(true)
}

onMounted(async () => {
  fetchPage(true)
  // 头部用 store 里的分数，进入页面时顺带刷新一次
  store.fetchMe().catch(() => {})
})
</script>

<style scoped>
.credit-page {
  background: var(--bg);
}
.score-card {
  position: relative;
  overflow: hidden;
  margin-top: 12px;
  border-radius: var(--radius-lg);
  padding: 20px 18px;
  background:
    radial-gradient(120% 90% at 92% -20%, rgba(255, 255, 255, 0.22) 0%, rgba(255, 255, 255, 0) 62%),
    linear-gradient(150deg, #1e6448 0%, #2b7b5a 58%, #46a17a 100%);
  color: #fff;
  box-shadow: var(--shadow-lg);
}
.score-card::after {
  content: "";
  position: absolute;
  width: 150px;
  height: 150px;
  right: -56px;
  top: -66px;
  border-radius: 50%;
  border: 1px solid rgba(255, 255, 255, 0.2);
  pointer-events: none;
}
.score-card .label {
  margin: 0;
  font-size: 12px;
  opacity: 0.85;
}
.score {
  display: block;
  font-size: 40px;
  font-weight: 800;
  line-height: 1.2;
  margin: 2px 0 6px;
}
.score-card .desc {
  margin: 0;
  font-size: 11px;
  line-height: 1.6;
  opacity: 0.86;
}
.section-title {
  margin: 18px 2px 10px;
  font-size: 15px;
}
.log {
  margin-bottom: 10px;
  box-shadow: var(--shadow);
}
.reason {
  font-size: 13px;
  font-weight: 600;
}
.change {
  font-size: 16px;
  font-weight: 800;
  flex: none;
  color: var(--ink-2);
}
.change.up {
  color: var(--brand);
}
.change.down {
  color: var(--accent);
}
.foot {
  margin-top: 6px;
  font-size: 11px;
}
</style>

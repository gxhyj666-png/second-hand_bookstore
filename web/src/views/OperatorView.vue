<template>
  <div class="page operator-page">
    <van-nav-bar title="运营中心" left-arrow fixed placeholder safe-area-inset-top @click-left="router.back()" />

    <div class="container">
      <div v-if="!isOperator" class="card">
        <EmptyState text="运营中心需要运营身份。用平台下发的进阶码在「我的 → 进阶运营」升级后，这里会显示推广码、下线与提成。" icon="🛡️">
          <van-button size="small" round type="primary" class="guard-btn" @click="router.push('/upgrade')">去进阶运营</van-button>
          <van-button size="small" round plain type="primary" class="guard-btn" @click="router.push('/mine')">返回我的</van-button>
        </EmptyState>
      </div>
      <template v-else>
      <section class="card promo-card">
        <div class="between">
          <span class="muted">我的推广码</span>
          <span class="tag info">OPERATOR</span>
        </div>
        <div class="promo-code">{{ overview.promoCode || '—' }}</div>
        <div class="promo-actions">
          <van-button size="small" round plain type="primary" @click="copyCode">复制推广码</van-button>
          <van-button size="small" round plain @click="copyLink">复制推广链接</van-button>
        </div>
        <p class="muted tip-line">把推广码或链接发给同学，对方用手机号验证码登录（未注册会自动建号）时确认绑定，就会成为你的下线，每笔成交给你记 1%。</p>
      </section>

      <section class="grid metrics">
        <div class="metric">
          <span class="muted">下线人数</span>
          <strong>{{ overview.inviteeCount || 0 }}</strong>
        </div>
        <div class="metric">
          <span class="muted">下线成交</span>
          <strong>{{ overview.orderCount || 0 }}</strong>
        </div>
        <div class="metric">
          <span class="muted">下线 GMV</span>
          <strong>{{ money(overview.gmv || 0) }}</strong>
        </div>
        <div class="metric">
          <span class="muted">累计提成</span>
          <strong>{{ money(overview.commissionTotal || 0) }}</strong>
        </div>
        <div class="metric">
          <span class="muted">拉新奖励</span>
          <strong>{{ money(overview.rewardTotal || 0) }}</strong>
        </div>
        <div class="metric">
          <span class="muted">合计收益</span>
          <strong>{{ money(overview.earningsTotal || 0) }}</strong>
        </div>
        <div class="metric">
          <span class="muted">待结算</span>
          <strong class="warn-text">{{ money(overview.earningsPending || 0) }}</strong>
        </div>
        <div class="metric">
          <span class="muted">已结算</span>
          <strong>{{ money(settledTotal) }}</strong>
        </div>
      </section>

      <section class="card income-card">
        <div class="income-head">
          <strong>收入趋势</strong>
          <div class="chips inline">
            <span class="chip" :class="{ on: earningsGranularity === 'week' }" @click="pickGranularity('week')">按周</span>
            <span class="chip" :class="{ on: earningsGranularity === 'month' }" @click="pickGranularity('month')">按月</span>
          </div>
        </div>
        <p class="muted small income-sum">
          近 {{ earnings.count || 0 }} {{ earningsGranularity === 'month' ? '个月' : '周' }}合计
          <strong class="amount">{{ money(earnings.totals?.total || 0) }}</strong>
          （提成 {{ money(earnings.totals?.commission || 0) }} + 拉新奖励 {{ money(earnings.totals?.reward || 0) }}），
          新增下线 {{ earnings.totals?.invitees || 0 }} 人
        </p>
        <div class="bars">
          <p v-if="!(earnings.buckets || []).length" class="muted empty">暂无收入记录，下线成交或有人通过你的链接登录后就会出现在这里。</p>
          <div v-for="b in earnings.buckets || []" :key="b.key" class="bar-row">
            <span class="bar-label muted small">{{ b.label }}</span>
            <div class="bar-track">
              <div class="bar-fill" :style="{ width: barWidth(b.total) }"></div>
            </div>
            <span class="bar-value">
              {{ money(b.total) }}
              <em class="muted small">提 {{ money(b.commission) }} · 奖 {{ money(b.reward) }} · 增 {{ b.invitees }}</em>
            </span>
          </div>
        </div>
      </section>

      <van-tabs v-model:active="tab" shrink @change="loadTab">
        <van-tab title="下线">
          <div class="list">
            <p v-if="!invitees.length" class="muted empty">还没有下线，先推广起来吧。</p>
            <div v-for="u in invitees" :key="u.userId" class="row">
              <div class="row-main">
                <strong>{{ u.nickname }}</strong>
                <span class="muted small">{{ u.phone }} · {{ u.college || '未填写学院' }}</span>
              </div>
              <div class="row-side">
                <span>{{ u.orderCount }} 单</span>
                <span class="muted small">{{ money(u.gmv || 0) }}</span>
              </div>
            </div>
          </div>
        </van-tab>

        <van-tab title="拉新奖励">
          <div class="chips">
            <span
              v-for="opt in COMMISSION_TABS"
              :key="opt.value"
              class="chip"
              :class="{ on: rewardStatus === opt.value }"
              @click="pickRewardStatus(opt.value)"
            >{{ opt.label }}</span>
          </div>
          <div class="list">
            <p v-if="!rewards.length" class="muted empty">暂无拉新奖励：从你的推广链接进来并完成登录的人，每人计 0.1 元。</p>
            <div v-for="r in rewards" :key="r.id" class="row">
              <div class="row-main">
                <strong>新用户 #{{ r.inviteeId }}</strong>
                <span class="muted small">{{ shortDate(r.createdAt) }}</span>
              </div>
              <div class="row-side">
                <span class="amount">{{ money(r.amount) }}</span>
                <span class="tag" :class="r.status === 'SETTLED' ? 'done' : r.status === 'CANCELLED' ? 'muted' : 'warn'">
                  {{ COMMISSION_STATUS[r.status] || r.status }}
                </span>
              </div>
            </div>
          </div>
        </van-tab>

        <van-tab title="提成明细">
          <div class="chips">
            <span
              v-for="opt in COMMISSION_TABS"
              :key="opt.value"
              class="chip"
              :class="{ on: commissionStatus === opt.value }"
              @click="pickCommissionStatus(opt.value)"
            >{{ opt.label }}</span>
          </div>
          <div class="list">
            <p v-if="!commissions.length" class="muted empty">暂无提成，下线完成交易后自动计提。</p>
            <div v-for="c in commissions" :key="c.id" class="row">
              <div class="row-main">
                <strong>{{ c.orderNo }}</strong>
                <span class="muted small">成交 {{ money(c.orderAmount) }} · 比例 {{ (Number(c.rate) * 100).toFixed(2) }}%</span>
              </div>
              <div class="row-side">
                <span class="amount">{{ money(c.amount) }}</span>
                <span class="tag" :class="c.status === 'SETTLED' ? 'done' : c.status === 'CANCELLED' ? 'muted' : 'warn'">
                  {{ COMMISSION_STATUS[c.status] || c.status }}
                </span>
              </div>
            </div>
          </div>
        </van-tab>

        <van-tab title="投诉处理">
          <div class="list">
            <p v-if="!complaints.length" class="muted empty">暂无待处理投诉。</p>
            <div v-for="t in complaints" :key="t.id" class="row block">
              <div class="between">
                <strong>{{ t.title || '交易投诉' }}</strong>
                <span class="tag warn">{{ t.status }}</span>
              </div>
              <p class="muted small">{{ t.description }}</p>
              <van-button size="mini" round type="primary" @click="resolveComplaint(t)">标记已协调</van-button>
            </div>
          </div>
        </van-tab>

        <van-tab title="线下认证">
          <div class="list">
            <p v-if="!offlineList.length" class="muted empty">暂无待核实材料。</p>
            <div v-for="v in offlineList" :key="v.id" class="row block">
              <div class="between">
                <strong>{{ VERIFY_TYPE[v.verifyType] || v.verifyType }}</strong>
                <span class="tag warn">{{ v.status }}</span>
              </div>
              <p class="muted small">{{ v.applicantNote || '用户已提交材料' }}</p>
              <div class="offline-actions">
                <van-button size="mini" round plain type="danger" @click="reviewOffline(v, false)">不通过</van-button>
                <van-button size="mini" round type="primary" @click="reviewOffline(v, true)">核验通过</van-button>
              </div>
            </div>
          </div>
        </van-tab>
      </van-tabs>
      </template>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { showConfirmDialog, showToast } from 'vant'
import { operatorApi } from '@/api'
import { money, shortDate } from '@/utils/format'
import { useUserStore } from '@/store/user'
import EmptyState from '@/components/EmptyState.vue'

const router = useRouter()
const store = useUserStore()
const isOperator = computed(() => store.hasRole('OPERATOR'))
const tab = ref(0)
const overview = ref({})
const invitees = ref([])
const commissions = ref([])
const rewards = ref([])
const complaints = ref([])
const offlineList = ref([])

const COMMISSION_STATUS = { PENDING: '待结算', SETTLED: '已结算', CANCELLED: '已取消' }
const COMMISSION_TABS = [
  { label: '全部', value: '' },
  { label: '待结算', value: 'PENDING' },
  { label: '已结算', value: 'SETTLED' }
]
const commissionStatus = ref('')
const rewardStatus = ref('')
const earnings = ref({})
const earningsGranularity = ref('week')
const maxBucket = computed(() =>
  Math.max(1, ...(earnings.value.buckets || []).map((b) => Number(b.total || 0)))
)
const barWidth = (v) => `${Math.round((Number(v || 0) / maxBucket.value) * 100)}%`
const settledTotal = computed(() => Number(overview.value.commissionSettled || 0) + Number(overview.value.rewardSettled || 0))
const VERIFY_TYPE = { ID_CARD: '身份证核实', STUDENT: '学生证核实', MERCHANT: '商户资质核实' }

const recordsOf = (res) => (Array.isArray(res) ? res : res?.records || [])

async function loadOverview() {
  try {
    overview.value = (await operatorApi.overview()) || {}
  } catch {
    // 请求层已经提示
  }
}

async function loadInvitees() {
  invitees.value = recordsOf(await operatorApi.invitees({ page: 1, size: 50 }))
}

async function loadEarnings() {
  try {
    earnings.value = (await operatorApi.earnings({ granularity: earningsGranularity.value })) || {}
  } catch {
    // 请求层已经提示
  }
}

function pickGranularity(g) {
  if (earningsGranularity.value === g) return
  earningsGranularity.value = g
  loadEarnings()
}

async function loadCommissions() {
  const params = { page: 1, size: 50 }
  if (commissionStatus.value) params.status = commissionStatus.value
  commissions.value = recordsOf(await operatorApi.commissions(params))
}

function pickCommissionStatus(value) {
  if (commissionStatus.value === value) return
  commissionStatus.value = value
  loadCommissions()
}

async function loadRewards() {
  const params = { page: 1, size: 50 }
  if (rewardStatus.value) params.status = rewardStatus.value
  rewards.value = recordsOf(await operatorApi.rewards(params))
}

function pickRewardStatus(value) {
  if (rewardStatus.value === value) return
  rewardStatus.value = value
  loadRewards()
}

async function loadComplaints() {
  complaints.value = recordsOf(await operatorApi.complaints({ page: 1, size: 50 }))
}

async function loadOffline() {
  offlineList.value = recordsOf(await operatorApi.offlineVerifies({ page: 1, size: 50 }))
}

function loadTab() {
  const loaders = [loadInvitees, loadRewards, loadCommissions, loadComplaints, loadOffline]
  loaders[tab.value]?.()
}

async function copyCode() {
  if (!overview.value.promoCode) return showToast('推广码还未生成')
  try {
    await navigator.clipboard.writeText(overview.value.promoCode)
    showToast('推广码已复制')
  } catch {
    showToast(`推广码：${overview.value.promoCode}`)
  }
}

async function copyLink() {
  // 分享链接带 promo 参数：同学打开后是「验证码登录/自动注册」页，登录成功时问一次是否绑定推广关系
  const link = `${location.origin}${location.pathname}#/login?promo=${overview.value.promoCode || ''}`
  try {
    await navigator.clipboard.writeText(link)
    showToast('推广链接已复制')
  } catch {
    showToast(link)
  }
}

async function resolveComplaint(t) {
  try {
    await showConfirmDialog({ title: '处理投诉', message: '确认已协调处理并关闭该投诉？' })
  } catch {
    return
  }
  await operatorApi.handleComplaint(t.id, { status: 'RESOLVED', result: '运营已协调处理' })
  showToast('已处理')
  loadComplaints()
}

async function reviewOffline(v, passed) {
  await operatorApi.reviewOffline(v.id, { passed, remark: passed ? '线下核验通过' : '材料不清晰' })
  showToast(passed ? '已通过' : '已驳回')
  loadOffline()
  loadOverview()
}

onMounted(() => {
  // 非运营身份不发请求，避免把 40300 抛成控制台异常（升级入口就在页面上）
  if (!isOperator.value) return
  loadOverview()
  loadInvitees()
  loadEarnings()
})
</script>

<style scoped>
.operator-page {
  padding-bottom: 40px;
}
.promo-card {
  margin-top: 12px;
  background: var(--brand-weak);
}
.promo-code {
  font-size: 26px;
  font-weight: 600;
  letter-spacing: 4px;
  color: var(--brand);
  margin: 8px 0;
}
.promo-actions {
  display: flex;
  gap: 8px;
}
.tip-line {
  margin: 10px 0 0;
  font-size: 12px;
}
.grid.metrics {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 10px;
  margin: 12px 0;
}
.metric {
  background: #fff;
  border-radius: 12px;
  padding: 12px;
  display: flex;
  flex-direction: column;
  gap: 4px;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.04);
}
.metric strong {
  font-size: 18px;
  color: var(--ink);
}
.list {
  padding: 4px 0;
}
.row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 12px 0;
  border-bottom: 1px solid var(--line);
}
.row.block {
  display: block;
}
.row-main {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}
.row-side {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 2px;
  white-space: nowrap;
}
.small {
  font-size: 12px;
}
.empty {
  padding: 24px 0;
  text-align: center;
  font-size: 13px;
}
.offline-actions {
  display: flex;
  gap: 8px;
  justify-content: flex-end;
  margin-top: 8px;
}
.amount {
  color: var(--brand);
  font-weight: 600;
}
.warn-text {
  color: #c9761a;
}
.chips {
  display: flex;
  gap: 8px;
  padding: 10px 0 2px;
}
.chip {
  padding: 5px 12px;
  border-radius: 999px;
  background: #eef2ef;
  color: var(--ink-2);
  font-size: 12px;
  cursor: pointer;
}
.chip.on {
  background: var(--brand-weak);
  color: var(--brand);
  font-weight: 600;
}
.income-card {
  margin-top: 12px;
}
.income-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}
.chips.inline {
  padding: 0;
}
.income-sum {
  margin: 8px 0 4px;
  line-height: 1.6;
}
.bars {
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin-top: 6px;
}
.bar-row {
  display: flex;
  align-items: center;
  gap: 10px;
}
.bar-label {
  flex: 0 0 92px;
  text-align: right;
}
.bar-track {
  flex: 1 1 auto;
  height: 8px;
  border-radius: 999px;
  background: #eef2ef;
  overflow: hidden;
}
.bar-fill {
  height: 100%;
  border-radius: 999px;
  background: var(--brand);
  min-width: 2px;
  transition: width 0.25s ease;
}
.bar-value {
  flex: 0 0 auto;
  min-width: 92px;
  text-align: right;
  font-size: 12px;
  font-weight: 600;
  color: var(--ink);
}
.bar-value em {
  display: block;
  font-style: normal;
  font-weight: 400;
  margin-top: 2px;
}
</style>

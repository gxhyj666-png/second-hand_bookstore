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
        <div v-if="promoQr.qrImage" class="qr-box">
          <img :src="promoQr.qrImage" alt="推广二维码" />
          <p class="muted small qr-tip">扫码或长按识别，登录后绑定成为你的下线</p>
        </div>
        <p v-else-if="qrHint" class="muted small qr-tip">{{ qrHint }}</p>
        <p class="muted tip-line">把推广码或链接发给同学，对方用手机号验证码登录（未注册会自动建号）时确认绑定，就会成为你的下线，每笔成交给你记 1%。</p>
      </section>

      <section class="grid metrics">
        <div class="metric">
          <span class="muted">下线人数</span>
          <strong>{{ overview.inviteeCount || 0 }}</strong>
        </div>
        <div class="metric clickable" @click="jumpPendingInvitees">
          <span class="muted">待审核下线</span>
          <strong :class="{ 'warn-text': Number(overview.pendingInvitees || 0) > 0 }">{{ overview.pendingInvitees || 0 }}</strong>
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

      <van-tabs v-model:active="tab" shrink @change="loadTab">
        <van-tab title="下线">
          <div class="chips">
            <span
              v-for="opt in INVITE_TABS"
              :key="opt.value"
              class="chip"
              :class="{ on: inviteeStatus === opt.value }"
              @click="pickInviteeStatus(opt.value)"
            >{{ opt.label }}</span>
          </div>
          <div class="list">
            <p v-if="!invitees.length" class="muted empty">{{ inviteeStatus ? '该状态下暂无下线。' : '还没有下线，先推广起来吧。' }}</p>
            <div v-for="u in invitees" :key="inviteeIdOf(u)" class="row block">
              <div class="between">
                <div class="row-main">
                  <strong>{{ u.nickname }}</strong>
                  <span class="muted small">{{ u.phone }} · {{ u.college || '未填写学院' }}</span>
                </div>
                <div class="row-side">
                  <span>{{ u.orderCount }} 单</span>
                  <span class="muted small">{{ money(u.gmv || 0) }}</span>
                </div>
              </div>
              <div class="invitee-review">
                <span class="tag" :class="INVITE_TAG[reviewStatusOf(u)] || 'muted'">
                  {{ INVITE_REVIEW_STATUS[reviewStatusOf(u)] || reviewStatusOf(u) }}
                </span>
                <span v-if="u.reviewRemark" class="muted small remark">备注：{{ u.reviewRemark }}</span>
                <span v-if="u.reviewedAt" class="muted small">审核于 {{ shortDate(u.reviewedAt) }}</span>
              </div>
              <div v-if="reviewStatusOf(u) === 'PENDING'" class="offline-actions">
                <van-button
                  size="mini"
                  round
                  plain
                  type="danger"
                  :loading="reviewingId === inviteeIdOf(u)"
                  @click="rejectInvitee(u)"
                >拒绝</van-button>
                <van-button
                  size="mini"
                  round
                  type="primary"
                  :loading="reviewingId === inviteeIdOf(u)"
                  @click="approveInvitee(u)"
                >通过</van-button>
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

        <van-tab title="提现">
          <section class="wallet-box">
            <span class="muted small">可提现余额</span>
            <strong class="wallet-available">{{ money(walletAvailable) }}</strong>
            <div class="wallet-split muted small">
              <span>总余额 {{ money(wallet.balance || 0) }}</span>
              <span>冻结 {{ money(wallet.frozen || 0) }}</span>
            </div>
          </section>

          <section class="sub-card">
            <div class="between">
              <strong>收款设置</strong>
              <span class="muted small">平台线下打款</span>
            </div>
            <p class="muted small">保存后申请提现时会自动带出对应账号；审核通过后由平台线下打款，系统只记录流水。</p>
            <van-field v-model="settingsForm.wechat" label="微信" placeholder="微信号 / 微信收款账号" maxlength="64" />
            <van-field v-model="settingsForm.alipay" label="支付宝" placeholder="支付宝账号" maxlength="64" />
            <div class="form-actions">
              <van-button size="small" round type="primary" :loading="savingSettings" @click="saveSettings">保存收款设置</van-button>
            </div>
          </section>

          <section class="sub-card">
            <strong>申请提现</strong>
            <p class="muted small">最低 10 元，提交后金额先冻结，平台线下打款后到账。</p>
            <van-field v-model="withdrawForm.amount" type="number" label="金额" placeholder="例如 20" />
            <van-field label="收款方式">
              <template #input>
                <div class="types">
                  <button
                    v-for="t in WITHDRAW_ACCOUNT_TYPES"
                    :key="t.value"
                    type="button"
                    class="type"
                    :class="{ active: withdrawForm.accountType === t.value }"
                    @click="pickAccountType(t.value)"
                  >{{ t.text }}</button>
                </div>
              </template>
            </van-field>
            <van-field v-model="withdrawForm.accountName" label="户名" placeholder="收款人真实姓名" maxlength="32" />
            <van-field v-model="withdrawForm.accountNo" label="收款账号" placeholder="微信 / 支付宝账号" maxlength="64" />
            <div class="form-actions">
              <van-button block size="small" round type="primary" :loading="submittingWithdraw" @click="submitWithdraw">提交提现申请</van-button>
            </div>
          </section>

          <section class="sub-card">
            <strong>提现记录</strong>
            <div class="chips">
              <span
                v-for="opt in WITHDRAW_TABS"
                :key="opt.value"
                class="chip"
                :class="{ on: withdrawStatus === opt.value }"
                @click="pickWithdrawStatus(opt.value)"
              >{{ opt.label }}</span>
            </div>
            <div class="list">
              <p v-if="!withdrawals.length" class="muted empty">暂无提现记录。</p>
              <div v-for="w in withdrawals" :key="w.id" class="row">
                <div class="row-main">
                  <strong class="amount">{{ money(w.amount) }}</strong>
                  <span class="muted small">{{ accountTypeText(w.accountType) }} · {{ w.accountName }} · {{ w.accountNo }}</span>
                  <span class="muted small">申请时间 {{ dateTime(w.appliedAt) }}</span>
                  <span v-if="w.remark" class="muted small remark">备注：{{ w.remark }}</span>
                </div>
                <div class="row-side">
                  <span class="tag" :class="WITHDRAW_TAG[w.status] || 'muted'">{{ WITHDRAW_STATUS[w.status] || w.status }}</span>
                </div>
              </div>
            </div>
          </section>
        </van-tab>
      </van-tabs>

      <section class="card income-card">
        <div class="income-head" @click="incomeExpanded = !incomeExpanded">
          <div class="income-title">
            <strong>收入趋势</strong>
            <span v-if="!incomeExpanded" class="muted small">
              近 {{ earnings.count || 0 }} {{ earningsGranularity === 'month' ? '个月' : '周' }}合计
              <strong class="amount">{{ money(earnings.totals?.total || 0) }}</strong>
            </span>
          </div>
          <span class="income-toggle muted small">{{ incomeExpanded ? '收起' : '展开' }} {{ incomeExpanded ? '▲' : '▼' }}</span>
        </div>
        <template v-if="incomeExpanded">
          <div class="chips inline income-granularity">
            <span class="chip" :class="{ on: earningsGranularity === 'week' }" @click="pickGranularity('week')">按周</span>
            <span class="chip" :class="{ on: earningsGranularity === 'month' }" @click="pickGranularity('month')">按月</span>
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
        </template>
      </section>
      </template>
    </div>

    <van-dialog
      v-model:show="rejectDialog.show"
      title="拒绝下线审核"
      show-cancel-button
      :before-close="onRejectClose"
    >
      <div class="reject-body">
        <p class="muted small">下线用户：{{ rejectDialog.nickname }}</p>
        <van-field
          v-model="rejectDialog.remark"
          type="textarea"
          rows="2"
          maxlength="100"
          show-word-limit
          placeholder="请填写拒绝原因（选填）"
        />
      </div>
    </van-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { showConfirmDialog, showToast } from 'vant'
import { operatorApi, walletApi } from '@/api'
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

const promoQr = ref({})
const qrHint = ref('')

const inviteeStatus = ref('')
const reviewingId = ref(null)
const rejectDialog = reactive({ show: false, inviteeId: null, nickname: '', remark: '' })

const wallet = ref({ balance: 0, frozen: 0, available: 0 })
const settingsForm = reactive({ wechat: '', alipay: '' })
const savingSettings = ref(false)
const withdrawForm = reactive({ amount: '', accountType: 'WECHAT', accountName: '', accountNo: '' })
const submittingWithdraw = ref(false)
const withdrawals = ref([])
const withdrawStatus = ref('')

const walletAvailable = computed(() => {
  const w = wallet.value || {}
  if (w.available != null) return Number(w.available) || 0
  return Number(w.balance || 0) - Number(w.frozen || 0)
})

const COMMISSION_STATUS = { PENDING: '待结算', SETTLED: '已结算', CANCELLED: '已取消' }
const COMMISSION_TABS = [
  { label: '全部', value: '' },
  { label: '待结算', value: 'PENDING' },
  { label: '已结算', value: 'SETTLED' }
]
const INVITE_REVIEW_STATUS = { PENDING: '待审核', APPROVED: '已通过', REJECTED: '已拒绝' }
const INVITE_TAG = { PENDING: 'warn', APPROVED: 'done', REJECTED: 'danger' }
const INVITE_TABS = [
  { label: '全部', value: '' },
  { label: '待审核', value: 'PENDING' },
  { label: '已通过', value: 'APPROVED' },
  { label: '已拒绝', value: 'REJECTED' }
]
const WITHDRAW_STATUS = { PENDING: '审核中', PAID: '已打款', REJECTED: '已驳回' }
const WITHDRAW_TAG = { PENDING: 'warn', PAID: 'done', REJECTED: 'danger' }
const WITHDRAW_TABS = [
  { label: '全部', value: '' },
  { label: '审核中', value: 'PENDING' },
  { label: '已打款', value: 'PAID' },
  { label: '已驳回', value: 'REJECTED' }
]
const WITHDRAW_ACCOUNT_TYPES = [
  { value: 'WECHAT', text: '微信' },
  { value: 'ALIPAY', text: '支付宝' }
]
const commissionStatus = ref('')
const rewardStatus = ref('')
const earnings = ref({})
const earningsGranularity = ref('week')
const incomeExpanded = ref(false)
const maxBucket = computed(() =>
  Math.max(1, ...(earnings.value.buckets || []).map((b) => Number(b.total || 0)))
)
const barWidth = (v) => `${Math.round((Number(v || 0) / maxBucket.value) * 100)}%`
const settledTotal = computed(() => Number(overview.value.commissionSettled || 0) + Number(overview.value.rewardSettled || 0))
const VERIFY_TYPE = { ID_CARD: '身份证核实', STUDENT: '学生证核实', MERCHANT: '商户资质核实' }

const recordsOf = (res) => (Array.isArray(res) ? res : res?.records || [])
const inviteeIdOf = (u) => u?.inviteeId ?? u?.userId ?? u?.id
const reviewStatusOf = (u) => u?.reviewStatus || 'PENDING'
const accountTypeText = (t) => ({ WECHAT: '微信', ALIPAY: '支付宝', BANK: '银行卡' }[t] || t || '')
const dateTime = (v) => (v ? String(v).replace('T', ' ').slice(0, 16) : '')

async function loadOverview() {
  try {
    overview.value = (await operatorApi.overview()) || {}
  } catch {
    // 请求层已经提示
  }
}

async function loadPromoQr() {
  try {
    const res = (await operatorApi.promoQr()) || {}
    promoQr.value = res
    if (!res.qrImage) qrHint.value = '推广二维码暂未生成，可先复制推广链接分享'
  } catch (e) {
    // 请求层已经提示过；这里只做轻量降级，保留复制推广码/链接
    qrHint.value = e?.code === 40900
      ? '推广码尚未生成，暂时无法展示推广二维码'
      : '推广二维码加载失败，可复制推广链接分享'
  }
}

async function loadInvitees() {
  const params = { page: 1, size: 50 }
  if (inviteeStatus.value) params.status = inviteeStatus.value
  try {
    invitees.value = recordsOf(await operatorApi.invitees(params))
  } catch {
    // 请求层已经提示
  }
}

function pickInviteeStatus(value) {
  if (inviteeStatus.value === value) return
  inviteeStatus.value = value
  loadInvitees()
}

function jumpPendingInvitees() {
  tab.value = 0
  if (inviteeStatus.value !== 'PENDING') {
    inviteeStatus.value = 'PENDING'
    loadInvitees()
  }
}

async function doReview(inviteeId, approved, remark) {
  reviewingId.value = inviteeId
  try {
    await operatorApi.reviewInvitee(inviteeId, { approved, remark })
    showToast(approved ? '已通过审核' : '已拒绝审核')
    await Promise.all([loadInvitees(), loadOverview()])
    return true
  } catch (e) {
    if (e?.code !== 40100) showToast(e?.message || '审核失败')
    return false
  } finally {
    reviewingId.value = null
  }
}

async function approveInvitee(u) {
  try {
    await showConfirmDialog({ title: '通过审核', message: `确认通过下线「${u.nickname || '该用户'}」的审核？` })
  } catch {
    return
  }
  await doReview(inviteeIdOf(u), true, '审核通过')
}

function rejectInvitee(u) {
  rejectDialog.inviteeId = inviteeIdOf(u)
  rejectDialog.nickname = u.nickname || ''
  rejectDialog.remark = ''
  rejectDialog.show = true
}

async function onRejectClose(action) {
  if (action !== 'confirm') return true
  if (rejectDialog.inviteeId == null) return true
  const remark = rejectDialog.remark.trim() || '不符合审核条件'
  return doReview(rejectDialog.inviteeId, false, remark)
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

async function loadWallet() {
  try {
    wallet.value = (await walletApi.summary()) || { balance: 0, frozen: 0, available: 0 }
  } catch {
    // 请求层已经提示
  }
}

async function loadWithdrawSettings() {
  try {
    const s = (await operatorApi.withdrawSettings()) || {}
    settingsForm.wechat = s.wechat || ''
    settingsForm.alipay = s.alipay || ''
  } catch {
    // 请求层已经提示
  }
}

async function saveSettings() {
  const wechat = settingsForm.wechat.trim()
  const alipay = settingsForm.alipay.trim()
  savingSettings.value = true
  try {
    const s = (await operatorApi.saveWithdrawSettings({ wechat, alipay })) || {}
    settingsForm.wechat = s.wechat ?? wechat
    settingsForm.alipay = s.alipay ?? alipay
    showToast('收款设置已保存')
  } catch (e) {
    if (e?.code !== 40100) showToast(e?.message || '保存失败')
  } finally {
    savingSettings.value = false
  }
}

function pickAccountType(value) {
  withdrawForm.accountType = value
  if (!withdrawForm.accountNo.trim()) {
    const saved = value === 'WECHAT' ? settingsForm.wechat : settingsForm.alipay
    if (saved && saved.trim()) withdrawForm.accountNo = saved.trim()
  }
}

async function loadWithdrawals() {
  const params = { page: 1, size: 50 }
  if (withdrawStatus.value) params.status = withdrawStatus.value
  try {
    withdrawals.value = recordsOf(await operatorApi.withdrawals(params))
  } catch {
    // 请求层已经提示
  }
}

function pickWithdrawStatus(value) {
  if (withdrawStatus.value === value) return
  withdrawStatus.value = value
  loadWithdrawals()
}

async function submitWithdraw() {
  const amount = Number(withdrawForm.amount)
  if (!amount || amount <= 0) {
    showToast('请输入提现金额')
    return
  }
  if (amount < 10) {
    showToast('提现金额不能少于 10 元')
    return
  }
  if (!withdrawForm.accountName.trim() || !withdrawForm.accountNo.trim()) {
    showToast('请填写收款户名和收款账号')
    return
  }
  submittingWithdraw.value = true
  try {
    await operatorApi.applyWithdrawal({
      amount,
      accountType: withdrawForm.accountType,
      accountName: withdrawForm.accountName.trim(),
      accountNo: withdrawForm.accountNo.trim()
    })
    showToast('提现申请已提交')
    withdrawForm.amount = ''
    await Promise.all([loadWithdrawals(), loadWallet()])
    loadOverview()
  } catch (e) {
    if (e?.code !== 40100) showToast(e?.message || '提交失败')
  } finally {
    submittingWithdraw.value = false
  }
}

function loadWithdrawTab() {
  loadWallet()
  loadWithdrawSettings()
  loadWithdrawals()
}

function loadTab() {
  const loaders = [loadInvitees, loadRewards, loadCommissions, loadComplaints, loadOffline, loadWithdrawTab]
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
  const link = promoQr.value.link || `${location.origin}${location.pathname}#/login?promo=${overview.value.promoCode || ''}`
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
  loadPromoQr()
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
  cursor: pointer;
}
.income-title {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}
.income-toggle {
  flex: 0 0 auto;
  white-space: nowrap;
}
.income-granularity {
  padding: 10px 0 0;
}
.income-sum {
  margin: 8px 0 4px;
  line-height: 1.6;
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

/* 推广二维码：白底居中约 200px，失败时降级为提示文案 */
.qr-box {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 6px;
  width: 220px;
  max-width: 100%;
  margin: 14px auto 0;
  padding: 10px;
  box-sizing: border-box;
  background: #fff;
  border-radius: 12px;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.06);
}
.qr-box img {
  display: block;
  width: 200px;
  height: 200px;
  max-width: 100%;
  object-fit: contain;
}
.qr-tip {
  margin: 10px 0 0;
  text-align: center;
  line-height: 1.5;
}

/* 下线审核 */
.metric.clickable {
  cursor: pointer;
}
.invitee-review {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px 8px;
  margin-top: 8px;
}
.invitee-review .remark {
  overflow-wrap: anywhere;
}
.row-main {
  overflow-wrap: anywhere;
}

/* 提现页签 */
.wallet-box {
  display: flex;
  flex-direction: column;
  gap: 4px;
  margin-top: 12px;
  padding: 14px;
  border-radius: 12px;
  background: var(--brand-weak);
}
.wallet-available {
  font-size: 26px;
  font-weight: 700;
  color: var(--brand);
}
.wallet-split {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
}
.sub-card {
  margin-top: 12px;
  padding: 12px;
  background: #fff;
  border-radius: 12px;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.04);
}
.sub-card > .muted {
  display: block;
  margin: 6px 0 8px;
  line-height: 1.5;
}
.sub-card .between > strong {
  font-size: 15px;
}
.sub-card :deep(.van-cell) {
  padding-left: 0;
  padding-right: 0;
}
.sub-card :deep(.van-field__label) {
  width: 64px;
}
.sub-card .remark {
  overflow-wrap: anywhere;
}
.types {
  display: flex;
  gap: 8px;
}
.type {
  border: 1px solid var(--line);
  background: #fff;
  border-radius: 999px;
  padding: 4px 12px;
  font-size: 12px;
  color: var(--ink-2);
}
.type.active {
  border-color: var(--brand);
  color: var(--brand);
  background: var(--brand-weak);
}
.form-actions {
  display: flex;
  justify-content: flex-end;
  margin-top: 10px;
}
.reject-body {
  padding: 12px 16px 4px;
}
.reject-body p {
  margin: 0 0 8px;
}
.reject-body :deep(.van-cell) {
  padding-left: 0;
  padding-right: 0;
}
</style>

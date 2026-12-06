<template>
  <div class="page wallet-page">
    <van-nav-bar title="我的钱包" left-arrow fixed placeholder @click-left="router.back()" />

    <div class="container">
      <section class="balance-card">
        <p class="label">可提现余额（元）</p>
        <strong class="amount">{{ money(wallet.available) }}</strong>
        <div class="split">
          <span>总余额 ¥{{ money(wallet.balance) }}</span>
          <span>冻结 ¥{{ money(wallet.frozen) }}</span>
        </div>
        <van-button block round class="withdraw-btn" @click="openWithdraw">申请提现</van-button>
      </section>

      <van-cell-group inset title="最近流水">
        <van-cell v-for="f in flows" :key="f.id" :title="flowLabel(f.type)" :label="time(f.createdAt)">
          <template #value>
            <span :class="f.amount >= 0 ? 'in' : 'out'">{{ f.amount >= 0 ? '+' : '' }}{{ money(f.amount) }}</span>
          </template>
        </van-cell>
        <van-empty v-if="!flows.length" description="还没有钱包流水" image-size="72" />
      </van-cell-group>

      <van-cell-group inset title="我的提现" class="block">
        <!-- 该区块仅展示，不可点 -->
        <div v-for="w in withdrawals" :key="w.id" class="withdraw-row">
          <div>
            <strong>¥{{ money(w.amount) }}</strong>
            <p class="muted">{{ w.accountType }} · {{ w.accountName }} · {{ time(w.appliedAt) }}</p>
          </div>
          <span class="status" :class="w.status.toLowerCase()">{{ withdrawLabel(w.status) }}</span>
        </div>
        <van-empty v-if="!withdrawals.length" description="还没有提现记录" image-size="72" />
      </van-cell-group>
    </div>

    <van-popup v-model:show="showWithdraw" position="bottom" round :style="{ maxHeight: '86%' }">
      <div class="sheet">
        <h3>申请提现</h3>
        <p class="muted">最低 10 元，提交后金额先冻结，平台线下打款后到账。</p>
        <van-field v-model="form.amount" type="number" label="金额" placeholder="例如 20" />
        <van-field label="收款方式">
          <template #input>
            <div class="types">
              <button
                v-for="t in ACCOUNT_TYPES"
                :key="t.value"
                type="button"
                class="type"
                :class="{ active: form.accountType === t.value }"
                @click="form.accountType = t.value"
              >{{ t.text }}</button>
            </div>
          </template>
        </van-field>
        <van-field v-model="form.accountName" label="姓名" placeholder="收款人真实姓名" />
        <van-field v-model="form.accountNo" label="账号" placeholder="支付宝 / 微信号 / 银行卡号" />
        <van-button block round type="primary" :loading="submitting" @click="submit">提交申请</van-button>
      </div>
    </van-popup>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { showToast } from 'vant'
import { walletApi } from '@/api'

const router = useRouter()
const wallet = ref({ balance: 0, frozen: 0, available: 0 })
const flows = ref([])
const withdrawals = ref([])
const showWithdraw = ref(false)
const submitting = ref(false)
const form = reactive({ amount: '', accountType: 'ALIPAY', accountName: '', accountNo: '' })

const ACCOUNT_TYPES = [
  { value: 'ALIPAY', text: '支付宝' },
  { value: 'WECHAT', text: '微信' },
  { value: 'BANK', text: '银行卡' }
]

function money(v) {
  return Number(v || 0).toFixed(2)
}

function time(v) {
  if (!v) return ''
  return String(v).replace('T', ' ').slice(0, 16)
}

function flowLabel(type) {
  return {
    DISTRIBUTION: '分销提成',
    DISTRIBUTION_CANCEL: '分销提成冲正',
    COMMISSION: '运营提成',
    REWARD: '拉新奖励',
    WITHDRAW_APPLY: '提现申请',
    WITHDRAW_PAID: '提现打款',
    WITHDRAW_REFUND: '提现驳回退回'
  }[type] || type
}

function withdrawLabel(s) {
  return { PENDING: '审核中', PAID: '已打款', REJECTED: '已驳回' }[s] || s
}

function openWithdraw() {
  if (Number(wallet.value.available) < 10) {
    showToast('可提现余额不足 10 元')
    return
  }
  form.amount = money(wallet.value.available)
  showWithdraw.value = true
}

async function load() {
  try {
    const [w, f, ws] = await Promise.all([
      walletApi.summary(),
      walletApi.flows({ page: 1, size: 20 }),
      walletApi.myWithdrawals({ page: 1, size: 20 })
    ])
    wallet.value = w || { balance: 0, frozen: 0, available: 0 }
    flows.value = f?.records || []
    withdrawals.value = ws?.records || []
  } catch {
    // 请求层已提示错误，这里保留页面结构
  }
}

async function submit() {
  const amount = Number(form.amount)
  if (!amount || amount < 10) {
    showToast('提现金额不能少于 10 元')
    return
  }
  if (!form.accountName.trim() || !form.accountNo.trim()) {
    showToast('请填写收款人和收款账号')
    return
  }
  submitting.value = true
  try {
    await walletApi.withdraw({
      amount,
      accountType: form.accountType,
      accountName: form.accountName.trim(),
      accountNo: form.accountNo.trim()
    })
    showToast('提现申请已提交')
    showWithdraw.value = false
    form.accountNo = ''
    await load()
  } catch (e) {
    if (e?.code !== 40100) showToast(e?.message || '提交失败')
  } finally {
    submitting.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.wallet-page {
  background: var(--bg);
  min-height: 100vh;
  padding-bottom: 24px;
}
.container {
  padding: 12px;
}
.balance-card {
  background: linear-gradient(145deg, #1e6448, #2f8663);
  color: #fff;
  border-radius: 18px;
  padding: 20px 18px;
  margin-bottom: 14px;
  box-shadow: var(--shadow-lg);
}
.balance-card .label {
  margin: 0;
  font-size: 12px;
  opacity: 0.85;
}
.balance-card .amount {
  display: block;
  font-size: 34px;
  font-weight: 800;
  margin: 6px 0 10px;
  letter-spacing: 0.5px;
}
.split {
  display: flex;
  gap: 16px;
  font-size: 12px;
  opacity: 0.85;
  margin-bottom: 16px;
}
.withdraw-btn {
  background: #fff;
  color: #1e6448;
  border: 0;
  font-weight: 700;
}
.block {
  margin-top: 12px;
}
.in {
  color: #1e8a5a;
  font-weight: 700;
}
.out {
  color: #c4562a;
  font-weight: 700;
}
.withdraw-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 12px 16px;
  border-bottom: 1px solid var(--line, #eee);
}
.withdraw-row:last-child {
  border-bottom: 0;
}
.withdraw-row p {
  margin: 4px 0 0;
  font-size: 11px;
}
.status {
  font-size: 12px;
  padding: 2px 8px;
  border-radius: 999px;
  background: #f2f3f5;
  color: #666;
}
.status.pending {
  background: #fff7e6;
  color: #ad6800;
}
.status.paid {
  background: #e8f7ef;
  color: #1e8a5a;
}
.status.rejected {
  background: #fdecea;
  color: #c0392b;
}
.sheet {
  padding: 18px 16px calc(20px + env(safe-area-inset-bottom));
}
.sheet h3 {
  margin: 0 0 6px;
  font-size: 17px;
}
.sheet .muted {
  font-size: 12px;
  margin: 0 0 10px;
}
.types {
  display: flex;
  gap: 8px;
}
.type {
  border: 1px solid var(--line, #e5e5e5);
  background: #fff;
  border-radius: 999px;
  padding: 4px 12px;
  font-size: 12px;
  color: var(--ink-2);
}
.type.active {
  border-color: var(--brand, #1e6448);
  color: var(--brand, #1e6448);
  background: #eef7f1;
}
.sheet :deep(.van-button) {
  margin-top: 16px;
}
</style>

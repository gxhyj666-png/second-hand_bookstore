<template>
  <div class="page member-page">
    <van-nav-bar title="商户会员" left-arrow fixed placeholder @click-left="router.back()" />

    <div class="container">
      <section class="hero" :class="{ active: info.active }">
        <p class="label">{{ info.active ? '会员生效中' : '未开通会员' }}</p>
        <h2>{{ info.shopName || '我的店铺' }}</h2>
        <p v-if="info.active" class="meta">到期 {{ time(info.expireAt) }} · 免服务费额度 {{ info.used }} / {{ info.quota }} 本</p>
        <p v-else class="meta">开通后每单平台服务费可由会员额度抵扣，卖得越多越省。</p>
        <div v-if="info.active" class="quota-bar">
          <div class="quota-inner" :style="{ width: quotaPercent + '%' }" />
        </div>
        <p v-if="info.active" class="meta">剩余 {{ info.remaining }} 本免服务费额度</p>
      </section>

      <h3 class="section-title">选择套餐</h3>
      <div class="plans">
        <button
          v-for="p in info.plans || []"
          :key="p.code"
          type="button"
          class="plan"
          :class="{ picked: plan === p.code }"
          @click="plan = p.code"
        >
          <strong>{{ p.label }}</strong>
          <span class="price">¥{{ money(p.amount) }}</span>
          <span class="muted">{{ p.months }} 个月 · 免 {{ p.quota }} 本服务费</span>
          <em v-if="plan === p.code" class="tick">已选</em>
        </button>
      </div>

      <h3 class="section-title">支付方式</h3>
      <div v-if="channelOptions.length" class="channels">
        <button
          v-for="c in channelOptions"
          :key="c.value"
          type="button"
          class="channel"
          :class="{ picked: channel === c.value }"
          @click="channel = c.value"
        >
          <strong>{{ c.name }}</strong>
          <span>{{ c.subname }}</span>
          <em v-if="channel === c.value" class="tick">已选</em>
        </button>
      </div>
      <p v-else class="tips">{{ payHint }}</p>

      <van-button block round type="primary" :loading="buying" :disabled="!channelOptions.length" @click="buy">立即开通 / 续费</van-button>

      <p class="tips">
        会员权益只抵扣平台服务费，货款仍由买家线下当面支付；免服务费每单消耗 1 本额度，退款不返还额度。
      </p>
    </div>

    <van-popup v-model:show="payVisible" round :close-on-click-overlay="false" class="pay-popup-wrap">
      <div class="pay-popup">
        <h4>支付会员费</h4>
        <p class="pay-amount">¥{{ payInfo.amount }}</p>
        <img v-if="payInfo.qrImage && !payInfo.redirectUrl" :src="payInfo.qrImage" class="pay-qr" alt="支付二维码" />
        <van-button v-if="payInfo.redirectUrl" block round type="primary" @click="openPayUrl">去支付</van-button>
        <p class="tips">支付完成后会员自动生效；如已完成付款但状态未刷新，可点「我已完成支付」。</p>
        <div class="pay-actions">
          <van-button size="small" round @click="closePay">取消</van-button>
          <van-button size="small" round type="primary" :loading="checking" @click="checkPayNow">我已完成支付</van-button>
        </div>
      </div>
    </van-popup>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { showToast } from 'vant'
import { membershipApi, payApi } from '@/api'
import { clientTag, isMobile, isWechatBrowser, jumpToPay, takePendingPay } from '@/utils/client'

const router = useRouter()
const info = ref({ active: false, plans: [], quota: 0, used: 0, remaining: 0 })
const plan = ref('YEAR')
const channel = ref('')
const buying = ref(false)
const checking = ref(false)
const payVisible = ref(false)
const payMethods = reactive({ provider: 'mock', wechat: false, alipay: false, alipayWap: false, mock: false })
const payInfo = reactive({ payNo: '', amount: '0.00', qrImage: '', redirectUrl: '', payMode: '' })
let payTimer = null

const quotaPercent = computed(() => {
  const q = Number(info.value.quota) || 0
  if (!q) return 0
  return Math.min(100, Math.round((Number(info.value.used) / q) * 100))
})

const channelOptions = computed(() => {
  const list = []
  if (payMethods.wechat) list.push({ name: '微信支付', subname: '打开微信收银台完成支付', value: 'WECHAT' })
  if (payMethods.alipay && payMethods.alipayWap && isMobile()) {
    list.push({ name: '支付宝', subname: '打开支付宝收银台完成支付', value: 'ALIPAY' })
  }
  // 本地 / 演示环境未接真实通道时才提供模拟支付
  if (!list.length && !payMethods.wechat && !payMethods.alipay) {
    list.push({ name: '演示支付', subname: '模拟支付，立即生效', value: 'MOCK' })
  }
  return list
})

const payHint = computed(() => {
  if (payMethods.alipay && payMethods.alipayWap && !isMobile()) {
    return '支付宝会员费请在手机浏览器打开本页完成支付（电脑端暂不支持支付宝跳转）。'
  }
  return '支付通道暂不可用，请稍后再试。'
})

function money(v) {
  return Number(v || 0).toFixed(2)
}

function time(v) {
  return v ? String(v).replace('T', ' ').slice(0, 10) : ''
}

async function loadPayMethods() {
  try {
    const m = await payApi.methods()
    payMethods.provider = m?.provider || 'mock'
    payMethods.wechat = !!m?.wechat
    payMethods.alipay = !!m?.alipay
    payMethods.alipayWap = !!m?.alipayWap
    payMethods.mock = !!m?.mock
  } catch {
    payMethods.wechat = false
    payMethods.alipay = false
    payMethods.alipayWap = false
  }
  if (!channelOptions.value.some((c) => c.value === channel.value)) {
    channel.value = channelOptions.value[0]?.value || ''
  }
}

async function load() {
  try {
    info.value = (await membershipApi.mine()) || info.value
    if (info.value.plans?.length) {
      const year = info.value.plans.find((p) => p.code === 'YEAR')
      plan.value = year ? 'YEAR' : info.value.plans[0].code
    }
  } catch (e) {
    if (e?.code === 40900 || e?.code === 40300) showToast(e.message || '请先完成商户入驻')
  }
}

function applyPayInfo(res) {
  payInfo.payNo = res?.payNo || ''
  payInfo.amount = Number(res?.amount || 0).toFixed(2)
  payInfo.qrImage = res?.qrImage || ''
  payInfo.redirectUrl = res?.redirectUrl || ''
  payInfo.payMode = res?.payMode || ''
}

function openPayPopup(res, autoJump = true) {
  applyPayInfo(res)
  payVisible.value = true
  if (payInfo.redirectUrl && isMobile() && autoJump) {
    if (isWechatBrowser() && payInfo.payMode === 'alipay_wap') {
      showToast('微信内打不开支付宝收银台，请点右上角「在浏览器打开」')
    } else {
      jumpToPay(payInfo.redirectUrl, { type: 'membership', id: payInfo.payNo })
    }
  }
  startPayPolling()
}

function openPayUrl() {
  if (!payInfo.redirectUrl) return
  jumpToPay(payInfo.redirectUrl, { type: 'membership', id: payInfo.payNo })
}

function stopPayPolling() {
  if (payTimer) {
    clearInterval(payTimer)
    payTimer = null
  }
}

function startPayPolling() {
  stopPayPolling()
  payTimer = setInterval(checkPayOnce, 3000)
}

async function checkPayOnce(silent = true) {
  try {
    const s = await payApi.status(payInfo.payNo)
    if (s?.paid) {
      stopPayPolling()
      payVisible.value = false
      showToast('会员已开通')
      await load()
      return true
    }
    if (!silent && s?.payStatus && s.payStatus !== 'CREATED') {
      showToast('支付未完成，请重试')
    }
  } catch (e) {
    if (!silent) showToast(e?.message || '查询支付状态失败')
  }
  return false
}

async function checkPayNow() {
  if (checking.value || !payInfo.payNo) return
  checking.value = true
  try {
    await checkPayOnce(false)
  } finally {
    checking.value = false
  }
}

function closePay() {
  stopPayPolling()
  payVisible.value = false
}

async function buy() {
  if (!channel.value) return
  buying.value = true
  try {
    const res = await membershipApi.buy({ plan: plan.value, channel: channel.value, client: clientTag() })
    if (res?.paid) {
      showToast('会员已开通')
      await load()
      return
    }
    openPayPopup(res)
  } catch (e) {
    if (e?.code !== 40100) showToast(e?.message || '开通失败')
  } finally {
    buying.value = false
  }
}

async function resumePendingPay() {
  const pending = takePendingPay()
  if (!pending || pending.type !== 'membership' || !pending.id) return
  try {
    const s = await payApi.status(pending.id)
    if (s?.paid) {
      showToast('会员已开通')
      await load()
      return
    }
    if (s?.payStatus === 'CREATED') {
      openPayPopup(s, false)
    }
  } catch {
    // 查询失败时用户可重新下单
  }
}

onMounted(async () => {
  await Promise.all([load(), loadPayMethods()])
  await resumePendingPay()
})
onBeforeUnmount(stopPayPolling)
</script>

<style scoped>
.member-page {
  background: var(--bg);
  min-height: 100vh;
  padding-bottom: 26px;
}
.container {
  padding: 12px;
}
.hero {
  border-radius: 18px;
  padding: 20px 18px;
  background: #fff;
  box-shadow: var(--shadow);
  border: 1px solid var(--line, #eee);
}
.hero.active {
  background: linear-gradient(150deg, #1e6448, #3f9c76);
  color: #fff;
  border: 0;
}
.hero .label {
  margin: 0 0 4px;
  font-size: 12px;
  opacity: 0.85;
}
.hero h2 {
  margin: 0 0 6px;
  font-size: 20px;
}
.hero .meta {
  margin: 0 0 6px;
  font-size: 12px;
  opacity: 0.86;
  line-height: 1.6;
}
.quota-bar {
  height: 6px;
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.28);
  overflow: hidden;
  margin: 10px 0 6px;
}
.quota-inner {
  height: 100%;
  background: #ffd76e;
  border-radius: 999px;
}
.section-title {
  font-size: 15px;
  margin: 18px 4px 10px;
  color: var(--ink);
}
.plans {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 10px;
}
.plan {
  position: relative;
  text-align: left;
  background: #fff;
  border: 1px solid var(--line, #eee);
  border-radius: 16px;
  padding: 14px;
  display: flex;
  flex-direction: column;
  gap: 4px;
  cursor: pointer;
}
.plan.picked {
  border-color: var(--brand, #1e6448);
  background: #f4faf6;
}
.plan strong {
  font-size: 15px;
  color: var(--ink);
}
.plan .price {
  font-size: 20px;
  font-weight: 800;
  color: #c4562a;
}
.plan .muted {
  font-size: 11px;
  color: #888;
}
.tick {
  position: absolute;
  right: 10px;
  top: 10px;
  font-size: 10px;
  font-style: normal;
  background: var(--brand, #1e6448);
  color: #fff;
  border-radius: 999px;
  padding: 1px 6px;
}
.member-page :deep(.van-button) {
  margin-top: 16px;
}
.tips {
  margin: 14px 4px 0;
  font-size: 11px;
  color: #999;
  line-height: 1.7;
}
.channels {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.channel {
  position: relative;
  display: flex;
  flex-direction: column;
  gap: 2px;
  text-align: left;
  background: #fff;
  border: 1px solid var(--line, #eee);
  border-radius: 14px;
  padding: 12px 14px;
  cursor: pointer;
}
.channel.picked {
  border-color: var(--brand, #1e6448);
  background: #f4faf6;
}
.channel strong {
  font-size: 14px;
  color: var(--ink);
}
.channel span {
  font-size: 11px;
  color: #888;
}
.pay-popup {
  padding: 20px 18px 16px;
  width: min(86vw, 360px);
  box-sizing: border-box;
  text-align: center;
}
.pay-popup h4 {
  margin: 0 0 6px;
  font-size: 16px;
  color: var(--ink);
}
.pay-amount {
  margin: 0 0 12px;
  font-size: 24px;
  font-weight: 800;
  color: #c4562a;
}
.pay-qr {
  width: 200px;
  height: 200px;
  display: block;
  margin: 0 auto 8px;
  border-radius: 12px;
  background: #fff;
}
.pay-popup .tips {
  text-align: left;
}
.pay-actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
  margin-top: 12px;
}
</style>

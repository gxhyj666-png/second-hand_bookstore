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

      <van-field label="支付方式" readonly :model-value="channel === 'MOCK' ? '演示支付（立即生效）' : '微信支付（待接入）'" />

      <van-button block round type="primary" :loading="buying" @click="buy">立即开通 / 续费</van-button>

      <p class="tips">
        会员权益只抵扣平台服务费，货款仍由买家线下当面支付；免服务费每单消耗 1 本额度，退款不返还额度。
      </p>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { showToast } from 'vant'
import { membershipApi } from '@/api'

const router = useRouter()
const info = ref({ active: false, plans: [], quota: 0, used: 0, remaining: 0 })
const plan = ref('YEAR')
const channel = ref('MOCK')
const buying = ref(false)

const quotaPercent = computed(() => {
  const q = Number(info.value.quota) || 0
  if (!q) return 0
  return Math.min(100, Math.round((Number(info.value.used) / q) * 100))
})

function money(v) {
  return Number(v || 0).toFixed(2)
}

function time(v) {
  return v ? String(v).replace('T', ' ').slice(0, 10) : ''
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

async function buy() {
  buying.value = true
  try {
    await membershipApi.buy({ plan: plan.value, channel: channel.value })
    showToast('会员已开通')
    await load()
  } catch (e) {
    if (e?.code !== 40100) showToast(e?.message || '开通失败')
  } finally {
    buying.value = false
  }
}

onMounted(load)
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
</style>

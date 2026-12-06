<template>
  <div class="page dist-page">
    <van-nav-bar title="分销中心" left-arrow fixed placeholder @click-left="router.back()" />

    <div class="container">
      <section class="hero">
        <p class="label">我的分销码</p>
        <div class="code-row">
          <strong class="code">{{ info.code || '——' }}</strong>
          <van-button size="small" round plain class="copy-btn" @click="copyCode">复制</van-button>
        </div>
        <p class="hint">好友在下方输入你的分销码绑定后，他每成交一单你拿 {{ percent(info.rate1) }}，他邀请的人成交你再拿 {{ percent(info.rate2) }}。</p>
        <div class="stats">
          <div><strong>{{ info.invitees || 0 }}</strong><span>已邀请</span></div>
          <div><strong>¥{{ money(info.level1Earnings) }}</strong><span>一级收益</span></div>
          <div><strong>¥{{ money(info.level2Earnings) }}</strong><span>二级收益</span></div>
        </div>
      </section>

      <van-cell-group inset title="绑定邀请关系" class="block">
        <div v-if="info.bound" class="bound">
          <van-icon name="passed" color="#1e8a5a" size="18" />
          <span>已绑定邀请人：{{ info.inviterNickname || '校园同学' }}，关系只能绑定一次。</span>
        </div>
        <template v-else>
          <van-field v-model="bindCode" label="邀请码" placeholder="输入同学的分销码" maxlength="16" />
          <div class="bind-action">
            <van-button size="small" type="primary" round :loading="binding" @click="bind">绑定</van-button>
          </div>
        </template>
      </van-cell-group>

      <van-cell-group inset title="最近分销收益" class="block">
        <van-cell v-for="(r, i) in info.recent || []" :key="i" :title="`订单 ${r.orderNo}`" :label="`成交 ¥${money(r.orderAmount)} · ${time(r.createdAt)}`">
          <template #value>
            <span class="in">+{{ money(r.amount) }}</span>
            <span class="level">{{ r.level === 1 ? '一级' : '二级' }}</span>
          </template>
        </van-cell>
        <van-empty v-if="!info.recent?.length" description="还没有分销收益，先邀请同学绑定吧" image-size="72" />
      </van-cell-group>

      <van-cell-group inset title="我的提现入口" class="block">
        <van-cell title="去钱包查看收益与提现" is-link icon="gold-coin-o" @click="router.push('/wallet')" />
      </van-cell-group>
    </div>
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { showToast } from 'vant'
import { referralApi } from '@/api'

const router = useRouter()
const route = useRoute()
const info = ref({ code: '', invitees: 0, level1Earnings: 0, level2Earnings: 0, recent: [], rate1: 0.01, rate2: 0.005 })
const bindCode = ref(typeof route.query.code === 'string' ? route.query.code : '')
const binding = ref(false)

function money(v) {
  return Number(v || 0).toFixed(2)
}

function percent(v) {
  return `${(Number(v || 0) * 100).toFixed(1).replace('.0', '')}%`
}

function time(v) {
  return v ? String(v).replace('T', ' ').slice(0, 16) : ''
}

async function copyCode() {
  if (!info.value.code) return
  try {
    await navigator.clipboard.writeText(info.value.code)
    showToast('分销码已复制')
  } catch {
    showToast(`分销码：${info.value.code}`)
  }
}

async function load() {
  try {
    info.value = (await referralApi.mine()) || info.value
  } catch {
    // 未登录时路由守卫已经拦下，这里只兜网络异常
  }
}

async function bind() {
  if (!bindCode.value.trim()) {
    showToast('请输入邀请码')
    return
  }
  binding.value = true
  try {
    await referralApi.bind(bindCode.value.trim().toUpperCase())
    showToast('绑定成功')
    await load()
  } catch (e) {
    if (e?.code !== 40100) showToast(e?.message || '绑定失败')
  } finally {
    binding.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.dist-page {
  background: var(--bg);
  min-height: 100vh;
  padding-bottom: 24px;
}
.container {
  padding: 12px;
}
.hero {
  background: linear-gradient(150deg, #1e6448, #3c9a74);
  color: #fff;
  border-radius: 18px;
  padding: 20px 18px;
  box-shadow: var(--shadow-lg);
}
.hero .label {
  margin: 0;
  font-size: 12px;
  opacity: 0.85;
}
.code-row {
  display: flex;
  align-items: center;
  gap: 12px;
  margin: 6px 0 10px;
}
.code {
  font-size: 30px;
  letter-spacing: 3px;
  font-weight: 800;
}
.copy-btn {
  color: #fff;
  border-color: rgba(255, 255, 255, 0.6);
  background: transparent;
}
.hint {
  margin: 0 0 16px;
  font-size: 12px;
  line-height: 1.6;
  opacity: 0.88;
}
.stats {
  display: flex;
  background: rgba(255, 255, 255, 0.14);
  border-radius: 14px;
  overflow: hidden;
}
.stats div {
  flex: 1;
  text-align: center;
  padding: 10px 4px;
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.stats div + div {
  border-left: 1px solid rgba(255, 255, 255, 0.16);
}
.stats strong {
  font-size: 17px;
  font-weight: 800;
}
.stats span {
  font-size: 11px;
  opacity: 0.85;
}
.block {
  margin-top: 12px;
}
.bound {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 14px 16px;
  font-size: 12px;
  color: var(--ink-2);
}
.bind-action {
  padding: 8px 16px 14px;
  text-align: right;
}
.in {
  color: #1e8a5a;
  font-weight: 700;
}
.level {
  margin-left: 6px;
  font-size: 10px;
  padding: 1px 6px;
  border-radius: 999px;
  background: #eef7f1;
  color: #1e8a5a;
}
</style>

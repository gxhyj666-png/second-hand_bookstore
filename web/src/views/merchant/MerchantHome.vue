<template>
  <div class="page mch-page">
    <van-nav-bar title="商户工作台" left-arrow @click-left="router.back()" />

    <div class="shop">
      <div>
        <h1>{{ data.shopName || '我的店铺' }}</h1>
        <p v-if="data.merchantId">商户编号 {{ data.merchantId }} · 书量大的商家走批量上下架</p>
        <p v-else>还没有商户身份</p>
      </div>
      <van-button v-if="data.merchantId" size="small" round plain type="primary" @click="router.push('/merchant/listings')">
        商品管理
      </van-button>
    </div>

    <template v-if="verified && data.merchantId">
      <div class="grid">
        <div class="cell"><strong>{{ data.onSale ?? 0 }}</strong><span>在售商品</span></div>
        <div class="cell"><strong>{{ data.offline ?? 0 }}</strong><span>已下架</span></div>
        <div class="cell"><strong>{{ data.todayOrders ?? 0 }}</strong><span>今日订单</span></div>
        <div class="cell"><strong>{{ money(data.weekGmv) }}</strong><span>近 7 日成交</span></div>
        <div class="cell warn" @click="router.push('/merchant/orders?status=WAIT_VERIFY')">
          <strong>{{ data.waitVerify ?? 0 }}</strong><span>待核销</span>
        </div>
        <div class="cell warn" @click="router.push('/merchant/orders?status=REFUNDING')">
          <strong>{{ data.refunding ?? 0 }}</strong><span>售后处理中</span>
        </div>
      </div>

      <div class="expose">
        <span>店铺曝光：浏览 {{ data.views ?? 0 }} · 收藏 {{ data.favorites ?? 0 }}</span>
        <span class="go" @click="router.push(`/shop/${data.merchantId}`)">查看店铺主页 ›</span>
      </div>

      <section class="card">
        <h2>近 7 日成交</h2>
        <div class="bars">
          <div v-for="s in data.series || []" :key="s.date" class="bar">
            <div class="bar-inner" :style="{ height: barHeight(s.gmv) }" />
            <span>{{ s.date }}</span>
          </div>
        </div>
        <p class="tip">共 {{ data.weekOrders ?? 0 }} 单 · 成交 {{ money(data.weekGmv) }}</p>
      </section>

      <section class="card">
        <h2>财务仪表盘</h2>
        <div class="fin-grid">
          <div class="fin-cell">
            <span>成交总额</span>
            <strong>{{ money(finance.gmv) }}</strong>
          </div>
          <div class="fin-cell">
            <span>退款金额</span>
            <strong>{{ money(finance.refundAmount) }}</strong>
          </div>
          <div class="fin-cell">
            <span>已付服务费</span>
            <strong>{{ money(finance.commission) }}</strong>
          </div>
          <div class="fin-cell">
            <span>已结算金额</span>
            <strong>{{ money(finance.settledAmount) }}</strong>
          </div>
          <div class="fin-cell">
            <span>待结算金额</span>
            <strong class="warn-num">{{ money(finance.pendingSettlement) }}</strong>
          </div>
          <div class="fin-cell">
            <span>有效订单</span>
            <strong>{{ finance.totalOrders ?? 0 }}</strong>
          </div>
          <div class="fin-cell">
            <span>已完成订单</span>
            <strong>{{ finance.completedOrders ?? 0 }}</strong>
          </div>
          <div class="fin-cell">
            <span>退款订单</span>
            <strong>{{ finance.refundOrders ?? 0 }}</strong>
          </div>
        </div>
      </section>

      <section class="card">
        <div class="card-head">
          <h2>近 30 天成交</h2>
          <span class="muted small">共 {{ trendSummary.orders }} 单 · {{ money(trendSummary.amount) }}</span>
        </div>
        <p v-if="!salesByDay.length" class="muted empty-line">近 30 天暂无成交数据。</p>
        <template v-else>
          <div v-if="activeDay" class="trend-readout">
            <strong>{{ activeDay.label || activeDay.date }}</strong>
            <span class="muted small">{{ activeDay.date }}</span>
            <span class="trend-amount">{{ money(activeDay.amount) }}</span>
            <span class="muted small">{{ activeDay.orders ?? 0 }} 单 · 佣金 {{ money(activeDay.commission) }}</span>
          </div>
          <div class="trend-chart">
            <div
              v-for="(d, i) in salesByDay"
              :key="d.date || i"
              class="trend-col"
              :class="{ on: activeIndex === i }"
              :title="`${d.date || d.label || ''} ¥${Number(d.amount || 0).toFixed(2)}（${d.orders || 0} 单）`"
              @click="pickDay(i)"
            >
              <div class="trend-fill" :style="{ height: dayBarHeight(d.amount) }"></div>
            </div>
          </div>
          <div class="trend-axis muted small">
            <span>{{ salesByDay[0]?.label || salesByDay[0]?.date || '' }}</span>
            <span>{{ salesByDay[Math.floor(salesByDay.length / 2)]?.label || salesByDay[Math.floor(salesByDay.length / 2)]?.date || '' }}</span>
            <span>{{ salesByDay[salesByDay.length - 1]?.label || salesByDay[salesByDay.length - 1]?.date || '' }}</span>
          </div>
        </template>
      </section>

      <section class="card">
        <h2>按书籍销售 Top10</h2>
        <p v-if="!salesByBook.length" class="muted empty-line">暂无成交书籍数据。</p>
        <div v-for="(b, i) in salesByBook" :key="b.listingId ?? i" class="book-row">
          <div class="book-line">
            <span class="book-title">{{ b.title || '未命名书籍' }}</span>
            <span class="book-meta">{{ b.orders ?? 0 }} 单 · {{ money(b.amount) }}</span>
          </div>
          <div class="hbar-track">
            <div class="hbar-fill" :style="{ width: bookBarWidth(b.amount) }"></div>
          </div>
        </div>
      </section>

      <section class="card">
        <h2>成交量排行 Top5</h2>
        <p v-if="!ranking.length" class="muted empty-line">暂无排行数据。</p>
        <div v-for="(r, i) in ranking" :key="r.listingId ?? i" class="rank-row">
          <span class="rank-no" :class="'rank-' + (i + 1)">{{ i + 1 }}</span>
          <span class="rank-title">{{ r.title || '未命名书籍' }}</span>
          <span class="rank-meta">{{ r.orders ?? 0 }} 单 · {{ money(r.amount) }}</span>
        </div>
      </section>

      <van-cell-group inset class="links">
        <van-cell title="商品管理（分页 / 上下架 / 批量改价）" icon="goods-collect-o" is-link @click="router.push('/merchant/listings')" />
        <van-cell title="商户订单（核销 / 售后）" icon="orders-o" is-link @click="router.push('/merchant/orders')" />
        <van-cell title="结算与佣金" icon="balance-o" is-link @click="router.push('/merchant/settlements')" />
        <van-cell title="商户会员（免服务费额度）" icon="gem-o" is-link @click="router.push('/merchant/membership')" />
        <van-cell title="校园收书（发布需求 / 接单）" icon="shop-collect-o" is-link @click="router.push('/recycle')" />
        <van-cell title="店铺资料 / 批量上架" icon="shop-o" is-link @click="router.push('/merchant')" />
      </van-cell-group>
    </template>

    <van-empty v-if="!verified" description="进入商户工作台需要先完成实名认证">
      <van-button round type="primary" size="small" @click="router.replace('/verify-center?redirect=/merchant/workbench')">
        去实名认证
      </van-button>
    </van-empty>

    <van-empty v-else-if="!data.merchantId" description="还没有商户身份，提交入驻资料后即可使用">
      <van-button round type="primary" size="small" @click="router.replace('/merchant')">去申请入驻</van-button>
    </van-empty>
    <MerchantTabbar />
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { showToast } from 'vant'
import { merchantApi, verifyApi } from '@/api'
import { money } from '@/utils/format'
import MerchantTabbar from '@/components/MerchantTabbar.vue'

const router = useRouter()
const data = reactive({})
const loading = ref(false)
const verified = ref(true)

const maxGmv = computed(() => Math.max(1, ...(data.series || []).map((s) => Number(s.gmv) || 0)))

const salesByDay = computed(() => (Array.isArray(data.salesByDay) ? data.salesByDay : []))
const salesByBook = computed(() => (Array.isArray(data.salesByBook) ? data.salesByBook : []))
const ranking = computed(() => (Array.isArray(data.ranking) ? data.ranking : []))
const finance = computed(() => data.finance || {})

const trendSummary = computed(() => {
  let orders = 0
  let amount = 0
  for (const d of salesByDay.value) {
    orders += Number(d.orders || 0)
    amount += Number(d.amount || 0)
  }
  return { orders, amount }
})
const maxDayAmount = computed(() => Math.max(1, ...salesByDay.value.map((d) => Number(d.amount) || 0)))
const maxBookAmount = computed(() =>
  Math.max(1, ...salesByBook.value.map((b) => Number(b.amount) || 0))
)
const trendIndex = ref(-1)
const activeIndex = computed(() => {
  const list = salesByDay.value
  if (!list.length) return -1
  return trendIndex.value >= 0 && trendIndex.value < list.length ? trendIndex.value : list.length - 1
})
const activeDay = computed(() => salesByDay.value[activeIndex.value] || null)

function pickDay(index) {
  trendIndex.value = index
}

function dayBarHeight(amount) {
  const v = Number(amount) || 0
  if (!v) return '2px'
  return `${Math.max(6, Math.round((v / maxDayAmount.value) * 100))}%`
}

function bookBarWidth(amount) {
  const v = Number(amount) || 0
  if (!v) return '2px'
  return `${Math.max(4, Math.round((v / maxBookAmount.value) * 100))}%`
}

function barHeight(gmv) {
  const v = Number(gmv) || 0
  if (!v) return '2px'
  return `${Math.max(6, Math.round((v / maxGmv.value) * 100))}%`
}

async function load() {
  loading.value = true
  try {
    const st = await verifyApi.status()
    verified.value = Boolean(st && st.idVerified)
    if (!verified.value) return
    const res = await merchantApi.dashboard()
    Object.keys(data).forEach((k) => delete data[k])
    Object.assign(data, res || {})
    trendIndex.value = -1
  } catch (e) {
    if (e?.code === 40300) showToast('你还没有商户身份')
    else if (e?.code === 40900) showToast(e.message || '进入商户工作台需要先完成实名认证')
  } finally {
    loading.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.mch-page {
  padding-bottom: 92px;
  background: var(--bg);
  min-height: 100vh;
}

/* 店铺头：与首页同一套墨绿渐变，不再是蓝色 */
.shop {
  position: relative;
  overflow: hidden;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 18px 16px 22px;
  background:
    radial-gradient(120% 90% at 92% -20%, rgba(255, 255, 255, 0.22) 0%, rgba(255, 255, 255, 0) 60%),
    linear-gradient(150deg, #1e6448 0%, #2b7b5a 58%, #46a17a 100%);
  color: #fff;
}
.shop::after {
  content: '';
  position: absolute;
  width: 160px;
  height: 160px;
  right: -50px;
  bottom: -90px;
  border-radius: 50%;
  border: 1px solid rgba(255, 255, 255, 0.16);
  pointer-events: none;
}
.shop h1 {
  margin: 0 0 4px;
  font-size: 19px;
  font-weight: 800;
  letter-spacing: 0.3px;
}
.shop p {
  margin: 0;
  font-size: 12px;
  opacity: 0.82;
}
.shop :deep(.van-button--plain) {
  background: rgba(255, 255, 255, 0.16);
  border-color: rgba(255, 255, 255, 0.42);
  color: #fff;
}

/* 六格指标：白卡带投影，待处理项用暖色数字 */
.grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 10px;
  padding: 14px 12px 2px;
}
.cell {
  background: var(--card);
  border-radius: 16px;
  padding: 14px 8px;
  text-align: center;
  box-shadow: var(--shadow);
}
.cell[role='button'],
.cell.warn {
  cursor: pointer;
}
.cell strong {
  display: block;
  font-size: 18px;
  font-weight: 800;
  color: var(--ink);
  font-variant-numeric: tabular-nums;
  letter-spacing: -0.3px;
}
.cell span {
  font-size: 12px;
  color: var(--muted);
}
.cell.warn strong {
  color: var(--accent);
}

.expose {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin: 12px 12px 0;
  padding: 10px 12px;
  border-radius: 14px;
  background: var(--brand-weak);
  font-size: 12px;
  color: var(--ink-2);
}
.expose .go {
  color: var(--brand);
  font-weight: 700;
  cursor: pointer;
  white-space: nowrap;
}

.card {
  margin: 12px;
  background: var(--card);
  border-radius: var(--radius-lg);
  padding: 16px;
  box-shadow: var(--shadow);
}
.card h2 {
  margin: 0 0 12px;
  font-size: 15px;
  color: var(--ink);
}
.bars {
  display: flex;
  align-items: flex-end;
  gap: 6px;
  height: 110px;
}
.bar {
  flex: 1;
  display: flex;
  flex-direction: column;
  justify-content: flex-end;
  align-items: center;
  height: 100%;
}
.bar-inner {
  width: 62%;
  background: linear-gradient(180deg, #7ec3a1, var(--brand));
  border-radius: 6px 6px 0 0;
  transition: height 0.3s;
}
.bar span {
  margin-top: 6px;
  font-size: 10px;
  color: var(--muted);
}
.tip {
  margin: 10px 0 0;
  font-size: 12px;
  color: var(--ink-2);
}

.links {
  margin: 0 12px 12px;
  border-radius: var(--radius-lg);
  overflow: hidden;
}
.links :deep(.van-cell__left-icon) {
  color: var(--brand);
}
.links :deep(.van-cell) {
  padding: 14px 16px;
  font-size: 14px;
}

.small {
  font-size: 12px;
}
.card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 4px 8px;
  margin-bottom: 10px;
}
.card-head h2 {
  margin: 0;
}
.empty-line {
  margin: 4px 0 0;
  font-size: 12px;
}
.fin-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px;
}
.fin-cell {
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 10px;
  border-radius: 12px;
  background: var(--bg);
  min-width: 0;
}
.fin-cell span {
  font-size: 11px;
  color: var(--muted);
}
.fin-cell strong {
  font-size: 15px;
  font-weight: 800;
  color: var(--ink);
  font-variant-numeric: tabular-nums;
  overflow-wrap: anywhere;
}
.fin-cell strong.warn-num {
  color: var(--accent);
}
@media (min-width: 600px) {
  .fin-grid {
    grid-template-columns: repeat(4, minmax(0, 1fr));
  }
}
.trend-readout {
  display: flex;
  align-items: baseline;
  flex-wrap: wrap;
  gap: 4px 8px;
  margin-bottom: 8px;
}
.trend-readout strong {
  font-size: 13px;
  color: var(--ink);
}
.trend-amount {
  color: var(--brand);
  font-weight: 800;
  font-size: 15px;
}
.trend-chart {
  display: flex;
  align-items: flex-end;
  gap: 2px;
  height: 100px;
  padding: 4px 0 0;
}
.trend-col {
  flex: 1 1 0;
  min-width: 0;
  height: 100%;
  display: flex;
  flex-direction: column;
  justify-content: flex-end;
  cursor: pointer;
}
.trend-fill {
  width: 100%;
  min-height: 2px;
  border-radius: 3px 3px 0 0;
  background: linear-gradient(180deg, #7ec3a1, var(--brand));
  opacity: 0.75;
  transition: height 0.25s, opacity 0.2s;
}
.trend-col.on .trend-fill {
  opacity: 1;
  background: linear-gradient(180deg, #46a17a, var(--brand));
}
.trend-axis {
  display: flex;
  justify-content: space-between;
  margin-top: 4px;
  font-size: 10px;
}
.book-row {
  margin-top: 10px;
}
.book-row:first-of-type {
  margin-top: 0;
}
.book-line {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 4px;
}
.book-title {
  flex: 1 1 auto;
  min-width: 0;
  font-size: 13px;
  color: var(--ink);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.book-meta {
  flex: 0 0 auto;
  font-size: 12px;
  color: var(--ink-2);
  font-weight: 600;
  white-space: nowrap;
}
.hbar-track {
  height: 6px;
  border-radius: 999px;
  background: #eef2ef;
  overflow: hidden;
}
.hbar-fill {
  height: 100%;
  border-radius: 999px;
  background: var(--brand);
  min-width: 2px;
  transition: width 0.25s;
}
.rank-row {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 8px 0;
  border-bottom: 1px solid var(--line);
}
.rank-row:last-child {
  border-bottom: 0;
}
.rank-no {
  flex: 0 0 22px;
  width: 22px;
  height: 22px;
  line-height: 22px;
  text-align: center;
  border-radius: 50%;
  background: #eef2ef;
  color: var(--ink-2);
  font-size: 12px;
  font-weight: 700;
}
.rank-no.rank-1 {
  background: #f6c343;
  color: #6b4a00;
}
.rank-no.rank-2 {
  background: #c9d1d9;
  color: #3c4650;
}
.rank-no.rank-3 {
  background: #e2b98f;
  color: #6a3d12;
}
.rank-title {
  flex: 1 1 auto;
  min-width: 0;
  font-size: 13px;
  color: var(--ink);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.rank-meta {
  flex: 0 0 auto;
  font-size: 12px;
  color: var(--ink-2);
  white-space: nowrap;
}
</style>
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
</style>
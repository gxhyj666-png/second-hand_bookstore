<template>
  <div class="page recycle-page">
    <van-nav-bar title="校园收书" left-arrow fixed placeholder @click-left="router.back()" />

    <div class="container">
      <section class="intro">
        <h2>把闲置教材卖给书店</h2>
        <p>商户发布收书需求，学生报名后按约见面交书，现场验货结算。</p>
        <van-button v-if="store.user?.merchantId" size="small" round class="publish-btn" @click="openPublish">发布收书需求</van-button>
      </section>

      <van-cell-group inset title="正在收书" class="block">
        <div v-for="d in demands" :key="d.id" class="demand">
          <div class="demand-head">
            <strong>{{ d.title }}</strong>
            <span class="price">¥{{ money(d.price) }}</span>
          </div>
          <p class="muted">
            收 {{ d.quota }} 本 · 已收 {{ d.taken }} 本 · 成色要求 {{ conditionLabel(d.conditionLevel) }}
            <template v-if="d.remark"> · {{ d.remark }}</template>
          </p>
          <div class="demand-foot">
            <span class="muted">{{ time(d.createdAt) }}</span>
            <van-button
              size="small"
              round
              :type="d.applied ? 'default' : 'primary'"
              :disabled="d.applied || d.remaining <= 0"
              @click="apply(d)"
            >{{ d.applied ? '已报名' : d.remaining <= 0 ? '名额已满' : '我要卖' }}</van-button>
          </div>
        </div>
        <van-empty v-if="!demands.length" description="本校暂时没有收书需求" image-size="72" />
      </van-cell-group>

      <van-cell-group inset title="我的报名" class="block">
        <div v-for="o in myOrders" :key="o.id" class="order-row">
          <div>
            <strong>{{ o.title }}</strong>
            <p class="muted">¥{{ money(o.price) }} · 报名于 {{ time(o.createdAt) }}</p>
          </div>
          <span class="status" :class="o.status.toLowerCase()">{{ orderLabel(o.status) }}</span>
        </div>
        <van-empty v-if="!myOrders.length" description="还没有报名记录" image-size="72" />
      </van-cell-group>

      <template v-if="store.user?.merchantId">
        <van-cell-group inset title="我发布的收书需求" class="block">
          <div v-for="d in myDemands" :key="d.id" class="order-row">
            <div>
              <strong>{{ d.title }}</strong>
              <p class="muted">收 {{ d.quota }} 本 · 已收 {{ d.taken }} 本 · {{ d.status === 'OPEN' ? '进行中' : '已结束' }}</p>
            </div>
            <van-button v-if="d.status === 'OPEN'" size="small" round plain type="danger" @click="closeDemand(d)">结束</van-button>
          </div>
          <van-empty v-if="!myDemands.length" description="还没有发布收书需求" image-size="72" />
        </van-cell-group>

        <van-cell-group inset title="收到的报名" class="block">
          <div v-for="o in merchantOrders" :key="o.id" class="order-row">
            <div>
              <strong>{{ o.title }}</strong>
              <p class="muted">{{ o.sellerNickname || '同学' }} · {{ o.sellerPhone || '' }} · ¥{{ money(o.price) }}</p>
            </div>
            <div class="actions">
              <van-button v-if="o.status === 'PENDING'" size="small" round type="primary" @click="accept(o)">接单</van-button>
              <van-button v-if="o.status === 'ACCEPTED'" size="small" round type="primary" @click="complete(o)">完成</van-button>
              <span v-if="o.status === 'COMPLETED' || o.status === 'CANCELLED'" class="status" :class="o.status.toLowerCase()">{{ orderLabel(o.status) }}</span>
            </div>
          </div>
          <van-empty v-if="!merchantOrders.length" description="还没有同学报名" image-size="72" />
        </van-cell-group>
      </template>
    </div>

    <van-popup v-model:show="showPublish" position="bottom" round :style="{ maxHeight: '88%' }">
      <div class="sheet">
        <h3>发布收书需求</h3>
        <van-field v-model="form.title" label="书名" placeholder="例如 高等数学（第七版）上册" maxlength="60" />
        <van-field v-model="form.price" type="number" label="收购价" placeholder="单本价格，例如 8" />
        <van-field v-model="form.quota" type="number" label="数量" placeholder="最多收几本，例如 10" />
        <van-field label="成色要求">
          <template #input>
            <div class="types">
              <button
                v-for="c in CONDITIONS"
                :key="c.value"
                type="button"
                class="type"
                :class="{ active: form.conditionLevel === c.value }"
                @click="form.conditionLevel = c.value"
              >{{ c.text }}</button>
            </div>
          </template>
        </van-field>
        <van-field v-model="form.remark" label="备注" placeholder="收货地点、时间等（选填）" maxlength="60" />
        <van-button block round type="primary" :loading="publishing" @click="publish">发布</van-button>
      </div>
    </van-popup>

    <van-popup v-model:show="showApply" position="bottom" round>
      <div class="sheet">
        <h3>报名交书</h3>
        <p class="muted">{{ applying?.title }} · 收购价 ¥{{ money(applying?.price) }}</p>
        <van-field v-model="applyForm.meetPlace" label="见面地点" placeholder="例如 图书馆西门" maxlength="60" />
        <van-field v-model="applyForm.remark" label="备注" placeholder="书况说明（选填）" maxlength="60" />
        <van-button block round type="primary" :loading="applyingBusy" @click="submitApply">确认报名</van-button>
      </div>
    </van-popup>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { showConfirmDialog, showToast } from 'vant'
import { recycleApi } from '@/api'
import { useUserStore } from '@/store/user'

const router = useRouter()
const store = useUserStore()
const demands = ref([])
const myOrders = ref([])
const myDemands = ref([])
const merchantOrders = ref([])
const showPublish = ref(false)
const showApply = ref(false)
const publishing = ref(false)
const applyingBusy = ref(false)
const applying = ref(null)
const form = reactive({ title: '', price: '', quota: '10', conditionLevel: 'GOOD', remark: '' })
const applyForm = reactive({ meetPlace: '', remark: '' })

const CONDITIONS = [
  { value: 'LIKE_NEW', text: '几乎全新' },
  { value: 'GOOD', text: '少量笔记' },
  { value: 'FAIR', text: '笔记较多' }
]

function money(v) {
  return Number(v || 0).toFixed(2)
}

function time(v) {
  return v ? String(v).replace('T', ' ').slice(0, 16) : ''
}

function conditionLabel(v) {
  return { LIKE_NEW: '几乎全新', GOOD: '少量笔记', FAIR: '笔记较多' }[v] || v
}

function orderLabel(s) {
  return { PENDING: '待接单', ACCEPTED: '已接单', COMPLETED: '已完成', CANCELLED: '已取消' }[s] || s
}

function openPublish() {
  showPublish.value = true
}

async function load() {
  try {
    const schoolId = Number(localStorage.getItem('tl_school_id')) || undefined
    const d = await recycleApi.demands({ schoolId, page: 1, size: 20 })
    demands.value = d?.records || []
  } catch {
    demands.value = []
  }
  try {
    const mine = await recycleApi.myOrders({ page: 1, size: 20 })
    myOrders.value = mine?.records || []
  } catch {
    myOrders.value = []
  }
  if (store.user?.merchantId) {
    try {
      const md = await recycleApi.myDemands({ page: 1, size: 50 })
      myDemands.value = md?.records || []
    } catch {
      myDemands.value = []
    }
    try {
      const mo = await recycleApi.merchantOrders({ page: 1, size: 50 })
      merchantOrders.value = mo?.records || []
    } catch {
      merchantOrders.value = []
    }
  }
}

function apply(d) {
  applying.value = d
  applyForm.meetPlace = ''
  applyForm.remark = ''
  showApply.value = true
}

async function submitApply() {
  if (!applyForm.meetPlace.trim()) {
    showToast('请填写见面地点')
    return
  }
  applyingBusy.value = true
  try {
    await recycleApi.apply(applying.value.id, {
      meetPlace: applyForm.meetPlace.trim(),
      remark: applyForm.remark.trim()
    })
    showToast('报名成功，等商户接单')
    showApply.value = false
    await load()
  } catch (e) {
    if (e?.code !== 40100) showToast(e?.message || '报名失败')
  } finally {
    applyingBusy.value = false
  }
}

async function publish() {
  const price = Number(form.price)
  const quota = Number(form.quota)
  if (!form.title.trim()) {
    showToast('请填写书名')
    return
  }
  if (!price || price <= 0) {
    showToast('请填写收购价')
    return
  }
  if (!quota || quota <= 0) {
    showToast('请填写收购数量')
    return
  }
  publishing.value = true
  try {
    await recycleApi.publish({
      title: form.title.trim(),
      price,
      quota,
      conditionLevel: form.conditionLevel,
      remark: form.remark.trim()
    })
    showToast('收书需求已发布')
    showPublish.value = false
    form.title = ''
    form.price = ''
    form.remark = ''
    await load()
  } catch (e) {
    if (e?.code !== 40100) showToast(e?.message || '发布失败')
  } finally {
    publishing.value = false
  }
}

async function closeDemand(d) {
  try {
    await showConfirmDialog({ title: '结束收书', message: `确定结束「${d.title}」的收书吗？`, confirmButtonText: '结束' })
  } catch {
    return
  }
  try {
    await recycleApi.close(d.id)
    showToast('已结束')
    await load()
  } catch (e) {
    showToast(e?.message || '操作失败')
  }
}

async function accept(o) {
  try {
    await recycleApi.accept(o.id)
    showToast('已接单')
    await load()
  } catch (e) {
    showToast(e?.message || '操作失败')
  }
}

async function complete(o) {
  try {
    await recycleApi.complete(o.id)
    showToast('已完成收书')
    await load()
  } catch (e) {
    showToast(e?.message || '操作失败')
  }
}

onMounted(load)
</script>

<style scoped>
.recycle-page {
  background: var(--bg);
  min-height: 100vh;
  padding-bottom: 26px;
}
.container {
  padding: 12px;
}
.intro {
  background: linear-gradient(150deg, #1e6448, #3f9c76);
  color: #fff;
  border-radius: 18px;
  padding: 18px;
  margin-bottom: 6px;
}
.intro h2 {
  margin: 0 0 6px;
  font-size: 19px;
}
.intro p {
  margin: 0;
  font-size: 12px;
  line-height: 1.6;
  opacity: 0.88;
}
.publish-btn {
  margin-top: 12px;
  background: #fff;
  color: #1e6448;
  font-weight: 700;
  border: 0;
}
.block {
  margin-top: 12px;
}
.demand,
.order-row {
  padding: 12px 16px;
  border-bottom: 1px solid var(--line, #eee);
}
.demand:last-child,
.order-row:last-child {
  border-bottom: 0;
}
.demand-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
}
.demand-head strong {
  font-size: 14px;
  color: var(--ink);
}
.price {
  color: #c4562a;
  font-weight: 800;
  font-size: 15px;
  white-space: nowrap;
}
.demand p,
.order-row p {
  margin: 5px 0 8px;
  font-size: 11px;
  line-height: 1.5;
}
.demand-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
.order-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
}
.actions {
  display: flex;
  align-items: center;
  gap: 6px;
}
.status {
  font-size: 11px;
  padding: 2px 8px;
  border-radius: 999px;
  background: #f2f3f5;
  color: #666;
  white-space: nowrap;
}
.status.pending {
  background: #fff7e6;
  color: #ad6800;
}
.status.accepted {
  background: #eef4ff;
  color: #3d6ea8;
}
.status.completed {
  background: #e8f7ef;
  color: #1e8a5a;
}
.status.cancelled {
  background: #f2f3f5;
  color: #999;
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
  padding: 4px 10px;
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

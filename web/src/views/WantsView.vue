<template>
  <div class="page wants-page">
    <van-nav-bar title="求购广场" left-arrow @click-left="goBack" />

    <section class="hero card">
      <div class="hero-main">
        <div class="hero-title">想要的书，让同学送上门</div>
        <div class="hero-sub">发布求购 · 卖家应征 · 线下验货，2 元 / 本校一次</div>
      </div>
      <van-button size="small" type="primary" round @click="openPublish">发布求购</van-button>
    </section>

    <div class="switch-row">
      <button :class="['switch', tab === 'square' && 'on']" @click="tab = 'square'">广场</button>
      <button :class="['switch', tab === 'mine' && 'on']" @click="tab = 'mine'">我的求购</button>
      <button :class="['switch', tab === 'replies' && 'on']" @click="tab = 'replies'">我的应征</button>
    </div>

    <van-empty v-if="!loading && !current.length" description="这里还没有求购，发布一条试试" />
    <div v-for="item in current" :key="item.id" class="card want-card">
      <div class="want-head">
        <div class="want-title">{{ item.title }}</div>
        <span :class="['status', item.status === 'OPEN' ? 'open' : 'done']">{{ statusText(item.status) }}</span>
      </div>
      <div class="want-price">
        <b>¥{{ money(item.priceMin) }} ~ ¥{{ money(item.priceMax) }}</b>
        <span class="qty">求 {{ item.quantity }} 本</span>
      </div>
      <div class="want-note" v-if="item.note">{{ item.note }}</div>
      <div class="want-meta">
        <span>{{ item.buyerName || '同学' }}</span>
        <span v-if="item.replyCount">· {{ item.replyCount }} 人应征</span>
        <span v-if="item.schoolName">· {{ item.schoolName }}</span>
      </div>
      <div class="want-actions">
        <template v-if="tab === 'square'">
          <van-button v-if="!item.mine" size="small" type="primary" plain round @click="openReply(item)">我能卖</van-button>
          <van-button v-if="item.mine" size="small" plain round @click="openReplies(item)">查看应征</van-button>
          <van-button v-if="item.mine" size="small" plain round @click="closeWant(item)">关闭</van-button>
        </template>
        <template v-else-if="tab === 'mine'">
          <van-button size="small" plain round @click="openReplies(item)">应征（{{ item.replyCount || 0 }}）</van-button>
          <van-button size="small" plain round @click="closeWant(item)">关闭</van-button>
        </template>
        <template v-else>
          <span class="reply-status">{{ replyText(item.status) }}</span>
          <van-button
            v-if="item.status === 'ACCEPTED'"
            size="small"
            plain
            round
            @click="openChat(item)"
          >联系买家</van-button>
        </template>
      </div>
    </div>

    <van-popup v-model:show="showPublish" position="bottom" round :style="{ maxHeight: '86%' }">
      <div class="sheet">
        <div class="sheet-title">发布求购</div>
        <van-field v-model="form.title" label="书名" placeholder="如：数据结构与算法分析（第 2 版）" maxlength="60" />
        <div class="field-row">
          <van-field v-model="form.priceMin" type="number" label="最低价" placeholder="0" />
          <van-field v-model="form.priceMax" type="number" label="最高价" placeholder="0" />
        </div>
        <van-field v-model="form.quantity" type="digit" label="册数" placeholder="1" maxlength="2" />
        <van-field v-model="form.note" type="textarea" rows="2" maxlength="200" label="备注" placeholder="品相要求、面交地点、截止时间…" />
        <div class="fee-line">
          发布费用 <b>¥{{ wantFee }}</b> <span>（2 元 / 本，本校可见）</span>
        </div>
        <van-button type="primary" block round :loading="submitting" @click="submitPublish">确认发布</van-button>
      </div>
    </van-popup>

    <van-popup v-model:show="showReply" position="bottom" round>
      <div class="sheet">
        <div class="sheet-title">应征《{{ activeWant?.title }}》</div>
        <van-field v-model="replyForm.price" type="number" label="报价" placeholder="如 18" />
        <van-field v-model="replyForm.message" type="textarea" rows="2" maxlength="200" label="说明" placeholder="成色、笔记、可面交时间" />
        <van-button type="primary" block round :loading="submitting" @click="submitReply">提交应征</van-button>
      </div>
    </van-popup>

    <van-popup v-model:show="showReplies" position="bottom" round :style="{ maxHeight: '80%' }">
      <div class="sheet">
        <div class="sheet-title">应征列表</div>
        <van-empty v-if="!replies.length" description="还没有人应征" />
        <div v-for="r in replies" :key="r.id" class="reply-row">
          <div class="reply-main">
            <div class="reply-name">{{ r.sellerName || '同学' }} <span class="reply-price">¥{{ money(r.price) }}</span></div>
            <div class="reply-msg">{{ r.message || '—' }}</div>
          </div>
          <span :class="['status', r.status === 'PENDING' ? 'open' : 'done']">{{ replyText(r.status) }}</span>
          <van-button v-if="r.status === 'PENDING'" size="mini" type="primary" round @click="acceptReply(r)">选他</van-button>
        </div>
        <van-button plain block round @click="showReplies = false">关闭</van-button>
      </div>
    </van-popup>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { showConfirmDialog, showSuccessToast, showToast } from 'vant'
import { wantApi } from '@/api'
import { useSchoolStore } from '@/store/school'
import { useUserStore } from '@/store/user'

const router = useRouter()
const school = useSchoolStore()
const user = useUserStore()

const tab = ref('square')
const loading = ref(false)
const submitting = ref(false)
const square = ref([])
const mineList = ref([])
const replyList = ref([])
const replies = ref([])
const showPublish = ref(false)
const showReply = ref(false)
const showReplies = ref(false)
const activeWant = ref(null)
const form = reactive({ title: '', priceMin: '', priceMax: '', quantity: '1', note: '' })
const replyForm = reactive({ price: '', message: '' })
const wantFee = computed(() => {
  const n = Math.max(1, Number(form.quantity) || 1)
  return (2 * n).toFixed(2)
})
const current = computed(() => (tab.value === 'square' ? square.value : tab.value === 'mine' ? mineList.value : replyList.value))

function money(v) {
  return Number(v || 0).toFixed(2)
}
function statusText(s) {
  return { OPEN: '求购中', MATCHED: '已匹配', CLOSED: '已关闭' }[s] || s
}
function replyText(s) {
  return { PENDING: '待选择', ACCEPTED: '已选中', REJECTED: '未选中' }[s] || s
}
function goBack() {
  router.back()
}

async function loadSquare() {
  loading.value = true
  try {
    const res = await wantApi.list({ schoolId: school.id || undefined, page: 1, size: 20 })
    square.value = res.records || []
  } finally {
    loading.value = false
  }
}
async function loadMine() {
  const res = await wantApi.mine({ page: 1, size: 20 })
  mineList.value = res.records || []
}
async function loadReplies() {
  const res = await wantApi.myReplies({ page: 1, size: 20 })
  replyList.value = res.records || []
}

function openPublish() {
  if (!user.isLogin) {
    router.push('/login')
    return
  }
  showPublish.value = true
}
async function submitPublish() {
  if (!form.title.trim()) {
    showToast('请填写书名')
    return
  }
  const min = Number(form.priceMin || 0)
  const max = Number(form.priceMax || 0)
  if (min < 0 || max < 0 || min > max) {
    showToast('价格区间不正确')
    return
  }
  submitting.value = true
  try {
    await wantApi.publish({
      title: form.title.trim(),
      priceMin: min,
      priceMax: max,
      quantity: Number(form.quantity) || 1,
      note: form.note.trim(),
      channel: 'MOCK',
      schoolId: school.id || undefined
    })
    showSuccessToast('求购已发布')
    showPublish.value = false
    form.title = ''
    form.priceMin = ''
    form.priceMax = ''
    form.quantity = '1'
    form.note = ''
    await loadSquare()
    await loadMine()
  } finally {
    submitting.value = false
  }
}

function openReply(item) {
  if (!user.isLogin) {
    router.push('/login')
    return
  }
  activeWant.value = item
  replyForm.price = ''
  replyForm.message = ''
  showReply.value = true
}
async function submitReply() {
  const price = Number(replyForm.price)
  if (!(price > 0)) {
    showToast('请填写报价')
    return
  }
  submitting.value = true
  try {
    await wantApi.reply(activeWant.value.id, { price, message: replyForm.message })
    showSuccessToast('应征已提交，等待买家选择')
    showReply.value = false
    await loadSquare()
    await loadReplies()
  } finally {
    submitting.value = false
  }
}

async function openReplies(item) {
  activeWant.value = item
  const list = await wantApi.replies(item.id)
  replies.value = Array.isArray(list) ? list : []
  showReplies.value = true
}
async function acceptReply(r) {
  await showConfirmDialog({ title: '选中这位卖家？', message: '选中后其他应征将自动落选，请线下验货交易。' })
  await wantApi.accept(r.id)
  showSuccessToast('已选中，等待线下交易')
  showReplies.value = false
  await loadSquare()
  await loadMine()
}
async function closeWant(item) {
  await showConfirmDialog({ title: '关闭求购？', message: '关闭后不再展示，也不能再收到应征。' })
  await wantApi.close(item.id)
  showSuccessToast('已关闭')
  await loadSquare()
  await loadMine()
}
function openChat(item) {
  router.push({ path: '/messages', query: { listingId: item.textbookId || undefined } })
}

onMounted(async () => {
  await school.load()
  await Promise.all([loadSquare(), loadMine(), loadReplies()])
})
</script>

<style scoped>
.wants-page { padding-bottom: 32px; }
.hero { display: flex; align-items: center; gap: 12px; margin: 12px; padding: 16px; background: linear-gradient(135deg, #1f5c43, #2f7a58); color: #fff; }
.hero-main { flex: 1; }
.hero-title { font-size: 16px; font-weight: 700; }
.hero-sub { margin-top: 4px; font-size: 11px; opacity: 0.86; }
.switch-row { display: flex; gap: 8px; padding: 0 12px 8px; }
.switch { border: 0; background: #fff; color: #5c6b64; border-radius: 999px; padding: 6px 14px; font-size: 12px; }
.switch.on { background: #e6f2ea; color: #1f5c43; font-weight: 600; }
.want-card { margin: 0 12px 10px; }
.want-head { display: flex; justify-content: space-between; gap: 8px; }
.want-title { font-weight: 600; font-size: 14px; color: #1c2621; }
.status { flex: none; font-size: 10px; border-radius: 999px; padding: 2px 8px; }
.status.open { background: #e6f2ea; color: #1f5c43; }
.status.done { background: #f1f2f1; color: #8a948f; }
.want-price { margin-top: 6px; color: #b3452f; font-size: 13px; display: flex; align-items: baseline; gap: 8px; }
.qty { color: #8a948f; font-size: 11px; }
.want-note { margin-top: 6px; font-size: 12px; color: #4b5751; line-height: 1.5; }
.want-meta { margin-top: 6px; font-size: 11px; color: #9aa39e; }
.want-actions { display: flex; gap: 8px; margin-top: 10px; justify-content: flex-end; }
.reply-status { font-size: 12px; color: #1f5c43; }
.sheet { padding: 18px 16px 26px; }
.sheet-title { font-size: 16px; font-weight: 700; margin-bottom: 10px; }
.field-row { display: flex; }
.fee-line { margin: 12px 0; font-size: 12px; color: #5c6b64; }
.fee-line b { color: #b3452f; font-size: 15px; }
.fee-line span { color: #9aa39e; }
.reply-row { display: flex; align-items: center; gap: 8px; padding: 10px 0; border-bottom: 1px solid #f0f2f0; }
.reply-main { flex: 1; min-width: 0; }
.reply-name { font-size: 13px; font-weight: 600; }
.reply-price { color: #b3452f; margin-left: 6px; }
.reply-msg { font-size: 11px; color: #8a948f; margin-top: 2px; }
</style>

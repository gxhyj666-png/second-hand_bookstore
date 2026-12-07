<template>
  <div class="page wants-page">
    <van-nav-bar title="求购广场" left-arrow @click-left="goBack" />

    <section class="hero card">
      <div class="hero-main">
        <div class="hero-title">想要的书，让同学送上门</div>
        <div class="hero-sub">发布求购 · 卖家应征 · 线下验货，2 元 / 本，支付后发布</div>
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
        <span :class="['status', item.status === 'OPEN' ? 'open' : item.status === 'PENDING_PAY' ? 'pay' : 'done']">{{ statusText(item.status) }}</span>
      </div>
      <div class="want-price">
        <b>¥{{ money(item.priceMin) }} ~ ¥{{ money(item.priceMax) }}</b>
        <span class="qty">求 {{ item.quantity }} 本</span>
      </div>
      <div class="want-note" v-if="item.note">{{ item.note }}</div>
      <div class="want-images" v-if="item.images && item.images.length">
        <img v-for="(img, i) in item.images.slice(0, 4)" :key="i" :src="mediaUrl(img)" alt="求购图片" @click="previewImages(item.images, i)" />
        <span v-if="item.images.length > 4" class="more">+{{ item.images.length - 4 }}</span>
      </div>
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
          <template v-if="item.status === 'PENDING_PAY'">
            <van-button size="small" type="primary" round @click="continuePay(item)">去支付 ¥{{ money(item.fee) }}</van-button>
            <van-button size="small" plain round @click="closeWant(item)">取消发布</van-button>
          </template>
          <template v-else>
            <van-button size="small" plain round @click="openReplies(item)">应征（{{ item.replyCount || 0 }}）</van-button>
            <van-button size="small" plain round @click="closeWant(item)">关闭</van-button>
          </template>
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

    <van-popup v-model:show="showPublish" position="bottom" round :style="{ maxHeight: '88%' }">
      <div class="sheet publish-sheet">
        <div class="sheet-title">发布求购</div>
        <van-field v-model="form.title" label="书名" placeholder="如：数据结构与算法分析（第 2 版）" maxlength="60" />
        <div class="field-row">
          <van-field v-model="form.priceMin" type="number" label="最低价" placeholder="0" />
          <van-field v-model="form.priceMax" type="number" label="最高价" placeholder="0" />
        </div>
        <van-field v-model="form.quantity" type="digit" label="册数" placeholder="1" maxlength="2" />
        <van-field v-model="form.note" type="textarea" rows="2" maxlength="200" label="备注" placeholder="品相要求、面交地点、截止时间…" />
        <div class="upload-block">
          <div class="upload-label">补充图片<span class="opt">（选填，最多 6 张）</span></div>
          <van-uploader
            v-model="imageList"
            multiple
            :max-count="6"
            :after-read="afterRead"
            :before-delete="beforeDelete"
            upload-text="上传图片"
          />
          <div class="upload-tip">可上传想要的版本封面、品相要求示例；不传图片也能发布</div>
        </div>
        <div class="fee-line">
          发布费用 <b>¥{{ wantFee }}</b> <span>（2 元 / 本，支付成功后才会展示给同学）</span>
        </div>
        <van-button type="primary" block round :loading="submitting" @click="submitPublish">确认发布并支付</van-button>
      </div>
    </van-popup>

    <van-popup v-model:show="showPay" position="bottom" round :close-on-click-overlay="false">
      <div class="sheet pay-sheet">
        <div class="sheet-title">支付求购发布费</div>
        <p class="pay-amount">¥{{ payInfo.amount }}</p>
        <div class="qr-box">
          <img v-if="payInfo.qrImage" :src="`data:image/png;base64,${payInfo.qrImage}`" alt="微信支付二维码" />
          <div v-else class="qr-empty">{{ payInfo.loading ? '二维码生成中…' : '二维码已失效' }}</div>
        </div>
        <p class="pay-tip">请用微信扫码支付，<b>支付成功后求购才会发布</b>；未支付不会出现在广场。</p>
        <p class="pay-tip sub" v-if="payInfo.payNo">支付单号 {{ payInfo.payNo }}</p>
        <van-button type="primary" block round :loading="payChecking" @click="checkPayNow">我已完成支付</van-button>
        <van-button v-if="payInfo.expired" plain block round class="mt8" @click="retryPay">重新获取二维码</van-button>
        <van-button plain block round class="mt8" @click="closePay">稍后支付</van-button>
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
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { showConfirmDialog, showImagePreview, showSuccessToast, showToast } from 'vant'
import { fileApi, wantApi } from '@/api'
import { useSchoolStore } from '@/store/school'
import { useUserStore } from '@/store/user'
import { mediaUrl } from '@/utils/format'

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
/** van-uploader 的文件列表：每项额外挂 serverUrl 保存上传后的站内地址 */
const imageList = ref([])
const form = reactive({ title: '', priceMin: '', priceMax: '', quantity: '1', note: '' })
const replyForm = reactive({ price: '', message: '' })

// --------------------------------------------------------------- 发布费支付
const showPay = ref(false)
const payChecking = ref(false)
const payInfo = reactive({ demandId: null, amount: '0.00', payNo: '', qrImage: '', expired: false, loading: false })
let payTimer = null
const wantFee = computed(() => {
  const n = Math.max(1, Number(form.quantity) || 1)
  return (2 * n).toFixed(2)
})
const current = computed(() => (tab.value === 'square' ? square.value : tab.value === 'mine' ? mineList.value : replyList.value))

function money(v) {
  return Number(v || 0).toFixed(2)
}
function statusText(s) {
  return { PENDING_PAY: '待支付', OPEN: '求购中', MATCHED: '已匹配', CLOSED: '已关闭' }[s] || s
}
function previewImages(list, index) {
  const images = (list || []).map(mediaUrl).filter(Boolean)
  if (images.length) showImagePreview({ images, startPosition: index || 0 })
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

/** 多图上传：选几张传几张，失败的会在缩略图上标红，用户可删除重传 */
async function afterRead(file) {
  const items = Array.isArray(file) ? file : [file]
  for (const item of items) {
    item.status = 'uploading'
    item.message = '上传中'
    try {
      const res = await fileApi.upload(item.file, 'image')
      item.serverUrl = res?.url || res?.path || ''
      item.status = item.serverUrl ? 'done' : 'failed'
      item.message = item.serverUrl ? '' : '上传失败'
    } catch {
      item.status = 'failed'
      item.message = '上传失败'
    }
  }
}

function beforeDelete() {
  return true
}

function uploadedImages() {
  return imageList.value
    .filter((x) => x && x.serverUrl && x.status !== 'failed')
    .map((x) => x.serverUrl)
}

function resetPublishForm() {
  form.title = ''
  form.priceMin = ''
  form.priceMax = ''
  form.quantity = '1'
  form.note = ''
  imageList.value = []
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
  if (imageList.value.some((x) => x.status === 'uploading')) {
    showToast('图片还在上传，请稍候')
    return
  }
  submitting.value = true
  try {
    const res = await wantApi.publish({
      title: form.title.trim(),
      priceMin: min,
      priceMax: max,
      quantity: Number(form.quantity) || 1,
      note: form.note.trim(),
      images: uploadedImages(),
      schoolId: school.id || undefined
    })
    showPublish.value = false
    resetPublishForm()
    await Promise.all([loadSquare(), loadMine()])
    if (res?.needPay) {
      await openPay(res)
    } else {
      showSuccessToast('求购已发布')
    }
  } finally {
    submitting.value = false
  }
}

// --------------------------------------------------------------- 发布费扫码支付

/** 支付成功后刷新广场与我的求购；未支付的需求只有自己能看到 */
async function refreshAfterPay() {
  await Promise.all([loadSquare(), loadMine()])
}

async function openPay(data) {
  const demand = data?.demand || {}
  payInfo.demandId = demand.id || data?.demandId || null
  payInfo.amount = Number(data?.fee ?? demand.fee ?? 0).toFixed(2)
  payInfo.payNo = data?.payNo || ''
  payInfo.qrImage = data?.qrImage || ''
  payInfo.expired = !payInfo.qrImage
  payInfo.loading = false
  showPay.value = true
  if (payInfo.qrImage) {
    startPayPolling()
  }
}

function startPayPolling() {
  stopPayPolling()
  payTimer = setInterval(checkPayOnce, 3000)
}

function stopPayPolling() {
  if (payTimer) {
    clearInterval(payTimer)
    payTimer = null
  }
}

async function checkPayOnce() {
  if (!payInfo.demandId) return
  try {
    const s = await wantApi.payStatus(payInfo.demandId)
    if (s.demandStatus === 'OPEN') {
      stopPayPolling()
      showPay.value = false
      showSuccessToast('支付成功，求购已发布')
      await refreshAfterPay()
    } else if (s.demandStatus === 'CLOSED') {
      stopPayPolling()
      showPay.value = false
      showToast('求购已关闭，本次未完成支付')
      await loadMine()
    } else if (s.payStatus === 'FAILED') {
      stopPayPolling()
      payInfo.qrImage = ''
      payInfo.expired = true
    }
  } catch {
    // 轮询失败静默重试，避免弹层里反复弹错误提示
  }
}

async function checkPayNow() {
  payChecking.value = true
  try {
    await checkPayOnce()
  } finally {
    payChecking.value = false
  }
}

/** 二维码过期后重新下单（旧的预支付单会被关闭） */
async function retryPay() {
  if (!payInfo.demandId) return
  payInfo.loading = true
  try {
    const res = await wantApi.pay(payInfo.demandId)
    if (res?.needPay) {
      payInfo.payNo = res.payNo || ''
      payInfo.qrImage = res.qrImage || ''
      payInfo.expired = !payInfo.qrImage
      if (payInfo.qrImage) startPayPolling()
    } else {
      stopPayPolling()
      showPay.value = false
      showSuccessToast('支付成功，求购已发布')
      await refreshAfterPay()
    }
  } finally {
    payInfo.loading = false
  }
}

function closePay() {
  showPay.value = false
  stopPayPolling()
}

/** 「我的求购」里待支付的草稿：继续支付 */
async function continuePay(item) {
  try {
    const res = await wantApi.pay(item.id)
    if (res?.needPay) {
      await openPay({ ...res, demand: { ...item, fee: item.fee } })
    } else {
      showSuccessToast('支付成功，求购已发布')
      await refreshAfterPay()
    }
  } catch {
    // 请求层已经提示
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
  const pending = item.status === 'PENDING_PAY'
  await showConfirmDialog({
    title: pending ? '取消这条求购？' : '关闭求购？',
    message: pending ? '还没有支付发布费，取消后本次填写的内容不会保留。' : '关闭后不再展示，也不能再收到应征。'
  })
  await wantApi.close(item.id)
  showSuccessToast(pending ? '已取消发布' : '已关闭')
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

onBeforeUnmount(() => {
  stopPayPolling()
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
.status.pay { background: #fff3e0; color: #b26a00; }
.want-images { display: flex; gap: 6px; margin-top: 8px; align-items: center; }
.want-images img { width: 56px; height: 56px; object-fit: cover; border-radius: 6px; background: #f4f5f4; }
.want-images .more { font-size: 11px; color: #9aa39e; }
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

/* 发布弹层：多图上传 */
.publish-sheet { max-height: 88vh; overflow-y: auto; }
.upload-block { padding: 10px 0 2px; }
.upload-label { font-size: 13px; color: #1c2621; margin-bottom: 8px; }
.upload-label .opt { color: #9aa39e; font-size: 12px; }
.upload-tip { margin-top: 6px; font-size: 11px; color: #9aa39e; line-height: 1.5; }

/* 发布费支付弹层 */
.pay-sheet { text-align: center; }
.pay-amount { margin: 4px 0 10px; font-size: 26px; font-weight: 700; color: #b3452f; }
.qr-box { display: flex; justify-content: center; align-items: center; min-height: 220px; }
.qr-box img { width: 200px; height: 200px; border-radius: 8px; }
.qr-empty { font-size: 12px; color: #9aa39e; }
.pay-tip { margin: 10px 0 2px; font-size: 12px; color: #4b5751; line-height: 1.6; }
.pay-tip b { color: #b3452f; }
.pay-tip.sub { color: #9aa39e; font-size: 11px; margin-bottom: 12px; }
.mt8 { margin-top: 8px; }
</style>

<template>
  <div class="page wants-page">
    <van-nav-bar title="求购广场" left-arrow @click-left="goBack" />

    <section class="hero card">
      <div class="hero-main">
        <div class="hero-title">想要的书，让同学送上门</div>
        <div class="hero-sub">发布求购 · 自动匹配在售书 · 线下验货；免费发布，可选 2 元/本加急置顶 3 天</div>
      </div>
      <van-button size="small" type="primary" round @click="openPublish()">发布求购</van-button>
    </section>

    <div class="switch-row">
      <button :class="['switch', tab === 'square' && 'on']" @click="tab = 'square'">广场</button>
      <button :class="['switch', tab === 'mine' && 'on']" @click="tab = 'mine'">我的求购</button>
      <button :class="['switch', tab === 'replies' && 'on']" @click="tab = 'replies'">我的应征</button>
    </div>

    <div v-if="tab === 'square'" class="filter-row card">
      <van-field
        v-model="filter.isbn"
        label="ISBN"
        placeholder="按 ISBN 精准筛选"
        maxlength="20"
        clearable
        @keyup.enter="searchSquare"
      />
      <van-field
        v-model="filter.keyword"
        label="书名"
        placeholder="关键字"
        maxlength="30"
        clearable
        @keyup.enter="searchSquare"
      />
      <div class="filter-actions">
        <van-button size="small" type="primary" round @click="searchSquare">筛选</van-button>
        <van-button size="small" plain round @click="resetFilter">重置</van-button>
      </div>
    </div>

    <van-empty v-if="!loading && !current.length" description="这里还没有求购，发布一条试试" />
    <div v-for="item in current" :key="item.id" class="card want-card">
      <div class="want-head">
        <div class="want-title">{{ item.title }}</div>
        <span :class="['status', item.status === 'OPEN' ? 'open' : item.status === 'PENDING_PAY' ? 'pay' : 'done']">{{ statusText(item) }}</span>
      </div>
      <div class="want-tags">
        <span v-if="item.boosted" class="tag boost">加急置顶</span>
        <span v-if="item.boosted && item.boostUntil" class="tag boost-until">至 {{ formatDateTime(item.boostUntil) }}（加急 ¥{{ money(item.boostPrice ?? boostUnitPrice) }}/本）</span>
        <span v-if="item.isbn" class="tag">ISBN {{ item.isbn }}</span>
        <span v-if="item.conditionLevel" class="tag">{{ conditionText(item.conditionLevel) }}</span>
        <span v-if="item.expireAt && item.status === 'OPEN'" class="tag warn">{{ expireText(item) }}</span>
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
      <div v-if="item.videoUrl" class="want-video" @click="openVideo(item.videoUrl)">
        <van-icon name="video-o" size="16" />
        <span>查看求购视频</span>
      </div>
      <div class="want-meta">
        <span>{{ item.buyerName || '同学' }}</span>
        <span v-if="item.replyCount">· {{ item.replyCount }} 人应征</span>
      </div>
      <div class="want-actions">
        <template v-if="tab === 'square'">
          <van-button v-if="!item.mine && item.myMatchCount > 0" size="small" type="primary" plain round @click="openReply(item)">我能卖</van-button>
          <span v-if="!item.mine && !(item.myMatchCount > 0)" class="no-match">暂无匹配的在售书</span>
          <van-button v-if="item.mine" size="small" plain round @click="openReplies(item)">查看应征</van-button>
          <van-button v-if="item.mine" size="small" plain round @click="closeWant(item)">关闭</van-button>
        </template>
        <template v-else-if="tab === 'mine'">
          <template v-if="item.status === 'PENDING_PAY'">
            <van-button size="small" type="primary" round @click="continuePay(item)">继续支付 ¥{{ money(item.fee) }}</van-button>
            <van-button size="small" plain round @click="closeWant(item)">取消发布</van-button>
          </template>
          <template v-else>
            <van-button v-if="canRepublish(item)" size="small" type="primary" plain round @click="openPublish(item)">重新发布</van-button>
            <van-button size="small" plain round @click="openReplies(item)">应征（{{ item.replyCount || 0 }}）</van-button>
            <van-button v-if="item.status === 'OPEN'" size="small" plain round @click="closeWant(item)">关闭</van-button>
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

    <van-popup v-model:show="showPublish" position="bottom" round :style="{ maxHeight: '90%' }">
      <div class="sheet publish-sheet">
        <div class="sheet-title">{{ republishFrom ? '重新发布求购' : '发布求购' }}</div>
        <van-field v-model="form.isbn" label="ISBN" placeholder="选填，填了按 ISBN 精准匹配在售书" maxlength="20">
          <template #button>
            <van-button size="small" type="primary" plain round :loading="isbnLoading" @click="lookupIsbn">识别</van-button>
          </template>
        </van-field>
        <van-field v-model="form.title" label="书名" placeholder="如：数据结构与算法分析（第 2 版）" maxlength="60" />
        <van-field
          v-model="form.conditionText"
          label="期望成色"
          readonly
          is-link
          placeholder="选择成色"
          @click="showCondition = true"
        />
        <div class="field-row">
          <van-field v-model="form.priceMin" type="number" label="最低价" placeholder="0" />
          <van-field v-model="form.priceMax" type="number" label="最高价" placeholder="0" />
        </div>
        <van-field v-model="form.quantity" type="digit" label="册数" placeholder="1" maxlength="2" />
        <van-field v-model="form.expireDate" type="date" label="截止时间" placeholder="不填默认 7 天后" />
        <div class="quick-days">
          <span>快速选择：</span>
          <button v-for="d in [3, 7, 15]" :key="d" type="button" class="day-chip" @click="setExpireDays(d)">{{ d }} 天</button>
        </div>
        <van-field v-model="form.note" type="textarea" rows="2" maxlength="200" label="备注" placeholder="品相要求、面交地点等" />
        <div class="upload-block">
          <div class="upload-label">补充图片<span class="opt">（选填，张数不限）</span></div>
          <van-uploader
            v-model="imageList"
            multiple
            :after-read="afterRead"
            :before-delete="beforeDelete"
            upload-text="上传图片"
          />
          <div class="upload-tip">可上传想要的版本封面、品相要求示例；不传图片也能发布</div>
        </div>
        <div class="upload-block">
          <div class="upload-label">展示视频<span class="opt">（选填）</span></div>
          <DemoUploader v-model="form.videoUrl" label="上传视频" kind="video" file-key="want-video" />
        </div>
        <div class="boost-block">
          <van-checkbox v-model="form.boost" icon-size="16px" checked-color="#1f5c43">
            加急置顶（{{ money(boostUnitPrice) }} 元/本，置顶 3 天）
          </van-checkbox>
          <p class="boost-tip">
            <template v-if="form.boost">
              加急费用 ¥{{ wantFee }}（{{ money(boostUnitPrice) }} 元/本 × {{ Math.max(1, Number(form.quantity) || 1) }} 本），支付成功后发布并置顶 3 天；未支付不会展示在广场。
            </template>
            <template v-else>不加急免费发布，提交后立即展示在广场。</template>
          </p>
          <p v-if="form.boost && payMethodsLoaded && !anyChannelUsable" class="boost-warn">
            当前支付渠道不可用，暂时无法加急置顶，可取消勾选免费发布。
          </p>
        </div>
        <div class="fee-line">
          <template v-if="form.boost">
            加急置顶费用 <b>¥{{ wantFee }}</b> <span>（{{ money(boostUnitPrice) }} 元 / 本，支付成功后发布并置顶 3 天）</span>
          </template>
          <template v-else>发布费用 <b>免费</b> <span>（不加急免费发布，提交后立即展示给同学）</span></template>
        </div>
        <van-button type="primary" block round :loading="submitting" @click="submitPublish">确认发布</van-button>
      </div>
    </van-popup>

    <van-popup v-model:show="showChannel" position="bottom" round :close-on-click-overlay="false">
      <div class="sheet channel-sheet">
        <div class="sheet-title">选择支付渠道</div>
        <p class="channel-amount">加急置顶费用 <b>¥{{ pendingFee }}</b><span>（{{ money(boostUnitPrice) }} 元 / 本）</span></p>
        <button class="channel-item" type="button" :disabled="submitting || !wechatAvailable" @click="payWithChannel('WECHAT')">
          <span class="ch-name">微信支付</span>
          <span class="ch-desc">{{ wechatAvailable ? '支付到账后才发布求购' : '暂未开通：商户验签材料未就绪，暂时不能发布求购' }}</span>
        </button>
        <button class="channel-item" type="button" :disabled="submitting || !alipayUsable" @click="payWithChannel('ALIPAY')">
          <span class="ch-name">支付宝</span>
          <span class="ch-desc">{{ alipayUsable ? '跳转支付宝收银台，支付到账后才发布' : (isMobile() ? '支付宝暂未开通' : 'PC 网页端仅支持微信扫码') }}</span>
        </button>
        <p v-if="alipayHint && alipayUsable && isWechatBrowser()" class="channel-tip">{{ alipayHint }}</p>
        <p v-if="!wechatAvailable && wechatHint" class="channel-tip">{{ wechatHint }}</p>
        <p class="channel-tip">支付未到账（含中途退出）时求购不会发布，也不会出现在广场；PC 端只出微信二维码。</p>
        <van-button plain block round :disabled="submitting" @click="cancelChannel">取消</van-button>
      </div>
    </van-popup>

    <van-popup v-model:show="showCondition" position="bottom" round>
      <van-picker
        :columns="conditionColumns"
        @confirm="onConditionConfirm"
        @cancel="showCondition = false"
      />
    </van-popup>

    <van-popup v-model:show="showPay" position="bottom" round :close-on-click-overlay="false">
      <div class="sheet pay-sheet">
        <div class="sheet-title">支付求购发布费</div>
        <p class="pay-amount">¥{{ payInfo.amount }}</p>
        <template v-if="payInfo.redirectUrl">
          <p class="pay-tip">已为你打开{{ payInfo.payMode === 'alipay_wap' ? '支付宝' : '微信' }}收银台，若没有自动跳转请点下方按钮。<b>支付成功后求购才会发布</b>。</p>
          <van-button type="primary" block round @click="openRedirectPay">打开支付页面</van-button>
          <van-button plain block round class="mt8" @click="checkPayNow">我已完成支付</van-button>
        </template>
        <template v-else>
          <div class="qr-box">
            <img v-if="payInfo.qrImage" :src="`data:image/png;base64,${payInfo.qrImage}`" alt="微信支付二维码" />
            <div v-else class="qr-empty">{{ payInfo.loading ? '二维码生成中…' : '二维码已失效' }}</div>
          </div>
          <p class="pay-tip">请用微信扫码支付，<b>支付成功后求购才会发布</b>；未支付不会出现在广场。</p>
          <van-button type="primary" block round :loading="payChecking" @click="checkPayNow">我已完成支付</van-button>
          <van-button v-if="payInfo.expired" plain block round class="mt8" @click="retryPay">重新获取二维码</van-button>
        </template>
        <p class="pay-tip sub" v-if="payInfo.payNo">支付单号 {{ payInfo.payNo }}</p>
        <van-button plain block round class="mt8" @click="closePay">稍后支付</van-button>
      </div>
    </van-popup>

    <van-popup v-model:show="showReply" position="bottom" round :style="{ maxHeight: '80%' }">
      <div class="sheet">
        <div class="sheet-title">应征《{{ activeWant?.title }}》</div>
        <div class="match-tip">从你在售的教材中自动匹配，选中一本报价（价格可手动改）</div>
        <van-empty v-if="!matches.length" description="你没有与该求购匹配的在售教材" />
        <div
          v-for="m in matches"
          :key="m.id"
          :class="['match-row', replyForm.listingId === m.id && 'on']"
          @click="chooseMatch(m)"
        >
          <img v-if="m.coverUrl" :src="mediaUrl(m.coverUrl)" alt="" />
          <div class="match-main">
            <div class="match-title">{{ m.title }}</div>
            <div class="match-sub">¥{{ money(m.price) }} · {{ conditionText(m.condition) }}</div>
          </div>
          <van-icon v-if="replyForm.listingId === m.id" name="success" color="#1f5c43" />
        </div>
        <van-field v-model="replyForm.price" type="number" label="报价" placeholder="如 18" />
        <van-field v-model="replyForm.message" type="textarea" rows="2" maxlength="200" label="说明" placeholder="成色、笔记、可面交时间" />
        <van-button type="primary" block round :loading="submitting" :disabled="!matches.length" @click="submitReply">提交应征</van-button>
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

    <van-popup v-model:show="showVideo" position="bottom" round :style="{ maxHeight: '80%' }">
      <div class="sheet video-sheet">
        <video v-if="videoSrc" :src="videoSrc" controls playsinline preload="metadata" />
        <p v-else class="muted small">视频地址无效</p>
        <van-button plain block round @click="showVideo = false">关闭</van-button>
      </div>
    </van-popup>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { showConfirmDialog, showImagePreview, showSuccessToast, showToast } from 'vant'
import DemoUploader from '@/components/DemoUploader.vue'
import { fileApi, isbnApi, payApi, wantApi } from '@/api'
import { useSchoolStore } from '@/store/school'
import { useUserStore } from '@/store/user'
import { CONDITION_LABEL, CONDITION_OPTIONS, conditionText, mediaUrl } from '@/utils/format'
import { clientTag, isMobile, isWechatBrowser, jumpToPay, takePendingPay } from '@/utils/client'

const router = useRouter()
const school = useSchoolStore()
const user = useUserStore()

const tab = ref('square')
const loading = ref(false)
const submitting = ref(false)
const isbnLoading = ref(false)
const square = ref([])
const mineList = ref([])
const replyList = ref([])
const replies = ref([])
const matches = ref([])
const showPublish = ref(false)
const showReply = ref(false)
const showReplies = ref(false)
const showCondition = ref(false)
const showChannel = ref(false)
const pendingPayload = ref(null)
const pendingFee = ref('0.00')
/** 微信扫码是否可用（后端探测：凭证齐全且 SDK 能初始化）；不可用时暂不能发布求购 */
const wechatAvailable = ref(false)
const wechatHint = ref('')
const payMethodsLoaded = ref(false)
/** 支付宝手机网站支付：仅移动端可用（PC 端只出微信二维码） */
const alipayAvailable = ref(false)
const alipayWap = ref(false)
const alipayHint = ref('')
const alipayUsable = computed(() => isMobile() && alipayAvailable.value && alipayWap.value)
const anyChannelUsable = computed(() => wechatAvailable.value || alipayUsable.value)
/** 加急置顶每册单价：优先取后端 view 里的 boostPrice，取不到按 2 元/本 */
const boostUnitPrice = ref(2)
const showVideo = ref(false)
const videoSrc = ref('')
const activeWant = ref(null)
const republishFrom = ref(null)
/** van-uploader 的文件列表：每项额外挂 serverUrl 保存上传后的站内地址 */
const imageList = ref([])
const filter = reactive({ isbn: '', keyword: '' })
const form = reactive({
  textbookId: null,
  isbn: '',
  title: '',
  conditionLevel: 'GOOD',
  conditionText: CONDITION_LABEL.GOOD,
  priceMin: '',
  priceMax: '',
  quantity: '1',
  expireDate: '',
  note: '',
  videoUrl: '',
  /** 加急置顶：默认不勾选（免费发布） */
  boost: false
})
const replyForm = reactive({ listingId: null, price: '', message: '' })

// --------------------------------------------------------------- 发布费支付
const showPay = ref(false)
const payChecking = ref(false)
const payInfo = reactive({
  demandId: null,
  amount: '0.00',
  payNo: '',
  qrImage: '',
  payMode: '',
  redirectUrl: '',
  expired: false,
  loading: false
})
let payTimer = null
const wantFee = computed(() => {
  const n = Math.max(1, Number(form.quantity) || 1)
  return (boostUnitPrice.value * n).toFixed(2)
})
const conditionColumns = CONDITION_OPTIONS.map((c) => ({ text: c.text, value: c.value }))
const current = computed(() => (tab.value === 'square' ? square.value : tab.value === 'mine' ? mineList.value : replyList.value))

function money(v) {
  return Number(v || 0).toFixed(2)
}
/** 后端时间转 YYYY-MM-DD HH:mm（兼容 ISO 与空格分隔） */
function formatDateTime(v) {
  if (!v) return ''
  const s = String(v).trim().replace('T', ' ')
  return s.slice(0, 16)
}
function syncBoostPrice(list) {
  if (!Array.isArray(list)) return
  const hit = list.find((x) => x && x.boostPrice != null && Number(x.boostPrice) > 0)
  if (hit) boostUnitPrice.value = Number(hit.boostPrice)
}
function statusText(item) {
  if (item.status === 'OPEN' && item.expired) return '已到期'
  return { PENDING_PAY: '待支付', OPEN: '求购中', MATCHED: '已匹配', CLOSED: item.expired ? '已到期' : '已关闭' }[item.status] || item.status
}
function canRepublish(item) {
  return item.status === 'CLOSED' || (item.status === 'OPEN' && item.expired)
}
function expireText(item) {
  if (!item.expireAt) return ''
  const end = new Date(String(item.expireAt).replace(' ', 'T')).getTime()
  const left = end - Date.now()
  if (!(left > 0)) return '已到期'
  const days = Math.floor(left / 86400000)
  if (days >= 1) return `剩 ${days} 天`
  const hours = Math.max(1, Math.floor(left / 3600000))
  return `剩 ${hours} 小时`
}
function previewImages(list, index) {
  const images = (list || []).map(mediaUrl).filter(Boolean)
  if (images.length) showImagePreview({ images, startPosition: index || 0 })
}
function openVideo(url) {
  videoSrc.value = mediaUrl(url)
  showVideo.value = true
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
    const res = await wantApi.list({
      schoolId: school.id || undefined,
      isbn: filter.isbn.trim() || undefined,
      keyword: filter.keyword.trim() || undefined,
      page: 1,
      size: 20
    })
    square.value = res.records || []
    syncBoostPrice(square.value)
  } finally {
    loading.value = false
  }
}
function searchSquare() {
  loadSquare()
}
function resetFilter() {
  filter.isbn = ''
  filter.keyword = ''
  loadSquare()
}
async function loadMine() {
  const res = await wantApi.mine({ page: 1, size: 20 })
  mineList.value = res.records || []
  syncBoostPrice(mineList.value)
}
async function loadReplies() {
  const res = await wantApi.myReplies({ page: 1, size: 20 })
  replyList.value = res.records || []
}

function resetPublishForm() {
  form.textbookId = null
  form.isbn = ''
  form.title = ''
  form.conditionLevel = 'GOOD'
  form.conditionText = CONDITION_LABEL.GOOD
  form.priceMin = ''
  form.priceMax = ''
  form.quantity = '1'
  form.expireDate = ''
  form.note = ''
  form.videoUrl = ''
  form.boost = false
  imageList.value = []
  republishFrom.value = null
}

/** 打开发布弹层；传 item 时为「重新发布」，把原求购内容带回来 */
function openPublish(item) {
  if (!user.isLogin) {
    router.push('/login')
    return
  }
  resetPublishForm()
  if (item) {
    republishFrom.value = item
    form.textbookId = item.textbookId || null
    form.isbn = item.isbn || ''
    form.title = item.title || ''
    form.conditionLevel = item.conditionLevel || 'GOOD'
    form.conditionText = CONDITION_LABEL[form.conditionLevel] || '良好'
    form.priceMin = item.priceMin == null ? '' : String(item.priceMin)
    form.priceMax = item.priceMax == null ? '' : String(item.priceMax)
    form.quantity = String(item.quantity || 1)
    form.note = item.note || ''
    form.videoUrl = item.videoUrl || ''
    imageList.value = (item.images || []).map((url) => ({
      url: mediaUrl(url),
      serverUrl: url,
      status: 'done',
      isImage: true
    }))
  }
  showPublish.value = true
}

function onConditionConfirm({ selectedOptions }) {
  const opt = selectedOptions?.[0]
  form.conditionLevel = opt?.value || 'GOOD'
  form.conditionText = opt?.text || CONDITION_LABEL.GOOD
  showCondition.value = false
}

function setExpireDays(days) {
  const d = new Date(Date.now() + days * 86400000)
  const pad = (n) => String(n).padStart(2, '0')
  form.expireDate = `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
}

async function lookupIsbn() {
  const clean = form.isbn.replace(/[^0-9Xx]/g, '')
  if (!(clean.length === 10 || clean.length === 13)) {
    showToast('ISBN 应为 10 位或 13 位')
    return
  }
  isbnLoading.value = true
  try {
    const res = await isbnApi.lookup(clean)
    if (res?.found) {
      form.textbookId = res.textbookId || null
      form.title = res.title || form.title
      form.isbn = res.isbn || clean
      showToast('已识别书名，可继续修改')
    } else {
      showToast(res?.message || '本地教材库未收录，可手动填写书名')
    }
  } catch {
    // 请求层已提示
  } finally {
    isbnLoading.value = false
  }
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
  const payload = {
    textbookId: form.textbookId || undefined,
    isbn: form.isbn.trim() || undefined,
    title: form.title.trim(),
    conditionLevel: form.conditionLevel,
    priceMin: min,
    priceMax: max,
    quantity: Number(form.quantity) || 1,
    note: form.note.trim(),
    videoUrl: form.videoUrl || undefined,
    expireAt: form.expireDate ? `${form.expireDate}T23:59:59` : undefined,
    images: uploadedImages(),
    schoolId: school.id || undefined
  }
  if (!form.boost) {
    // 未勾选加急：免费发布，不需要 channel、不弹支付渠道
    submitting.value = true
    try {
      await wantApi.publish({ ...payload, boost: false })
      showSuccessToast('求购已发布')
      showPublish.value = false
      pendingPayload.value = null
      resetPublishForm()
      await Promise.all([loadSquare(), loadMine()])
    } catch {
      // 请求层已提示，保留表单可重试
    } finally {
      submitting.value = false
    }
    return
  }
  // 勾选加急：保留选支付渠道 → 支付到账才发布并置顶的流程
  pendingPayload.value = { ...payload, boost: true }
  pendingFee.value = wantFee.value
  showChannel.value = true
}

function cancelChannel() {
  if (submitting.value) return
  showChannel.value = false
}

/**
 * 支付渠道：PC 端只允许微信扫码；移动网页 / App 可选微信或支付宝，付完跳到收银台；
 * 只有服务端确认到账（需求 OPEN）才算发布成功。
 */
async function payWithChannel(channel) {
  if (submitting.value || !pendingPayload.value) return
  if (channel === 'WECHAT' && !wechatAvailable.value) {
    showToast('微信支付未开通，暂时不能发布求购')
    return
  }
  if (channel === 'ALIPAY' && !alipayUsable.value) {
    showToast(isMobile() ? '支付宝暂未开通，请用微信支付' : 'PC 网页端仅支持微信扫码支付')
    return
  }
  if (channel === 'ALIPAY' && isWechatBrowser()) {
    showToast('微信内打不开支付宝收银台，请改用微信支付或换浏览器')
    return
  }
  showChannel.value = false
  submitting.value = true
  try {
    const res = await wantApi.publish({ ...pendingPayload.value, channel, client: clientTag() })
    if (res?.needPay) {
      showPublish.value = false
      pendingPayload.value = null
      resetPublishForm()
      await Promise.all([loadSquare(), loadMine()])
      await openPay(res)
      return
    }
    // 兼容两种返回：view 直接带 id/demandStatus，或旧结构 demand.id
    const demandId = res?.demand?.id || res?.demandId || res?.id
    const status = res?.demandStatus || res?.demand?.status
    const paid = status === 'OPEN' || (demandId ? await verifyPaid(demandId) : false)
    if (!paid) {
      showToast('支付失败，求购未发布')
      await loadMine()
      return
    }
    showPublish.value = false
    pendingPayload.value = null
    resetPublishForm()
    await Promise.all([loadSquare(), loadMine()])
    showSuccessToast('支付成功，求购已发布')
  } catch (e) {
    showToast(e?.message ? `支付失败，求购未发布：${e.message}` : '支付失败，求购未发布')
  } finally {
    submitting.value = false
  }
}

/** 支付结果以服务端为准：只有需求已 OPEN 才算发布成功 */
async function verifyPaid(demandId) {
  try {
    const s = await wantApi.payStatus(demandId)
    return s?.demandStatus === 'OPEN' || s?.demand?.status === 'OPEN'
  } catch {
    return false
  }
}

function demandStatusOf(s) {
  return s?.demandStatus || s?.demand?.status || ''
}

// --------------------------------------------------------------- 发布费扫码支付

/** 支付成功后刷新广场与我的求购；未支付的需求只有自己能看到 */
async function refreshAfterPay() {
  await Promise.all([loadSquare(), loadMine()])
}

async function openPay(data) {
  const demand = data?.demand || {}
  payInfo.demandId = demand.id || data?.demandId || data?.id || null
  payInfo.amount = Number(data?.fee ?? data?.amount ?? demand.fee ?? 0).toFixed(2)
  payInfo.payNo = data?.payNo || ''
  payInfo.qrImage = data?.qrImage || ''
  payInfo.payMode = data?.payMode || ''
  payInfo.redirectUrl = data?.redirectUrl || ''
  payInfo.expired = !payInfo.qrImage && !payInfo.redirectUrl
  payInfo.loading = false
  showPay.value = true
  // 移动端 / App：微信 H5 或支付宝收银台，直接跳转，回来再补查一次
  if (payInfo.redirectUrl && isMobile()) {
    if (isWechatBrowser() && payInfo.payMode === 'alipay_wap') {
      showToast('微信内打不开支付宝收银台，请点右上角「在浏览器打开」')
    } else {
      jumpToPay(payInfo.redirectUrl, { type: 'want', id: payInfo.demandId })
    }
  }
  if (payInfo.qrImage || payInfo.redirectUrl) {
    startPayPolling()
  }
}

function openRedirectPay() {
  if (!payInfo.redirectUrl) return
  jumpToPay(payInfo.redirectUrl, { type: 'want', id: payInfo.demandId })
}

/** 从收银台返回后补查：只有需求真正 OPEN 才提示发布成功 */
async function resumePendingWantPay() {
  const pending = takePendingPay()
  if (!pending || pending.type !== 'want' || !pending.id) return
  try {
    const s = await wantApi.payStatus(pending.id)
    if (demandStatusOf(s) === 'OPEN') {
      showSuccessToast('支付成功，求购已发布')
      await refreshAfterPay()
    } else {
      await loadMine()
    }
  } catch {
    await loadMine()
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
    const demandStatus = demandStatusOf(s)
    if (demandStatus === 'OPEN') {
      stopPayPolling()
      showPay.value = false
      showSuccessToast('支付成功，求购已发布')
      await refreshAfterPay()
    } else if (demandStatus === 'CLOSED') {
      stopPayPolling()
      showPay.value = false
      showToast('求购已关闭，本次未完成支付')
      await loadMine()
    } else if (s?.payStatus === 'FAILED') {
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

/** 二维码过期 / 跳转支付失败后重新下单（旧的预支付单会被关闭） */
async function retryPay() {
  if (!payInfo.demandId) return
  const channel = payInfo.payMode === 'alipay_wap' ? 'ALIPAY' : 'WECHAT'
  if (channel === 'WECHAT' && !wechatAvailable.value) {
    showToast('微信支付未开通，暂时无法重新获取二维码')
    return
  }
  if (channel === 'ALIPAY' && !alipayUsable.value) {
    showToast('支付宝暂未开通，请用微信支付')
    return
  }
  payInfo.loading = true
  try {
    const res = await wantApi.pay(payInfo.demandId, channel, clientTag())
    if (res?.needPay) {
      payInfo.payNo = res.payNo || ''
      payInfo.qrImage = res.qrImage || ''
      payInfo.payMode = res.payMode || ''
      payInfo.redirectUrl = res.redirectUrl || ''
      payInfo.expired = !payInfo.qrImage && !payInfo.redirectUrl
      if (payInfo.redirectUrl && isMobile() && !(isWechatBrowser() && payInfo.payMode === 'alipay_wap')) {
        jumpToPay(payInfo.redirectUrl, { type: 'want', id: payInfo.demandId })
      }
      if (payInfo.qrImage || payInfo.redirectUrl) startPayPolling()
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

/** 「我的求购」里待支付的加急草稿：继续支付 / 重新获取二维码（有微信优先微信，移动端可回落支付宝） */
async function continuePay(item) {
  const channel = wechatAvailable.value ? 'WECHAT' : alipayUsable.value ? 'ALIPAY' : ''
  if (!channel) {
    showToast('支付暂不可用，暂时无法完成支付')
    return
  }
  if (channel === 'ALIPAY' && isWechatBrowser()) {
    showToast('微信内打不开支付宝收银台，请换浏览器后再支付')
    return
  }
  try {
    const res = await wantApi.pay(item.id, channel, clientTag())
    if (res?.needPay) {
      await openPay({ ...res, demand: { ...item, fee: item.fee }, fee: res?.fee ?? item.fee })
    } else {
      showSuccessToast('支付成功，求购已发布')
      await refreshAfterPay()
    }
  } catch {
    // 请求层已经提示
  }
}

/** 应征前先拉自动匹配结果：没有匹配的在售书就不让报价 */
async function openReply(item) {
  if (!user.isLogin) {
    router.push('/login')
    return
  }
  activeWant.value = item
  replyForm.listingId = null
  replyForm.price = ''
  replyForm.message = ''
  try {
    const res = await wantApi.matches(item.id)
    matches.value = res?.matches || []
    if (!matches.value.length) {
      showToast('你还没有与该求购匹配的在售教材，请先上架')
      return
    }
    chooseMatch(matches.value[0])
    showReply.value = true
  } catch {
    // 请求层已提示
  }
}
function chooseMatch(m) {
  replyForm.listingId = m.id
  if (!replyForm.price) replyForm.price = String(m.price ?? '')
}
async function submitReply() {
  const price = Number(replyForm.price)
  if (!(price > 0)) {
    showToast('请填写报价')
    return
  }
  submitting.value = true
  try {
    await wantApi.reply(activeWant.value.id, {
      listingId: replyForm.listingId,
      price,
      message: replyForm.message
    })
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

async function loadPayMethods() {
  try {
    const res = await payApi.methods()
    wechatAvailable.value = !!res?.wechat
    wechatHint.value = res?.wechatHint || ''
    alipayAvailable.value = !!res?.alipay
    alipayWap.value = !!res?.alipayWap
    alipayHint.value = res?.alipayHint || ''
  } catch (e) {
    wechatAvailable.value = false
    wechatHint.value = '微信支付暂不可用，暂时不能加急置顶'
    alipayAvailable.value = false
    alipayWap.value = false
  } finally {
    payMethodsLoaded.value = true
  }
}

onMounted(async () => {
  await school.load()
  loadPayMethods()
  await Promise.all([loadSquare(), loadMine(), loadReplies()])
  resumePendingWantPay()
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
.filter-row { margin: 0 12px 10px; padding: 4px 8px 10px; }
.filter-actions { display: flex; gap: 8px; justify-content: flex-end; padding-top: 6px; }
.want-card { margin: 0 12px 10px; }
.want-head { display: flex; justify-content: space-between; gap: 8px; }
.want-title { font-weight: 600; font-size: 14px; color: #1c2621; }
.status { flex: none; font-size: 10px; border-radius: 999px; padding: 2px 8px; }
.status.open { background: #e6f2ea; color: #1f5c43; }
.status.done { background: #f1f2f1; color: #8a948f; }
.status.pay { background: #fff3e0; color: #b26a00; }
.want-tags { display: flex; flex-wrap: wrap; gap: 6px; margin-top: 6px; }
.tag { font-size: 10px; color: #4a6b58; background: #f2f7f3; border-radius: 999px; padding: 2px 8px; }
.tag.warn { color: #b26a00; background: #fff3e0; }
.tag.boost { color: #fff; background: linear-gradient(135deg, #f5222d, #ff4d4f); font-weight: 600; }
.tag.boost-until { color: #cf1322; background: #fff1f0; border: 1px solid #ffccc7; }
.want-images { display: flex; gap: 6px; margin-top: 8px; align-items: center; }
.want-images img { width: 56px; height: 56px; object-fit: cover; border-radius: 6px; background: #f4f5f4; }
.want-images .more { font-size: 11px; color: #9aa39e; }
.want-video { display: inline-flex; align-items: center; gap: 6px; margin-top: 8px; padding: 4px 10px; border-radius: 999px; background: #eef4ef; color: #1f5c43; font-size: 12px; }
.want-price { margin-top: 6px; color: #b3452f; font-size: 13px; display: flex; align-items: baseline; gap: 8px; }
.qty { color: #8a948f; font-size: 11px; }
.want-note { margin-top: 6px; font-size: 12px; color: #4b5751; line-height: 1.5; }
.want-meta { margin-top: 6px; font-size: 11px; color: #9aa39e; }
.want-actions { display: flex; gap: 8px; margin-top: 10px; justify-content: flex-end; align-items: center; }
.no-match { font-size: 11px; color: #9aa39e; }
.reply-status { font-size: 12px; color: #1f5c43; }
.sheet { padding: 18px 16px 26px; }
.sheet-title { font-size: 16px; font-weight: 700; margin-bottom: 10px; }
.field-row { display: flex; }
.quick-days { display: flex; align-items: center; gap: 8px; padding: 4px 16px 8px; font-size: 12px; color: #8a948f; }
.day-chip { border: 1px solid #dbe6de; background: #fff; color: #1f5c43; border-radius: 999px; padding: 2px 10px; font-size: 12px; }
.fee-line { margin: 12px 0; font-size: 12px; color: #5c6b64; }
.fee-line b { color: #b3452f; font-size: 15px; }
.fee-line span { color: #9aa39e; }
.boost-block {
  margin: 12px 0 4px;
  padding: 10px 12px;
  border-radius: 10px;
  background: #f6f9f7;
  border: 1px solid #e4efe8;
}
.boost-block :deep(.van-checkbox__label) {
  font-size: 13px;
  color: #1c2621;
  font-weight: 600;
}
.boost-tip {
  margin: 6px 0 0;
  font-size: 11px;
  line-height: 1.5;
  color: #7d8a83;
}
.boost-warn {
  margin: 6px 0 0;
  font-size: 11px;
  line-height: 1.5;
  color: #cf1322;
}
.match-tip { font-size: 11px; color: #8a948f; margin-bottom: 8px; }
.match-row { display: flex; align-items: center; gap: 10px; padding: 8px; border-radius: 10px; border: 1px solid #eef2ee; margin-bottom: 8px; }
.match-row.on { border-color: #1f5c43; background: #f4f9f5; }
.match-row img { width: 40px; height: 54px; object-fit: contain; border-radius: 4px; background: #f4f5f4; }
.match-main { flex: 1; min-width: 0; }
.match-title { font-size: 13px; font-weight: 600; }
.match-sub { font-size: 11px; color: #8a948f; margin-top: 2px; }
.reply-row { display: flex; align-items: center; gap: 8px; padding: 10px 0; border-bottom: 1px solid #f0f2f0; }
.reply-main { flex: 1; min-width: 0; }
.reply-name { font-size: 13px; font-weight: 600; }
.reply-price { color: #b3452f; margin-left: 6px; }
.reply-msg { font-size: 11px; color: #8a948f; margin-top: 2px; }

/* 发布弹层：多图上传 */
.publish-sheet { max-height: 90vh; overflow-y: auto; }
.upload-block { padding: 10px 0 2px; }
.upload-label { font-size: 13px; color: #1c2621; margin-bottom: 8px; }
.upload-label .opt { color: #9aa39e; font-size: 12px; }
.upload-tip { margin-top: 6px; font-size: 11px; color: #9aa39e; line-height: 1.5; }

/* 发布费支付弹层 */
.pay-sheet { text-align: center; }
.channel-sheet { padding-bottom: 8px; }
.channel-amount { margin: 2px 0 14px; font-size: 14px; color: #4b5751; }
.channel-amount b { color: #b3452f; font-size: 20px; }
.channel-amount span { color: #9aa39e; font-size: 12px; margin-left: 4px; }
.channel-item {
  display: flex; flex-direction: column; align-items: flex-start; gap: 4px;
  width: 100%; padding: 14px 16px; margin-bottom: 10px;
  background: #fff; border: 1px solid #e2e8e4; border-radius: 12px;
  text-align: left; cursor: pointer;
}
.channel-item:active { background: #f4f8f5; }
.channel-item:disabled { opacity: 0.6; cursor: not-allowed; }
.ch-name { font-size: 15px; font-weight: 600; color: #1f5c43; }
.ch-desc { font-size: 12px; color: #7d8a83; line-height: 1.5; }
.channel-tip { margin: 4px 0 12px; font-size: 12px; color: #9aa39e; line-height: 1.6; }
.pay-amount { margin: 4px 0 10px; font-size: 26px; font-weight: 700; color: #b3452f; }
.qr-box { display: flex; justify-content: center; align-items: center; min-height: 220px; }
.qr-box img { width: 200px; height: 200px; border-radius: 8px; }
.qr-empty { font-size: 12px; color: #9aa39e; }
.pay-tip { margin: 10px 0 2px; font-size: 12px; color: #4b5751; line-height: 1.6; }
.pay-tip b { color: #b3452f; }
.pay-tip.sub { color: #9aa39e; font-size: 11px; margin-bottom: 12px; }
.mt8 { margin-top: 8px; }
.video-sheet video { width: 100%; max-height: 60vh; border-radius: 8px; margin-bottom: 10px; background: #000; }
</style>

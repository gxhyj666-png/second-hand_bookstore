<template>
  <div class="page detail-page">
    <van-nav-bar
      title="教材详情"
      left-arrow
      fixed
      placeholder
      safe-area-inset-top
      @click-left="router.back()"
    />

    <div v-if="loading" class="container loading-wrap">
      <div class="skeleton-cover"></div>
      <div class="card">
        <div class="skeleton-line w40"></div>
        <div class="skeleton-line w80"></div>
        <div class="skeleton-line w60"></div>
      </div>
      <div class="card">
        <div class="skeleton-line w40"></div>
        <div class="skeleton-line w70"></div>
      </div>
    </div>

    <template v-else-if="detail">
      <!-- 全宽图廊：仿淘宝「宝贝主图」，右上角计数、点开看大图 -->
      <div class="gallery-bleed">
        <div class="gallery">
          <!-- 图片全部加载失败时这一层露出来，避免只剩一片空白 -->
          <div class="gallery-fallback" aria-hidden="true">
            <span class="empty-char">{{ firstChar }}</span>
            <small>暂无实拍图</small>
          </div>
          <van-swipe
            v-if="gallery.length"
            :show-indicators="false"
            :autoplay="0"
            @change="galleryIndex = $event"
            @click="previewGallery(galleryIndex)"
          >
            <van-swipe-item v-for="(url, idx) in gallery" :key="`${url}-${idx}`">
              <img :src="url" :alt="`教材实拍图 ${idx + 1}`" @error="onImgError(url)" @click="previewGallery(idx)" />
            </van-swipe-item>
          </van-swipe>
          <div v-else class="gallery-empty" @click="showToast('卖家还没有上传实拍图')">
            <span class="empty-char">{{ firstChar }}</span>
            <small>卖家还没有上传实拍图</small>
          </div>

          <button v-if="gallery.length > 1" class="counter" type="button" @click="previewGallery(galleryIndex)">
            {{ galleryIndex + 1 }} / {{ gallery.length }}
          </button>
          <button v-if="videoSrc" class="video-chip" type="button" @click="openVideo">
            <van-icon name="play-circle-o" /> 展示视频
          </button>
          <span v-if="statusTip" class="status-veil">{{ statusTip }}</span>
        </div>
      </div>

      <div class="container body">
        <!-- 价格 + 标题 + 服务承诺 -->
        <section class="card head-card">
          <div class="price-row">
            <div class="price-box">
              <span class="cur">¥</span>
              <span class="int">{{ priceInt }}</span>
              <span class="dec">.{{ priceDec }}</span>
              <span v-if="isSetListing" class="unit-tag">/ 套</span>
              <span v-if="saving" class="save-tag">省 {{ money(saving) }}</span>
            </div>
            <div class="fame">
              <span>{{ listing?.favoriteCount || 0 }} 人收藏</span>
              <span>{{ listing?.viewCount || 0 }} 次浏览</span>
            </div>
          </div>

          <del v-if="listing?.originalPrice" class="origin">定价 {{ money(listing.originalPrice) }}</del>

          <h1 class="title">{{ listing?.title || textbook?.title || '未命名教材' }}</h1>

          <button class="service-row" type="button" @click="servicePopup = true">
            <span v-for="s in services" :key="s" class="service-item">
              <van-icon name="passed" /> {{ s }}
            </span>
            <van-icon name="arrow" class="service-arrow" />
          </button>

          <div class="tag-row">
            <span class="cond-tag">{{ conditionText(condition) }}</span>
            <span v-if="isSetListing" class="set-tag">套装 · 共 {{ volumeCount }} 册（整套出售）</span>
            <span class="meta"><van-icon name="location-o" /> {{ listing?.pickupPlace || '校内自提点' }}</span>
            <span class="meta"><van-icon name="clock-o" /> {{ relTime(listing?.publishedAt) }}发布</span>
          </div>
        </section>

        <!-- 品相与描述 -->
        <section class="card">
          <div class="between section-head">
            <h2>品相与描述</h2>
            <span class="muted">{{ gallery.length }} 张实拍</span>
          </div>
          <p class="desc">{{ listing?.description || '卖家没有填写补充描述，可以私信问问书的具体情况。' }}</p>
          <button v-if="gallery.length" class="link-btn" type="button" @click="previewGallery(0)">
            查看全部 {{ gallery.length }} 张实拍图 <van-icon name="arrow" />
          </button>
        </section>

        <!-- 交易信息 -->
        <section class="card info-card">
          <div class="info-line">
            <span class="label">取书地点</span>
            <span class="value">{{ listing?.pickupPlace || '校内自提点' }}</span>
          </div>
          <div class="info-line">
            <span class="label">取书时间</span>
            <span class="value">{{ pickupTimeText }}</span>
          </div>
          <div class="info-line">
            <span class="label">交易方式</span>
            <span class="value">约见 → 当面验书 → 卖家核销 → 担保放款</span>
          </div>
          <div class="info-line">
            <span class="label">教材来源</span>
            <span class="value">{{ sourceText }}</span>
          </div>
          <div class="info-line">
            <span class="label">发布时间</span>
            <span class="value">{{ shortDate(listing?.publishedAt) }}</span>
          </div>
        </section>

        <!-- 教材参数（默认折叠 3 行） -->
        <section v-if="bookRows.length" class="card">
          <div class="between section-head">
            <h2>教材参数</h2>
            <span class="muted">{{ course?.name || '未绑定课程' }}</span>
          </div>
          <dl class="param-list">
            <div v-for="row in visibleRows" :key="row.label" class="param-row">
              <dt>{{ row.label }}</dt>
              <dd>{{ row.value }}</dd>
            </div>
          </dl>
          <button
            v-if="bookRows.length > PARAM_PREVIEW"
            class="link-btn expand"
            type="button"
            @click="paramsExpanded = !paramsExpanded"
          >
            {{ paramsExpanded ? '收起参数' : `展开全部 ${bookRows.length} 项` }}
            <van-icon :name="paramsExpanded ? 'arrow-up' : 'arrow-down'" />
          </button>
        </section>

        <!-- 内容简介（选填，卖家发布时可从图书库带出再改） -->
        <section v-if="listing?.bookGist" class="card">
          <div class="section-head">
            <h2>内容简介</h2>
          </div>
          <p class="gist">{{ listing.bookGist }}</p>
        </section>

        <PriceIndex v-if="pi" :data="pi" />

        <!-- 卖家 -->
        <section class="card seller-card">
          <button class="seller-main" type="button" @click="openSeller">
            <van-image
              v-if="seller?.avatar && !avatarFailed"
              round
              width="48"
              height="48"
              :src="seller.avatar"
              @error="avatarFailed = true"
            />
            <span v-else class="avatar-fallback">{{ (seller?.nickname || '同')[0] }}</span>
            <span class="seller-info">
              <span class="seller-name">
                {{ seller?.nickname || '同校同学' }}
                <span v-if="seller?.verifyState === 'VERIFIED'" class="mini-tag">已认证</span>
              </span>
              <span class="seller-sub">{{ seller?.college || '校内同学' }}</span>
            </span>
            <van-icon name="arrow" class="seller-arrow" />
          </button>
          <div class="seller-foot">
            <span class="credit">
              信用分 <strong>{{ seller?.creditScore ?? '--' }}</strong>
              <span class="dot"></span>
              {{ onSaleCount }} 本在售
            </span>
            <van-button size="small" round plain type="primary" @click="openSeller">进店看看</van-button>
          </div>
        </section>

        <!-- 评价 -->
        <section class="card review-card">
          <div class="between section-head">
            <h2>同学评价 <span class="muted">({{ reviewTotal }})</span></h2>
            <span v-if="reviewTotal" class="avg"><van-icon name="star" /> {{ avgRating }}</span>
          </div>

          <div v-if="reviewLoading" class="popup-loading">
            <van-loading size="22">正在加载评价</van-loading>
          </div>
          <ul v-else-if="reviews.length" class="review-list">
            <li v-for="r in reviews" :key="r.id" class="review-item">
              <div class="between">
                <strong class="reviewer">{{ r.reviewerName }}</strong>
                <span class="stars">{{ starText(r.rating) }}</span>
              </div>
              <p class="review-text">{{ r.content || '买家没有填写评价内容' }}</p>
              <small class="muted">{{ r.createdAt ? relTime(r.createdAt) : '' }}</small>
            </li>
          </ul>
          <EmptyState v-else text="卖家还没有收到评价" icon="💬" />
          <button v-if="reviewTotal > reviews.length" class="link-btn" type="button" @click="openSeller">
            查看全部 {{ reviewTotal }} 条评价 <van-icon name="arrow" />
          </button>
        </section>

        <!-- 同款教材 -->
        <section v-if="similar.length" class="card">
          <div class="between section-head">
            <h2>同款教材还有 {{ similar.length }} 本</h2>
            <span class="muted">低价优先</span>
          </div>
          <div class="similar-scroll">
            <button
              v-for="s in similar"
              :key="s.id"
              class="mini-card"
              type="button"
              @click="router.push(`/listing/${s.id}`)"
            >
              <span class="mini-cover">
                <img v-if="usableCover(s.coverUrl)" :src="usableCover(s.coverUrl)" alt="" @error="s.coverUrl = ''" />
                <span v-else class="mini-char">{{ (s.title || '书')[0] }}</span>
              </span>
              <span class="mini-price">{{ money(s.price) }}</span>
              <span class="mini-title">{{ s.title }}</span>
              <span class="mini-cond">{{ conditionText(s.conditionLevel) }}</span>
            </button>
          </div>
        </section>

        <p class="safe-tip">
          <van-icon name="shield-o" />
          平台建议在校内自提点当面验书、核对 ISBN 与品相后再核销；不要脱离平台私下转账。
        </p>
      </div>

      <!-- 底部操作栏 -->
      <div class="action-bar">
        <div class="action-inner">
          <button class="bar-icon" type="button" :class="{ disabled: isOwner }" @click="openChat">
            <van-icon name="chat-o" size="20" />
            <span>私信</span>
          </button>
          <button class="bar-icon" type="button" :class="{ on: favored }" @click="toggleFavorite">
            <van-icon :name="favored ? 'star' : 'star-o'" size="20" />
            <span>{{ favored ? '已收藏' : '收藏' }}</span>
          </button>

          <template v-if="isOwner">
            <span class="owner-tip">这是我发布的教材</span>
            <van-button
              v-if="listing?.status === 'ON_SALE' || listing?.status === 'OFFLINE'"
              class="edit-btn"
              round
              plain
              type="primary"
              @click="router.push(`/publish?id=${id}`)"
            >
              编辑
            </van-button>
            <van-button
              v-if="listing?.status === 'ON_SALE'"
              class="boost-btn"
              round
              plain
              type="warning"
              @click="showBoost = true"
            >
              加急
            </van-button>
            <van-button
              v-if="listing?.status === 'OFFLINE'"
              class="online-btn"
              round
              type="primary"
              :loading="onlining"
              @click="online"
            >
              上架
            </van-button>
            <van-button
              v-else
              class="offline-btn"
              round
              plain
              type="danger"
              :loading="offlining"
              :disabled="listing?.status !== 'ON_SALE'"
              @click="offline"
            >
              {{ listing?.status === 'ON_SALE' ? '下架' : '已下架' }}
            </van-button>
          </template>
          <template v-else>
            <van-button
              class="want-btn"
              round
              type="primary"
              :disabled="listing?.status !== 'ON_SALE'"
              @click="openBuy"
            >
              {{ wantText }}
            </van-button>
          </template>
        </div>
      </div>

      <!-- 服务说明 -->
      <van-popup v-model:show="servicePopup" round position="bottom" :style="{ maxHeight: '70%' }">
        <div class="sheet">
          <p class="sheet-title">平台服务</p>
          <p class="muted sheet-sub">交易由平台担保：钱先不在卖家手里，核销后才结算。</p>
          <ul class="promise-list">
            <li v-for="p in promises" :key="p.title">
              <strong>{{ p.title }}</strong>
              <span class="muted">{{ p.desc }}</span>
            </li>
          </ul>
          <div class="popup-foot">
            <van-button block round type="primary" @click="servicePopup = false">知道了</van-button>
          </div>
        </div>
      </van-popup>

      <!-- 展示视频 -->
      <van-popup v-model:show="videoPopup" round position="bottom" :style="{ maxHeight: '80%' }">
        <div class="sheet">
          <p class="sheet-title">卖家展示视频</p>
          <video
            v-if="videoSrc && !videoBroken"
            class="detail-video"
            :src="videoSrc"
            :poster="gallery[0] || ''"
            controls
            playsinline
            webkit-playsinline
            preload="metadata"
            @error="videoBroken = true"
          ></video>
          <div v-else class="video-fail">
            <van-icon name="video-o" size="28" />
            <p>{{ videoSrc ? '这段视频打不开了，可能是上传时没传成功' : '卖家没有上传展示视频' }}</p>
            <van-button size="small" round plain type="primary" @click="videoPopup = false">我知道了</van-button>
          </div>
          <div class="popup-foot">
            <van-button block round @click="videoPopup = false">关闭</van-button>
          </div>
        </div>
      </van-popup>

      <!-- 下单：确认订单（取书地点/时间以卖家发布时填写的为准） -->
      <van-popup v-model:show="pointPopup" round position="bottom">
        <div class="sheet">
          <p class="sheet-title">确认订单</p>
          <p class="muted popup-hint">线下当面交易，平台不代收货款；到约定地点验书后出示核销码。</p>

          <div class="buy-card">
            <div class="buy-between">
              <strong class="buy-title">{{ listing?.title || '教材' }}</strong>
              <span class="buy-price">¥{{ money(listing?.price) }}</span>
            </div>
            <div class="buy-row">
              <span class="buy-label">取书地点</span>
              <strong class="buy-value">{{ listing?.pickupPlace || '下单后与卖家约定' }}</strong>
            </div>
            <div class="buy-row">
              <span class="buy-label">取书时间</span>
              <strong class="buy-value">{{ pickupTimeText }}</strong>
            </div>
            <div class="buy-row">
              <span class="buy-label">卖家</span>
              <strong class="buy-value">{{ listing?.sellerNickname || seller?.nickname || '卖家' }}</strong>
            </div>
          </div>

          <div class="popup-foot">
            <van-button
              block
              round
              type="primary"
              :loading="creating"
              :loading-text="'下单中'"
              @click="createOrder"
            >
              确认下单
            </van-button>
          </div>
        </div>
      </van-popup>
    </template>

    <div v-else class="container">
      <div class="card empty-wrap">
        <EmptyState :text="loadError || '教材不存在或已下架'" icon="📕">
          <van-button size="small" round type="primary" @click="load">重新加载</van-button>
        </EmptyState>
      </div>
    </div>
  </div>

  <van-popup v-model:show="showBoost" round position="bottom">
    <div class="sheet">
      <p class="sheet-title">加急推广</p>
      <p class="muted sheet-sub">加急期间在“最新”和搜索结果里优先展示，按 5 元 / 3 天计费。</p>
      <div class="boost-days">
        <button
          v-for="d in [3, 7, 15]"
          :key="d"
          type="button"
          :class="['boost-opt', Number(boostDays) === d && 'on']"
          @click="boostDays = d"
        >
          {{ d }} 天
        </button>
      </div>
      <p class="boost-fee">应付 <b>¥{{ boostFee }}</b></p>
      <p v-if="boostUntil" class="muted sheet-sub">当前加急至 {{ boostUntil }}</p>
      <div v-if="boostChannels.length" class="boost-channels">
        <button
          v-for="c in boostChannels"
          :key="c.value"
          type="button"
          class="boost-opt"
          :class="{ on: boostChannel === c.value }"
          @click="boostChannel = c.value"
        >
          {{ c.name }}
        </button>
      </div>
      <p v-else class="muted sheet-sub">{{ boostPayHint }}</p>
      <div class="popup-foot">
        <van-button block round type="primary" :loading="boostBusy" :disabled="!boostChannels.length" @click="buyBoost">立即加急</van-button>
      </div>
    </div>
  </van-popup>

  <van-popup v-model:show="boostPayVisible" round position="bottom" :close-on-click-overlay="false">
    <div class="sheet">
      <p class="sheet-title">支付加急费</p>
      <p class="boost-fee">应付 <b>¥{{ boostPayInfo.amount }}</b></p>
      <img v-if="boostPayInfo.qrImage && !boostPayInfo.redirectUrl" :src="boostPayInfo.qrImage" class="boost-qr" alt="支付二维码" />
      <van-button v-if="boostPayInfo.redirectUrl" block round type="primary" @click="openBoostPayUrl">去支付</van-button>
      <p class="muted sheet-sub">支付完成后加急自动生效；如已完成付款但状态未刷新，可点「我已完成支付」。</p>
      <div class="popup-foot boost-pay-foot">
        <van-button round @click="closeBoostPay">取消</van-button>
        <van-button round type="primary" :loading="boostChecking" @click="checkBoostPayNow">我已完成支付</van-button>
      </div>
    </div>
  </van-popup>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { showConfirmDialog, showImagePreview, showToast } from 'vant'
import { boostApi, catalogApi, conversationApi, listingApi, orderApi, payApi, socialApi } from '@/api'
import { useUserStore } from '@/store/user'
import { clientTag, isMobile, isWechatBrowser, jumpToPay, takePendingPay } from '@/utils/client'
import {
  conditionText,
  mediaUrl,
  money,
  newRequestId,
  relTime,
  shortDate,
  usableCover
} from '@/utils/format'
import PriceIndex from '@/components/PriceIndex.vue'
import EmptyState from '@/components/EmptyState.vue'

const PARAM_PREVIEW = 3

const route = useRoute()
const router = useRouter()
const store = useUserStore()

const id = route.params.id
const detail = ref(null)
const loading = ref(true)
const loadError = ref('')
const pi = ref(null)
const avatarFailed = ref(false)

const galleryIndex = ref(0)
const videoPopup = ref(false)
const videoBroken = ref(false)
const brokenImages = ref(new Set())
const servicePopup = ref(false)
const paramsExpanded = ref(false)

const reviews = ref([])
const reviewTotal = ref(0)
const reviewLoading = ref(false)
const similar = ref([])
const onSaleCount = ref(0)

const pointPopup = ref(false)
const creating = ref(false)

const favBusy = ref(false)
const offlining = ref(false)
const onlining = ref(false)
const chatBusy = ref(false)
const showBoost = ref(false)
const boostDays = ref(3)
const boostBusy = ref(false)
const boostUntil = ref('')
const boostChannel = ref('')
const boostPayVisible = ref(false)
const boostChecking = ref(false)
const boostPayMethods = reactive({ wechat: false, alipay: false, alipayWap: false })
const boostPayInfo = reactive({ payNo: '', amount: '0.00', qrImage: '', redirectUrl: '', payMode: '' })
let boostPayTimer = null

const listing = computed(() => detail.value?.listing || null)

/** 取书时间：后端下发本地时间字符串（yyyy-MM-dd HH:mm[:ss]），统一显示成「M月d日 HH:mm」。 */
const pickupTimeText = computed(() => {
  const raw = listing.value?.pickupTime
  if (!raw) return '待卖家确认'
  const normalized = String(raw).replace(' ', 'T')
  const d = new Date(normalized)
  if (Number.isNaN(d.getTime())) return String(raw).slice(0, 16).replace('T', ' ')
  const pad = (n) => String(n).padStart(2, '0')
  return `${d.getMonth() + 1}月${d.getDate()}日 ${pad(d.getHours())}:${pad(d.getMinutes())}`
})
const textbook = computed(() => detail.value?.textbook || null)
const course = computed(() => detail.value?.course || null)
const seller = computed(() => detail.value?.seller || null)
const condition = computed(() => listing.value?.conditionLevel || listing.value?.condition || '')
const isSetListing = computed(() => Boolean(listing.value?.isSet))
const volumeCount = computed(() => Number(listing.value?.volumeCount || 1))
const favored = computed(() => Boolean(detail.value?.favored))

const isOwner = computed(
  () =>
    Boolean(store.userId) &&
    Boolean(seller.value?.id) &&
    Number(seller.value.id) === Number(store.userId)
)

const services = ['担保交易', '当面验书', '7 天售后']

const promises = [
  { title: '担保交易', desc: '下单即锁定这本教材，确认收货（核销）后平台才把钱结算给卖家。' },
  { title: '当面验书', desc: '在校内自提点见面，核对 ISBN、品相与照片是否一致，再决定是否核销。' },
  { title: '7 天售后', desc: '核销后如发现与描述严重不符，可在订单里申请退款并填写退款金额，平台介入判责。' }
]

const firstChar = computed(() => (listing.value?.title || textbook.value?.title || '书')[0])

const priceValue = computed(() => Number(listing.value?.price ?? 0))
const priceInt = computed(() => String(Math.floor(priceValue.value)))
const priceDec = computed(() => priceValue.value.toFixed(2).split('.')[1] || '00')
const saving = computed(() => {
  const origin = Number(listing.value?.originalPrice ?? 0)
  return origin > priceValue.value ? origin - priceValue.value : 0
})

const statusTip = computed(() => {
  const s = listing.value?.status
  if (!s || s === 'ON_SALE') return ''
  if (s === 'LOCKED') return '已被下单锁定'
  if (s === 'SOLD') return '已售出'
  if (s === 'OFF_SHELF') return '卖家已下架'
  return '暂不可交易'
})

const wantText = computed(() => {
  const s = listing.value?.status
  if (s === 'LOCKED') return '已被下单'
  if (s === 'SOLD') return '已售出'
  if (s === 'OFF_SHELF') return '已下架'
  return '我想要'
})

const sourceText = computed(() => {
  if (!course.value?.name) return '同学自行发布'
  return `${course.value.name} 指定教材`
})

const gallery = computed(() => {
  const raw = detail.value?.images
  const urls = Array.isArray(raw)
    ? raw.map((img) => (typeof img === 'string' ? img : img?.url)).filter(Boolean)
    : []
  if (!urls.length && listing.value?.coverUrl) urls.push(listing.value.coverUrl)
  // 统一规范化成能直接用的 src（相对路径 / 上传接口 / 历史绝对地址），并踢掉加载失败的图
  return urls.map((u) => mediaUrl(u)).filter((u) => u && !brokenImages.value.has(u))
})

const videoSrc = computed(() => mediaUrl(listing.value?.videoUrl))

const bookRows = computed(() => {
  const b = textbook.value
  const l = listing.value || {}
  // v1.16：未匹配到教材表的书籍也允许发布（textbookId=0），参数改从商品自身字段展示
  return [
    { label: '书名', value: l.title || b?.title },
    { label: '副标题', value: l.bookSubtitle },
    { label: '作者', value: b?.author },
    { label: '出版社', value: b?.publisher },
    { label: '版次', value: l.bookEdition || b?.edition },
    { label: '出版日期', value: l.bookPubDate },
    { label: 'ISBN', value: b?.isbn13 || b?.isbn10 || l.bookIsbn10 },
    { label: 'ISBN-10', value: l.bookIsbn10 || b?.isbn10 },
    { label: '分类', value: l.bookCategory || b?.category },
    { label: '定价', value: b?.price ? money(b.price) : '' }
  ].filter((row) => row.value)
})

const visibleRows = computed(() =>
  paramsExpanded.value ? bookRows.value : bookRows.value.slice(0, PARAM_PREVIEW)
)

const avgRating = computed(() => {
  if (!reviews.value.length) return '--'
  const sum = reviews.value.reduce((acc, r) => acc + Number(r.rating || 0), 0)
  return (sum / reviews.value.length).toFixed(1)
})

function starText(rating) {
  const n = Math.max(0, Math.min(5, Math.round(Number(rating) || 0)))
  return '★'.repeat(n) + '☆'.repeat(5 - n)
}

function openVideo() {
  videoBroken.value = false
  videoPopup.value = true
}

function previewGallery(index) {
  if (!gallery.value.length) return
  showImagePreview({
    images: gallery.value,
    startPosition: index,
    closeable: true
  })
}

function openSeller() {
  if (seller.value?.id) router.push(`/user/${seller.value.id}`)
}

function onImgError(url) {
  // 记录坏图并从图廊里移除，全部坏掉时自然露出「暂无实拍图」占位
  if (!url) return
  const next = new Set(brokenImages.value)
  next.add(url)
  brokenImages.value = next
  if (galleryIndex.value >= gallery.value.length) galleryIndex.value = 0
}

function goLogin() {
  router.push({ path: '/login', query: { redirect: route.fullPath } })
}

async function load() {
  loading.value = true
  loadError.value = ''
  try {
    const res = await listingApi.detail(id)
    detail.value = res
    galleryIndex.value = 0
    brokenImages.value = new Set()
    videoBroken.value = false
    const bookId = res?.listing?.textbookId
    const sellerId = res?.seller?.id
    if (bookId) loadPriceIndex(bookId)
    loadReviews(sellerId)
    loadSimilar(res?.listing)
    loadSellerStats(sellerId)
    loadBoost()
  } catch {
    detail.value = null
    loadError.value = '教材不存在或已下架'
  } finally {
    loading.value = false
  }
}

async function loadPriceIndex(bookId) {
  try {
    pi.value = await catalogApi.priceIndex(bookId)
  } catch {
    // 价格指数是锦上添花，失败不影响主流程
    pi.value = null
  }
}

async function loadReviews(sellerId) {
  if (!sellerId) return
  reviewLoading.value = true
  try {
    const res = await socialApi.userReviews(sellerId, { page: 1, size: 3 })
    reviews.value = res?.records || []
    reviewTotal.value = Number(res?.total || 0)
  } catch {
    reviews.value = []
    reviewTotal.value = 0
  } finally {
    reviewLoading.value = false
  }
}

async function loadSimilar(current) {
  if (!current) return
  const clean = (rows) =>
    (rows || [])
      .filter((r) => Number(r.id) !== Number(id))
      .filter((r) => r.status === 'ON_SALE')
      .sort((a, b) => Number(a.price) - Number(b.price))
  try {
    if (current.textbookId) {
      const res = await listingApi.search({ textbookId: current.textbookId, page: 1, size: 12 })
      similar.value = clean(res?.records).slice(0, 8)
    }
    if (!similar.value.length && current.courseId) {
      const res = await listingApi.search({ courseId: current.courseId, page: 1, size: 12 })
      similar.value = clean(res?.records).slice(0, 8)
    }
  } catch {
    similar.value = []
  }
}

async function loadSellerStats(sellerId) {
  if (!sellerId) return
  try {
    const res = await listingApi.search({ sellerId, page: 1, size: 50 })
    onSaleCount.value = (res?.records || []).filter((r) => r.status === 'ON_SALE').length
  } catch {
    onSaleCount.value = 0
  }
}

async function toggleFavorite() {
  if (!store.isLogin) return goLogin()
  if (favBusy.value) return
  favBusy.value = true
  try {
    const res = await listingApi.favorite(id)
    const next = typeof res === 'boolean' ? res : res?.favored
    if (detail.value) detail.value.favored = typeof next === 'boolean' ? next : !detail.value.favored
    showToast(detail.value.favored ? '已加入收藏' : '已取消收藏')
  } catch {
    // 请求层已经提示
  } finally {
    favBusy.value = false
  }
}

async function openChat() {
  if (!store.isLogin) return goLogin()
  if (isOwner.value) return showToast('这是你自己发布的教材')
  if (chatBusy.value) return
  chatBusy.value = true
  try {
    const c = await conversationApi.create(Number(id))
    if (c?.id) {
      await promptListingCard(c.id)
      router.push({
        path: `/chat/${c.id}`,
        query: {
          listingId: id,
          title: listing.value?.title || '',
          name: listing.value?.sellerNickname || '卖家'
        }
      })
    }
  } catch {
    // 请求层已经提示
  } finally {
    chatBusy.value = false
  }
}

/** 发起对话前：这条会话里没发过本商品的信息卡，就问一下要不要先发过去。 */
async function promptListingCard(conversationId) {
  const l = listing.value
  if (!l) return
  try {
    const res = await conversationApi.cardSent(conversationId, 'LISTING_CARD', Number(id))
    if (res?.sent) return
  } catch {
    return
  }
  try {
    await showConfirmDialog({
      title: '把商品信息发给卖家？',
      message: `《${l.title || '这本教材'}》¥${money(l.price)}\n取书地点：${l.pickupPlace || '下单后与卖家约定'}\n取书时间：${pickupTimeText.value}\n\n先发过去，卖家才知道你要聊哪本书。`,
      confirmButtonText: '发送商品信息',
      cancelButtonText: '直接聊天'
    })
  } catch {
    return
  }
  try {
    await conversationApi.send(conversationId, {
      type: 'LISTING_CARD',
      content: `【商品】${l.title || '教材'}\n价格：¥${money(l.price)}\n取书地点：${l.pickupPlace || '下单后与卖家约定'}\n取书时间：${pickupTimeText.value}`,
      extra: String(id)
    })
  } catch {
    // 发送失败不挡进入对话
  }
}

async function openBuy() {
  if (!store.isLogin) return goLogin()
  if (isOwner.value) return showToast('不能购买自己发布的教材')
  if (listing.value?.status !== 'ON_SALE') return showToast('该教材已下架或已被下单')
  pointPopup.value = true
}

async function createOrder() {
  if (creating.value) return
  creating.value = true
  try {
    const order = await orderApi.create({
      listingId: Number(id),
      requestId: newRequestId()
    })
    pointPopup.value = false
    showToast('下单成功，请尽快确认订单')
    if (order?.orderNo) router.push(`/order/${order.orderNo}`)
    else router.push('/orders')
  } catch {
    // 请求层已经提示，保留弹层方便重试
  } finally {
    creating.value = false
  }
}

async function offline() {
  try {
    await showConfirmDialog({
      title: '下架教材',
      message: '下架后同学们将无法再看到这本教材，确定吗？',
      confirmButtonText: '下架'
    })
  } catch {
    return
  }
  offlining.value = true
  try {
    await listingApi.offline(id)
    showToast('已下架')
    await load()
  } catch {
    // 请求层已经提示
  } finally {
    offlining.value = false
  }
}

async function online() {
  if (onlining.value) return
  onlining.value = true
  try {
    await listingApi.online(id)
    showToast('已上架，同学现在能搜到了')
    await load()
  } catch {
    // 请求层已经提示
  } finally {
    onlining.value = false
  }
}

const boostFee = computed(() => (Math.ceil(Number(boostDays.value) / 3) * 5).toFixed(2))

async function loadBoost() {
  if (!isOwner.value) return
  try {
    const res = await boostApi.active(id)
    boostUntil.value = res?.expireAt || res?.boostUntil || ''
  } catch {
    boostUntil.value = ''
  }
}

const boostChannels = computed(() => {
  const list = []
  if (boostPayMethods.wechat) list.push({ name: '微信支付', value: 'WECHAT' })
  if (boostPayMethods.alipay && boostPayMethods.alipayWap && isMobile()) list.push({ name: '支付宝', value: 'ALIPAY' })
  if (!list.length && !boostPayMethods.wechat && !boostPayMethods.alipay) list.push({ name: '演示支付', value: 'MOCK' })
  return list
})
const boostPayHint = computed(() => {
  if (boostPayMethods.alipay && boostPayMethods.alipayWap && !isMobile()) {
    return '支付宝加急费请在手机浏览器打开本页支付。'
  }
  return '支付通道暂不可用，请稍后再试。'
})

async function loadBoostPayMethods() {
  try {
    const m = await payApi.methods()
    boostPayMethods.wechat = !!m?.wechat
    boostPayMethods.alipay = !!m?.alipay
    boostPayMethods.alipayWap = !!m?.alipayWap
  } catch {
    boostPayMethods.wechat = false
    boostPayMethods.alipay = false
    boostPayMethods.alipayWap = false
  }
  if (!boostChannels.value.some((c) => c.value === boostChannel.value)) {
    boostChannel.value = boostChannels.value[0]?.value || ''
  }
}

function applyBoostPayInfo(res) {
  boostPayInfo.payNo = res?.payNo || ''
  boostPayInfo.amount = Number(res?.amount || 0).toFixed(2)
  boostPayInfo.qrImage = res?.qrImage || ''
  boostPayInfo.redirectUrl = res?.redirectUrl || ''
  boostPayInfo.payMode = res?.payMode || ''
}

function openBoostPayPopup(res, autoJump = true) {
  applyBoostPayInfo(res)
  boostPayVisible.value = true
  if (boostPayInfo.redirectUrl && isMobile() && autoJump) {
    if (isWechatBrowser() && boostPayInfo.payMode === 'alipay_wap') {
      showToast('微信内打不开支付宝收银台，请点右上角「在浏览器打开」')
    } else {
      jumpToPay(boostPayInfo.redirectUrl, { type: 'boost', id: boostPayInfo.payNo })
    }
  }
  startBoostPayPolling()
}

function openBoostPayUrl() {
  if (!boostPayInfo.redirectUrl) return
  jumpToPay(boostPayInfo.redirectUrl, { type: 'boost', id: boostPayInfo.payNo })
}

function stopBoostPayPolling() {
  if (boostPayTimer) {
    clearInterval(boostPayTimer)
    boostPayTimer = null
  }
}

function startBoostPayPolling() {
  stopBoostPayPolling()
  boostPayTimer = setInterval(checkBoostPayOnce, 3000)
}

async function checkBoostPayOnce(silent = true) {
  try {
    const s = await payApi.status(boostPayInfo.payNo)
    if (s?.paid) {
      stopBoostPayPolling()
      boostPayVisible.value = false
      showToast('加急已生效，检索排到最前')
      await loadBoost()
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

async function checkBoostPayNow() {
  if (boostChecking.value || !boostPayInfo.payNo) return
  boostChecking.value = true
  try {
    await checkBoostPayOnce(false)
  } finally {
    boostChecking.value = false
  }
}

function closeBoostPay() {
  stopBoostPayPolling()
  boostPayVisible.value = false
}

async function resumeBoostPay() {
  const pending = takePendingPay()
  if (!pending || pending.type !== 'boost' || !pending.id) return
  try {
    const s = await payApi.status(pending.id)
    if (s?.paid) {
      showToast('加急已生效，检索排到最前')
      await loadBoost()
      await load()
      return
    }
    if (s?.payStatus === 'CREATED') {
      openBoostPayPopup(s, false)
    }
  } catch {
    // 查询失败时用户可重新下单
  }
}

async function buyBoost() {
  if (boostBusy.value || !boostChannel.value) return
  boostBusy.value = true
  try {
    const res = await boostApi.buy(id, {
      days: Number(boostDays.value),
      channel: boostChannel.value,
      client: clientTag()
    })
    if (res?.paid) {
      showToast('加急已生效，检索排到最前')
      showBoost.value = false
      await loadBoost()
      await load()
      return
    }
    showBoost.value = false
    openBoostPayPopup(res)
  } catch {
    // 请求层已经提示
  } finally {
    boostBusy.value = false
  }
}

onMounted(async () => {
  await load()
  await loadBoostPayMethods()
  await resumeBoostPay()
})
onBeforeUnmount(stopBoostPayPolling)
</script>

<style scoped>
.detail-page {
  padding-bottom: 104px;
  background: var(--bg);
}

/* ---------- 骨架 ---------- */
.loading-wrap {
  padding-top: 12px;
}
.skeleton-cover {
  height: 260px;
  border-radius: var(--radius-lg);
  background: linear-gradient(100deg, #eef2ef 30%, #f7faf8 50%, #eef2ef 70%);
  background-size: 200% 100%;
  animation: shine 1.2s infinite linear;
}
.skeleton-line {
  height: 14px;
  margin-top: 12px;
  border-radius: 7px;
  background: #eef2ef;
}
.w40 {
  width: 40%;
}
.w60 {
  width: 60%;
}
.w70 {
  width: 70%;
}
.w80 {
  width: 80%;
}
@keyframes shine {
  from {
    background-position: 120% 0;
  }
  to {
    background-position: -60% 0;
  }
}

/* ---------- 图廊 ---------- */
.gallery-bleed {
  margin: 0;
}
@media (min-width: 641px) {
  .gallery-bleed {
    max-width: 1160px;
    margin: 10px auto 0;
    padding: 0 12px;
  }
  .gallery-bleed .gallery {
    border-radius: var(--radius-lg);
    box-shadow: var(--shadow);
  }
}
.gallery {
  position: relative;
  aspect-ratio: 1 / 1;
  max-height: 460px;
  overflow: hidden;
  background: linear-gradient(135deg, var(--brand-weak), #f2f6f3);
}
.gallery :deep(.van-swipe) {
  position: relative;
  z-index: 1;
}
.gallery :deep(.van-swipe),
.gallery :deep(.van-swipe-item) {
  height: 100%;
}
.gallery-fallback {
  position: absolute;
  inset: 0;
  z-index: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 8px;
  color: var(--muted);
  font-size: 12px;
}
.gallery img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}
.gallery-empty {
  height: 100%;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 8px;
  color: var(--muted);
}
.empty-char {
  width: 88px;
  height: 88px;
  border-radius: 24px;
  display: grid;
  place-items: center;
  font-size: 34px;
  font-weight: 800;
  color: var(--brand);
  background: #fff;
  box-shadow: var(--shadow);
}
.counter {
  position: absolute;
  right: 12px;
  bottom: 12px;
  z-index: 2;
  padding: 3px 10px;
  border: none;
  border-radius: 999px;
  font-size: 12px;
  color: #fff;
  background: rgba(12, 24, 18, 0.55);
  backdrop-filter: blur(6px);
}
.video-chip {
  position: absolute;
  left: 12px;
  bottom: 12px;
  z-index: 2;
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 4px 10px;
  border: none;
  border-radius: 999px;
  font-size: 12px;
  color: #fff;
  background: rgba(12, 24, 18, 0.55);
  backdrop-filter: blur(6px);
}
.status-veil {
  position: absolute;
  inset: 0;
  display: grid;
  place-items: center;
  font-size: 20px;
  font-weight: 800;
  letter-spacing: 2px;
  color: #fff;
  background: rgba(12, 24, 18, 0.44);
  backdrop-filter: blur(1px);
}

/* ---------- 主体 ---------- */
.body > .card,
.body > :deep(.price-index) {
  margin-top: 12px;
}
.head-card {
  margin-top: -18px;
  padding-top: 18px;
  border-radius: var(--radius-lg) var(--radius-lg) var(--radius-lg) var(--radius-lg);
  position: relative;
}
.price-row {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 10px;
}
.price-box {
  display: flex;
  align-items: baseline;
  color: var(--accent);
  font-weight: 800;
  line-height: 1;
}
.price-box .cur {
  font-size: 16px;
}
.price-box .int {
  font-size: 34px;
  letter-spacing: -0.5px;
}
.price-box .dec {
  font-size: 18px;
}
.save-tag {
  margin-left: 8px;
  padding: 2px 8px;
  border-radius: 6px;
  font-size: 11px;
  font-weight: 600;
  color: #b23c12;
  background: #fdece4;
}
.fame {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 2px;
  font-size: 11px;
  color: var(--muted);
}
.origin {
  display: block;
  margin-top: 8px;
  font-size: 12px;
  color: var(--muted);
}
.title {
  margin: 8px 0 0;
  font-size: 18px;
  font-weight: 700;
  line-height: 1.42;
  color: var(--ink);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.service-row {
  width: 100%;
  margin-top: 12px;
  padding: 0;
  display: flex;
  align-items: center;
  gap: 12px;
  border: none;
  background: none;
  font-size: 12px;
  color: var(--ink-2);
  text-align: left;
}
.service-item {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  white-space: nowrap;
}
.service-item :deep(.van-icon) {
  color: var(--brand);
  font-size: 13px;
}
.service-arrow {
  margin-left: auto;
  color: var(--muted);
  font-size: 12px;
}
.tag-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-top: 12px;
}
.cond-tag {
  padding: 3px 10px;
  border-radius: 8px;
  font-size: 12px;
  font-weight: 600;
  color: #fff;
  background: linear-gradient(120deg, var(--brand), var(--brand-2));
}
.set-tag {
  padding: 3px 10px;
  border-radius: 8px;
  font-size: 12px;
  font-weight: 600;
  color: var(--accent);
  background: #fdeee8;
}
.unit-tag {
  margin-left: 2px;
  font-size: 13px;
  font-weight: 600;
  color: var(--muted);
}
.meta {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  font-size: 12px;
  color: var(--muted);
}

.section-head {
  margin-bottom: 10px;
}
.section-head h2 {
  margin: 0;
  font-size: 15px;
  font-weight: 700;
  color: var(--ink);
}
.cond-line {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 8px;
}
.desc {
  margin: 0;
  font-size: 13.5px;
  line-height: 1.72;
  color: var(--ink-2);
  white-space: pre-wrap;
  word-break: break-word;
}
.link-btn {
  margin-top: 10px;
  padding: 0;
  display: inline-flex;
  align-items: center;
  gap: 2px;
  border: none;
  background: none;
  font-size: 12.5px;
  color: var(--brand);
}

.info-card {
  padding-top: 12px;
  padding-bottom: 12px;
}
.info-line {
  display: flex;
  gap: 12px;
  padding: 5px 0;
  font-size: 13px;
  line-height: 1.5;
}
.info-line .label {
  flex: 0 0 62px;
  color: var(--muted);
}
.info-line .value {
  flex: 1;
  min-width: 0;
  color: var(--ink-2);
}

.param-list {
  margin: 0;
}
.param-row {
  display: flex;
  gap: 12px;
  padding: 6px 0;
  font-size: 13px;
  line-height: 1.5;
  border-bottom: 1px dashed rgba(22, 32, 28, 0.06);
}
.param-row:last-child {
  border-bottom: none;
}
.param-row dt {
  flex: 0 0 62px;
  color: var(--muted);
}
.param-row dd {
  margin: 0;
  flex: 1;
  min-width: 0;
  color: var(--ink-2);
  word-break: break-word;
}
.expand {
  margin-top: 4px;
}
.gist {
  margin: 0;
  font-size: 13px;
  line-height: 1.7;
  color: var(--ink-2);
  white-space: pre-wrap;
  word-break: break-word;
}

/* ---------- 卖家 ---------- */
.seller-main {
  width: 100%;
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 0;
  border: none;
  background: none;
  text-align: left;
}
.avatar-fallback {
  flex: 0 0 48px;
  width: 48px;
  height: 48px;
  border-radius: 50%;
  display: grid;
  place-items: center;
  font-size: 18px;
  font-weight: 700;
  color: var(--brand);
  background: var(--brand-weak);
}
.seller-info {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 3px;
}
.seller-name {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 15px;
  font-weight: 700;
  color: var(--ink);
}
.mini-tag {
  padding: 1px 6px;
  border-radius: 5px;
  font-size: 10px;
  font-weight: 600;
  color: var(--brand);
  background: var(--brand-weak);
}
.seller-sub {
  font-size: 12px;
  color: var(--muted);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.seller-arrow {
  color: var(--muted);
}
.seller-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-top: 12px;
  padding-top: 12px;
  border-top: 1px solid var(--line);
}
.credit {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 12px;
  color: var(--muted);
}
.credit strong {
  font-size: 14px;
  color: var(--brand);
  font-variant-numeric: tabular-nums;
}
.credit .dot {
  width: 3px;
  height: 3px;
  border-radius: 50%;
  background: var(--line);
}

/* ---------- 评价 ---------- */
.avg {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  font-size: 13px;
  font-weight: 700;
  color: var(--accent);
}
.review-list {
  margin: 0;
  padding: 0;
  list-style: none;
  display: grid;
  gap: 12px;
}
.review-item {
  padding-bottom: 12px;
  border-bottom: 1px dashed rgba(22, 32, 28, 0.08);
}
.review-item:last-child {
  padding-bottom: 0;
  border-bottom: none;
}
.reviewer {
  font-size: 13px;
  color: var(--ink);
}
.stars {
  font-size: 12px;
  letter-spacing: 1px;
  color: #f0a72a;
}
.review-text {
  margin: 6px 0 4px;
  font-size: 13px;
  line-height: 1.6;
  color: var(--ink-2);
  word-break: break-word;
}

/* ---------- 同款 ---------- */
.similar-scroll {
  display: flex;
  gap: 10px;
  overflow-x: auto;
  padding-bottom: 4px;
  scrollbar-width: none;
}
.similar-scroll::-webkit-scrollbar {
  display: none;
}
.mini-card {
  flex: 0 0 108px;
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 0;
  border: none;
  background: none;
  text-align: left;
}
.mini-cover {
  width: 108px;
  height: 108px;
  border-radius: 12px;
  overflow: hidden;
  display: grid;
  place-items: center;
  background: linear-gradient(135deg, var(--brand-weak), #f4f7f5);
}
.mini-cover img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}
.mini-char {
  font-size: 26px;
  font-weight: 800;
  color: var(--brand);
}
.mini-price {
  font-size: 14px;
  font-weight: 800;
  color: var(--accent);
}
.mini-title {
  font-size: 12px;
  line-height: 1.4;
  color: var(--ink-2);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.mini-cond {
  font-size: 11px;
  color: var(--muted);
}

.safe-tip {
  display: flex;
  align-items: flex-start;
  gap: 6px;
  margin: 14px 2px 0;
  font-size: 11.5px;
  line-height: 1.6;
  color: var(--muted);
}
.safe-tip :deep(.van-icon) {
  margin-top: 2px;
  color: var(--brand);
}

/* ---------- 底部操作栏 ---------- */
.action-bar {
  position: fixed;
  left: 0;
  right: 0;
  bottom: 0;
  z-index: 30;
  padding-bottom: env(safe-area-inset-bottom, 0px);
  background: rgba(255, 255, 255, 0.92);
  backdrop-filter: blur(12px);
  box-shadow: 0 -6px 24px -16px rgba(16, 32, 24, 0.4);
}
.action-inner {
  width: 100%;
  max-width: 1160px;
  margin: 0 auto;
  padding: 8px 12px;
  display: flex;
  align-items: center;
  gap: 12px;
}
.bar-icon {
  flex: 0 0 auto;
  min-width: 44px;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 2px;
  padding: 2px 0;
  border: none;
  background: none;
  font-size: 10.5px;
  color: var(--ink-2);
}
.bar-icon.on {
  color: var(--accent);
}
.bar-icon.disabled {
  opacity: 0.45;
}
.owner-tip {
  flex: 1 1 auto;
  min-width: 0;
  text-align: right;
  font-size: 12px;
  color: var(--muted);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.boost-btn {
  flex: 0 0 64px;
  height: 42px;
  margin-right: 8px;
}
.offline-btn {
  flex: 0 0 92px;
  height: 42px;
}
.edit-btn {
  flex: 0 0 64px;
  height: 42px;
  margin-right: 8px;
}
.online-btn {
  flex: 0 0 92px;
  height: 42px;
  border: 0 !important;
  background: linear-gradient(120deg, var(--brand), var(--brand-2)) !important;
}
.want-btn {
  flex: 1;
  height: 44px;
  font-size: 15px;
  font-weight: 700;
  letter-spacing: 1px;
  background: linear-gradient(120deg, var(--brand), var(--brand-2)) !important;
  border-color: transparent !important;
  box-shadow: 0 10px 22px -12px rgba(31, 106, 77, 0.9);
}

/* ---------- 弹层 ---------- */
.sheet {
  padding: 18px 16px calc(16px + env(safe-area-inset-bottom, 0px));
}
.sheet-title {
  margin: 0 0 4px;
  font-size: 16px;
  font-weight: 700;
  color: var(--ink);
  text-align: center;
}
.sheet-sub {
  margin: 0 0 12px;
  font-size: 12px;
  text-align: center;
}
.popup-hint {
  margin: 0 0 12px;
  font-size: 12px;
}
.popup-loading {
  padding: 24px 0;
  display: grid;
  place-items: center;
}
.promise-list {
  margin: 0;
  padding: 0;
  list-style: none;
  display: grid;
  gap: 12px;
}
.promise-list li {
  display: flex;
  flex-direction: column;
  gap: 3px;
  font-size: 13px;
  line-height: 1.6;
}
.promise-list strong {
  color: var(--ink);
}
.detail-video {
  width: 100%;
  margin-top: 8px;
  border-radius: 12px;
  background: #000;
  max-height: 60vh;
}
.video-fail {
  display: grid;
  justify-items: center;
  gap: 8px;
  padding: 28px 16px;
  margin-top: 8px;
  border-radius: 12px;
  background: var(--bg);
  color: var(--muted);
  text-align: center;
}
.video-fail p {
  margin: 0;
  font-size: 13px;
}
.buy-card {
  padding: 14px;
  border: 1px solid var(--line);
  border-radius: var(--radius);
  background: var(--bg);
}
.buy-between {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 10px;
}
.buy-title {
  flex: 1;
  min-width: 0;
  font-size: 14px;
  line-height: 1.45;
  color: var(--ink);
}
.buy-price {
  font-size: 18px;
  font-weight: 700;
  color: var(--brand);
  white-space: nowrap;
}
.buy-row {
  display: flex;
  gap: 10px;
  margin-top: 10px;
  font-size: 12px;
  line-height: 1.5;
}
.buy-label {
  width: 56px;
  flex: 0 0 56px;
  color: var(--muted);
}
.buy-value {
  flex: 1;
  min-width: 0;
  color: var(--ink);
  font-weight: 500;
  word-break: break-all;
}
.popup-foot {
  margin-top: 16px;
}
.empty-wrap {
  margin-top: 12px;
}

@media (min-width: 641px) {
  .gallery-bleed {
    margin: 10px 0 0;
    border-radius: var(--radius-lg);
    overflow: hidden;
    box-shadow: var(--shadow);
  }
  .head-card {
    margin-top: 12px;
  }
}

/* 桌面端：左图右文的双栏，和淘宝电脑版一致 */
@media (min-width: 961px) {
  .detail-page {
    display: grid;
    grid-template-columns: minmax(0, 430px) minmax(0, 1fr);
    column-gap: 20px;
    align-items: start;
    max-width: 1160px;
    margin: 0 auto;
    padding: 0 12px 104px;
  }
  /* 导航栏占位与加载/空态横跨两栏 */
  .detail-page > .van-nav-bar--fixed,
  .detail-page > .container:not(.body) {
    grid-column: 1 / -1;
  }
  .gallery-bleed {
    grid-column: 1;
    max-width: none;
    margin: 12px 0 0;
    padding: 0;
    position: sticky;
    top: 60px;
  }
  .gallery-bleed .gallery {
    max-height: none;
    aspect-ratio: 1 / 1;
  }
  .body {
    grid-column: 2;
    max-width: none;
    margin: 12px 0 0;
    padding: 0;
  }
  .head-card {
    margin-top: 0;
  }
  .want-btn {
    flex: 0 0 240px;
  }
}
</style>
<style scoped>
.boost-days { display: flex; gap: 8px; margin: 12px 0; }
.boost-opt { flex: 1; border: 1px solid #e3e7e4; background: #fff; color: #4b5751; border-radius: 10px; padding: 10px 0; font-size: 13px; }
.boost-opt.on { border-color: #b3452f; color: #b3452f; background: #fff6f2; font-weight: 600; }
.boost-fee { font-size: 13px; color: #4b5751; }
.boost-fee b { color: #b3452f; font-size: 18px; }
.boost-channels { display: flex; gap: 8px; margin: 10px 0 4px; }
.boost-qr { width: 200px; height: 200px; display: block; margin: 8px auto; border-radius: 12px; background: #fff; }
.boost-pay-foot { display: flex; justify-content: flex-end; gap: 8px; }

/* 手机端：卖家操作栏按钮多，隐藏说明文字并收窄按钮，避免文字被挤成竖排 */
@media (max-width: 560px) {
  .action-inner { gap: 8px; padding: 8px 10px; }
  .owner-tip { display: none; }
  .edit-btn,
  .boost-btn,
  .offline-btn { white-space: nowrap; font-size: 13px; padding: 0 !important; }
  .edit-btn { flex: 0 0 60px; margin-right: 0; }
  .boost-btn { flex: 0 0 60px; margin-right: 0; }
  .offline-btn { flex: 0 0 76px; }
}
</style>

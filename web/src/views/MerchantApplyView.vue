<template>
  <div class="page merchant-page">
    <van-nav-bar title="商户中心" left-arrow fixed placeholder safe-area-inset-top @click-left="router.back()" />

    <div class="container">
      <section v-if="!isMerchantAccount" class="card guide-card">
        <h2 class="card-title">商户是独立账号</h2>
        <p class="muted">
          当前登录的是学生账号，不能在这里开店。请退出后，在登录页切到「商户登录」，
          用手机号验证码登录（首次会自动创建商户账号），再回来填写店铺资料等运营审核。
        </p>
        <van-button block round plain type="primary" class="guide-btn" @click="goMerchantLogin">
          去商户登录
        </van-button>
      </section>

      <section v-if="isMerchantAccount" class="hero" :class="statusTone">
        <div class="hero-icon">
          <van-icon name="shop-o" size="26" />
        </div>
        <div class="hero-main">
          <h1>{{ merchant ? merchant.shopName : '校园商户入驻' }}</h1>
          <p>{{ statusDesc }}</p>
        </div>
        <span v-if="merchant" class="status-tag">{{ statusText }}</span>
      </section>

      <section v-if="isMerchantAccount && merchant && merchant.status === 'APPROVED'" class="stats card">
        <div class="stat">
          <strong>{{ stats?.onSale ?? merchant.listingCount ?? 0 }}</strong>
          <span>在架教材</span>
        </div>
        <div class="stat">
          <strong>{{ stats?.total ?? '--' }}</strong>
          <span>累计发布</span>
        </div>
        <div class="stat">
          <strong class="stat-contact">{{ merchant.contact || '--' }}</strong>
          <span>联系方式</span>
        </div>
      </section>

      <!-- 入驻申请 -->
      <section v-if="isMerchantAccount && showApply" class="card">
        <div class="between">
          <h2 class="card-title">{{ merchant ? '重新提交申请' : '提交入驻申请' }}</h2>
          <span class="muted small">审核通过后可批量上架</span>
        </div>
        <p v-if="merchant?.rejectReason" class="reject-tip">
          <van-icon name="warning-o" /> 上次未通过：{{ merchant.rejectReason }}
        </p>
        <van-cell-group inset class="form">
          <van-field v-model="applyForm.shopName" label="店铺名称" maxlength="40" placeholder="例如：梅园旧书店" />
          <van-field v-model="applyForm.contact" label="联系方式" maxlength="40" placeholder="手机号 / 微信号" />
        </van-cell-group>
        <div class="license-wrap">
          <p class="field-label">营业执照 / 校园代理授权</p>
          <DemoUploader v-model="applyForm.licenseUrl" label="上传证照" file-key="merchant-license" />
        </div>
        <van-button
          block
          round
          type="primary"
          class="submit-btn"
          :loading="applying"
          loading-text="提交中"
          @click="submitApply"
        >
          提交申请
        </van-button>
      </section>

      <!-- 批量上架 -->
      <section v-if="isMerchantAccount && isApproved" class="card batch-card">
        <div class="between">
          <h2 class="card-title">批量上架</h2>
          <span class="muted small">单批 ≤ 100 本，整批事务</span>
        </div>

        <div v-for="(row, idx) in drafts" :key="idx" class="draft-row">
          <div class="between draft-head">
            <strong>第 {{ idx + 1 }} 本</strong>
            <button type="button" class="remove" @click="removeDraft(idx)">
              <van-icon name="cross" size="14" />
            </button>
          </div>
          <van-field v-model="row.title" label="书名" maxlength="80" placeholder="必填" />
          <van-field v-model="row.price" type="number" label="售价" placeholder="0.00">
            <template #button><span class="unit">元</span></template>
          </van-field>
          <van-field v-model="row.originalPrice" type="number" label="原价" placeholder="选填" />
          <van-field
            :model-value="conditionText(row.conditionLevel)"
            label="品相"
            readonly
            is-link
            placeholder="请选择"
            @click="openCondition(idx)"
          />
          <van-cell :title="row.isSet ? `成套出售 · ${row.volumeCount} 册` : '单册出售'" center>
            <template #right-icon>
              <div class="set-line">
                <van-switch v-model="row.isSet" size="18" @update:model-value="(v) => onDraftSetChange(row, v)" />
                <van-stepper v-if="row.isSet" v-model="row.volumeCount" :min="2" :max="50" integer />
              </div>
            </template>
          </van-cell>
          <p v-if="row.isSet" class="muted small set-tip">缺册的套书也可以正常上架，请在描述里写清「原本几册、缺哪一册」。</p>
          <van-field v-model="row.textbookId" type="number" label="教材 ID" placeholder="选填" />          <van-field v-model="row.courseId" type="number" label="课程 ID" placeholder="选填" />
          <van-field
            v-model="row.description"
            type="textarea"
            rows="2"
            autosize
            maxlength="200"
            label="描述"
            placeholder="选填"
          />
          <div class="draft-media">
            <div class="between media-head">
              <span class="muted small">实拍图（{{ row.images.length }} 张，第一张作封面）</span>
              <span class="muted small">可一直加，数量不限</span>
            </div>
            <div class="media-grid">
              <div v-for="(url, imgIdx) in row.images" :key="`${url}-${imgIdx}`" class="media-cell">
                <img :src="mediaUrl(url)" alt="" @error="row.images.splice(imgIdx, 1)" />
                <span v-if="imgIdx === 0" class="cover-tag">封面</span>
                <button type="button" class="media-del" @click="row.images.splice(imgIdx, 1)">
                  <van-icon name="cross" size="12" />
                </button>
              </div>
              <button
                type="button"
                class="media-add"
                :disabled="uploadingImages === idx"
                @click="pickImages(idx)"
              >
                <van-icon :name="uploadingImages === idx ? 'replay' : 'plus'" size="18" />
                <span>{{ uploadingImages === idx ? '上传中…' : '上传图片' }}</span>
              </button>
            </div>
            <div class="draft-video">
              <span class="muted small">介绍视频（选填，一个）</span>
              <div v-if="row.videoUrl" class="video-cell">
                <video :src="mediaUrl(row.videoUrl)" muted playsinline preload="metadata" />
                <button type="button" class="media-del" @click="row.videoUrl = ''">
                  <van-icon name="cross" size="12" />
                </button>
              </div>
              <button
                v-else
                type="button"
                class="media-add video-add"
                :disabled="uploadingVideo === idx"
                @click="pickVideo(idx)"
              >
                <van-icon name="video-o" size="18" />
                <span>{{ uploadingVideo === idx ? '上传中…' : '上传视频' }}</span>
              </button>
            </div>
          </div>
        </div>

        <!-- 复用同一个隐藏 input：选中哪一本就传哪一本，避免每本都挂一个 input -->
        <input ref="imgInput" type="file" accept="image/*" multiple class="sr-file" @change="onImagesPicked" />
        <input ref="videoInput" type="file" accept="video/*" class="sr-file" @change="onVideoPicked" />

        <van-button size="small" round plain type="primary" icon="plus" @click="addDraft">添加一本</van-button>

        <div class="batch-foot">
          <span class="muted small">待上架 {{ drafts.length }} 本</span>
          <van-button
            round
            type="primary"
            :loading="batching"
            loading-text="上架中"
            :disabled="!drafts.length"
            @click="submitBatch"
          >
            批量上架
          </van-button>
        </div>
      </section>

      <!-- 批量下架 -->
      <section v-if="isMerchantAccount && isApproved" class="card">
        <div class="between">
          <h2 class="card-title">批量下架</h2>
          <van-button size="mini" round plain :loading="mineLoading" @click="loadMine">刷新</van-button>
        </div>
        <p class="muted small">勾选需要下架的在售教材。</p>
        <van-checkbox-group v-model="offlineIds">
          <label v-for="l in myListings" :key="l.id" class="listing-row">
            <van-checkbox :name="l.id" />
            <div class="listing-main">
              <strong class="clamp-1">{{ l.title || '未命名教材' }}</strong>
              <span class="muted small">{{ money(l.price) }} · {{ l.status }}</span>
            </div>
          </label>
        </van-checkbox-group>
        <EmptyState v-if="!myListings.length" text="还没有发布过教材" icon="📚" />
        <van-button
          block
          round
          plain
          type="danger"
          class="submit-btn"
          :loading="offlining"
          :disabled="!offlineIds.length"
          @click="submitOffline"
        >
          下架选中（{{ offlineIds.length }}）
        </van-button>
      </section>

      <div class="more">
        <van-cell title="单本发布教材" is-link icon="plus" @click="router.push('/publish')" />
        <van-cell title="我的教材" is-link icon="notes-o" @click="router.push('/search?mine=1')" />
      </div>

      <p class="muted foot">商户功能用于批量运营，普通同学可在发布页单本出售。</p>
    </div>

    <van-popup v-model:show="conditionPopup" position="bottom" round>
      <van-picker
        title="选择品相"
        :columns="CONDITION_OPTIONS.map((c) => ({ text: c.text, value: c.value }))"
        @confirm="onConditionConfirm"
        @cancel="conditionPopup = false"
      />
    </van-popup>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { showToast } from 'vant'
import { fileApi, listingApi, merchantApi } from '@/api'
import { CONDITION_OPTIONS, conditionText, mediaUrl, money } from '@/utils/format'
import DemoUploader from '@/components/DemoUploader.vue'
import EmptyState from '@/components/EmptyState.vue'
import { useUserStore } from '@/store/user'

const router = useRouter()
const store = useUserStore()

/** 商户是独立账号：只有 role=MERCHANT 的账号能在这里提交入驻资料 */
const isMerchantAccount = computed(() => store.hasRole('MERCHANT'))

function goMerchantLogin() {
  store.logout()
  router.replace({ path: '/login', query: { loginType: 'MERCHANT' } })
}

const loading = ref(false)
const applying = ref(false)
const batching = ref(false)
const offlining = ref(false)
const mineLoading = ref(false)

const merchant = ref(null)
const stats = ref(null)

const applyForm = reactive({ shopName: '', licenseUrl: '', contact: '' })

const drafts = ref([])
const conditionPopup = ref(false)
const conditionIndex = ref(0)

const myListings = ref([])
const offlineIds = ref([])

const isApproved = computed(() => merchant.value?.status === 'APPROVED')
const showApply = computed(() => !merchant.value || merchant.value.status === 'REJECTED')

const STATUS_TEXT = { PENDING: '审核中', APPROVED: '已入驻', REJECTED: '未通过', FROZEN: '已冻结' }
const statusText = computed(() => STATUS_TEXT[merchant.value?.status] || '未知')
const statusTone = computed(() => {
  const s = merchant.value?.status
  if (s === 'APPROVED') return 'ok'
  if (s === 'REJECTED' || s === 'FROZEN') return 'danger'
  return 'warn'
})
const statusDesc = computed(() => {
  const s = merchant.value?.status
  if (!s) return '提交资料，审核通过后可批量上架教材'
  return (
    {
      PENDING: '资料已提交，等待平台审核',
      APPROVED: '店铺运营中，可批量上架与下架',
      REJECTED: '申请未通过，修改资料后可重新提交',
      FROZEN: '店铺已被冻结，请联系平台处理'
    }[s] || '状态更新中'
  )
})

const recordsOf = (res) => (Array.isArray(res) ? res : res?.records || [])

function newDraft() {
  return {
    title: '',
    price: '',
    originalPrice: '',
    conditionLevel: 'GOOD',
    textbookId: '',
    courseId: '',
    description: '',
    images: [],
    videoUrl: '',
    isSet: false,
    volumeCount: 1
  }
}

/** 每本草稿单独切换套装：打开时默认 3 册（上中下），关掉回归 1 册。 */
function onDraftSetChange(row, on) {
  if (on && (!row.volumeCount || row.volumeCount < 2)) row.volumeCount = 3
  if (!on) row.volumeCount = 1
}

/** 隐藏 input 复用：记录这次点的是哪一本，选完文件回填对应草稿 */
const imgInput = ref(null)
const videoInput = ref(null)
const imageTarget = ref(-1)
const videoTarget = ref(-1)
const uploadingImages = ref(-1)
const uploadingVideo = ref(-1)

function pickImages(idx) {
  imageTarget.value = idx
  imgInput.value?.click()
}

function pickVideo(idx) {
  videoTarget.value = idx
  videoInput.value?.click()
}

/** 多选上传：一次选了 N 张就按顺序追加到这一本的 images，第一张自动成为封面 */
async function onImagesPicked(e) {
  const files = Array.from(e.target.files || [])
  e.target.value = ''
  const row = drafts.value[imageTarget.value]
  if (!row || !files.length) return
  uploadingImages.value = imageTarget.value
  try {
    let added = 0
    let skipped = 0
    for (const file of files) {
      if (file.size > 10 * 1024 * 1024) {
        skipped += 1
        continue
      }
      const res = await fileApi.upload(file, 'image')
      const url = res?.url || res?.path
      if (url) {
        row.images.push(url)
        added += 1
      }
    }
    if (skipped) showToast(`有 ${skipped} 张图片超过 10MB 已跳过，请压缩后再传`)
    if (added) showToast(`已上传 ${added} 张图片`)
  } catch {
    // 请求层已经提示
  } finally {
    uploadingImages.value = -1
  }
}

async function onVideoPicked(e) {
  const file = e.target.files?.[0]
  e.target.value = ''
  const row = drafts.value[videoTarget.value]
  if (!row || !file) return
  // 后端与 nginx 都允许到 100MB，先在本地拦一次，省得传几分钟才失败
  if (file.size > 100 * 1024 * 1024) {
    return showToast('视频不能超过 100MB，请压缩或截短后再上传')
  }
  uploadingVideo.value = videoTarget.value
  try {
    const res = await fileApi.upload(file, 'video')
    const url = res?.url || res?.path
    if (url) {
      row.videoUrl = url
      showToast('视频已上传')
    }
  } catch {
    // 请求层已经提示
  } finally {
    uploadingVideo.value = -1
  }
}

function addDraft() {
  if (drafts.value.length >= 100) return showToast('单批最多 100 本')
  drafts.value.push(newDraft())
}

function removeDraft(idx) {
  drafts.value.splice(idx, 1)
}

function openCondition(idx) {
  conditionIndex.value = idx
  conditionPopup.value = true
}

function onConditionConfirm({ selectedOptions }) {
  const row = drafts.value[conditionIndex.value]
  if (row) row.conditionLevel = selectedOptions?.[0]?.value || 'GOOD'
  conditionPopup.value = false
}

async function loadMine() {
  mineLoading.value = true
  try {
    const res = await listingApi.mine({ page: 1, size: 50 })
    myListings.value = recordsOf(res)
  } catch {
    myListings.value = []
  } finally {
    mineLoading.value = false
  }
}

async function load() {
  loading.value = true
  try {
    merchant.value = await merchantApi.my()
    if (merchant.value?.shopName) applyForm.shopName = merchant.value.shopName
    if (merchant.value?.contact) applyForm.contact = merchant.value.contact
    if (merchant.value?.licenseUrl) applyForm.licenseUrl = merchant.value.licenseUrl
    if (merchant.value?.status === 'APPROVED') {
      try {
        stats.value = await merchantApi.stats()
      } catch {
        stats.value = null
      }
    }
  } catch {
    merchant.value = null
  } finally {
    loading.value = false
  }
  if (isApproved.value) loadMine()
}

async function submitApply() {
  if (applying.value) return
  if (!applyForm.shopName.trim()) return showToast('请输入店铺名称')
  if (!applyForm.contact.trim()) return showToast('请输入联系方式')
  if (!applyForm.licenseUrl) return showToast('请上传营业执照或授权证明')
  applying.value = true
  try {
    merchant.value = await merchantApi.apply({
      shopName: applyForm.shopName.trim(),
      licenseUrl: applyForm.licenseUrl,
      contact: applyForm.contact.trim()
    })
    showToast('已提交，等待平台审核')
  } catch {
    // 请求层已经提示
  } finally {
    applying.value = false
  }
}

async function submitBatch() {
  if (batching.value) return
  if (uploadingImages.value >= 0 || uploadingVideo.value >= 0) {
    return showToast('图片或视频还在上传，请等上传完成再提交')
  }
  if (!drafts.value.length) return showToast('请先添加要上架的教材')
  const payload = []
  for (let i = 0; i < drafts.value.length; i += 1) {
    const r = drafts.value[i]
    if (!r.title.trim()) return showToast(`第 ${i + 1} 本缺少书名`)
    const price = Number(r.price)
    if (!(price > 0)) return showToast(`第 ${i + 1} 本售价需大于 0`)
    if (!r.images.length) return showToast(`第 ${i + 1} 本至少上传 1 张实拍图`)
    if (r.isSet && !(Number(r.volumeCount) >= 2 && Number(r.volumeCount) <= 50)) {
      return showToast(`第 ${i + 1} 本成套书请填写册数（2-50 册）`)
    }
    payload.push({
      title: r.title.trim(),
      price,
      originalPrice: r.originalPrice ? Number(r.originalPrice) : null,
      conditionLevel: r.conditionLevel || 'GOOD',
      textbookId: r.textbookId ? Number(r.textbookId) : null,
      courseId: r.courseId ? Number(r.courseId) : null,
      description: r.description.trim(),
      images: r.images.slice(),
      videoUrl: r.videoUrl || '',
      isSet: Boolean(r.isSet),
      volumeCount: r.isSet ? Number(r.volumeCount) : 1,
      dorm: ''
    })
  }
  batching.value = true
  try {
    const res = await merchantApi.batch(payload)
    showToast(`已上架 ${res?.count ?? payload.length} 本`)
    drafts.value = []
    await load()
  } catch {
    // 请求层已经提示
  } finally {
    batching.value = false
  }
}

async function submitOffline() {
  if (offlining.value || !offlineIds.value.length) return
  offlining.value = true
  try {
    const res = await merchantApi.offline(offlineIds.value)
    showToast(`已下架 ${res?.count ?? offlineIds.value.length} 本`)
    offlineIds.value = []
    await load()
    await loadMine()
  } catch {
    // 请求层已经提示
  } finally {
    offlining.value = false
  }
}

onMounted(() => {
  addDraft()
  load()
})
</script>

<style scoped>
.guide-card {
  margin-top: 12px;
}
.guide-card .card-title {
  margin-bottom: 6px;
}
.guide-btn {
  margin-top: 12px;
}
.merchant-page {
  background: var(--bg);
}
.hero {
  margin-top: 12px;
  padding: 16px;
  border-radius: var(--radius);
  display: flex;
  align-items: center;
  gap: 12px;
  color: #fff;
  background: linear-gradient(135deg, #e08a2e, #e6a23c);
}
.hero.ok {
  background: linear-gradient(135deg, var(--brand), #3d8a66);
}
.hero.danger {
  background: linear-gradient(135deg, #b54a3a, #d2644f);
}
.hero-icon {
  width: 44px;
  height: 44px;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.2);
  display: grid;
  place-items: center;
  flex: none;
}
.hero-main {
  flex: 1;
  min-width: 0;
}
.hero-main h1 {
  margin: 0 0 4px;
  font-size: 18px;
  font-weight: 800;
}
.hero-main p {
  margin: 0;
  font-size: 12px;
  opacity: 0.9;
}
.status-tag {
  font-size: 11px;
  padding: 2px 8px;
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.22);
  border: 1px solid rgba(255, 255, 255, 0.4);
  flex: none;
}
.stats {
  margin-top: 12px;
  display: flex;
}
.stat {
  flex: 1;
  text-align: center;
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: 2px 0;
}
.stat + .stat {
  border-left: 1px solid var(--line);
}
.stat strong {
  font-size: 17px;
  color: var(--brand);
}
.stat span {
  font-size: 11px;
  color: var(--muted);
}
.card {
  margin-top: 12px;
}
.card-title {
  margin: 0;
  font-size: 15px;
}
.small {
  font-size: 11px;
}
.form {
  margin: 10px 0 0;
  overflow: hidden;
}
.license-wrap {
  margin-top: 12px;
  max-width: 180px;
}
.field-label {
  margin: 0 0 6px;
  font-size: 12px;
  color: var(--muted);
}
.submit-btn {
  margin-top: 12px;
}
.reject-tip {
  margin: 10px 0 0;
  padding: 8px 10px;
  background: #fdecea;
  color: #b54a3a;
  border-radius: 8px;
  font-size: 12px;
  line-height: 1.5;
}
.batch-card :deep(.van-field) {
  padding-left: 0;
  padding-right: 0;
}
.draft-row {
  border: 1px solid var(--line);
  border-radius: 10px;
  padding: 10px 12px;
  margin: 12px 0;
}
.draft-head {
  margin-bottom: 4px;
}
.draft-head strong {
  font-size: 13px;
}
.remove {
  border: 0;
  background: var(--bg);
  color: var(--muted);
  width: 24px;
  height: 24px;
  border-radius: 50%;
  display: grid;
  place-items: center;
  cursor: pointer;
}
.set-line {
  display: flex;
  align-items: center;
  gap: 10px;
}
.set-tip {
  margin: 0;
  padding: 0 16px 8px;
  line-height: 1.5;
  color: var(--brand);
}
.draft-media {
  margin-top: 10px;
  padding-top: 10px;
  border-top: 1px dashed var(--line);
}
.media-head {
  margin-bottom: 8px;
}
.media-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 8px;
}
.media-cell,
.media-add {
  position: relative;
  aspect-ratio: 1 / 1;
  border-radius: 10px;
  overflow: hidden;
}
.media-cell {
  border: 1px solid var(--line);
  background: var(--bg);
}
.media-cell img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}
.media-add {
  border: 1.5px dashed rgba(31, 106, 77, 0.3);
  background: linear-gradient(180deg, #fbfdfb, #f4f8f4);
  color: var(--brand);
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 4px;
  font-size: 11px;
  cursor: pointer;
}
.media-add:disabled {
  opacity: 0.6;
}
.media-del {
  position: absolute;
  top: 3px;
  right: 3px;
  width: 20px;
  height: 20px;
  border: 0;
  border-radius: 50%;
  background: rgba(0, 0, 0, 0.55);
  color: #fff;
  display: grid;
  place-items: center;
  cursor: pointer;
}
.cover-tag {
  position: absolute;
  left: 3px;
  bottom: 3px;
  padding: 1px 6px;
  border-radius: 999px;
  background: rgba(31, 106, 77, 0.86);
  color: #fff;
  font-size: 10px;
}
.draft-video {
  margin-top: 10px;
  display: flex;
  align-items: center;
  gap: 10px;
}
.video-cell {
  position: relative;
  width: 96px;
  height: 64px;
  border-radius: 8px;
  overflow: hidden;
  border: 1px solid var(--line);
  background: #000;
}
.video-cell video {
  width: 100%;
  height: 100%;
  object-fit: cover;
}
.media-add.video-add {
  aspect-ratio: auto;
  width: 96px;
  height: 64px;
  flex-direction: row;
  gap: 6px;
}
.unit {
  color: var(--muted);
  margin-left: 4px;
}
.batch-foot {
  margin-top: 14px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
}
.listing-row {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 9px 0;
  border-bottom: 1px dashed var(--line);
}
.listing-main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.listing-main strong {
  font-size: 13px;
}
.more {
  margin-top: 12px;
  overflow: hidden;
  border-radius: var(--radius);
}
.foot {
  margin: 16px 4px;
  text-align: center;
  font-size: 11px;
  line-height: 1.6;
}
.stat-contact {
  font-size: 15px !important;
  letter-spacing: 0.2px;
  font-variant-numeric: tabular-nums;
}
</style>

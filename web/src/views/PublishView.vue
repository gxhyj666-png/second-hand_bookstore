<template>
  <div class="page publish-page">
    <van-nav-bar
      :title="editing ? '编辑教材' : '发布教材'"
      left-arrow
      fixed
      placeholder
      safe-area-inset-top
      @click-left="goBack"
    />

    <div class="container">
      <div v-if="editing" class="edit-banner">
        <van-icon name="edit" />
        <div>
          <strong>正在编辑{{ editingStatusText }}</strong>
          <p>改完点下面的「保存修改」。未上架的商品改完仍保持未上架，去「我的发布」上架后才对买家可见。</p>
        </div>
      </div>

      <div class="intro">
        <h1 v-if="editing">把这本书的<br /><em>信息改准确</em></h1>
        <h1 v-else>把用过的教材<br /><em>传给下一届同学</em></h1>
        <p v-if="editing">照片、品相、价格都能改；改完记得回「我的发布」核对。</p>
        <p v-else>填完信息先保存为「未上架」，你可以在「我的发布」里核对后再上架。</p>
      </div>

      <section v-if="editing" class="card isbn-card">
        <div class="between">
          <strong>教材信息</strong>
          <span class="muted small">教材已选定，如需换一本请重新发布</span>
        </div>
        <p class="muted small isbn-tip">编辑时可以直接改价格、品相、描述和 7 张照片；封面取第 1 张。</p>
      </section>

      <!-- ISBN 扫码 / 输入（仅发布时用；编辑时教材已固定） -->
      <section v-else class="card isbn-card">
        <div class="between">
          <strong>ISBN 识别</strong>
          <span class="muted small">扫码或手动输入，自动带出书籍信息</span>
        </div>
        <div class="isbn-row">
          <van-field
            v-model="isbn"
            class="isbn-input"
            placeholder="ISBN-10 / ISBN-13"
            maxlength="17"
            clearable
            @keyup.enter="lookupIsbn"
          />
          <van-button size="small" round type="primary" :loading="isbnLoading" @click="lookupIsbn">
            查询
          </van-button>
          <!-- HTTPS 下用页内实时取景；HTTP 下浏览器禁止 getUserMedia，退回系统相机拍照 -->
          <van-button
            v-if="cameraOk"
            size="small"
            round
            type="primary"
            plain
            class="scan-btn"
            @click="showScanner = true"
          >
            扫码
          </van-button>
          <label v-else class="scan-btn" :class="{ busy: scanLoading }">
            <van-loading v-if="scanLoading" size="14" color="#1f6a4d" />
            <span v-else>扫码</span>
            <input
              ref="scanInput"
              type="file"
              accept="image/*"
              capture="environment"
              class="scan-input"
              :disabled="scanLoading"
              @change="onScanFile"
            />
          </label>
          <!-- 页内扫码时也要能退回拍照：这个输入框必须真实存在（不能用 display:none） -->
          <input
            v-if="cameraOk"
            ref="scanInput"
            type="file"
            accept="image/*"
            capture="environment"
            class="sr-file"
            :disabled="scanLoading"
            @change="onScanFile"
          />
        </div>
        <p class="muted small isbn-tip">
          <template v-if="cameraOk">点「扫码」在页面内打开摄像头，对准书背条形码即可自动识别；也可以手动输入 ISBN。</template>
          <template v-else>点「扫码」打开相机拍书背条形码，自动识别书名；也可以手动输入 ISBN。</template>
        </p>
        <p v-if="!cameraOk" class="muted small isbn-tip">
          当前用 <strong>HTTP</strong> 打开，浏览器禁止网页直接调用摄像头，所以这里调用系统相机拍照识别；
          换成 HTTPS 后可使用页内实时取景。
        </p>
      </section>

      <IsbnScanner
        :show="showScanner"
        @close="showScanner = false"
        @recognized="onScanned"
        @fallback="pickPhoto"
      />

      <van-cell-group inset class="form-group">
        <van-field v-model="form.title" label="书名" maxlength="128" placeholder="扫码识别或按书背填写" />
        <van-field v-model="form.author" label="作者" placeholder="选填" />
        <van-field v-model="form.publisher" label="出版社" placeholder="选填" />
        <van-field v-model="form.bookSubtitle" label="副标题" maxlength="128" placeholder="选填，例如「六年级上册」" />
        <van-field v-model="form.bookEdition" label="版次" maxlength="32" placeholder="选填，例如「第 3 版」" />
        <van-field v-model="form.bookPubDate" label="出版日期" maxlength="32" placeholder="选填，例如「2021-06」" />
        <van-field v-model="form.bookIsbn10" label="ISBN-10" maxlength="10" placeholder="选填，10 位，末位可为 X" />
        <van-field
          v-if="categoryFallback"
          v-model="form.bookCategory"
          label="分类"
          maxlength="32"
          placeholder="选填，例如「小学数学」"
        />
        <van-field
          v-else
          :model-value="form.bookCategory"
          label="分类"
          readonly
          is-link
          placeholder="选填，请选择图书类别"
          @click="openCategoryPicker"
        />
        <van-field
          v-model="form.bookGist"
          label="内容简介"
          type="textarea"
          rows="2"
          autosize
          maxlength="1000"
          show-word-limit
          placeholder="选填，可粘贴图书库的内容简介，再按实物删改"
        />
        <van-field
          v-model="form.originalPrice"
          type="number"
          label="教材原价"
          placeholder="按封底定价填写"
          input-align="right"
        >
          <template #button><span class="unit">元</span></template>
        </van-field>
        <van-cell
          title="关联教材库"
          :value="book && book.id ? book.title : '未关联（按手填书名发布）'"
          is-link
          @click="openBookPopup"
        />
        <van-cell title="课程（可选）" :value="course ? course.name : '不指定课程'" is-link @click="openCoursePopup" />
      </van-cell-group>

      <p v-if="book && Number(book.price) > 0" class="field-note">
        图书库标注定价 {{ money(book.price) }}，可能与你手上版本不一致（套装价 / 错价），请以封底为准填写教材原价
      </p>

      <div v-if="pi" class="price-hint">
        <span>参考定价</span>
        <strong v-if="pi && pi.suggest" class="price">{{ money(pi.suggest) }}</strong>
        <span v-else class="muted">暂无可参考成交价</span>
        <span v-if="pi && pi.basis" class="muted">· {{ priceBasisText(pi.basis) }}</span>
      </div>

      <van-cell-group inset class="form-group">
        <van-field
          v-model="form.price"
          type="number"
          label="售价"
          placeholder="0.00"
          input-align="right"
        >
          <template #button><span class="unit">元</span></template>
        </van-field>
        <van-cell title="品相" :value="form.condition ? conditionText(form.condition) : '请选择'" is-link @click="conditionPopup = true" />
        <van-cell title="成套出售" :label="form.isSet ? '整套按一件商品出售，不拆卖单册' : '单册出售'">
          <template #right-icon>
            <van-switch v-model="form.isSet" size="20" @update:model-value="onSetChange" />
          </template>
        </van-cell>
        <van-field v-if="form.isSet" label="册数" input-align="right">
          <template #input>
            <van-stepper v-model="form.volumeCount" :min="2" :max="50" integer />
          </template>
        </van-field>
        <p v-if="form.isSet" class="muted small set-tip">
          缺册的套书也可以正常上架，请在成色描述里写清「原本几册、缺哪一册」。
        </p>
        <van-field
          v-model="form.description"
          label="成色描述"
          type="textarea"
          rows="3"
          autosize
          maxlength="200"
          show-word-limit
          placeholder="例如：只写了前三章笔记，无缺页，书角轻微磨损"
        />
        <van-cell
          title="取书地点"
          required
          :value="form.pickupPlace || '请选择'"
          is-link
          @click="openPickupPicker"
        />
        <van-field label="取书时间" required>
          <template #input>
            <input v-model="form.pickupTime" type="datetime-local" class="native-input" :min="minPickupTime" />
          </template>
        </van-field>
        <p class="muted small pickup-tip">
          <template v-if="!myPoints.length">
            取书地点从「我的取书点」里选：现在直接 <a class="link" @click.prevent="openAddPoint">新增取书地点</a> 就行，不用离开本页。
          </template>
          <template v-else>
            买家常按这两项安排见面，请选能真正到场的地点与时间；时间需晚于当前时刻（最多可约 60 天内）。
          </template>
        </p>
      </van-cell-group>

      <!-- 教材照片：至少 1 张，7 张只是建议 -->
      <section class="card photo-card">
        <div class="between">
          <strong>教材照片</strong>
          <span class="muted small" :class="{ warn: !photoCount }">{{ photoCount }} 张 · 至少 1 张</span>
        </div>
        <p class="muted photo-tip">
          <template v-if="form.isSet">
            第一张作封面，可一直加、数量不限。建议拍{{ form.volumeCount }} 册书脊并排的整套合影，再补封面、封底、版权页与内页，尽量体现是成套出售；至少 1 张即可发布。
          </template>
          <template v-else>
            第一张作封面，可一直加、数量不限。建议拍封面、封底、版权页与几页内页（书名页、目录、笔记较多处、磨损处），照片越全越容易成交；至少 1 张即可发布。
          </template>
        </p>
        <div class="photo-grid">
          <div v-for="(url, idx) in photos" :key="`${url}-${idx}`" class="photo-cell">
            <img :src="mediaUrl(url)" alt="" @error="photos.splice(idx, 1)" />
            <span v-if="idx === 0" class="cover-tag">封面</span>
            <button type="button" class="photo-del" @click="photos.splice(idx, 1)">
              <van-icon name="cross" size="12" />
            </button>
          </div>
          <button type="button" class="photo-add" :disabled="uploadingPhotos" @click="pickPhotos">
            <van-icon :name="uploadingPhotos ? 'replay' : 'plus'" size="18" />
            <span>{{ uploadingPhotos ? '上传中…' : '上传图片' }}</span>
          </button>
        </div>
        <input ref="photoInput" type="file" accept="image/*" multiple class="sr-file" @change="onPhotosPicked" />
      </section>

      <!-- 展示视频（可选） -->
      <section class="card photo-card">
        <div class="between">
          <strong>展示视频</strong>
          <span class="muted small">可选 · 30 秒内</span>
        </div>
        <p class="muted photo-tip">视频不是必传项，需要时再上传（30 秒内），展示内页与品相更有说服力。</p>
        <div class="video-slot">
          <DemoUploader v-model="videoUrl" label="上传视频" kind="video" file-key="video" />
        </div>
        <div v-if="editing && originalVideo && !videoUrl" class="keep-video">
          <span>原视频已保留，保存后仍会展示</span>
          <button type="button" class="link-btn" @click="removeOriginalVideo">移除原视频</button>
        </div>
      </section>

      <div class="submit-wrap">
        <van-button
          block
          round
          type="primary"
          :loading="submitting"
          :loading-text="editing ? '保存中' : '发布中'"
          @click="submit"
        >
          {{ editing ? '保存修改' : '保存为未上架' }}
        </van-button>
        <p v-if="editing" class="muted agree">保存后状态不变：未上架的仍是未上架，去「我的发布」上架才对买家可见。</p>
        <p v-else class="muted agree">
          保存后默认「未上架」，你可以在「我的发布」里核对价格与照片，再点「上架」让同学看到。
        </p>
      </div>
    </div>

    <van-popup v-model:show="bookPopup" position="bottom" round :style="{ height: '76%' }">
      <div class="picker-panel">
        <div class="picker-head between">
          <strong>选择教材</strong>
          <van-icon name="cross" size="18" @click="bookPopup = false" />
        </div>
        <van-search
          v-model="bookKeyword"
          shape="round"
          background="transparent"
          placeholder="输入书名、作者或出版社"
          @update:model-value="onBookKeyword"
          @search="searchBooks"
        />
        <div class="picker-body">
          <div v-if="bookLoading" class="picker-loading"><van-loading size="22">搜索中</van-loading></div>
          <EmptyState v-else-if="!books.length" text="没有搜到教材，换个关键词试试" icon="📚" />
          <button
            v-for="b in books"
            :key="b.id"
            class="pick-row"
            type="button"
            @click="chooseBook(b)"
          >
            <div class="pick-main">
              <strong class="clamp-2">{{ b.title }}</strong>
              <p class="muted clamp-1">{{ [b.author, b.publisher, b.edition].filter(Boolean).join(' · ') }}</p>
            </div>
            <span v-if="b.price" class="price">{{ money(b.price) }}</span>
          </button>
        </div>
      </div>
    </van-popup>

    <van-popup v-model:show="coursePopup" position="bottom" round :style="{ height: '70%' }">
      <div class="picker-panel">
        <div class="picker-head between">
          <strong>选择课程</strong>
          <van-icon name="cross" size="18" @click="coursePopup = false" />
        </div>
        <van-search
          v-model="courseKeyword"
          shape="round"
          background="transparent"
          placeholder="输入课程名或课程代码"
          @update:model-value="onCourseKeyword"
          @search="searchCourses"
        />
        <div class="picker-body">
          <button class="pick-row" type="button" @click="chooseCourse(null)">
            <div class="pick-main">
              <strong>不指定课程</strong>
              <p class="muted">教材不对应具体课程时选择此项</p>
            </div>
          </button>
          <div v-if="courseLoading" class="picker-loading"><van-loading size="22">搜索中</van-loading></div>
          <EmptyState v-else-if="!courses.length" text="没有搜到课程" icon="🎓" />
          <button
            v-for="c in courses"
            :key="c.id"
            class="pick-row"
            type="button"
            @click="chooseCourse(c)"
          >
            <div class="pick-main">
              <strong>{{ c.name }}</strong>
              <p class="muted clamp-1">{{ [c.code, c.college, c.teacher].filter(Boolean).join(' · ') }}</p>
            </div>
          </button>
        </div>
      </div>
    </van-popup>

    <van-popup v-model:show="conditionPopup" position="bottom" round>
      <van-picker
        title="选择品相"
        :columns="CONDITION_OPTIONS.map((c) => ({ text: c.text, value: c.value }))"
        @confirm="onConditionConfirm"
        @cancel="conditionPopup = false"
      />
    </van-popup>

    <van-popup v-model:show="categoryPopup" position="bottom" round>
      <van-picker
        title="选择图书类别"
        :columns="categoryColumns"
        @confirm="onCategoryConfirm"
        @cancel="categoryPopup = false"
      />
    </van-popup>

    <van-popup v-model:show="pickupPopup" position="bottom" round>
      <van-picker
        title="选择取书地点"
        :columns="pickupColumns"
        @confirm="onPickupConfirm"
        @cancel="pickupPopup = false"
      />
      <div class="pickup-add-row">
        <a class="link" @click.prevent="openAddPoint">＋ 新增取书地点</a>
      </div>
    </van-popup>

    <!-- 新增取书点：不跳页，避免把已填的书名/价格/照片清空 -->
    <van-popup v-model:show="pointPopup" position="bottom" round>
      <div class="point-sheet">
        <h3>新增取书地点</h3>
        <p class="muted small">地址会出现在商品详情的「取书地点」，也会同步到「我的 → 自提点」。</p>
        <van-field v-model="newPoint.name" label="名称" maxlength="64" placeholder="例如：图书馆东门 / 宿舍 3 栋" />
        <van-field
          v-model="newPoint.address"
          label="地址"
          maxlength="128"
          placeholder="例如：桂林航天工业学院图书馆东门"
        />
        <div class="point-actions">
          <van-button block round plain @click="pointPopup = false">取消</van-button>
          <van-button block round type="primary" :loading="pointSaving" @click="savePoint">保存并使用</van-button>
        </div>
      </div>
    </van-popup>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { showToast } from 'vant'
import { catalogApi, fileApi, isbnApi, listingApi, pickupApi } from '@/api'
import { CONDITION_OPTIONS, conditionText, mediaUrl, money } from '@/utils/format'
import { useUserStore } from '@/store/user'
import DemoUploader from '@/components/DemoUploader.vue'
import EmptyState from '@/components/EmptyState.vue'
import IsbnScanner from '@/components/IsbnScanner.vue'

const router = useRouter()
const route = useRoute()
const store = useUserStore()

/** 带 ?id= 就是编辑已有商品：教材固定，只改价格/品相/描述/照片等 */
const editingId = computed(() => {
  const raw = Array.isArray(route.query.id) ? route.query.id[0] : route.query.id
  const n = Number(raw)
  return Number.isFinite(n) && n > 0 ? n : null
})
const editing = computed(() => Boolean(editingId.value))
const editingStatus = ref('')
const editingStatusText = computed(() => (editingStatus.value === 'ON_SALE' ? '（在售）' : '（未上架）'))

function goBack() {
  if (window.history.length > 1) router.back()
  else router.replace('/my/listings')
}

const book = ref(null)
const course = ref(null)
const pi = ref(null)

const isbn = ref('')
const isbnLoading = ref(false)
const scanLoading = ref(false)
const scanInput = ref(null)
const showScanner = ref(false)
/** 是否具备页内调摄像头的能力（HTTPS/localhost 才有 mediaDevices） */
const cameraOk = Boolean(window.isSecureContext && navigator.mediaDevices?.getUserMedia)

/** 页内扫码命中：填 ISBN + 带出书籍信息 */
function onScanned(res) {
  showScanner.value = false
  isbn.value = res.isbn || ''
  applyBook(res)
}

/** 页内扫码失败 / 没有摄像头权限时，退回系统相机拍照 */
function pickPhoto() {
  showScanner.value = false
  scanInput.value?.click()
}

const form = reactive({
  title: '',
  author: '',
  publisher: '',
  originalPrice: '',
  bookSubtitle: '',
  bookEdition: '',
  bookPubDate: '',
  bookIsbn10: '',
  bookCategory: '',
  bookGist: '',
  price: '',
  condition: '',
  description: '',
  pickupPlace: '',
  pickupTime: '',
  dorm: '',
  isSet: false,
  volumeCount: 3
})

/** 图书类别下拉：数据来自平台基础数据；接口不可用时降级为原文本输入 */
const categories = ref([])
const categoryPopup = ref(false)
const categoryFallback = ref(false)
const categoryColumns = computed(() => {
  const opts = [{ text: '不选（选填）', value: '' }]
  const names = []
  for (const c of categories.value) {
    const name = String(c?.name ?? '').trim()
    if (!name || names.includes(name)) continue
    names.push(name)
    opts.push({ text: name, value: name })
  }
  // 编辑时原值不在类别列表里也要显示出来，避免一打开选择器就丢数据
  const cur = String(form.bookCategory ?? '').trim()
  if (cur && !names.includes(cur)) opts.unshift({ text: `${cur}（当前）`, value: cur })
  return opts
})

async function loadCategories() {
  try {
    const res = await catalogApi.categories()
    const rows = Array.isArray(res) ? res : res?.records || []
    categories.value = rows
      .filter((c) => c && c.name)
      .sort((a, b) => (Number(a.sort) || 0) - (Number(b.sort) || 0) || (Number(a.id) || 0) - (Number(b.id) || 0))
    categoryFallback.value = false
  } catch {
    // 接口失败降级为文本输入，不能因为基础数据不可用卡住发布
    categories.value = []
    categoryFallback.value = true
    categoryPopup.value = false
  }
}

function openCategoryPicker() {
  if (!categories.value.length) loadCategories()
  if (categoryFallback.value) return
  categoryPopup.value = true
}

function onCategoryConfirm({ selectedOptions }) {
  const opt = selectedOptions?.[0]
  form.bookCategory = String(opt?.value ?? '')
  categoryPopup.value = false
}

/** 打开成套出售时给个常用默认值（上中下三册），关掉时册数回归 1 册。 */
function onSetChange(on) {
  if (on && (!form.volumeCount || form.volumeCount < 2)) form.volumeCount = 3
  if (!on) form.volumeCount = 1
}

/** datetime-local 的最小可选值：当前时刻（精确到分钟），避免选到过去。 */
const minPickupTime = computed(() => {
  const d = new Date(Date.now() + 5 * 60 * 1000)
  const pad = (n) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`
})

/** 「我的取书点」：发布时从这里选，不再手填地址。 */
const myPoints = ref([])
const pickupPopup = ref(false)
/** 新增取书点弹层：在发布页内直接加，不跳走（跳走会丢掉已填的表单） */
const pointPopup = ref(false)
const pointSaving = ref(false)
const newPoint = reactive({ name: '', address: '' })
const pickupColumns = computed(() => {
  const opts = myPoints.value.map((p) => ({ text: `${p.name} · ${p.address}`, value: p.address }))
  const cur = (form.pickupPlace || '').trim()
  // 编辑老商品时它的取书地点可能不是自己的取书点，保留「当前」选项避免被清空
  if (cur && !opts.some((o) => o.value === cur)) {
    opts.unshift({ text: `当前：${cur}`, value: cur })
  }
  return opts
})

function openPickupPicker() {
  if (!myPoints.value.length) {
    openAddPoint()
    return
  }
  pickupPopup.value = true
}

function openAddPoint() {
  pointPopup.value = true
}

async function savePoint() {
  if (pointSaving.value) return
  const address = newPoint.address.trim()
  if (!address) return showToast('请填写取书地址')
  pointSaving.value = true
  try {
    const created = await pickupApi.addMyPoint({ name: newPoint.name.trim(), address })
    await loadMyPoints()
    const place = created?.address || address
    form.pickupPlace = place
    // 有多个点的话顺手选中新地址，用户不用再开一次下拉
    pointPopup.value = false
    pickupPopup.value = false
    newPoint.name = ''
    newPoint.address = ''
    showToast('取书地点已添加并选中')
  } catch {
    // 请求层已统一提示
  } finally {
    pointSaving.value = false
  }
}

function onPickupConfirm({ selectedOptions }) {
  form.pickupPlace = selectedOptions?.[0]?.value || ''
  pickupPopup.value = false
}

async function loadMyPoints() {
  if (!store.isLogin) return
  try {
    const res = await pickupApi.myPoints()
    myPoints.value = Array.isArray(res) ? res : []
  } catch {
    myPoints.value = []
  }
}

/** 发布底线：至少 1 张；7 张只是建议（与商户批量上架一致：缩略图 + 一个「+」上传框，数量不限） */
const REQUIRED_PHOTOS = 1
/** 已上传的图片地址（顺序即图廊顺序，第一张作封面） */
const photos = ref([])
const photoInput = ref(null)
const uploadingPhotos = ref(false)
const photoCount = computed(() => photos.value.length)

function pickPhotos() {
  photoInput.value?.click()
}

/** 多选上传：一次选了 N 张就按顺序追加，第一张自动成为封面 */
async function onPhotosPicked(e) {
  const files = Array.from(e.target.files || [])
  e.target.value = ''
  if (!files.length) return
  uploadingPhotos.value = true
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
        photos.value.push(url)
        added += 1
      }
    }
    if (skipped) showToast(`有 ${skipped} 张图片超过 10MB 已跳过，请压缩后再传`)
    if (added) showToast(`已上传 ${added} 张图片`)
  } catch {
    // 请求层已经提示
  } finally {
    uploadingPhotos.value = false
  }
}
const videoUrl = ref('')
/** 编辑时记录原本的视频地址：即使上传组件被清空/未回填，保存也不会把已有视频弄丢 */
const originalVideo = ref('')
const submitting = ref(false)
/** 识别到库外新书时正在把它写进教材库（拿到 textbookId 才允许发布） */
const importing = ref(false)

const bookPopup = ref(false)
const bookKeyword = ref('')
const books = ref([])
const bookLoading = ref(false)
let bookTimer = null

const coursePopup = ref(false)
const courseKeyword = ref('')
const courses = ref([])
const courseLoading = ref(false)
let courseTimer = null

const conditionPopup = ref(false)

const recordsOf = (res) => (Array.isArray(res) ? res : res?.records || [])

function priceBasisText(basis) {
  return basis === 'MARKET' ? '基于近期成交' : '基于教材定价'
}

function onConditionConfirm({ selectedOptions }) {
  form.condition = selectedOptions?.[0]?.value || ''
  conditionPopup.value = false
}

async function lookupIsbn() {
  if (isbnLoading.value) return
  const clean = isbn.value.replace(/[^0-9Xx]/g, '')
  if (!(clean.length === 10 || clean.length === 13)) {
    return showToast('ISBN 应为 10 位或 13 位')
  }
  isbnLoading.value = true
  try {
    // 手动查询先问第三方图书库（remote=true），这样能确认「库里到底有没有这本书」；
    // 第三方没收录时不再弹教材选择框，改为让用户按书背信息手填（书名/作者/原价都可改）。
    const res = await isbnApi.lookup(clean, { remote: true })
    if (!res?.found) {
      showToast(res?.source === 'invalid' ? (res?.message || 'ISBN 格式不正确') : '图书库没有收录这本，请按书背信息填写书名与原价')
      if (res?.source !== 'invalid') manualMode()
      return
    }
    applyBook(res)

  } catch {
    // 请求层已经提示
  } finally {
    isbnLoading.value = false
  }
}

/** 识别不到（第三方库未收录 / 没调通）时进入手填模式：清掉旧教材关联，但保留已填 ISBN */
function manualMode() {
  book.value = null
  pi.value = null
  form.title = ''
  form.author = ''
  form.publisher = ''
  form.originalPrice = ''
}

/** 把 /v1/isbn/{isbn} 或 /v1/isbn/scan 的返回灌进表单，供手输与扫码共用 */
function applyBook(res) {
  if (!res?.found) {
    showToast(res?.source === 'invalid' ? (res?.message || 'ISBN 格式不正确') : '图书库没有收录这本，请按书背信息填写书名与原价')
    if (res?.source !== 'invalid') manualMode()
    return
  }
  // 兼容 { found, textbook } 与扁平字段两种返回
  const t = res.textbook || res
  const id = res.textbookId ?? t.id
  book.value = {
    id,
    title: res.title ?? t.title,
    author: res.author ?? t.author,
    publisher: res.publisher ?? t.publisher,
    edition: res.edition ?? t.edition,
    price: res.price ?? t.price
  }
  // 识别结果一律灌进可编辑字段：第三方库的书名/定价偶尔不准，用户能直接改
  form.title = book.value.title || ''
  form.author = book.value.author || ''
  form.publisher = book.value.publisher || ''
  // 图书库能给的补充信息一并带出（全部选填，卖家可改）
  form.bookSubtitle = res.subtitle ?? t.subtitle ?? ''
  form.bookEdition = res.edition ?? t.edition ?? ''
  form.bookPubDate = res.pubDate ?? t.pubDate ?? ''
  form.bookIsbn10 = res.isbn10 ?? t.isbn10 ?? ''
  form.bookCategory = res.category ?? t.category ?? ''
  form.bookGist = res.gist ?? t.gist ?? ''
  // 定价不再自动带入：第三方库常把套装价/错价当单册定价（如小学教材全解工具版返回 327.60），
  // 由卖家按封底填写，图书库价格只在下方作为提示展示
  form.originalPrice = ''
  if (res.coverUrl) form.coverUrl = res.coverUrl
  showToast(`已识别：${book.value.title || '教材'}`)
  if (id) {
    loadPriceIndex(id)
  } else {
    // 库外新书：第三方图书库有元数据但没有 textbookId，直接发布会报「教材不存在」
    ensureTextbook()
  }
}

/** 识别到教材库没有的书时按 ISBN 落库，拿到 textbookId 才能发布（后端幂等） */
async function ensureTextbook() {
  const code = isbn.value.replace(/[^0-9Xx]/g, '')
  if (!(code.length === 10 || code.length === 13)) return
  importing.value = true
  try {
    const res = await catalogApi.textbookFromIsbn(code)
    if (res?.textbookId) {
      book.value.id = res.textbookId
      loadPriceIndex(res.textbookId)
      showToast(res.created ? '已加入教材库，可直接发布' : '教材库已收录，可直接发布')
    }
  } catch {
    // 请求层已提示；此时只能手动从教材库挑一本
  } finally {
    importing.value = false
  }
}

/** 拍照/选图识别书背条码（原生 label → input，无需 JS 触发） */
async function onScanFile(event) {
  const file = event.target.files?.[0]
  event.target.value = ''
  if (!file || scanLoading.value) return
  if (file.size > 8 * 1024 * 1024) return showToast('图片不能超过 8MB')
  scanLoading.value = true
  try {
    const res = await isbnApi.scan(file)
    isbn.value = res.isbn || ''
    applyBook(res)
  } catch {
    // 请求层已提示
  } finally {
    scanLoading.value = false
  }
}

function openBookPopup() {
  bookPopup.value = true
  if (!books.value.length) searchBooks()
}

async function searchBooks() {
  bookLoading.value = true
  try {
    const res = await catalogApi.textbooks({ keyword: bookKeyword.value.trim() || undefined, page: 1, size: 20 })
    books.value = recordsOf(res)
  } catch {
    books.value = []
  } finally {
    bookLoading.value = false
  }
}

function onBookKeyword(value) {
  bookKeyword.value = value
  clearTimeout(bookTimer)
  bookTimer = setTimeout(searchBooks, 350)
}

async function chooseBook(b) {
  book.value = b
  bookPopup.value = false
  pi.value = null
  form.title = b.title || ''
  form.author = b.author || ''
  form.publisher = b.publisher || ''
  // 同 applyBook：图书库定价只作提示，不预填，避免把套装价/错价带成商品原价
  form.originalPrice = ''
  loadPriceIndex(b.id)
}

async function loadPriceIndex(bookId) {
  try {
    pi.value = await catalogApi.priceIndex(bookId)
    if (pi.value?.suggest && !form.price) form.price = String(pi.value.suggest)
  } catch {
    pi.value = null
  }
}

function openCoursePopup() {
  coursePopup.value = true
  if (!courses.value.length) searchCourses()
}

async function searchCourses() {
  courseLoading.value = true
  try {
    const res = await catalogApi.courses({ keyword: courseKeyword.value.trim() || undefined, page: 1, size: 20 })
    courses.value = recordsOf(res)
  } catch {
    courses.value = []
  } finally {
    courseLoading.value = false
  }
}

function onCourseKeyword(value) {
  courseKeyword.value = value
  clearTimeout(courseTimer)
  courseTimer = setTimeout(searchCourses, 350)
}

function chooseCourse(c) {
  course.value = c
  coursePopup.value = false
}

/** 编辑模式：把已有商品回填进表单（教材固定，照片按顺序落回 7 个格子） */
async function loadForEdit() {
  if (!store.isLogin) {
    router.replace(`/login?redirect=${encodeURIComponent(`/publish?id=${editingId.value}`)}`)
    return
  }
  try {
    const d = await listingApi.detail(editingId.value)
    const one = d?.listing || d
    const ownerId = Number(d?.seller?.id ?? one?.sellerId)
    if (ownerId !== Number(store.userId)) {
      showToast('只能编辑自己发布的商品')
      router.replace(`/listing/${editingId.value}`)
      return
    }
    if (!['ON_SALE', 'OFFLINE'].includes(one.status)) {
      showToast('交易中或已售出的商品不可编辑')
      router.replace(`/listing/${editingId.value}`)
      return
    }
    editingStatus.value = one.status
    book.value = {
      id: one.textbookId,
      title: d.textbook?.title || one.title,
      author: d.textbook?.author,
      publisher: d.textbook?.publisher,
      edition: d.textbook?.edition,
      price: d.textbook?.price ?? one.originalPrice
    }
    form.title = one.title || book.value.title || ''
    form.author = d.textbook?.author || ''
    form.publisher = d.textbook?.publisher || ''
    form.bookSubtitle = one.bookSubtitle || d.textbook?.subtitle || ''
    form.bookEdition = one.bookEdition || d.textbook?.edition || ''
    form.bookPubDate = one.bookPubDate || ''
    form.bookIsbn10 = one.bookIsbn10 || d.textbook?.isbn10 || ''
    form.bookCategory = one.bookCategory || d.textbook?.category || ''
    form.bookGist = one.bookGist || ''
    form.originalPrice = one.originalPrice == null ? '' : String(one.originalPrice)
    course.value = d.course ? { id: d.course.id, name: d.course.name } : null
    form.price = one.price == null ? '' : String(one.price)
    form.condition = one.conditionLevel || one.condition || ''
    form.description = one.description || ''
    form.pickupPlace = one.pickupPlace || ''
    form.pickupTime = one.pickupTime ? String(one.pickupTime).slice(0, 16) : ''
    form.dorm = one.dorm || ''
    form.isSet = Boolean(one.isSet)
    form.volumeCount = Number(one.volumeCount || 1)
    videoUrl.value = one.videoUrl || ''
    originalVideo.value = one.videoUrl || ''
    const urls = (d.images || []).map((i) => i.url).filter(Boolean)
    photos.value = urls
    loadPriceIndex(one.textbookId)
  } catch {
    // 请求层已提示
    router.replace('/my/listings')
  }
}

/** 明确移除原视频（否则「清除」只清掉本次新选的视频，保存时仍会保留原视频） */
function removeOriginalVideo() {
  originalVideo.value = ''
  videoUrl.value = ''
  showToast('已移除原视频，保存后生效')
}

async function submit() {
  if (submitting.value) return
  if (importing.value) return showToast('正在把这个 ISBN 加入教材库，请稍候再发布')
  if (!form.title.trim()) return showToast('请填写书名')
  const price = Number(form.price)
  if (!(price > 0)) return showToast('请填写大于 0 的售价')
  if (!form.condition) return showToast('请选择教材品相')
  if (form.isSet && !(Number(form.volumeCount) >= 2 && Number(form.volumeCount) <= 50)) {
    return showToast('成套书请填写册数（2-50 册）')
  }
  if (photoCount.value < REQUIRED_PHOTOS) {
    return showToast('请至少上传 1 张教材照片（建议 7 张：封面、封底、版权页 + 内页）')
  }
  if (!form.pickupPlace.trim()) return showToast('请选择取书地点（先在「自提点」里添加自己的取书点）')
  if (!form.pickupTime) return showToast('请选择取书时间')
  if (new Date(form.pickupTime).getTime() < Date.now() - 5 * 60 * 1000) {
    return showToast('取书时间不能早于当前时间')
  }

  const urls = photos.value.slice()

  submitting.value = true
  try {
    let textbookId = book.value?.id
    if (!textbookId) {
      // 第三方图书库没收录 / 用户没关联教材库：先按手填的书背信息落成教材条目（按 ISBN 幂等），
      // 拿到 textbookId 才能进商品表；没填 ISBN 时后端会用 M 开头的占位号。
      const clean = isbn.value.replace(/[^0-9Xx]/g, '')
      const created = await catalogApi.manualBook({
        isbn: clean.length === 10 || clean.length === 13 ? clean : '',
        title: form.title.trim(),
        author: form.author.trim(),
        publisher: form.publisher.trim(),
        price: form.originalPrice === '' ? '' : String(form.originalPrice)
      })
      textbookId = created?.textbookId
      if (!textbookId) {
        showToast('书名保存失败，请稍后重试，或从教材库里选一本')
        return
      }
      book.value = { ...(book.value || {}), id: textbookId, title: form.title.trim() }
    }
    const payload = {
      textbookId,
      courseId: course.value?.id || null,
      price,
      condition: form.condition,
      description: form.description.trim(),
      dorm: form.dorm.trim(),
      pickupPlace: form.pickupPlace.trim(),
      pickupTime: form.pickupTime.length === 16 ? `${form.pickupTime}:00` : form.pickupTime,
      images: urls,
      videoUrl: videoUrl.value || originalVideo.value,
      isSet: Boolean(form.isSet),
      volumeCount: form.isSet ? Number(form.volumeCount) : 1,
      title: form.title.trim(),
      originalPrice: form.originalPrice === '' ? null : Number(form.originalPrice),
      bookSubtitle: form.bookSubtitle.trim(),
      bookEdition: form.bookEdition.trim(),
      bookPubDate: form.bookPubDate.trim(),
      bookIsbn10: form.bookIsbn10.trim(),
      bookCategory: form.bookCategory.trim(),
      bookGist: form.bookGist.trim()
    }
    if (editing.value) {
      await listingApi.update(editingId.value, payload)
      showToast('已保存修改')
      router.replace(`/listing/${editingId.value}`)
      return
    }
    const res = await listingApi.publish(payload)
    if (res?.id) {
      showToast({ message: '已保存为未上架，可在「我的发布」里点「上架」', duration: 2600 })
      router.replace('/my/listings?status=OFFLINE')
    } else {
      showToast('已保存，请到「我的发布」核对')
      router.replace('/my/listings')
    }
  } catch {
    // 请求层已经提示，保留表单内容方便重试
  } finally {
    submitting.value = false
  }
}

onMounted(() => {
  loadMyPoints()
  loadCategories()
  if (editingId.value) loadForEdit()
  else searchBooks()
})
</script>

<style scoped>
.publish-page {
  background: var(--bg);
}
.edit-banner {
  display: flex;
  gap: 10px;
  align-items: flex-start;
  margin: 12px 0 0;
  padding: 12px 14px;
  border-radius: var(--radius);
  background: linear-gradient(135deg, var(--brand), var(--brand-2));
  color: #fff;
  box-shadow: var(--shadow);
}
.edit-banner .van-icon {
  font-size: 18px;
  margin-top: 2px;
}
.edit-banner strong {
  display: block;
  font-size: 14px;
  margin-bottom: 2px;
}
.edit-banner p {
  margin: 0;
  font-size: 12px;
  line-height: 1.5;
  opacity: 0.9;
}
.intro {
  padding: 16px 4px 12px;
}
.intro h1 {
  position: relative;
  margin: 0 0 8px;
  font-size: 25px;
  line-height: 1.34;
  font-weight: 800;
  letter-spacing: -0.3px;
  color: var(--ink);
}
.intro h1 em {
  font-style: normal;
  background: linear-gradient(120deg, var(--brand), var(--brand-2));
  -webkit-background-clip: text;
  background-clip: text;
  color: transparent;
}
.intro p {
  margin: 0;
  color: var(--muted);
  font-size: 13px;
}
.small {
  font-size: 11px;
}
.isbn-card {
  position: relative;
  overflow: hidden;
  margin-bottom: 12px;
  background:
    radial-gradient(120% 100% at 100% 0%, var(--brand-weak) 0%, rgba(255, 255, 255, 0) 62%),
    #fff;
}
.isbn-card::after {
  content: "";
  position: absolute;
  right: -34px;
  top: -40px;
  width: 120px;
  height: 120px;
  border-radius: 50%;
  border: 1px solid rgba(31, 106, 77, 0.12);
  /* 装饰圆环压在 ISBN 行右上角，不设这个会吃掉「扫码」按钮的点击 */
  pointer-events: none;
}
.isbn-card strong {
  font-size: 14px;
}
.isbn-row {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 10px;
}
.isbn-input {
  flex: 1;
  background: #fff;
  border: 1px solid var(--line);
  border-radius: 12px;
  padding: 7px 12px;
  font-variant-numeric: tabular-nums;
}
.isbn-input :deep(input) {
  font-size: 14px;
  letter-spacing: 0.4px;
}
/* 「扫码」：label 原生包住 file input，输入框透明铺满按钮，
   手机浏览器点上去就是系统的"拍照/相册"选择器，不经过任何 JS。 */
.scan-btn {
  position: relative;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 62px;
  height: 32px;
  padding: 0 14px;
  border-radius: 999px;
  border: 1px solid rgba(31, 106, 77, 0.45);
  background: #fff;
  color: var(--brand);
  font-size: 12px;
  font-weight: 600;
  overflow: hidden;
  cursor: pointer;
  -webkit-tap-highlight-color: transparent;
}
.scan-btn.busy {
  opacity: 0.6;
  pointer-events: none;
}
.scan-input {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  opacity: 0;
  cursor: pointer;
}

.isbn-tip {
  margin: 8px 0 0;
  line-height: 1.5;
}
.native-input {
  width: 100%;
  border: none;
  outline: none;
  background: transparent;
  font-size: 15px;
  color: #1f2d27;
}

.pickup-tip {
  margin: 0;
  padding: 10px 16px 12px;
  line-height: 1.5;
}
.pickup-add-row {
  padding: 4px 16px 18px;
  text-align: center;
  font-size: 14px;
}
.point-sheet {
  padding: 18px 16px 24px;
}
.point-sheet h3 {
  margin: 0 0 6px;
  font-size: 17px;
  color: #1f2d27;
}
.point-sheet p {
  margin: 0 0 12px;
  line-height: 1.5;
}
.point-actions {
  display: grid;
  grid-template-columns: 1fr 1.4fr;
  gap: 10px;
  margin-top: 16px;
}
.link {
  color: var(--brand);
  text-decoration: underline;
}
.set-tip {
  margin: 0;
  padding: 2px 16px 12px;
  line-height: 1.5;
  color: var(--brand);
}
.form-group {
  margin: 12px 0 0;
  overflow: hidden;
  box-shadow: var(--shadow);
}
.form-group :deep(.van-cell) {
  padding-top: 13px;
  padding-bottom: 13px;
}
.form-group :deep(.van-cell__title) {
  font-weight: 600;
  color: var(--ink);
}
.form-group :deep(.van-field__control) {
  color: var(--ink);
}
.form-group :deep(.van-field__label) {
  font-weight: 600;
  color: var(--ink);
}
.form-group :deep(input[type="number"]) {
  font-size: 20px;
  font-weight: 800;
  font-variant-numeric: tabular-nums;
  color: var(--brand);
}
.form-group :deep(.van-cell__value) {
  color: var(--ink-2);
}
.unit {
  color: var(--muted);
  margin-left: 4px;
}
.field-note {
  display: block;
  font-size: 12px;
  line-height: 1.5;
  color: var(--muted);
  padding: 6px 20px 0;
}
.price-hint {
  display: flex;
  align-items: baseline;
  flex-wrap: wrap;
  gap: 6px;
  margin: 12px 0 0;
  padding: 10px 14px;
  border-radius: 14px;
  background: var(--brand-weak);
  font-size: 12px;
  color: var(--brand);
}
.price-hint strong {
  font-size: 16px;
  color: var(--brand);
}
.price-hint strong { font-size: 16px; color: var(--brand); }

.photo-card {
  margin-top: 12px;
  box-shadow: var(--shadow);
}
.photo-card strong {
  font-size: 14px;
}
.photo-tip {
  margin: 6px 0 10px;
  line-height: 1.5;
}
.photo-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 8px;
  margin-top: 10px;
}
.photo-cell,
.photo-add {
  position: relative;
  aspect-ratio: 1 / 1;
  border-radius: 10px;
  overflow: hidden;
}
.photo-cell {
  border: 1px solid var(--line);
  background: var(--bg);
}
.photo-cell img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}
.photo-add {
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
.photo-add:disabled {
  opacity: 0.6;
}
.photo-del {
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
.warn {
  color: var(--accent);
  font-weight: 600;
}
.submit-wrap {
  padding: 18px 2px calc(10px + env(safe-area-inset-bottom));
}
.submit-wrap :deep(.van-button) {
  height: 46px;
}
.agree {
  margin: 10px 8px 0;
  text-align: center;
  font-size: 11px;
  line-height: 1.6;
}
.picker-panel {
  display: flex;
  flex-direction: column;
  height: 100%;
}
.picker-head {
  padding: 16px 16px 4px;
  font-size: 16px;
}
.picker-body {
  flex: 1;
  overflow-y: auto;
  padding: 0 12px 20px;
}
.picker-loading {
  padding: 30px 0;
  display: grid;
  place-items: center;
}
.pick-row {
  width: 100%;
  display: flex;
  align-items: center;
  gap: 10px;
  text-align: left;
  border: 0;
  border-bottom: 1px solid var(--line);
  background: none;
  padding: 12px 6px;
  cursor: pointer;
}
.pick-row:active {
  background: var(--bg);
}
.pick-main {
  flex: 1;
  min-width: 0;
}
.pick-main strong {
  font-size: 14px;
  font-weight: 600;
}
.pick-main p {
  margin: 2px 0 0;
  font-size: 12px;
}
.keep-video {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-top: 8px;
  padding: 8px 10px;
  border-radius: 8px;
  background: #f2f7f3;
  color: #4a6b58;
  font-size: 12px;
}
.link-btn {
  border: 0;
  background: transparent;
  color: #b3452f;
  font-size: 12px;
  padding: 0;
  cursor: pointer;
}
</style>

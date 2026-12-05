<template>
  <div class="page mch-edit">
    <van-nav-bar title="编辑商品" left-arrow fixed placeholder safe-area-inset-top @click-left="router.back()" />

    <div v-if="loading" class="loading-wrap">
      <van-loading size="22">加载中…</van-loading>
    </div>

    <template v-else>
      <div class="container">
        <section class="card tip-card">
          <p class="tip-line">
            当前商品处于<strong>未上架</strong>状态，改完保存后再去「商品管理」点「上架」。
            只允许编辑未上架的商品；改价按钮仍然独立存在，这里也能顺手调整价格。
          </p>
        </section>

        <section class="card">
          <van-cell-group inset>
            <van-field v-model="form.title" label="书名" maxlength="60" placeholder="书名" />
            <van-field v-model="form.price" type="number" label="售价" placeholder="如 12.50">
              <template #button><span class="unit">元</span></template>
            </van-field>
            <van-field v-model="form.originalPrice" type="number" label="原价" placeholder="选填">
              <template #button><span class="unit">元</span></template>
            </van-field>
            <van-field
              v-model="conditionLabel"
              label="品相"
              readonly
              is-link
              placeholder="选择品相"
              @click="conditionShow = true"
            />
            <van-cell :title="form.isSet ? `成套出售 · ${form.volumeCount} 册` : '单册出售'" center>
              <template #right-icon>
                <div class="set-line">
                  <van-switch v-model="form.isSet" size="18" @update:model-value="onSetChange" />
                  <van-stepper v-if="form.isSet" v-model="form.volumeCount" :min="2" :max="50" integer />
                </div>
              </template>
            </van-cell>
            <p v-if="form.isSet" class="muted small set-tip">缺册的套书也可以正常上架，请在描述里写清「原本几册、缺哪一册」。</p>
            <van-field
              v-model="form.description"
              type="textarea"
              rows="3"
              autosize
              maxlength="300"
              show-word-limit
              label="描述"
              placeholder="书角磨损、笔记多少、是否缺页…"
            />
          </van-cell-group>
        </section>

        <section class="card">
          <div class="between media-head">
            <span class="muted small">实拍图（{{ form.images.length }} 张，第一张作封面）</span>
            <span class="muted small">可一直加，数量不限</span>
          </div>
          <div class="media-grid">
            <div v-for="(url, idx) in form.images" :key="`${url}-${idx}`" class="media-cell">
              <img :src="mediaUrl(url)" alt="" @error="form.images.splice(idx, 1)" />
              <span v-if="idx === 0" class="cover-tag">封面</span>
              <button type="button" class="media-del" @click="form.images.splice(idx, 1)">
                <van-icon name="cross" size="12" />
              </button>
            </div>
            <button type="button" class="media-add" :disabled="uploadingImages" @click="pickImages">
              <van-icon :name="uploadingImages ? 'replay' : 'plus'" size="18" />
              <span>{{ uploadingImages ? '上传中…' : '上传图片' }}</span>
            </button>
          </div>

          <div class="video-head">
            <span class="muted small">介绍视频（选填，一个）</span>
          </div>
          <div v-if="form.videoUrl" class="video-cell">
            <video :src="mediaUrl(form.videoUrl)" controls playsinline preload="metadata" />
            <button type="button" class="media-del" @click="form.videoUrl = ''">
              <van-icon name="cross" size="12" />
            </button>
          </div>
          <button v-else type="button" class="media-add video-add" :disabled="uploadingVideo" @click="pickVideo">
            <van-icon name="video-o" size="18" />
            <span>{{ uploadingVideo ? '上传中…' : '上传视频' }}</span>
          </button>
        </section>

        <div class="save-bar">
          <van-button block round type="primary" :loading="saving" loading-text="保存中" @click="save">
            保存修改
          </van-button>
          <p class="muted save-hint">保存后仍是「未上架」，需要回到商品管理手动点「上架」。</p>
        </div>
      </div>

      <input ref="imgInput" type="file" accept="image/*" multiple class="sr-file" @change="onImagesPicked" />
      <input ref="videoInput" type="file" accept="video/*" class="sr-file" @change="onVideoPicked" />

      <van-popup v-model:show="conditionShow" position="bottom" round>
        <van-picker
          :columns="CONDITION_OPTIONS"
          :model-value="[form.conditionLevel]"
          @confirm="onConditionConfirm"
          @cancel="conditionShow = false"
        />
      </van-popup>
    </template>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { showToast } from 'vant'
import { fileApi, listingApi, merchantApi } from '@/api'
import { CONDITION_OPTIONS, mediaUrl } from '@/utils/format'

const route = useRoute()
const router = useRouter()
const id = Number(route.params.id)

const loading = ref(true)
const saving = ref(false)
const uploadingImages = ref(false)
const uploadingVideo = ref(false)
const conditionShow = ref(false)

const form = reactive({
  title: '',
  price: '',
  originalPrice: '',
  conditionLevel: 'GOOD',
  description: '',
  dorm: '',
  images: [],
  videoUrl: '',
  textbookId: 0,
  courseId: 0,
  isSet: false,
  volumeCount: 1
})

/** 打开成套出售时默认 3 册（上中下），关掉回归 1 册。 */
function onSetChange(on) {
  if (on && (!form.volumeCount || form.volumeCount < 2)) form.volumeCount = 3
  if (!on) form.volumeCount = 1
}

const conditionLabel = computed(() => {
  const hit = CONDITION_OPTIONS.find((o) => o.value === form.conditionLevel)
  return hit ? hit.text : ''
})

const imgInput = ref(null)
const videoInput = ref(null)

function pickImages() {
  imgInput.value?.click()
}

function pickVideo() {
  videoInput.value?.click()
}

async function onImagesPicked(e) {
  const files = Array.from(e.target.files || [])
  e.target.value = ''
  if (!files.length) return
  uploadingImages.value = true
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
        form.images.push(url)
        added += 1
      }
    }
    if (skipped) showToast(`有 ${skipped} 张图片超过 10MB 已跳过，请压缩后再传`)
    else if (added) showToast(`已上传 ${added} 张图片`)
  } catch {
    // 请求层已经提示
  } finally {
    uploadingImages.value = false
  }
}

async function onVideoPicked(e) {
  const file = e.target.files?.[0]
  e.target.value = ''
  if (!file) return
  if (file.size > 100 * 1024 * 1024) {
    return showToast('视频不能超过 100MB，请压缩或截短后再上传')
  }
  uploadingVideo.value = true
  try {
    const res = await fileApi.upload(file, 'video')
    const url = res?.url || res?.path
    if (url) {
      form.videoUrl = url
      showToast('视频已上传')
    }
  } catch {
    // 请求层已经提示
  } finally {
    uploadingVideo.value = false
  }
}

function onConditionConfirm({ selectedValues }) {
  if (selectedValues?.[0]) form.conditionLevel = selectedValues[0]
  conditionShow.value = false
}

/** 详情接口的 images 既可能是字符串，也可能是 { url } 对象，两种都兜住。 */
function imageUrl(item) {
  if (typeof item === 'string') return item
  return item?.url || item?.path || ''
}

async function load() {
  loading.value = true
  try {
    const detail = await listingApi.detail(id)
    const l = detail?.listing || {}
    if (l.status !== 'OFFLINE') {
      showToast('只有未上架的商品可以编辑，请先下架')
      router.replace('/merchant/listings')
      return
    }
    form.title = l.title || ''
    form.price = l.price == null ? '' : String(l.price)
    form.originalPrice = l.originalPrice ? String(l.originalPrice) : ''
    form.conditionLevel = l.conditionLevel || 'GOOD'
    form.description = l.description || ''
    form.dorm = l.dorm || ''
    form.videoUrl = l.videoUrl || ''
    form.textbookId = l.textbookId || 0
    form.courseId = l.courseId || 0
    form.isSet = Boolean(l.isSet)
    form.volumeCount = Number(l.volumeCount || 1)
    form.images = (detail.images || []).map(imageUrl).filter(Boolean)
    if (!form.images.length && l.coverUrl) form.images = [l.coverUrl]
  } catch {
    // 请求层已经提示；无权限/不存在时留在页面可返回
  } finally {
    loading.value = false
  }
}

async function save() {
  if (uploadingImages.value || uploadingVideo.value) {
    return showToast('图片或视频还在上传，请等上传完成再保存')
  }
  if (saving.value) return
  const title = form.title.trim()
  const price = Number(form.price)
  if (!title) return showToast('请填写书名')
  if (!form.price || Number.isNaN(price) || price <= 0) return showToast('售价必须大于 0')
  if (!form.images.length) return showToast('请至少上传 1 张实拍图')
  if (form.isSet && !(Number(form.volumeCount) >= 2 && Number(form.volumeCount) <= 50)) {
    return showToast('成套书请填写册数（2-50 册）')
  }
  const original = Number(form.originalPrice)
  saving.value = true
  try {
    await merchantApi.update(id, {
      title,
      price,
      originalPrice: Number.isNaN(original) ? 0 : original,
      conditionLevel: form.conditionLevel,
      description: form.description,
      dorm: form.dorm,
      images: form.images.slice(),
      videoUrl: form.videoUrl || '',
      textbookId: form.textbookId,
      courseId: form.courseId,
      isSet: Boolean(form.isSet),
      volumeCount: form.isSet ? Number(form.volumeCount) : 1
    })
    showToast('已保存修改')
    router.replace('/merchant/listings')
  } catch {
    // 请求层已经提示（非未上架会返回 40900）
  } finally {
    saving.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.mch-edit {
  min-height: 100vh;
  background: var(--bg);
  padding-bottom: 32px;
}
.loading-wrap {
  padding: 60px 0;
  display: flex;
  justify-content: center;
}
.tip-card {
  background: #fdf6e8;
}
.tip-line {
  margin: 0;
  font-size: 12px;
  line-height: 1.7;
  color: #8a6218;
}
.unit {
  color: var(--muted);
  font-size: 13px;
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
.media-head {
  padding: 4px 2px 8px;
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
  border-radius: 12px;
  overflow: hidden;
  border: 1px dashed #cfd8d2;
  background: #f5f8f6;
}
.media-cell img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}
.cover-tag {
  position: absolute;
  left: 6px;
  bottom: 6px;
  padding: 2px 6px;
  border-radius: 6px;
  background: rgba(30, 100, 72, 0.86);
  color: #fff;
  font-size: 10px;
}
.media-del {
  position: absolute;
  right: 4px;
  top: 4px;
  width: 20px;
  height: 20px;
  border: none;
  border-radius: 50%;
  background: rgba(0, 0, 0, 0.5);
  color: #fff;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 0;
}
.media-add {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 4px;
  color: var(--brand);
  font-size: 11px;
  border-style: dashed;
  background: #fff;
}
.video-head {
  padding: 12px 2px 8px;
}
.video-cell {
  position: relative;
  border-radius: 12px;
  overflow: hidden;
  background: #000;
}
.video-cell video {
  width: 100%;
  max-height: 220px;
  display: block;
}
.video-add {
  aspect-ratio: auto;
  height: 84px;
  width: 100%;
  flex-direction: row;
  gap: 8px;
}
.save-bar {
  margin-top: 16px;
}
.save-hint {
  margin: 8px 0 0;
  text-align: center;
  font-size: 12px;
}
</style>

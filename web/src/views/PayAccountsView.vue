<template>
  <div class="page pay-accounts-page">
    <van-nav-bar title="绑定交易账户" left-arrow fixed placeholder safe-area-inset-top @click-left="router.back()" />

    <div class="container">
      <section class="card intro">
        <h2>收款方式</h2>
        <p class="muted">
          绑定你常用的收款账号，买家下单后会看到「建议付款方式」。平台不代收货款，钱仍然在
          线下当面或扫码支付给你本人；绑定只影响默认提示，不锁定渠道。
        </p>
        <p class="tip">
          <van-icon name="info-o" />
          微信和支付宝都绑定时，系统默认提醒买家优先用微信；买家付款时也可以自行改用另一种。
        </p>
        <p class="tip">
          <van-icon name="qr" />
          建议上传收款码截图：买家在「待核销」订单里点卖家发起的收款，就能直接看到你的收款码，金额以订单成交价为准。
        </p>
      </section>

      <van-cell-group inset class="accounts">
        <van-cell center>
          <template #icon>
            <span class="account-icon wechat"><van-icon name="wechat" size="20" /></span>
          </template>
          <template #title>
            <strong>微信收款账号</strong>
            <p class="muted small">填微信号或绑定手机号</p>
          </template>
          <template #value>
            <span class="state" :class="{ on: form.wechat, first: preferred === 'WECHAT' }">
              {{ preferred === 'WECHAT' ? '默认优先' : form.wechat ? '已绑定' : '未绑定' }}
            </span>
          </template>
        </van-cell>
        <van-field v-model="form.wechat" placeholder="例如 wxid_xxx 或 13800000000" maxlength="64" clearable />
        <div class="qr-block">
          <div v-if="form.wechatQr" class="qr-thumb" :class="{ broken: qrBroken.wechat }" @click="previewQr(form.wechatQr)">
            <img
              v-if="!qrBroken.wechat"
              :src="mediaUrl(form.wechatQr)"
              alt="微信收款码"
              @error="qrBroken.wechat = true"
            />
            <span v-else class="qr-broken-text">收款码加载失败<br />请重新上传</span>
            <span class="qr-del" @click.stop="removeQr('wechat')">删除</span>
          </div>
          <label v-else class="qr-add">
            <van-icon name="photograph" />
            <span>{{ qrLoading === 'wechat' ? '上传中…' : '上传微信收款码' }}</span>
            <input type="file" accept="image/*" class="sr-file" @change="onQrPicked($event, 'wechat')" />
          </label>
        </div>

        <van-cell center class="alipay-cell">
          <template #icon>
            <span class="account-icon alipay"><van-icon name="alipay" size="20" /></span>
          </template>
          <template #title>
            <strong>支付宝收款账号</strong>
            <p class="muted small">填支付宝账号或绑定手机号</p>
          </template>
          <template #value>
            <span class="state" :class="{ on: form.alipay, first: preferred === 'ALIPAY' }">
              {{ preferred === 'ALIPAY' ? '默认优先' : form.alipay ? '已绑定' : '未绑定' }}
            </span>
          </template>
        </van-cell>
        <van-field v-model="form.alipay" placeholder="例如 13800000000@163.com" maxlength="64" clearable />
        <div class="qr-block">
          <div v-if="form.alipayQr" class="qr-thumb" :class="{ broken: qrBroken.alipay }" @click="previewQr(form.alipayQr)">
            <img
              v-if="!qrBroken.alipay"
              :src="mediaUrl(form.alipayQr)"
              alt="支付宝收款码"
              @error="qrBroken.alipay = true"
            />
            <span v-else class="qr-broken-text">收款码加载失败<br />请重新上传</span>
            <span class="qr-del" @click.stop="removeQr('alipay')">删除</span>
          </div>
          <label v-else class="qr-add">
            <van-icon name="photograph" />
            <span>{{ qrLoading === 'alipay' ? '上传中…' : '上传支付宝收款码' }}</span>
            <input type="file" accept="image/*" class="sr-file" @change="onQrPicked($event, 'alipay')" />
          </label>
        </div>
      </van-cell-group>

      <section class="actions">
        <van-button block round type="primary" :loading="saving" :disabled="!!qrLoading" @click="save">
          {{ qrLoading ? '收款码上传中…' : '保存绑定' }}
        </van-button>
        <van-button v-if="saved" block round plain class="later" @click="clearAll">清空绑定</van-button>
      </section>

      <p class="footer-note muted">
        账号信息只用于交易双方线下收款识别，不会展示在公开的商品页；如需修改直接改上面的输入框再保存。
      </p>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { showConfirmDialog, showImagePreview, showToast } from 'vant'
import { authApi, fileApi } from '@/api'
import { mediaUrl } from '@/utils/format'

const router = useRouter()

const form = reactive({ wechat: '', alipay: '', wechatQr: '', alipayQr: '' })
const loading = ref(false)
const saving = ref(false)
const saved = ref(false)
const qrLoading = ref('')
/** 图片地址失效（旧文件被清、迁移漏拷）时不要显示破图，给「重新上传」提示。 */
const qrBroken = reactive({ wechat: false, alipay: false })

/** 与后端同口径：都有绑定则微信优先（作者要求）。 */
const preferred = computed(() => {
  if (form.wechat.trim()) return 'WECHAT'
  if (form.alipay.trim()) return 'ALIPAY'
  return ''
})

function fill(data) {
  form.wechat = data?.wechat || ''
  form.alipay = data?.alipay || ''
  form.wechatQr = typeof data?.wechatQr === 'string' ? data.wechatQr : ''
  form.alipayQr = typeof data?.alipayQr === 'string' ? data.alipayQr : ''
  qrBroken.wechat = false
  qrBroken.alipay = false
  saved.value = !!(form.wechat || form.alipay)
}

function removeQr(type) {
  if (type === 'wechat') form.wechatQr = ''
  else form.alipayQr = ''
  qrBroken[type] = false
}

/** 收款码：上传到文件接口后只存地址，订单详情由买家直接展示。 */
async function onQrPicked(e, type) {
  const file = e.target.files?.[0]
  e.target.value = ''
  if (!file) return
  if (file.size > 10 * 1024 * 1024) {
    showToast('收款码图片不能超过 10MB')
    return
  }
  qrLoading.value = type
  try {
    // 手机截图/拍照常有好几 MB，先缩到长边 1280，上传和展示都快得多
    const small = await shrinkImage(file)
    const res = await fileApi.upload(small, 'image')
    // 上传接口返回 { url, path, ... }，这里只存 url；曾经把整个对象写进表单，
    // 结果图片 src 变成 [object Object]、保存时 JSON 也变成对象 → 后端报「请求体格式错误」
    const url = typeof res === 'string' ? res : res?.url
    if (!url) throw new Error('上传结果缺少地址')
    if (type === 'wechat') form.wechatQr = url
    else form.alipayQr = url
    qrBroken[type] = false
    showToast('收款码已上传，记得点「保存绑定」')
  } catch {
    // 请求层已统一提示
  } finally {
    qrLoading.value = ''
  }
}

/** 图片压缩：长边超过 1280 或体积超过 300KB 时重绘成 JPEG；失败就原样上传。 */
async function shrinkImage(file, maxSide = 1280, quality = 0.85) {
  if (!file.type.startsWith('image/') || file.size < 300 * 1024) return file
  try {
    const bitmap = await createImageBitmap(file)
    const scale = Math.min(1, maxSide / Math.max(bitmap.width, bitmap.height))
    if (scale >= 1 && file.size < 1024 * 1024) return file
    const canvas = document.createElement('canvas')
    canvas.width = Math.max(1, Math.round(bitmap.width * scale))
    canvas.height = Math.max(1, Math.round(bitmap.height * scale))
    canvas.getContext('2d').drawImage(bitmap, 0, 0, canvas.width, canvas.height)
    const blob = await new Promise((resolve) => canvas.toBlob(resolve, 'image/jpeg', quality))
    if (!blob || blob.size >= file.size) return file
    return new File([blob], (file.name || 'qr').replace(/\.[^.]+$/, '') + '.jpg', { type: 'image/jpeg' })
  } catch {
    return file
  }
}

function previewQr(url) {
  showImagePreview({ images: [mediaUrl(url)], closeable: true })
}

async function load() {
  loading.value = true
  try {
    fill(await authApi.payAccounts())
  } catch {
    // 请求层已统一提示
  } finally {
    loading.value = false
  }
}

async function save() {
  if (saving.value) return
  if (qrLoading.value) {
    showToast('收款码正在上传，请稍候再保存')
    return
  }
  if (!form.wechat.trim() && !form.alipay.trim()) {
    showToast('至少绑定一个收款账号')
    return
  }
  saving.value = true
  try {
    const data = await authApi.savePayAccounts({
      wechat: form.wechat.trim(),
      alipay: form.alipay.trim(),
      wechatQr: typeof form.wechatQr === 'string' ? form.wechatQr : '',
      alipayQr: typeof form.alipayQr === 'string' ? form.alipayQr : ''
    })
    fill(data)
    showToast(preferred.value === 'WECHAT' ? '已保存，默认优先微信' : '已保存')
  } catch {
    // 请求层已统一提示
  } finally {
    saving.value = false
  }
}

async function clearAll() {
  try {
    await showConfirmDialog({
      title: '清空绑定',
      message: '清空后买家将看不到你建议的收款方式，仍可线下当面付款。确定清空？'
    })
  } catch {
    return
  }
  try {
    fill(await authApi.savePayAccounts({ wechat: '', alipay: '', wechatQr: '', alipayQr: '' }))
    showToast('已清空绑定')
  } catch {
    // 请求层已统一提示
  }
}

onMounted(load)
</script>

<style scoped>
.pay-accounts-page {
  padding-bottom: 32px;
}

.intro {
  padding: 16px;
}

.intro h2 {
  margin: 0 0 8px;
  font-size: 16px;
}

.intro p {
  margin: 0;
  line-height: 1.7;
  font-size: 13px;
}

.intro .tip {
  display: flex;
  gap: 6px;
  align-items: flex-start;
  margin-top: 10px;
  padding: 10px 12px;
  border-radius: 10px;
  background: var(--tl-primary-soft, #eef5f0);
  color: var(--tl-primary, #2f6b4f);
}

.accounts {
  margin-top: 12px;
  overflow: hidden;
}

.alipay-cell {
  border-top: 1px solid var(--tl-line, #eee);
}

.account-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 32px;
  height: 32px;
  margin-right: 10px;
  border-radius: 9px;
  color: #fff;
}

.account-icon.wechat {
  background: #07c160;
}

.account-icon.alipay {
  background: #1677ff;
}

.small {
  font-size: 12px;
}

.state {
  font-size: 12px;
  color: var(--tl-muted, #999);
}

.state.on {
  color: var(--tl-primary, #2f6b4f);
}

.state.first {
  padding: 2px 8px;
  border-radius: 999px;
  background: var(--tl-primary-soft, #eef5f0);
  font-weight: 600;
}

.qr-block {
  padding: 0 16px 12px;
}

.qr-add {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  height: 84px;
  border: 1px dashed var(--tl-line, #d9d9d9);
  border-radius: 10px;
  color: var(--tl-muted, #888);
  font-size: 13px;
  cursor: pointer;
}

.qr-add .van-icon {
  font-size: 20px;
}

.qr-thumb {
  position: relative;
  display: inline-block;
  width: 84px;
  height: 84px;
  border-radius: 10px;
  overflow: hidden;
  cursor: pointer;
}

.qr-thumb img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.qr-thumb.broken {
  display: flex;
  align-items: center;
  justify-content: center;
  background: #f5f6f9;
}

.qr-broken-text {
  padding-bottom: 18px;
  color: #969799;
  font-size: 11px;
  line-height: 1.4;
  text-align: center;
  pointer-events: none;
}

.qr-del {
  position: absolute;
  right: 0;
  bottom: 0;
  left: 0;
  padding: 2px 0;
  background: rgba(0, 0, 0, 0.55);
  color: #fff;
  font-size: 12px;
  text-align: center;
}

.sr-file {
  position: absolute;
  width: 1px;
  height: 1px;
  padding: 0;
  margin: -1px;
  overflow: hidden;
  clip: rect(0, 0, 0, 0);
  opacity: 0;
}

.actions {
  display: grid;
  gap: 10px;
  margin-top: 18px;
  padding: 0 16px;
}

.later {
  color: var(--tl-muted, #888);
}

.footer-note {
  margin: 14px 16px 0;
  font-size: 12px;
  line-height: 1.6;
}
</style>

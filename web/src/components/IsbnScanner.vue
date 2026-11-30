<template>
  <van-popup
    :show="show"
    position="bottom"
    round
    :style="{ height: '82%' }"
    teleport="body"
    @update:show="(v) => !v && $emit('close')"
  >
    <div class="scanner">
      <div class="bar between">
        <strong>扫描书背条形码</strong>
        <van-icon name="cross" class="close" @click="$emit('close')" />
      </div>

      <div class="stage" :class="{ error: !!error }">
        <video ref="videoEl" class="video" playsinline muted autoplay />
        <div v-if="!error" class="frame" />
        <div class="hint">{{ statusText }}</div>
      </div>

      <p class="tip">
        把书背的条形码放进框内、保持稳定，识别成功会自动填入 ISBN。<br />
        识别在本站服务端完成，不消耗第三方额度，也不上传到别的地方。
      </p>

      <div class="actions">
        <van-button block round type="primary" :loading="busy" :disabled="!!error" @click="captureNow">
          识别当前画面
        </van-button>
        <van-button block round plain class="alt" @click="$emit('fallback')">改用拍照识别</van-button>
      </div>
    </div>
  </van-popup>
</template>

<script setup>
import { computed, nextTick, onUnmounted, ref, watch } from 'vue'
import { showToast } from 'vant'
import { isbnApi } from '@/api'

const props = defineProps({
  show: { type: Boolean, default: false },
  /** 连续自动识别的最长时间，超过后提示手动点一次 */
  autoMs: { type: Number, default: 45000 },
})
const emit = defineEmits(['close', 'recognized', 'fallback'])

const videoEl = ref(null)
const busy = ref(false)
const error = ref('')
const tries = ref(0)
const startedAt = ref(0)

let stream = null
let timer = null
let stopped = true

const statusText = computed(() => {
  if (error.value) return error.value
  if (busy.value) return '正在识别…'
  if (!stream) return '正在打开摄像头…'
  return tries.value ? `已尝试 ${tries.value} 次，继续对准条形码` : '对准书背条形码'
})

function stop() {
  stopped = true
  if (timer) { clearInterval(timer); timer = null }
  if (stream) {
    stream.getTracks().forEach((t) => t.stop())
    stream = null
  }
  if (videoEl.value) videoEl.value.srcObject = null
}

async function start() {
  error.value = ''
  tries.value = 0
  stopped = false
  startedAt.value = Date.now()

  if (!window.isSecureContext || !navigator.mediaDevices?.getUserMedia) {
    error.value = '当前不是 HTTPS，浏览器不允许网页调用摄像头，请改用拍照识别'
    return
  }

  try {
    stream = await navigator.mediaDevices.getUserMedia({
      video: { facingMode: { ideal: 'environment' }, width: { ideal: 1280 }, height: { ideal: 720 } },
      audio: false,
    })
  } catch (e) {
    const name = e && e.name
    error.value = name === 'NotAllowedError'
      ? '没有摄像头权限，请在浏览器地址栏的权限设置里允许后重试'
      : name === 'NotFoundError'
        ? '没有检测到可用的摄像头，请改用拍照识别'
        : `打开摄像头失败：${(e && e.message) || name || '未知错误'}`
    return
  }

  await nextTick()
  const v = videoEl.value
  if (!v) return
  v.srcObject = stream
  try { await v.play() } catch { /* 自动播放被拦，用户点按钮也能出帧 */ }

  timer = setInterval(() => {
    if (stopped) return
    if (Date.now() - startedAt.value > props.autoMs) {
      if (timer) { clearInterval(timer); timer = null }
      return
    }
    if (busy.value) return
    captureNow()
  }, 900)
}

function grabFrame() {
  const v = videoEl.value
  if (!v || !v.videoWidth) return null
  const maxW = 720
  const scale = Math.min(1, maxW / v.videoWidth)
  const canvas = document.createElement('canvas')
  canvas.width = Math.round(v.videoWidth * scale)
  canvas.height = Math.round(v.videoHeight * scale)
  canvas.getContext('2d').drawImage(v, 0, 0, canvas.width, canvas.height)
  return canvas
}

function toBlob(canvas) {
  return new Promise((resolve) => canvas.toBlob((b) => resolve(b), 'image/jpeg', 0.82))
}

async function captureNow() {
  if (busy.value || error.value) return
  const canvas = grabFrame()
  if (!canvas) return showToast('摄像头还没准备好，稍等一下')

  busy.value = true
  tries.value += 1
  try {
    const blob = await toBlob(canvas)
    if (!blob) throw new Error('截图失败')
    const file = new File([blob], 'scan.jpg', { type: 'image/jpeg' })
    const res = await isbnApi.scan(file)
    if (res && res.isbn) {
      stop()
      emit('recognized', res)
      return
    }
    if (!stopped) showToast('这一帧没识别到，对准条形码再试')
  } catch (e) {
    if (!stopped) showToast((e && e.message) || '识别失败，请重试')
  } finally {
    busy.value = false
  }
}

watch(() => props.show, (v) => {
  if (v) start()
  else stop()
})

onUnmounted(stop)
</script>

<style scoped>
.scanner {
  display: flex;
  flex-direction: column;
  height: 100%;
  padding: 14px 16px 20px;
  box-sizing: border-box;
}
.bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 16px;
  color: var(--ink);
}
.close {
  font-size: 18px;
  color: var(--muted);
  padding: 4px;
}
.stage {
  position: relative;
  margin-top: 12px;
  border-radius: 18px;
  overflow: hidden;
  background: #0d1512;
  aspect-ratio: 4 / 3;
  box-shadow: var(--shadow);
}
.stage.error {
  background: repeating-linear-gradient(135deg, #12211b, #12211b 10px, #16281f 10px, #16281f 20px);
}
.video {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}
.frame {
  position: absolute;
  left: 8%;
  right: 8%;
  top: 34%;
  height: 32%;
  border: 2px solid rgba(255, 255, 255, 0.9);
  border-radius: 10px;
  box-shadow: 0 0 0 200vmax rgba(0, 0, 0, 0.28);
  pointer-events: none;
}
.hint {
  position: absolute;
  left: 0;
  right: 0;
  bottom: 0;
  padding: 8px 12px;
  font-size: 12px;
  color: #fff;
  background: linear-gradient(180deg, transparent, rgba(0, 0, 0, 0.55));
  pointer-events: none;
}
.tip {
  margin: 10px 2px 0;
  font-size: 12px;
  line-height: 1.6;
  color: var(--muted);
}
.actions {
  margin-top: auto;
  display: grid;
  gap: 10px;
}
.alt {
  color: var(--brand);
  border-color: rgba(31, 106, 77, 0.35);
}
</style>

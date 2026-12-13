<template>
  <div class="page pickup-page">
    <van-nav-bar title="自提点" left-arrow fixed placeholder safe-area-inset-top @click-left="router.back()" />

    <div class="container">
      <div class="intro">
        <van-icon name="location-o" size="20" />
        <div>
          <strong>校内当面交易点</strong>
          <p class="muted">下单时选择自提点，到店出示核销码即可完成交易。</p>
        </div>
      </div>

      <div v-if="defaultPoint" class="default-tip">
        <van-icon name="success" />
        我的默认自提点：{{ defaultPoint.name }}
      </div>

      <div class="card my-points">
        <div class="between">
          <strong>我的取书点</strong>
          <span class="muted small">发布书籍时从这里选「取书地点」</span>
        </div>
        <p v-if="!myPoints.length" class="muted small empty-line">还没有自己的取书点，添加一个就能在发布时直接选。</p>
        <div v-for="p in myPoints" :key="p.id" class="my-point">
          <div class="between">
            <strong>{{ p.name }}</strong>
            <van-button size="mini" plain type="danger" @click="removeMyPoint(p)">删除</van-button>
          </div>
          <p class="muted small"><van-icon name="location-o" /> {{ p.address }}</p>
        </div>
        <div class="add-row">
          <van-field v-model="newPoint.name" placeholder="名称（选填）" maxlength="64" class="add-name" />
          <van-field v-model="newPoint.address" placeholder="取书地址（必填，如：梅园 3 栋 402）" maxlength="128" class="add-addr" />
          <van-button size="small" round type="primary" :loading="adding" @click="addPoint">添加</van-button>
        </div>
      </div>

      <div v-if="loading" class="loading-wrap">
        <van-loading size="24">正在加载自提点</van-loading>
      </div>

      <div v-else-if="error" class="card empty-wrap">
        <EmptyState :text="error" icon="📍">
          <van-button size="small" round type="primary" @click="load">重新加载</van-button>
        </EmptyState>
      </div>

      <div v-else-if="!points.length" class="card empty-wrap">
        <EmptyState text="暂时没有可用自提点" icon="📍" />
      </div>

      <div v-else class="list">
        <div v-for="p in points" :key="p.id" class="card point" :class="{ active: isDefault(p) }">
          <div class="between">
            <strong>{{ p.name }}</strong>
            <span v-if="isDefault(p)" class="tag">默认</span>
          </div>
          <p class="addr muted">
            <van-icon name="location-o" /> {{ p.address }}
          </p>
          <p class="muted hours">
            <van-icon name="clock-o" /> {{ p.openTime || '--' }} - {{ p.closeTime || '--' }}
            <span v-if="p.capacity"> · 可容纳 {{ p.capacity }} 册</span>
          </p>
          <div class="between foot">
            <span class="muted dist">{{ distanceText(p.distance) }}</span>
            <van-button
              size="small"
              round
              :type="isDefault(p) ? 'default' : 'primary'"
              :plain="isDefault(p)"
              @click="setDefault(p)"
            >
              {{ isDefault(p) ? '已设为默认' : '设为默认' }}
            </van-button>
          </div>
        </div>
      </div>

      <p class="muted tip">
        默认自提点仅保存在当前浏览器，下次下单时会自动选中；自提点由学校勤工助学中心维护。
      </p>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { showConfirmDialog, showToast } from 'vant'
import { pickupApi } from '@/api'
import EmptyState from '@/components/EmptyState.vue'

const router = useRouter()

const POINT_KEY = 'tl_default_point'

const points = ref([])
const myPoints = ref([])
const loading = ref(true)
const error = ref('')
const defaultPoint = ref(null)
const newPoint = ref({ name: '', address: '' })
const adding = ref(false)

const isDefault = (p) => Boolean(defaultPoint.value) && Number(defaultPoint.value.id) === Number(p.id)

const distanceText = (d) => {
  if (d === null || d === undefined || d === '') return '距离未知'
  const n = Number(d)
  if (!Number.isFinite(n)) return '距离未知'
  return n < 1000 ? `距你约 ${Math.round(n)} m` : `距你约 ${(n / 1000).toFixed(1)} km`
}

function readDefault() {
  try {
    const raw = localStorage.getItem(POINT_KEY)
    defaultPoint.value = raw ? JSON.parse(raw) : null
  } catch {
    defaultPoint.value = null
  }
}

async function load() {
  loading.value = true
  error.value = ''
  try {
    const res = await pickupApi.list()
    points.value = Array.isArray(res) ? res : res?.records || []
  } catch {
    points.value = []
    error.value = '自提点加载失败，请稍后重试'
  } finally {
    loading.value = false
  }
}

function setDefault(p) {
  if (isDefault(p)) return
  const value = { id: p.id, name: p.name }
  localStorage.setItem(POINT_KEY, JSON.stringify(value))
  defaultPoint.value = value
  showToast('已设为默认自提点')
}

async function loadMyPoints() {
  try {
    const res = await pickupApi.myPoints()
    myPoints.value = Array.isArray(res) ? res : []
  } catch {
    myPoints.value = []
  }
}

async function addPoint() {
  const address = (newPoint.value.address || '').trim()
  if (!address) {
    showToast('请填写取书地址')
    return
  }
  adding.value = true
  try {
    const saved = await pickupApi.addMyPoint({ name: (newPoint.value.name || '').trim(), address })
    myPoints.value = [saved, ...myPoints.value]
    newPoint.value = { name: '', address: '' }
    showToast('已添加，发布书籍时可直接选择')
  } catch (e) {
    showToast(e?.response?.data?.message || '添加失败，请稍后重试')
  } finally {
    adding.value = false
  }
}

async function removeMyPoint(p) {
  try {
    await showConfirmDialog({ title: '删除取书点', message: `确定删除「${p.name}」吗？` })
  } catch {
    return
  }
  try {
    await pickupApi.removeMyPoint(p.id)
    myPoints.value = myPoints.value.filter((x) => Number(x.id) !== Number(p.id))
    showToast('已删除')
  } catch (e) {
    showToast(e?.response?.data?.message || '删除失败')
  }
}

onMounted(() => {
  readDefault()
  load()
  loadMyPoints()
})
</script>

<style scoped>
.pickup-page {
  background: var(--bg);
}
.intro {
  margin-top: 12px;
  display: flex;
  gap: 10px;
  align-items: flex-start;
  color: var(--brand);
}
.intro strong {
  color: var(--ink);
  font-size: 14px;
}
.intro p {
  margin: 3px 0 0;
  font-size: 11px;
  line-height: 1.6;
}
.default-tip {
  margin-top: 12px;
  background: #e8f6ee;
  color: var(--brand);
  border-radius: 10px;
  padding: 8px 12px;
  font-size: 12px;
  display: flex;
  align-items: center;
  gap: 5px;
}
.loading-wrap {
  padding: 40px 0;
  display: grid;
  place-items: center;
}
.empty-wrap {
  margin-top: 16px;
  padding: 0;
}
.list {
  margin-top: 12px;
}
.point {
  margin-bottom: 10px;
  border: 1px solid transparent;
}
.point.active {
  border-color: var(--brand);
}
.addr,
.hours {
  margin: 6px 0 0;
  font-size: 12px;
  line-height: 1.5;
  display: flex;
  gap: 4px;
  align-items: flex-start;
}
.foot {
  margin-top: 10px;
  padding-top: 8px;
  border-top: 1px dashed var(--line);
}
.dist {
  font-size: 11px;
}
.tip {
  margin: 14px 4px 0;
  font-size: 11px;
  line-height: 1.6;
}
.my-points {
  margin-top: 14px;
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.small {
  font-size: 11px;
}
.empty-line {
  margin: 2px 0;
}
.my-point {
  background: var(--bg);
  border-radius: 8px;
  padding: 8px 10px;
}
.my-point p {
  margin: 4px 0 0;
  display: flex;
  gap: 4px;
  align-items: flex-start;
}
.add-row {
  display: flex;
  flex-direction: column;
  gap: 6px;
  align-items: stretch;
  border-top: 1px dashed var(--line);
  padding-top: 8px;
}
.add-row :deep(.van-button) {
  align-self: flex-end;
}
.add-row :deep(.add-name),
.add-row :deep(.add-addr) {
  padding: 6px 8px;
  background: var(--bg);
  border-radius: 8px;
}
.add-row :deep(.van-field__control) {
  font-size: 12px;
}
</style>

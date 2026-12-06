<template>
  <div class="page rank-page">
    <van-nav-bar title="校园榜单" left-arrow @click-left="goBack" />

    <section class="ai-card card">
      <div class="ai-head">
        <span class="ai-badge">AI 推荐</span>
        <span class="ai-sub">同校同课 · 规则版</span>
      </div>
      <div class="ai-title">今天先看这几本</div>
      <div v-if="!aiList.length" class="ai-empty">本校还没有可推荐的在售教材</div>
      <div v-for="item in aiList" :key="item.listingId" class="ai-row" @click="openListing(item.listingId)">
        <div class="ai-cover">
          <img v-if="item.coverUrl" :src="mediaUrl(item.coverUrl)" alt="" />
          <span v-else>书</span>
        </div>
        <div class="ai-main">
          <div class="ai-book">{{ item.title }}</div>
          <div class="ai-reason">{{ item.reason }}</div>
        </div>
        <div class="ai-price">¥{{ money(item.price) }}</div>
      </div>
    </section>

    <div class="tabs">
      <button v-for="t in types" :key="t.key" :class="['tab', type === t.key && 'on']" @click="switchType(t.key)">{{ t.label }}</button>
    </div>

    <van-empty v-if="!loading && !list.length" description="榜单还在统计中，先去成交几单吧" />
    <div v-for="(item, idx) in list" :key="idx" class="card rank-row" @click="openItem(item)">
      <span :class="['rank-no', idx < 3 && 'top']">{{ idx + 1 }}</span>
      <div class="rank-main">
        <div class="rank-name">{{ item.name }}</div>
        <div class="rank-sub">{{ subText(item) }}</div>
      </div>
      <div class="rank-value">{{ valueText(item) }}</div>
    </div>
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { discoveryApi } from '@/api'
import { mediaUrl } from '@/utils/format'
import { useSchoolStore } from '@/store/school'

const router = useRouter()
const school = useSchoolStore()
const types = [
  { key: 'textbook', label: '教材榜' },
  { key: 'seller', label: '卖家榜' },
  { key: 'school', label: '学校榜' }
]
const type = ref('textbook')
const list = ref([])
const aiList = ref([])
const loading = ref(false)

function money(v) {
  return Number(v || 0).toFixed(2)
}
function goBack() {
  router.back()
}
function subText(item) {
  if (type.value === 'textbook') return `成交 ${item.orders || 0} 本`
  if (type.value === 'seller') return `成交 ${item.orders || 0} 单`
  return `在售 ${item.listings || 0} 本`
}
function valueText(item) {
  if (type.value === 'school') return `¥${Number(item.amount || 0).toFixed(0)}`
  return `¥${Number(item.amount || 0).toFixed(2)}`
}
async function loadRank() {
  loading.value = true
  try {
    const data = await discoveryApi.rankings({ type: type.value, limit: 10 })
    list.value = Array.isArray(data) ? data : []
  } finally {
    loading.value = false
  }
}
async function loadAi() {
  try {
    const data = await discoveryApi.recommend({ schoolId: school.id || undefined, limit: 4 })
    aiList.value = Array.isArray(data) ? data : []
  } catch (e) {
    aiList.value = []
  }
}
function switchType(key) {
  type.value = key
  loadRank()
}
function openListing(id) {
  if (id) router.push(`/listing/${id}`)
}
function openItem(item) {
  if (type.value === 'school' && item.schoolId) {
    router.push({ path: '/search', query: { schoolId: item.schoolId } })
    return
  }
  if (item.listingId) router.push(`/listing/${item.listingId}`)
  else if (type.value === 'seller' && item.userId) router.push(`/shop/${item.userId}`)
  else if (type.value === 'textbook' && item.textbookId) router.push(`/search?textbookId=${item.textbookId}`)
}

onMounted(async () => {
  await school.load()
  await Promise.all([loadRank(), loadAi()])
})
</script>

<style scoped>
.rank-page { padding-bottom: 30px; }
.ai-card { margin: 12px; padding: 14px; }
.ai-head { display: flex; align-items: center; gap: 8px; }
.ai-badge { font-size: 10px; color: #fff; background: #1f5c43; border-radius: 999px; padding: 2px 8px; }
.ai-sub { font-size: 10px; color: #9aa39e; }
.ai-title { margin-top: 8px; font-size: 15px; font-weight: 700; color: #1c2621; }
.ai-empty { margin-top: 8px; font-size: 12px; color: #9aa39e; }
.ai-row { display: flex; align-items: center; gap: 10px; padding: 10px 0; border-bottom: 1px solid #f0f2f0; }
.ai-cover { width: 42px; height: 52px; border-radius: 6px; background: #eef2ef; overflow: hidden; display: flex; align-items: center; justify-content: center; color: #9aa39e; font-size: 12px; flex: none; }
.ai-cover img { width: 100%; height: 100%; object-fit: cover; }
.ai-main { flex: 1; min-width: 0; }
.ai-book { font-size: 13px; font-weight: 600; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.ai-reason { margin-top: 3px; font-size: 10px; color: #1f5c43; background: #e6f2ea; border-radius: 4px; padding: 1px 6px; display: inline-block; }
.ai-price { color: #b3452f; font-weight: 700; font-size: 13px; }
.tabs { display: flex; gap: 8px; padding: 4px 12px 8px; }
.tab { flex: 1; border: 0; background: #fff; color: #5c6b64; border-radius: 10px; padding: 8px 0; font-size: 12px; }
.tab.on { background: #1f5c43; color: #fff; font-weight: 600; }
.rank-row { display: flex; align-items: center; gap: 10px; margin: 0 12px 8px; }
.rank-no { width: 24px; height: 24px; border-radius: 8px; background: #f1f2f1; color: #8a948f; font-size: 12px; font-weight: 700; display: flex; align-items: center; justify-content: center; flex: none; }
.rank-no.top { background: #d9a441; color: #fff; }
.rank-main { flex: 1; min-width: 0; }
.rank-name { font-size: 13px; font-weight: 600; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.rank-sub { font-size: 10px; color: #9aa39e; margin-top: 2px; }
.rank-value { color: #b3452f; font-weight: 700; font-size: 13px; }
</style>

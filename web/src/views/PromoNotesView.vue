<template>
  <div class="page notes-page">
    <van-nav-bar title="推广手记" left-arrow fixed placeholder @click-left="router.back()" />

    <div class="container">
      <section class="head">
        <h2>校园推广手记</h2>
        <p>运营同学记录的一线经验，平台审核后公开。</p>
      </section>

      <div v-for="n in notes" :key="n.id" class="note" role="button" tabindex="0" @click="open(n)">
        <h3>{{ n.title }}</h3>
        <p class="excerpt">{{ n.content }}</p>
        <div class="foot">
          <span class="muted">{{ time(n.createdAt) }}</span>
          <span class="more">阅读全文 <van-icon name="arrow" /></span>
        </div>
      </div>
      <van-empty v-if="!notes.length" description="还没有公开的推广手记" image-size="72" />
    </div>

    <van-popup v-model:show="showDetail" position="bottom" round :style="{ maxHeight: '80%' }">
      <div class="sheet">
        <h3>{{ current?.title }}</h3>
        <p class="muted">{{ time(current?.createdAt) }}</p>
        <p class="content">{{ current?.content }}</p>
        <van-button block round type="primary" @click="showDetail = false">关闭</van-button>
      </div>
    </van-popup>
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { promoNoteApi } from '@/api'

const router = useRouter()
const notes = ref([])
const current = ref(null)
const showDetail = ref(false)

function time(v) {
  return v ? String(v).replace('T', ' ').slice(0, 16) : ''
}

function open(n) {
  current.value = n
  showDetail.value = true
}

async function load() {
  try {
    const p = await promoNoteApi.list({ page: 1, size: 20 })
    notes.value = p?.records || []
  } catch {
    notes.value = []
  }
}

onMounted(load)
</script>

<style scoped>
.notes-page {
  background: var(--bg);
  min-height: 100vh;
  padding-bottom: 26px;
}
.container {
  padding: 12px;
}
.head {
  padding: 8px 6px 14px;
}
.head h2 {
  margin: 0 0 4px;
  font-size: 20px;
  color: var(--ink);
}
.head p {
  margin: 0;
  font-size: 12px;
  color: var(--ink-2);
}
.note {
  background: #fff;
  border-radius: 16px;
  padding: 16px;
  margin-bottom: 12px;
  box-shadow: var(--shadow);
  cursor: pointer;
}
.note h3 {
  margin: 0 0 8px;
  font-size: 15px;
  color: var(--ink);
}
.excerpt {
  margin: 0;
  font-size: 12px;
  line-height: 1.7;
  color: var(--ink-2);
  display: -webkit-box;
  -webkit-line-clamp: 3;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 10px;
  font-size: 11px;
}
.muted {
  color: #999;
}
.more {
  color: var(--brand, #1e6448);
  display: inline-flex;
  align-items: center;
  gap: 2px;
}
.sheet {
  padding: 20px 18px calc(22px + env(safe-area-inset-bottom));
}
.sheet h3 {
  margin: 0 0 4px;
  font-size: 18px;
}
.sheet .muted {
  margin: 0 0 14px;
  font-size: 11px;
  color: #999;
}
.content {
  margin: 0 0 18px;
  font-size: 14px;
  line-height: 1.9;
  white-space: pre-wrap;
  color: var(--ink);
}
</style>

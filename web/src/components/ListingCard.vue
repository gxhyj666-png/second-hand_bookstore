<template>
  <article class="listing-card" @click="go">
    <div class="cover">
      <img v-if="cover && !broken" :src="cover" alt="" loading="lazy" @error="broken = true" />
      <div v-else class="cover-fallback">
        <span class="glyph">📖</span>
        <span class="initial">{{ initial }}</span>
      </div>
      <span v-if="item.condition" class="cond">{{ conditionText(item.condition) }}</span>
      <span v-if="item.isSet" class="set-badge">套装 · {{ item.volumeCount || 1 }} 册</span>
      <span v-if="soldOut" class="sold-mask">{{ listingStatusText(item.status) }}</span>
    </div>
    <div class="body">
      <h3 class="title clamp-2">{{ item.title || '未命名教材' }}</h3>
      <div class="meta">
        <span class="price">
          <small>¥</small>{{ priceText }}<em v-if="item.isSet" class="per">/套</em>
        </span>
        <del v-if="item.originalPrice" class="origin">¥{{ Number(item.originalPrice).toFixed(2) }}</del>
        <span v-if="discount" class="off">{{ discount }}</span>
      </div>
      <div class="foot">
        <span class="dorm clamp-1">
          <van-icon name="location-o" size="12" />
          {{ item.dorm || '校内自提' }}
        </span>
        <span v-if="item.viewCount" class="views">{{ item.viewCount }} 浏览</span>
      </div>
    </div>
  </article>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { conditionText, listingStatusText, usableCover } from '@/utils/format'

const props = defineProps({
  item: { type: Object, required: true }
})

const router = useRouter()
const initial = computed(() => (props.item.title || '书').slice(0, 1))
const cover = computed(() => usableCover(props.item.coverUrl))
const broken = ref(false)
watch(cover, () => {
  broken.value = false
})

const priceText = computed(() => Number(props.item.price || 0).toFixed(2))
const soldOut = computed(() => Boolean(props.item.status && props.item.status !== 'ON_SALE'))
const discount = computed(() => {
  const now = Number(props.item.price || 0)
  const origin = Number(props.item.originalPrice || 0)
  if (!origin || !now || now >= origin) return ''
  return `${Math.round((now / origin) * 10)} 折`
})

function go() {
  if (props.item.id) router.push(`/listing/${props.item.id}`)
}
</script>

<style scoped>
.listing-card {
  position: relative;
  display: flex;
  flex-direction: column;
  background: var(--card);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow);
  overflow: hidden;
  cursor: pointer;
  transition: transform 0.18s ease, box-shadow 0.18s ease;
}

.listing-card:active {
  transform: scale(0.985);
}

@media (hover: hover) {
  .listing-card:hover {
    transform: translateY(-2px);
    box-shadow: var(--shadow-lg);
  }
  .listing-card:hover .title {
    color: var(--brand);
  }
}

.cover {
  position: relative;
  aspect-ratio: 3 / 2;
  background: linear-gradient(145deg, #e7f1ea 0%, #f3f7f3 45%, #eef2ee 100%);
  display: flex;
  align-items: center;
  justify-content: center;
  overflow: hidden;
}

.cover::after {
  content: '';
  position: absolute;
  inset: 0;
  background: linear-gradient(180deg, rgba(16, 32, 24, 0.14) 0%, rgba(16, 32, 24, 0) 38%);
  pointer-events: none;
}

.cover img {
  width: 100%;
  height: 100%;
  /* 教材封面横向比例不一：用 contain 保证整张封面都能看到，不被裁掉书名/版次 */
  object-fit: contain;
  padding: 8px;
  box-sizing: border-box;
  transition: transform 0.4s ease;
}

.listing-card:hover .cover img {
  transform: scale(1.02);
}

.cover-fallback {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
  color: #8fb9a4;
}

.cover-fallback .glyph {
  font-size: 20px;
  opacity: 0.75;
}

.cover-fallback .initial {
  font-size: 34px;
  font-weight: 800;
  line-height: 1;
  color: #5d9a7d;
  letter-spacing: 1px;
}

.cond {
  position: absolute;
  top: 8px;
  left: 8px;
  z-index: 1;
  padding: 1px 8px;
  border-radius: 999px;
  font-size: 11px;
  font-weight: 500;
  color: var(--brand);
  background: rgba(255, 255, 255, 0.88);
  backdrop-filter: blur(6px);
  box-shadow: 0 1px 4px rgba(16, 32, 24, 0.12);
}

.set-badge {
  position: absolute;
  right: 8px;
  bottom: 8px;
  z-index: 2;
  padding: 1px 7px;
  border-radius: 999px;
  font-size: 11px;
  font-weight: 600;
  color: #fff;
  background: rgba(16, 32, 24, 0.62);
  backdrop-filter: blur(6px);
}

.sold-mask {
  position: absolute;
  inset: 0;
  display: grid;
  place-items: center;
  background: rgba(20, 28, 24, 0.46);
  color: #fff;
  font-size: 14px;
  font-weight: 600;
  letter-spacing: 2px;
  backdrop-filter: blur(1px);
}

.body {
  padding: 10px 12px 12px;
  display: flex;
  flex-direction: column;
  gap: 6px;
  flex: 1;
}

.title {
  margin: 0;
  font-size: 14px;
  line-height: 1.45;
  font-weight: 600;
  color: var(--ink);
  transition: color 0.15s ease;
  min-height: 40px;
}

.meta {
  display: flex;
  align-items: baseline;
  gap: 6px;
  margin-top: auto;
}

.meta .price {
  font-size: 18px;
  line-height: 1.1;
}

.meta .price small {
  font-size: 12px;
  font-weight: 600;
  margin-right: 1px;
}

.meta .price .per {
  font-size: 11px;
  font-style: normal;
  font-weight: 500;
  color: var(--muted);
  margin-left: 1px;
}

.origin {
  color: var(--muted);
  font-size: 12px;
}

.off {
  margin-left: auto;
  font-size: 11px;
  color: var(--accent);
  background: #fdeee8;
  border-radius: 6px;
  padding: 0 5px;
  line-height: 17px;
}

.foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
  font-size: 12px;
  color: var(--muted);
}

.dorm {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  max-width: 62%;
}

.views {
  flex: none;
}
</style>

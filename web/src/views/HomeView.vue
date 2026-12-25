<template>
  <div class="page home">
    <div class="hero">
      <div class="container">
        <div class="between brand-row">
          <div class="brand">同窗书<span class="brand-dot">·</span><small>校园教材循环</small></div>
          <button class="msg-btn" type="button" @click="go('/notices')">
            <van-icon name="chat-o" size="20" />
            <span v-if="store.isLogin && store.unread" class="badge">{{ badgeText }}</span>
          </button>
        </div>

        <h1 class="greet">{{ greeting }}，{{ store.isLogin ? store.nickname : '同学' }}</h1>
        <button class="school-chip" type="button" @click="openSchools">
          <van-icon name="location-o" size="14" />
          <span class="school-name">{{ school.name || '选择学校' }}</span>
          <em v-if="school.loc?.label">{{ school.loc.label }}</em>
          <van-icon name="arrow-down" size="12" />
        </button>
        <p class="sub">
          <template v-if="store.isLogin">
            <span class="credit-pill">信用分 <strong>{{ store.creditScore }}</strong></span>
            <span v-if="store.verified" class="verify-pill">已认证</span>
            <span v-else class="muted-light">完成学生认证更可信</span>
          </template>
          <template v-else>校内实名交易 · 毕业季把教材传给下一届</template>
        </p>

        <div class="search-pill" role="button" tabindex="0" @click="go('/search')" @keyup.enter="go('/search')">
          <van-icon name="search" size="18" />
          <span>搜课程、书名或 ISBN</span>
          <span class="search-go">找书</span>
        </div>
      </div>
    </div>

    <van-pull-refresh v-model="refreshing" @refresh="onRefresh">
      <div class="container content">
        <nav class="tiles">
          <router-link v-for="t in tiles" :key="t.path" class="tile" :to="t.path">
            <span class="tile-icon" :style="{ background: t.bg, color: t.color }">
              <van-icon :name="t.icon" size="20" />
              <span v-if="t.badge" class="tile-badge">{{ badgeText }}</span>
            </span>
            <span class="tile-text">{{ t.text }}</span>
          </router-link>
        </nav>

        <SectionTitle title="为你推荐" to="/search" more="更多教材" />

        <template v-if="loading">
          <div class="grid-list">
            <div v-for="i in 4" :key="i" class="ghost">
              <div class="skeleton ghost-cover"></div>
              <div class="skeleton ghost-line"></div>
              <div class="skeleton ghost-line short"></div>
            </div>
          </div>
        </template>
        <template v-else-if="recommend.length">
          <div class="grid-list">
            <ListingCard v-for="item in recommend" :key="item.id" :item="item" />
          </div>
        </template>
        <div v-else class="card empty-card">
          <EmptyState :text="failed ? '暂时没能连上图书角，稍后再试试' : '还没有在售教材，去发布第一本吧'" icon="📖">
            <van-button size="small" type="primary" round @click="failed ? loadAll() : go('/publish')">
              {{ failed ? '重新加载' : '去发布' }}
            </van-button>
          </EmptyState>
        </div>

        <SectionTitle title="班级接龙" to="/group-buys" more="全部接龙" />

        <div v-if="groupLoading" class="group-strip">
          <div v-for="i in 2" :key="i" class="skeleton ghost-group"></div>
        </div>
        <div v-else-if="groups.length" class="group-strip">
          <article
            v-for="g in groups"
            :key="g.id"
            class="group-card"
            role="button"
            tabindex="0"
            @click="go(`/group-buys/${g.inviteCode}`)"
            @keyup.enter="go(`/group-buys/${g.inviteCode}`)"
          >
            <div class="between">
              <strong class="clamp-1">{{ g.title || '班级接龙' }}</strong>
              <span class="tag" :class="groupTone(g.status)">{{ groupStatusText(g.status) }}</span>
            </div>
            <p class="muted clamp-1">{{ g.inviteCode ? `邀请码 ${g.inviteCode}` : '班级统一收书' }}</p>
            <div class="progress">
              <i :style="{ width: percent(g) + '%' }"></i>
            </div>
            <div class="between group-foot">
              <span class="muted">{{ g.currentCount || 0 }} / {{ g.targetCount || 0 }} 册</span>
              <span v-if="g.unitPrice" class="price">{{ money(g.unitPrice) }}</span>
            </div>
            <p class="muted deadline">
              <van-icon name="clock-o" /> 截止 {{ shortDate(g.deadline) || '待定' }}
            </p>
          </article>
        </div>
        <div v-else class="card empty-card">
          <EmptyState text="还没有进行中的接龙，发起一个吧" icon="🤝">
            <van-button size="small" round plain type="primary" @click="go('/group-buys')">去看看</van-button>
          </EmptyState>
        </div>
      </div>
    </van-pull-refresh>

    <!-- 多校：切换当前浏览的学校（列表接口按学校过滤） -->
    <van-popup v-model:show="showSchools" position="bottom" round>
      <div class="school-popup">
        <div class="between popup-head">
          <strong>选择学校</strong>
          <div class="popup-actions">
            <button type="button" class="link-btn" :disabled="school.locating" @click="useMyLocation">
              {{ school.locating ? '定位中…' : '使用我的定位' }}
            </button>
            <button type="button" class="link-btn" @click="showSchools = false">关闭</button>
          </div>
        </div>
        <p class="muted popup-tip">
          {{ school.loc?.label === '当前位置' ? '已按你的位置排序' : `当前按「${school.loc?.label || '默认位置'}」计算距离` }}
        </p>

        <!-- 地区筛选：全国 / 省份下拉 / 城市下拉（城市随省份联动，仅含平台已有学校的省市） -->
        <div v-if="provinceOptions.length || cityOptions.length" class="region-filter">
          <button
            type="button"
            class="region-chip"
            :class="{ active: !activeProvince }"
            @click="pickNational"
          >全国</button>
          <select
            class="region-select"
            :class="{ active: !!activeProvince }"
            :value="activeProvince"
            aria-label="选择省份"
            @change="pickProvince($event.target.value)"
          >
            <option value="">省份</option>
            <option v-for="p in provinceOptions" :key="p" :value="p">{{ p }}</option>
          </select>
          <select
            class="region-select"
            :class="{ active: !!activeCity }"
            :value="activeCity"
            aria-label="选择城市"
            :disabled="!activeProvince && cityOptions.length > 0"
            @change="pickCity($event.target.value)"
          >
            <option value="">{{ activeProvince ? '全部城市' : '城市' }}</option>
            <option v-for="c in cityOptions" :key="c" :value="c">{{ c }}</option>
          </select>
        </div>
        <p v-else-if="school.list.length" class="muted popup-tip">暂未维护省份城市信息，展示全部学校</p>

        <div class="school-list">
          <div
            v-for="s in filteredSchools"
            :key="s.id"
            class="school-item"
            :class="{ active: s.id === school.id }"
          >
            <div class="school-row">
              <button type="button" class="school-main" @click="chooseSchool(s)">
                <strong>{{ s.name }}</strong>
                <small class="muted">{{ [s.province, s.city, s.district].filter(Boolean).join(' · ') }}</small>
                <span v-if="s.batch || s.level || s.studentNum" class="school-badges">
                  <em v-if="s.batch">{{ s.batch }}</em>
                  <em v-if="s.level">{{ s.level }}</em>
                  <em v-if="s.studentNum">学生 {{ formatStudentNum(s.studentNum) }} 人</em>
                </span>
                <span v-if="schoolTags(s).length" class="school-tags">
                  <em v-for="t in schoolTags(s)" :key="t">{{ t }}</em>
                </span>
              </button>
              <span class="school-meta">
                <em v-if="s.distanceKm != null">{{ s.distanceKm }} km</em>
                <van-icon v-if="s.id === school.id" name="success" />
                <button type="button" class="detail-btn" @click="toggleDetail(s)">
                  {{ expandedId === s.id ? '收起' : '详情' }}
                </button>
              </span>
            </div>
            <div v-if="expandedId === s.id" class="school-detail">
              <div v-if="s.intro" class="rich-intro">
                <span>学校介绍</span>
                <!-- 后端 RichTextSanitizer 已过滤脚本/事件属性，仅保留白名单标签 -->
                <div class="rich-html" v-html="s.intro"></div>
              </div>
              <p v-if="s.president"><span>校长</span>{{ s.president }}</p>
              <p v-if="s.address"><span>地址</span>{{ s.address }}</p>
              <p v-if="!s.intro && !s.president && !s.address" class="muted">学校暂未补充介绍、校长与地址信息</p>
            </div>
          </div>
          <p v-if="!school.list.length" class="muted popup-tip">附近暂时没有入驻学校</p>
          <p v-else-if="!filteredSchools.length" class="muted popup-tip">当前筛选条件下暂时没有入驻学校</p>
        </div>
      </div>
    </van-popup>
  </div>
</template>

<script setup>
import { computed, onActivated, onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { showToast } from 'vant'
import { catalogApi, groupBuyApi } from '@/api'
import { useUserStore } from '@/store/user'
import { useSchoolStore } from '@/store/school'
import { money, shortDate } from '@/utils/format'
import ListingCard from '@/components/ListingCard.vue'
import EmptyState from '@/components/EmptyState.vue'
import SectionTitle from '@/components/SectionTitle.vue'

defineOptions({ name: 'HomeView' })

const router = useRouter()
const store = useUserStore()
const school = useSchoolStore()
const showSchools = ref(false)
/** 地区筛选：activeProvince 为空表示全国；城市随省份联动（仅取平台已有学校的省市） */
const activeProvince = ref('')
const activeCity = ref('')
/** 用户是否手动选过地区；手动选「全国」后不再被当前学校默认值覆盖 */
const regionTouched = ref(false)
/** 展开学校详情的学校 id */
const expandedId = ref(null)

// 省份选项：按学校列表 province 去重，保留首次出现顺序
const provinceOptions = computed(() => {
  const list = []
  for (const s of school.list || []) {
    const p = (s?.province || '').trim()
    if (p && !list.includes(p)) list.push(p)
  }
  return list
})

// 城市选项：仅当前选中省份下有学校的城市；未选省份时为空
const cityOptions = computed(() => {
  if (!activeProvince.value) return []
  const list = []
  for (const s of school.list || []) {
    if ((s?.province || '').trim() !== activeProvince.value) continue
    const c = (s?.city || '').trim()
    if (c && !list.includes(c)) list.push(c)
  }
  return list
})

const filteredSchools = computed(() => {
  const all = school.list || []
  const p = activeProvince.value
  const c = activeCity.value
  if (!p) return all
  return all.filter((s) => {
    if ((s?.province || '').trim() !== p) return false
    if (!c) return true
    return (s?.city || '').trim() === c
  })
})

// 学校列表加载后默认定位到当前学校所在省市；用户已手动选过则不覆盖
watch(
  () => school.list,
  (list) => {
    if (!Array.isArray(list) || !list.length) return
    if (regionTouched.value) return
    const cur = list.find((s) => s.id === school.id) || list[0]
    if (!cur) return
    const curProvince = (cur.province || '').trim()
    activeProvince.value = curProvince
    activeCity.value = curProvince ? (cur.city || '').trim() : ''
  },
  { immediate: true }
)

function pickNational() {
  regionTouched.value = true
  activeProvince.value = ''
  activeCity.value = ''
  expandedId.value = null
}

function pickProvince(province) {
  regionTouched.value = true
  activeProvince.value = province || ''
  activeCity.value = ''
  expandedId.value = null
}

function pickCity(city) {
  regionTouched.value = true
  activeCity.value = city || ''
  expandedId.value = null
}

function toggleDetail(s) {
  expandedId.value = expandedId.value === s.id ? null : s.id
}

/** 学校标签后端可能是字符串（逗号/顿号分隔）或数组，这里统一成数组 */
function schoolTags(s) {
  const raw = s?.tags
  if (Array.isArray(raw)) return raw.map((t) => String(t).trim()).filter(Boolean)
  if (typeof raw === 'string') {
    return raw
      .split(/[,，、;；\s]+/)
      .map((t) => t.trim())
      .filter(Boolean)
  }
  return []
}

function formatStudentNum(n) {
  const num = Number(n)
  if (!Number.isFinite(num) || num <= 0) return ''
  if (num >= 10000) {
    const w = (num / 10000).toFixed(1).replace(/\.0$/, '')
    return `${w} 万`
  }
  return String(Math.round(num))
}

function openSchools() {
  showSchools.value = true
  expandedId.value = null
  if (!school.list.length) school.load()
}

function chooseSchool(s) {
  if (s.id !== school.id) {
    school.select(s, true)
    showToast(`已切换到 ${s.name}`)
    loadRecommend()
  }
  showSchools.value = false
}

async function useMyLocation() {
  const ok = await school.locate()
  if (!ok) {
    showToast('定位失败，可手动选择学校')
    return
  }
  showToast('已按当前位置排序')
}

const recommend = ref([])
const groups = ref([])
const loading = ref(true)
const groupLoading = ref(true)
const refreshing = ref(false)
const failed = ref(false)

const greeting = computed(() => {
  const h = new Date().getHours()
  if (h < 6) return '夜深了'
  if (h < 11) return '早上好'
  if (h < 14) return '中午好'
  if (h < 18) return '下午好'
  return '晚上好'
})

const badgeText = computed(() => (store.unread > 99 ? '99+' : String(store.unread)))

const tiles = computed(() => [
  { text: '找书', path: '/search', icon: 'search', bg: 'var(--brand-weak)', color: 'var(--brand)' },
  { text: '按学院找', path: '/find', icon: 'cluster-o', bg: '#eef3ff', color: '#3b6fd4' },
  { text: '发布', path: '/publish', icon: 'plus', bg: '#fff1ec', color: '#e6532f' },
  { text: '接龙', path: '/group-buys', icon: 'friends-o', bg: '#eef3ff', color: '#3b6fd4' },
  { text: '自提点', path: '/pickup', icon: 'location-o', bg: '#f3eefe', color: '#7a4fd0' },
  { text: '收藏', path: '/favorites', icon: 'star-o', bg: '#fff7e6', color: '#b26a00' },
  { text: '求购', path: '/wants', icon: 'gift-o', bg: '#e8f6ef', color: '#1f7a4d' },
  { text: '榜单', path: '/rankings', icon: 'chart-trending-o', bg: '#fdeff1', color: '#b23a5b' },
  {
    text: '消息',
    path: '/notices',
    icon: 'chat-o',
    bg: 'var(--brand-weak)',
    color: 'var(--brand)',
    badge: store.isLogin && store.unread > 0
  }
])

// 后端列表里的品相字段叫 conditionLevel，卡片组件读的是 condition，这里做一次适配
const decorate = (item) => ({ ...item, condition: item.conditionLevel || item.condition })

const recordsOf = (res) => (Array.isArray(res) ? res : res?.records || [])

function groupStatusText(s) {
  return { OPEN: '进行中', DONE: '已成团', CLOSED: '已关闭' }[s] || s || '未知'
}

function groupTone(s) {
  if (s === 'CLOSED') return 'muted'
  if (s === 'DONE') return 'warn'
  return ''
}

function percent(g) {
  const target = Number(g.targetCount) || 0
  if (!target) return 0
  return Math.min(100, Math.round(((Number(g.currentCount) || 0) / target) * 100))
}

function go(path) {
  router.push(path)
}

async function loadRecommend() {
  loading.value = true
  try {
    const res = await catalogApi.recommend(8)
    recommend.value = recordsOf(res).map(decorate)
  } catch {
    // 网络层已经 toast 过，这里只负责降级为空态，避免白屏
    recommend.value = []
    failed.value = true
  } finally {
    loading.value = false
  }
}

async function loadGroups() {
  groupLoading.value = true
  try {
    // 后端接龙状态用 OPEN，不是任务描述里的 ACTIVE；传 ACTIVE 会过滤掉全部数据
    const res = await groupBuyApi.list({ status: 'OPEN', page: 1, size: 3 })
    groups.value = recordsOf(res)
  } catch {
    groups.value = []
  } finally {
    groupLoading.value = false
  }
}

async function loadAll() {
  failed.value = false
  await Promise.allSettled([loadRecommend(), loadGroups()])
}

async function onRefresh() {
  await loadAll()
  if (store.isLogin) await store.refreshUnread()
  refreshing.value = false
}

let activatedOnce = false
onMounted(async () => {
  // 先确定当前学校，列表请求才能带上 schoolId
  await school.load()
  loadAll()
  if (store.isLogin) store.refreshUnread()
})
onActivated(() => {
  // 首次挂载时 activated 与 mounted 同时触发，跳过以免重复请求
  if (!activatedOnce) {
    activatedOnce = true
    return
  }
  if (store.isLogin) store.refreshUnread()
})
</script>

<style scoped>
.home {
  background: var(--bg);
}

/* 顶部：深绿渐变 + 两圈柔光，压住大面积纯色 */
.hero {
  position: relative;
  padding: 18px 0 42px;
  background:
    radial-gradient(120% 80% at 88% -10%, rgba(255, 255, 255, 0.26) 0%, rgba(255, 255, 255, 0) 55%),
    radial-gradient(90% 70% at 0% 110%, rgba(9, 62, 42, 0.45) 0%, rgba(9, 62, 42, 0) 60%),
    linear-gradient(160deg, #1f6a4d 0%, #2c7d5c 55%, #46a17a 100%);
  color: #fff;
  border-radius: 0 0 26px 26px;
  overflow: hidden;
}
.hero::before,
.hero::after {
  content: '';
  position: absolute;
  border-radius: 50%;
  border: 1px solid rgba(255, 255, 255, 0.14);
  pointer-events: none;
}
.hero::before {
  width: 220px;
  height: 220px;
  right: -70px;
  top: -90px;
}
.hero::after {
  width: 140px;
  height: 140px;
  right: 24px;
  top: 30px;
  border-color: rgba(255, 255, 255, 0.1);
}
.brand-row {
  align-items: center;
}
.brand {
  font-size: 19px;
  font-weight: 800;
  letter-spacing: 1px;
  display: flex;
  align-items: baseline;
}
.brand small {
  font-size: 11px;
  font-weight: 400;
  opacity: 0.72;
  margin-left: 6px;
  letter-spacing: 0.4px;
}
.brand-dot {
  margin: 0 3px;
  opacity: 0.55;
}
.msg-btn {
  position: relative;
  border: 1px solid rgba(255, 255, 255, 0.22);
  background: rgba(255, 255, 255, 0.14);
  color: #fff;
  width: 38px;
  height: 38px;
  border-radius: 50%;
  display: grid;
  place-items: center;
  cursor: pointer;
  backdrop-filter: blur(6px);
  transition: background 0.15s ease;
}
.msg-btn:hover {
  background: rgba(255, 255, 255, 0.24);
}
.badge {
  position: absolute;
  top: -3px;
  right: -3px;
  min-width: 17px;
  height: 17px;
  padding: 0 4px;
  border-radius: 999px;
  background: var(--accent);
  color: #fff;
  font-size: 10px;
  line-height: 17px;
  text-align: center;
  box-shadow: 0 0 0 2px rgba(31, 106, 77, 0.6);
}
.greet {
  margin: 16px 0 6px;
  font-size: 25px;
  line-height: 1.28;
  font-weight: 800;
  letter-spacing: 0.3px;
}
.sub {
  margin: 0 0 16px;
  font-size: 13px;
  opacity: 0.92;
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}
.credit-pill {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 2px 10px;
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.18);
  border: 1px solid rgba(255, 255, 255, 0.16);
  font-size: 12px;
}
.credit-pill strong {
  font-size: 14px;
  font-weight: 700;
  font-variant-numeric: tabular-nums;
}
.verify-pill {
  font-size: 12px;
  padding: 1px 9px;
  border-radius: 999px;
  background: #fff;
  color: var(--brand);
  font-weight: 600;
}
.muted-light {
  color: rgba(255, 255, 255, 0.72);
  font-size: 12px;
}
.search-pill {
  display: flex;
  align-items: center;
  gap: 8px;
  height: 46px;
  padding: 0 6px 0 14px;
  border-radius: 999px;
  background: #fff;
  color: var(--muted);
  font-size: 14px;
  cursor: pointer;
  box-shadow: 0 10px 24px -14px rgba(6, 34, 23, 0.8);
  transition: box-shadow 0.2s ease, transform 0.15s ease;
}
.search-pill:hover {
  box-shadow: 0 14px 30px -14px rgba(6, 34, 23, 0.85);
}
.search-pill span:nth-child(2) {
  flex: 1;
}
.search-go {
  background: linear-gradient(135deg, var(--brand-2), var(--brand));
  color: #fff;
  font-size: 13px;
  font-weight: 600;
  padding: 7px 16px;
  border-radius: 999px;
}
.content {
  min-height: 50vh;
  padding-bottom: 16px;
}

/* 入口磁贴要压在 hero 底边上，pull-refresh 默认 overflow:hidden 会把它裁掉 */
.home :deep(.van-pull-refresh),
.home :deep(.van-pull-refresh__track) {
  overflow: visible;
}

/* 下拉提示条只是提示，不能拦截点击：它绝对定位在内容顶端，会盖住 hero 里的搜索框 */
.home :deep(.van-pull-refresh__head) {
  pointer-events: none;
}

/* 入口磁贴：做成浮起在白底上的卡片，压住 hero 底边 */
.tiles {
  position: relative;
  z-index: 1;
  margin: -26px 0 4px;
  padding: 14px 8px 10px;
  display: grid;
  grid-template-columns: repeat(8, minmax(0, 1fr));
  gap: 4px;
  background: var(--card);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-lg);
}
.tile {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 7px;
  padding: 6px 0 4px;
  border-radius: 14px;
  transition: background 0.15s ease;
}
.tile:hover {
  background: rgba(31, 106, 77, 0.05);
}
.tile:active {
  background: rgba(31, 106, 77, 0.09);
}
.tile-icon {
  position: relative;
  width: 44px;
  height: 44px;
  border-radius: 14px;
  display: grid;
  place-items: center;
  box-shadow: inset 0 0 0 1px rgba(16, 32, 24, 0.04);
}
.tile-badge {
  position: absolute;
  top: -5px;
  right: -4px;
  min-width: 16px;
  height: 16px;
  padding: 0 4px;
  border-radius: 999px;
  background: var(--accent);
  color: #fff;
  font-size: 10px;
  line-height: 16px;
  text-align: center;
}
.tile-text {
  font-size: 12px;
  color: var(--ink-2);
  font-weight: 500;
}
.ghost {
  background: var(--card);
  border-radius: var(--radius-lg);
  padding-bottom: 12px;
  overflow: hidden;
}
.ghost-cover {
  aspect-ratio: 3 / 2;
  border-radius: 0;
}
.ghost-line {
  height: 12px;
  margin: 10px 12px 0;
}
.ghost-line.short {
  width: 50%;
}
.ghost-group {
  min-width: 250px;
  height: 132px;
  border-radius: var(--radius-lg);
}
.empty-card {
  padding: 0;
}
.empty-card :deep(.empty) {
  padding: 30px 16px;
}
.group-strip {
  display: flex;
  gap: 12px;
  overflow-x: auto;
  padding: 2px 2px 8px;
  scroll-snap-type: x mandatory;
  -webkit-overflow-scrolling: touch;
}
.group-card {
  flex: 0 0 250px;
  scroll-snap-align: start;
  background: var(--card);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow);
  padding: 14px;
  cursor: pointer;
  transition: transform 0.18s ease, box-shadow 0.18s ease;
}
.group-card:hover {
  transform: translateY(-2px);
  box-shadow: var(--shadow-lg);
}
.group-card .progress {
  margin: 10px 0 6px;
}
.progress {
  height: 8px;
  border-radius: 999px;
  background: #eef1ee;
  overflow: hidden;
}
.progress i {
  display: block;
  height: 100%;
  border-radius: 999px;
  background: linear-gradient(90deg, #7ec3a1, var(--brand));
  transition: width 0.3s ease;
}
.group-foot {
  font-size: 12px;
}
.deadline {
  margin: 8px 0 0;
  display: flex;
  align-items: center;
  gap: 4px;
  font-size: 12px;
}
@media (max-width: 520px) {
  .tiles {
    grid-template-columns: repeat(4, minmax(0, 1fr));
    row-gap: 10px;
    padding: 12px 6px;
  }
  .greet {
    font-size: 22px;
  }
}

.school-chip {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  margin-top: 10px;
  padding: 5px 12px;
  border-radius: 999px;
  border: 1px solid rgba(255, 255, 255, 0.32);
  background: rgba(255, 255, 255, 0.14);
  color: #fff;
  font-size: 12px;
  cursor: pointer;
}
.school-chip .school-name {
  font-weight: 600;
  max-width: 190px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.school-chip em {
  font-style: normal;
  color: rgba(255, 255, 255, 0.75);
}
.school-popup {
  padding: 16px 16px calc(16px + env(safe-area-inset-bottom));
  max-height: 74vh;
  overflow-y: auto;
}
.popup-head strong {
  font-size: 16px;
}
.popup-actions {
  display: flex;
  gap: 12px;
}
.link-btn {
  border: 0;
  background: none;
  color: var(--brand);
  font-size: 13px;
  padding: 2px;
  cursor: pointer;
}
.link-btn:disabled {
  color: var(--muted);
}
.popup-tip {
  margin: 6px 0 10px;
  font-size: 12px;
}
.region-filter {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 2px 0 10px;
}
.region-chip {
  flex: none;
  border: 1px solid var(--line);
  background: #fff;
  color: var(--ink-2);
  font-size: 12px;
  padding: 5px 12px;
  border-radius: 999px;
  cursor: pointer;
}
.region-chip.active {
  border-color: var(--brand);
  color: var(--brand);
  background: var(--brand-weak);
  font-weight: 600;
}
.region-select {
  flex: 1;
  min-width: 0;
  height: 30px;
  border: 1px solid var(--line);
  border-radius: 999px;
  background: #fff;
  color: var(--ink-2);
  font-size: 12px;
  padding: 0 22px 0 10px;
  appearance: none;
  -webkit-appearance: none;
  background-image: linear-gradient(45deg, transparent 50%, var(--muted) 50%), linear-gradient(135deg, var(--muted) 50%, transparent 50%);
  background-position: calc(100% - 12px) 12px, calc(100% - 8px) 12px;
  background-size: 4px 4px, 4px 4px;
  background-repeat: no-repeat;
}
.region-select.active {
  border-color: var(--brand);
  color: var(--brand);
  background-color: var(--brand-weak);
  font-weight: 600;
}
.region-select:disabled {
  opacity: 0.55;
}
.school-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.school-item {
  padding: 12px;
  border-radius: 12px;
  border: 1px solid var(--line);
  background: #fff;
}
.school-item.active {
  border-color: var(--brand);
  background: var(--brand-weak);
}
.school-row {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 10px;
}
.school-main {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 3px;
  min-width: 0;
  padding: 0;
  border: 0;
  background: none;
  text-align: left;
  cursor: pointer;
  color: inherit;
  font: inherit;
}
.school-main strong {
  font-size: 14px;
}
.school-main small {
  font-size: 12px;
}
.school-badges,
.school-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
  margin-top: 2px;
}
.school-badges em {
  font-style: normal;
  font-size: 10px;
  line-height: 1.6;
  padding: 0 6px;
  border-radius: 6px;
  background: #f2f7f3;
  color: #4a6b58;
}
.school-tags em {
  font-style: normal;
  font-size: 10px;
  line-height: 1.6;
  padding: 0 6px;
  border-radius: 999px;
  background: #eef3ff;
  color: #3b6fd4;
}
.school-meta {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 4px;
  color: var(--brand);
  font-size: 12px;
  flex: none;
}
.school-meta em {
  font-style: normal;
  color: var(--muted);
}
.detail-btn {
  border: 1px solid var(--line);
  background: #fff;
  color: var(--brand);
  font-size: 11px;
  padding: 2px 8px;
  border-radius: 999px;
  cursor: pointer;
  white-space: nowrap;
}
.school-detail {
  margin-top: 10px;
  padding-top: 10px;
  border-top: 1px dashed var(--line);
  font-size: 12px;
  line-height: 1.6;
  color: var(--ink-2);
  word-break: break-word;
}
.school-detail p {
  margin: 0 0 6px;
  white-space: pre-wrap;
}
.school-detail p:last-child {
  margin-bottom: 0;
}
.school-detail p > span {
  display: inline-block;
  margin-right: 6px;
  color: var(--muted);
  font-size: 11px;
}
.rich-intro {
  margin: 0 0 6px;
}
.rich-intro > span {
  display: inline-block;
  margin-right: 6px;
  color: var(--muted);
  font-size: 11px;
  vertical-align: top;
}
.rich-html {
  display: inline-block;
  max-width: 100%;
  white-space: normal;
  word-break: break-word;
}
.rich-html img {
  display: block;
  max-width: 100%;
  height: auto;
  border-radius: 8px;
  margin: 6px 0;
}
.rich-html p {
  margin: 0 0 4px;
  white-space: pre-wrap;
}
.rich-html a {
  color: var(--brand);
  text-decoration: underline;
}</style>
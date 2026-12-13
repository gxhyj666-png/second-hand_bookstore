<template>
  <div class="page messages-page">
    <header class="messages-head">
      <div class="between">
        <div>
          <h1>消息</h1>
          <p class="muted">私信与系统通知，按时间倒序排在一起</p>
        </div>
        <button
          class="read-all"
          type="button"
          :class="{ disabled: !noticeUnread || markingAll }"
          @click="readAll"
        >
          {{ markingAll ? '处理中' : '通知全部已读' }}
        </button>
      </div>

      <div class="status-row">
        <button
          v-for="t in TABS"
          :key="t.value"
          type="button"
          class="chip"
          :class="{ active: tab === t.value }"
          @click="switchTab(t.value)"
        >
          {{ t.text }}
          <em v-if="t.value === 'chat' && store.msgUnread" class="chip-num">{{ shortNum(store.msgUnread) }}</em>
          <em v-else-if="t.value === 'notice' && store.unread" class="chip-num">{{ shortNum(store.unread) }}</em>
        </button>
      </div>
    </header>

    <div class="container">
      <van-pull-refresh v-model="refreshing" @refresh="onRefresh">
        <van-list
          v-model:loading="loading"
          :finished="finished"
          :finished-text="visible.length ? '没有更多消息了' : ''"
          :immediate-check="false"
          @load="loadMore"
        >
          <ListSkeleton v-if="loading && !loadedOnce && !visible.length" variant="row" compact :rows="4" />

          <button
            v-for="item in visible"
            :key="item.key"
            type="button"
            class="msg-card card"
            :class="{ unread: item.unread > 0 }"
            @click="open(item)"
          >
            <div class="avatar" :class="item.kind">
              <img v-if="item.kind === 'chat' && item.cover" :src="item.cover" alt="" @error="onImgError" />
              <van-icon v-else :name="item.kind === 'chat' ? 'chat-o' : 'volume-o'" size="20" />
            </div>

            <div class="msg-main">
              <div class="between">
                <strong class="name clamp-1">{{ item.title }}</strong>
                <span class="muted time">{{ relTime(item.time) }}</span>
              </div>
              <p v-if="item.kind === 'chat'" class="book clamp-1">
                <van-icon name="bookmark-o" /> {{ item.subtitle || '关联教材' }}
              </p>
              <p class="snippet clamp-2">{{ item.snippet || (item.kind === 'chat' ? '还没有消息，打个招呼吧' : '暂无内容') }}</p>
            </div>

            <span v-if="item.unread > 0" class="unread-badge">{{ shortNum(item.unread) }}</span>
          </button>

          <EmptyState
            v-if="loadedOnce && !visible.length"
            :text="loadError || emptyText"
            icon="💬"
          >
            <van-button v-if="loadError" size="small" round type="primary" @click="reload">重新加载</van-button>
            <van-button
              v-else-if="tab !== 'notice'"
              size="small"
              round
              plain
              type="primary"
              @click="router.push('/search')"
            >
              去找书
            </van-button>
          </EmptyState>
        </van-list>
      </van-pull-refresh>
    </div>

    <van-popup v-model:show="detailShow" position="bottom" round :style="{ maxHeight: '70%' }">
      <div class="detail-popup">
        <div class="between detail-head">
          <strong>{{ current?.title || '消息详情' }}</strong>
          <van-icon name="cross" size="18" @click="detailShow = false" />
        </div>
        <p class="muted detail-time">{{ shortDate(current?.createdAt) }}</p>
        <div class="detail-body">{{ current?.content || '暂无内容' }}</div>
        <div class="detail-foot">
          <van-button block round plain type="primary" @click="detailShow = false">知道了</van-button>
        </div>
      </div>
    </van-popup>
  </div>
</template>

<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { showToast } from 'vant'
import { conversationApi, noticeApi } from '@/api'
import { relTime, shortDate } from '@/utils/format'
import { useUserStore } from '@/store/user'
import EmptyState from '@/components/EmptyState.vue'
import ListSkeleton from '@/components/ListSkeleton.vue'

const route = useRoute()
const router = useRouter()
const store = useUserStore()

const PAGE_SIZE = 20
const TABS = [
  { text: '全部', value: 'all' },
  { text: '私信', value: 'chat' },
  { text: '消息通知', value: 'notice' }
]

const tab = ref(normalizeTab(route.query.tab))
const convRows = ref([])
const notices = ref([])
const convPage = ref(0)
const noticePage = ref(0)
const convDone = ref(false)
const noticeDone = ref(false)
const loading = ref(false)
const finished = ref(false)
const refreshing = ref(false)
const loadedOnce = ref(false)
const loadError = ref('')
const markingAll = ref(false)

const detailShow = ref(false)
const current = ref(null)

const recordsOf = (res) => (Array.isArray(res) ? res : res?.records || [])
const shortNum = (n) => (Number(n) > 99 ? '99+' : String(Number(n) || 0))
const timeValue = (v) => {
  const t = new Date(String(v ?? '').replace(' ', 'T')).getTime()
  return Number.isNaN(t) ? 0 : t
}

function normalizeTab(v) {
  return v === 'chat' || v === 'notice' ? v : 'all'
}

function normalizeConv(row) {
  // 后端返回 { conversation: {...}, listingTitle, listingCover, otherName, unread }
  const c = row?.conversation || row || {}
  const isBuyer = Number(c.buyerId) === Number(store.userId)
  return {
    kind: 'chat',
    id: c.id,
    key: `c-${c.id}`,
    title: row?.otherName || c.otherName || '同校同学',
    subtitle: row?.listingTitle || c.listingTitle || '',
    snippet: c.lastMessage || '',
    cover: row?.listingCover || c.listingCover || '',
    time: c.lastAt || c.updatedAt || c.createdAt,
    unread: Number(row?.unread ?? (isBuyer ? c.buyerUnread : c.sellerUnread) ?? 0),
    listingId: c.listingId,
    convId: c.id
  }
}

function normalizeNotice(n) {
  return {
    kind: 'notice',
    id: n.id,
    key: `n-${n.id}`,
    title: n.title || '系统通知',
    subtitle: '',
    snippet: n.content || '',
    cover: '',
    time: n.createdAt,
    unread: Number(n.readFlag) === 0 ? 1 : 0,
    raw: n
  }
}

/** 私信与通知合并成一条时间线：新的在上、旧的在下 */
const merged = computed(() => {
  const list = [...convRows.value, ...notices.value]
  return list.sort((a, b) => timeValue(b.time) - timeValue(a.time))
})

const visible = computed(() => {
  if (tab.value === 'chat') return merged.value.filter((i) => i.kind === 'chat')
  if (tab.value === 'notice') return merged.value.filter((i) => i.kind === 'notice')
  return merged.value
})

const noticeUnread = computed(() => notices.value.filter((n) => n.unread > 0).length)
const emptyText = computed(() => {
  if (tab.value === 'chat') return '还没有私信，去教材详情页点「聊一聊」开始吧'
  if (tab.value === 'notice') return '暂时没有消息通知'
  return '还没有任何消息'
})

async function fetchMore() {
  if (loading.value) return
  if (convDone.value && noticeDone.value) {
    finished.value = true
    return
  }
  loading.value = true
  try {
    const jobs = []
    if (!convDone.value) {
      jobs.push(
        conversationApi.list({ page: convPage.value + 1, size: PAGE_SIZE }).then((res) => {
          const rows = recordsOf(res)
          convRows.value = convRows.value.concat(rows.map(normalizeConv).filter((c) => c.id))
          convPage.value += 1
          if (rows.length < PAGE_SIZE) convDone.value = true
        })
      )
    }
    if (!noticeDone.value) {
      jobs.push(
        noticeApi.page({ page: noticePage.value + 1, size: PAGE_SIZE }).then((res) => {
          const rows = recordsOf(res)
          notices.value = notices.value.concat(rows.map(normalizeNotice))
          noticePage.value += 1
          if (rows.length < PAGE_SIZE) noticeDone.value = true
        })
      )
    }
    await Promise.all(jobs)
    loadedOnce.value = true
    loadError.value = ''
  } catch {
    loadError.value = '消息加载失败，请稍后重试'
    convDone.value = true
    noticeDone.value = true
    loadedOnce.value = true
  } finally {
    loading.value = false
    refreshing.value = false
    finished.value = convDone.value && noticeDone.value
  }
}

function loadMore() {
  fetchMore()
}

function reset() {
  convRows.value = []
  notices.value = []
  convPage.value = 0
  noticePage.value = 0
  convDone.value = false
  noticeDone.value = false
  loadedOnce.value = false
  finished.value = false
  loadError.value = ''
}

function reload() {
  reset()
  fetchMore()
}

function onRefresh() {
  reset()
  store.refreshBadges()
  store.refreshUnread()
  fetchMore()
}

function switchTab(value) {
  if (tab.value === value) return
  tab.value = value
  router.replace({ path: '/messages', query: value === 'all' ? {} : { tab: value } })
}

async function open(item) {
  if (item.kind === 'chat') {
    router.push({
      path: `/chat/${item.convId}`,
      query: { listingId: item.listingId, title: item.subtitle, name: item.title }
    })
    return
  }
  current.value = item.raw
  detailShow.value = true
  if (item.unread === 0) return
  try {
    await noticeApi.read(item.id)
    item.raw.readFlag = 1
    item.unread = 0
    store.refreshUnread()
    store.refreshBadges()
  } catch {
    // 已读标记失败不阻塞阅读
  }
}

async function readAll() {
  if (!noticeUnread.value || markingAll.value) return
  markingAll.value = true
  try {
    await noticeApi.readAll()
    notices.value.forEach((n) => {
      n.unread = 0
      if (n.raw) n.raw.readFlag = 1
    })
    store.refreshUnread()
    store.refreshBadges()
    showToast('已全部标记为已读')
  } catch {
    // 请求层已经提示
  } finally {
    markingAll.value = false
  }
}

function onImgError(e) {
  e.target.style.visibility = 'hidden'
}

watch(
  () => route.query.tab,
  (v) => {
    const next = normalizeTab(v)
    if (next !== tab.value) tab.value = next
  }
)

onMounted(() => {
  store.refreshBadges()
  fetchMore()
})
</script>

<style scoped>
.messages-page {
  background: var(--bg);
}
.messages-head {
  background: linear-gradient(180deg, #fff 0%, #fbfcfb 100%);
  padding: 20px 16px 4px;
  border-bottom: 1px solid var(--line);
  box-shadow: 0 8px 20px -22px rgba(16, 32, 24, 0.55);
}
.messages-head h1 {
  margin: 0 0 4px;
  font-size: 22px;
  font-weight: 800;
}
.messages-head p {
  margin: 0;
  font-size: 12px;
}
.read-all {
  flex: none;
  border: 0;
  background: transparent;
  color: var(--brand);
  font-size: 13px;
  cursor: pointer;
  padding: 6px 0;
}
.read-all.disabled {
  color: var(--muted);
  cursor: default;
}
.status-row {
  display: flex;
  gap: 8px;
  overflow-x: auto;
  padding: 12px 0;
}
.chip {
  flex: none;
  display: inline-flex;
  align-items: center;
  gap: 5px;
  border: 1px solid var(--line);
  background: #fff;
  color: var(--ink-2);
  border-radius: 999px;
  padding: 6px 14px;
  font-size: 13px;
  cursor: pointer;
  box-shadow: 0 1px 2px rgba(16, 32, 24, 0.04);
  transition: all 0.15s ease;
}
.chip:hover {
  border-color: rgba(31, 106, 77, 0.4);
}
.chip.active {
  border-color: transparent;
  background: linear-gradient(135deg, var(--brand-2), var(--brand));
  color: #fff;
  box-shadow: 0 6px 14px -8px rgba(31, 106, 77, 0.9);
}
.chip-num {
  min-width: 16px;
  height: 16px;
  padding: 0 5px;
  border-radius: 999px;
  background: var(--accent);
  color: #fff;
  font-size: 10px;
  line-height: 16px;
  text-align: center;
  font-style: normal;
}
.msg-card {
  width: 100%;
  display: flex;
  align-items: flex-start;
  gap: 12px;
  text-align: left;
  border: 0;
  cursor: pointer;
  position: relative;
  margin-bottom: 10px;
  box-shadow: var(--shadow);
  transition: transform 0.16s ease, box-shadow 0.16s ease;
}
.msg-card:hover {
  transform: translateY(-1px);
  box-shadow: var(--shadow-lg);
}
.msg-card.unread {
  border-left: 3px solid var(--accent);
}
.avatar {
  width: 44px;
  height: 44px;
  border-radius: 50%;
  overflow: hidden;
  flex: none;
  display: grid;
  place-items: center;
  background: var(--brand-weak);
  color: var(--brand);
}
.avatar.notice {
  border-radius: 14px;
  background: #fff6e8;
  color: #c8842a;
}
.avatar img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}
.msg-main {
  flex: 1;
  min-width: 0;
}
.name {
  font-size: 15px;
  max-width: 62%;
}
.time {
  font-size: 11px;
  flex: none;
}
.book {
  margin: 5px 0 0;
  font-size: 12px;
  color: var(--brand);
  display: flex;
  align-items: center;
  gap: 3px;
}
.snippet {
  margin: 4px 0 0;
  font-size: 12px;
  color: var(--muted);
}
.unread-badge {
  position: absolute;
  right: 12px;
  bottom: 12px;
  min-width: 17px;
  height: 17px;
  padding: 0 5px;
  border-radius: 999px;
  background: var(--accent);
  color: #fff;
  font-size: 10px;
  line-height: 17px;
  text-align: center;
}
.detail-popup {
  padding: 16px;
}
.detail-head {
  font-size: 16px;
}
.detail-time {
  margin: 6px 0 12px;
  font-size: 12px;
}
.detail-body {
  font-size: 14px;
  line-height: 1.7;
  white-space: pre-wrap;
  color: var(--ink);
  max-height: 50vh;
  overflow-y: auto;
}
.detail-foot {
  margin-top: 16px;
}
</style>

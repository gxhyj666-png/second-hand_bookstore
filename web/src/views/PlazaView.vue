<template>
  <div class="plaza-page">
    <header class="plaza-top">
      <div class="top-row">
        <button class="icon-btn" type="button" aria-label="返回" @click="goBack">
          <van-icon name="arrow-left" size="20" />
        </button>
        <div class="top-title">
          <strong>校园广场</strong>
          <small>各校频道 · 学习与校园生活</small>
        </div>
        <button class="discover-btn" type="button" @click="openDiscover">
          <van-icon name="apps-o" size="14" />
          <span>发现频道</span>
        </button>
      </div>

      <div class="channel-tabs">
        <button
          v-for="c in channels"
          :key="c.id"
          type="button"
          class="channel-tab"
          :class="{ active: isActive(c) }"
          @click="selectChannel(c)"
        >
          <van-icon v-if="c.type === 'PUBLIC'" name="fire-o" size="13" />
          <span class="tab-label">{{ channelLabel(c) }}</span>
        </button>
        <button type="button" class="channel-tab add-tab" @click="openDiscover">
          <van-icon name="plus" size="12" />
          <span>加入频道</span>
        </button>
      </div>
    </header>

    <div class="plaza-body">
      <p class="channel-intro">{{ currentIntro }}</p>

      <van-pull-refresh v-model="refreshing" @refresh="onRefresh">
        <div v-if="loading && !posts.length" class="post-list">
          <div v-for="i in 3" :key="i" class="post-card skeleton-card">
            <div class="skeleton sk-line short"></div>
            <div class="skeleton sk-line"></div>
            <div class="skeleton sk-line"></div>
          </div>
        </div>

        <div v-else-if="posts.length" class="post-list">
          <article v-for="p in posts" :key="p.id" class="post-card">
            <div class="post-head">
              <div class="avatar">
                <img v-if="mediaUrl(p.authorAvatar)" :src="mediaUrl(p.authorAvatar)" alt="" />
                <span v-else>{{ initial(p.authorNickname) }}</span>
              </div>
              <div class="author-main">
                <div class="author-line">
                  <strong class="author-name">{{ p.authorNickname || '同学' }}</strong>
                  <span class="channel-chip" :class="{ public: p.channelType === 'PUBLIC' }">
                    {{ postChannelText(p) }}
                  </span>
                </div>
                <small class="post-meta">{{ [p.schoolName, relTime(p.createdAt)].filter(Boolean).join(' · ') }}</small>
              </div>
              <button v-if="p.own" type="button" class="del-btn" @click="removePost(p)">
                <van-icon name="delete-o" size="14" />
                <span>删除</span>
              </button>
            </div>

            <p class="post-content">{{ p.content }}</p>

            <div v-if="p.images && p.images.length" class="post-images" :class="{ single: p.images.length === 1 }">
              <img
                v-for="(img, idx) in p.images"
                :key="img + idx"
                :src="mediaUrl(img)"
                alt="动态图片"
                loading="lazy"
                @click="previewImages(p.images, idx)"
              />
            </div>

            <div class="post-actions">
              <button type="button" class="act-btn" :class="{ on: p.liked }" @click="toggleLike(p)">
                <van-icon :name="p.liked ? 'good-job' : 'good-job-o'" size="16" />
                <span>{{ p.liked ? '已赞' : '赞' }} {{ p.likeCount || 0 }}</span>
              </button>
              <button
                type="button"
                class="act-btn"
                :class="{ on: expandedPostId === p.id }"
                @click="toggleComments(p)"
              >
                <van-icon name="comment-o" size="16" />
                <span>评论 {{ p.commentCount || 0 }}</span>
              </button>
            </div>

            <div v-if="expandedPostId === p.id" class="comments">
              <div v-if="commentsLoading" class="comments-hint">评论加载中…</div>
              <template v-else>
                <div v-for="c in comments" :key="c.id" class="comment-item">
                  <div class="c-avatar">
                    <img v-if="mediaUrl(c.avatar)" :src="mediaUrl(c.avatar)" alt="" />
                    <span v-else>{{ initial(c.nickname) }}</span>
                  </div>
                  <div class="c-main">
                    <div class="c-head">
                      <strong>{{ c.nickname || '同学' }}</strong>
                      <small>{{ relTime(c.createdAt) }}</small>
                    </div>
                    <p>{{ c.content }}</p>
                  </div>
                </div>
                <p v-if="!comments.length" class="comments-hint">还没有评论，来说两句吧</p>
              </template>
              <div class="comment-input">
                <input
                  v-model="commentText"
                  maxlength="300"
                  placeholder="写评论…"
                  @keyup.enter="submitComment(p)"
                />
                <button type="button" :disabled="commentSending" @click="submitComment(p)">
                  {{ commentSending ? '发送中' : '发送' }}
                </button>
              </div>
            </div>
          </article>

          <div class="more-row">
            <van-button v-if="hasMore" size="small" round plain type="primary" :loading="loadingMore" @click="loadMore">
              加载更多
            </van-button>
            <span v-else class="muted-soft">已经到底啦</span>
          </div>
        </div>

        <div v-else class="empty-wrap">
          <div class="empty-card">
            <div class="empty-icon">💬</div>
            <p class="empty-title">{{ failed ? '广场暂时连不上，稍后再试试' : (isPublic ? '还没有来自其他学校的优质动态' : '这个频道还没有动态') }}</p>
            <p class="empty-desc">
              {{ isPublic
                ? '在所在学校频道发布动态，获得同学点赞和评论后，就会被聚合到公共频道展示给全校同学。'
                : '来发布第一条动态，分享学习经验、教材信息或校园见闻吧。' }}
            </p>
            <van-button size="small" round type="primary" @click="failed ? loadPosts(true) : openComposer()">
              {{ failed ? '重新加载' : '发动态' }}
            </van-button>
          </div>
        </div>
      </van-pull-refresh>
    </div>

    <button v-if="composerButtonVisible" type="button" class="fab" @click="openComposer">
      <van-icon name="plus" size="20" />
      <span>发动态</span>
    </button>

    <!-- 发布动态 -->
    <van-popup v-model:show="composerShow" position="bottom" round :style="{ maxHeight: '88vh' }">
      <div class="sheet composer">
        <div class="sheet-head">
          <strong>发布动态</strong>
          <button type="button" class="sheet-close" aria-label="关闭" @click="composerShow = false">
            <van-icon name="close" size="18" />
          </button>
        </div>
        <div class="composer-body">
          <div class="composer-field">
            <label>发布到频道</label>
            <div v-if="canPostChannels.length" class="pick-channels">
              <button
                v-for="c in canPostChannels"
                :key="c.id"
                type="button"
                class="pick-chip"
                :class="{ active: composerChannelId === c.id }"
                @click="composerChannelId = c.id"
              >
                {{ c.own ? `${c.name}（本校）` : c.name }}
              </button>
            </div>
            <p v-else class="hint">先点击「发现频道」加入一个学校频道才能发布动态</p>
          </div>

          <div class="textarea-wrap">
            <textarea
              v-model="composerContent"
              class="composer-textarea"
              maxlength="500"
              rows="5"
              placeholder="分享你的学习经验、教材信息或校园见闻…（最多 500 字）"
            ></textarea>
            <span class="composer-count">{{ composerContent.length }}/500</span>
          </div>

          <div class="img-grid">
            <div v-for="(img, i) in composerImages" :key="img + i" class="img-item">
              <img :src="mediaUrl(img)" alt="" />
              <button type="button" class="img-del" aria-label="移除图片" @click="composerImages.splice(i, 1)">
                <van-icon name="cross" size="12" />
              </button>
            </div>
            <button
              v-if="composerImages.length < 9"
              type="button"
              class="img-add"
              :disabled="uploading"
              @click="pickImages"
            >
              <van-icon :name="uploading ? 'replay' : 'plus'" size="20" />
              <span>{{ uploading ? '上传中' : '图片' }}</span>
            </button>
          </div>
          <input ref="photoInput" class="hidden-input" type="file" accept="image/*" multiple @change="onImagesPicked" />
          <p class="hint">图片选填，最多 9 张（单张不超过 10MB）</p>

          <van-button
            block
            round
            type="primary"
            :loading="publishing"
            :disabled="uploading || publishing"
            @click="submitPost"
          >
            发布动态
          </van-button>
        </div>
      </div>
    </van-popup>

    <!-- 发现频道 -->
    <van-popup v-model:show="discoverShow" position="bottom" round :style="{ height: '78vh' }">
      <div class="sheet discover">
        <div class="sheet-head">
          <div class="sheet-title">
            <strong>发现频道</strong>
            <small>加入其他学校的频道，加入后可在顶部切换查看</small>
          </div>
          <button type="button" class="sheet-close" aria-label="关闭" @click="discoverShow = false">
            <van-icon name="close" size="18" />
          </button>
        </div>
        <div class="discover-list">
          <div v-if="discoverLoading" class="loading-line">频道加载中…</div>
          <template v-else-if="discoverList.length">
            <div
              v-for="c in discoverList"
              :key="c.id"
              class="discover-item"
              :class="{ own: c.own, followed: c.followed }"
              @click="onDiscoverClick(c)"
            >
              <div class="d-main">
                <div class="d-title">
                  <strong>{{ c.name }}</strong>
                  <span v-if="c.own" class="mini-tag brand">本校</span>
                  <span v-else-if="c.followed" class="mini-tag">已加入</span>
                </div>
                <p class="d-meta">
                  {{ [c.province, c.city, c.district].filter(Boolean).join(' · ') || '学校频道' }}
                  · {{ c.postCount || 0 }} 条动态
                </p>
                <p class="d-intro">{{ c.intro || '分享学习与校园生活' }}</p>
              </div>
              <div class="d-actions" @click.stop>
                <van-button
                  v-if="c.own || c.followed"
                  size="small"
                  round
                  plain
                  type="primary"
                  @click="viewChannel(c)"
                >
                  进入
                </van-button>
                <van-button
                  v-else
                  size="small"
                  round
                  type="primary"
                  :loading="followBusyId === c.id"
                  @click="joinChannel(c)"
                >
                  加入
                </van-button>
                <button
                  v-if="c.followed && !c.own"
                  type="button"
                  class="leave-btn"
                  :disabled="followBusyId === c.id"
                  @click="leaveChannel(c)"
                >
                  退出
                </button>
              </div>
            </div>
          </template>
          <p v-else class="loading-line">暂时没有可加入的学校频道</p>
        </div>
      </div>
    </van-popup>
  </div>
</template>

<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { showConfirmDialog, showImagePreview, showToast } from 'vant'
import { fileApi, plazaApi } from '@/api'
import { useUserStore } from '@/store/user'
import { mediaUrl, relTime } from '@/utils/format'

const router = useRouter()
const store = useUserStore()

const channels = ref([])
const activeChannelId = ref(null) // null 表示公共频道聚合流
const posts = ref([])
const total = ref(0)
const page = ref(1)
const pageSize = 10
const loading = ref(false)
const loadingMore = ref(false)
const refreshing = ref(false)
const failed = ref(false)
// 评论展开状态
const expandedPostId = ref(null)
const comments = ref([])
const commentsLoading = ref(false)
const commentText = ref('')
const commentSending = ref(false)
let reqSeq = 0

const publicChannel = computed(() => channels.value.find((c) => c.type === 'PUBLIC') || null)
const activeChannel = computed(() => {
  if (activeChannelId.value == null) return publicChannel.value
  return channels.value.find((c) => c.id === activeChannelId.value) || null
})
const isPublic = computed(() => !activeChannel.value || activeChannel.value.type === 'PUBLIC')
const canPostChannels = computed(() => channels.value.filter((c) => c.type !== 'PUBLIC' && c.canPost))
const hasMore = computed(() => posts.value.length < total.value)
const composerButtonVisible = computed(() => !composerShow.value)

const currentIntro = computed(() => {
  if (isPublic.value) return '公共频道 · 聚合其他学校频道近 30 天内有互动的优质动态'
  const c = activeChannel.value
  return `${c.name}${c.own ? ' · 本校频道' : ''}${c.intro ? ` · ${c.intro}` : ''}`
})

function channelLabel(c) {
  if (c.type === 'PUBLIC') return '公共频道'
  return c.own ? '本校' : c.name
}

function postChannelText(p) {
  if (p.channelType === 'PUBLIC') return '公共频道'
  return p.channelName || p.schoolName || '学校频道'
}

function isActive(c) {
  if (c.type === 'PUBLIC') return activeChannelId.value == null
  return activeChannelId.value === c.id
}

function initial(name) {
  const s = String(name || '').trim()
  return s ? s.slice(0, 1) : '同'
}

async function loadChannels() {
  try {
    const list = await plazaApi.mineChannels()
    channels.value = Array.isArray(list) ? list : []
  } catch {
    channels.value = []
  }
  if (activeChannelId.value != null && !channels.value.some((c) => c.id === activeChannelId.value)) {
    activeChannelId.value = null
  }
}

async function loadPosts(reset = true) {
  const seq = ++reqSeq
  if (reset) loading.value = true
  else loadingMore.value = true
  const targetPage = reset ? 1 : page.value
  try {
    const params = { page: targetPage, size: pageSize }
    if (!isPublic.value && activeChannel.value) params.channelId = activeChannel.value.id
    const res = await plazaApi.posts(params)
    if (seq !== reqSeq) return
    const recs = Array.isArray(res) ? res : res?.records || []
    total.value = Array.isArray(res) ? recs.length : Number(res?.total || 0)
    posts.value = reset ? recs : [...posts.value, ...recs]
    page.value = targetPage + 1
    failed.value = false
  } catch {
    if (seq !== reqSeq) return
    if (reset) {
      posts.value = []
      total.value = 0
    }
    failed.value = true
  } finally {
    if (seq === reqSeq) {
      loading.value = false
      loadingMore.value = false
      refreshing.value = false
    }
  }
}

function loadMore() {
  if (loadingMore.value || !hasMore.value) return
  loadPosts(false)
}

async function onRefresh() {
  await loadChannels()
  await loadPosts(true)
}

function selectChannel(c) {
  const next = c.type === 'PUBLIC' ? null : c.id
  if (next === activeChannelId.value) return
  activeChannelId.value = next
  expandedPostId.value = null
  comments.value = []
  commentText.value = ''
  loadPosts(true)
}

function goBack() {
  if (window.history.state && window.history.state.back) router.back()
  else router.push('/home')
}

function requireLogin() {
  if (store.isLogin) return true
  showToast('请先登录')
  router.push({ path: '/login', query: { redirect: '/plaza' } })
  return false
}

function previewImages(images, startPosition) {
  showImagePreview({
    images: images.map((img) => mediaUrl(img)).filter(Boolean),
    startPosition
  })
}

async function toggleLike(p) {
  if (!requireLogin() || p._liking) return
  p._liking = true
  try {
    const res = p.liked ? await plazaApi.unlike(p.id) : await plazaApi.like(p.id)
    p.liked = res ? !!res.liked : !p.liked
    if (res && res.likeCount != null) p.likeCount = res.likeCount
    else p.likeCount = Math.max(0, (Number(p.likeCount) || 0) + (p.liked ? 1 : -1))
  } catch {
    // 请求层已提示
  } finally {
    p._liking = false
  }
}

// 评论
async function toggleComments(p) {
  if (expandedPostId.value === p.id) {
    expandedPostId.value = null
    return
  }
  expandedPostId.value = p.id
  commentText.value = ''
  comments.value = []
  commentsLoading.value = true
  try {
    const res = await plazaApi.comments(p.id, { page: 1, size: 50 })
    if (expandedPostId.value !== p.id) return
    comments.value = Array.isArray(res) ? res : res?.records || []
  } catch {
    comments.value = []
  } finally {
    commentsLoading.value = false
  }
}

async function submitComment(p) {
  if (!requireLogin()) return
  const content = commentText.value.trim()
  if (!content) {
    showToast('写点评论再发送吧')
    return
  }
  if (commentSending.value) return
  commentSending.value = true
  try {
    const created = await plazaApi.comment(p.id, { content })
    if (created) comments.value.push(created)
    p.commentCount = (Number(p.commentCount) || 0) + 1
    commentText.value = ''
    showToast('评论已发布')
  } catch {
    // 请求层已提示
  } finally {
    commentSending.value = false
  }
}

async function removePost(p) {
  try {
    await showConfirmDialog({ title: '删除动态', message: '删除后不可恢复，确定删除这条动态吗？' })
  } catch {
    return
  }
  try {
    await plazaApi.deletePost(p.id)
    posts.value = posts.value.filter((x) => x.id !== p.id)
    total.value = Math.max(0, total.value - 1)
    if (expandedPostId.value === p.id) expandedPostId.value = null
    showToast('已删除')
  } catch {
    // 请求层已提示
  }
}

// 发布动态
const composerShow = ref(false)
const composerContent = ref('')
const composerImages = ref([])
const composerChannelId = ref(null)
const uploading = ref(false)
const publishing = ref(false)
const photoInput = ref(null)

function openComposer() {
  if (!requireLogin()) return
  if (!canPostChannels.value.length) {
    showToast('先加入一个学校频道再发布动态')
    openDiscover()
    return
  }
  composerContent.value = ''
  composerImages.value = []
  const current = canPostChannels.value.find((c) => c.id === activeChannelId.value)
  const own = canPostChannels.value.find((c) => c.own)
  composerChannelId.value = (current && current.id) || (own && own.id) || canPostChannels.value[0].id
  composerShow.value = true
}

function pickImages() {
  photoInput.value?.click()
}

async function onImagesPicked(e) {
  const files = Array.from(e.target.files || [])
  e.target.value = ''
  if (!files.length) return
  const remain = 9 - composerImages.value.length
  if (remain <= 0) {
    showToast('最多上传 9 张图片')
    return
  }
  uploading.value = true
  let added = 0
  let skipped = 0
  try {
    for (const file of files.slice(0, remain)) {
      if (file.size > 10 * 1024 * 1024) {
        skipped += 1
        continue
      }
      const res = await fileApi.upload(file, 'image')
      const url = res?.url || res?.path
      if (url) {
        composerImages.value.push(url)
        added += 1
      }
    }
    if (files.length > remain) showToast(`最多上传 9 张图片，超出部分已忽略`)
    if (skipped) showToast(`有 ${skipped} 张图片超过 10MB 已跳过，请压缩后再传`)
    if (added) showToast(`已上传 ${added} 张图片`)
  } catch {
    // 请求层已提示
  } finally {
    uploading.value = false
  }
}

async function submitPost() {
  const content = composerContent.value.trim()
  if (!content) {
    showToast('写点什么再发布吧')
    return
  }
  if (!composerChannelId.value) {
    showToast('请选择要发布到的频道')
    return
  }
  if (uploading.value) {
    showToast('图片还在上传，请稍候')
    return
  }
  if (publishing.value) return
  publishing.value = true
  try {
    await plazaApi.publish({
      channelId: composerChannelId.value,
      content,
      images: [...composerImages.value]
    })
    const targetId = composerChannelId.value
    composerShow.value = false
    showToast('动态已发布')
    await loadChannels()
    activeChannelId.value = channels.value.some((c) => c.id === targetId) ? targetId : null
    expandedPostId.value = null
    await loadPosts(true)
  } catch {
    // 请求层已提示，保留表单以便重试
  } finally {
    publishing.value = false
  }
}

// 发现 / 加入频道
const discoverShow = ref(false)
const discoverLoading = ref(false)
const discoverList = ref([])
const followBusyId = ref(null)

async function openDiscover() {
  discoverShow.value = true
  discoverLoading.value = true
  try {
    const list = await plazaApi.channels()
    discoverList.value = Array.isArray(list) ? list : []
  } catch {
    discoverList.value = []
  } finally {
    discoverLoading.value = false
  }
}

async function refreshDiscover() {
  try {
    const list = await plazaApi.channels()
    discoverList.value = Array.isArray(list) ? list : []
  } catch {
    // 忽略，列表保留旧值
  }
}

function viewChannel(c) {
  discoverShow.value = false
  if (c && c.type !== 'PUBLIC') {
    if (!channels.value.some((x) => x.id === c.id)) return
    activeChannelId.value = c.id
  } else {
    activeChannelId.value = null
  }
  expandedPostId.value = null
  comments.value = []
  commentText.value = ''
  loadPosts(true)
}

function onDiscoverClick(c) {
  if (c.own || c.followed) {
    viewChannel(c)
  } else {
    joinChannel(c)
  }
}

async function joinChannel(c) {
  if (!requireLogin() || followBusyId.value) return
  followBusyId.value = c.id
  try {
    await plazaApi.follow(c.id)
    showToast(`已加入「${c.name}」频道`)
    await loadChannels()
    await refreshDiscover()
    viewChannel(c)
  } catch {
    // 请求层已提示
  } finally {
    followBusyId.value = null
  }
}

async function leaveChannel(c) {
  try {
    await showConfirmDialog({ title: '退出频道', message: `退出「${c.name}」后，该频道将从你的频道列表移除，确定退出吗？` })
  } catch {
    return
  }
  if (followBusyId.value) return
  followBusyId.value = c.id
  try {
    await plazaApi.unfollow(c.id)
    showToast('已退出频道')
    await loadChannels()
    await refreshDiscover()
    if (activeChannelId.value === c.id) {
      activeChannelId.value = null
      expandedPostId.value = null
      await loadPosts(true)
    }
  } catch {
    // 请求层已提示
  } finally {
    followBusyId.value = null
  }
}

// 登录状态 / 学校变化后刷新频道列表（例如登录后回来，本校频道自动出现）
watch(
  () => [store.isLogin, store.user?.schoolId],
  async () => {
    await loadChannels()
    await loadPosts(true)
  }
)

onMounted(async () => {
  await loadChannels()
  await loadPosts(true)
})
</script>

<style scoped>
.plaza-page {
  min-height: 100vh;
  background: var(--bg);
  padding-bottom: 96px;
}

.plaza-top {
  position: sticky;
  top: 0;
  z-index: 20;
  background: linear-gradient(150deg, #1c5f45 0%, #2a7a59 55%, #3a9870 100%);
  color: #fff;
  padding: 10px 14px 0;
  box-shadow: 0 8px 20px -14px rgba(16, 32, 24, 0.55);
}
.top-row {
  display: flex;
  align-items: center;
  gap: 10px;
}
.icon-btn {
  width: 34px;
  height: 34px;
  flex: none;
  display: grid;
  place-items: center;
  border: none;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.16);
  color: #fff;
  cursor: pointer;
}
.top-title {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  line-height: 1.25;
}
.top-title strong {
  font-size: 17px;
  font-weight: 700;
  letter-spacing: 0.5px;
}
.top-title small {
  font-size: 11px;
  color: rgba(255, 255, 255, 0.72);
}
.discover-btn {
  flex: none;
  display: inline-flex;
  align-items: center;
  gap: 4px;
  height: 30px;
  padding: 0 11px;
  border: 1px solid rgba(255, 255, 255, 0.28);
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.14);
  color: #fff;
  font-size: 12px;
  cursor: pointer;
}
.discover-btn:active {
  background: rgba(255, 255, 255, 0.24);
}

.channel-tabs {
  display: flex;
  align-items: center;
  gap: 8px;
  overflow-x: auto;
  padding: 12px 0 12px;
  scrollbar-width: none;
}
.channel-tabs::-webkit-scrollbar {
  display: none;
}
.channel-tab {
  flex: none;
  display: inline-flex;
  align-items: center;
  gap: 4px;
  max-width: 170px;
  height: 32px;
  padding: 0 13px;
  border: 1px solid rgba(255, 255, 255, 0.18);
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.12);
  color: rgba(255, 255, 255, 0.88);
  font-size: 13px;
  font-weight: 500;
  cursor: pointer;
  transition: background 0.15s ease, color 0.15s ease;
}
.channel-tab .tab-label {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.channel-tab.active {
  background: #fff;
  color: var(--brand);
  border-color: #fff;
  font-weight: 700;
  box-shadow: 0 4px 10px -6px rgba(0, 0, 0, 0.35);
}
.channel-tab.add-tab {
  border-style: dashed;
  background: transparent;
}

.plaza-body {
  max-width: 760px;
  margin: 0 auto;
  padding: 12px 12px 8px;
}
.channel-intro {
  margin: 2px 4px 10px;
  font-size: 12px;
  line-height: 1.5;
  color: var(--muted);
}

.post-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.post-card {
  background: var(--card);
  border-radius: var(--radius-lg);
  padding: 14px 14px 10px;
  box-shadow: var(--shadow);
}
.post-head {
  display: flex;
  align-items: center;
  gap: 10px;
}
.avatar {
  width: 38px;
  height: 38px;
  flex: none;
  border-radius: 50%;
  overflow: hidden;
  display: grid;
  place-items: center;
  background: var(--brand-weak);
  color: var(--brand);
  font-weight: 700;
  font-size: 15px;
}
.avatar img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}
.author-main {
  flex: 1;
  min-width: 0;
}
.author-line {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
}
.author-name {
  font-size: 14px;
  color: var(--ink);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.channel-chip {
  flex: none;
  max-width: 46%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  padding: 1px 7px;
  border-radius: 999px;
  background: var(--brand-weak);
  color: var(--brand);
  font-size: 10px;
  font-weight: 600;
}
.channel-chip.public {
  background: #fff1e8;
  color: #c05621;
}
.post-meta {
  display: block;
  margin-top: 3px;
  font-size: 11px;
  color: var(--muted);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.del-btn {
  flex: none;
  display: inline-flex;
  align-items: center;
  gap: 2px;
  padding: 4px 6px;
  border: none;
  background: transparent;
  color: var(--muted);
  font-size: 12px;
  cursor: pointer;
}
.del-btn:active {
  color: var(--accent);
}

.post-content {
  margin: 10px 2px 0;
  font-size: 14px;
  line-height: 1.68;
  color: var(--ink);
  white-space: pre-wrap;
  word-break: break-word;
}
.post-images {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 6px;
  margin-top: 10px;
}
.post-images.single {
  grid-template-columns: minmax(0, 260px);
}
.post-images img {
  width: 100%;
  aspect-ratio: 1;
  object-fit: cover;
  display: block;
  border-radius: 10px;
  background: #eef1ee;
  cursor: zoom-in;
}

.post-actions {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-top: 10px;
  padding-top: 8px;
  border-top: 1px solid var(--line);
}
.act-btn {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 5px 10px;
  border: none;
  border-radius: 999px;
  background: transparent;
  color: var(--ink-2);
  font-size: 12px;
  cursor: pointer;
}
.act-btn:active {
  background: var(--bg);
}
.act-btn.on {
  color: var(--brand);
  background: var(--brand-weak);
  font-weight: 600;
}

.comments {
  margin-top: 8px;
  padding: 10px;
  border-radius: 12px;
  background: #f7f9f7;
}
.comments-hint {
  padding: 4px 2px 8px;
  font-size: 12px;
  color: var(--muted);
}
.comment-item {
  display: flex;
  gap: 8px;
  padding: 6px 0;
}
.c-avatar {
  width: 26px;
  height: 26px;
  flex: none;
  border-radius: 50%;
  overflow: hidden;
  display: grid;
  place-items: center;
  background: var(--brand-weak);
  color: var(--brand);
  font-size: 12px;
  font-weight: 700;
}
.c-avatar img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}
.c-main {
  flex: 1;
  min-width: 0;
}
.c-head {
  display: flex;
  align-items: center;
  gap: 6px;
}
.c-head strong {
  font-size: 12px;
  color: var(--ink-2);
}
.c-head small {
  font-size: 10px;
  color: var(--muted);
}
.c-main p {
  margin: 3px 0 0;
  font-size: 13px;
  line-height: 1.5;
  color: var(--ink);
  word-break: break-word;
}
.comment-input {
  display: flex;
  gap: 8px;
  margin-top: 8px;
}
.comment-input input {
  flex: 1;
  min-width: 0;
  height: 34px;
  padding: 0 12px;
  border: 1px solid var(--line);
  border-radius: 999px;
  background: #fff;
  color: var(--ink);
  font-size: 13px;
  outline: none;
}
.comment-input input:focus {
  border-color: var(--brand);
}
.comment-input button {
  flex: none;
  height: 34px;
  padding: 0 14px;
  border: none;
  border-radius: 999px;
  background: var(--brand);
  color: #fff;
  font-size: 12px;
  font-weight: 600;
  cursor: pointer;
}
.comment-input button:disabled {
  opacity: 0.6;
}

.more-row {
  display: flex;
  justify-content: center;
  padding: 8px 0 14px;
}
.muted-soft {
  font-size: 12px;
  color: var(--muted);
}

.empty-wrap {
  padding: 26px 0 30px;
}
.empty-card {
  background: var(--card);
  border-radius: var(--radius-lg);
  padding: 30px 22px;
  text-align: center;
  box-shadow: var(--shadow);
}
.empty-icon {
  font-size: 40px;
  line-height: 1;
}
.empty-title {
  margin: 12px 0 6px;
  font-size: 15px;
  font-weight: 700;
  color: var(--ink);
}
.empty-desc {
  margin: 0 auto 16px;
  max-width: 420px;
  font-size: 12.5px;
  line-height: 1.65;
  color: var(--muted);
}

.skeleton-card {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.sk-line {
  height: 12px;
  border-radius: 6px;
}
.sk-line.short {
  width: 38%;
}
.skeleton {
  background: linear-gradient(90deg, #eef1ee 25%, #f6f8f6 37%, #eef1ee 63%);
  background-size: 400% 100%;
  animation: sk 1.4s ease infinite;
}
@keyframes sk {
  0% { background-position: 100% 50%; }
  100% { background-position: 0 50%; }
}

.fab {
  position: fixed;
  right: 18px;
  bottom: calc(20px + env(safe-area-inset-bottom));
  z-index: 30;
  display: inline-flex;
  align-items: center;
  gap: 5px;
  height: 44px;
  padding: 0 18px;
  border: none;
  border-radius: 999px;
  background: var(--brand);
  color: #fff;
  font-size: 14px;
  font-weight: 600;
  box-shadow: 0 12px 24px -10px rgba(31, 106, 77, 0.7);
  cursor: pointer;
}
.fab:active {
  transform: scale(0.97);
}

/* 通用底部弹层 */
.sheet {
  display: flex;
  flex-direction: column;
  max-height: 88vh;
}
.sheet-head {
  flex: none;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 16px 16px 10px;
}
.sheet-head strong {
  font-size: 16px;
  color: var(--ink);
}
.sheet-title {
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.sheet-title small {
  font-size: 11px;
  color: var(--muted);
}
.sheet-close {
  flex: none;
  width: 30px;
  height: 30px;
  display: grid;
  place-items: center;
  border: none;
  border-radius: 50%;
  background: var(--bg);
  color: var(--ink-2);
  cursor: pointer;
}

.composer-body {
  padding: 4px 16px calc(18px + env(safe-area-inset-bottom));
  overflow-y: auto;
}
.composer-field label {
  display: block;
  margin-bottom: 7px;
  font-size: 12px;
  color: var(--muted);
}
.pick-channels {
  display: flex;
  flex-wrap: wrap;
  gap: 7px;
  margin-bottom: 12px;
}
.pick-chip {
  max-width: 100%;
  padding: 6px 12px;
  border: 1px solid var(--line);
  border-radius: 999px;
  background: #fff;
  color: var(--ink-2);
  font-size: 12px;
  cursor: pointer;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.pick-chip.active {
  border-color: var(--brand);
  background: var(--brand-weak);
  color: var(--brand);
  font-weight: 600;
}
.textarea-wrap {
  position: relative;
  margin-bottom: 10px;
}
.composer-textarea {
  width: 100%;
  box-sizing: border-box;
  padding: 12px 12px 26px;
  border: 1px solid var(--line);
  border-radius: 14px;
  background: #f9fbf9;
  color: var(--ink);
  font-size: 14px;
  line-height: 1.65;
  resize: none;
  outline: none;
  font-family: inherit;
}
.composer-textarea:focus {
  border-color: var(--brand);
  background: #fff;
}
.composer-count {
  position: absolute;
  right: 12px;
  bottom: 8px;
  font-size: 11px;
  color: var(--muted);
}
.img-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 7px;
  margin-bottom: 8px;
}
.img-item,
.img-add {
  position: relative;
  aspect-ratio: 1;
  border-radius: 10px;
  overflow: hidden;
}
.img-item img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}
.img-del {
  position: absolute;
  top: 3px;
  right: 3px;
  width: 20px;
  height: 20px;
  display: grid;
  place-items: center;
  border: none;
  border-radius: 50%;
  background: rgba(0, 0, 0, 0.56);
  color: #fff;
  cursor: pointer;
}
.img-add {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 3px;
  border: 1px dashed #c9d3cc;
  background: #f7faf8;
  color: var(--muted);
  font-size: 11px;
  cursor: pointer;
}
.img-add:disabled {
  opacity: 0.6;
}
.hidden-input {
  display: none;
}
.hint {
  margin: 0 0 12px;
  font-size: 11.5px;
  line-height: 1.55;
  color: var(--muted);
}

.discover {
  height: 100%;
}
.discover-list {
  flex: 1;
  overflow-y: auto;
  padding: 2px 14px calc(18px + env(safe-area-inset-bottom));
}
.loading-line {
  padding: 26px 0;
  text-align: center;
  font-size: 13px;
  color: var(--muted);
}
.discover-item {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 12px 10px;
  margin-bottom: 8px;
  border: 1px solid var(--line);
  border-radius: 14px;
  background: #fff;
  cursor: pointer;
}
.discover-item.followed {
  border-color: rgba(31, 106, 77, 0.28);
  background: #f8fbf9;
}
.d-main {
  flex: 1;
  min-width: 0;
}
.d-title {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
}
.d-title strong {
  font-size: 14px;
  color: var(--ink);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.mini-tag {
  flex: none;
  padding: 1px 6px;
  border-radius: 999px;
  background: var(--bg);
  color: var(--ink-2);
  font-size: 10px;
}
.mini-tag.brand {
  background: var(--brand-weak);
  color: var(--brand);
  font-weight: 600;
}
.d-meta {
  margin: 4px 0 0;
  font-size: 11px;
  color: var(--muted);
}
.d-intro {
  margin: 4px 0 0;
  font-size: 12px;
  line-height: 1.45;
  color: var(--ink-2);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.d-actions {
  flex: none;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 5px;
}
.leave-btn {
  border: none;
  background: transparent;
  color: var(--muted);
  font-size: 11px;
  cursor: pointer;
  padding: 2px 4px;
}
.leave-btn:disabled {
  opacity: 0.5;
}

@media (max-width: 520px) {
  .plaza-body {
    padding: 10px 10px 8px;
  }
  .post-card {
    padding: 13px 12px 8px;
    border-radius: 16px;
  }
  .plaza-top {
    padding: 8px 10px 0;
  }
  .channel-tab {
    max-width: 150px;
    height: 30px;
    font-size: 12px;
    padding: 0 11px;
  }
  .img-grid {
    grid-template-columns: repeat(4, minmax(0, 1fr));
  }
}
</style>

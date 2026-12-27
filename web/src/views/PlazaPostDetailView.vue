<template>
  <div class="detail-page">
    <header class="detail-top">
      <button class="icon-btn" type="button" aria-label="返回" @click="goBack">
        <van-icon name="arrow-left" size="20" />
      </button>
      <div class="top-title">
        <strong>动态详情</strong>
        <small>校园广场</small>
      </div>
    </header>

    <div class="detail-body">
      <div v-if="loading && !post" class="detail-card skeleton-card">
        <div class="skeleton sk-line short"></div>
        <div class="skeleton sk-line"></div>
        <div class="skeleton sk-line"></div>
        <div class="skeleton sk-line"></div>
      </div>

      <div v-else-if="failed || !post" class="empty-card">
        <div class="empty-icon">📭</div>
        <p class="empty-title">{{ failed ? '动态加载失败，可能已被删除' : '动态不存在' }}</p>
        <van-button size="small" round type="primary" @click="loadAll">重新加载</van-button>
      </div>

      <template v-else>
        <article class="detail-card">
          <div class="post-head">
            <div class="avatar">
              <img v-if="mediaUrl(post.authorAvatar)" :src="mediaUrl(post.authorAvatar)" alt="" />
              <span v-else>{{ initial(post.authorNickname) }}</span>
            </div>
            <div class="author-main">
              <div class="author-line">
                <strong class="author-name">{{ post.authorNickname || '同学' }}</strong>
                <span class="channel-chip" :class="{ public: post.channelType === 'PUBLIC' }">
                  {{ postChannelText(post) }}
                </span>
              </div>
              <small class="post-meta">{{ [post.schoolName, relTime(post.createdAt)].filter(Boolean).join(' · ') }}</small>
            </div>
            <button v-if="post.own" type="button" class="del-btn" @click="removePost">
              <van-icon name="delete-o" size="14" />
              <span>删除</span>
            </button>
          </div>

          <p class="post-content">{{ post.content }}</p>

          <div v-if="post.images && post.images.length" class="post-images" :class="{ single: post.images.length === 1 }">
            <img
              v-for="(img, idx) in post.images"
              :key="img + idx"
              :src="mediaUrl(img)"
              alt="动态图片"
              loading="lazy"
              @click="previewImages(post.images, idx)"
            />
          </div>

          <div class="post-actions">
            <span class="act-stat">
              <van-icon name="eye-o" size="16" />
              <span>浏览 {{ post.viewCount || 0 }}</span>
            </span>
            <button type="button" class="act-btn" :class="{ on: post.liked }" @click="toggleLike">
              <van-icon :name="post.liked ? 'good-job' : 'good-job-o'" size="16" />
              <span>{{ post.liked ? '已赞' : '赞' }} {{ post.likeCount || 0 }}</span>
            </button>
            <span class="act-stat">
              <van-icon name="comment-o" size="16" />
              <span>评论 {{ post.commentCount || 0 }}</span>
            </span>
          </div>
        </article>

        <section class="comments-card">
          <div class="comments-head">
            <strong>评论</strong>
            <span class="comments-total">{{ post.commentCount || 0 }}</span>
          </div>

          <div v-if="commentsLoading && !comments.length" class="comments-hint">评论加载中…</div>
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

          <div v-if="comments.length < commentsTotal" class="more-row">
            <van-button size="small" round plain type="primary" :loading="commentsLoading" @click="loadComments(false)">
              加载更多评论
            </van-button>
          </div>

          <div class="comment-input">
            <input
              v-model="commentText"
              maxlength="300"
              placeholder="写评论…"
              :readonly="!store.isLogin"
              @click="onCommentInput"
              @keyup.enter="submitComment"
            />
            <button type="button" :disabled="commentSending" @click="submitComment">
              {{ commentSending ? '发送中' : '发送' }}
            </button>
          </div>
        </section>
      </template>
    </div>
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { showConfirmDialog, showImagePreview, showToast } from 'vant'
import { plazaApi } from '@/api'
import { useUserStore } from '@/store/user'
import { mediaUrl, relTime } from '@/utils/format'

const route = useRoute()
const router = useRouter()
const store = useUserStore()

const postId = route.params.id
const post = ref(null)
const loading = ref(false)
const failed = ref(false)
// 评论
const comments = ref([])
const commentsTotal = ref(0)
const commentsPage = ref(1)
const commentsLoading = ref(false)
const commentText = ref('')
const commentSending = ref(false)

function requireLogin() {
  if (store.isLogin) return true
  showToast('请先登录')
  router.push({ path: '/login', query: { redirect: route.fullPath } })
  return false
}

function initial(name) {
  const s = String(name || '').trim()
  return s ? s.slice(0, 1) : '同'
}

function postChannelText(p) {
  if (p.channelType === 'PUBLIC') return '公共频道'
  return p.channelName || p.schoolName || '学校频道'
}

function previewImages(images, startPosition) {
  showImagePreview({
    images: images.map((img) => mediaUrl(img)).filter(Boolean),
    startPosition
  })
}

function goBack() {
  if (window.history.state && window.history.state.back) router.back()
  else router.push('/plaza')
}

async function loadPost() {
  loading.value = true
  failed.value = false
  try {
    const res = await plazaApi.detail(postId)
    if (res && res.id) {
      post.value = res
    } else {
      post.value = null
      failed.value = true
    }
  } catch {
    post.value = null
    failed.value = true
  } finally {
    loading.value = false
  }
}

async function loadComments(reset = true) {
  if (commentsLoading.value) return
  commentsLoading.value = true
  const targetPage = reset ? 1 : commentsPage.value + 1
  try {
    const res = await plazaApi.comments(postId, { page: targetPage, size: 20 })
    const recs = Array.isArray(res) ? res : res?.records || []
    commentsTotal.value = Array.isArray(res) ? recs.length : Number(res?.total || 0)
    comments.value = reset ? recs : [...comments.value, ...recs]
    commentsPage.value = targetPage
  } catch {
    if (reset) {
      comments.value = []
      commentsTotal.value = 0
    }
  } finally {
    commentsLoading.value = false
  }
}

async function loadAll() {
  await loadPost()
  if (post.value) await loadComments(true)
}

function onCommentInput() {
  if (!store.isLogin) requireLogin()
}

async function toggleLike() {
  const p = post.value
  if (!p || !requireLogin() || p._liking) return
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

async function submitComment() {
  if (!requireLogin()) return
  const content = commentText.value.trim()
  if (!content) {
    showToast('写点评论再发送吧')
    return
  }
  if (commentSending.value) return
  commentSending.value = true
  try {
    const created = await plazaApi.comment(postId, { content })
    if (created && created.id) {
      comments.value.push(created)
      commentsTotal.value = (Number(commentsTotal.value) || 0) + 1
    } else {
      await loadComments(true)
    }
    if (post.value) post.value.commentCount = (Number(post.value.commentCount) || 0) + 1
    commentText.value = ''
    showToast('评论已发布')
  } catch {
    // 请求层已提示
  } finally {
    commentSending.value = false
  }
}

async function removePost() {
  const p = post.value
  if (!p) return
  try {
    await showConfirmDialog({ title: '删除动态', message: '删除后不可恢复，确定删除这条动态吗？' })
  } catch {
    return
  }
  try {
    await plazaApi.deletePost(p.id)
    showToast('已删除')
    goBack()
  } catch {
    // 请求层已提示
  }
}

onMounted(async () => {
  await loadPost()
  if (post.value) await loadComments(true)
})
</script>

<style scoped>
.detail-page {
  min-height: 100vh;
  background: var(--bg);
  padding-bottom: 60px;
}
.detail-top {
  position: sticky;
  top: 0;
  z-index: 20;
  display: flex;
  align-items: center;
  gap: 10px;
  background: linear-gradient(150deg, #1c5f45 0%, #2a7a59 55%, #3a9870 100%);
  color: #fff;
  padding: 10px 14px;
  box-shadow: 0 8px 20px -14px rgba(16, 32, 24, 0.55);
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

.detail-body {
  max-width: 760px;
  margin: 0 auto;
  padding: 12px 12px 8px;
}

.detail-card {
  background: var(--card);
  border-radius: var(--radius-lg);
  padding: 16px 14px 10px;
  box-shadow: var(--shadow);
}
.post-head {
  display: flex;
  align-items: center;
  gap: 10px;
}
.avatar {
  width: 40px;
  height: 40px;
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
  margin: 12px 2px 0;
  font-size: 15px;
  line-height: 1.72;
  color: var(--ink);
  white-space: pre-wrap;
  word-break: break-word;
}
.post-images {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 6px;
  margin-top: 12px;
}
.post-images.single {
  grid-template-columns: minmax(0, 280px);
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
  margin-top: 12px;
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
.act-stat {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 5px 10px;
  color: var(--muted);
  font-size: 12px;
}

.comments-card {
  margin-top: 12px;
  background: var(--card);
  border-radius: var(--radius-lg);
  padding: 14px;
  box-shadow: var(--shadow);
}
.comments-head {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-bottom: 4px;
}
.comments-head strong {
  font-size: 15px;
  color: var(--ink);
}
.comments-total {
  font-size: 12px;
  color: var(--muted);
}
.comments-hint {
  padding: 12px 2px;
  font-size: 12.5px;
  color: var(--muted);
}
.comment-item {
  display: flex;
  gap: 8px;
  padding: 8px 0;
  border-bottom: 1px solid var(--line);
}
.comment-item:last-of-type {
  border-bottom: none;
}
.c-avatar {
  width: 28px;
  height: 28px;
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
  font-size: 12.5px;
  color: var(--ink-2);
}
.c-head small {
  font-size: 10.5px;
  color: var(--muted);
}
.c-main p {
  margin: 4px 0 0;
  font-size: 13.5px;
  line-height: 1.6;
  color: var(--ink);
  word-break: break-word;
  white-space: pre-wrap;
}
.comment-input {
  display: flex;
  gap: 8px;
  margin-top: 10px;
}
.comment-input input {
  flex: 1;
  min-width: 0;
  height: 36px;
  padding: 0 13px;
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
  height: 36px;
  padding: 0 16px;
  border: none;
  border-radius: 999px;
  background: var(--brand);
  color: #fff;
  font-size: 12.5px;
  font-weight: 600;
  cursor: pointer;
}
.comment-input button:disabled {
  opacity: 0.6;
}

.more-row {
  display: flex;
  justify-content: center;
  padding: 10px 0 4px;
}

.empty-card {
  background: var(--card);
  border-radius: var(--radius-lg);
  padding: 34px 22px;
  text-align: center;
  box-shadow: var(--shadow);
}
.empty-icon {
  font-size: 40px;
  line-height: 1;
}
.empty-title {
  margin: 12px 0 16px;
  font-size: 14px;
  color: var(--ink-2);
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

@media (max-width: 520px) {
  .detail-body {
    padding: 10px 10px 8px;
  }
  .detail-card,
  .comments-card {
    border-radius: 16px;
    padding-left: 12px;
    padding-right: 12px;
  }
  .detail-top {
    padding: 8px 10px;
  }
}
</style>

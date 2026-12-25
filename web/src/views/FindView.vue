<template>
  <div class="find-page">
    <van-nav-bar title="逐级找书" left-arrow fixed placeholder safe-area-inset-top @click-left="router.back()" />

    <div class="container find-body">
      <!-- 当前学校 -->
      <div class="card school-card">
        <div class="school-row">
          <div class="school-main">
            <p class="school-label">当前学校</p>
            <p class="school-name">{{ schoolName || '未选择学校' }}</p>
            <p v-if="directory.school && directory.school.code" class="school-code">学校代码 {{ directory.school.code }}</p>
          </div>
          <button type="button" class="switch-btn" @click="go('/home')">切换学校</button>
        </div>
        <div class="steps">
          <span :class="{ done: !!selectedCollege }">1 学院</span>
          <span :class="{ done: !!selectedMajor }">2 专业</span>
          <span :class="{ done: !!selectedGrade }">3 年级</span>
          <span :class="{ done: !!selectedCourse }">4 课程</span>
          <span :class="{ done: !!selectedCourse }">5 在售</span>
        </div>
      </div>

      <!-- 逐级选择 + 课程列表 -->
      <template v-if="!selectedCourse">
        <section class="card pick-card">
          <p class="pick-title">二级学院 <em class="muted">必选</em></p>
          <div class="chips">
            <button
              v-for="c in directory.colleges"
              :key="c.id"
              type="button"
              class="chip"
              :class="{ active: selectedCollege && selectedCollege.id === c.id }"
              @click="pickCollege(c)"
            >
              {{ c.name }}
            </button>
            <span v-if="!directory.colleges.length" class="muted">当前学校暂未维护二级学院</span>
          </div>
        </section>

        <section v-if="selectedCollege" class="card pick-card">
          <p class="pick-title">
            专业
            <em v-if="!majors.length" class="muted">该学院暂未维护专业</em>
            <em v-else class="muted">选填</em>
          </p>
          <div v-if="majors.length" class="chips">
            <button
              type="button"
              class="chip"
              :class="{ active: !selectedMajor }"
              @click="pickMajor(null)"
            >
              全部专业
            </button>
            <button
              v-for="m in majors"
              :key="m.id"
              type="button"
              class="chip"
              :class="{ active: selectedMajor && selectedMajor.id === m.id }"
              @click="pickMajor(m)"
            >
              {{ m.name }}
            </button>
          </div>
        </section>

        <section class="card pick-card">
          <p class="pick-title">
            年级 <em class="muted">选填</em>
          </p>
          <div class="chips">
            <button type="button" class="chip" :class="{ active: !selectedGrade }" @click="pickGrade(null)">全部年级</button>
            <button
              v-for="g in directory.grades"
              :key="g.id"
              type="button"
              class="chip"
              :class="{ active: selectedGrade && selectedGrade.id === g.id }"
              @click="pickGrade(g)"
            >
              {{ g.name }}
            </button>
          </div>
        </section>

        <div class="list-head">
          <span class="muted">共 {{ total }} 门课程</span>
          <span class="muted">点课程查看教材与在售</span>
        </div>

        <div v-if="!loadedOnce && loading" class="card skeleton-wrap">
          <div v-for="i in 3" :key="i" class="skeleton-line"></div>
        </div>
        <template v-else>
          <div v-for="c in courses" :key="c.id" class="card course-card" @click="openCourse(c)">
            <div class="course-head">
              <div class="course-main">
                <p class="course-name">{{ c.name }}</p>
                <p class="course-meta">{{ [c.code ? `课程号 ${c.code}` : '', c.teacher, c.term].filter(Boolean).join(' · ') }}</p>
                <p class="course-meta">{{ [c.college, c.major].filter(Boolean).join(' · ') }}</p>
              </div>
              <div class="course-side">
                <span class="sale-count" :class="{ zero: !c.inSaleCount }">{{ c.inSaleCount || 0 }} 本在售</span>
                <van-icon name="arrow" class="arrow" />
              </div>
            </div>
            <div v-if="c.gradeNames && c.gradeNames.length" class="grade-tags">
              <span v-for="g in c.gradeNames" :key="g" class="grade-tag">{{ g }}</span>
            </div>
          </div>

          <van-button
            v-if="courses.length < total"
            class="more-btn"
            round
            block
            plain
            type="primary"
            :loading="loading"
            loading-text="加载中..."
            @click="loadMore"
          >
            加载更多（已显示 {{ courses.length }} / {{ total }}）
          </van-button>

          <div v-if="!courses.length" class="card empty-wrap">
            <EmptyState :text="emptyText" icon="📚">
              <van-button v-if="selectedGrade" size="small" round type="primary" @click="pickGrade(null)">清除年级筛选</van-button>
            </EmptyState>
          </div>
        </template>
      </template>

      <!-- 课程详情：绑定教材 + 当前课程在售列表 -->
      <template v-else>
        <div class="card detail-head">
          <button type="button" class="back-btn" @click="backToCourses">
            <van-icon name="arrow-left" /> 返回课程列表
          </button>
          <h1 class="detail-title">{{ selectedCourse.name }}</h1>
          <p class="course-meta">
            {{ [selectedCourse.code ? `课程号 ${selectedCourse.code}` : '', selectedCourse.college, selectedCourse.major, selectedCourse.term, selectedCourse.teacher].filter(Boolean).join(' · ') }}
          </p>
          <div v-if="selectedCourse.gradeNames && selectedCourse.gradeNames.length" class="grade-tags">
            <span v-for="g in selectedCourse.gradeNames" :key="g" class="grade-tag">{{ g }}</span>
          </div>
        </div>

        <div v-if="textbooks.length" class="card textbook-card">
          <p class="pick-title">本课程绑定教材</p>
          <div
            v-for="b in textbooks"
            :key="b.mappingId || b.textbookId"
            class="book-row"
            @click="goSearchTextbook(b)"
          >
            <img
              v-if="usableCover(b.coverUrl) && !brokenCovers[b.textbookId]"
              :src="mediaUrl(b.coverUrl)"
              class="book-cover"
              alt=""
              loading="lazy"
              @error="brokenCovers[b.textbookId] = true"
            />
            <div v-else class="book-cover book-cover-fallback">📘</div>
            <div class="book-main">
              <p class="book-title">{{ b.title || '未命名教材' }}</p>
              <p class="book-meta">{{ [b.author, b.publisher, b.edition].filter(Boolean).join(' · ') }}</p>
              <p class="book-meta">
                <span class="bind-tag" :class="{ reference: b.bindType === 'REFERENCE' }">{{ bindText(b.bindType) }}</span>
                <span v-if="b.price != null" class="book-price">{{ money(b.price) }}</span>
              </p>
            </div>
            <van-icon name="arrow" class="arrow" />
          </div>
        </div>

        <p class="sale-title">当前课程在售（{{ saleTotal }} 本）</p>
        <div v-if="sales.length" class="grid-list">
          <ListingCard v-for="item in sales" :key="item.id" :item="decorate(item)" />
        </div>
        <div v-if="!sales.length && !saleLoading" class="card empty-wrap">
          <EmptyState text="这门课暂时还没有在售的二手书" icon="📭">
            <van-button size="small" round type="primary" @click="goPublish">去发布</van-button>
          </EmptyState>
        </div>
        <van-button
          v-if="sales.length < saleTotal"
          class="more-btn"
          round
          block
          plain
          type="primary"
          :loading="saleLoading"
          loading-text="加载中..."
          @click="loadSales"
        >
          加载更多
        </van-button>
      </template>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { catalogApi, listingApi } from '@/api'
import { useSchoolStore } from '@/store/school'
import { money, usableCover, mediaUrl } from '@/utils/format'
import ListingCard from '@/components/ListingCard.vue'
import EmptyState from '@/components/EmptyState.vue'

defineOptions({ name: 'FindView' })

const router = useRouter()
const school = useSchoolStore()

const PAGE_SIZE = 10
const SALE_PAGE_SIZE = 10

const directory = reactive({ school: null, colleges: [], grades: [] })
const selectedCollege = ref(null)
const selectedMajor = ref(null)
const selectedGrade = ref(null)

const courses = ref([])
const total = ref(0)
const page = ref(1)
const loading = ref(false)
const loadedOnce = ref(false)

const selectedCourse = ref(null)
const textbooks = ref([])
const sales = ref([])
const saleTotal = ref(0)
const salePage = ref(1)
const saleLoading = ref(false)
const saleFinished = ref(false)
const brokenCovers = reactive({})

const schoolId = computed(() => Number(school.id) || undefined)
const schoolName = computed(() => school.name || directory.school?.name || '')

// 当前学院下的专业（选了学院才出专业）
const majors = computed(() => {
  if (!selectedCollege.value) return []
  const hit = directory.colleges.find((c) => c.id === selectedCollege.value.id)
  return hit?.majors || []
})

const emptyText = computed(() => {
  if (!selectedCollege.value) return '请先选择二级学院'
  if (selectedGrade.value) return '该年级下暂时没有绑定教材的课程'
  return '该学院下暂时没有课程'
})

function decorate(item) {
  return { ...item, condition: item.conditionLevel || item.condition }
}

function bindText(t) {
  if (t === 'REFERENCE') return '参考'
  return '指定'
}

function go(path) {
  router.push(path)
}

function goPublish() {
  const courseId = selectedCourse.value?.id
  router.push({ path: '/publish', query: courseId ? { courseId } : {} })
}

function goSearchTextbook(b) {
  router.push({ path: '/search', query: { textbookId: b.textbookId, keyword: b.title || '' } })
}

async function loadDirectory() {
  try {
    const res = await catalogApi.directory({ schoolId: schoolId.value })
    directory.school = res?.school || null
    directory.colleges = Array.isArray(res?.colleges) ? res.colleges : []
    directory.grades = Array.isArray(res?.grades) ? res.grades : []
  } catch {
    // 请求层已提示
  }
}

async function loadCourses(reset = true) {
  if (loading.value) return
  if (!selectedCollege.value) {
    courses.value = []
    total.value = 0
    loadedOnce.value = true
    return
  }
  if (reset) {
    page.value = 1
    courses.value = []
  }
  loading.value = true
  try {
    const res = await catalogApi.directoryCourses({
      schoolId: schoolId.value,
      collegeId: selectedCollege.value.id,
      majorId: selectedMajor.value?.id || undefined,
      gradeId: selectedGrade.value?.id || undefined,
      page: page.value,
      size: PAGE_SIZE
    })
    const records = Array.isArray(res) ? res : res?.records || []
    courses.value = reset ? records : [...courses.value, ...records]
    total.value = Number(res?.total ?? records.length)
    loadedOnce.value = true
  } catch {
    loadedOnce.value = true
  } finally {
    loading.value = false
  }
}

function loadMore() {
  if (loading.value) return
  if (courses.value.length >= total.value) return
  page.value += 1
  loadCourses(false)
}

function pickCollege(c) {
  selectedCollege.value = c
  selectedMajor.value = null
  selectedGrade.value = null
  loadCourses(true)
}

function pickMajor(m) {
  selectedMajor.value = m
  loadCourses(true)
}

function pickGrade(g) {
  selectedGrade.value = g
  loadCourses(true)
}

async function openCourse(c) {
  selectedCourse.value = c
  textbooks.value = []
  sales.value = []
  saleTotal.value = 0
  salePage.value = 1
  saleFinished.value = false
  window.scrollTo({ top: 0 })
  try {
    const list = await catalogApi.courseTextbooks(c.id)
    textbooks.value = Array.isArray(list) ? list : []
  } catch {
    textbooks.value = []
  }
  loadSales()
}

function backToCourses() {
  selectedCourse.value = null
  window.scrollTo({ top: 0 })
}

async function loadSales() {
  if (!selectedCourse.value || saleLoading.value || saleFinished.value) return
  saleLoading.value = true
  try {
    const res = await listingApi.search({
      courseId: selectedCourse.value.id,
      schoolId: schoolId.value,
      page: salePage.value,
      size: SALE_PAGE_SIZE,
      sort: 'newest'
    })
    const records = Array.isArray(res) ? res : res?.records || []
    sales.value = salePage.value === 1 ? records : [...sales.value, ...records]
    saleTotal.value = Number(res?.total ?? records.length)
    if (sales.value.length >= saleTotal.value || records.length < SALE_PAGE_SIZE) {
      saleFinished.value = true
    } else {
      salePage.value += 1
    }
  } catch {
    saleFinished.value = true
  } finally {
    saleLoading.value = false
  }
}

watch(
  () => school.id,
  () => {
    selectedCourse.value = null
    selectedCollege.value = null
    selectedMajor.value = null
    selectedGrade.value = null
    loadDirectory()
  }
)

onMounted(() => {
  if (!school.list.length) school.load()
  loadDirectory()
})
</script>

<style scoped>
.find-page {
  min-height: 100vh;
  background: var(--bg, #f6f7f9);
}
.find-body {
  padding: 12px 14px 32px;
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.card {
  background: #fff;
  border-radius: 12px;
  padding: 14px;
  box-shadow: 0 1px 2px rgba(15, 40, 30, 0.04);
}
.muted {
  color: #8a9299;
}
.school-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}
.school-main {
  min-width: 0;
}
.school-label {
  margin: 0 0 4px;
  font-size: 12px;
  color: #8a9299;
}
.school-name {
  margin: 0;
  font-size: 18px;
  font-weight: 600;
  color: #1c2b24;
}
.school-code {
  margin: 4px 0 0;
  font-size: 12px;
  color: #8a9299;
}
.switch-btn {
  flex: none;
  border: 1px solid var(--brand, #1f7a4d);
  background: #fff;
  color: var(--brand, #1f7a4d);
  border-radius: 16px;
  padding: 6px 12px;
  font-size: 12px;
}
.steps {
  display: flex;
  margin-top: 12px;
  padding-top: 10px;
  border-top: 1px dashed #e6ebee;
  gap: 6px;
  font-size: 11px;
  color: #b3bcc2;
  flex-wrap: wrap;
}
.steps .done {
  color: var(--brand, #1f7a4d);
  font-weight: 600;
}
.pick-card .pick-title {
  margin: 0 0 10px;
  font-size: 14px;
  font-weight: 600;
  color: #1c2b24;
  display: flex;
  align-items: center;
  gap: 6px;
}
.pick-title em {
  font-style: normal;
  font-size: 12px;
  font-weight: 400;
}
.chips {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}
.chip {
  border: 1px solid #dfe6ea;
  background: #fff;
  color: #3d4a44;
  border-radius: 16px;
  padding: 6px 14px;
  font-size: 13px;
  line-height: 1.3;
}
.chip.active {
  border-color: var(--brand, #1f7a4d);
  background: var(--brand, #1f7a4d);
  color: #fff;
}
.list-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-size: 12px;
  padding: 0 2px;
}
.course-card {
  cursor: pointer;
}
.course-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
}
.course-main {
  min-width: 0;
}
.course-name {
  margin: 0 0 4px;
  font-size: 16px;
  font-weight: 600;
  color: #1c2b24;
  word-break: break-all;
}
.course-meta {
  margin: 2px 0 0;
  font-size: 12px;
  color: #7d878f;
  word-break: break-all;
}
.course-side {
  flex: none;
  display: flex;
  align-items: center;
  gap: 4px;
}
.sale-count {
  font-size: 12px;
  font-weight: 600;
  color: var(--brand, #1f7a4d);
  background: var(--brand-weak, #e8f6ef);
  border-radius: 10px;
  padding: 4px 8px;
}
.sale-count.zero {
  color: #a3adb4;
  background: #f1f4f6;
}
.arrow {
  color: #b3bcc2;
}
.grade-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 8px;
}
.grade-tag {
  font-size: 11px;
  color: var(--brand, #1f7a4d);
  background: #f0faf4;
  border-radius: 4px;
  padding: 2px 6px;
}
.more-btn {
  margin-top: 4px;
}
.empty-wrap {
  padding: 8px 0;
}
.skeleton-wrap {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.skeleton-line {
  height: 18px;
  border-radius: 6px;
  background: linear-gradient(90deg, #eef1f3 25%, #f7f9fa 37%, #eef1f3 63%);
  background-size: 400% 100%;
  animation: find-shine 1.4s ease infinite;
}
@keyframes find-shine {
  0% { background-position: 100% 50%; }
  100% { background-position: 0 50%; }
}
.detail-head .back-btn {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  border: none;
  background: transparent;
  color: var(--brand, #1f7a4d);
  padding: 0 0 8px;
  font-size: 13px;
}
.detail-title {
  margin: 0 0 4px;
  font-size: 19px;
  font-weight: 600;
  color: #1c2b24;
}
.textbook-card .pick-title {
  margin: 0 0 10px;
  font-size: 14px;
  font-weight: 600;
  color: #1c2b24;
}
.book-row {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 0;
  border-top: 1px solid #f1f4f6;
  cursor: pointer;
}
.book-row:first-of-type {
  border-top: none;
  padding-top: 2px;
}
.book-cover {
  width: 48px;
  height: 62px;
  border-radius: 6px;
  object-fit: cover;
  flex: none;
  background: #f1f4f6;
}
.book-cover-fallback {
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 24px;
}
.book-main {
  flex: 1;
  min-width: 0;
}
.book-title {
  margin: 0 0 4px;
  font-size: 14px;
  font-weight: 600;
  color: #1c2b24;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.book-meta {
  margin: 2px 0 0;
  font-size: 12px;
  color: #7d878f;
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}
.bind-tag {
  font-size: 11px;
  color: var(--brand, #1f7a4d);
  background: #e8f6ef;
  border-radius: 4px;
  padding: 2px 6px;
}
.bind-tag.reference {
  color: #8a6d1f;
  background: #fdf3dc;
}
.book-price {
  color: #c5382f;
  font-weight: 600;
}
.sale-title {
  margin: 4px 2px 0;
  font-size: 14px;
  font-weight: 600;
  color: #1c2b24;
}
.grid-list {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px;
}
</style>

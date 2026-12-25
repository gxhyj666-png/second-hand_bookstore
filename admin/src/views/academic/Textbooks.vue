<template>
  <div>
    <div class="page-title">
      <div>
        <h2>{{ headerTitle }}</h2>
        <p>按「二级学院 → 专业 → 年级 → 课程 → 在售列表」逐级定位；教材表按学校维护，可单条增删改或按合并模板 xlsx 批量导入</p>
      </div>
      <div class="title-actions">
        <el-button @click="downloadTemplate">下载模板（合并导出）</el-button>
        <el-button @click="chooseFile">导入 xlsx</el-button>
        <el-button type="primary" @click="openCreate()">添加</el-button>
        <input ref="fileInput" type="file" accept=".xlsx" class="hidden-file" @change="onFileChange" />
      </div>
    </div>

    <el-card class="page-card" shadow="never">
      <!-- 课程列表（逐级筛选） -->
      <template v-if="!selectedCourse">
        <div class="toolbar">
          <template v-if="!context.restricted">
            <el-select
              v-model="query.collegeId"
              placeholder="选择二级学院"
              clearable
              style="width: 230px"
              @change="onCollegeChange"
            >
              <el-option v-for="c in context.colleges || []" :key="c.id" :label="collegeLabel(c)" :value="c.id" />
            </el-select>
          </template>
          <el-tag v-else type="info" effect="plain">{{ collegeLabel(context.college) }}</el-tag>

          <el-select
            v-model="query.majorId"
            :disabled="!query.collegeId && !context.restricted"
            placeholder="选择专业"
            clearable
            style="width: 230px"
            @change="reloadCourses"
          >
            <el-option v-for="m in majorOptions" :key="m.id" :label="majorLabel(m)" :value="m.id" />
          </el-select>

          <el-input
            v-model="query.keyword"
            placeholder="课程号 / 课程名称 / 授课教师"
            clearable
            style="width: 220px"
            @keyup.enter="reloadCourses"
          />
          <el-button type="primary" @click="reloadCourses">查询</el-button>
          <div class="spacer"></div>
          <span class="muted">共 {{ total }} 门课程</span>
        </div>

        <div class="grade-tabs">
          <button
            type="button"
            class="grade-tab"
            :class="{ active: activeGrade === '' }"
            @click="pickAllGrades"
          >
            全部年级
          </button>
          <el-select
            v-if="!context.restricted"
            v-model="query.collegeId"
            placeholder="全部"
            style="width: 190px"
            @change="onCollegeChange"
          >
            <el-option label="全部" value="" />
            <el-option v-for="c in context.colleges || []" :key="c.id" :label="collegeLabel(c)" :value="c.id" />
          </el-select>
          <el-select
            v-else
            :model-value="context.collegeId || context.college?.id || ''"
            disabled
            placeholder="全部"
            style="width: 190px"
          >
            <el-option
              v-for="c in context.colleges || []"
              :key="c.id"
              :label="collegeLabel(c)"
              :value="c.id"
            />
          </el-select>
          <el-select
            v-model="query.majorId"
            placeholder="全部"
            :disabled="!query.collegeId && !context.restricted"
            style="width: 190px"
            @change="reloadCourses"
          >
            <el-option label="全部" value="" />
            <el-option v-for="m in majorOptions" :key="m.id" :label="majorLabel(m)" :value="m.id" />
          </el-select>
          <el-select
            v-model="activeGrade"
            placeholder="全部年级"
            style="width: 190px"
            @change="onGradeChange"
          >
            <el-option label="全部年级" value="" />
            <el-option v-for="g in grades" :key="g.id" :label="gradeLabel(g)" :value="String(g.id)" />
          </el-select>
        </div>

        <el-table :data="courses" v-loading="loading" border class="clickable-table" @row-click="openCourse">
          <el-table-column prop="code" label="课程号" width="110" />
          <el-table-column label="课程名称" min-width="180">
            <template #default="{ row }">
              <div>{{ row.name || '—' }}</div>
              <small class="muted">{{ row.term || '—' }}<template v-if="row.teacher"> · {{ row.teacher }}</template></small>
            </template>
          </el-table-column>
          <el-table-column label="二级学院" min-width="170" show-overflow-tooltip>
            <template #default="{ row }">
              {{ row.college || '—' }}<small v-if="row.collegeCode" class="code-tip">（{{ row.collegeCode }}）</small>
            </template>
          </el-table-column>
          <el-table-column label="适用专业" min-width="170" show-overflow-tooltip>
            <template #default="{ row }">
              {{ row.major || '—' }}<small v-if="row.majorCode" class="code-tip">（{{ row.majorCode }}）</small>
            </template>
          </el-table-column>
          <el-table-column label="适用年级" min-width="150">
            <template #default="{ row }">
              <template v-if="(row.gradeNames || []).length">
                <el-tag v-for="g in row.gradeNames" :key="g" size="small" class="grade-tag">{{ g }}</el-tag>
              </template>
              <span v-else class="muted">—</span>
            </template>
          </el-table-column>
          <el-table-column label="绑定教材" width="90" align="center">
            <template #default="{ row }">{{ row.bindingCount || 0 }}</template>
          </el-table-column>
          <el-table-column label="在售数量" width="100" align="center">
            <template #default="{ row }">
              <el-tag size="small" :type="row.inSaleCount ? 'success' : 'info'">{{ row.inSaleCount || 0 }} 本</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="120" align="center" fixed="right">
            <template #default="{ row }">
              <el-button type="primary" link @click.stop="openCourse(row)">课程与绑定</el-button>
            </template>
          </el-table-column>
        </el-table>

        <el-empty
          v-if="!loading && !courses.length"
          :description="query.collegeId || context.restricted ? '当前条件下没有课程，可点击「添加」新建课程并绑定教材' : '请先选择二级学院查看课程，或点击「添加」新建课程并绑定教材'"
          :image-size="72"
        />

        <div class="pagination-wrap">
          <el-pagination
            v-model:current-page="query.page"
            :page-size="query.size"
            :total="total"
            layout="prev, pager, next, total"
            background
            @current-change="loadCourses"
          />
        </div>
      </template>

      <!-- 课程详情：绑定教材 + 在售列表 -->
      <template v-else>
        <div class="detail-head">
          <el-button link type="primary" @click="backToCourses">← 返回课程列表</el-button>
        </div>

        <div class="course-summary">
          <div class="summary-main">
            <h3>{{ courseDetail.course?.name || selectedCourse.name || '课程' }}</h3>
            <p class="muted">
              {{ [
                courseDetail.course?.code ? '课程号 ' + courseDetail.course.code : '',
                courseDetail.course?.college,
                courseDetail.course?.major,
                courseDetail.course?.term,
                courseDetail.course?.teacher
              ].filter(Boolean).join(' · ') || '—' }}
            </p>
            <div class="grade-line">
              <span class="muted">适用年级：</span>
              <template v-if="(courseDetail.course?.gradeNames || []).length">
                <el-tag v-for="g in courseDetail.course.gradeNames" :key="g" size="small" class="grade-tag">{{ g }}</el-tag>
              </template>
              <span v-else class="muted">未设置</span>
              <el-tag size="small" type="success" class="grade-tag">在售 {{ courseDetail.inSaleCount || 0 }} 本</el-tag>
            </div>
          </div>
          <div class="summary-actions">
            <el-button type="primary" @click="openCreate(courseDetail.course || selectedCourse)">添加绑定教材</el-button>
          </div>
        </div>

        <h4 class="sub-title">绑定教材（{{ (courseDetail.bindings || []).length }}）</h4>
        <el-table :data="courseDetail.bindings || []" v-loading="detailLoading" border>
          <el-table-column label="教材" min-width="240">
            <template #default="{ row }">
              <div class="book-cell">
                <el-image
                  v-if="row.textbookCoverUrl"
                  :src="row.textbookCoverUrl"
                  fit="cover"
                  class="cover"
                  :preview-src-list="[row.textbookCoverUrl]"
                  preview-teleported
                />
                <div>
                  <div>{{ row.textbookTitle || '—' }}</div>
                  <small class="muted">
                    {{ [row.textbookAuthor, row.textbookPublisher, row.textbookEdition].filter(Boolean).join(' · ') || '—' }}
                  </small>
                </div>
              </div>
            </template>
          </el-table-column>
          <el-table-column prop="textbookIsbn13" label="ISBN" width="140" />
          <el-table-column label="定价" width="86" align="right">
            <template #default="{ row }">{{ row.textbookPrice ? '¥' + Number(row.textbookPrice).toFixed(2) : '—' }}</template>
          </el-table-column>
          <el-table-column label="绑定类型" width="96" align="center">
            <template #default="{ row }">
              <el-tag size="small" :type="row.bindType === 'REQUIRED' ? 'danger' : 'info'">
                {{ row.bindType === 'REQUIRED' ? '必选' : '参考' }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="适用年级" min-width="140">
            <template #default="{ row }">
              <template v-if="(row.gradeNames || []).length">
                <el-tag v-for="g in row.gradeNames" :key="g" size="small" class="grade-tag">{{ g }}</el-tag>
              </template>
              <span v-else class="muted">—</span>
            </template>
          </el-table-column>
          <el-table-column label="适用学期" width="120">
            <template #default="{ row }">{{ row.semester || '—' }}</template>
          </el-table-column>
          <el-table-column label="操作" width="130" align="center">
            <template #default="{ row }">
              <el-button type="primary" link @click="openEdit(row)">修改</el-button>
              <el-button type="danger" link @click="removeBinding(row)">删除</el-button>
            </template>
          </el-table-column>
        </el-table>
        <el-empty
          v-if="!detailLoading && !(courseDetail.bindings || []).length"
          description="这门课还没有绑定教材，点击「添加绑定教材」新增"
          :image-size="64"
        />

        <h4 class="sub-title">当前课程在售（{{ (courseDetail.listings || []).length }}）</h4>
        <el-table :data="courseDetail.listings || []" border>
          <el-table-column prop="id" label="商品ID" width="90" />
          <el-table-column label="商品" min-width="240">
            <template #default="{ row }">
              <div class="book-cell">
                <el-image
                  v-if="row.coverUrl"
                  :src="row.coverUrl"
                  fit="cover"
                  class="cover"
                  :preview-src-list="[row.coverUrl]"
                  preview-teleported
                />
                <div>
                  <div>{{ row.title || '—' }}</div>
                  <small class="muted">{{ row.conditionLevel || '' }}</small>
                </div>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="售价" width="100" align="right">
            <template #default="{ row }">¥{{ Number(row.price || 0).toFixed(2) }}</template>
          </el-table-column>
          <el-table-column prop="sellerId" label="卖家ID" width="90" />
          <el-table-column prop="createdAt" label="发布时间" width="180" />
        </el-table>
        <el-empty
          v-if="!(courseDetail.listings || []).length"
          description="当前课程还没有在售的二手书"
          :image-size="64"
        />
      </template>
    </el-card>

    <!-- 新增 / 修改绑定 -->
    <el-dialog
      v-model="dialogVisible"
      :title="editingId ? '修改教材与课程绑定' : '添加教材与课程绑定'"
      width="780px"
      @closed="onDialogClosed"
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-width="96px">
        <div class="form-section-title">课程信息</div>

        <template v-if="!editingId">
          <el-form-item label="课程来源">
            <el-radio-group v-model="form.courseMode">
              <el-radio-button value="existing">选择已有课程</el-radio-button>
              <el-radio-button value="new">新建课程</el-radio-button>
            </el-radio-group>
          </el-form-item>
          <el-form-item v-if="form.courseMode === 'existing'" label="课程" prop="courseId">
            <el-select v-model="form.courseId" filterable placeholder="请选择课程" style="width: 100%">
              <el-option
                v-for="c in courseOptions"
                :key="c.id"
                :label="`${c.code} ${c.name}${c.college ? '（' + c.college + '）' : ''}`"
                :value="c.id"
              />
            </el-select>
          </el-form-item>
        </template>

        <template v-if="form.courseMode === 'new' || editingId">
          <el-row :gutter="12">
            <el-col :span="12">
              <el-form-item label="课程号" prop="courseCode">
                <el-input v-model="form.courseCode" placeholder="如 MATH101" maxlength="32" />
              </el-form-item>
            </el-col>
            <el-col :span="12">
              <el-form-item label="课程名称" prop="courseName">
                <el-input v-model="form.courseName" placeholder="如 高等数学 A（上）" maxlength="64" />
              </el-form-item>
            </el-col>
            <el-col :span="12">
              <el-form-item label="二级学院">
                <el-select
                  v-if="!context.restricted"
                  v-model="form.collegeId"
                  filterable
                  placeholder="选择二级学院"
                  style="width: 100%"
                  @change="onFormCollegeChange"
                >
                  <el-option
                    v-for="c in context.colleges || []"
                    :key="c.id"
                    :label="collegeLabel(c)"
                    :value="c.id"
                  />
                </el-select>
                <el-input v-else :model-value="context.collegeName || context.college?.name || ''" disabled />
              </el-form-item>
            </el-col>
            <el-col :span="12">
              <el-form-item label="适用专业">
                <el-select
                  v-model="form.majorId"
                  filterable
                  clearable
                  placeholder="选择专业"
                  style="width: 100%"
                  @change="onFormMajorChange"
                >
                  <el-option
                    v-for="m in formMajorOptions"
                    :key="m.id"
                    :label="majorLabel(m)"
                    :value="m.id"
                  />
                </el-select>
              </el-form-item>
            </el-col>
            <el-col :span="12">
              <el-form-item label="学期">
                <el-input v-model="form.term" placeholder="如 2026-2027-1" maxlength="16" />
              </el-form-item>
            </el-col>
            <el-col :span="12">
              <el-form-item label="授课教师">
                <el-input v-model="form.teacher" placeholder="选填" maxlength="32" />
              </el-form-item>
            </el-col>
            <el-col :span="12">
              <el-form-item label="学分">
                <el-input-number v-model="form.credit" :min="0" :max="30" :step="0.5" style="width: 100%" />
              </el-form-item>
            </el-col>
          </el-row>
        </template>

        <div class="form-section-title">教材信息</div>
        <template v-if="!editingId">
          <el-form-item label="教材来源">
            <el-radio-group v-model="form.textbookMode">
              <el-radio-button value="existing">选择已有教材</el-radio-button>
              <el-radio-button value="new">新教材（按 ISBN 建/复用）</el-radio-button>
            </el-radio-group>
          </el-form-item>
          <el-form-item v-if="form.textbookMode === 'existing'" label="教材" prop="textbookId">
            <el-select
              v-model="form.textbookId"
              filterable
              placeholder="按书名 / ISBN 搜索"
              style="width: 100%"
            >
              <el-option
                v-for="b in textbookOptions"
                :key="b.id"
                :label="`${b.title}（${b.isbn13}）`"
                :value="b.id"
              />
            </el-select>
          </el-form-item>
        </template>

        <template v-if="!editingId && form.textbookMode === 'new'">
          <el-row :gutter="12">
            <el-col :span="12">
              <el-form-item label="教材 ISBN" prop="isbn13">
                <el-input v-model="form.isbn13" placeholder="13 位 ISBN" maxlength="13" />
              </el-form-item>
            </el-col>
            <el-col :span="12">
              <el-form-item label="教材名称" prop="textbookTitle">
                <el-input v-model="form.textbookTitle" placeholder="书名" maxlength="128" />
              </el-form-item>
            </el-col>
            <el-col :span="12">
              <el-form-item label="作者">
                <el-input v-model="form.textbookAuthor" maxlength="64" />
              </el-form-item>
            </el-col>
            <el-col :span="12">
              <el-form-item label="出版社">
                <el-input v-model="form.textbookPublisher" maxlength="64" />
              </el-form-item>
            </el-col>
            <el-col :span="12">
              <el-form-item label="版次">
                <el-input v-model="form.textbookEdition" maxlength="32" />
              </el-form-item>
            </el-col>
            <el-col :span="12">
              <el-form-item label="定价">
                <el-input-number v-model="form.textbookPrice" :min="0" :precision="2" :step="1" style="width: 100%" />
              </el-form-item>
            </el-col>
          </el-row>
        </template>
        <template v-if="editingId">
          <el-form-item label="当前教材">
            <span>{{ editingTextbookLabel }}</span>
            <div class="muted">如需更换教材，请在下方「更换教材」里重新选择；不选则保持不变</div>
          </el-form-item>
          <el-form-item label="更换教材">
            <el-select v-model="form.textbookId" filterable clearable placeholder="不更换则留空" style="width: 100%">
              <el-option
                v-for="b in textbookOptions"
                :key="b.id"
                :label="`${b.title}（${b.isbn13}）`"
                :value="b.id"
              />
            </el-select>
          </el-form-item>
        </template>

        <div class="form-section-title">绑定关系</div>
        <el-row :gutter="12">
          <el-col :span="12">
            <el-form-item label="适用年级" prop="gradeIds">
              <el-select v-model="form.gradeIds" multiple placeholder="可多选" style="width: 100%">
                <el-option v-for="g in grades" :key="g.id" :label="gradeLabel(g)" :value="g.id" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="绑定类型">
              <el-radio-group v-model="form.bindType">
                <el-radio-button value="REQUIRED">必选</el-radio-button>
                <el-radio-button value="REFERENCE">参考</el-radio-button>
              </el-radio-group>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="适用学期">
              <el-input v-model="form.semester" placeholder="默认取课程学期" maxlength="16" />
            </el-form-item>
          </el-col>
        </el-row>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submitBinding">保存</el-button>
      </template>
    </el-dialog>

    <!-- 导入结果 -->
    <el-dialog v-model="resultVisible" title="导入结果" width="680px">
      <el-row :gutter="12" class="result-row">
        <el-col :span="8"><div class="result-box"><strong>{{ result?.created ?? 0 }}</strong><small>新增绑定</small></div></el-col>
        <el-col :span="8"><div class="result-box"><strong>{{ result?.updated ?? 0 }}</strong><small>更新已有绑定</small></div></el-col>
        <el-col :span="8"><div class="result-box danger"><strong>{{ result?.failed?.length ?? 0 }}</strong><small>失败行</small></div></el-col>
      </el-row>
      <el-table v-if="result?.failed?.length" :data="result.failed" size="small" border max-height="280">
        <el-table-column prop="line" label="行" width="70" />
        <el-table-column prop="reason" label="原因" min-width="180" />
        <el-table-column prop="raw" label="原始内容" min-width="240" show-overflow-tooltip />
      </el-table>
      <template #footer>
        <el-button type="primary" @click="resultVisible = false">知道了</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  academicCoursePage,
  academicCourseDetail,
  academicContext,
  academicCourseOptions,
  academicGrades,
  academicTextbookOptions,
  academicBindingTemplate,
  importAcademicBindings,
  addAcademicBinding,
  updateAcademicBinding,
  deleteAcademicBinding
} from '@/api/modules'

const route = useRoute()

const loading = ref(false)
const context = ref({ schoolName: '', level: 'SCHOOL', restricted: false, collegeId: 0, collegeName: '', colleges: [] })
const grades = ref([])
const activeGrade = ref('')
const query = reactive({ collegeId: '', majorId: '', keyword: '', page: 1, size: 20 })

const courses = ref([])
const total = ref(0)

const selectedCourse = ref(null)
const detailLoading = ref(false)
const courseDetail = ref({ course: null, bindings: [], listings: [], inSaleCount: 0 })

const courseOptions = ref([])
const textbookOptions = ref([])

const schoolIdParam = () => route.query.schoolId || undefined
const collegeIdParam = () => (context.value.restricted ? undefined : (query.collegeId || undefined))

function collegeLabel(c) {
  if (!c) return ''
  return c.code ? `${c.name}（${c.code}）` : c.name
}

function majorLabel(m) {
  if (!m) return ''
  return m.code ? `${m.name}（${m.code}）` : m.name
}

function gradeLabel(g) {
  if (!g) return ''
  return g.code ? `${g.name}（${g.code}）` : g.name
}

const currentCollege = computed(() => {
  if (context.value.restricted) {
    return context.value.college || (context.value.colleges || [])[0] || null
  }
  return (context.value.colleges || []).find((c) => String(c.id) === String(query.collegeId)) || null
})

const majorOptions = computed(() => {
  const c = currentCollege.value
  return c && Array.isArray(c.majors) ? c.majors : []
})

const headerTitle = computed(() => {
  const school = context.value.schoolName || ''
  let college = ''
  if (context.value.restricted) {
    college = context.value.collegeName || currentCollege.value?.name || ''
  } else {
    college = currentCollege.value?.name || '全部学院'
  }
  return [school, college, '教材与课程绑定'].filter(Boolean).join(' · ')
})

function gradeIdParam() {
  return activeGrade.value ? Number(activeGrade.value) : undefined
}

async function loadContext() {
  const res = await academicContext({
    schoolId: schoolIdParam(),
    collegeId: route.query.collegeId || undefined
  })
  context.value = res || {}
}

async function loadGrades() {
  grades.value = (await academicGrades({ schoolId: schoolIdParam() })) || []
}

async function loadCourses() {
  loading.value = true
  try {
    const res = await academicCoursePage({
      schoolId: schoolIdParam(),
      collegeId: collegeIdParam(),
      majorId: query.majorId || undefined,
      gradeId: gradeIdParam(),
      keyword: query.keyword || undefined,
      page: query.page,
      size: query.size
    })
    courses.value = res?.records || []
    total.value = Number(res?.total || 0)
  } finally {
    loading.value = false
  }
}

function reloadCourses() {
  query.page = 1
  loadCourses()
}

function onCollegeChange() {
  query.majorId = ''
  reloadCourses()
}

function onGradeChange() {
  reloadCourses()
}

function pickAllGrades() {
  if (activeGrade.value === '') return
  activeGrade.value = ''
  reloadCourses()
}


async function openCourse(row) {
  selectedCourse.value = row
  courseDetail.value = { course: row, bindings: [], listings: [], inSaleCount: row.inSaleCount || 0 }
  window.scrollTo({ top: 0 })
  await loadCourseDetail()
}

async function loadCourseDetail() {
  if (!selectedCourse.value) return
  detailLoading.value = true
  try {
    const res = await academicCourseDetail(selectedCourse.value.id, {
      schoolId: schoolIdParam(),
      collegeId: collegeIdParam()
    })
    courseDetail.value = res || courseDetail.value
  } finally {
    detailLoading.value = false
  }
}

function backToCourses() {
  selectedCourse.value = null
  courseDetail.value = { course: null, bindings: [], listings: [], inSaleCount: 0 }
  loadCourses()
}

async function loadOptions() {
  const [courseList, books] = await Promise.all([
    academicCourseOptions({ schoolId: schoolIdParam(), collegeId: collegeIdParam() }),
    academicTextbookOptions({})
  ])
  courseOptions.value = courseList || []
  textbookOptions.value = books || []
}

// ---------- 模板 / 导入 ----------
const fileInput = ref(null)
const resultVisible = ref(false)
const result = ref(null)

async function downloadTemplate() {
  const res = await academicBindingTemplate()
  const bin = atob(res.contentBase64 || '')
  const bytes = new Uint8Array(bin.length)
  for (let i = 0; i < bin.length; i++) bytes[i] = bin.charCodeAt(i)
  const blob = new Blob([bytes], {
    type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet'
  })
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = res.fileName || '教材与课程绑定导入模板.xlsx'
  document.body.appendChild(a)
  a.click()
  a.remove()
  URL.revokeObjectURL(url)
}

function chooseFile() {
  if (fileInput.value) {
    fileInput.value.value = ''
    fileInput.value.click()
  }
}

async function onFileChange(e) {
  const file = e.target.files && e.target.files[0]
  if (!file) return
  if (!/\.xlsx$/i.test(file.name)) {
    ElMessage.warning('请选择 .xlsx 格式的 Excel 文件')
    return
  }
  const base64 = await readAsBase64(file)
  const res = await importAcademicBindings(
    { fileName: file.name, contentBase64: base64 },
    { schoolId: schoolIdParam() }
  )
  result.value = res
  resultVisible.value = true
  ElMessage.success(`导入完成：新增 ${res?.created ?? 0} 条，更新 ${res?.updated ?? 0} 条`)
  query.page = 1
  await loadCourses()
}

function readAsBase64(file) {
  return new Promise((resolve, reject) => {
    const reader = new FileReader()
    reader.onload = () => {
      const text = String(reader.result || '')
      resolve(text.includes(',') ? text.slice(text.indexOf(',') + 1) : text)
    }
    reader.onerror = () => reject(new Error('读取文件失败'))
    reader.readAsDataURL(file)
  })
}

// ---------- 新增 / 修改 ----------
const dialogVisible = ref(false)
const editingId = ref(null)
const saving = ref(false)
const formRef = ref(null)

const emptyForm = () => ({
  courseMode: 'existing',
  courseId: null,
  courseCode: '',
  courseName: '',
  collegeId: context.value.restricted ? context.value.collegeId || context.value.college?.id || null : null,
  college: context.value.restricted ? context.value.collegeName || '' : '',
  majorId: null,
  major: '',
  term: '',
  teacher: '',
  credit: 0,
  textbookMode: 'existing',
  textbookId: null,
  isbn13: '',
  textbookTitle: '',
  textbookAuthor: '',
  textbookPublisher: '',
  textbookEdition: '',
  textbookPrice: 0,
  textbookCoverUrl: '',
  gradeIds: [],
  bindType: 'REQUIRED',
  semester: ''
})
const form = reactive(emptyForm())

const formMajorOptions = computed(() => {
  const c = (context.value.colleges || []).find((x) => String(x.id) === String(form.collegeId))
  return c && Array.isArray(c.majors) ? c.majors : []
})

const rules = computed(() => {
  const r = {
    textbookId: [],
    isbn13: [],
    textbookTitle: [],
    courseId: [],
    courseCode: [],
    courseName: []
  }
  if (!editingId.value) {
    if (form.courseMode === 'existing') r.courseId = [{ required: true, message: '请选择课程', trigger: 'change' }]
    if (form.textbookMode === 'existing') r.textbookId = [{ required: true, message: '请选择教材', trigger: 'change' }]
  }
  if (form.courseMode === 'new' || editingId.value) {
    r.courseCode = [{ required: true, message: '课程号不能为空', trigger: 'blur' }]
    r.courseName = [{ required: true, message: '课程名称不能为空', trigger: 'blur' }]
  }
  if (!editingId.value && form.textbookMode === 'new') {
    r.isbn13 = [{ required: true, message: '教材 ISBN 不能为空', trigger: 'blur' }]
    r.textbookTitle = [{ required: true, message: '教材名称不能为空', trigger: 'blur' }]
  }
  return r
})

const editingTextbookLabel = ref('')

function resetForm(data) {
  Object.assign(form, emptyForm(), data || {})
}

function onFormCollegeChange(id) {
  const c = (context.value.colleges || []).find((x) => String(x.id) === String(id))
  form.college = c ? c.name : ''
  form.majorId = null
  form.major = ''
}

function onFormMajorChange(id) {
  const m = formMajorOptions.value.find((x) => String(x.id) === String(id))
  form.major = m ? m.name : ''
}

/** course 有值：从课程详情进入「添加绑定教材」时预选该课程；无值：头部「添加」新建或选已有课程 */
function openCreate(course) {
  editingId.value = null
  if (course && course.id) {
    resetForm({
      courseMode: 'existing',
      courseId: course.id,
      collegeId: course.collegeId || null,
      college: course.college || '',
      majorId: course.majorId || null,
      major: course.major || ''
    })
  } else {
    resetForm({})
  }
  if (formRef.value) formRef.value.clearValidate()
  dialogVisible.value = true
}

function openEdit(row) {
  editingId.value = row.bindingId
  editingTextbookLabel.value = `${row.textbookTitle || '—'}（${row.textbookIsbn13 || '—'}）`
  resetForm({
    courseMode: 'existing',
    courseId: row.courseId,
    courseCode: row.courseCode || '',
    courseName: row.courseName || '',
    collegeId: row.collegeId && row.collegeId > 0 ? row.collegeId : null,
    college: row.college || '',
    majorId: row.majorId && row.majorId > 0 ? row.majorId : null,
    major: row.major || '',
    term: row.term || '',
    teacher: row.teacher || '',
    credit: row.credit != null ? Number(row.credit) : 0,
    textbookMode: 'existing',
    textbookId: null,
    isbn13: row.textbookIsbn13 || '',
    textbookTitle: row.textbookTitle || '',
    textbookAuthor: row.textbookAuthor || '',
    textbookPublisher: row.textbookPublisher || '',
    textbookEdition: row.textbookEdition || '',
    textbookPrice: row.textbookPrice != null ? Number(row.textbookPrice) : 0,
    gradeIds: Array.isArray(row.gradeIds) ? [...row.gradeIds] : [],
    bindType: row.bindType || 'REQUIRED',
    semester: row.semester || ''
  })
  if (formRef.value) formRef.value.clearValidate()
  dialogVisible.value = true
}

function onDialogClosed() {
  editingId.value = null
}

function buildPayload() {
  const p = {
    gradeIds: form.gradeIds || [],
    bindType: form.bindType,
    semester: form.semester || '',
    teacher: form.teacher || ''
  }
  if (editingId.value) {
    // 修改：可改课程信息；更换教材时传 textbookId，否则保持
    p.courseId = form.courseId
    p.courseCode = form.courseCode
    p.courseName = form.courseName
    p.collegeId = form.collegeId || null
    p.college = form.college
    p.majorId = form.majorId || null
    p.major = form.major
    p.term = form.term
    p.teacher = form.teacher
    p.credit = form.credit
    if (form.textbookId) p.textbookId = form.textbookId
    return p
  }
  if (form.courseMode === 'existing') {
    // 引用已有课程：只传 courseId，避免用空值覆盖课程原有字段
    p.courseId = form.courseId
    delete p.teacher
  } else {
    p.courseCode = form.courseCode
    p.courseName = form.courseName
    p.collegeId = form.collegeId || null
    p.college = form.college
    p.majorId = form.majorId || null
    p.major = form.major
    p.term = form.term
    p.teacher = form.teacher
    p.credit = form.credit
  }
  if (form.textbookMode === 'existing') {
    p.textbookId = form.textbookId
  } else {
    p.isbn13 = form.isbn13
    p.textbookTitle = form.textbookTitle
    p.textbookAuthor = form.textbookAuthor
    p.textbookPublisher = form.textbookPublisher
    p.textbookEdition = form.textbookEdition
    p.textbookPrice = form.textbookPrice
  }
  return p
}

async function submitBinding() {
  if (formRef.value) {
    const ok = await formRef.value.validate().catch(() => false)
    if (!ok) return
  }
  saving.value = true
  try {
    const payload = buildPayload()
    const params = { schoolId: schoolIdParam() }
    if (editingId.value) {
      await updateAcademicBinding(editingId.value, payload, params)
      ElMessage.success('绑定关系已更新')
    } else {
      await addAcademicBinding(payload, params)
      ElMessage.success('绑定关系已添加')
    }
    dialogVisible.value = false
    await Promise.all([loadOptions(), loadCourses()])
    if (selectedCourse.value) await loadCourseDetail()
  } finally {
    saving.value = false
  }
}

async function removeBinding(row) {
  try {
    await ElMessageBox.confirm('确认删除这条教材—课程绑定？只解除绑定，不会删除教材和课程', '删除绑定', {
      confirmButtonText: '删除',
      cancelButtonText: '取消',
      type: 'warning'
    })
  } catch {
    return
  }
  await deleteAcademicBinding(row.bindingId, { schoolId: schoolIdParam() })
  ElMessage.success('已解绑')
  await loadCourseDetail()
  await loadCourses()
}

onMounted(async () => {
  await loadContext()
  await loadGrades()
  await Promise.all([loadCourses(), loadOptions()])
})
</script>

<style scoped>
.title-actions {
  display: flex;
  gap: 8px;
  align-items: center;
}
.hidden-file {
  display: none;
}
.grade-tabs {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 4px 18px;
  margin-top: 4px;
  padding-bottom: 2px;
  border-bottom: 1px solid var(--el-border-color-light);
}
.grade-tab {
  position: relative;
  padding: 10px 0;
  border: none;
  background: transparent;
  font-size: 14px;
  line-height: 1;
  color: var(--el-text-color-regular);
  cursor: pointer;
}
.grade-tab:hover {
  color: var(--el-color-primary);
}
.grade-tab.active {
  color: var(--el-color-primary);
  font-weight: 600;
}
.grade-tab.active::after {
  content: '';
  position: absolute;
  left: 0;
  right: 0;
  bottom: -3px;
  height: 2px;
  background: var(--el-color-primary);
}
.grade-tag {
  margin: 2px 4px 2px 0;
}
.code-tip {
  color: var(--el-text-color-secondary);
}
.clickable-table :deep(.el-table__row) {
  cursor: pointer;
}
.book-cell {
  display: flex;
  align-items: center;
  gap: 8px;
}
.cover {
  width: 36px;
  height: 48px;
  border-radius: 4px;
  flex: none;
}
.pagination-wrap {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}
.detail-head {
  margin-bottom: 8px;
}
.course-summary {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 12px;
  padding: 14px 16px;
  border-radius: 10px;
  background: var(--el-fill-color-light);
}
.course-summary h3 {
  margin: 0 0 4px;
  font-size: 18px;
}
.course-summary p {
  margin: 0 0 6px;
}
.grade-line {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 4px;
}
.summary-actions {
  flex: none;
}
.sub-title {
  margin: 18px 0 10px;
  font-size: 14px;
  font-weight: 600;
}
.form-section-title {
  margin: 4px 0 12px;
  padding-left: 8px;
  border-left: 3px solid var(--el-color-primary);
  font-weight: 600;
  font-size: 14px;
  line-height: 1.2;
}
.result-row {
  margin-bottom: 12px;
}
.result-box {
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: 10px 12px;
  border-radius: 10px;
  background: var(--el-fill-color-light);
}
.result-box strong {
  font-size: 20px;
}
.result-box.danger strong {
  color: var(--el-color-danger);
}
</style>

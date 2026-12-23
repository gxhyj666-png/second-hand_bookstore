<template>
  <div>
    <div class="page-title">
      <div>
        <h2>{{ headerTitle }}</h2>
        <p>按年级查看当前最新课程与绑定的教材；一行是一条「教材—课程绑定」关系，可单独新增、修改、删除或 xlsx 批量导入</p>
      </div>
      <div class="title-actions">
        <el-button @click="downloadTemplate">下载模板</el-button>
        <el-button @click="chooseFile">导入 xlsx</el-button>
        <el-button type="primary" @click="openCreate">添加</el-button>
        <input ref="fileInput" type="file" accept=".xlsx" class="hidden-file" @change="onFileChange" />
      </div>
    </div>

    <el-card class="page-card" shadow="never">
      <div class="toolbar">
        <el-select
          v-if="!context.restricted"
          v-model="query.collegeId"
          placeholder="全部学院"
          clearable
          style="width: 200px"
          @change="reload"
        >
          <el-option label="全部学院" value="" />
          <el-option v-for="c in context.colleges || []" :key="c.id" :label="c.name" :value="c.id" />
        </el-select>
        <el-tag v-else type="info" effect="plain">{{ context.collegeName || '本学院' }}</el-tag>
        <el-input
          v-model="query.keyword"
          placeholder="课程号 / 课程名 / 教材 / ISBN"
          clearable
          style="width: 240px"
          @keyup.enter="reload"
        />
        <el-button type="primary" @click="reload">查询</el-button>
        <div class="spacer"></div>
        <span class="muted">共 {{ total }} 条绑定</span>
      </div>

      <el-tabs v-model="activeGrade" class="grade-tabs" @tab-change="onGradeChange">
        <el-tab-pane label="全部年级" name="" />
        <el-tab-pane v-for="g in grades" :key="g.id" :label="g.name" :name="String(g.id)" />
      </el-tabs>

      <el-table :data="rows" v-loading="loading" border>
        <el-table-column prop="courseCode" label="课程号" width="110" />
        <el-table-column label="课程名称" min-width="160">
          <template #default="{ row }">
            <div>{{ row.courseName || '—' }}</div>
            <small class="muted">{{ row.term || '—' }}<template v-if="row.teacher"> · {{ row.teacher }}</template></small>
          </template>
        </el-table-column>
        <el-table-column prop="college" label="学院" min-width="130" show-overflow-tooltip>
          <template #default="{ row }">{{ row.college || '—' }}</template>
        </el-table-column>
        <el-table-column label="适用年级" min-width="140">
          <template #default="{ row }">
            <template v-if="(row.gradeNames || []).length">
              <el-tag v-for="g in row.gradeNames" :key="g" size="small" class="grade-tag">{{ g }}</el-tag>
            </template>
            <span v-else class="muted">—</span>
          </template>
        </el-table-column>
        <el-table-column label="教材" min-width="230">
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
        <el-table-column label="来源" width="86" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="row.source === 'IMPORT' || row.source === 'XLSX' ? 'warning' : 'info'">
              {{ row.source === 'MANUAL' ? '手动' : '导入' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="130" align="center" fixed="right">
          <template #default="{ row }">
            <el-button type="primary" link @click="openEdit(row)">修改</el-button>
            <el-button type="danger" link @click="removeBinding(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>

      <el-empty
        v-if="!loading && !rows.length"
        :description="activeGrade ? '该年级暂无已绑定教材的课程' : '暂无教材与课程绑定，可点击「添加」或导入 xlsx'"
        :image-size="72"
      />

      <div class="pagination-wrap">
        <el-pagination
          v-model:current-page="query.page"
          :page-size="query.size"
          :total="total"
          layout="prev, pager, next, total"
          background
          @current-change="load"
        />
      </div>
    </el-card>

    <!-- 新增 / 修改绑定 -->
    <el-dialog
      v-model="dialogVisible"
      :title="editingId ? '修改教材与课程绑定' : '添加教材与课程绑定'"
      width="760px"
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
            <el-select
              v-model="form.courseId"
              filterable
              placeholder="请选择课程"
              style="width: 100%"
              @change="onCoursePick"
            >
              <el-option
                v-for="c in courseOptions"
                :key="c.id"
                :label="`${c.code} ${c.name}${c.college ? '（' + c.college + '）' : ''}`"
                :value="c.id"
              />
            </el-select>
            <div v-if="pickedCourse" class="picked-hint">
              {{ pickedCourse.name }} · {{ pickedCourse.college || '未填学院' }} · {{ pickedCourse.term || '未填学期' }}
              <template v-if="pickedCourse.teacher"> · {{ pickedCourse.teacher }}</template>
            </div>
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
              <el-form-item label="开课学院">
                <el-select
                  v-if="!context.restricted"
                  v-model="form.college"
                  filterable
                  allow-create
                  default-first-option
                  placeholder="选择或输入学院"
                  style="width: 100%"
                >
                  <el-option v-for="c in context.colleges || []" :key="c.id" :label="c.name" :value="c.name" />
                </el-select>
                <el-input v-else :model-value="context.collegeName" disabled />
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
              @change="onTextbookPick"
            >
              <el-option
                v-for="b in textbookOptions"
                :key="b.id"
                :label="`${b.title}（${b.isbn13}）`"
                :value="b.id"
              />
            </el-select>
            <div v-if="pickedTextbook" class="picked-hint">
              {{ pickedTextbook.title }} · {{ [pickedTextbook.author, pickedTextbook.publisher, pickedTextbook.edition].filter(Boolean).join(' · ') || '—' }}
            </div>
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
        <el-form-item v-if="editingId" label="当前教材">
          <span>{{ editingTextbookLabel }}</span>
          <div class="muted">如需更换教材，请在下方「更换教材」里重新选择；不选则保持不变</div>
        </el-form-item>
        <el-form-item v-if="editingId" label="更换教材">
          <el-select
            v-model="form.textbookId"
            filterable
            clearable
            placeholder="不更换则留空"
            style="width: 100%"
            @change="onTextbookPick"
          >
            <el-option
              v-for="b in textbookOptions"
              :key="b.id"
              :label="`${b.title}（${b.isbn13}）`"
              :value="b.id"
            />
          </el-select>
        </el-form-item>

        <div class="form-section-title">绑定关系</div>
        <el-row :gutter="12">
          <el-col :span="12">
            <el-form-item label="适用年级" prop="gradeIds">
              <el-select v-model="form.gradeIds" multiple placeholder="可多选" style="width: 100%">
                <el-option v-for="g in grades" :key="g.id" :label="g.name" :value="g.id" />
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
  academicBindings,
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
const rows = ref([])
const total = ref(0)
const context = ref({ schoolName: '', level: 'SCHOOL', restricted: false, collegeName: '', colleges: [] })
const grades = ref([])
const activeGrade = ref('')
const query = reactive({ collegeId: '', keyword: '', page: 1, size: 20 })

const courseOptions = ref([])
const textbookOptions = ref([])

const headerTitle = computed(() => {
  const school = context.value.schoolName || ''
  const college = context.value.restricted
    ? context.value.collegeName
    : (collegeNameOf(query.collegeId) || '全部学院')
  return [school, college, '教材与课程绑定'].filter(Boolean).join(' · ')
})

function collegeNameOf(id) {
  if (!id) return ''
  const hit = (context.value.colleges || []).find((c) => String(c.id) === String(id))
  return hit ? hit.name : ''
}

function gradeIdParam() {
  return activeGrade.value ? Number(activeGrade.value) : undefined
}

async function loadContext() {
  const res = await academicContext({
    schoolId: route.query.schoolId || undefined,
    collegeId: route.query.collegeId || undefined
  })
  context.value = res || {}
}

async function loadGrades() {
  grades.value = (await academicGrades({ schoolId: route.query.schoolId || undefined })) || []
}

async function loadBindings() {
  loading.value = true
  try {
    const res = await academicBindings({
      schoolId: route.query.schoolId || undefined,
      collegeId: context.value.restricted ? undefined : (query.collegeId || undefined),
      gradeId: gradeIdParam(),
      keyword: query.keyword || undefined,
      page: query.page,
      size: query.size
    })
    rows.value = res.records || []
    total.value = res.total || 0
  } finally {
    loading.value = false
  }
}

function reload() {
  query.page = 1
  loadBindings()
}

function onGradeChange() {
  query.page = 1
  loadBindings()
}

async function loadOptions() {
  const [courses, books] = await Promise.all([
    academicCourseOptions({
      schoolId: route.query.schoolId || undefined,
      collegeId: context.value.restricted ? undefined : (query.collegeId || undefined)
    }),
    academicTextbookOptions({})
  ])
  courseOptions.value = courses || []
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
    { schoolId: route.query.schoolId || undefined }
  )
  result.value = res
  resultVisible.value = true
  ElMessage.success(`导入完成：新增 ${res?.created ?? 0} 条，更新 ${res?.updated ?? 0} 条`)
  query.page = 1
  await loadBindings()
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
  college: context.value.restricted ? context.value.collegeName || '' : '',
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

const pickedCourse = computed(() => courseOptions.value.find((c) => c.id === form.courseId) || null)
const pickedTextbook = computed(() => textbookOptions.value.find((b) => b.id === form.textbookId) || null)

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
  } else {
    r.courseCode = [{ required: true, message: '课程号不能为空', trigger: 'blur' }]
    r.courseName = [{ required: true, message: '课程名称不能为空', trigger: 'blur' }]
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

function openCreate() {
  editingId.value = null
  resetForm({})
  if (formRef.value) formRef.value.clearValidate()
  dialogVisible.value = true
}

function onCoursePick() {
  // 选择已有课程时无需填课程字段
}

function onTextbookPick() {
  // 选择已有教材时无需填教材字段
}

function openEdit(row) {
  editingId.value = row.bindingId
  editingTextbookLabel.value = `${row.textbookTitle || '—'}（${row.textbookIsbn13 || '—'}）`
  resetForm({
    courseMode: 'existing',
    courseId: row.courseId,
    courseCode: row.courseCode || '',
    courseName: row.courseName || '',
    college: row.college || '',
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
    p.college = form.college
    p.major = form.major
    p.term = form.term
    p.teacher = form.teacher
    p.credit = form.credit
    if (form.textbookId) p.textbookId = form.textbookId
    return p
  }
  if (form.courseMode === 'existing') {
    p.courseId = form.courseId
  } else {
    p.courseCode = form.courseCode
    p.courseName = form.courseName
    p.college = form.college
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
    const params = { schoolId: route.query.schoolId || undefined }
    if (editingId.value) {
      await updateAcademicBinding(editingId.value, payload, params)
      ElMessage.success('绑定关系已更新')
    } else {
      await addAcademicBinding(payload, params)
      ElMessage.success('绑定关系已添加')
    }
    dialogVisible.value = false
    await Promise.all([loadBindings(), loadOptions()])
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
  await deleteAcademicBinding(row.bindingId, { schoolId: route.query.schoolId || undefined })
  ElMessage.success('已解绑')
  await loadBindings()
}

onMounted(async () => {
  await loadContext()
  await loadGrades()
  await Promise.all([loadBindings(), loadOptions()])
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
  margin-top: 4px;
}
.grade-tag {
  margin: 2px 4px 2px 0;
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
.form-section-title {
  margin: 4px 0 12px;
  padding-left: 8px;
  border-left: 3px solid var(--el-color-primary);
  font-weight: 600;
  font-size: 14px;
  line-height: 1.2;
}
.picked-hint {
  margin-top: 4px;
  color: var(--el-text-color-secondary);
  font-size: 12px;
  line-height: 1.4;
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

<template>
  <div>
    <div class="page-title">
      <div>
        <h2>基础数据</h2>
        <p>维护平台图书类别、学校与年级基础字典；年级的 schoolId=0 表示平台通用</p>
      </div>
    </div>

    <el-card class="page-card" shadow="never">
      <el-tabs v-model="activeTab" @tab-change="onTabChange">
        <!-- ================= 图书类别 ================= -->
        <el-tab-pane label="图书类别" name="categories">
          <div class="toolbar">
            <span class="muted">共 {{ categories.length }} 个类别</span>
            <div class="spacer"></div>
            <el-button type="primary" icon="Plus" @click="openCategoryDialog()">新增类别</el-button>
          </div>
          <el-table :data="categories" v-loading="loading.categories" border>
            <el-table-column prop="id" label="ID" width="70" />
            <el-table-column prop="name" label="类别名称" min-width="160" />
            <el-table-column prop="sort" label="排序" width="90" align="center" />
            <el-table-column label="状态" width="100" align="center">
              <template #default="{ row }">
                <el-tag size="small" :type="row.status === 'DISABLED' ? 'info' : 'success'">
                  {{ statusText(row.status) }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="150" align="center">
              <template #default="{ row }">
                <el-button type="primary" link @click="openCategoryDialog(row)">编辑</el-button>
                <el-button type="danger" link @click="removeCategory(row)">删除</el-button>
              </template>
            </el-table-column>
          </el-table>
          <el-empty v-if="!loading.categories && !categories.length" description="还没有图书类别" :image-size="72" />
        </el-tab-pane>

        <!-- ================= 学校 ================= -->
        <el-tab-pane label="学校" name="schools">
          <div class="toolbar">
            <span class="muted">共 {{ schools.length }} 所学校</span>
            <div class="spacer"></div>
            <el-button type="primary" icon="Plus" @click="openSchoolDialog()">新增学校</el-button>
          </div>
          <el-table :data="schools" v-loading="loading.schools" border>
            <el-table-column prop="id" label="ID" width="70" />
            <el-table-column prop="name" label="学校名称" min-width="170" />
            <el-table-column label="学校编码" width="120">
              <template #default="{ row }">{{ row.code || '—' }}</template>
            </el-table-column>
            <el-table-column prop="province" label="省份" min-width="100">
              <template #default="{ row }">{{ row.province || '—' }}</template>
            </el-table-column>
            <el-table-column prop="city" label="城市" min-width="100">
              <template #default="{ row }">{{ row.city || '—' }}</template>
            </el-table-column>
            <el-table-column prop="district" label="区县" min-width="100">
              <template #default="{ row }">{{ row.district || '—' }}</template>
            </el-table-column>
            <el-table-column prop="batch" label="招生批次" min-width="110">
              <template #default="{ row }">{{ row.batch || '—' }}</template>
            </el-table-column>
            <el-table-column label="层次" width="90" align="center">
              <template #default="{ row }">{{ levelText(row.level) }}</template>
            </el-table-column>
            <el-table-column prop="studentNum" label="在校生" width="100" align="right">
              <template #default="{ row }">{{ row.studentNum ?? '—' }}</template>
            </el-table-column>
            <el-table-column label="状态" width="90" align="center">
              <template #default="{ row }">
                <el-tag size="small" :type="row.status === 'DISABLED' ? 'info' : 'success'">
                  {{ statusText(row.status) }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="150" align="center">
              <template #default="{ row }">
                <el-button type="primary" link @click="openSchoolDialog(row)">编辑</el-button>
                <el-button type="danger" link @click="removeSchool(row)">删除</el-button>
              </template>
            </el-table-column>
          </el-table>
          <el-empty v-if="!loading.schools && !schools.length" description="还没有学校数据" :image-size="72" />
        </el-tab-pane>

        <!-- ================= 年级 ================= -->
        <el-tab-pane label="年级" name="grades">
          <div class="toolbar">
            <el-select
              v-model="gradeFilter"
              placeholder="全部学校"
              clearable
              class="grade-filter"
              @change="loadGrades"
            >
              <el-option label="全部学校" :value="''" />
              <el-option label="平台通用" :value="0" />
              <el-option v-for="s in schools" :key="s.id" :label="s.name" :value="s.id" />
            </el-select>
            <span class="muted">共 {{ grades.length }} 个年级</span>
            <div class="spacer"></div>
            <el-button type="primary" icon="Plus" @click="openGradeDialog()">新增年级</el-button>
          </div>
          <el-table :data="grades" v-loading="loading.grades" border>
            <el-table-column prop="id" label="ID" width="70" />
            <el-table-column label="所属学校" min-width="170">
              <template #default="{ row }">
                <el-tag v-if="!Number(row.schoolId)" size="small" type="info" effect="plain">平台通用</el-tag>
                <span v-else>{{ row.schoolName || schoolName(row.schoolId) }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="name" label="年级名称" min-width="160" />
            <el-table-column prop="sort" label="排序" width="90" align="center" />
            <el-table-column label="状态" width="100" align="center">
              <template #default="{ row }">
                <el-tag size="small" :type="row.status === 'DISABLED' ? 'info' : 'success'">
                  {{ statusText(row.status) }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="150" align="center">
              <template #default="{ row }">
                <el-button type="primary" link @click="openGradeDialog(row)">编辑</el-button>
                <el-button type="danger" link @click="removeGrade(row)">删除</el-button>
              </template>
            </el-table-column>
          </el-table>
          <el-empty v-if="!loading.grades && !grades.length" description="还没有年级数据" :image-size="72" />
        </el-tab-pane>
      </el-tabs>
    </el-card>

    <!-- ================= 图书类别对话框 ================= -->
    <el-dialog
      v-model="categoryDialog.visible"
      :title="categoryForm.id ? '编辑图书类别' : '新增图书类别'"
      width="440px"
      @closed="resetCategoryForm"
    >
      <el-form ref="categoryFormRef" :model="categoryForm" :rules="categoryRules" label-width="84px">
        <el-form-item label="类别名称" prop="name">
          <el-input v-model="categoryForm.name" maxlength="32" show-word-limit placeholder="例如：高等数学" />
        </el-form-item>
        <el-form-item label="排序" prop="sort">
          <el-input-number v-model="categoryForm.sort" :min="0" :max="9999" controls-position="right" style="width: 100%" />
        </el-form-item>
        <el-form-item label="状态" prop="status">
          <el-radio-group v-model="categoryForm.status">
            <el-radio value="ENABLED">启用</el-radio>
            <el-radio value="DISABLED">停用</el-radio>
          </el-radio-group>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="categoryDialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="categoryDialog.submitting" @click="submitCategory">保存</el-button>
      </template>
    </el-dialog>

    <!-- ================= 学校对话框 ================= -->
    <el-dialog
      v-model="schoolDialog.visible"
      :title="schoolForm.id ? '编辑学校' : '新增学校'"
      width="680px"
      top="6vh"
      @closed="resetSchoolForm"
    >
      <el-form ref="schoolFormRef" :model="schoolForm" :rules="schoolRules" label-width="88px">
        <el-row :gutter="16">
          <el-col :xs="24" :sm="12">
            <el-form-item label="学校名称" prop="name">
              <el-input v-model="schoolForm.name" maxlength="64" placeholder="例如：桂林航天工业学院" />
            </el-form-item>
          </el-col>
          <el-col :xs="24" :sm="12">
            <el-form-item label="学校编码" prop="code">
              <el-input v-model="schoolForm.code" maxlength="32" placeholder="教育部学校代码，如 11825" />
            </el-form-item>
          </el-col>
          <el-col :xs="24" :sm="12">
            <el-form-item label="状态" prop="status">
              <el-radio-group v-model="schoolForm.status">
                <el-radio value="ENABLED">启用</el-radio>
                <el-radio value="DISABLED">停用</el-radio>
              </el-radio-group>
            </el-form-item>
          </el-col>
          <el-col :xs="24" :sm="8">
            <el-form-item label="省份" prop="province">
              <el-input v-model="schoolForm.province" maxlength="32" placeholder="广西" />
            </el-form-item>
          </el-col>
          <el-col :xs="24" :sm="8">
            <el-form-item label="城市" prop="city">
              <el-input v-model="schoolForm.city" maxlength="32" placeholder="桂林" />
            </el-form-item>
          </el-col>
          <el-col :xs="24" :sm="8">
            <el-form-item label="区县" prop="district">
              <el-input v-model="schoolForm.district" maxlength="32" placeholder="七星区" />
            </el-form-item>
          </el-col>
          <el-col :xs="24" :sm="12">
            <el-form-item label="招生批次" prop="batch">
              <el-select v-model="schoolForm.batch" filterable allow-create default-first-option placeholder="选择或输入" style="width: 100%">
                <el-option label="本科一批" value="本科一批" />
                <el-option label="本科二批" value="本科二批" />
                <el-option label="专科批" value="专科批" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :xs="24" :sm="12">
            <el-form-item label="办学层次" prop="level">
              <el-select v-model="schoolForm.level" placeholder="请选择" style="width: 100%">
                <el-option label="本科" value="UNDERGRADUATE" />
                <el-option label="专科" value="JUNIOR" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :xs="24" :sm="12">
            <el-form-item label="纬度" prop="latitude">
              <el-input-number
                v-model="schoolForm.latitude"
                :min="-90"
                :max="90"
                :precision="6"
                :step="0.001"
                :controls="false"
                placeholder="例如 22.555"
                style="width: 100%"
              />
            </el-form-item>
          </el-col>
          <el-col :xs="24" :sm="12">
            <el-form-item label="经度" prop="longitude">
              <el-input-number
                v-model="schoolForm.longitude"
                :min="-180"
                :max="180"
                :precision="6"
                :step="0.001"
                :controls="false"
                placeholder="例如 113.883"
                style="width: 100%"
              />
            </el-form-item>
          </el-col>
          <el-col :xs="24" :sm="12">
            <el-form-item label="在校生人数" prop="studentNum">
              <el-input-number
                v-model="schoolForm.studentNum"
                :min="0"
                :max="500000"
                :step="100"
                controls-position="right"
                style="width: 100%"
              />
            </el-form-item>
          </el-col>
          <el-col :xs="24" :sm="12">
            <el-form-item label="学校标签" prop="tags">
              <el-select
                v-model="schoolForm.tagList"
                multiple
                filterable
                allow-create
                default-first-option
                clearable
                placeholder="选择或输入标签，如 985、211、双一流"
                style="width: 100%"
              >
                <el-option v-for="t in SCHOOL_TAG_OPTIONS" :key="t" :label="t" :value="t" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :xs="24" :sm="12">
            <el-form-item label="校长" prop="president">
              <el-input v-model="schoolForm.president" maxlength="64" placeholder="校长姓名" />
            </el-form-item>
          </el-col>
          <el-col :span="24">
            <el-form-item label="学校地址" prop="address">
              <el-input v-model="schoolForm.address" maxlength="255" placeholder="详细地址" />
            </el-form-item>
          </el-col>
          <el-col :span="24">
            <el-form-item label="学校介绍" prop="intro">
              <RichTextEditor v-model="schoolForm.intro" :min-height="180" placeholder="学校简介、办学特色等" />
            </el-form-item>
          </el-col>
        </el-row>
      </el-form>
      <template #footer>
        <el-button @click="schoolDialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="schoolDialog.submitting" @click="submitSchool">保存</el-button>
      </template>
    </el-dialog>

    <!-- ================= 年级对话框 ================= -->
    <el-dialog
      v-model="gradeDialog.visible"
      :title="gradeForm.id ? '编辑年级' : '新增年级'"
      width="460px"
      @closed="resetGradeForm"
    >
      <el-form ref="gradeFormRef" :model="gradeForm" :rules="gradeRules" label-width="84px">
        <el-form-item label="所属学校" prop="schoolId">
          <el-select v-model="gradeForm.schoolId" placeholder="请选择" style="width: 100%">
            <el-option label="平台通用" :value="0" />
            <el-option v-for="s in schools" :key="s.id" :label="s.name" :value="s.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="年级名称" prop="name">
          <el-input v-model="gradeForm.name" maxlength="32" show-word-limit placeholder="例如：2024级 / 大一" />
        </el-form-item>
        <el-form-item label="排序" prop="sort">
          <el-input-number v-model="gradeForm.sort" :min="0" :max="9999" controls-position="right" style="width: 100%" />
        </el-form-item>
        <el-form-item label="状态" prop="status">
          <el-radio-group v-model="gradeForm.status">
            <el-radio value="ENABLED">启用</el-radio>
            <el-radio value="DISABLED">停用</el-radio>
          </el-radio-group>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="gradeDialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="gradeDialog.submitting" @click="submitGrade">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import RichTextEditor from '@/components/RichTextEditor.vue'
import {
  adminCategories,
  adminGrades,
  adminSchools,
  deleteAdminCategory,
  deleteAdminGrade,
  deleteAdminSchool,
  saveAdminCategory,
  saveAdminGrade,
  saveAdminSchool
} from '@/api/modules'

const activeTab = ref('categories')

const loading = reactive({ categories: false, schools: false, grades: false })
const categories = ref([])
const schools = ref([])
const grades = ref([])
const gradeFilter = ref('')

const statusText = (v) => (v === 'DISABLED' ? '停用' : '启用')
const levelText = (v) => ({ UNDERGRADUATE: '本科', JUNIOR: '专科' }[v] || v || '—')
const schoolName = (id) => {
  const hit = schools.value.find((s) => String(s.id) === String(id))
  return hit ? hit.name : '—'
}

function normalizeList(res) {
  if (Array.isArray(res)) return res
  if (res && Array.isArray(res.records)) return res.records
  return []
}

// ================= 列表加载 =================
async function loadCategories() {
  loading.categories = true
  try {
    categories.value = normalizeList(await adminCategories())
  } finally {
    loading.categories = false
  }
}

async function loadSchools() {
  loading.schools = true
  try {
    schools.value = normalizeList(await adminSchools())
  } finally {
    loading.schools = false
  }
}

async function loadGrades() {
  loading.grades = true
  try {
    const params = {}
    if (gradeFilter.value !== '' && gradeFilter.value != null) params.schoolId = gradeFilter.value
    grades.value = normalizeList(await adminGrades(params))
  } finally {
    loading.grades = false
  }
}

function onTabChange(name) {
  if (name === 'categories') loadCategories()
  else if (name === 'schools') loadSchools()
  else if (name === 'grades') {
    loadSchools()
    loadGrades()
  }
}

// ================= 图书类别 =================
const categoryFormRef = ref(null)
const categoryDialog = reactive({ visible: false, submitting: false })
const categoryForm = reactive({ id: null, name: '', sort: 0, status: 'ENABLED' })
const categoryRules = {
  name: [{ required: true, message: '请输入类别名称', trigger: 'blur' }]
}

function resetCategoryForm() {
  categoryFormRef.value?.clearValidate()
  Object.assign(categoryForm, { id: null, name: '', sort: 0, status: 'ENABLED' })
}

function openCategoryDialog(row) {
  resetCategoryForm()
  if (row) {
    Object.assign(categoryForm, {
      id: row.id,
      name: row.name || '',
      sort: Number(row.sort) || 0,
      status: row.status || 'ENABLED'
    })
  }
  categoryDialog.visible = true
}

async function submitCategory() {
  const valid = await categoryFormRef.value?.validate().catch(() => false)
  if (!valid) return
  const name = categoryForm.name.trim()
  if (!name) {
    ElMessage.warning('请填写类别名称')
    return
  }
  categoryDialog.submitting = true
  try {
    const payload = { name, sort: Number(categoryForm.sort) || 0, status: categoryForm.status || 'ENABLED' }
    if (categoryForm.id) payload.id = categoryForm.id
    await saveAdminCategory(payload)
    ElMessage.success(categoryForm.id ? '类别已更新' : '类别已新增')
    categoryDialog.visible = false
    await loadCategories()
  } finally {
    categoryDialog.submitting = false
  }
}

async function removeCategory(row) {
  try {
    await ElMessageBox.confirm(`删除图书类别「${row.name}」？删除后用户端不再展示该类别。`, '删除类别', {
      type: 'warning',
      confirmButtonText: '删除',
      cancelButtonText: '取消'
    })
  } catch (e) {
    return
  }
  await deleteAdminCategory(row.id)
  ElMessage.success('已删除')
  await loadCategories()
}

// ================= 学校 =================
const SCHOOL_TAG_OPTIONS = ['985', '211', '双一流', '省属重点', '公办', '民办', '本科', '专科', '综合', '理工', '师范', '财经', '医科', '农林', '政法', '艺术', '语言']
const splitTags = (value) => {
  if (Array.isArray(value)) return value.filter(Boolean)
  return String(value || '')
    .split(/[,，、;；\s]+/)
    .map((s) => s.trim())
    .filter(Boolean)
}
const schoolFormRef = ref(null)
const schoolDialog = reactive({ visible: false, submitting: false })
const emptySchool = () => ({
  id: null,
  code: '',
  name: '',
  city: '',
  district: '',
  province: '',
  latitude: null,
  longitude: null,
  batch: '',
  level: 'UNDERGRADUATE',
  tags: '',
  tagList: [],
  studentNum: null,
  status: 'ENABLED',
  intro: '',
  president: '',
  address: ''
})
const schoolForm = reactive(emptySchool())
const schoolRules = {
  name: [{ required: true, message: '请输入学校名称', trigger: 'blur' }],
  city: [{ required: true, message: '请输入所在城市', trigger: 'blur' }],
  province: [{ required: true, message: '请输入所在省份', trigger: 'blur' }],
  level: [{ required: true, message: '请选择办学层次', trigger: 'change' }]
}

function resetSchoolForm() {
  schoolFormRef.value?.clearValidate()
  Object.assign(schoolForm, emptySchool())
}

function toNumberOrNull(v) {
  if (v === '' || v == null) return null
  const n = Number(v)
  return Number.isNaN(n) ? null : n
}

function openSchoolDialog(row) {
  resetSchoolForm()
  if (row) {
    Object.assign(schoolForm, {
      id: row.id,
      code: row.code || '',
      name: row.name || '',
      city: row.city || '',
      district: row.district || '',
      province: row.province || '',
      latitude: toNumberOrNull(row.latitude),
      longitude: toNumberOrNull(row.longitude),
      batch: row.batch || '',
      level: row.level || 'UNDERGRADUATE',
      tags: row.tags || '',
      tagList: splitTags(row.tags),
      studentNum: toNumberOrNull(row.studentNum),
      status: row.status || 'ENABLED',
      intro: row.intro || '',
      president: row.president || '',
      address: row.address || ''
    })
  }
  schoolDialog.visible = true
}

async function submitSchool() {
  const valid = await schoolFormRef.value?.validate().catch(() => false)
  if (!valid) return
  const payload = {
    code: (schoolForm.code || '').trim(),
    name: schoolForm.name.trim(),
    city: schoolForm.city.trim(),
    district: schoolForm.district.trim(),
    province: schoolForm.province.trim(),
    latitude: toNumberOrNull(schoolForm.latitude),
    longitude: toNumberOrNull(schoolForm.longitude),
    batch: (schoolForm.batch || '').trim(),
    level: schoolForm.level || 'UNDERGRADUATE',
    tags: splitTags(schoolForm.tagList).join(','),
    studentNum: toNumberOrNull(schoolForm.studentNum),
    status: schoolForm.status || 'ENABLED',
    intro: (schoolForm.intro || '').trim(),
    president: (schoolForm.president || '').trim(),
    address: (schoolForm.address || '').trim()
  }
  if (schoolForm.id) payload.id = schoolForm.id
  schoolDialog.submitting = true
  try {
    await saveAdminSchool(payload)
    ElMessage.success(schoolForm.id ? '学校已更新' : '学校已新增')
    schoolDialog.visible = false
    await loadSchools()
    if (activeTab.value === 'grades') await loadGrades()
  } finally {
    schoolDialog.submitting = false
  }
}

async function removeSchool(row) {
  try {
    await ElMessageBox.confirm(
      `删除学校「${row.name}」？删除后该校关联数据将不可再展示，请谨慎操作。`,
      '删除学校',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' }
    )
  } catch (e) {
    return
  }
  await deleteAdminSchool(row.id)
  ElMessage.success('已删除')
  await loadSchools()
  if (activeTab.value === 'grades') await loadGrades()
}

// ================= 年级 =================
const gradeFormRef = ref(null)
const gradeDialog = reactive({ visible: false, submitting: false })
const emptyGrade = () => ({ id: null, schoolId: 0, name: '', sort: 0, status: 'ENABLED' })
const gradeForm = reactive(emptyGrade())
const gradeRules = {
  schoolId: [{ required: true, message: '请选择所属学校', trigger: 'change' }],
  name: [{ required: true, message: '请输入年级名称', trigger: 'blur' }]
}

function resetGradeForm() {
  gradeFormRef.value?.clearValidate()
  Object.assign(gradeForm, emptyGrade())
}

function openGradeDialog(row) {
  resetGradeForm()
  if (row) {
    Object.assign(gradeForm, {
      id: row.id,
      schoolId: Number(row.schoolId) || 0,
      name: row.name || '',
      sort: Number(row.sort) || 0,
      status: row.status || 'ENABLED'
    })
  } else if (gradeFilter.value !== '' && gradeFilter.value != null) {
    gradeForm.schoolId = Number(gradeFilter.value) || 0
  }
  gradeDialog.visible = true
}

async function submitGrade() {
  const valid = await gradeFormRef.value?.validate().catch(() => false)
  if (!valid) return
  const name = gradeForm.name.trim()
  if (!name) {
    ElMessage.warning('请填写年级名称')
    return
  }
  gradeDialog.submitting = true
  try {
    const payload = {
      schoolId: Number(gradeForm.schoolId) || 0,
      name,
      sort: Number(gradeForm.sort) || 0,
      status: gradeForm.status || 'ENABLED'
    }
    if (gradeForm.id) payload.id = gradeForm.id
    await saveAdminGrade(payload)
    ElMessage.success(gradeForm.id ? '年级已更新' : '年级已新增')
    gradeDialog.visible = false
    await loadGrades()
  } finally {
    gradeDialog.submitting = false
  }
}

async function removeGrade(row) {
  try {
    await ElMessageBox.confirm(`删除年级「${row.name}」？`, '删除年级', {
      type: 'warning',
      confirmButtonText: '删除',
      cancelButtonText: '取消'
    })
  } catch (e) {
    return
  }
  await deleteAdminGrade(row.id)
  ElMessage.success('已删除')
  await loadGrades()
}

onMounted(() => {
  loadCategories()
  loadSchools()
  loadGrades()
})
</script>

<style scoped>
.grade-filter {
  width: 220px;
  max-width: 100%;
}
</style>

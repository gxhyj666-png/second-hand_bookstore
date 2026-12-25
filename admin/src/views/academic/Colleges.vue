<template>
  <div>
    <div class="page-title">
      <div>
        <h2>{{ pageTitle }}</h2>
        <p>学院编码与教育部标准专业代码用于教材表/课程模板的逐级定位与 xlsx 导入；删学院前要先清空其专业</p>
      </div>
      <el-button v-if="!context.restricted" type="primary" @click="openAddCollege">新增学院</el-button>
    </div>

    <el-alert
      v-if="context.restricted"
      type="info"
      :closable="false"
      show-icon
      title="院级教务只能查看本学院及专业，不能新增或修改学院设置"
      style="margin-bottom: 14px"
    />

    <el-card class="page-card" shadow="never" v-loading="loading">
      <el-empty v-if="!loading && !colleges.length" description="还没有院系数据，先新增一个学院" :image-size="72" />
      <div v-for="c in colleges" :key="c.id" class="college">
        <div class="college-head">
          <div>
            <strong>{{ c.name }}</strong>
            <el-tag v-if="c.code" size="small" type="info" effect="plain" class="code-tag">{{ c.code }}</el-tag>
            <span class="muted"> · {{ (c.majors || []).length }} 个专业</span>
          </div>
          <div v-if="!context.restricted" class="college-actions">
            <el-button link type="primary" @click="openAddMajor(c)">新增专业</el-button>
            <el-button link @click="openEditCollege(c)">编辑</el-button>
            <el-button link type="danger" @click="removeCollege(c)">删除</el-button>
          </div>
        </div>
        <div class="majors">
          <span v-for="m in c.majors || []" :key="m.id" class="major-item">
            <el-tag
              :closable="!context.restricted"
              type="info"
              effect="plain"
              class="major-tag"
              @close="removeMajor(c, m)"
            >
              {{ m.name }}<template v-if="m.code">（{{ m.code }}）</template>
            </el-tag>
            <el-button
              v-if="!context.restricted"
              link
              type="primary"
              size="small"
              class="major-edit"
              @click="openEditMajor(c, m)"
            >
              编辑
            </el-button>
          </span>
          <span v-if="!(c.majors || []).length" class="muted">暂无专业，点「新增专业」补上</span>
        </div>
      </div>
    </el-card>

    <el-dialog v-model="dialogVisible" :title="dialogTitle" width="480px" @closed="resetForm">
      <el-form label-width="110px">
        <el-form-item :label="isMajorMode ? '专业名称' : '学院名称'">
          <el-input
            v-model="form.name"
            maxlength="30"
            show-word-limit
            :placeholder="isMajorMode ? '例如「软件工程」' : '例如「计算机与软件学院」'"
          />
        </el-form-item>
        <el-form-item :label="isMajorMode ? '专业代码' : '学院编码'">
          <el-input
            v-model="form.code"
            maxlength="32"
            show-word-limit
            :placeholder="isMajorMode ? '教育部标准专业代码，如 080902' : '学院编码，如 08'"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submit">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  academicColleges,
  addAcademicCollege,
  addAcademicMajor,
  deleteAcademicCollege,
  deleteAcademicMajor,
  renameAcademicCollege,
  updateAcademicMajor
} from '@/api/modules'
import { useAcademicContext } from '@/composables/useAcademicContext'

const { context, ensure } = useAcademicContext()
const pageTitle = computed(() => [context.value.schoolName || '', '院系专业'].filter(Boolean).join(' · '))

const loading = ref(false)
const colleges = ref([])
const dialogVisible = ref(false)
const submitting = ref(false)
const mode = ref('addCollege')
const target = ref(null)
const form = reactive({ name: '', code: '' })

const isMajorMode = computed(() => mode.value === 'addMajor' || mode.value === 'editMajor')
const dialogTitle = computed(
  () =>
    ({
      addCollege: '新增学院',
      renameCollege: '编辑学院',
      addMajor: '新增专业',
      editMajor: '编辑专业'
    })[mode.value] || '编辑'
)

async function load() {
  loading.value = true
  try {
    colleges.value = (await academicColleges()) || []
  } finally {
    loading.value = false
  }
}

function resetForm() {
  form.name = ''
  form.code = ''
}

function openAddCollege() {
  mode.value = 'addCollege'
  target.value = null
  resetForm()
  dialogVisible.value = true
}

function openEditCollege(c) {
  mode.value = 'renameCollege'
  target.value = c
  form.name = c.name || ''
  form.code = c.code || ''
  dialogVisible.value = true
}

function openAddMajor(c) {
  mode.value = 'addMajor'
  target.value = c
  resetForm()
  dialogVisible.value = true
}

function openEditMajor(c, m) {
  mode.value = 'editMajor'
  target.value = m
  form.name = m.name || ''
  form.code = m.code || ''
  dialogVisible.value = true
}

async function submit() {
  const name = form.name.trim()
  if (!name) {
    ElMessage.warning(isMajorMode.value ? '请填写专业名称' : '请填写学院名称')
    return
  }
  const code = form.code.trim()
  if (!code) {
    ElMessage.warning(isMajorMode.value ? '请填写教育部标准专业代码' : '请填写学院编码')
    return
  }
  submitting.value = true
  try {
    if (mode.value === 'addCollege') await addAcademicCollege({ name, code })
    else if (mode.value === 'renameCollege') await renameAcademicCollege(target.value.id, { name, code })
    else if (mode.value === 'addMajor') await addAcademicMajor(target.value.id, { name, code })
    else await updateAcademicMajor(target.value.id, { name, code })
    ElMessage.success('已保存')
    dialogVisible.value = false
    load()
  } finally {
    submitting.value = false
  }
}

async function removeCollege(c) {
  try {
    await ElMessageBox.confirm(`删除学院「${c.name}」？其下专业必须已清空。`, '删除学院', { type: 'warning' })
  } catch (e) {
    return
  }
  await deleteAcademicCollege(c.id)
  ElMessage.success('已删除')
  load()
}

async function removeMajor(c, m) {
  try {
    await ElMessageBox.confirm(`从「${c.name}」删除专业「${m.name}」？已有学生资料不受影响。`, '删除专业', { type: 'warning' })
  } catch (e) {
    return
  }
  await deleteAcademicMajor(m.id)
  ElMessage.success('已删除')
  load()
}

onMounted(async () => {
  await ensure()
  await load()
})
</script>

<style scoped>
.college {
  padding: 14px 4px;
  border-bottom: 1px solid var(--el-border-color-lighter);
}
.college:last-child {
  border-bottom: 0;
}
.college-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}
.code-tag {
  margin-left: 8px;
}
.college-actions {
  display: flex;
  gap: 4px;
}
.majors {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 10px;
}
.major-item {
  display: inline-flex;
  align-items: center;
  gap: 2px;
}
.major-edit {
  padding: 0 4px;
}
</style>

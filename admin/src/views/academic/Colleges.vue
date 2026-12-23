<template>
  <div>
    <div class="page-title">
      <div>
        <h2>{{ pageTitle }}</h2>
        <p>学生注册与资料页的学院/专业下拉都取这里的字典；删学院前要先清空其专业</p>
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
            <span class="muted"> · {{ (c.majors || []).length }} 个专业</span>
          </div>
          <div v-if="!context.restricted" class="college-actions">
            <el-button link type="primary" @click="openAddMajor(c)">新增专业</el-button>
            <el-button link @click="openRename(c)">改名</el-button>
            <el-button link type="danger" @click="removeCollege(c)">删除</el-button>
          </div>
        </div>
        <div class="majors">
          <el-tag
            v-for="m in c.majors || []"
            :key="m.id"
            :closable="!context.restricted"
            type="info"
            effect="plain"
            class="major-tag"
            @close="removeMajor(c, m)"
          >
            {{ m.name }}
          </el-tag>
          <span v-if="!(c.majors || []).length" class="muted">暂无专业，点「新增专业」补上</span>
        </div>
      </div>
    </el-card>

    <el-dialog v-model="dialogVisible" :title="dialogTitle" width="420px" @closed="form.name = ''">
      <el-input v-model="form.name" maxlength="30" show-word-limit placeholder="名称，例如「计算机与软件学院」" />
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
  renameAcademicCollege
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
const form = reactive({ name: '' })

const dialogTitle = computed(() =>
  ({ addCollege: '新增学院', renameCollege: '学院改名', addMajor: '新增专业' }[mode.value] || '编辑')
)

async function load() {
  loading.value = true
  try {
    colleges.value = (await academicColleges()) || []
  } finally {
    loading.value = false
  }
}

function openAddCollege() {
  mode.value = 'addCollege'
  target.value = null
  form.name = ''
  dialogVisible.value = true
}

function openRename(c) {
  mode.value = 'renameCollege'
  target.value = c
  form.name = c.name
  dialogVisible.value = true
}

function openAddMajor(c) {
  mode.value = 'addMajor'
  target.value = c
  form.name = ''
  dialogVisible.value = true
}

async function submit() {
  const name = form.name.trim()
  if (!name) {
    ElMessage.warning('请填写名称')
    return
  }
  submitting.value = true
  try {
    if (mode.value === 'addCollege') await addAcademicCollege({ name })
    else if (mode.value === 'renameCollege') await renameAcademicCollege(target.value.id, { name })
    else await addAcademicMajor(target.value.id, { name })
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
</style>

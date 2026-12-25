<template>
  <div>
    <div class="page-title">
      <div>
        <h2>{{ pageTitle }}</h2>
        <p>本校可维护自己的年级；平台通用年级对所有学校生效，教务端只能查看，不能修改或删除</p>
      </div>
      <el-button v-if="!context.restricted" type="primary" @click="openAdd">新增本校年级</el-button>
    </div>

    <el-alert
      v-if="context.restricted"
      type="info"
      :closable="false"
      show-icon
      title="院级教务只能查看年级，不能新增、修改或删除"
      style="margin-bottom: 14px"
    />

    <el-card class="page-card" shadow="never">
      <el-table :data="rows" v-loading="loading" border>
        <el-table-column prop="id" label="ID" width="70" />
        <el-table-column label="年级名称" min-width="200">
          <template #default="{ row }">
            <span>{{ row.name }}</span>
            <el-tag v-if="!row.own" size="small" type="info" effect="plain" class="own-tag">平台通用</el-tag>
            <el-tag v-else size="small" type="success" effect="plain" class="own-tag">本校</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="code" label="年级编码" width="110" align="center">
          <template #default="{ row }">{{ row.code || '—' }}</template>
        </el-table-column>
        <el-table-column prop="sort" label="排序" width="90" align="center" />
        <el-table-column label="状态" width="100" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="row.status === 'DISABLED' ? 'info' : 'success'">
              {{ row.status === 'DISABLED' ? '停用' : '启用' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="170" align="center">
          <template #default="{ row }">
            <template v-if="row.own && !context.restricted">
              <el-button type="primary" link @click="openEdit(row)">编辑</el-button>
              <el-button type="danger" link @click="remove(row)">删除</el-button>
            </template>
            <span v-else class="muted">平台维护</span>
          </template>
        </el-table-column>
      </el-table>

      <el-empty v-if="!loading && !rows.length" description="还没有年级数据" :image-size="72" />

      <div class="pagination-wrap">
        <span class="muted">共 {{ rows.length }} 个年级</span>
      </div>
    </el-card>

    <el-dialog
      v-model="dialogVisible"
      :title="form.id ? '编辑年级' : '新增本校年级'"
      width="440px"
      @closed="resetForm"
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-width="84px">
        <el-form-item label="年级名称" prop="name">
          <el-input v-model="form.name" maxlength="32" show-word-limit placeholder="例如：2024级 / 大一" />
        </el-form-item>
        <el-form-item label="年级编码" prop="code">
          <el-input v-model="form.code" maxlength="16" show-word-limit placeholder="教育部标准编码，如 01（大一）" />
        </el-form-item>
        <el-form-item label="排序" prop="sort">
          <el-input-number v-model="form.sort" :min="0" :max="9999" controls-position="right" style="width: 100%" />
        </el-form-item>
        <el-form-item v-if="form.id" label="状态" prop="status">
          <el-radio-group v-model="form.status">
            <el-radio value="ENABLED">启用</el-radio>
            <el-radio value="DISABLED">停用</el-radio>
          </el-radio-group>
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
import { academicGrades, addAcademicGrade, deleteAcademicGrade, updateAcademicGrade } from '@/api/modules'
import { useAcademicContext } from '@/composables/useAcademicContext'

const { context, ensure } = useAcademicContext()
const pageTitle = computed(() => [context.value.schoolName || '', '年级管理'].filter(Boolean).join(' · '))

const loading = ref(false)
const submitting = ref(false)
const rows = ref([])
const dialogVisible = ref(false)
const formRef = ref(null)
const form = reactive({ id: null, name: '', code: '', sort: 0, status: 'ENABLED' })

const rules = {
  name: [{ required: true, message: '请输入年级名称', trigger: 'blur' }]
}

async function load() {
  loading.value = true
  try {
    const res = await academicGrades()
    const list = Array.isArray(res) ? res : res?.records || []
    rows.value = list.map((item) => ({ ...item, own: item.own === true || item.own === 1 }))
  } finally {
    loading.value = false
  }
}

function resetForm() {
  formRef.value?.clearValidate()
  Object.assign(form, { id: null, name: '', code: '', sort: 0, status: 'ENABLED' })
}

function openAdd() {
  resetForm()
  dialogVisible.value = true
}

function openEdit(row) {
  if (!row.own) return
  Object.assign(form, {
    id: row.id,
    name: row.name || '',
    code: row.code || '',
    sort: Number(row.sort) || 0,
    status: row.status || 'ENABLED'
  })
  dialogVisible.value = true
}

async function submit() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return
  const name = form.name.trim()
  if (!name) {
    ElMessage.warning('请填写年级名称')
    return
  }
  submitting.value = true
  try {
    const code = (form.code || '').trim()
    if (form.id) {
      await updateAcademicGrade(form.id, {
        name,
        code,
        sort: Number(form.sort) || 0,
        status: form.status || 'ENABLED'
      })
      ElMessage.success('年级已更新')
    } else {
      await addAcademicGrade({ name, code, sort: Number(form.sort) || 0 })
      ElMessage.success('年级已新增')
    }
    dialogVisible.value = false
    await load()
  } finally {
    submitting.value = false
  }
}

async function remove(row) {
  if (!row.own) return
  try {
    await ElMessageBox.confirm(`删除本校年级「${row.name}」？`, '删除年级', {
      type: 'warning',
      confirmButtonText: '删除',
      cancelButtonText: '取消'
    })
  } catch (e) {
    return
  }
  await deleteAcademicGrade(row.id)
  ElMessage.success('已删除')
  await load()
}

onMounted(async () => {
  await ensure()
  await load()
})
</script>

<style scoped>
.own-tag {
  margin-left: 8px;
}
</style>

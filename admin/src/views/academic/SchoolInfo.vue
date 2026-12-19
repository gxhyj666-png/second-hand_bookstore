<template>
  <div>
    <div class="page-title">
      <div>
        <h2>学校信息</h2>
        <p>维护本校对外展示的学校信息；只读项由平台管理员维护，教务端可编辑校长、在校生规模、地址与学校介绍</p>
      </div>
      <el-tag type="success" effect="plain" round>{{ school.name || '本校' }}</el-tag>
    </div>

    <el-card class="page-card" shadow="never" v-loading="loading">
      <div class="section-head">
        <h3>基础信息（只读）</h3>
        <span class="muted">如需修改学校名称、城市等基础字段，请联系平台管理员</span>
      </div>
      <el-descriptions :column="3" border>
        <el-descriptions-item label="学校名称">{{ school.name || '—' }}</el-descriptions-item>
        <el-descriptions-item label="所在城市">{{ school.city || '—' }}</el-descriptions-item>
        <el-descriptions-item label="区县">{{ school.district || '—' }}</el-descriptions-item>
        <el-descriptions-item label="省份">{{ school.province || '—' }}</el-descriptions-item>
        <el-descriptions-item label="招生批次">{{ school.batch || '—' }}</el-descriptions-item>
        <el-descriptions-item label="办学层次">{{ levelText(school.level) }}</el-descriptions-item>
        <el-descriptions-item label="学校标签" :span="2">{{ school.tags || '—' }}</el-descriptions-item>
        <el-descriptions-item label="状态">
          <el-tag size="small" :type="school.status === 'DISABLED' ? 'info' : 'success'">
            {{ school.status === 'DISABLED' ? '停用' : '启用' }}
          </el-tag>
        </el-descriptions-item>
      </el-descriptions>

      <el-divider />

      <div class="section-head">
        <h3>可编辑信息</h3>
        <span class="muted">留空表示保持原值</span>
      </div>
      <el-form :model="form" label-width="96px" class="edit-form" @submit.prevent>
        <el-row :gutter="16">
          <el-col :xs="24" :sm="12">
            <el-form-item label="校长">
              <el-input v-model="form.president" maxlength="64" placeholder="校长姓名" />
            </el-form-item>
          </el-col>
          <el-col :xs="24" :sm="12">
            <el-form-item label="在校生规模">
              <el-input-number
                v-model="form.studentNum"
                :min="0"
                :max="500000"
                :step="100"
                controls-position="right"
                style="width: 100%"
              />
            </el-form-item>
          </el-col>
        </el-row>
        <el-form-item label="学校地址">
          <el-input v-model="form.address" maxlength="255" placeholder="详细地址" />
        </el-form-item>
        <el-form-item label="学校介绍">
          <el-input
            v-model="form.intro"
            type="textarea"
            :rows="5"
            maxlength="1000"
            show-word-limit
            placeholder="学校简介、办学特色等"
          />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :loading="submitting" @click="save">保存</el-button>
          <el-button @click="load">重置</el-button>
        </el-form-item>
      </el-form>
    </el-card>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { academicSchool, updateAcademicSchool } from '@/api/modules'

const loading = ref(false)
const submitting = ref(false)
const school = reactive({})
const form = reactive({
  intro: '',
  president: '',
  address: '',
  studentNum: null
})

const levelText = (v) => ({ UNDERGRADUATE: '本科', JUNIOR: '专科' }[v] || v || '—')

function applySchool(data) {
  Object.assign(school, data || {})
  form.intro = data?.intro || ''
  form.president = data?.president || ''
  form.address = data?.address || ''
  form.studentNum = data?.studentNum == null || data?.studentNum === '' ? null : Number(data.studentNum)
}

async function load() {
  loading.value = true
  try {
    const res = await academicSchool()
    applySchool(res || {})
  } finally {
    loading.value = false
  }
}

async function save() {
  const studentNum =
    form.studentNum === '' || form.studentNum == null || Number.isNaN(Number(form.studentNum))
      ? null
      : Number(form.studentNum)
  const payload = {}
  const intro = (form.intro || '').trim()
  const president = (form.president || '').trim()
  const address = (form.address || '').trim()
  if (intro) payload.intro = intro
  if (president) payload.president = president
  if (address) payload.address = address
  if (studentNum != null) payload.studentNum = studentNum
  submitting.value = true
  try {
    const res = await updateAcademicSchool(payload)
    if (res && typeof res === 'object') applySchool(res)
    ElMessage.success('学校信息已保存')
    await load()
  } finally {
    submitting.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.section-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 12px;
}
.section-head h3 {
  margin: 0;
  font-size: 15px;
  font-weight: 600;
}
.edit-form {
  max-width: 760px;
}
</style>

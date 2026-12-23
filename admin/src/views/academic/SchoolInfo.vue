<template>
  <div>
    <div class="page-title">
      <div>
        <h2>{{ pageTitle }}</h2>
        <p>维护本校对外展示的学校信息；只读项由平台管理员维护，教务端可编辑校长、在校生规模、学校标签、地址与学校介绍</p>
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
        <el-descriptions-item label="学校标签" :span="2">
          <template v-if="(school.tagsList || []).length">
            <el-tag v-for="t in school.tagsList" :key="t" size="small" class="tag-item">{{ t }}</el-tag>
          </template>
          <span v-else class="muted">—</span>
        </el-descriptions-item>
        <el-descriptions-item label="状态">
          <el-tag size="small" :type="school.status === 'DISABLED' ? 'info' : 'success'">
            {{ school.status === 'DISABLED' ? '停用' : '启用' }}
          </el-tag>
        </el-descriptions-item>
      </el-descriptions>

      <el-divider />

      <div class="section-head">
        <h3>可编辑信息</h3>
        <span class="muted">学校介绍支持富文本、插入图片与链接（自动过滤不安全内容）；标签可多选或直接输入新标签后回车</span>
      </div>

      <el-alert
        v-if="context.restricted"
        type="info"
        :closable="false"
        show-icon
        title="院级教务仅可查看学校信息，不能修改"
        style="margin-bottom: 14px"
      />

      <el-form :model="form" label-width="96px" class="edit-form" :disabled="context.restricted" @submit.prevent>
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
        <el-form-item label="学校标签">
          <el-select
            v-model="form.tags"
            multiple
            filterable
            allow-create
            default-first-option
            placeholder="选择或输入标签后回车，如 985、211、双一流、省属重点"
            style="width: 100%"
          >
            <el-option v-for="t in tagOptions" :key="t" :label="t" :value="t" />
          </el-select>
        </el-form-item>
        <el-form-item label="学校地址">
          <el-input v-model="form.address" maxlength="255" placeholder="详细地址" />
        </el-form-item>
        <el-form-item label="学校介绍">
          <RichTextEditor
            v-model="form.intro"
            placeholder="学校简介、办学特色等，可插入图片与链接"
            :min-height="240"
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
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { academicContext, academicSchool, updateAcademicSchool } from '@/api/modules'
import RichTextEditor from '@/components/RichTextEditor.vue'

const loading = ref(false)
const submitting = ref(false)
const school = reactive({})
const context = reactive({ schoolName: '', restricted: false, level: 'SCHOOL', collegeName: '' })
const form = reactive({
  intro: '',
  president: '',
  address: '',
  studentNum: null,
  tags: []
})

const tagOptions = ['985', '211', '双一流', '省属重点', '公办', '民办', '本科', '专科', '综合', '理工', '师范', '财经', '医科', '农林', '政法', '艺术', '语言']

const pageTitle = computed(() =>
  [context.schoolName || school.name || '', context.restricted ? context.collegeName : '', '学校信息']
    .filter(Boolean)
    .join(' · ')
)

const levelText = (v) => ({ UNDERGRADUATE: '本科', JUNIOR: '专科' }[v] || v || '—')

function tagsToArray(data) {
  if (Array.isArray(data?.tagsList)) return [...data.tagsList]
  const raw = data?.tags
  if (Array.isArray(raw)) return raw
  if (typeof raw === 'string' && raw.trim()) {
    return raw.split(/[,，、;；]/).map((t) => t.trim()).filter(Boolean)
  }
  return []
}

function applySchool(data) {
  Object.assign(school, data || {})
  form.intro = data?.intro || ''
  form.president = data?.president || ''
  form.address = data?.address || ''
  form.studentNum = data?.studentNum == null || data?.studentNum === '' ? null : Number(data.studentNum)
  form.tags = tagsToArray(data)
}

async function load() {
  loading.value = true
  try {
    const [ctx, res] = await Promise.all([academicContext(), academicSchool()])
    Object.assign(context, ctx || {})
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
  const payload = {
    tags: (form.tags || []).map((t) => String(t).trim()).filter(Boolean).join(',')
  }
  const intro = (form.intro || '').trim()
  const president = (form.president || '').trim()
  const address = (form.address || '').trim()
  // 介绍为空时提交空段落以清空原内容；后端对空白串按「保持原值」处理
  payload.intro = intro && intro !== '<br>' && intro !== '<p><br></p>' ? intro : '<p></p>'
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
  max-width: 820px;
}
.tag-item {
  margin: 2px 6px 2px 0;
}
</style>

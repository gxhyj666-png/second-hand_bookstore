<template>
  <div>
    <div class="page-title">
      <div>
        <h2>{{ pageTitle }}</h2>
        <p>只显示本校学生/团长的认证记录；通过后账号可参与交易，驳回需填写理由</p>
      </div>
      <el-tag type="warning" effect="plain" round>待审核 {{ pendingTotal }}</el-tag>
    </div>

    <el-card class="page-card" shadow="never">
      <div class="toolbar">
        <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 160px" @change="reload">
          <el-option label="全部状态" value="" />
          <el-option label="待审核" value="PENDING" />
          <el-option label="已通过" value="PASS" />
          <el-option label="已驳回" value="REJECT" />
        </el-select>
        <el-button type="primary" @click="reload">查询</el-button>
        <div class="spacer"></div>
        <span class="muted">共 {{ total }} 条</span>
      </div>

      <el-table :data="rows" v-loading="loading" border>
        <el-table-column label="学生" min-width="170">
          <template #default="{ row }">
            <div class="who">
              <strong>{{ row.realName || row.nickname || '未填姓名' }}</strong>
              <small class="muted">{{ row.nickname }} · {{ row.phone }}</small>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="学院 / 专业" min-width="200">
          <template #default="{ row }">
            <span>{{ row.college || '—' }}</span>
            <small class="muted">{{ row.major || '' }} {{ row.grade ? row.grade + '级' : '' }}</small>
          </template>
        </el-table-column>
        <el-table-column label="学生证" width="120" align="center">
          <template #default="{ row }">
            <el-image
              v-if="row.studentCardCover"
              :src="row.studentCardCover"
              fit="cover"
              class="card-thumb"
              :preview-src-list="[row.studentCardCover]"
              preview-teleported
            />
            <span v-else class="muted">无图</span>
          </template>
        </el-table-column>
        <el-table-column label="认证状态" width="120" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="statusType(row.status)">{{ statusText(row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="submittedAt" label="提交时间" width="170" />
        <el-table-column label="操作" width="150" align="center" fixed="right">
          <template #default="{ row }">
            <el-button type="success" link :disabled="row.status !== 'PENDING'" @click="approve(row)">通过</el-button>
            <el-button type="danger" link :disabled="row.status !== 'PENDING'" @click="openReject(row)">驳回</el-button>
          </template>
        </el-table-column>
      </el-table>

      <el-empty v-if="!loading && !rows.length" description="没有待处理的认证申请" :image-size="72" />

      <div class="pager">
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

    <el-dialog v-model="rejectVisible" title="驳回学生认证" width="460px" @closed="rejectReason = ''">
      <p class="muted">学生：{{ current?.realName || current?.nickname }}</p>
      <el-input v-model="rejectReason" type="textarea" :rows="3" maxlength="120" show-word-limit placeholder="说明缺什么材料或哪里不符，学生能看到这条理由" />
      <template #footer>
        <el-button @click="rejectVisible = false">取消</el-button>
        <el-button type="danger" :loading="submitting" @click="reject">确认驳回</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { academicVerifies, reviewAcademicVerify } from '@/api/modules'
import { useAcademicContext } from '@/composables/useAcademicContext'

const { context, ensure } = useAcademicContext()
const pageTitle = computed(() =>
  [context.value.schoolName || '', context.value.restricted ? context.value.collegeName : '', '学生认证审核']
    .filter(Boolean)
    .join(' · ')
)

const loading = ref(false)
const rows = ref([])
const total = ref(0)
const query = reactive({ status: 'PENDING', page: 1, size: 20 })

const pendingTotal = computed(() => (query.status === 'PENDING' ? total.value : rows.value.filter((r) => r.status === 'PENDING').length))

const rejectVisible = ref(false)
const rejectReason = ref('')
const submitting = ref(false)
const current = ref(null)

const statusText = (s) => ({ PENDING: '待审核', PASS: '已通过', REJECT: '已驳回' }[s] || s || '—')
const statusType = (s) => ({ PENDING: 'warning', PASS: 'success', REJECT: 'danger' }[s] || 'info')

async function load() {
  loading.value = true
  try {
    const res = await academicVerifies({ ...query })
    rows.value = res.records || []
    total.value = res.total || 0
  } finally {
    loading.value = false
  }
}

function reload() {
  query.page = 1
  load()
}

async function approve(row) {
  submitting.value = true
  try {
    await reviewAcademicVerify(row.userId, { approved: true })
    ElMessage.success(`已通过 ${row.realName || row.nickname} 的认证`)
    load()
  } finally {
    submitting.value = false
  }
}

function openReject(row) {
  current.value = row
  rejectVisible.value = true
}

async function reject() {
  if (!rejectReason.value.trim()) {
    ElMessage.warning('请填写驳回理由')
    return
  }
  submitting.value = true
  try {
    await reviewAcademicVerify(current.value.userId, { approved: false, reason: rejectReason.value.trim() })
    ElMessage.success('已驳回')
    rejectVisible.value = false
    load()
  } finally {
    submitting.value = false
  }
}

onMounted(async () => {
  await ensure()
  await load()
})
</script>

<style scoped>
.who {
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.who small {
  font-size: 12px;
}
.card-thumb {
  width: 56px;
  height: 72px;
  border-radius: 6px;
}
.pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}
</style>

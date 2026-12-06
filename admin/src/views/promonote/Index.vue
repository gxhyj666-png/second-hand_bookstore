<template>
  <div>
    <div class="page-title">
      <div>
        <h2>推广手记审核</h2>
        <p>运营撰写的推广手记需平台审核后才会在用户端公开</p>
      </div>
      <el-tag type="warning" effect="plain" round>待审核 {{ pendingTotal }}</el-tag>
    </div>

    <el-card class="page-card" shadow="never">
      <div class="toolbar">
        <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 160px" @change="reload">
          <el-option label="全部状态" value="" />
          <el-option label="待审核" value="PENDING" />
          <el-option label="已通过" value="APPROVED" />
          <el-option label="已驳回" value="REJECTED" />
        </el-select>
        <el-button type="primary" @click="reload">查询</el-button>
        <div class="spacer"></div>
        <span class="muted">共 {{ total }} 条</span>
      </div>

      <el-table :data="rows" v-loading="loading" border>
        <el-table-column prop="title" label="标题" min-width="180" />
        <el-table-column prop="content" label="内容" min-width="280" show-overflow-tooltip />
        <el-table-column label="运营" width="100" align="center">
          <template #default="{ row }">#{{ row.operatorId }}</template>
        </el-table-column>
        <el-table-column label="状态" width="110" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="statusType(row.status)">{{ statusText(row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="createdAt" label="提交时间" width="170" />
        <el-table-column label="操作" width="150" align="center" fixed="right">
          <template #default="{ row }">
            <el-button type="success" link :disabled="row.status !== 'PENDING'" @click="approve(row)">通过</el-button>
            <el-button type="danger" link :disabled="row.status !== 'PENDING'" @click="openReject(row)">驳回</el-button>
          </template>
        </el-table-column>
      </el-table>

      <el-empty v-if="!loading && !rows.length" description="没有待审核的手记" :image-size="72" />
      <div class="pager">
        <el-pagination v-model:current-page="query.page" :page-size="query.size" :total="total" layout="prev, pager, next, total" background @current-change="load" />
      </div>
    </el-card>

    <el-dialog v-model="rejectVisible" title="驳回推广手记" width="460px">
      <p class="muted">{{ current?.title }}</p>
      <el-input v-model="rejectReason" type="textarea" :rows="3" maxlength="120" show-word-limit placeholder="说明哪部分需要修改" />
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
import { adminPromoNotes, reviewPromoNote } from '@/api/modules'

const loading = ref(false)
const rows = ref([])
const total = ref(0)
const query = reactive({ status: 'PENDING', page: 1, size: 20 })
const rejectVisible = ref(false)
const rejectReason = ref('')
const current = ref(null)
const submitting = ref(false)

const pendingTotal = computed(() => (query.status === 'PENDING' ? total.value : rows.value.filter((r) => r.status === 'PENDING').length))
const statusText = (s) => ({ PENDING: '待审核', APPROVED: '已通过', REJECTED: '已驳回' }[s] || s)
const statusType = (s) => ({ PENDING: 'warning', APPROVED: 'success', REJECTED: 'danger' }[s] || 'info')

async function load() {
  loading.value = true
  try {
    const res = await adminPromoNotes({ ...query })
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
    await reviewPromoNote(row.id, { approved: true })
    ElMessage.success('已通过，手记已在用户端公开')
    load()
  } finally {
    submitting.value = false
  }
}

function openReject(row) {
  current.value = row
  rejectReason.value = ''
  rejectVisible.value = true
}

async function reject() {
  if (!rejectReason.value.trim()) {
    ElMessage.warning('请填写驳回理由')
    return
  }
  submitting.value = true
  try {
    await reviewPromoNote(current.value.id, { approved: false, reason: rejectReason.value.trim() })
    ElMessage.success('已驳回')
    rejectVisible.value = false
    load()
  } finally {
    submitting.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}
</style>

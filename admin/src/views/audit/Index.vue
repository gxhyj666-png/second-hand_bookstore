<template>
  <div>
    <div class="page-title">
      <div>
        <h2>内容审核</h2>
        <p>发布时自动过规则：高危直接拒绝，中风险进人工复核；复核通过／驳回都会留操作日志</p>
      </div>
      <el-tag type="warning" effect="plain" round>待复核 {{ total }}</el-tag>
    </div>

    <el-card class="page-card" shadow="never">
      <div class="toolbar">
        <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 160px" @change="reload">
          <el-option label="全部状态" value="" />
          <el-option label="通过" value="PASS" />
          <el-option label="待复核" value="REVIEW" />
          <el-option label="已拒绝" value="REJECT" />
        </el-select>
        <el-button type="primary" @click="reload">查询</el-button>
        <div class="spacer"></div>
        <span class="muted">共 {{ total }} 条</span>
      </div>

      <el-table :data="rows" v-loading="loading" border>
        <el-table-column prop="id" label="ID" width="70" />
        <el-table-column label="来源" width="110">
          <template #default="{ row }">{{ bizLabel(row.bizType) }} #{{ row.bizId || '-' }}</template>
        </el-table-column>
        <el-table-column prop="userId" label="用户" width="90" align="center" />
        <el-table-column prop="content" label="内容" min-width="260" show-overflow-tooltip />
        <el-table-column label="风险" width="90" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="riskType(row.riskLevel)">{{ row.riskLevel }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="reason" label="命中原因" min-width="180" show-overflow-tooltip />
        <el-table-column label="状态" width="100" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="statusType(row.status)">{{ statusText(row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="createdAt" label="时间" width="170" />
        <el-table-column label="操作" width="140" align="center" fixed="right">
          <template #default="{ row }">
            <el-button type="success" link :disabled="row.status !== 'REVIEW'" @click="review(row, true)">通过</el-button>
            <el-button type="danger" link :disabled="row.status !== 'REVIEW'" @click="openReject(row)">驳回</el-button>
          </template>
        </el-table-column>
      </el-table>

      <el-empty v-if="!loading && !rows.length" description="没有待复核内容" :image-size="72" />

      <div class="pager">
        <el-pagination v-model:current-page="query.page" :page-size="query.size" :total="total" layout="prev, pager, next, total" background @current-change="load" />
      </div>
    </el-card>

    <el-dialog v-model="rejectVisible" title="驳回内容" width="460px">
      <el-input v-model="rejectReason" type="textarea" :rows="3" maxlength="120" show-word-limit placeholder="驳回理由（商品会被下架并通知发布者）" />
      <template #footer>
        <el-button @click="rejectVisible = false">取消</el-button>
        <el-button type="danger" :loading="submitting" @click="submitReject">确认驳回</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { adminAudits, reviewAudit } from '@/api/modules'

const loading = ref(false)
const submitting = ref(false)
const rows = ref([])
const total = ref(0)
const query = reactive({ status: 'REVIEW', page: 1, size: 20 })
const rejectVisible = ref(false)
const rejectReason = ref('')
const current = ref(null)

const bizLabel = (t) => ({ LISTING: '商品', NOTE: '手记', WANT: '求购' }[t] || t)
const statusText = (s) => ({ PASS: '通过', REVIEW: '待复核', REJECT: '已拒绝' }[s] || s)
const statusType = (s) => ({ PASS: 'success', REVIEW: 'warning', REJECT: 'danger' }[s] || 'info')
const riskType = (r) => ({ LOW: 'info', MID: 'warning', HIGH: 'danger' }[r] || 'info')

async function load() {
  loading.value = true
  try {
    const res = await adminAudits({ ...query })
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
async function review(row, approved) {
  try {
    await ElMessageBox.confirm(`确认${approved ? '通过' : '驳回'}这条内容？`, '内容审核', { type: 'warning' })
  } catch {
    return
  }
  submitting.value = true
  try {
    await reviewAudit(row.id, { approved, reason: '' })
    ElMessage.success('已更新')
    await load()
  } finally {
    submitting.value = false
  }
}
function openReject(row) {
  current.value = row
  rejectReason.value = ''
  rejectVisible.value = true
}
async function submitReject() {
  if (!rejectReason.value.trim()) {
    ElMessage.warning('请填写驳回理由')
    return
  }
  submitting.value = true
  try {
    await reviewAudit(current.value.id, { approved: false, reason: rejectReason.value.trim() })
    ElMessage.success('已驳回')
    rejectVisible.value = false
    await load()
  } finally {
    submitting.value = false
  }
}

onMounted(load)
</script>

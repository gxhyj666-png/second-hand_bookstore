<template>
  <div>
    <div class="page-title">
      <div>
        <h2>提现审核</h2>
        <p>用户申请提现后金额先冻结；平台线下打款后点「确认打款」，驳回时金额退回可提现余额</p>
      </div>
      <el-tag type="warning" effect="plain" round>待打款 {{ stats.pending }} 笔 · ¥{{ money(stats.pendingAmount) }}</el-tag>
    </div>

    <el-card class="page-card" shadow="never">
      <div class="stats">
        <div class="stat"><span>待打款</span><strong>{{ stats.pending }}</strong><small>¥{{ money(stats.pendingAmount) }}</small></div>
        <div class="stat"><span>已打款</span><strong>{{ stats.paid }}</strong><small>¥{{ money(stats.paidAmount) }}</small></div>
      </div>

      <div class="toolbar">
        <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 160px" @change="reload">
          <el-option label="全部状态" value="" />
          <el-option label="待打款" value="PENDING" />
          <el-option label="已打款" value="PAID" />
          <el-option label="已驳回" value="REJECTED" />
        </el-select>
        <el-button type="primary" @click="reload">查询</el-button>
        <div class="spacer"></div>
        <span class="muted">共 {{ total }} 条</span>
      </div>

      <el-table :data="rows" v-loading="loading" border>
        <el-table-column prop="withdrawNo" label="提现单号" min-width="200" />
        <el-table-column label="用户" width="110" align="center">
          <template #default="{ row }">#{{ row.userId }}</template>
        </el-table-column>
        <el-table-column label="金额" width="120" align="right">
          <template #default="{ row }"><strong class="amount">¥{{ money(row.amount) }}</strong></template>
        </el-table-column>
        <el-table-column label="收款账户" min-width="220">
          <template #default="{ row }">
            <div>{{ accountLabel(row.accountType) }} · {{ row.accountName }}</div>
            <small class="muted">{{ row.accountNo }}</small>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="110" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="statusType(row.status)">{{ statusText(row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="appliedAt" label="申请时间" width="170" />
        <el-table-column prop="paidAt" label="打款时间" width="170" />
        <el-table-column label="操作" width="150" align="center" fixed="right">
          <template #default="{ row }">
            <el-button type="success" link :disabled="row.status !== 'PENDING'" @click="pay(row)">确认打款</el-button>
            <el-button type="danger" link :disabled="row.status !== 'PENDING'" @click="openReject(row)">驳回</el-button>
          </template>
        </el-table-column>
      </el-table>

      <el-empty v-if="!loading && !rows.length" description="没有提现申请" :image-size="72" />

      <div class="pager">
        <el-pagination v-model:current-page="query.page" :page-size="query.size" :total="total" layout="prev, pager, next, total" background @current-change="load" />
      </div>
    </el-card>

    <el-dialog v-model="rejectVisible" title="驳回提现" width="460px">
      <p class="muted">用户 #{{ current?.userId }} · ¥{{ money(current?.amount) }}</p>
      <el-input v-model="rejectReason" type="textarea" :rows="3" maxlength="120" show-word-limit placeholder="说明驳回原因，用户能在提现记录里看到" />
      <template #footer>
        <el-button @click="rejectVisible = false">取消</el-button>
        <el-button type="danger" :loading="submitting" @click="reject">确认驳回</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { adminWithdrawals, adminWithdrawStats, payWithdrawal, rejectWithdrawal } from '@/api/modules'

const loading = ref(false)
const rows = ref([])
const total = ref(0)
const stats = ref({ pending: 0, pendingAmount: 0, paid: 0, paidAmount: 0 })
const query = reactive({ status: '', page: 1, size: 20 })
const rejectVisible = ref(false)
const rejectReason = ref('')
const current = ref(null)
const submitting = ref(false)

const money = (v) => Number(v || 0).toFixed(2)
const accountLabel = (t) => ({ ALIPAY: '支付宝', WECHAT: '微信', BANK: '银行卡' }[t] || t)
const statusText = (s) => ({ PENDING: '待打款', PAID: '已打款', REJECTED: '已驳回' }[s] || s)
const statusType = (s) => ({ PENDING: 'warning', PAID: 'success', REJECTED: 'danger' }[s] || 'info')

async function load() {
  loading.value = true
  try {
    const res = await adminWithdrawals({ ...query })
    rows.value = res.records || []
    total.value = res.total || 0
  } finally {
    loading.value = false
  }
}

async function loadStats() {
  try {
    stats.value = (await adminWithdrawStats()) || stats.value
  } catch {
    // 统计失败不阻塞列表
  }
}

function reload() {
  query.page = 1
  load()
}

async function pay(row) {
  try {
    await ElMessageBox.confirm(`确认已向「${row.accountName}」线下打款 ¥${money(row.amount)}？`, '确认打款', {
      type: 'warning',
      confirmButtonText: '已打款'
    })
  } catch {
    return
  }
  submitting.value = true
  try {
    await payWithdrawal(row.id)
    ElMessage.success('已标记为打款')
    await Promise.all([load(), loadStats()])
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
    await rejectWithdrawal(current.value.id, { reason: rejectReason.value.trim() })
    ElMessage.success('已驳回，金额已退回用户钱包')
    rejectVisible.value = false
    await Promise.all([load(), loadStats()])
  } finally {
    submitting.value = false
  }
}

onMounted(() => {
  load()
  loadStats()
})
</script>

<style scoped>
.stats {
  display: flex;
  gap: 12px;
  margin-bottom: 16px;
}
.stat {
  flex: 1;
  background: #f7faf8;
  border: 1px solid #e8f0eb;
  border-radius: 10px;
  padding: 12px 16px;
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.stat span {
  font-size: 12px;
  color: #888;
}
.stat strong {
  font-size: 22px;
  color: #1e6448;
}
.stat small {
  color: #c4562a;
}
.amount {
  color: #c4562a;
}
.pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}
</style>

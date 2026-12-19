<template>
  <div>
    <div class="page-title">
      <div>
        <h2>风控管理</h2>
        <p>标记逃单嫌疑用户并复核私信引流风险；标记后需人工判断是否恢复</p>
      </div>
      <el-tag type="warning" effect="plain" round>待复核私信 {{ stats.pendingMessageAudits ?? 0 }}</el-tag>
    </div>

    <el-row :gutter="16" class="stat-row" v-loading="statsLoading">
      <el-col :xs="12" :sm="12" :md="6">
        <el-card shadow="never" class="stat-card">
          <span class="stat-label">逃单嫌疑用户</span>
          <strong class="stat-value warn">{{ stats.flaggedUsers ?? 0 }}</strong>
          <small class="muted">已标记 risk_flag=1</small>
        </el-card>
      </el-col>
      <el-col :xs="12" :sm="12" :md="6">
        <el-card shadow="never" class="stat-card">
          <span class="stat-label">冻结用户</span>
          <strong class="stat-value">{{ stats.frozenUsers ?? 0 }}</strong>
          <small class="muted">status=FROZEN</small>
        </el-card>
      </el-col>
      <el-col :xs="12" :sm="12" :md="6">
        <el-card shadow="never" class="stat-card">
          <span class="stat-label">待复核内容</span>
          <strong class="stat-value">{{ stats.pendingAudits ?? 0 }}</strong>
          <small class="muted">
            <router-link to="/audit">去审核</router-link>
          </small>
        </el-card>
      </el-col>
      <el-col :xs="12" :sm="12" :md="6">
        <el-card shadow="never" class="stat-card">
          <span class="stat-label">待复核私信</span>
          <strong class="stat-value warn">{{ stats.pendingMessageAudits ?? 0 }}</strong>
          <small class="muted">bizType=MESSAGE</small>
        </el-card>
      </el-col>
    </el-row>

    <el-card class="page-card" shadow="never">
      <el-tabs v-model="activeTab">
        <!-- ================= 逃单嫌疑用户 ================= -->
        <el-tab-pane label="逃单嫌疑用户" name="users">
          <div class="toolbar">
            <el-input
              v-model="userQuery.keyword"
              placeholder="搜索昵称 / 手机号"
              clearable
              style="width: 220px"
              @keyup.enter="reloadUsers"
              @clear="reloadUsers"
            />
            <el-checkbox v-model="userQuery.onlyFlagged" @change="reloadUsers">仅看已标记</el-checkbox>
            <el-button type="primary" @click="reloadUsers">查询</el-button>
            <div class="spacer"></div>
            <span class="muted">共 {{ userTotal }} 人</span>
          </div>

          <el-table :data="users" v-loading="userLoading" border>
            <el-table-column prop="id" label="ID" width="70" />
            <el-table-column prop="nickname" label="昵称" min-width="120">
              <template #default="{ row }">{{ row.nickname || '—' }}</template>
            </el-table-column>
            <el-table-column prop="phone" label="手机号" width="130">
              <template #default="{ row }">{{ row.phone || '—' }}</template>
            </el-table-column>
            <el-table-column label="角色" width="90" align="center">
              <template #default="{ row }">{{ roleText(row.role) }}</template>
            </el-table-column>
            <el-table-column prop="creditScore" label="信用分" width="90" align="center">
              <template #default="{ row }">{{ row.creditScore ?? '—' }}</template>
            </el-table-column>
            <el-table-column label="账号状态" width="100" align="center">
              <template #default="{ row }">
                <el-tag size="small" :type="row.status === 'FROZEN' ? 'danger' : 'success'">
                  {{ statusText(row.status) }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="风控标记" width="100" align="center">
              <template #default="{ row }">
                <el-tag size="small" :type="isFlagged(row) ? 'danger' : 'info'">
                  {{ isFlagged(row) ? '逃单嫌疑' : '正常' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="标记原因" min-width="200">
              <template #default="{ row }">{{ row.riskReason || '—' }}</template>
            </el-table-column>
            <el-table-column label="标记时间" width="170">
              <template #default="{ row }">{{ row.riskAt || '—' }}</template>
            </el-table-column>
            <el-table-column label="操作" width="140" align="center">
              <template #default="{ row }">
                <el-button v-if="!isFlagged(row)" type="danger" link @click="openFlag(row)">标记逃单嫌疑</el-button>
                <el-button v-else type="success" link @click="unflag(row)">取消标记</el-button>
              </template>
            </el-table-column>
          </el-table>

          <el-empty v-if="!userLoading && !users.length" description="没有符合条件的用户" :image-size="72" />

          <div class="pagination-wrap">
            <el-pagination
              v-model:current-page="userQuery.page"
              :page-size="userQuery.size"
              :total="userTotal"
              layout="prev, pager, next, total"
              background
              @current-change="loadUsers"
            />
          </div>
        </el-tab-pane>

        <!-- ================= 私信风险复核 ================= -->
        <el-tab-pane label="私信风险复核" name="audits">
          <div class="toolbar">
            <el-select v-model="auditQuery.status" placeholder="全部状态" clearable style="width: 160px" @change="reloadAudits">
              <el-option label="全部状态" value="" />
              <el-option label="待复核" value="REVIEW" />
              <el-option label="通过" value="PASS" />
              <el-option label="已拒绝" value="REJECT" />
            </el-select>
            <el-button type="primary" @click="reloadAudits">查询</el-button>
            <div class="spacer"></div>
            <span class="muted">共 {{ auditTotal }} 条</span>
          </div>

          <el-table :data="audits" v-loading="auditLoading" border>
            <el-table-column prop="id" label="ID" width="70" />
            <el-table-column prop="bizId" label="会话 ID" width="90">
              <template #default="{ row }">{{ row.bizId ?? '—' }}</template>
            </el-table-column>
            <el-table-column prop="userId" label="发送者" width="90" align="center">
              <template #default="{ row }">{{ row.userId ?? '—' }}</template>
            </el-table-column>
            <el-table-column prop="content" label="内容" min-width="260" show-overflow-tooltip>
              <template #default="{ row }">{{ row.content || '—' }}</template>
            </el-table-column>
            <el-table-column label="风险等级" width="100" align="center">
              <template #default="{ row }">
                <el-tag size="small" :type="riskType(row.riskLevel)">{{ row.riskLevel || 'LOW' }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="reason" label="命中原因" min-width="180" show-overflow-tooltip>
              <template #default="{ row }">{{ row.reason || '—' }}</template>
            </el-table-column>
            <el-table-column label="状态" width="100" align="center">
              <template #default="{ row }">
                <el-tag size="small" :type="auditStatusType(row.status)">{{ auditStatusText(row.status) }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="createdAt" label="时间" width="170">
              <template #default="{ row }">{{ row.createdAt || '—' }}</template>
            </el-table-column>
            <el-table-column label="操作" width="170" align="center">
              <template #default="{ row }">
                <el-button
                  type="success"
                  link
                  :disabled="row.status !== 'REVIEW'"
                  @click="passAudit(row)"
                >通过（无问题）</el-button>
                <el-button
                  type="danger"
                  link
                  :disabled="row.status !== 'REVIEW'"
                  @click="openReject(row)"
                >确认违规</el-button>
              </template>
            </el-table-column>
          </el-table>

          <el-empty v-if="!auditLoading && !audits.length" description="没有待复核的私信" :image-size="72" />

          <div class="pagination-wrap">
            <el-pagination
              v-model:current-page="auditQuery.page"
              :page-size="auditQuery.size"
              :total="auditTotal"
              layout="prev, pager, next, total"
              background
              @current-change="loadAudits"
            />
          </div>
        </el-tab-pane>
      </el-tabs>
    </el-card>

    <!-- ================= 标记逃单嫌疑对话框 ================= -->
    <el-dialog v-model="flagVisible" title="标记逃单嫌疑" width="460px" @closed="resetFlagForm">
      <el-form ref="flagFormRef" :model="flagForm" :rules="flagRules" label-width="92px">
        <el-form-item label="用户">
          <span>{{ flagUser?.nickname || '—' }}（ID {{ flagUser?.id ?? '—' }}）</span>
        </el-form-item>
        <el-form-item label="标记原因" prop="reason">
          <el-input
            v-model="flagForm.reason"
            type="textarea"
            :rows="3"
            maxlength="200"
            show-word-limit
            placeholder="例如：多次引导私下交易、已发生逃单纠纷"
          />
        </el-form-item>
        <el-form-item label="处置">
          <el-checkbox v-model="flagForm.hideListings">同时隐藏该用户所有在售商品（置为未上架）</el-checkbox>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="flagVisible = false">取消</el-button>
        <el-button type="danger" :loading="flagSubmitting" @click="submitFlag">确认标记</el-button>
      </template>
    </el-dialog>

    <!-- ================= 确认私信违规对话框 ================= -->
    <el-dialog v-model="rejectVisible" title="确认私信违规" width="460px" @closed="resetRejectForm">
      <el-form ref="rejectFormRef" :model="rejectForm" :rules="rejectRules" label-width="84px">
        <el-form-item label="违规理由" prop="reason">
          <el-input
            v-model="rejectForm.reason"
            type="textarea"
            :rows="3"
            maxlength="120"
            show-word-limit
            placeholder="例如：引导加微信 / QQ 私下交易、要求脱离平台付款"
          />
        </el-form-item>
      </el-form>
      <p class="muted dialog-hint">确认违规后，该条私信标记为已拒绝，并自动标记发送者为逃单嫌疑、通知会话双方。</p>
      <template #footer>
        <el-button @click="rejectVisible = false">取消</el-button>
        <el-button type="danger" :loading="rejectSubmitting" @click="submitReject">确认违规</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { adminAudits, flagRiskUser, reviewAudit, riskOverview, riskUsers } from '@/api/modules'

const activeTab = ref('users')

// ================= 统计 =================
const statsLoading = ref(false)
const stats = reactive({
  flaggedUsers: 0,
  frozenUsers: 0,
  pendingAudits: 0,
  pendingMessageAudits: 0
})

async function loadStats() {
  statsLoading.value = true
  try {
    const res = (await riskOverview()) || {}
    Object.assign(stats, {
      flaggedUsers: res.flaggedUsers ?? 0,
      frozenUsers: res.frozenUsers ?? 0,
      pendingAudits: res.pendingAudits ?? 0,
      pendingMessageAudits: res.pendingMessageAudits ?? 0
    })
  } finally {
    statsLoading.value = false
  }
}

function pageOf(res) {
  if (Array.isArray(res)) return { records: res, total: res.length }
  return {
    records: Array.isArray(res?.records) ? res.records : [],
    total: Number(res?.total ?? res?.records?.length ?? 0)
  }
}

// ================= 逃单嫌疑用户 =================
const userLoading = ref(false)
const users = ref([])
const userTotal = ref(0)
const userQuery = reactive({ keyword: '', onlyFlagged: false, page: 1, size: 10 })

const isFlagged = (row) => row?.riskFlag === true || row?.riskFlag === 1 || row?.riskFlag === '1'
const roleText = (v) => ({ USER: '用户', OPERATOR: '运营', MERCHANT: '商户', ACADEMIC: '教务', ADMIN: '管理员' }[v] || v || '—')
const statusText = (v) => ({ NORMAL: '正常', FROZEN: '已冻结', BANNED: '已封禁' }[v] || v || '—')

async function loadUsers() {
  userLoading.value = true
  try {
    const params = {
      page: userQuery.page,
      size: userQuery.size,
      onlyFlagged: userQuery.onlyFlagged
    }
    const keyword = userQuery.keyword.trim()
    if (keyword) params.keyword = keyword
    const res = await riskUsers(params)
    const { records, total } = pageOf(res)
    users.value = records
    userTotal.value = total
  } finally {
    userLoading.value = false
  }
}

function reloadUsers() {
  userQuery.page = 1
  loadUsers()
}

const flagFormRef = ref(null)
const flagVisible = ref(false)
const flagSubmitting = ref(false)
const flagUser = ref(null)
const flagForm = reactive({ reason: '', hideListings: false })
const flagRules = {
  reason: [{ required: true, message: '请填写标记原因', trigger: 'blur' }]
}

function resetFlagForm() {
  flagFormRef.value?.clearValidate()
  flagUser.value = null
  flagForm.reason = ''
  flagForm.hideListings = false
}

function openFlag(row) {
  resetFlagForm()
  flagUser.value = { id: row.id, nickname: row.nickname }
  flagVisible.value = true
}

async function submitFlag() {
  const valid = await flagFormRef.value?.validate().catch(() => false)
  if (!valid) return
  const reason = flagForm.reason.trim()
  if (!reason) {
    ElMessage.warning('请填写标记原因')
    return
  }
  const hideListings = !!flagForm.hideListings
  try {
    await ElMessageBox.confirm(
      `确认将用户「${flagUser.value?.nickname || flagUser.value?.id}」标记为逃单嫌疑${hideListings ? '，并隐藏其全部在售商品' : ''}？`,
      '标记逃单嫌疑',
      { type: 'warning', confirmButtonText: '确认标记', cancelButtonText: '取消' }
    )
  } catch (e) {
    return
  }
  flagSubmitting.value = true
  try {
    await flagRiskUser(flagUser.value.id, { flagged: true, reason, hideListings })
    ElMessage.success('已标记为逃单嫌疑')
    flagVisible.value = false
    await Promise.all([loadUsers(), loadStats()])
  } finally {
    flagSubmitting.value = false
  }
}

async function unflag(row) {
  try {
    await ElMessageBox.confirm(`确认取消用户「${row.nickname || row.id}」的逃单嫌疑标记？`, '取消标记', {
      type: 'warning',
      confirmButtonText: '取消标记',
      cancelButtonText: '返回'
    })
  } catch (e) {
    return
  }
  await flagRiskUser(row.id, { flagged: false, reason: '' })
  ElMessage.success('已取消标记')
  await Promise.all([loadUsers(), loadStats()])
}

// ================= 私信风险复核 =================
const auditLoading = ref(false)
const audits = ref([])
const auditTotal = ref(0)
const auditQuery = reactive({ status: 'REVIEW', page: 1, size: 10 })

const riskType = (r) => ({ LOW: 'info', MID: 'warning', HIGH: 'danger' }[r] || 'info')
const auditStatusText = (s) => ({ PASS: '通过', REVIEW: '待复核', REJECT: '已拒绝' }[s] || s || '—')
const auditStatusType = (s) => ({ PASS: 'success', REVIEW: 'warning', REJECT: 'danger' }[s] || 'info')

async function loadAudits() {
  auditLoading.value = true
  try {
    const params = { bizType: 'MESSAGE', page: auditQuery.page, size: auditQuery.size }
    if (auditQuery.status) params.status = auditQuery.status
    const res = await adminAudits(params)
    const { records, total } = pageOf(res)
    audits.value = records
    auditTotal.value = total
  } finally {
    auditLoading.value = false
  }
}

function reloadAudits() {
  auditQuery.page = 1
  loadAudits()
}

async function passAudit(row) {
  try {
    await ElMessageBox.confirm('确认这条私信无风险，标记为通过？', '私信复核', {
      type: 'warning',
      confirmButtonText: '通过',
      cancelButtonText: '取消'
    })
  } catch (e) {
    return
  }
  await reviewAudit(row.id, { approved: true, reason: '' })
  ElMessage.success('已通过')
  await Promise.all([loadAudits(), loadStats()])
}

const rejectFormRef = ref(null)
const rejectVisible = ref(false)
const rejectSubmitting = ref(false)
const rejectTarget = ref(null)
const rejectForm = reactive({ reason: '' })
const rejectRules = {
  reason: [{ required: true, message: '请填写违规理由', trigger: 'blur' }]
}

function resetRejectForm() {
  rejectFormRef.value?.clearValidate()
  rejectTarget.value = null
  rejectForm.reason = ''
}

function openReject(row) {
  resetRejectForm()
  rejectTarget.value = { id: row.id, bizId: row.bizId, userId: row.userId }
  rejectVisible.value = true
}

async function submitReject() {
  const valid = await rejectFormRef.value?.validate().catch(() => false)
  if (!valid) return
  const reason = rejectForm.reason.trim()
  if (!reason) {
    ElMessage.warning('请填写违规理由')
    return
  }
  rejectSubmitting.value = true
  try {
    await reviewAudit(rejectTarget.value.id, { approved: false, reason })
    ElMessage.success('已确认违规并标记发送者')
    rejectVisible.value = false
    await Promise.all([loadAudits(), loadStats()])
  } finally {
    rejectSubmitting.value = false
  }
}

onMounted(() => {
  loadStats()
  loadUsers()
  loadAudits()
})
</script>

<style scoped>
.stat-row {
  row-gap: 16px;
  margin-bottom: 16px;
}
.stat-card {
  border-radius: 12px;
}
.stat-label {
  display: block;
  color: var(--el-text-color-secondary);
  font-size: 13px;
}
.stat-value {
  display: block;
  margin: 6px 0 4px;
  font-size: 26px;
  line-height: 1.1;
  font-variant-numeric: tabular-nums;
}
.stat-value.warn {
  color: var(--el-color-warning);
}
.dialog-hint {
  margin: 0 0 4px 92px;
  line-height: 1.6;
}
</style>

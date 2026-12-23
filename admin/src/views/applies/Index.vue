<template>
  <div>
    <div class="page-title">
      <div>
        <h2>教务申请审批</h2>
        <p>用户申请成为校级 / 院级教务；通过后自动授予教务身份并绑定学校与二级学院</p>
      </div>
      <el-tag type="warning" effect="plain" round>待审核 {{ pendingCount }}</el-tag>
    </div>

    <el-card class="page-card" shadow="never">
      <div class="toolbar">
        <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 150px" @change="reload">
          <el-option label="全部状态" value="" />
          <el-option label="待审核" value="PENDING" />
          <el-option label="已通过" value="APPROVED" />
          <el-option label="已驳回" value="REJECTED" />
        </el-select>
        <el-input
          v-model="query.keyword"
          placeholder="姓名 / 电话 / 理由"
          clearable
          style="width: 240px"
          @keyup.enter="reload"
        />
        <el-button type="primary" @click="reload">查询</el-button>
        <div class="spacer"></div>
        <span class="muted">共 {{ total }} 条</span>
      </div>

      <el-table :data="rows" v-loading="loading" border>
        <el-table-column prop="id" label="ID" width="70" />
        <el-table-column label="申请人" min-width="140">
          <template #default="{ row }">
            <div>{{ row.nickname || '—' }} <span class="muted">(ID {{ row.userId }})</span></div>
            <small class="muted">{{ row.userPhone || row.phone || '—' }}</small>
          </template>
        </el-table-column>
        <el-table-column label="申请身份" width="110" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="row.level === 'COLLEGE' ? 'success' : 'primary'">
              {{ row.level === 'COLLEGE' ? '院级教务' : '校级教务' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="学校 / 二级学院" min-width="190">
          <template #default="{ row }">
            <div>{{ row.schoolName || '—' }}</div>
            <small class="muted">{{ row.level === 'COLLEGE' ? row.collegeName || '—' : '全校' }}</small>
          </template>
        </el-table-column>
        <el-table-column prop="realName" label="真实姓名" width="100" />
        <el-table-column prop="phone" label="联系电话" width="130" />
        <el-table-column prop="reason" label="申请理由" min-width="200" show-overflow-tooltip>
          <template #default="{ row }">{{ row.reason || '—' }}</template>
        </el-table-column>
        <el-table-column label="状态" width="100" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="statusType(row.status)">{{ statusText(row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="提交时间" width="170">
          <template #default="{ row }">{{ row.createdAt || '—' }}</template>
        </el-table-column>
        <el-table-column label="审核信息" min-width="160">
          <template #default="{ row }">
            <template v-if="row.status !== 'PENDING'">
              <div>{{ row.reviewedAt || '—' }}</div>
              <small class="muted">{{ row.reviewRemark || '—' }}</small>
            </template>
            <span v-else class="muted">—</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="150" align="center" fixed="right">
          <template #default="{ row }">
            <template v-if="row.status === 'PENDING'">
              <el-button type="success" link @click="openReview(row, true)">通过</el-button>
              <el-button type="danger" link @click="openReview(row, false)">驳回</el-button>
            </template>
            <span v-else class="muted">已处理</span>
          </template>
        </el-table-column>
      </el-table>

      <el-empty v-if="!loading && !rows.length" description="没有符合条件的教务申请" :image-size="72" />

      <div class="pagination-wrap">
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

    <el-dialog
      v-model="reviewVisible"
      :title="approveMode ? '通过教务申请' : '驳回教务申请'"
      width="480px"
    >
      <p class="muted" style="margin-top: 0">
        {{ approveMode ? '通过后将授予该用户教务身份，并绑定到所选学校 / 二级学院。' : '请填写驳回原因，申请人可在「我的 - 教务申请」里看到。' }}
      </p>
      <el-form label-width="80px">
        <el-form-item label="申请人">
          <span>{{ current?.nickname || '—' }}（{{ current?.realName || '—' }}）</span>
        </el-form-item>
        <el-form-item label="申请身份">
          <span>{{ current?.schoolName || '—' }} · {{ current?.level === 'COLLEGE' ? current?.collegeName || '—' : '校级教务' }}</span>
        </el-form-item>
        <el-form-item :label="approveMode ? '审核备注' : '驳回原因'" :required="!approveMode">
          <el-input
            v-model="remark"
            type="textarea"
            :rows="4"
            maxlength="500"
            show-word-limit
            :placeholder="approveMode ? '可选，例如：已核对教务身份' : '例如：资料不完整，请补充教务证明'"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="reviewVisible = false">取消</el-button>
        <el-button :type="approveMode ? 'success' : 'danger'" :loading="submitting" @click="submitReview">
          {{ approveMode ? '确认通过' : '确认驳回' }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { adminAcademicApplies, reviewAdminAcademicApply } from '@/api/modules'

const loading = ref(false)
const rows = ref([])
const total = ref(0)
const pendingCount = computed(() => rows.value.filter((r) => r.status === 'PENDING').length)
const query = reactive({ status: '', keyword: '', page: 1, size: 20 })

const reviewVisible = ref(false)
const approveMode = ref(true)
const current = ref(null)
const remark = ref('')
const submitting = ref(false)

async function load() {
  loading.value = true
  try {
    const res = await adminAcademicApplies({ ...query })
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

function openReview(row, approve) {
  current.value = row
  approveMode.value = approve
  remark.value = ''
  reviewVisible.value = true
}

async function submitReview() {
  if (!approveMode.value && !remark.value.trim()) {
    ElMessage.warning('驳回申请请填写原因')
    return
  }
  submitting.value = true
  try {
    await reviewAdminAcademicApply(current.value.id, {
      approved: approveMode.value,
      remark: remark.value.trim()
    })
    ElMessage.success(approveMode.value ? '已通过，教务身份已开通' : '已驳回申请')
    reviewVisible.value = false
    load()
  } finally {
    submitting.value = false
  }
}

function statusText(s) {
  return { PENDING: '待审核', APPROVED: '已通过', REJECTED: '已驳回' }[s] || s
}

function statusType(s) {
  return { PENDING: 'warning', APPROVED: 'success', REJECTED: 'danger' }[s] || 'info'
}

onMounted(load)
</script>

<style scoped>
.pagination-wrap {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}
</style>

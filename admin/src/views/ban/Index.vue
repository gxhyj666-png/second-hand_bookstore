<template>
  <div>
    <div class="page-title">
      <div>
        <h2>封禁管理</h2>
        <p>封禁会把账号置为 FROZEN（无法登录与发布），并留一条 operation 记录；解封立即恢复为 NORMAL</p>
      </div>
      <el-tag type="danger" effect="plain" round>生效中 {{ activeCount }} 条</el-tag>
    </div>

    <el-card class="page-card" shadow="never">
      <div class="toolbar">
        <el-input v-model="form.userId" placeholder="用户 ID" style="width: 130px" />
        <el-input v-model="form.days" placeholder="天数（0=永久）" style="width: 150px" />
        <el-input v-model="form.reason" placeholder="封禁原因" style="width: 260px" maxlength="120" />
        <el-button type="danger" :loading="submitting" @click="ban">封禁账号</el-button>
        <div class="spacer"></div>
        <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 140px" @change="reload">
          <el-option label="全部状态" value="" />
          <el-option label="生效中" value="ACTIVE" />
          <el-option label="已解除" value="RELEASED" />
        </el-select>
        <el-button @click="reload">查询</el-button>
      </div>

      <el-table :data="rows" v-loading="loading" border>
        <el-table-column prop="id" label="ID" width="70" />
        <el-table-column prop="userId" label="用户 ID" width="100" align="center" />
        <el-table-column prop="reason" label="原因" min-width="220" show-overflow-tooltip />
        <el-table-column prop="days" label="天数" width="80" align="center" />
        <el-table-column prop="startAt" label="开始" width="170" />
        <el-table-column prop="endAt" label="结束" width="170" />
        <el-table-column label="状态" width="100" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="row.status === 'ACTIVE' ? 'danger' : 'info'">
              {{ row.status === 'ACTIVE' ? '生效中' : '已解除' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="110" align="center" fixed="right">
          <template #default="{ row }">
            <el-button type="success" link :disabled="row.status !== 'ACTIVE'" @click="unban(row)">解封</el-button>
          </template>
        </el-table-column>
      </el-table>

      <el-empty v-if="!loading && !rows.length" description="没有封禁记录" :image-size="72" />

      <div class="pager">
        <el-pagination v-model:current-page="query.page" :page-size="query.size" :total="total" layout="prev, pager, next, total" background @current-change="load" />
      </div>
    </el-card>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { adminBans, banUser, unbanUser } from '@/api/modules'

const loading = ref(false)
const submitting = ref(false)
const rows = ref([])
const total = ref(0)
const query = reactive({ status: 'ACTIVE', page: 1, size: 20 })
const form = reactive({ userId: '', days: '7', reason: '' })
const activeCount = computed(() => rows.value.filter((r) => r.status === 'ACTIVE').length)

async function load() {
  loading.value = true
  try {
    const res = await adminBans({ ...query })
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
async function ban() {
  if (!form.userId || !form.reason.trim()) {
    ElMessage.warning('请填写用户 ID 与原因')
    return
  }
  try {
    await ElMessageBox.confirm(`确认封禁用户 #${form.userId} ${form.days || 0} 天？`, '封禁账号', { type: 'warning' })
  } catch {
    return
  }
  submitting.value = true
  try {
    await banUser(form.userId, { days: Number(form.days) || 0, reason: form.reason.trim() })
    ElMessage.success('已封禁')
    form.userId = ''
    form.reason = ''
    await load()
  } finally {
    submitting.value = false
  }
}
async function unban(row) {
  try {
    await ElMessageBox.confirm(`确认解封用户 #${row.userId}？`, '解封账号', { type: 'warning' })
  } catch {
    return
  }
  await unbanUser(row.userId)
  ElMessage.success('已解封')
  await load()
}

onMounted(load)
</script>

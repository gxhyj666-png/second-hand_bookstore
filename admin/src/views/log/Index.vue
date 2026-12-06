<template>
  <div>
    <div class="page-title">
      <div>
        <h2>操作日志</h2>
        <p>后台关键动作（审核、封禁、结算、退款处理等）都会落一行，便于追溯“谁在什么时候改了什么”</p>
      </div>
    </div>

    <el-card class="page-card" shadow="never">
      <div class="toolbar">
        <el-select v-model="query.action" placeholder="全部动作" clearable filterable style="width: 220px" @change="reload">
          <el-option label="全部动作" value="" />
          <el-option v-for="a in actions" :key="a" :label="a" :value="a" />
        </el-select>
        <el-button type="primary" @click="reload">查询</el-button>
        <div class="spacer"></div>
        <span class="muted">共 {{ total }} 条</span>
      </div>

      <el-table :data="rows" v-loading="loading" border>
        <el-table-column prop="id" label="ID" width="80" />
        <el-table-column prop="createdAt" label="时间" width="180" />
        <el-table-column prop="adminId" label="操作人" width="100" align="center" />
        <el-table-column label="动作" width="220">
          <template #default="{ row }">
            <el-tag size="small" effect="plain">{{ row.action }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="target" label="对象" min-width="200" show-overflow-tooltip />
        <el-table-column prop="detail" label="说明" min-width="240" show-overflow-tooltip />
      </el-table>

      <el-empty v-if="!loading && !rows.length" description="没有操作日志" :image-size="72" />

      <div class="pager">
        <el-pagination v-model:current-page="query.page" :page-size="query.size" :total="total" layout="prev, pager, next, total" background @current-change="load" />
      </div>
    </el-card>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { adminLogs } from '@/api/modules'

const loading = ref(false)
const rows = ref([])
const total = ref(0)
const query = reactive({ action: '', page: 1, size: 20 })
const actions = ['USER_VERIFY_APPROVE', 'USER_VERIFY_REJECT', 'AUDIT_APPROVE', 'AUDIT_REJECT', 'BAN_USER', 'UNBAN_USER', 'SETTLE_OPERATOR', 'REFUND_AGREE', 'REFUND_REJECT']

async function load() {
  loading.value = true
  try {
    const res = await adminLogs({ ...query })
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

onMounted(load)
</script>

<template>
  <div>
    <div class="page-title">
      <div>
        <h2>分销明细</h2>
        <p>一单一结：一级按成交价 1%、二级按 0.5%，成交核销时自动入账，退款整单冲正</p>
      </div>
      <el-tag type="info" effect="plain" round>共 {{ total }} 条</el-tag>
    </div>

    <el-card class="page-card" shadow="never">
      <el-table :data="rows" v-loading="loading" border>
        <el-table-column prop="orderNo" label="订单号" min-width="200" />
        <el-table-column label="成交价" width="120" align="right">
          <template #default="{ row }">¥{{ money(row.orderAmount) }}</template>
        </el-table-column>
        <el-table-column label="一级分销" min-width="170">
          <template #default="{ row }">
            <div>#{{ row.level1Id || '—' }}</div>
            <small class="muted">1% · ¥{{ money(row.level1Amount) }}</small>
          </template>
        </el-table-column>
        <el-table-column label="二级分销" min-width="170">
          <template #default="{ row }">
            <div>#{{ row.level2Id || '—' }}</div>
            <small class="muted">0.5% · ¥{{ money(row.level2Amount) }}</small>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="110" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="row.status === 'SETTLED' ? 'success' : 'info'">
              {{ row.status === 'SETTLED' ? '已结算' : '已冲正' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="createdAt" label="结算时间" width="180" />
      </el-table>
      <el-empty v-if="!loading && !rows.length" description="还没有分销提成（成交核销后生成）" :image-size="72" />
      <div class="pager">
        <el-pagination v-model:current-page="query.page" :page-size="query.size" :total="total" layout="prev, pager, next, total" background @current-change="load" />
      </div>
    </el-card>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { adminDistributions } from '@/api/modules'

const loading = ref(false)
const rows = ref([])
const total = ref(0)
const query = reactive({ page: 1, size: 20 })
const money = (v) => Number(v || 0).toFixed(2)

async function load() {
  loading.value = true
  try {
    const res = await adminDistributions({ ...query })
    rows.value = res.records || []
    total.value = res.total || 0
  } finally {
    loading.value = false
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

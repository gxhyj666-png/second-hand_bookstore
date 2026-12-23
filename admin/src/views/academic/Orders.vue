<template>
  <div>
    <div class="page-title">
      <div>
        <h2>{{ pageTitle }}</h2>
        <p>本校商品产生的订单，用来核对成交规模与平台服务费；资金本身线下结算</p>
      </div>
      <el-tag type="info" effect="plain" round>共 {{ total }} 单</el-tag>
    </div>

    <el-card class="page-card" shadow="never">
      <el-table :data="rows" v-loading="loading" border>
        <el-table-column prop="orderNo" label="订单号" width="190" />
        <el-table-column prop="title" label="商品" min-width="220" show-overflow-tooltip />
        <el-table-column label="金额" width="110" align="right">
          <template #default="{ row }">¥{{ Number(row.amount || 0).toFixed(2) }}</template>
        </el-table-column>
        <el-table-column label="服务费" width="110" align="right">
          <template #default="{ row }">¥{{ Number(row.commission || 0).toFixed(2) }}</template>
        </el-table-column>
        <el-table-column label="状态" width="130" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="statusType(row.status)">{{ statusText(row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="buyer" label="买家" width="120" show-overflow-tooltip />
        <el-table-column prop="seller" label="卖家" width="120" show-overflow-tooltip />
        <el-table-column prop="createdAt" label="下单时间" width="170" />
        <el-table-column prop="completedAt" label="完成时间" width="170" />
      </el-table>

      <el-empty v-if="!loading && !rows.length" description="本校还没有成交订单" :image-size="72" />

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
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { academicOrders } from '@/api/modules'
import { useAcademicContext } from '@/composables/useAcademicContext'

const { context, ensure } = useAcademicContext()
const pageTitle = computed(() =>
  [context.value.schoolName || '', context.value.restricted ? context.value.collegeName : '', '本校成交明细']
    .filter(Boolean)
    .join(' · ')
)

const loading = ref(false)
const rows = ref([])
const total = ref(0)
const query = reactive({ page: 1, size: 20 })

const STATUS = {
  PENDING_PAY: '待卖家确认',
  MEET_PENDING: '待确认地点',
  WAIT_VERIFY: '待核销',
  COMPLETED: '已完成',
  REFUNDING: '退款中',
  REFUND_AGREED: '同意退款',
  REFUNDED: '已退款',
  ARBITRATING: '仲裁中',
  CLOSED: '已关闭'
}

const statusText = (s) => STATUS[s] || s || '—'
const statusType = (s) => {
  if (s === 'COMPLETED') return 'success'
  if (['REFUNDED', 'CLOSED'].includes(s)) return 'info'
  if (['REFUNDING', 'ARBITRATING', 'REFUND_AGREED'].includes(s)) return 'danger'
  return 'warning'
}

async function load() {
  loading.value = true
  try {
    const res = await academicOrders({ ...query })
    rows.value = res.records || []
    total.value = res.total || 0
  } finally {
    loading.value = false
  }
}

onMounted(async () => {
  await ensure()
  await load()
})
</script>

<style scoped>
.pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}
</style>

<template>
  <div>
    <div class="page-title">
      <div>
        <h2>商户会员</h2>
        <p>会员按包月 12 元 / 包年 98 元售卖，额度内订单平台服务费由会员权益抵扣</p>
      </div>
      <el-tag type="info" effect="plain" round>共 {{ rows.length }} 条</el-tag>
    </div>

    <el-card class="page-card" shadow="never">
      <el-table :data="rows" v-loading="loading" border>
        <el-table-column label="店铺" min-width="200">
          <template #default="{ row }">
            <strong>{{ row.shopName }}</strong>
            <small class="muted">商户 #{{ row.merchantId }} · 用户 #{{ row.userId }}</small>
          </template>
        </el-table-column>
        <el-table-column prop="level" label="等级" width="90" align="center" />
        <el-table-column label="购买" width="150">
          <template #default="{ row }">{{ row.months }} 个月 · ¥{{ money(row.amount) }}</template>
        </el-table-column>
        <el-table-column label="免服务费额度" min-width="180">
          <template #default="{ row }">
            <div class="quota">
              <el-progress :percentage="usedPercent(row)" :stroke-width="8" :show-text="false" />
              <small class="muted">已用 {{ row.used }} / {{ row.quota }} 本</small>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="有效期" min-width="200">
          <template #default="{ row }">{{ day(row.startAt) }} ~ {{ day(row.expireAt) }}</template>
        </el-table-column>
        <el-table-column label="状态" width="110" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="row.status === 'ACTIVE' ? 'success' : 'info'">
              {{ row.status === 'ACTIVE' ? '生效中' : '已过期' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="payNo" label="支付流水" min-width="170" />
      </el-table>
      <el-empty v-if="!loading && !rows.length" description="还没有商户购买会员" :image-size="72" />
    </el-card>
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { adminMemberships } from '@/api/modules'

const loading = ref(false)
const rows = ref([])
const money = (v) => Number(v || 0).toFixed(2)
const day = (v) => (v ? String(v).slice(0, 10) : '—')
const usedPercent = (row) => {
  const quota = Number(row.quota) || 0
  if (!quota) return 0
  return Math.min(100, Math.round((Number(row.used) / quota) * 100))
}

async function load() {
  loading.value = true
  try {
    rows.value = (await adminMemberships()) || []
  } finally {
    loading.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.quota {
  display: flex;
  flex-direction: column;
  gap: 4px;
}
</style>

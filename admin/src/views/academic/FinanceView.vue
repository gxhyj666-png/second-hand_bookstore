<template>
  <div>
    <div class="page-title">
      <div>
        <h2>{{ pageTitle }}</h2>
        <p>按本校商品关联的有效订单统计成交、平台服务费与退款，按月聚合；资金本身线下结算</p>
      </div>
      <div class="title-actions">
        <el-tag type="success" effect="plain" round>{{ data.schoolName || '本校' }}</el-tag>
        <el-radio-group v-model="months" size="small" @change="load">
          <el-radio-button :value="6">近 6 个月</el-radio-button>
          <el-radio-button :value="12">近 12 个月</el-radio-button>
        </el-radio-group>
      </div>
    </div>

    <el-row :gutter="16" class="stat-row" v-loading="loading">
      <el-col v-for="card in statCards" :key="card.label" :xs="12" :sm="8" :md="4">
        <el-card shadow="never" class="fin-stat-card">
          <span class="fin-stat-label">{{ card.label }}</span>
          <strong class="fin-stat-value" :class="{ warn: card.warn }">{{ card.value }}</strong>
          <small class="muted">{{ card.hint }}</small>
        </el-card>
      </el-col>
    </el-row>

    <el-card class="page-card" shadow="never">
      <div class="toolbar">
        <strong class="section-title">月度明细</strong>
        <span class="muted">单位：元</span>
        <div class="spacer"></div>
        <span class="muted">共 {{ buckets.length }} 个月</span>
      </div>

      <el-table :data="buckets" v-loading="loading" border>
        <el-table-column label="月份" width="120">
          <template #default="{ row }">
            <div class="month-cell">
              <strong>{{ row.label || row.key }}</strong>
              <small class="muted">{{ row.key }}</small>
            </div>
          </template>
        </el-table-column>
        <el-table-column prop="orderCount" label="有效订单" width="100" align="center" />
        <el-table-column label="GMV" width="130" align="right">
          <template #default="{ row }">¥{{ money(row.gmv) }}</template>
        </el-table-column>
        <el-table-column label="GMV 走势" min-width="180">
          <template #default="{ row }">
            <div class="bar-track">
              <div class="bar-fill" :style="{ width: barWidth(row.gmv) }"></div>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="服务费" width="120" align="right">
          <template #default="{ row }">¥{{ money(row.commission) }}</template>
        </el-table-column>
        <el-table-column label="退款金额" width="120" align="right">
          <template #default="{ row }">¥{{ money(row.refundAmount) }}</template>
        </el-table-column>
        <el-table-column label="净收益" width="120" align="right">
          <template #default="{ row }">
            <span :class="{ 'net-negative': Number(row.net || 0) < 0 }">¥{{ money(row.net) }}</span>
          </template>
        </el-table-column>
      </el-table>

      <el-empty v-if="!loading && !buckets.length" description="暂无财务数据" :image-size="72" />
    </el-card>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { academicFinance } from '@/api/modules'
import { useAcademicContext } from '@/composables/useAcademicContext'

const { context, ensure } = useAcademicContext()
const pageTitle = computed(() =>
  [context.value.schoolName || '', context.value.restricted ? context.value.collegeName : '', '财务收益']
    .filter(Boolean)
    .join(' · ')
)

const loading = ref(false)
const months = ref(6)
const data = reactive({
  schoolId: null,
  schoolName: '',
  totals: {},
  buckets: []
})

const buckets = computed(() => data.buckets || [])

const money = (v) => Number(v || 0).toFixed(2)

const maxGmv = computed(() => {
  const values = buckets.value.map((b) => Number(b.gmv || 0))
  return values.length ? Math.max(...values) : 0
})

function barWidth(value) {
  const max = maxGmv.value
  const n = Number(value || 0)
  if (!max || max <= 0 || n <= 0) return '0%'
  return `${Math.max(2, Math.round((n / max) * 100))}%`
}

const statCards = computed(() => {
  const t = data.totals || {}
  return [
    { label: '有效订单', value: t.orderCount ?? 0, hint: '统计月份内订单数' },
    { label: '已付服务费订单', value: t.paidOrderCount ?? 0, hint: '已支付平台服务费' },
    { label: 'GMV', value: `¥${money(t.gmv)}`, hint: '成交总额' },
    { label: '平台服务费', value: `¥${money(t.commission)}`, hint: '服务费合计' },
    { label: '退款金额', value: `¥${money(t.refundAmount)}`, hint: '退款合计', warn: Number(t.refundAmount || 0) > 0 },
    { label: '净收益', value: `¥${money(t.net)}`, hint: 'GMV − 退款', warn: Number(t.net || 0) < 0 }
  ]
})

async function load() {
  loading.value = true
  try {
    const res = (await academicFinance({ months: months.value })) || {}
    data.schoolId = res.schoolId ?? null
    data.schoolName = res.schoolName || ''
    data.totals = res.totals || {}
    data.buckets = Array.isArray(res.buckets) ? res.buckets : []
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
.title-actions {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
}
.stat-row {
  row-gap: 16px;
  margin-bottom: 16px;
}
.fin-stat-card {
  border-radius: 12px;
  height: 100%;
}
.fin-stat-label {
  display: block;
  color: var(--el-text-color-secondary);
  font-size: 13px;
}
.fin-stat-value {
  display: block;
  margin: 6px 0 4px;
  font-size: 22px;
  line-height: 1.15;
  font-variant-numeric: tabular-nums;
  word-break: break-all;
}
.fin-stat-value.warn {
  color: var(--el-color-warning);
}
.section-title {
  font-size: 15px;
  font-weight: 600;
}
.month-cell {
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.month-cell small {
  font-size: 11px;
}
.bar-track {
  width: 100%;
  height: 10px;
  border-radius: 999px;
  background: #edf2ef;
  overflow: hidden;
}
.bar-fill {
  height: 100%;
  border-radius: 999px;
  background: linear-gradient(90deg, #2f8b64, #1f6a4d);
  transition: width 0.25s ease;
}
.net-negative {
  color: var(--el-color-danger);
}
</style>

<template>
  <div>
    <div class="page-title">
      <div>
        <h2>{{ pageTitle }}</h2>
        <p>本校学生认证、在售商品与成交概况；数据范围钉在账号绑定的学校{{ context.restricted ? '与学院' : '' }}上</p>
      </div>
      <el-tag type="success" effect="plain" round>{{ data.schoolName || '本校' }}</el-tag>
    </div>

    <el-row :gutter="16" class="stat-row" v-loading="loading">
      <el-col :xs="12" :sm="8" :md="6">
        <el-card shadow="never" class="stat-card">
          <span class="stat-label">学生账号</span>
          <strong class="stat-value">{{ data.studentCount ?? 0 }}</strong>
          <small class="muted">{{ data.city || '—' }}</small>
        </el-card>
      </el-col>
      <el-col :xs="12" :sm="8" :md="6">
        <el-card shadow="never" class="stat-card">
          <span class="stat-label">待审核认证</span>
          <strong class="stat-value warn">{{ data.pendingVerifies ?? 0 }}</strong>
          <small class="muted">
            <router-link to="/academic/verifies">去审核</router-link>
          </small>
        </el-card>
      </el-col>
      <el-col :xs="12" :sm="8" :md="6">
        <el-card shadow="never" class="stat-card">
          <span class="stat-label">{{ context.restricted ? '本学院' : '院系 / 专业' }}</span>
          <strong class="stat-value">{{ data.collegeCount ?? 0 }}</strong>
          <small class="muted">
            <router-link to="/academic/colleges">维护字典</router-link>
          </small>
        </el-card>
      </el-col>
      <el-col :xs="12" :sm="8" :md="6">
        <el-card shadow="never" class="stat-card">
          <span class="stat-label">在售商品</span>
          <strong class="stat-value">{{ data.onSaleListings ?? 0 }}</strong>
          <small class="muted">本校 listings</small>
        </el-card>
      </el-col>
      <el-col :xs="12" :sm="8" :md="6">
        <el-card shadow="never" class="stat-card">
          <span class="stat-label">成交订单</span>
          <strong class="stat-value">{{ data.orderCount ?? 0 }}</strong>
          <small class="muted">
            <router-link to="/academic/orders">看明细</router-link>
          </small>
        </el-card>
      </el-col>
      <el-col :xs="12" :sm="8" :md="6">
        <el-card shadow="never" class="stat-card">
          <span class="stat-label">成交额（GMV）</span>
          <strong class="stat-value">¥{{ money(data.gmv) }}</strong>
          <small class="muted">平台服务费 ¥{{ money(data.platformFee) }}</small>
        </el-card>
      </el-col>
      <el-col :xs="12" :sm="8" :md="6">
        <el-card shadow="never" class="stat-card">
          <span class="stat-label">教材导入</span>
          <strong class="stat-value">CSV</strong>
          <small class="muted">
            <router-link to="/academic/textbooks">上传教材清单</router-link>
          </small>
        </el-card>
      </el-col>
    </el-row>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { academicOverview } from '@/api/modules'
import { useAcademicContext } from '@/composables/useAcademicContext'

const { context, ensure } = useAcademicContext()
const pageTitle = computed(() =>
  [context.value.schoolName || '', context.value.restricted ? context.value.collegeName : '', '教务概览']
    .filter(Boolean)
    .join(' · ')
)

const loading = ref(false)
const data = reactive({})

const money = (v) => Number(v || 0).toFixed(2)

async function load() {
  loading.value = true
  try {
    Object.assign(data, await academicOverview())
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
.stat-row {
  row-gap: 16px;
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
}
.stat-value.warn {
  color: var(--el-color-warning);
}
</style>

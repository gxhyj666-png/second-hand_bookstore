<template>
  <div>
    <div class="page-title">
      <div>
        <h2>教材与课程绑定</h2>
        <p>本校教材清单；批量导入按 ISBN 和课程号建教材并绑定到课程，已存在的 ISBN 会跳过</p>
      </div>
      <el-button type="primary" @click="openImport">批量导入 CSV</el-button>
    </div>

    <el-card class="page-card" shadow="never">
      <div class="toolbar">
        <el-input
          v-model="query.keyword"
          placeholder="书名 / 作者 / ISBN"
          clearable
          style="width: 260px"
          @keyup.enter="reload"
        />
        <el-button type="primary" @click="reload">查询</el-button>
        <div class="spacer"></div>
        <span class="muted">共 {{ total }} 本</span>
      </div>

      <el-table :data="rows" v-loading="loading" border>
        <el-table-column label="封面" width="88" align="center">
          <template #default="{ row }">
            <el-image v-if="row.coverUrl" :src="row.coverUrl" fit="cover" class="cover" :preview-src-list="[row.coverUrl]" preview-teleported />
            <span v-else class="muted">—</span>
          </template>
        </el-table-column>
        <el-table-column prop="title" label="书名" min-width="220" show-overflow-tooltip />
        <el-table-column prop="author" label="作者" min-width="130" show-overflow-tooltip />
        <el-table-column prop="publisher" label="出版社" min-width="150" show-overflow-tooltip />
        <el-table-column prop="edition" label="版次" width="90" />
        <el-table-column prop="price" label="定价" width="90" align="right">
          <template #default="{ row }">{{ row.price ? '¥' + Number(row.price).toFixed(2) : '—' }}</template>
        </el-table-column>
        <el-table-column prop="isbn13" label="ISBN" width="150" />
      </el-table>

      <el-empty v-if="!loading && !rows.length" description="本校还没有教材，先导入一份清单" :image-size="72" />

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

    <el-dialog v-model="importVisible" title="批量导入教材" width="640px" @closed="result = null">
      <p class="muted">
        每行一本，逗号或制表符分隔，列顺序：<code>isbn, 书名, 作者, 出版社, 版次, 定价, 课程号</code>；
        第一行表头可省略。课程号必须是本校已有课程（如 MATH101）。
      </p>
      <el-input
        v-model="csv"
        type="textarea"
        :rows="10"
        placeholder="9787040396637,高等数学（第七版）上册,同济大学数学系,高等教育出版社,7,49.80,MATH101"
      />
      <div class="import-actions">
        <el-button link @click="fillSample">填入示例</el-button>
        <span class="muted">支持从 Excel 直接复制粘贴</span>
      </div>
      <template #footer>
        <el-button @click="importVisible = false">取消</el-button>
        <el-button type="primary" :loading="importing" :disabled="!csv.trim()" @click="doImport">开始导入</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="resultVisible" title="导入结果" width="620px">
      <el-row :gutter="12" class="result-row">
        <el-col :span="6"><div class="result-box"><strong>{{ result?.created ?? 0 }}</strong><small>新建教材</small></div></el-col>
        <el-col :span="6"><div class="result-box"><strong>{{ result?.bound ?? 0 }}</strong><small>绑定课程</small></div></el-col>
        <el-col :span="6"><div class="result-box"><strong>{{ result?.skipped ?? 0 }}</strong><small>已存在跳过</small></div></el-col>
        <el-col :span="6"><div class="result-box danger"><strong>{{ result?.failed?.length ?? 0 }}</strong><small>失败行</small></div></el-col>
      </el-row>
      <el-table v-if="result?.failed?.length" :data="result.failed" size="small" border max-height="260">
        <el-table-column prop="line" label="行" width="70" />
        <el-table-column prop="reason" label="原因" min-width="160" />
        <el-table-column prop="raw" label="原始内容" min-width="220" show-overflow-tooltip />
      </el-table>
      <template #footer>
        <el-button type="primary" @click="resultVisible = false">知道了</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { academicTextbooks, importAcademicTextbooks } from '@/api/modules'

const loading = ref(false)
const rows = ref([])
const total = ref(0)
const query = reactive({ keyword: '', page: 1, size: 20 })

const importVisible = ref(false)
const csv = ref('')
const importing = ref(false)
const resultVisible = ref(false)
const result = ref(null)

async function load() {
  loading.value = true
  try {
    const res = await academicTextbooks({ ...query })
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

function openImport() {
  csv.value = ''
  importVisible.value = true
}

function fillSample() {
  csv.value = [
    'isbn,书名,作者,出版社,版次,定价,课程号',
    '9787040396637,高等数学（第七版）上册,同济大学数学系,高等教育出版社,7,49.80,MATH101'
  ].join('\n')
}

async function doImport() {
  importing.value = true
  try {
    result.value = await importAcademicTextbooks({ csv: csv.value })
    importVisible.value = false
    resultVisible.value = true
    ElMessage.success(`导入完成：新建 ${result.value?.created ?? 0} 本`)
    load()
  } finally {
    importing.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.cover {
  width: 44px;
  height: 58px;
  border-radius: 4px;
}
.pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}
.import-actions {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 8px;
}
.result-row {
  margin-bottom: 12px;
}
.result-box {
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: 10px 12px;
  border-radius: 10px;
  background: var(--el-fill-color-light);
}
.result-box strong {
  font-size: 20px;
}
.result-box.danger strong {
  color: var(--el-color-danger);
}
</style>

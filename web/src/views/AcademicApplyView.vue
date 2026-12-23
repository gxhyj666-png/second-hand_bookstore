<template>
  <div class="page academic-apply-page">
    <van-nav-bar title="教务申请" left-arrow fixed placeholder safe-area-inset-top @click-left="router.back()" />

    <div class="container">
      <section class="card hero">
        <h1>申请成为教务</h1>
        <p class="muted">
          教务身份分为两级：<strong>校级教务</strong>可管理全校的学生认证审核、院系专业、学校信息、年级、财务收益与教材课程绑定；
          <strong>院级教务</strong>只管理所选二级学院的学生认证、课程绑定与本院成交数据。
          <br />提交后由平台管理员审核，通过后可在管理后台进入「教务端」。
        </p>
      </section>

      <section class="card">
        <h2 class="card-title">申请信息</h2>
        <van-cell-group inset class="form-group">
          <van-field label="教务级别" readonly>
            <template #input>
              <van-radio-group v-model="form.level" direction="horizontal" class="level-group">
                <van-radio name="SCHOOL">校级教务</van-radio>
                <van-radio name="COLLEGE">院级教务</van-radio>
              </van-radio-group>
            </template>
          </van-field>
          <van-field
            v-model="schoolText"
            label="学校"
            readonly
            is-link
            placeholder="请选择学校"
            @click="openSchoolPicker"
          />
          <van-field
            v-if="form.level === 'COLLEGE'"
            v-model="collegeText"
            label="二级学院"
            readonly
            is-link
            placeholder="请选择二级学院"
            @click="openCollegePicker"
          />
          <van-field v-model="form.realName" label="真实姓名" maxlength="32" placeholder="用于审核核对身份" clearable />
          <van-field v-model="form.phone" label="联系电话" type="tel" maxlength="20" placeholder="便于审核联系" clearable />
          <van-field
            v-model="form.reason"
            label="申请理由"
            type="textarea"
            rows="3"
            maxlength="500"
            show-word-limit
            autosize
            placeholder="请说明身份（如教务老师 / 学生会干部）与申请原因"
          />
        </van-cell-group>
        <p class="muted tip">
          {{ form.level === 'COLLEGE' ? '院级教务必须选择所属二级学院，审核通过后数据范围仅限该学院。' : '校级教务数据范围为所选的整所学校。' }}
        </p>
        <van-button block round type="primary" class="submit" :loading="submitting" @click="submit">
          提交教务申请
        </van-button>
      </section>

      <section class="card">
        <h2 class="card-title">我的申请记录</h2>
        <p v-if="loadingMine" class="muted">加载中…</p>
        <p v-else-if="!mine.length" class="muted">还没有提交过教务申请。</p>
        <div v-else class="apply-list">
          <div v-for="item in mine" :key="item.id" class="apply-item">
            <div class="apply-head">
              <strong>{{ item.schoolName || '学校' }}{{ item.collegeName ? ' · ' + item.collegeName : '' }}</strong>
              <van-tag :type="statusTag(item.status)" plain>{{ statusText(item.status) }}</van-tag>
            </div>
            <p class="muted">
              {{ item.level === 'COLLEGE' ? '院级教务' : '校级教务' }} · 申请人 {{ item.realName }} · {{ item.phone }}
            </p>
            <p v-if="item.reason" class="reason">{{ item.reason }}</p>
            <p v-if="item.reviewRemark" class="muted">审核备注：{{ item.reviewRemark }}</p>
            <p class="muted time">{{ item.createdAt }}</p>
          </div>
        </div>
      </section>
    </div>

    <van-popup v-model:show="schoolPicker" position="bottom" round>
      <van-picker :columns="schoolColumns" title="选择学校" @confirm="onSchoolConfirm" @cancel="schoolPicker = false" />
    </van-popup>
    <van-popup v-model:show="collegePicker" position="bottom" round>
      <van-picker :columns="collegeColumns" title="选择二级学院" @confirm="onCollegeConfirm" @cancel="collegePicker = false" />
    </van-popup>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { showToast } from 'vant'
import { academicApplyApi } from '@/api'
import { useUserStore } from '@/store/user'

const router = useRouter()
const store = useUserStore()

const options = reactive({ schools: [], levels: [] })
const form = reactive({
  level: 'SCHOOL',
  schoolId: null,
  collegeId: null,
  realName: '',
  phone: '',
  reason: ''
})
const mine = ref([])
const loadingMine = ref(false)
const submitting = ref(false)

const schoolPicker = ref(false)
const collegePicker = ref(false)

const schools = computed(() => options.schools || [])
const currentSchool = computed(() => schools.value.find((s) => s.id === form.schoolId) || null)
const currentColleges = computed(() => currentSchool.value?.colleges || [])

const schoolText = computed(() => currentSchool.value?.name || '')
const collegeText = computed(() => currentColleges.value.find((c) => c.id === form.collegeId)?.name || '')

const schoolColumns = computed(() => schools.value.map((s) => ({ text: s.city ? `${s.name}（${s.city}）` : s.name, value: s.id })))
const collegeColumns = computed(() => currentColleges.value.map((c) => ({ text: c.name, value: c.id })))

watch(
  () => form.level,
  (lv) => {
    if (lv === 'SCHOOL') {
      form.collegeId = null
    }
  }
)

watch(
  () => form.schoolId,
  () => {
    form.collegeId = null
  }
)

function openSchoolPicker() {
  if (!schoolColumns.value.length) return showToast('暂无可选学校')
  schoolPicker.value = true
}

function openCollegePicker() {
  if (!currentSchool.value) return showToast('请先选择学校')
  if (!collegeColumns.value.length) return showToast('该学校暂未维护二级学院')
  collegePicker.value = true
}

function onSchoolConfirm({ selectedOptions }) {
  form.schoolId = selectedOptions?.[0]?.value ?? null
  schoolPicker.value = false
}

function onCollegeConfirm({ selectedOptions }) {
  form.collegeId = selectedOptions?.[0]?.value ?? null
  collegePicker.value = false
}

function statusText(s) {
  return s === 'PENDING' ? '待审核' : s === 'APPROVED' ? '已通过' : s === 'REJECTED' ? '已驳回' : s
}

function statusTag(s) {
  return s === 'APPROVED' ? 'success' : s === 'REJECTED' ? 'danger' : 'warning'
}

async function loadMine() {
  loadingMine.value = true
  try {
    mine.value = (await academicApplyApi.mine()) || []
  } catch {
    // 请求层已提示
  } finally {
    loadingMine.value = false
  }
}

async function loadOptions() {
  try {
    const res = await academicApplyApi.options()
    options.schools = res?.schools || []
    options.levels = res?.levels || []
  } catch {
    // 请求层已提示
  }
}

onMounted(async () => {
  if (!store.isLogin) {
    router.replace({ path: '/login', query: { redirect: '/academic-apply' } })
    return
  }
  await Promise.all([loadOptions(), loadMine()])
  if (store.user?.schoolId && !form.schoolId) {
    form.schoolId = store.user.schoolId
  }
  if (store.user?.realName) form.realName = store.user.realName
  if (store.user?.phone) form.phone = store.user.phone
})

async function submit() {
  if (submitting.value) return
  if (!form.schoolId) return showToast('请选择学校')
  if (form.level === 'COLLEGE' && !form.collegeId) return showToast('院级教务请选择二级学院')
  if (!form.realName.trim()) return showToast('请填写真实姓名')
  if (!form.phone.trim()) return showToast('请填写联系电话')
  submitting.value = true
  try {
    await academicApplyApi.submit({
      schoolId: form.schoolId,
      collegeId: form.level === 'COLLEGE' ? form.collegeId : 0,
      level: form.level,
      realName: form.realName.trim(),
      phone: form.phone.trim(),
      reason: form.reason.trim()
    })
    showToast('申请已提交，等待平台审核')
    form.reason = ''
    await loadMine()
  } catch {
    // 请求层已提示
  } finally {
    submitting.value = false
  }
}
</script>

<style scoped>
.academic-apply-page {
  padding-bottom: 40px;
}
.hero {
  margin-top: 12px;
}
.hero h1 {
  font-size: 18px;
  margin: 0 0 6px;
  color: var(--ink);
}
.card-title {
  font-size: 14px;
  margin: 0 0 8px;
  color: var(--ink);
}
.form-group {
  margin: 0 0 4px;
}
.level-group {
  display: flex;
  gap: 16px;
}
.submit {
  margin-top: 14px;
}
.tip {
  margin: 10px 0 0;
  font-size: 12px;
}
.apply-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.apply-item {
  border: 1px solid var(--line, #eee);
  border-radius: 10px;
  padding: 10px 12px;
}
.apply-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
  font-size: 13px;
}
.apply-item p {
  margin: 4px 0 0;
  font-size: 12px;
}
.reason {
  color: var(--ink);
  white-space: pre-wrap;
  word-break: break-word;
}
.time {
  font-size: 11px;
}
</style>

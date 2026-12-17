<template>
  <div class="page promo-bind-page">
    <van-nav-bar title="绑定运营推广码" left-arrow fixed placeholder safe-area-inset-top @click-left="router.back()" />

    <div class="container">
      <section class="card intro">
        <h2>运营推广码</h2>
        <p class="muted">
          输入运营人员提供的推广码并绑定后，你的账号会与这位运营建立推广关系；之后你在平台的每笔成交都会给
          TA 记 1% 提成。
        </p>
        <p class="tip">
          <van-icon name="info-o" />
          推广关系只能绑定一次，绑定后不可更换或解绑，请确认无误再提交。
        </p>
      </section>

      <div v-if="loading" class="loading-wrap">
        <van-loading size="24">加载中…</van-loading>
      </div>

      <template v-else-if="bound">
        <van-cell-group inset class="bound-card">
          <van-cell title="绑定状态" value="已绑定" />
          <van-cell title="推广员" :value="bound.promoterNickname || '运营人员'" />
          <van-cell title="推广码" :value="bound.promoCode || '—'" />
          <van-cell v-if="bound.boundAt" title="绑定时间" :value="shortDate(bound.boundAt)" />
        </van-cell-group>
        <p class="bound-note muted">你已绑定过推广关系，不可重复绑定或更换。</p>
      </template>

      <template v-else>
        <van-cell-group inset class="form-card">
          <van-field
            v-model="code"
            label="推广码"
            placeholder="请输入运营人员提供的推广码"
            maxlength="16"
            clearable
            autocomplete="off"
            @update:model-value="onCodeInput"
            @keyup.enter="lookup"
          />
        </van-cell-group>

        <div v-if="lookupResult" class="lookup-result">
          <van-icon name="passed" />
          推广码 <strong>{{ lookupResult.promoCode }}</strong> 来自「{{ lookupResult.promoterNickname || '运营人员'
          }}」，确认无误后点击「确认绑定」。
        </div>

        <section class="actions">
          <van-button block round plain :loading="checking" :disabled="binding" @click="lookup">查询推广码</van-button>
          <van-button block round type="primary" :loading="binding" :disabled="checking" @click="bind">确认绑定</van-button>
        </section>
      </template>
    </div>
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { showConfirmDialog, showToast } from 'vant'
import { promotionApi } from '@/api'
import { shortDate } from '@/utils/format'

const router = useRouter()

const loading = ref(true)
const checking = ref(false)
const binding = ref(false)
const code = ref('')
/** 查询结果：{ valid, promoterId, promoterNickname, promoCode } */
const lookupResult = ref(null)
/** 已绑定时为 { bound, promoterId, promoterNickname, promoCode, boundAt } */
const bound = ref(null)

function normalize() {
  return code.value.trim().toUpperCase()
}

/** 输入变动后旧的查询结果不再对应当前推广码，先清掉避免误导 */
function onCodeInput() {
  lookupResult.value = null
}

async function loadMine() {
  loading.value = true
  try {
    const data = await promotionApi.mine()
    bound.value = data && data.bound ? data : null
  } catch {
    // 请求层已统一提示
  } finally {
    loading.value = false
  }
}

async function lookup() {
  if (checking.value) return
  const c = normalize()
  if (!c) {
    showToast('请输入推广码')
    return
  }
  code.value = c
  checking.value = true
  try {
    lookupResult.value = await promotionApi.lookup(c)
  } catch {
    lookupResult.value = null
  } finally {
    checking.value = false
  }
}

async function bind() {
  if (binding.value) return
  const c = normalize()
  if (!c) {
    showToast('请输入推广码')
    return
  }
  code.value = c
  try {
    await showConfirmDialog({
      title: '确认绑定',
      message: `绑定后你与推广码 ${c} 的运营将建立推广关系，且只能绑定一次、不可更换。确定绑定？`
    })
  } catch {
    return
  }
  binding.value = true
  try {
    await promotionApi.bind(c)
    showToast('绑定成功')
    code.value = ''
    lookupResult.value = null
    await loadMine()
  } catch {
    // 请求层已统一提示（推广码无效 / 不能绑定自己 / 已绑定过推广关系）
  } finally {
    binding.value = false
  }
}

onMounted(loadMine)
</script>

<style scoped>
.promo-bind-page {
  padding-bottom: 32px;
}

.intro {
  padding: 16px;
}

.intro h2 {
  margin: 0 0 8px;
  font-size: 16px;
}

.intro p {
  margin: 0;
  line-height: 1.7;
  font-size: 13px;
}

.intro .tip {
  display: flex;
  gap: 6px;
  align-items: flex-start;
  margin-top: 10px;
  padding: 10px 12px;
  border-radius: 10px;
  background: var(--tl-primary-soft, #eef5f0);
  color: var(--tl-primary, #2f6b4f);
}

.loading-wrap {
  display: flex;
  justify-content: center;
  padding: 40px 0;
}

.form-card,
.bound-card {
  margin-top: 12px;
  overflow: hidden;
}

.lookup-result {
  display: flex;
  gap: 6px;
  align-items: flex-start;
  margin: 12px 16px 0;
  padding: 10px 12px;
  border-radius: 10px;
  background: var(--tl-primary-soft, #eef5f0);
  color: var(--tl-primary, #2f6b4f);
  font-size: 13px;
  line-height: 1.6;
}

.lookup-result .van-icon {
  margin-top: 2px;
  font-size: 16px;
}

.bound-note {
  margin: 12px 16px 0;
  font-size: 12px;
  line-height: 1.6;
}

.actions {
  display: grid;
  gap: 10px;
  margin-top: 18px;
  padding: 0 16px;
}
</style>

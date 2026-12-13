<template>
  <div class="page pay-accounts-page">
    <van-nav-bar title="绑定交易账户" left-arrow fixed placeholder safe-area-inset-top @click-left="router.back()" />

    <div class="container">
      <section class="card intro">
        <h2>收款方式</h2>
        <p class="muted">
          绑定你常用的收款账号，买家下单后会看到「建议付款方式」。平台不代收货款，钱仍然在
          线下当面或扫码支付给你本人；绑定只影响默认提示，不锁定渠道。
        </p>
        <p class="tip">
          <van-icon name="info-o" />
          微信和支付宝都绑定时，系统默认提醒买家优先用微信；买家付款时也可以自行改用另一种。
        </p>
      </section>

      <van-cell-group inset class="accounts">
        <van-cell center>
          <template #icon>
            <span class="account-icon wechat"><van-icon name="wechat" size="20" /></span>
          </template>
          <template #title>
            <strong>微信收款账号</strong>
            <p class="muted small">填微信号或绑定手机号</p>
          </template>
          <template #value>
            <span class="state" :class="{ on: form.wechat, first: preferred === 'WECHAT' }">
              {{ preferred === 'WECHAT' ? '默认优先' : form.wechat ? '已绑定' : '未绑定' }}
            </span>
          </template>
        </van-cell>
        <van-field v-model="form.wechat" placeholder="例如 wxid_xxx 或 13800000000" maxlength="64" clearable />

        <van-cell center class="alipay-cell">
          <template #icon>
            <span class="account-icon alipay"><van-icon name="alipay" size="20" /></span>
          </template>
          <template #title>
            <strong>支付宝收款账号</strong>
            <p class="muted small">填支付宝账号或绑定手机号</p>
          </template>
          <template #value>
            <span class="state" :class="{ on: form.alipay, first: preferred === 'ALIPAY' }">
              {{ preferred === 'ALIPAY' ? '默认优先' : form.alipay ? '已绑定' : '未绑定' }}
            </span>
          </template>
        </van-cell>
        <van-field v-model="form.alipay" placeholder="例如 13800000000@163.com" maxlength="64" clearable />
      </van-cell-group>

      <section class="actions">
        <van-button block round type="primary" :loading="saving" @click="save">保存绑定</van-button>
        <van-button v-if="saved" block round plain class="later" @click="clearAll">清空绑定</van-button>
      </section>

      <p class="footer-note muted">
        账号信息只用于交易双方线下收款识别，不会展示在公开的商品页；如需修改直接改上面的输入框再保存。
      </p>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { showConfirmDialog, showToast } from 'vant'
import { authApi } from '@/api'

const router = useRouter()

const form = reactive({ wechat: '', alipay: '' })
const loading = ref(false)
const saving = ref(false)
const saved = ref(false)

/** 与后端同口径：都有绑定则微信优先（作者要求）。 */
const preferred = computed(() => {
  if (form.wechat.trim()) return 'WECHAT'
  if (form.alipay.trim()) return 'ALIPAY'
  return ''
})

function fill(data) {
  form.wechat = data?.wechat || ''
  form.alipay = data?.alipay || ''
  saved.value = !!(form.wechat || form.alipay)
}

async function load() {
  loading.value = true
  try {
    fill(await authApi.payAccounts())
  } catch {
    // 请求层已统一提示
  } finally {
    loading.value = false
  }
}

async function save() {
  if (saving.value) return
  if (!form.wechat.trim() && !form.alipay.trim()) {
    showToast('至少绑定一个收款账号')
    return
  }
  saving.value = true
  try {
    const data = await authApi.savePayAccounts({
      wechat: form.wechat.trim(),
      alipay: form.alipay.trim()
    })
    fill(data)
    showToast(preferred.value === 'WECHAT' ? '已保存，默认优先微信' : '已保存')
  } catch {
    // 请求层已统一提示
  } finally {
    saving.value = false
  }
}

async function clearAll() {
  try {
    await showConfirmDialog({
      title: '清空绑定',
      message: '清空后买家将看不到你建议的收款方式，仍可线下当面付款。确定清空？'
    })
  } catch {
    return
  }
  try {
    fill(await authApi.savePayAccounts({ wechat: '', alipay: '' }))
    showToast('已清空绑定')
  } catch {
    // 请求层已统一提示
  }
}

onMounted(load)
</script>

<style scoped>
.pay-accounts-page {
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

.accounts {
  margin-top: 12px;
  overflow: hidden;
}

.alipay-cell {
  border-top: 1px solid var(--tl-line, #eee);
}

.account-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 32px;
  height: 32px;
  margin-right: 10px;
  border-radius: 9px;
  color: #fff;
}

.account-icon.wechat {
  background: #07c160;
}

.account-icon.alipay {
  background: #1677ff;
}

.small {
  font-size: 12px;
}

.state {
  font-size: 12px;
  color: var(--tl-muted, #999);
}

.state.on {
  color: var(--tl-primary, #2f6b4f);
}

.state.first {
  padding: 2px 8px;
  border-radius: 999px;
  background: var(--tl-primary-soft, #eef5f0);
  font-weight: 600;
}

.actions {
  display: grid;
  gap: 10px;
  margin-top: 18px;
  padding: 0 16px;
}

.later {
  color: var(--tl-muted, #888);
}

.footer-note {
  margin: 14px 16px 0;
  font-size: 12px;
  line-height: 1.6;
}
</style>

import { defineStore } from 'pinia'
import { authApi } from '@/api'
import { TOKEN_KEY, USER_KEY } from '@/api/request'
import { useSchoolStore } from '@/store/school'

const ROLES_KEY = 'tl_roles'

const readUser = () => {
  try {
    return JSON.parse(localStorage.getItem(USER_KEY) || 'null')
  } catch {
    return null
  }
}

const readRoles = () => {
  try {
    const list = JSON.parse(localStorage.getItem(ROLES_KEY) || '[]')
    return Array.isArray(list) ? list : []
  } catch {
    return []
  }
}

export const useUserStore = defineStore('user', {
  state: () => ({
    token: localStorage.getItem(TOKEN_KEY) || '',
    user: readUser(),
    roles: readRoles(),
    unread: 0,
    /** 私信未读合计（消息 tab 角标 = 私信未读 + 通知未读） */
    msgUnread: 0,
    /** 进行中订单数（个体端「订单」tab 角标） */
    orderAction: 0,
    /** 进行中订单数（商户端「订单」tab 角标） */
    merchantOrderAction: 0
  }),
  getters: {
    isLogin: (s) => Boolean(s.token),
    userId: (s) => s.user?.id || null,
    nickname: (s) => s.user?.nickname || s.user?.realName || '同学',
    creditScore: (s) => s.user?.creditScore ?? 100,
    verified: (s) => s.user?.verifyState === 'VERIFIED',
    /** 商户账号以店铺身份经营，不参与学生认证：实名通过即可交易 */
    isMerchant: (s) => {
      const list = s.roles && s.roles.length ? s.roles : s.user?.role ? [s.user.role] : []
      return list.includes('MERCHANT')
    },
    canTrade: (s) => {
      const list = s.roles && s.roles.length ? s.roles : s.user?.role ? [s.user.role] : []
      const merchant = list.includes('MERCHANT')
      return Boolean(s.user?.idVerified && (merchant || s.user?.studentVerified))
    },
    /** 主身份 + 附加身份，例如 ['MERCHANT', 'OPERATOR'] */
    allRoles: (s) => (s.roles && s.roles.length ? s.roles : s.user?.role ? [s.user.role] : []),
    hasRole: (s) => (role) => {
      const list = s.roles && s.roles.length ? s.roles : s.user?.role ? [s.user.role] : []
      return list.includes(role)
    }
  },
  actions: {
    async login(account, password, loginType = 'STUDENT') {
      const data = await authApi.login({ account, password, loginType })
      this.setSession(data)
      return this.user
    },
    async sendSmsCode(phone, purpose = 'LOGIN') {
      return authApi.smsCode({ phone, purpose })
    },
    async smsLogin(phone, code, loginType = 'STUDENT') {
      const data = await authApi.smsLogin({ phone, code, loginType })
      this.setSession(data)
      return this.user
    },
    setSession(data) {
      if (!data) return
      this.setToken(data.token)
      this.user = data.user || null
      this.roles = Array.isArray(data.roles) && data.roles.length ? data.roles : data.user?.role ? [data.user.role] : []
      if (this.user) localStorage.setItem(USER_KEY, JSON.stringify(this.user))
      localStorage.setItem(ROLES_KEY, JSON.stringify(this.roles))
      useSchoolStore().adoptUserSchool(this.user)
    },
    setUser(user) {
      this.user = user || null
      if (user) localStorage.setItem(USER_KEY, JSON.stringify(user))
      else localStorage.removeItem(USER_KEY)
    },
    setToken(token) {
      this.token = token || ''
      if (token) localStorage.setItem(TOKEN_KEY, token)
      else localStorage.removeItem(TOKEN_KEY)
    },
    async fetchMe() {
      if (!this.token) return null
      const me = await authApi.me()
      this.user = me
      localStorage.setItem(USER_KEY, JSON.stringify(me))
      useSchoolStore().adoptUserSchool(me)
      try {
        const roles = await authApi.roles()
        this.roles = Array.isArray(roles) && roles.length ? roles : me?.role ? [me.role] : []
        localStorage.setItem(ROLES_KEY, JSON.stringify(this.roles))
      } catch {
        /* 旧 token 没有 roles 时不打断页面 */
      }
      return me
    },
    async updateProfile(payload) {
      const user = await authApi.updateProfile(payload)
      this.user = user
      localStorage.setItem(USER_KEY, JSON.stringify(user))
      useSchoolStore().adoptUserSchool(user)
      return user
    },
    async verifyStudent(payload) {
      const user = await authApi.verifyStudent(payload)
      this.user = user
      localStorage.setItem(USER_KEY, JSON.stringify(user))
      useSchoolStore().adoptUserSchool(user)
      return user
    },
    async refreshUnread() {
      if (!this.token) return
      try {
        const res = await (await import('@/api')).noticeApi.unreadCount()
        this.unread = typeof res === 'number' ? res : res?.count || 0
      } catch {
        /* 静默失败，不打断页面 */
      }
    },
    /**
     * 底部两个角标一起刷新：消息（私信未读 + 通知未读）、订单（进行中订单数）。
     * 任一项失败都不影响其它项，角标宁可不显示也不该打断页面。
     */
    async refreshBadges() {
      if (!this.token) {
        this.msgUnread = 0
        this.orderAction = 0
        this.merchantOrderAction = 0
        return
      }
      const api = await import('@/api')
      const num = (v) => Number(v) || 0
      const tasks = [
        api.conversationApi
          .unreadCount()
          .then((r) => {
            this.msgUnread = num(typeof r === 'number' ? r : r?.count)
          })
          .catch(() => {}),
        api.orderApi
          .actionCount()
          .then((r) => {
            this.orderAction = num(r?.total)
          })
          .catch(() => {})
      ]
      if (this.hasRole('MERCHANT')) {
        tasks.push(
          api.merchantApi
            .orderActionCount()
            .then((r) => {
              this.merchantOrderAction = num(r?.total)
            })
            .catch(() => {})
        )
      }
      await Promise.allSettled(tasks)
    },
    logout() {
      this.token = ''
      this.user = null
      this.roles = []
      this.unread = 0
      this.msgUnread = 0
      this.orderAction = 0
      this.merchantOrderAction = 0
      localStorage.removeItem(TOKEN_KEY)
      localStorage.removeItem(USER_KEY)
      localStorage.removeItem(ROLES_KEY)
    }
  }
})

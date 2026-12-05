import { defineStore } from 'pinia'
import { login as loginApi, getMe } from '@/api/modules'

const TOKEN_KEY = 'ts_admin_token'
const USER_KEY = 'ts_admin_user'
const ROLES_KEY = 'ts_admin_roles'

function readUser() {
  try {
    return JSON.parse(localStorage.getItem(USER_KEY) || 'null')
  } catch (e) {
    return null
  }
}

function readRoles() {
  try {
    const list = JSON.parse(localStorage.getItem(ROLES_KEY) || '[]')
    return Array.isArray(list) ? list : []
  } catch (e) {
    return []
  }
}

export const useUserStore = defineStore('user', {
  state: () => ({
    token: localStorage.getItem(TOKEN_KEY) || '',
    user: readUser(),
    roles: readRoles()
  }),
  getters: {
    isLogin: (state) => !!state.token,
    nickname: (state) => (state.user && state.user.nickname) || '管理员',
    isAdmin: (state) => (state.user && state.user.role === 'ADMIN') || state.roles.includes('ADMIN'),
    /** 教务端：ACADEMIC 只看教务菜单；管理员两端都能进 */
    isAcademic: (state) => state.roles.includes('ACADEMIC'),
    roleLabel: (state) => {
      const map = {
        ADMIN: '超级管理员',
        OPERATOR: '运营',
        STUDENT: '学生',
        LEADER: '团长',
        CLERK: '店员',
        ACADEMIC: '教务员',
        MERCHANT: '商户'
      }
      const role = state.user && state.user.role
      return map[role] || '管理员'
    }
  },
  actions: {
    async login(form) {
      const data = await loginApi({ account: form.account, password: form.password })
      this.setSession(data)
      return data
    },
    setSession(data) {
      this.token = data.token
      this.user = data.user
      this.roles = Array.isArray(data.roles) ? data.roles : []
      localStorage.setItem(TOKEN_KEY, this.token)
      localStorage.setItem(USER_KEY, JSON.stringify(this.user))
      localStorage.setItem(ROLES_KEY, JSON.stringify(this.roles))
    },
    async fetchMe() {
      const user = await getMe()
      this.user = user
      localStorage.setItem(USER_KEY, JSON.stringify(user))
      return user
    },
    logout() {
      this.token = ''
      this.user = null
      this.roles = []
      localStorage.removeItem(TOKEN_KEY)
      localStorage.removeItem(USER_KEY)
      localStorage.removeItem(ROLES_KEY)
    }
  }
})

import { defineStore } from 'pinia'
import { ref } from 'vue'
import { schoolApi } from '@/api'

/**
 * 当前浏览的学校 + 定位（P1 多校）。
 * 选择结果落 localStorage，列表请求由 request.js 自动带上 schoolId；
 * 学校切换后各页面重新拉数据即可，不需要全局刷新。
 */
const ID_KEY = 'tl_school_id'
const NAME_KEY = 'tl_school_name'
const LOC_KEY = 'tl_school_loc'
// 用户在本设备手动切过学校：后续登录不再用账号学校覆盖
const MANUAL_KEY = 'tl_school_manual'

// 默认定位：深圳市宝安区（演示环境没有真实用户坐标时的兜底）
const DEFAULT_LOC = { lat: 22.555, lng: 113.883, label: '深圳·宝安' }

function readLoc() {
  try {
    const raw = JSON.parse(localStorage.getItem(LOC_KEY) || 'null')
    if (raw && Number(raw.lat) && Number(raw.lng)) return raw
  } catch {
    // 坏数据直接回默认
  }
  return { ...DEFAULT_LOC }
}

export const useSchoolStore = defineStore('school', () => {
  const id = ref(Number(localStorage.getItem(ID_KEY)) || 0)
  const name = ref(localStorage.getItem(NAME_KEY) || '')
  const list = ref([])
  const locating = ref(false)
  const loc = ref(readLoc())

  function persist() {
    if (id.value) localStorage.setItem(ID_KEY, String(id.value))
    else localStorage.removeItem(ID_KEY)
    localStorage.setItem(NAME_KEY, name.value || '')
    localStorage.setItem(LOC_KEY, JSON.stringify(loc.value))
  }

  /**
   * 切换浏览学校。
   * @param {boolean} manual 用户手动切换（首页/资料页选择器）时传 true，记下来，
   *   以后登录不再用账号学校覆盖本设备的选择。
   */
  function select(school, manual = false) {
    if (!school) return
    id.value = Number(school.id) || 0
    name.value = school.name || ''
    if (manual) localStorage.setItem(MANUAL_KEY, '1')
    persist()
  }

  /**
   * 登录后把「当前浏览学校」对齐到账号资料里的学校。
   * 换设备/换浏览器时定位得到的默认学校不同，会导致同一账号在 PC 与手机上看到
   * 不同的推荐和找书结果——账号学校才是跨设备一致的锚点。
   * 本设备手动切换过学校（MANUAL_KEY）则不覆盖，尊重用户当次选择。
   */
  function adoptUserSchool(user) {
    const sid = Number(user?.schoolId) || 0
    if (!sid) return
    if (localStorage.getItem(MANUAL_KEY) === '1') return
    if (sid === id.value && name.value) return
    const hit = list.value.find((s) => s.id === sid)
    id.value = sid
    name.value = hit ? hit.name : ''
    persist()
  }

  async function load() {
    try {
      const res = await schoolApi.list({ lat: loc.value.lat, lng: loc.value.lng })
      list.value = Array.isArray(res) ? res : []
      // 之前选过但名字丢了（换设备 / 清缓存），按 id 补回来
      if (id.value && !name.value) {
        const hit = list.value.find((s) => s.id === id.value)
        if (hit) {
          name.value = hit.name
          persist()
        }
      }
      if (!id.value && list.value.length) select(list.value[0])
      if (id.value && !list.value.some((s) => s.id === id.value) && list.value.length) {
        select(list.value[0])
      }
    } catch {
      // 请求层已提示，保持旧状态
    }
  }

  /** 用浏览器定位重算距离；失败返回 false，由调用方提示 */
  function locate() {
    return new Promise((resolve) => {
      if (!navigator.geolocation) {
        resolve(false)
        return
      }
      locating.value = true
      navigator.geolocation.getCurrentPosition(
        (pos) => {
          loc.value = {
            lat: Number(pos.coords.latitude.toFixed(6)),
            lng: Number(pos.coords.longitude.toFixed(6)),
            label: '当前位置'
          }
          persist()
          load().finally(() => {
            locating.value = false
            resolve(true)
          })
        },
        () => {
          locating.value = false
          resolve(false)
        },
        { timeout: 8000, maximumAge: 60000 }
      )
    })
  }

  /** 关闭定位：回到默认坐标，距离按默认位置算 */
  function closeLocation() {
    loc.value = { ...DEFAULT_LOC, label: '未定位' }
    persist()
    return load()
  }

  return { id, name, list, locating, loc, load, select, adoptUserSchool, locate, closeLocation }
})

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

  function select(school) {
    if (!school) return
    id.value = Number(school.id) || 0
    name.value = school.name || ''
    persist()
  }

  async function load() {
    try {
      const res = await schoolApi.list({ lat: loc.value.lat, lng: loc.value.lng })
      list.value = Array.isArray(res) ? res : []
      // 之前选过但名字丢了（换设备 / 清缓存），按 id 补回来
      if (id.value && !name.value) {
        const hit = list.value.find((s) => s.id === id.value)
        if (hit) name.value = hit.name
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

  return { id, name, list, locating, loc, load, select, locate, closeLocation }
})

/**
 * 手机端把 Element Plus 表格转成「每行一张卡片」：
 * 从表头读取列名，写到每个单元格的 data-mobile-label，配合 index.css 的
 * .el-table[data-mobile-cards] 样式，把宽表变成「标签 + 值」纵向排列，
 * 避免固定操作列遮挡中间列、右侧大量列看不到。
 * 桌面端由媒体查询控制，不受影响。
 */

const LABEL_ATTR = 'data-mobile-label'

function tableParts(table) {
  const headers = table.querySelectorAll('.el-table__header-wrapper thead th')
  const rows = table.querySelectorAll('.el-table__body-wrapper tbody > tr.el-table__row')
  return { headers, rows }
}

export function applyMobileLabels(table) {
  if (!table) return
  // 用 data 属性而不是 class：Vue 更新根节点 class 时会把外部加的 class 覆盖掉
  if (!table.hasAttribute('data-mobile-cards')) {
    table.setAttribute('data-mobile-cards', '')
  }
  const { headers, rows } = tableParts(table)
  if (!headers.length) return
  const labels = Array.from(headers, (th) => {
    const cell = th.querySelector('.cell') || th
    return (cell.textContent || '').replace(/\s+/g, ' ').trim()
  })
  rows.forEach((row) => {
    Array.from(row.children).forEach((td, index) => {
      if (!td.classList.contains('el-table__cell')) return
      const label = labels[index] || ''
      if (td.getAttribute(LABEL_ATTR) !== label) {
        td.setAttribute(LABEL_ATTR, label)
      }
    })
  })
}

function syncAll() {
  document.querySelectorAll('.el-table').forEach((table) => applyMobileLabels(table))
}

export function installMobileTableCards() {
  if (typeof document === 'undefined' || typeof MutationObserver === 'undefined') return
  let timer = null
  const schedule = () => {
    if (timer) return
    timer = window.setTimeout(() => {
      timer = null
      syncAll()
    }, 60)
  }
  syncAll()
  const observer = new MutationObserver(schedule)
  observer.observe(document.body, { childList: true, subtree: true, characterData: true })
  window.addEventListener('resize', schedule)
}

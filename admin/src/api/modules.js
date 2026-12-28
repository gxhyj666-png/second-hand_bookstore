import request from './request'

// ---------- 认证 ----------
export function login(data) {
  return request.post('/v1/auth/login', data)
}

export function getMe() {
  return request.get('/v1/auth/me')
}

// ---------- 看板 ----------
export function getDashboard() {
  return request.get('/v1/admin/dashboard')
}

// ---------- 教材库 ----------
export function getTextbooks(params) {
  return request.get('/v1/admin/textbooks', { params })
}

export function createTextbook(data) {
  return request.post('/v1/admin/textbooks', data)
}

export function getTextbookCourses(id) {
  return request.get(`/v1/admin/textbooks/${id}/courses`)
}

// ---------- 商品审核 ----------
export function getListings(params) {
  return request.get('/v1/admin/listings', { params })
}

export function approveListing(id) {
  return request.post(`/v1/admin/listings/${id}/approve`)
}

export function rejectListing(id, reason) {
  return request.post(`/v1/admin/listings/${id}/reject`, { reason })
}

// ---------- 订单 ----------
export function getOrders(params) {
  return request.get('/v1/admin/orders', { params })
}

export function getOrderDetail(orderNo) {
  return request.get(`/v1/admin/orders/${orderNo}`)
}

export function getOrderRefunds(orderNo) {
  return request.get(`/v1/orders/${orderNo}/refunds`)
}

// ---------- 退款仲裁 ----------
export function judgeRefund(refundId, data) {
  return request.post(`/v1/orders/refunds/${refundId}/judge`, data)
}

// ---------- 商户审核 ----------
export function getMerchants(params) {
  return request.get('/v1/admin/merchants', { params })
}

export function reviewMerchant(id, data) {
  return request.post(`/v1/admin/merchants/${id}/review`, data)
}

// ---------- 用户 ----------
export function getUsers(params) {
  return request.get('/v1/admin/users', { params })
}

export function freezeUser(id, frozen) {
  return request.post(`/v1/admin/users/${id}/${frozen ? 'freeze' : 'unfreeze'}`)
}

// ---------- 工单 ----------
export function getTickets(params) {
  return request.get('/v1/admin/tickets', { params })
}

export function resolveTicket(id, data) {
  return request.post(`/v1/admin/tickets/${id}/resolve`, data)
}

// ---------- 接龙 ----------
export function getGroupBuys(params) {
  return request.get('/v1/admin/group-buys', { params })
}

// ---------- 进阶码 / 运营端 ----------
export function getUpgradeCodes(params) {
  return request.get('/v1/admin/upgrade-codes', { params })
}

export function generateUpgradeCodes(data) {
  return request.post('/v1/admin/upgrade-codes', data) // { targetRole, count, expireDays }
}

export function revokeUpgradeCode(id) {
  return request.post(`/v1/admin/upgrade-codes/${id}/revoke`)
}

export function getOperators(params) {
  return request.get('/v1/admin/operators', { params })
}

/** 结算某个运营名下的待结算提成（只改流水状态，打款线下完成） */
export function settleOperator(id) {
  return request.post(`/v1/admin/operators/${id}/settle`)
}

// ---------- 教务端（P1 多校） ----------
export function academicOverview(params) {
  return request.get('/v1/academic/overview', { params })
}

export function academicVerifies(params) {
  return request.get('/v1/academic/verifies', { params })
}

export function reviewAcademicVerify(userId, data) {
  return request.post(`/v1/academic/verifies/${userId}/review`, data) // { approved, reason }
}

export function academicColleges(params) {
  return request.get('/v1/academic/colleges', { params })
}

export function addAcademicCollege(data, params) {
  return request.post('/v1/academic/colleges', data, { params }) // { name, code }
}

export function renameAcademicCollege(id, data) {
  return request.put(`/v1/academic/colleges/${id}`, data) // { name, code }
}

export function deleteAcademicCollege(id) {
  return request.delete(`/v1/academic/colleges/${id}`)
}

export function addAcademicMajor(collegeId, data) {
  return request.post(`/v1/academic/colleges/${collegeId}/majors`, data) // { name, code }
}

export function updateAcademicMajor(id, data) {
  return request.put(`/v1/academic/majors/${id}`, data) // { name, code }
}

export function deleteAcademicMajor(id) {
  return request.delete(`/v1/academic/majors/${id}`)
}

export function academicTextbooks(params) {
  return request.get('/v1/academic/textbooks', { params })
}

export function importAcademicTextbooks(data, params) {
  return request.post('/v1/academic/textbooks/import', data, { params }) // { csv }
}

// ===== v1.5 教务端：身份上下文 / 教材—课程绑定 / 教务申请审批 =====
export function academicContext(params) {
  return request.get('/v1/academic/context', { params }) // { schoolId, schoolName, level, collegeId, collegeName, colleges }
}

export function academicBindings(params) {
  return request.get('/v1/academic/bindings', { params }) // { collegeId, gradeId, keyword, page, size }
}

export function addAcademicBinding(data, params) {
  return request.post('/v1/academic/bindings', data, { params })
}

export function updateAcademicBinding(id, data, params) {
  return request.put(`/v1/academic/bindings/${id}`, data, { params })
}

export function deleteAcademicBinding(id, params) {
  return request.delete(`/v1/academic/bindings/${id}`, { params })
}

export function academicBindingTemplate() {
  return request.get('/v1/academic/bindings/import-template')
}

export function importAcademicBindings(data, params) {
  return request.post('/v1/academic/bindings/import', data, { params }) // { fileName, contentBase64 }
}

export function academicCourseOptions(params) {
  return request.get('/v1/academic/courses', { params })
}

/** v1.16 逐级定位：按学院 / 专业 / 年级筛选课程分页（每门课带绑定数、在售数量） */
export function academicCoursePage(params) {
  return request.get('/v1/academic/courses/page', { params })
}

/** 单门课程详情：课程信息 + 适用年级 + 绑定教材 + 在售商品 */
export function academicCourseDetail(id, params) {
  return request.get(`/v1/academic/courses/${id}`, { params })
}

export function academicTextbookOptions(params) {
  return request.get('/v1/academic/textbook-options', { params })
}

export function adminAcademicApplies(params) {
  return request.get('/v1/admin/academic-applies', { params }) // { status, keyword, page, size }
}

export function reviewAdminAcademicApply(id, data) {
  return request.post(`/v1/admin/academic-applies/${id}/review`, data) // { approved, remark }
}

/** 通用文件上传（富文本插图等）：返回 { url, ... } */
export function uploadFile(file, kind = 'image') {
  const form = new FormData()
  form.append('file', file)
  return request.post(`/v1/files/upload?kind=${encodeURIComponent(kind)}`, form, {
    headers: { 'Content-Type': 'multipart/form-data' }
  })
}

export function academicOrders(params) {
  return request.get('/v1/academic/orders', { params })
}
// ===== P2 增长与变现 =====
export function adminWithdrawals(params) {
  return request.get('/v1/admin/withdrawals', { params })
}

export function adminWithdrawStats() {
  return request.get('/v1/admin/withdrawals/stats')
}

export function payWithdrawal(id) {
  return request.post(`/v1/admin/withdrawals/${id}/pay`)
}

export function rejectWithdrawal(id, data) {
  return request.post(`/v1/admin/withdrawals/${id}/reject`, data) // { reason }
}

export function adminMemberships() {
  return request.get('/v1/admin/memberships')
}

export function adminDistributions(params) {
  return request.get('/v1/admin/distributions', { params })
}

export function adminPromoNotes(params) {
  return request.get('/v1/admin/promo-notes', { params })
}

export function reviewPromoNote(id, data) {
  return request.post(`/v1/admin/promo-notes/${id}/review`, data) // { approved, reason }
}

export function adminAudits(params) {
  return request.get('/v1/admin/audits', { params })
}

export function reviewAudit(id, data) {
  return request.post(`/v1/admin/audits/${id}/review`, data) // { approved, reason }
}

export function adminBans(params) {
  return request.get('/v1/admin/bans', { params })
}

export function banUser(id, data) {
  return request.post(`/v1/admin/users/${id}/ban`, data) // { days, reason }
}

export function unbanUser(id) {
  return request.post(`/v1/admin/users/${id}/unban`)
}

export function adminLogs(params) {
  return request.get('/v1/admin/logs', { params })
}

// ===== v1.4 教务端：学校信息 / 年级 / 财务 =====
export function academicSchool(params) {
  return request.get('/v1/academic/school', { params })
}

export function updateAcademicSchool(data, params) {
  return request.put('/v1/academic/school', data, { params }) // { intro, president, studentNum, address, tags }
}

export function academicGrades(params) {
  return request.get('/v1/academic/grades', { params })
}

export function addAcademicGrade(data) {
  return request.post('/v1/academic/grades', data) // { name, sort }
}

export function updateAcademicGrade(id, data) {
  return request.put(`/v1/academic/grades/${id}`, data) // { name, sort, status }
}

export function deleteAcademicGrade(id) {
  return request.delete(`/v1/academic/grades/${id}`)
}

export function academicFinance(params) {
  return request.get('/v1/academic/finance', { params }) // { months }
}

// ===== v1.4 平台端：基础数据（图书类别 / 学校 / 年级） =====
export function adminCategories() {
  return request.get('/v1/admin/categories')
}

export function saveAdminCategory(data) {
  return request.post('/v1/admin/categories', data) // { id?, name, sort, status }
}

export function deleteAdminCategory(id) {
  return request.delete(`/v1/admin/categories/${id}`)
}

export function adminSchools() {
  return request.get('/v1/admin/schools')
}

export function saveAdminSchool(data) {
  return request.post('/v1/admin/schools', data)
}

export function deleteAdminSchool(id) {
  return request.delete(`/v1/admin/schools/${id}`)
}

export function adminGrades(params) {
  return request.get('/v1/admin/grades', { params })
}

export function saveAdminGrade(data) {
  return request.post('/v1/admin/grades', data) // { id?, schoolId, name, sort, status }
}

export function deleteAdminGrade(id) {
  return request.delete(`/v1/admin/grades/${id}`)
}

// ===== v1.4 平台端：风控管理 =====
export function riskOverview() {
  return request.get('/v1/admin/risk/overview')
}

export function riskUsers(params) {
  return request.get('/v1/admin/risk/users', { params }) // { keyword, onlyFlagged, page, size }
}

export function flagRiskUser(id, data) {
  return request.post(`/v1/admin/risk/users/${id}/flag`, data) // { flagged, reason, hideListings }
}

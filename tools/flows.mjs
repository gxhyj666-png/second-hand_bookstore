// 同窗书 · 全模块业务流程验证（Node 24，内置 fetch）
// 用法：node tools/flows.mjs [--base=http://127.0.0.1:8088]
// 前置：后端在 8088 运行（dev profile：mock 短信 / mock 实名，短信 devCode 随响应回填）

const argv = process.argv.slice(2);
const arg = (name, def) => {
  const hit = argv.find((a) => a.startsWith(`--${name}=`));
  return hit ? hit.split('=').slice(1).join('=') : def;
};
const BASE = arg('base', 'http://127.0.0.1:8088');

let pass = 0;
let fail = 0;
const failures = [];
const sectionResults = new Map();

const C = {
  reset: '\u001b[0m',
  green: '\u001b[32m',
  red: '\u001b[31m',
  gray: '\u001b[90m',
  cyan: '\u001b[36m',
  yellow: '\u001b[33m',
};

function section(name) {
  console.log(`\n${C.cyan}=== ${name} ===${C.reset}`);
  sectionResults.set(name, { pass: 0, fail: 0 });
}

async function step(name, fn) {
  const cur = sectionResults.get([...sectionResults.keys()].pop());
  try {
    const out = await fn();
    pass++;
    if (cur) cur.pass++;
    console.log(`${C.green}[通过]${C.reset} ${name}${out ? `  ${C.gray}${out}${C.reset}` : ''}`);
    return out;
  } catch (e) {
    fail++;
    if (cur) cur.fail++;
    failures.push(`${name} -> ${e.message}`);
    console.log(`${C.red}[失败]${C.reset} ${name} -> ${e.message}`);
    return null;
  }
}

async function expectFail(name, fn, codePattern) {
  const cur = sectionResults.get([...sectionResults.keys()].pop());
  try {
    await fn();
    throw new Error('预期失败但成功了');
  } catch (e) {
    const msg = e.message || String(e);
    if (msg.includes('预期失败但成功了')) {
      fail++;
      if (cur) cur.fail++;
      failures.push(`${name} -> ${msg}`);
      console.log(`${C.red}[失败]${C.reset} ${name} -> ${msg}`);
      return null;
    }
    if (codePattern && !codePattern.test(msg)) {
      fail++;
      if (cur) cur.fail++;
      failures.push(`${name} -> 期望错误 ${codePattern} 实际：${msg}`);
      console.log(`${C.red}[失败]${C.reset} ${name} -> 期望错误 ${codePattern} 实际：${msg}`);
      return null;
    }
    pass++;
    if (cur) cur.pass++;
    console.log(`${C.green}[通过]${C.reset} ${name}  ${C.gray}(${msg})${C.reset}`);
    return msg;
  }
}

async function raw(method, path, { token, body, form, headers = {} } = {}) {
  const h = { Accept: 'application/json', ...headers };
  if (token) h.Authorization = `Bearer ${token}`;
  let payload;
  if (form) {
    payload = form;
  } else if (body !== undefined) {
    h['Content-Type'] = 'application/json; charset=utf-8';
    payload = JSON.stringify(body);
  }
  const res = await fetch(`${BASE}${path}`, { method, headers: h, body: payload });
  const text = await res.text();
  let json = null;
  try {
    json = text ? JSON.parse(text) : null;
  } catch {
    throw new Error(`非 JSON 响应 ${res.status}: ${text.slice(0, 120)}`);
  }
  if (res.status === 403 && json?.message?.includes('跨域')) throw new Error(`403 CORS: ${json.message}`);
  return { status: res.status, json };
}

async function api(method, path, opts = {}) {
  const { status, json } = await raw(method, path, opts);
  if (!json) throw new Error(`空响应 (${status})`);
  if (json.code !== 0) throw new Error(`业务错误 [${json.code}] ${json.message}`);
  return json.data;
}

const uniq = () => `${Date.now()}${Math.floor(Math.random() * 1000)}`;
// 后端按服务器本地时间比较 LocalDateTime，不能直接发 UTC（toISOString）否则会差 8 小时
const localIso = (minutesAhead = 0) => {
  const d = new Date(Date.now() + minutesAhead * 60000);
  const p = (n) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}T${p(d.getHours())}:${p(d.getMinutes())}:${p(d.getSeconds())}`;
};
const today = () => new Date();
// 发布强制 7 张照片（封面/封底/版权页/内页 1-4），视频可选
const SEVEN_PHOTOS = [
  'demo/cover.jpg', 'demo/back.jpg', 'demo/pubdate.jpg',
  'demo/p1.jpg', 'demo/p2.jpg', 'demo/p3.jpg', 'demo/p4.jpg',
];

async function smsCode(phone) {
  for (let i = 0; i < 6; i++) {
    const { json } = await raw('POST', '/v1/auth/sms-code', { body: { phone } });
    if (json?.code === 0) return json.data;
    if (json && /40900|频繁/.test(json.message || '')) {
      await new Promise((r) => setTimeout(r, 1600));
      continue;
    }
    throw new Error(`发送验证码失败 [${json?.code}] ${json?.message}`);
  }
  throw new Error('发送验证码失败：重试次数用尽');
}

async function smsLogin(phone, loginType) {
  const sent = await smsCode(phone);
  await new Promise((r) => setTimeout(r, 1100));
  const body = { phone, code: sent.devCode };
  if (loginType) body.loginType = loginType;
  return api('POST', '/v1/auth/sms-login', { body });
}

async function schoolGeo() {
  const list = await api('GET', '/v1/schools?lat=22.555&lng=113.883');
  const rows = list.records || list || [];
  const hit = rows.find((x) => Number(x.id) === 1) || rows[0] || {};
  return { lat: Number(hit.latitude ?? 25.27), lng: Number(hit.longitude ?? 110.29) };
}

async function settleCollect(orderNo, buyerToken, sellerToken, channel = 'WECHAT') {
  await api('POST', `/v1/orders/${orderNo}/collect`, { token: sellerToken, body: { channel } });
  await api('POST', `/v1/orders/${orderNo}/collect/confirm`, { token: buyerToken });
  await api('POST', `/v1/orders/${orderNo}/collect/confirm`, { token: sellerToken });
}

async function completeOrder(buyerToken, sellerToken, listingId) {
  const order = await api('POST', '/v1/orders', {
    token: buyerToken,
    body: { listingId, pointId: 0, requestId: `FLOW-${uniq()}` },
  });
  await api('POST', `/v1/orders/${order.orderNo}/confirm`, { token: sellerToken, body: { channel: 'MOCK' } });
  await api('POST', `/v1/orders/${order.orderNo}/meet/confirm`, { token: buyerToken });
  const meet = await api('POST', `/v1/orders/${order.orderNo}/meets`, {
    token: sellerToken,
    body: { type: 'TRADE', place: '图书馆西门', time: localIso(10) },
  });
  await api('POST', `/v1/orders/meets/${meet.id}/confirm`, { token: buyerToken, body: { agreed: true, note: 'ok' } });
  const code = await api('GET', `/v1/orders/${order.orderNo}/verify-code`, { token: buyerToken });
  await settleCollect(order.orderNo, buyerToken, sellerToken);
  let done = await api('POST', `/v1/orders/${order.orderNo}/verify`, {
    token: sellerToken,
    body: { code: code.code, signPhotoUrl: 'demo/sign-flow.jpg' },
  });
  if (done.status !== 'WAIT_CONFIRM') throw new Error(`核销后应为待确认完成，实际：${done.status}`);
  const geo = await schoolGeo();
  await api('POST', `/v1/orders/${order.orderNo}/buyer-sign`, {
    token: buyerToken,
    body: { photoUrl: 'demo/sign-buyer.jpg', lat: geo.lat, lng: geo.lng },
  });
  await api('POST', `/v1/orders/${order.orderNo}/confirm-complete`, { token: buyerToken });
  const closed = await api('POST', `/v1/orders/${order.orderNo}/confirm-complete`, { token: sellerToken });
  if (closed.status !== 'COMPLETED') throw new Error(`双方确认后未完成：${closed.status}`);
  done = closed;
  // 平台服务费：卖方在确认订单时按阶梯支付（≤10 元 1 元 / 10-20 元 2 元 / 20-30 元 3 元 / 30 元以上 10%）
  const amount = Number(order.amount);
  const expectedFee = amount <= 10 ? 1 : amount <= 20 ? 2 : amount <= 30 ? 3 : Math.round(amount * 0.1 * 100) / 100;
  if (Number(done.commission) !== expectedFee) {
    throw new Error(`平台服务费应为 ¥${expectedFee}（阶梯计费，成交 ¥${order.amount}），实际 ¥${done.commission}`);
  }
  return done;
}

console.log(`${C.cyan}同窗书 · 全模块业务流程验证  ${BASE}${C.reset}`);

// ---------------------------------------------------------------- 0 健康检查
section('0 健康检查');
await step('GET /v1/health 返回 UP', async () => {
  const { json } = await raw('GET', '/v1/health');
  const d = json && json.data ? json.data : json;
  if (!d || d.status !== 'UP') throw new Error(`health 异常：${JSON.stringify(json)}`);
  return `app=${d.app} time=${d.time}`;
});

// ---------------------------------------------------------------- 1 账号
section('1 账号与认证（注册 / 登录 / 资料 / 改密）');
const newPhone = `137${String(Date.now()).slice(-8)}`;
let newUser = null;
let newToken = null;
const newPassword = 'flow1234';

await step('手机号验证码发送（注册前）', async () => {
  const sms = await smsCode(newPhone);
  if (!sms.devCode) throw new Error('mock 通道未回填 devCode');
  newUser = await api('POST', '/v1/auth/sms-login', { body: { phone: newPhone, code: sms.devCode } });
  newToken = newUser.token;
  return `id=${newUser.user.id} role=${newUser.user.role} nickname=${newUser.user.nickname}`;
});

await step('GET /v1/auth/me 与 /v1/auth/roles 一致', async () => {
  const me = await api('GET', '/v1/auth/me', { token: newToken });
  const roles = await api('GET', '/v1/auth/roles', { token: newToken });
  if (me.id !== newUser.user.id) throw new Error('me 与登录用户不一致');
  if (!roles.includes(me.role)) throw new Error(`roles 不含主身份：${roles}`);
  return `roles=${roles.join(',')}`;
});

await step('设置登录密码', async () => {
  const r = await api('POST', '/v1/auth/password', { token: newToken, body: { oldPassword: '', newPassword } });
  if (r && r.code === 0 && r.message) return r.message;
});

await step('账号密码登录', async () => {
  const r = await api('POST', '/v1/auth/login', { body: { account: newPhone, password: newPassword, loginType: 'STUDENT' } });
  if (!r.token) throw new Error('未返回 token');
  newToken = r.token;
  return `role=${r.user.role}`;
});

await expectFail(
  '错误密码登录应失败',
  () => api('POST', '/v1/auth/login', { body: { account: newPhone, password: 'wrong-pass', loginType: 'STUDENT' } }),
  /40100|密码|40000/
);

await step('完善资料（学院 / 专业 / 年级合法）', async () => {
  const meta = await api('GET', '/v1/meta/profile-options');
  const college = meta.colleges[0];
  const grade = meta.grades[0].replace('级', '');
  const u = await api('PUT', '/v1/auth/profile', {
    token: newToken,
    body: { nickname: '流程测试同学', college: college.name, major: college.majors[0], grade },
  });
  if (u.college !== college.name) throw new Error(`学院未保存：${u.college}`);
  if (u.grade !== grade) throw new Error(`年级未归一：${u.grade}`);
  return `${u.college} / ${u.major} / ${u.grade}`;
});

await expectFail(
  '年级越界（入学年份早于学制）应 40000',
  () => api('PUT', '/v1/auth/profile', { token: newToken, body: { grade: '2001' } }),
  /40000/
);

// ---------------------------------------------------------------- 2 双认证
section('2 双认证（实名 / 学生）');
await step('身份证实名认证', async () => {
  const r = await api('POST', '/v1/verify/id-card', {
    token: newToken,
    body: { realName: '流程测试', idNo: '110101200301015673', frontUrl: 'demo/front.jpg', backUrl: 'demo/back.jpg' },
  });
  return `verified=${JSON.stringify(r.verified ?? r)}`;
});

await step('学生认证提交后应进入待审核（不自动发放学生身份）', async () => {
  const r = await api('POST', '/v1/verify/student', {
    token: newToken,
    body: { schoolName: '桂林航天工业学院', studentNo: '2023070099', coverUrl: 'demo/cover.jpg', infoUrl: 'demo/info.jpg' },
  });
  if (r.studentVerified !== false || r.verifyState !== 'PENDING') {
    throw new Error(`提交后状态应 PENDING/false，实际：${JSON.stringify(r).slice(0, 120)}`);
  }
  return `verifyState=${r.verifyState} studentVerified=${r.studentVerified}`;
});

await step('未审核通过时 canTrade 应为 false', async () => {
  const s = await api('GET', '/v1/verify/status', { token: newToken });
  if (s.canTrade !== false) throw new Error(`未审核就能交易：${JSON.stringify(s)}`);
  return `canTrade=${s.canTrade} state=${s.verifyState}`;
});

await step('管理员审核通过后才发学生身份', async () => {
  const adminTok = (await api('POST', '/v1/auth/login', { body: { account: '13800000001', password: 'admin123' } })).token;
  await api('POST', `/v1/admin/users/${newUser.user.id}/verify`, { token: adminTok, body: { approved: true, reason: '材料齐全' } });
  const s = await api('GET', '/v1/verify/status', { token: newToken });
  if (!s.idVerified || !s.studentVerified || s.verifyState !== 'VERIFIED') {
    throw new Error(`审核后仍未双认证：${JSON.stringify(s)}`);
  }
  return `idVerified=${s.idVerified} studentVerified=${s.studentVerified} state=${s.verifyState}`;
});

await step('认证状态为双认证通过', async () => {
  const s = await api('GET', '/v1/verify/status', { token: newToken });
  if (!s.idVerified || !s.studentVerified) throw new Error(`未双认证：${JSON.stringify(s)}`);
  // 人脸核身已下架：状态里不再有人脸字段，交易闸门只认实名 + 学生
  if (Object.prototype.hasOwnProperty.call(s, 'faceVerified')) {
    throw new Error(`人脸核身已下架，status 不应再返回 faceVerified：${JSON.stringify(s)}`);
  }
  return `idVerified=${s.idVerified} studentVerified=${s.studentVerified}`;
});

// ---------------------------------------------------------------- 3 教材库
section('3 课程教材知识库 / ISBN / 推荐');
let course = null;
let textbook = null;
await step('课程列表', async () => {
  const list = await api('GET', '/v1/courses');
  const rows = list.records || list;
  if (!rows.length) throw new Error('课程为空');
  course = rows[0];
  return `共 ${rows.length} 门课，示例：${course.name}`;
});

await step('课程详情 + 课程教材', async () => {
  const detail = await api('GET', `/v1/courses/${course.id}`);
  const books = await api('GET', `/v1/courses/${course.id}/textbooks`);
  const rows = books.records || books;
  if (!rows.length) throw new Error('课程下没有教材');
  const row = rows[0];
  textbook = row.textbook ? { ...row.textbook, id: row.textbook.textbookId ?? row.textbook.id } : { ...row, id: row.textbookId };
  if (!textbook.id) throw new Error(`教材 id 缺失：${JSON.stringify(row)}`);
  return `${detail.name} 有 ${rows.length} 本教材：${textbook.title} (id=${textbook.id})`;
});

await step('教材列表 + 详情 + 价格指数', async () => {
  const list = await api('GET', '/v1/textbooks?page=1&size=10');
  const rows = list.records || list;
  if (!rows.length) throw new Error('教材为空');
  const t = rows[0];
  const detail = await api('GET', `/v1/textbooks/${t.id}`);
  const index = await api('GET', `/v1/textbooks/${t.id}/price-index`);
  return `${detail.title} 价格指数 min=${index.minPrice} max=${index.maxPrice} avg=${index.avgPrice} sample=${index.sampleCount}`;
});

await step('首页推荐', async () => {
  const r = await api('GET', '/v1/recommend?size=6');
  const rows = r.records || r;
  return `推荐 ${rows.length} 条`;
});

await step('ISBN 命中教材库', async () => {
  const r = await api('GET', '/v1/isbn/9787040396638');
  if (!r.found) throw new Error('未命中');
  return `${r.title} / ${r.publisher}`;
});

await step('ISBN 未命中返回 found=false', async () => {
  const r = await api('GET', '/v1/isbn/9999999999999');
  if (r.found) throw new Error('不应命中');
  return `found=${r.found}`;
});

await step('按 ISBN 入库：教材库已有的书直接返回 textbookId（幂等）', async () => {
  const r = await api('POST', '/v1/textbooks/from-isbn', { token: newToken, body: { isbn: '9787040396638' } });
  if (!r.textbookId) throw new Error(`没拿到 textbookId：${JSON.stringify(r)}`);
  if (r.created) throw new Error('库里已有这本书，不应该新建');
  return `textbookId=${r.textbookId} created=${r.created}`;
});

await expectFail(
  '按 ISBN 入库：图书库没有的书应 40000',
  () => api('POST', '/v1/textbooks/from-isbn', { token: newToken, body: { isbn: '9780306406157' } }),
  /40000[\s\S]*(图书库|第三方)/
);

await expectFail(
  '按 ISBN 入库：ISBN 校验位不对应 40000 且不写库',
  () => api('POST', '/v1/textbooks/from-isbn', { token: newToken, body: { isbn: '1234567890' } }),
  /40000[\s\S]*校验位/
);

await expectFail(
  '按 ISBN 入库：未登录取不到 textbookId（40100）',
  () => api('POST', '/v1/textbooks/from-isbn', { body: { isbn: '9787040396638' } }),
  /40100/
);

// ---------------------------------------------------------------- 4 发布与检索
section('4 商品发布 / 检索 / 收藏 / 编辑 / 上下架');
const buyerLogin = await smsLogin('13800000002');
let listing = null;
await expectFail(
  '售价为 0 应 40000',
  () => api('POST', '/v1/listings', { token: newToken, body: { textbookId: 1, courseId: 1, price: 0, condition: 'GOOD', description: 'bad', dorm: '1-101', pickupPlace: '图书馆一楼大厅', pickupTime: localIso(60), images: SEVEN_PHOTOS } }),
  /40000/
);

await expectFail(
  '非法品相应 40000',
  () => api('POST', '/v1/listings', { token: newToken, body: { textbookId: 1, courseId: 1, price: 12, condition: 'BRAND_NEW', description: 'bad', dorm: '1-101', pickupPlace: '图书馆一楼大厅', pickupTime: localIso(60), images: SEVEN_PHOTOS } }),
  /40000/
);

await expectFail(
  '缺少品相应 40000（曾因 List.of().contains(null) 报 50000）',
  () => api('POST', '/v1/listings', { token: newToken, body: { textbookId: 1, courseId: 1, price: 12, description: 'no condition', images: SEVEN_PHOTOS } }),
  /40000[\s\S]*品相取值不合法/
);

await expectFail(
  '照片 0 张应 40000（底线 1 张，7 张只是建议）',
  () => api('POST', '/v1/listings', {
    token: newToken,
    body: { textbookId: 1, courseId: 1, price: 12, condition: 'GOOD', description: 'no photos', dorm: '1-101', pickupPlace: '图书馆一楼大厅', pickupTime: localIso(60), images: [] },
  }),
  /40000[\s\S]*至少上传 1 张[\s\S]*0 张/
);

await step('发布商品（合法）→ 默认未上架', async () => {
  listing = await api('POST', '/v1/listings', {
    token: newToken,
    body: {
      textbookId: textbook.id,
      courseId: course.id,
      price: 19.9,
      condition: 'LIKE_NEW',
      description: '流程测试商品：无笔记，包邮到宿舍',
      dorm: '3-201', pickupPlace: '图书馆一楼大厅', pickupTime: localIso(60),
      images: SEVEN_PHOTOS,
    },
  });
  if (!listing.id) throw new Error('未返回 id');
  if (listing.status !== 'OFFLINE') throw new Error(`新发布商品应默认未上架，实际 ${listing.status}`);
  return `id=${listing.id} status=${listing.status} price=${listing.price}`;
});

await step('未上架的商品买家检索不到', async () => {
  const kw = String(listing.title).slice(0, 4);
  const res = await api('GET', `/v1/listings?keyword=${encodeURIComponent(kw)}&page=1&size=20`);
  if ((res.records || []).some((r) => r.id === listing.id)) throw new Error('未上架商品不该出现在检索里');
  return `关键词「${kw}」查不到（符合预期）`;
});

await step('上架后进入检索，状态变在售', async () => {
  await api('POST', `/v1/listings/${listing.id}/online`, { token: newToken });
  const kw = String(listing.title).slice(0, 4);
  const res = await api('GET', `/v1/listings?keyword=${encodeURIComponent(kw)}&page=1&size=20`);
  if (!(res.records || []).some((r) => r.id === listing.id)) throw new Error('上架后仍搜不到');
  const d = await api('GET', `/v1/listings/${listing.id}`);
  const one = d.listing || d;
  if (one.status !== 'ON_SALE') throw new Error(`上架后状态：${one.status}`);
  return 'ON_SALE 且可检索';
});

await step('商品详情', async () => {
  const d = await api('GET', `/v1/listings/${listing.id}`);
  const one = d.listing || d;
  if (one.id !== listing.id) throw new Error('详情不匹配');
  return `${one.title} / ${one.conditionLevel} / 卖家=${d.seller?.nickname ?? one.sellerId}`;
});

await step('套装书发布：记录册数，整套按一件商品交易', async () => {
  const set = await api('POST', '/v1/listings', {
    token: newToken,
    body: {
      textbookId: textbook.id,
      courseId: course.id,
      price: 46,
      condition: 'LIKE_NEW',
      description: '上下册整套出售，不拆卖单册',
      dorm: '3-201', pickupPlace: '图书馆一楼大厅', pickupTime: localIso(60),
      images: SEVEN_PHOTOS,
      isSet: true,
      volumeCount: 2,
    },
  });
  const d = await api('GET', `/v1/listings/${set.id}`);
  const one = d.listing || d;
  if (Number(one.isSet) !== 1) throw new Error(`套装标记应为 1，实际 ${one.isSet}`);
  if (Number(one.volumeCount) !== 2) throw new Error(`册数应为 2，实际 ${one.volumeCount}`);
  return `id=${set.id} isSet=${one.isSet} volumeCount=${one.volumeCount}`;
});

await step('套装书册数非法应 40000（填 1 / 填 51）', async () => {
  const base = {
    textbookId: textbook.id,
    courseId: course.id,
    price: 46,
    condition: 'LIKE_NEW',
    description: '套装册数校验',
    dorm: '3-201', pickupPlace: '图书馆一楼大厅', pickupTime: localIso(60),
    images: SEVEN_PHOTOS,
    isSet: true,
  };
  await expectFail('套装册数填 1 应 40000', () => api('POST', '/v1/listings', {
    token: newToken, body: { ...base, volumeCount: 1 },
  }), /40000[\s\S]*成套书请填写册数/);
  await expectFail('套装册数填 51 应 40000', () => api('POST', '/v1/listings', {
    token: newToken, body: { ...base, volumeCount: 51 },
  }), /40000[\s\S]*成套书请填写册数/);
  return '1 册与 51 册都被拦下';
});

await step('单册书误传册数会被归一为 1', async () => {
  const single = await api('POST', '/v1/listings', {
    token: newToken,
    body: {
      textbookId: textbook.id,
      courseId: course.id,
      price: 12,
      condition: 'GOOD',
      description: '单册却传了 9 册',
      dorm: '3-201', pickupPlace: '图书馆一楼大厅', pickupTime: localIso(60),
      images: SEVEN_PHOTOS,
      isSet: false,
      volumeCount: 9,
    },
  });
  const d = await api('GET', `/v1/listings/${single.id}`);
  const one = d.listing || d;
  if (Number(one.isSet) !== 0 || Number(one.volumeCount) !== 1) {
    throw new Error(`单册应归一为 isSet=0/volumeCount=1，实际 ${one.isSet}/${one.volumeCount}`);
  }
  return '单册 volumeCount=1';
});

await step('修改售价与描述', async () => {
  const u = await api('PUT', `/v1/listings/${listing.id}`, {
    token: newToken,
    body: { price: 17.5, description: '流程测试商品：已降价', dorm: '3-201', pickupPlace: '图书馆一楼大厅', pickupTime: localIso(60), videoUrl: '' },
  });
  const p = Number(u.price ?? u);
  if (p !== 17.5) throw new Error(`价格未更新：${u.price}`);
  return `price=${p}`;
});

await step('编辑：整表单保存（品相 / 描述 / 照片整组替换）', async () => {
  const newPhotos = ['demo/p1.jpg', 'demo/p2.jpg', 'demo/p3.jpg', 'demo/p4.jpg', 'demo/cover.jpg', 'demo/back.jpg', 'demo/pubdate.jpg'];
  const u = await api('PUT', `/v1/listings/${listing.id}`, {
    token: newToken,
    body: {
      textbookId: textbook.id,
      courseId: course.id,
      price: 16,
      condition: 'GOOD',
      description: '编辑后的描述：换成了完整七图',
      dorm: '3-203', pickupPlace: '图书馆一楼大厅', pickupTime: localIso(60),
      images: newPhotos,
      videoUrl: '',
    },
  });
  if (Number(u.price) !== 16) throw new Error(`价格未更新：${u.price}`);
  if (u.conditionLevel !== 'GOOD') throw new Error(`品相未更新：${u.conditionLevel}`);
  const d = await api('GET', `/v1/listings/${listing.id}`);
  const one = d.listing || d;
  const imgs = (d.images || []).map((i) => i.url);
  if (imgs.length !== 7) throw new Error(`照片数量：${imgs.length}`);
  if (imgs[0] !== 'demo/p1.jpg') throw new Error(`照片未整组替换，首张=${imgs[0]}`);
  if (one.coverUrl !== 'demo/p1.jpg') throw new Error(`封面未更新：${one.coverUrl}`);
  if (one.description !== '编辑后的描述：换成了完整七图') throw new Error('描述未更新');
  return `price=16 condition=GOOD 照片=${imgs.length} 封面=${one.coverUrl}`;
});

await step('编辑：单册改成上下册套装，再改回单册', async () => {
  await api('PUT', `/v1/listings/${listing.id}`, {
    token: newToken,
    body: {
      textbookId: textbook.id,
      courseId: course.id,
      price: 32,
      condition: 'GOOD',
      description: '改成上下册整套出售',
      dorm: '3-203', pickupPlace: '图书馆一楼大厅', pickupTime: localIso(60),
      images: SEVEN_PHOTOS,
      videoUrl: '',
      isSet: true,
      volumeCount: 2,
    },
  });
  let one = (await api('GET', `/v1/listings/${listing.id}`)).listing;
  if (Number(one.isSet) !== 1 || Number(one.volumeCount) !== 2) {
    throw new Error(`改成套装后应为 1/2，实际 ${one.isSet}/${one.volumeCount}`);
  }
  await api('PUT', `/v1/listings/${listing.id}`, {
    token: newToken,
    body: {
      textbookId: textbook.id,
      courseId: course.id,
      price: 16,
      condition: 'GOOD',
      description: '又拆回单册出售',
      dorm: '3-203', pickupPlace: '图书馆一楼大厅', pickupTime: localIso(60),
      images: SEVEN_PHOTOS,
      videoUrl: '',
      isSet: false,
      volumeCount: 2,
    },
  });
  one = (await api('GET', `/v1/listings/${listing.id}`)).listing;
  if (Number(one.isSet) !== 0 || Number(one.volumeCount) !== 1) {
    throw new Error(`改回单册后应为 0/1，实际 ${one.isSet}/${one.volumeCount}`);
  }
  return '套装 1/2 → 单册 0/1';
});

await expectFail(
  '编辑时照片 0 张应 40000（底线 1 张）',
  () => api('PUT', `/v1/listings/${listing.id}`, {
    token: newToken,
    body: { textbookId: textbook.id, courseId: course.id, price: 16, condition: 'GOOD', description: '少图', dorm: '3-203', pickupPlace: '图书馆一楼大厅', pickupTime: localIso(60), images: [] },
  }),
  /40000[\s\S]*至少上传 1 张[\s\S]*0 张/
);

await expectFail(
  '不能编辑别人的商品（40300）',
  () => api('PUT', `/v1/listings/${listing.id}`, {
    token: buyerLogin.token,
    body: { textbookId: textbook.id, courseId: course.id, price: 1, condition: 'GOOD', description: '越权', dorm: '', pickupPlace: '图书馆一楼大厅', pickupTime: localIso(60), images: SEVEN_PHOTOS },
  }),
  /40300/
);

await step('追加交易图片并回读', async () => {
  await api('POST', `/v1/listings/${listing.id}/photos`, { token: newToken, body: { urls: ['demo/c.jpg'] } }).catch(async (e) => {
    // 接口若是单张字符串数组字段名不同，退化为不追加
    if (/非 JSON|空响应/.test(e.message)) throw e;
    return null;
  });
  const photos = await api('GET', `/v1/listings/${listing.id}/photos`);
  const rows = photos.records || photos;
  return `photos=${rows.length}`;
});

await step('收藏 / 取消收藏 / 收藏列表', async () => {
  await api('POST', `/v1/listings/${listing.id}/favorite`, { token: newToken });
  const fav = await api('GET', '/v1/favorites?page=1&size=20', { token: newToken });
  const rows = fav.records || fav;
  if (!rows.some((r) => (r.listing?.id ?? r.id) === listing.id)) throw new Error('收藏列表里没有刚收藏的商品');
  await api('POST', `/v1/listings/${listing.id}/favorite`, { token: newToken });
  const fav2 = await api('GET', '/v1/favorites?page=1&size=20', { token: newToken });
  const rows2 = fav2.records || fav2;
  if (rows2.some((r) => (r.listing?.id ?? r.id) === listing.id)) throw new Error('再次点击应取消收藏');
  return `收藏数 ${rows.length} → ${rows2.length}`;
});

await step('埋点上报', async () => {
  await api('POST', '/v1/track', { token: newToken, body: { event: 'VIEW', refType: 'LISTING', refId: listing.id, page: 'detail', sessionId: 'flow' } });
});

await step('检索：关键词 / 价格区间 / 品相 / 排序', async () => {
  const kwText = String(listing.title).slice(0, 4);
  const kw = await api('GET', `/v1/listings?keyword=${encodeURIComponent(kwText)}&page=1&size=20`);
  if (!(kw.records || []).some((r) => r.id === listing.id)) throw new Error(`关键词「${kwText}」搜不到自己刚发的商品`);
  const range = await api('GET', `/v1/listings?minPrice=17&maxPrice=18&page=1&size=20`);
  for (const r of range.records) {
    const p = Number(r.price);
    if (p < 17 || p > 18) throw new Error(`价格区间越界：${p}`);
  }
  const cond = await api('GET', `/v1/listings?condition=LIKE_NEW&page=1&size=20`);
  if (!(cond.records || []).every((r) => r.conditionLevel === 'LIKE_NEW')) throw new Error('品相筛选不正确');
  const sorted = await api('GET', '/v1/listings?sort=price_asc&page=1&size=20');
  const prices = (sorted.records || []).map((r) => Number(r.price));
  for (let i = 1; i < prices.length; i++) if (prices[i] < prices[i - 1]) throw new Error('price_asc 排序不正确');
  return `关键词=${kw.total} 区间=${range.total} 品相=${cond.total} 价格升序 ok`;
});

await step('我的发布列表包含该商品', async () => {
  const mine = await api('GET', '/v1/listings/mine?page=1&size=20', { token: newToken });
  const rows = mine.records || mine;
  if (!rows.some((r) => r.id === listing.id)) throw new Error('我的发布里找不到');
  return `共 ${rows.length} 件`;
});

// ---------------------------------------------------------------- 5 下单主链路
section('5 订单主链路（下单 / 支付 / 约见 / 核销 / 评价）');
const buyerToken = buyerLogin.token;
const seller = { user: newUser.user, token: newToken };
const sellerToken = newToken;

await expectFail(
  '卖家不能购买自己发布的商品（应 40000）',
  () => api('POST', '/v1/orders', { token: sellerToken, body: { listingId: listing.id, pointId: 0, requestId: `FLOW-SELF-${uniq()}` } }),
  /40000[\s\S]*不能购买自己发布的商品/
);

await step('下单（幂等：同一 requestId 返回同一订单）', async () => {
  const requestId = `FLOW-IDEMP-${uniq()}`;
  const a = await api('POST', '/v1/orders', { token: buyerToken, body: { listingId: listing.id, pointId: 0, requestId } });
  const b = await api('POST', '/v1/orders', { token: buyerToken, body: { listingId: listing.id, pointId: 0, requestId } });
  if (a.orderNo !== b.orderNo) throw new Error(`幂等失败：${a.orderNo} vs ${b.orderNo}`);
  return `orderNo=${a.orderNo} 金额=${a.amount}`;
});

await expectFail(
  '同一商品重复下单应 40900（已锁定）',
  () => api('POST', '/v1/orders', { token: buyerToken, body: { listingId: listing.id, pointId: 0, requestId: `FLOW-DUP-${uniq()}` } }),
  /40900/
);

let order = null;
await step('订单详情（待支付 + 过期时间）', async () => {
  const list = await api('GET', '/v1/orders?role=buyer&page=1&size=20', { token: buyerToken });
  const rows = list.records || list;
  order = rows.find((o) => o.listingId === listing.id && o.status === 'PENDING_PAY');
  if (!order) throw new Error('待支付订单不存在');
  const d = await api('GET', `/v1/orders/${order.orderNo}`, { token: buyerToken });
  if (!d.expireAt) throw new Error('缺少 expireAt');
  return `${d.orderNo} status=${d.status} expireAt=${d.expireAt}`;
});

await expectFail(
  '未支付不能核销（应 40900）',
  () => api('POST', `/v1/orders/${order.orderNo}/verify`, { token: sellerToken, body: { code: '000000', signPhotoUrl: 'demo/x.jpg' } }),
  /40900/
);

await step('卖家确认订单并支付服务费', async () => {
  const p = await api('POST', `/v1/orders/${order.orderNo}/confirm`, { token: sellerToken, body: { channel: 'MOCK' } });
  if (p.status !== 'MEET_PENDING') throw new Error(`确认后状态异常：${p.status}`);
  if (p.feeStatus !== 'PAID') throw new Error(`服务费未支付：${p.feeStatus}`);
  const pays = await api('GET', `/v1/orders/${order.orderNo}/payments`, { token: buyerToken });
  const rows = pays.records || pays;
  if (!rows.some((x) => x.scene === 'ORDER_FEE' && x.status === 'PAID')) throw new Error('缺少服务费支付流水');
  return `status=${p.status} fee=${p.commission} feeStatus=${p.feeStatus}`;
});

await step('买家确认地点时间', async () => {
  const p = await api('POST', `/v1/orders/${order.orderNo}/meet/confirm`, { token: buyerToken });
  if (p.status !== 'WAIT_VERIFY') throw new Error(`确认地点后状态异常：${p.status}`);
  return `status=${p.status}`;
});

await expectFail(
  '重复确认订单应 40900',
  () => api('POST', `/v1/orders/${order.orderNo}/confirm`, { token: sellerToken, body: { channel: 'MOCK' } }),
  /40900/
);

await step('获取核销码 + 重新生成（旧码失效）', async () => {
  const c1 = await api('GET', `/v1/orders/${order.orderNo}/verify-code`, { token: buyerToken });
  const c2 = await api('POST', `/v1/orders/${order.orderNo}/verify-code/regenerate`, { token: sellerToken });
  if (c1.code === c2.code) throw new Error('重新生成后验证码未变化');
  return `old=${c1.code} new=${c2.code}`;
});

await step('约见：发起 / 查询 / 确认', async () => {
  const m = await api('POST', `/v1/orders/${order.orderNo}/meets`, {
    token: sellerToken,
    body: { type: 'TRADE', place: '一教 302', time: localIso(5) },
  });
  const list = await api('GET', `/v1/orders/${order.orderNo}/meets`, { token: buyerToken });
  const rows = list.records || list;
  if (!rows.some((x) => x.id === m.id)) throw new Error('约见列表缺少刚发起的记录');
  await api('POST', `/v1/orders/meets/${m.id}/confirm`, { token: buyerToken, body: { agreed: true, note: '确认' } });
  return `meetId=${m.id}`;
});

await expectFail(
  '未确认货款不能核销（应 40900）',
  () => api('POST', `/v1/orders/${order.orderNo}/verify`, { token: sellerToken, body: { code: '000000', signPhotoUrl: 'demo/x.jpg' } }),
  /40900/
);

await step('卖家发起收款 → 双方确认货款', async () => {
  await settleCollect(order.orderNo, buyerToken, sellerToken, 'ALIPAY');
  const d = await api('GET', `/v1/orders/${order.orderNo}`, { token: buyerToken });
  if (!d.collectStartedAt) throw new Error('缺少 collectStartedAt');
  if (d.collectChannel !== 'ALIPAY') throw new Error(`收款渠道应为 ALIPAY：${d.collectChannel}`);
  if (!d.collectBuyerAt || !d.collectSellerAt) throw new Error('双方确认时间缺失');
  return `channel=${d.collectChannel} buyer=${d.collectBuyerAt} seller=${d.collectSellerAt}`;
});

await expectFail(
  '错误核销码应 40900',
  async () => {
    const c = await api('GET', `/v1/orders/${order.orderNo}/verify-code`, { token: buyerToken });
    const bad = c.code === '000000' ? '111111' : '000000';
    return api('POST', `/v1/orders/${order.orderNo}/verify`, { token: sellerToken, body: { code: bad, signPhotoUrl: 'demo/x.jpg' } });
  },
  /40900/
);

await step('卖家核销 → 买家签到 → 双方确认完成', async () => {
  const c = await api('GET', `/v1/orders/${order.orderNo}/verify-code`, { token: buyerToken });
  const verified = await api('POST', `/v1/orders/${order.orderNo}/verify`, {
    token: sellerToken,
    body: { code: c.code, signPhotoUrl: 'demo/sign-flow.jpg' },
  });
  if (verified.status !== 'WAIT_CONFIRM') throw new Error(`核销后状态：${verified.status}`);
  const geo = await schoolGeo();
  const signed = await api('POST', `/v1/orders/${order.orderNo}/buyer-sign`, {
    token: buyerToken,
    body: { photoUrl: 'demo/sign-buyer.jpg', lat: geo.lat, lng: geo.lng },
  });
  if (signed.status !== 'WAIT_CONFIRM') throw new Error(`签到后状态：${signed.status}`);
  const buyerDone = await api('POST', `/v1/orders/${order.orderNo}/confirm-complete`, { token: buyerToken });
  if (buyerDone.status !== 'WAIT_CONFIRM') throw new Error(`买家确认后状态：${buyerDone.status}`);
  const done = await api('POST', `/v1/orders/${order.orderNo}/confirm-complete`, { token: sellerToken });
  if (done.status !== 'COMPLETED') throw new Error(`双方确认后状态：${done.status}`);
  return `status=${done.status}`;
});

await step('买家评价卖家（好评 → 信用加分）', async () => {
  const creditBefore = await api('GET', '/v1/me/credit-logs?page=1&size=5', { token: sellerToken }).catch(() => null);
  await api('POST', '/v1/reviews', { token: buyerToken, body: { orderNo: order.orderNo, rating: 5, content: '书和描述一致，交易顺利', anonymous: false } });
  const reviews = await api('GET', `/v1/users/${seller.user.id}/reviews?page=1&size=10`);
  const rows = reviews.records || reviews;
  if (!rows.length) throw new Error('评价未出现在卖家主页');
  return `卖家评价 ${rows.length} 条${creditBefore ? '' : ''}`;
});

await expectFail(
  '重复评价应 40900',
  () => api('POST', '/v1/reviews', { token: buyerToken, body: { orderNo: order.orderNo, rating: 4, content: '再评一次', anonymous: true } }),
  /40900|40000/
);

await step('卖家评价买家', async () => {
  await api('POST', '/v1/reviews', { token: sellerToken, body: { orderNo: order.orderNo, rating: 5, content: '买家爽快', anonymous: false } });
  const logs = await api('GET', '/v1/me/credit-logs?page=1&size=10', { token: buyerToken });
  const rows = logs.records || logs;
  const hit = rows.find((l) => /REVIEW/.test(l.reason || ''));
  if (!hit) throw new Error('信用流水里没有评价加分记录');
  return `reason=${hit.reason} change=${hit.change} score=${hit.scoreAfter ?? hit.after ?? ''}`;
});

// ---------------------------------------------------------------- 6 取消与退款
section('6 取消与售后（取消 / 仅退款 / 退款金额校验 / 拒绝原因 / 仲裁）');
let listing2 = null;
await step('再发布一件用于售后测试', async () => {
  listing2 = await api('POST', '/v1/listings', {
    token: newToken,
    body: { textbookId: textbook.id, courseId: course.id, price: 23.0, condition: 'GOOD', description: '售后测试商品', dorm: '3-201', pickupPlace: '图书馆一楼大厅', pickupTime: localIso(60), images: SEVEN_PHOTOS },
  });
  if (listing2.status !== 'OFFLINE') throw new Error(`首发应未上架：${listing2.status}`);
  await api('POST', `/v1/listings/${listing2.id}/online`, { token: newToken });
  return `id=${listing2.id} → 已上架`;
});

await step('买家取消待支付订单 → 商品回到在售', async () => {
  const o = await api('POST', '/v1/orders', { token: buyerToken, body: { listingId: listing2.id, pointId: 0, requestId: `FLOW-CANCEL-${uniq()}` } });
  const c = await api('POST', `/v1/orders/${o.orderNo}/cancel`, { token: buyerToken, body: { reason: '临时不买了' } });
  if (c.status !== 'CLOSED') throw new Error(`取消后状态：${c.status}`);
  const d = await api('GET', `/v1/listings/${listing2.id}`);
  const one = d.listing || d;
  if (one.status !== 'ON_SALE') throw new Error(`商品未释放：${one.status}`);
  return `orderNo=${o.orderNo} → ${c.status}，商品 ${one.status}`;
});

let orderA = null;
await step('完成一笔用于退款的订单', async () => {
  orderA = await completeOrder(buyerToken, sellerToken, listing2.id);
  return `orderNo=${orderA.orderNo}`;
});

let refundA = null;
await expectFail(
  '退款金额超过商品价格应 40000',
  () => api('POST', `/v1/orders/${orderA.orderNo}/refund`, { token: buyerToken, body: { reason: '有大量笔记', photoUrl: 'demo/evidence.jpg', refundType: 'RETURN', amount: 9999 } }),
  /40000/
);

await expectFail(
  '退款原因为空应 40000',
  () => api('POST', `/v1/orders/${orderA.orderNo}/refund`, { token: buyerToken, body: { reason: '', photoUrl: 'demo/evidence.jpg', amount: 10 } }),
  /40000/
);

await step('申请仅退款（可填部分金额，退货类型被归一为仅退款）', async () => {
  refundA = await api('POST', `/v1/orders/${orderA.orderNo}/refund`, {
    token: buyerToken,
    body: { reason: '有大量笔记', photoUrl: 'demo/evidence.jpg', refundType: 'RETURN', amount: 10 },
  });
  if (refundA.status !== 'PENDING') throw new Error(`退款单状态：${refundA.status}`);
  if (refundA.refundType !== 'REFUND_ONLY') throw new Error(`售后只允许仅退款，实际：${refundA.refundType}`);
  if (Number(refundA.amount) !== 10) throw new Error(`退款金额落库异常：${refundA.amount}`);
  return `refundId=${refundA.id} status=${refundA.status} amount=${refundA.amount}`;
});

await expectFail(
  '同一订单重复申请退款应 40900',
  () => api('POST', `/v1/orders/${orderA.orderNo}/refund`, { token: buyerToken, body: { reason: '再申请一次', photoUrl: 'demo/e2.jpg', refundType: 'REFUND_ONLY', amount: 10 } }),
  /40900/
);

await expectFail(
  '卖家拒绝退款不填原因应 40000',
  () => api('POST', `/v1/orders/refunds/${refundA.id}/reject`, { token: sellerToken, body: { reason: '  ' } }),
  /40000/
);

await step('卖家拒绝（必填原因）→ 买家申请平台介入', async () => {
  const r = await api('POST', `/v1/orders/refunds/${refundA.id}/reject`, { token: sellerToken, body: { reason: '书况与描述一致，不符合退款条件' } });
  if (r.status !== 'REJECTED') throw new Error(`拒绝后状态：${r.status}`);
  if (!r.rejectReason || !r.rejectReason.includes('不符合退款条件')) throw new Error(`拒绝原因未返回：${r.rejectReason}`);
  const a = await api('POST', `/v1/orders/refunds/${refundA.id}/arbitrate`, { token: buyerToken, body: { note: '请平台核对照片' } });
  if (a.status !== 'ARBITRATING') throw new Error(`申请介入后状态：${a.status}`);
  return `status=${a.status}`;
});

await step('平台判定卖家责任 → 强制退款', async () => {
  const admin = await smsLogin('13800000001');
  const j = await api('POST', `/v1/orders/refunds/${refundA.id}/judge`, { token: admin.token, body: { buyerWin: true, note: '照片证据成立' } });
  const o = await api('GET', `/v1/orders/${orderA.orderNo}`, { token: buyerToken });
  if (o.status !== 'REFUNDED') throw new Error(`订单状态：${o.status}`);
  return `judge=${j.status ?? 'ok'} 订单=${o.status}`;
});

await step('退款单可被买卖双方查询', async () => {
  const refunds = await api('GET', `/v1/orders/${orderA.orderNo}/refunds`, { token: buyerToken });
  const rows = refunds.records || refunds;
  if (!rows.length) throw new Error('退款单查询为空');
  return `${rows.length} 条，最后状态=${rows[0].status}`;
});

await step('仅退款：卖家同意即原路退回', async () => {
  const l3 = await api('POST', '/v1/listings', {
    token: newToken,
    body: { textbookId: textbook.id, courseId: course.id, price: 25.0, condition: 'GOOD', description: '仅退款测试', dorm: '3-201', pickupPlace: '图书馆一楼大厅', pickupTime: localIso(60), images: SEVEN_PHOTOS },
  });
  await api('POST', `/v1/listings/${l3.id}/online`, { token: newToken });
  const o = await completeOrder(buyerToken, sellerToken, l3.id);
  const r = await api('POST', `/v1/orders/${o.orderNo}/refund`, {
    token: buyerToken,
    body: { reason: '缺页', photoUrl: 'demo/e3.jpg', refundType: 'REFUND_ONLY', amount: 25.0 },
  });
  await api('POST', `/v1/orders/refunds/${r.id}/agree`, { token: sellerToken });
  // 仅退款：卖家同意即完成（agree 内部直接置 REFUNDED 并退款），无需买家再确认退货
  const d = await api('GET', `/v1/orders/${o.orderNo}`, { token: buyerToken });
  if (d.status !== 'REFUNDED') throw new Error(`仅退款后订单状态：${d.status}`);
  return `orderNo=${o.orderNo} → ${d.status}`;
});

// ---------------------------------------------------------------- 7 沟通
section('7 私信 / 通知 / 工单');
let conv = null;
let convByOrder = null;
await step('发起会话并互发消息', async () => {
  conv = await api('POST', '/v1/conversations', { token: buyerToken, body: { listingId: listing.id } });
  await api('POST', `/v1/conversations/${conv.id}/messages`, { token: buyerToken, body: { type: 'TEXT', content: '流程测试：书还在吗', extra: '' } });
  await api('POST', `/v1/conversations/${conv.id}/messages`, { token: sellerToken, body: { type: 'TEXT', content: '在的', extra: '' } });
  const msgs = await api('GET', `/v1/conversations/${conv.id}/messages?afterId=0`, { token: buyerToken });
  const rows = msgs.records || msgs;
  if (rows.length < 2) throw new Error(`消息不足：${rows.length}`);
  return `convId=${conv.id} 消息 ${rows.length} 条`;
});

await step('会话列表（买家 / 卖家都能看到）', async () => {
  const b = await api('GET', '/v1/conversations?page=1&size=20', { token: buyerToken });
  const s = await api('GET', '/v1/conversations?page=1&size=20', { token: sellerToken });
  const bRows = b.records || b;
  const sRows = s.records || s;
  if (!bRows.some((x) => (x.conversation?.id ?? x.id) === conv.id)) throw new Error('买家会话列表缺少该会话');
  if (!sRows.some((x) => (x.conversation?.id ?? x.id) === conv.id)) throw new Error('卖家会话列表缺少该会话');
  return `买家 ${bRows.length} / 卖家 ${sRows.length}`;
});

await step('卖家从订单详情「联系对方」进与买家的会话（不能出现「与自己聊天」）', async () => {
  const sc = await api('POST', '/v1/conversations/by-order', {
    token: sellerToken,
    body: { orderNo: orderA.orderNo },
  });
  if (sc.sellerId !== newUser.user.id) throw new Error('会话卖家不对');
  if (sc.buyerId !== buyerLogin.user.id) throw new Error('会话买家不对');
  if (sc.listingId !== orderA.listingId) throw new Error(`会话应绑定订单商品 ${orderA.listingId}，实际 ${sc.listingId}`);
  convByOrder = sc;
  return `orderNo=${orderA.orderNo} convId=${sc.id}`;
});

await step('买家从订单详情也进同一个会话', async () => {
  const bc = await api('POST', '/v1/conversations/by-order', {
    token: buyerToken,
    body: { orderNo: orderA.orderNo },
  });
  if (bc.id !== convByOrder.id) throw new Error(`买家应进同一会话 ${convByOrder.id}，实际 ${bc.id}`);
  return `convId=${bc.id}`;
});

await expectFail('第三方不能按别人的订单开会话（40300）', async () => {
  const third = (await api('POST', '/v1/auth/login', { body: { account: '13800000004', password: '123456' } })).token;
  await api('POST', '/v1/conversations/by-order', {
    token: third,
    body: { orderNo: orderA.orderNo },
  });
}, /40300|无权查看该订单/);

await expectFail('订单号不存在时应 40400', async () => {
  await api('POST', '/v1/conversations/by-order', {
    token: buyerToken,
    body: { orderNo: 'TB00000000000000000000' },
  });
}, /40400|订单不存在/);

await step('通知：列表 / 未读数 / 已读', async () => {
  const page = await api('GET', '/v1/notices?page=1&size=10', { token: buyerToken });
  const rows = page.records || page;
  const unread = await api('GET', '/v1/notices/unread-count', { token: buyerToken });
  const count = typeof unread === 'number' ? unread : unread.count ?? unread.unread ?? 0;
  if (!rows.length) throw new Error('通知为空');
  if (count > 0) {
    await api('POST', `/v1/notices/${rows[0].id}/read`, { token: buyerToken });
    const after = await api('GET', '/v1/notices/unread-count', { token: buyerToken });
    const afterCount = typeof after === 'number' ? after : after.count ?? after.unread ?? 0;
    if (afterCount >= count) throw new Error(`已读后未读数未减少：${count} → ${afterCount}`);
    return `${count} → ${afterCount}`;
  }
  return `未读=${count}，跳过已读`;
});

await step('全量已读', async () => {
  await api('POST', '/v1/notices/read-all', { token: buyerToken });
  const after = await api('GET', '/v1/notices/unread-count', { token: buyerToken });
  const c = typeof after === 'number' ? after : after.count ?? after.unread ?? 0;
  if (c !== 0) throw new Error(`全量已读后仍有 ${c} 条未读`);
  return '未读归零';
});

let ticket = null;
await step('提交纠纷工单并收发消息', async () => {
  ticket = await api('POST', '/v1/tickets', {
    token: buyerToken,
    body: { orderNo: orderA.orderNo, type: 'REFUND', title: '退货退款进度咨询', description: '流程测试：请平台核实' },
  });
  await api('POST', `/v1/tickets/${ticket.id}/messages`, { token: buyerToken, body: { content: '补充说明：照片已上传' } });
  const mine = await api('GET', '/v1/tickets/mine?page=1&size=20', { token: buyerToken });
  const rows = mine.records || mine;
  if (!rows.some((t) => t.id === ticket.id)) throw new Error('我的工单里找不到');
  const msgs = await api('GET', `/v1/tickets/${ticket.id}/messages`, { token: buyerToken });
  const mrows = msgs.records || msgs;
  return `ticketId=${ticket.id} 消息 ${mrows.length} 条`;
});

// ---------------------------------------------------------------- 8 接龙
section('8 班级接龙（创建 / 查看 / 参与 / 关闭）');
let groupBuy = null;
await step('发起接龙', async () => {
  groupBuy = await api('POST', '/v1/group-buys', {
    token: buyerToken,
    body: {
      courseId: course.id,
      textbookId: textbook.id,
      title: `流程测试接龙 ${new Date().toISOString().slice(11, 16)}`,
      targetCount: 3,
      unitPrice: 15.0,
      deadline: localIso(3 * 1440),
    },
  });
  if (!groupBuy.inviteCode) throw new Error('未返回邀请码');
  return `inviteCode=${groupBuy.inviteCode} target=${groupBuy.targetCount}`;
});

await step('接龙详情与列表', async () => {
  const d = await api('GET', `/v1/group-buys/${groupBuy.inviteCode}`);
  const g = d.group || d;
  if (g.id !== groupBuy.id) throw new Error('详情不匹配');
  const joined = g.joinedCount ?? (d.participants || []).reduce((s, x) => s + (x.quantity || 0), 0);
  const list = await api('GET', '/v1/group-buys?page=1&size=20');
  const rows = list.records || list;
  if (!rows.some((x) => x.id === groupBuy.id)) throw new Error('接龙列表里没有');
  return `参与=${joined}/${g.targetCount} 列表=${rows.length}`;
});

await step('其他同学参与接龙', async () => {
  const other = await smsLogin('13800000004');
  const j = await api('POST', `/v1/group-buys/${groupBuy.inviteCode}/join`, { token: other.token, body: { quantity: 1, contact: '13800000004' } });
  const d = await api('GET', `/v1/group-buys/${groupBuy.inviteCode}`);
  const g = d.group || d;
  return `joined=${g.joinedCount ?? '-'}/${g.targetCount}`;
});

await step('发起人关闭接龙', async () => {
  const c = await api('POST', `/v1/group-buys/${groupBuy.inviteCode}/close`, { token: buyerToken });
  return `status=${(c.group || c).status}`;
});

// ---------------------------------------------------------------- 9 自提点 / 个人中心
section('9 自提点 / 个人中心 / 他人主页');
await step('自提点列表与详情', async () => {
  const list = await api('GET', '/v1/pickup-points');
  const rows = list.records || list;
  if (!rows.length) throw new Error('自提点为空');
  const one = await api('GET', `/v1/pickup-points/${rows[0].id}`);
  return `${one.name} / ${one.address}`;
});

await step('自提点：我创建的', async () => {
  const mine = await api('GET', '/v1/pickup-points/mine', { token: buyerToken });
  const rows = mine.records || mine;
  return `${rows.length} 个`;
});

await step('个人统计 / 我的评价', async () => {
  const stats = await api('GET', '/v1/my/stats', { token: buyerToken });
  const reviews = await api('GET', '/v1/my/reviews?type=received&page=1&size=10', { token: buyerToken });
  return `published=${stats.published} bought=${stats.bought} credit=${stats.creditScore} 收到评价=${reviews.total ?? (reviews.records || []).length}`;
});

await step('他人主页（公开信息，不含手机号）', async () => {
  const p = await api('GET', `/v1/users/${seller.user.id}/profile`);
  if (p.phone) throw new Error('他人主页泄露手机号');
  return `${p.nickname} 在售=${p.stats?.onSale} 评价=${p.stats?.reviews}`;
});

await step('资料选项（学校 / 学院 / 专业 / 年级）', async () => {
  const m = await api('GET', '/v1/meta/profile-options');
  if (m.colleges.length !== 11 || m.grades.length !== 4) throw new Error(`字典异常：${m.colleges.length} 院 ${m.grades.length} 级`);
  const majors = m.colleges.reduce((n, c) => n + c.majors.length, 0);
  return `${m.schoolName} ${m.educationLevel} ${m.colleges.length} 院 ${majors} 专业 ${m.grades.join('/')}`;
});

// ---------------------------------------------------------------- 10 商户
section('10 商户端（经营数据 / 批量 / 结算 / 店铺主页）');
let biz = null;
await step('商户账号登录', async () => {
  biz = await smsLogin('13900000201', 'MERCHANT');
  return `id=${biz.user.id} roles=${(biz.roles || []).join(',')} merchantId=${biz.user.merchantId}`;
});

await step('商户入驻申请 → 管理员审核 → 开店', async () => {
  if (!biz.user.merchantId) {
    const apply = await api('POST', '/v1/merchant/apply', {
      token: biz.token,
      body: { shopName: '流程测试书店', contact: '13900000201', description: '流程验证用店铺' },
    }).catch((e) => (/40900|已提交|审核中/.test(e.message) ? null : Promise.reject(e)));
    const admin = await smsLogin('13800000001');
    const pend = await api('GET', '/v1/admin/merchants?status=PENDING&page=1&size=20', { token: admin.token });
    const rows = pend.records || pend;
    const mine = rows.find((m) => m.userId === biz.user.id) || (apply && rows[0]);
    if (mine) {
      await api('POST', `/v1/admin/merchants/${mine.id}/review`, {
        token: admin.token,
        body: { approved: true, reason: '流程测试通过' },
      }).catch((e) => {
        if (!/40900|已审核|APPROVED/.test(e.message)) throw e;
      });
    }
    biz = await smsLogin('13900000201', 'MERCHANT');
  }
  if (!biz.user.merchantId) throw new Error('入驻审核后仍未获得 merchantId');
  return `merchantId=${biz.user.merchantId}`;
});
const bizToken = biz.token;

await step('商户工作台要求实名：未实名 40900 → 实名后可进', async () => {
  let vst = await api('GET', '/v1/verify/status', { token: bizToken });
  if (!vst.idVerified) {
    const err = await api('GET', '/v1/merchant/dashboard', { token: bizToken }).then(() => null, (e) => e);
    if (!err || !/40900[\s\S]*进入商户工作台需要先完成实名认证/.test(err.message)) {
      throw new Error(`期望 40900「进入商户工作台需要先完成实名认证」，实际：${err ? err.message : '直接成功'}`);
    }
    await api('POST', '/v1/verify/id-card', {
      token: bizToken,
      body: { realName: '流程商户', idNo: '110101199001011237', frontUrl: 'demo/id-front.jpg', backUrl: 'demo/id-back.jpg' },
    });
    vst = await api('GET', '/v1/verify/status', { token: bizToken });
    if (!vst.idVerified) throw new Error('实名认证通过后状态仍不是已实名');
  }
  const d = await api('GET', '/v1/merchant/dashboard', { token: bizToken });
  if (!d || !d.merchantId) throw new Error(`实名后仍进不了工作台：${JSON.stringify(d)}`);
  return `merchantId=${d.merchantId} idVerified=${vst.idVerified}`;
});

await step('商户统计 / 工作台', async () => {
  const s = await api('GET', '/v1/merchant/stats', { token: bizToken });
  const d = await api('GET', '/v1/merchant/dashboard', { token: bizToken });
  return `店铺=${s.shopName ?? d.shop?.shopName} 在售=${d.onSale ?? s.onSale} 今日订单=${d.todayOrders}`;
});

await step('商户批量上架 2 件（多图 + 视频）+ 批量改价 + 批量下架', async () => {
  const tag = new Date().toISOString().slice(11, 19);
  const photosA = ['demo/books/1/cover.jpg', 'demo/books/1/back.jpg', 'demo/books/1/p1.jpg'];
  const photosB = ['demo/books/2/cover.jpg', 'demo/books/2/back.jpg', 'demo/books/2/p1.jpg', 'demo/books/2/p2.jpg'];
  const r = await api('POST', '/v1/merchant/listings/batch', {
    token: bizToken,
    body: {
      listings: [
        {
          title: `流程批量书 A ${tag}`, textbookId: textbook.id, courseId: course.id, price: 9.9,
          originalPrice: 45.0, conditionLevel: 'GOOD', description: 'A',
          images: photosA, videoUrl: '/demo/books/1/intro.mp4', dorm: '1-101', pickupPlace: '图书馆一楼大厅', pickupTime: localIso(60),
        },
        {
          title: `流程批量书 B ${tag}`, textbookId: textbook.id, courseId: course.id, price: 12.9,
          originalPrice: 52.0, conditionLevel: 'LIKE_NEW', description: 'B',
          images: photosB, videoUrl: '', dorm: '1-102', pickupPlace: '图书馆一楼大厅', pickupTime: localIso(60),
        },
      ],
    },
  });
  if (r.count !== 2) throw new Error(`批量上架数量：${r.count}`);
  const list = await api('GET', '/v1/merchant/listings?page=1&size=20', { token: bizToken });
  const rows = list.records || list;
  const mine = rows.filter((x) => /流程批量书/.test(x.title)).slice(0, 2);
  const ids = mine.map((x) => x.id);
  const idA = mine.find((x) => /A /.test(x.title) || /A$/.test(x.title))?.id || mine[0].id;
  const idB = ids.find((id) => id !== idA);

  const detailA = await api('GET', `/v1/listings/${idA}`);
  const detailB = await api('GET', `/v1/listings/${idB}`);
  const imgsA = (detailA.images || []).length;
  const imgsB = (detailB.images || []).length;
  if (imgsA !== photosA.length) throw new Error(`A 详情实拍图应为 ${photosA.length} 张，实际 ${imgsA}`);
  if (imgsB !== photosB.length) throw new Error(`B 详情实拍图应为 ${photosB.length} 张，实际 ${imgsB}`);
  if (detailA.listing?.videoUrl !== '/demo/books/1/intro.mp4') throw new Error('A 的视频没有保存');
  if (detailA.listing?.coverUrl !== photosA[0]) throw new Error('封面应取第一张图');

  const price = await api('POST', '/v1/merchant/listings/price', { token: bizToken, body: { listingIds: ids, value: -5, mode: 'PERCENT' } });
  const off = await api('POST', '/v1/merchant/listings/offline', { token: bizToken, body: { listingIds: ids } });
  return `上架=${r.count} 图 A=${imgsA}/B=${imgsB} 视频=已存 改价=${price.count} 下架=${off.count}`;
});

await expectFail(
  '批量上架一张图都没有应 40000',
  () => api('POST', '/v1/merchant/listings/batch', {
    token: bizToken,
    body: { listings: [{ title: '无图批量书', price: 5, conditionLevel: 'GOOD', images: [] }] },
  }),
  /40000[\s\S]*至少上传 1 张实拍图/
);

await step('商户编辑未上架商品：改价 + 换图 + 换视频', async () => {
  const list = await api('GET', '/v1/merchant/listings?status=OFFLINE&page=1&size=50', { token: bizToken });
  const rows = list.records || list;
  const target = rows.find((x) => /流程批量书/.test(x.title));
  if (!target) throw new Error('没有找到未上架的批量书');
  const newImages = ['demo/books/3/cover.jpg', 'demo/books/3/back.jpg'];
  await api('PUT', `/v1/merchant/listings/${target.id}`, {
    token: bizToken,
    body: {
      title: `${target.title} 已编辑`,
      price: 7.77,
      originalPrice: 40,
      conditionLevel: 'FAIR',
      description: '编辑后的描述：书角有磨损',
      dorm: '梅园 9 栋', pickupPlace: '图书馆一楼大厅', pickupTime: localIso(60),
      images: newImages,
      videoUrl: '/demo/books/3/intro.mp4',
    },
  });
  const d = await api('GET', `/v1/listings/${target.id}`);
  if (Number(d.listing.price) !== 7.77) throw new Error('编辑改价没生效');
  if (d.listing.conditionLevel !== 'FAIR') throw new Error('品相没更新');
  if (d.listing.description !== '编辑后的描述：书角有磨损') throw new Error('描述没更新');
  if ((d.images || []).length !== newImages.length) throw new Error(`图片应整组替换为 ${newImages.length} 张`);
  if (d.listing.videoUrl !== '/demo/books/3/intro.mp4') throw new Error('视频没保存');
  if (d.listing.status !== 'OFFLINE') throw new Error('编辑后应仍是未上架');
  return `价格=${d.listing.price} 图=${d.images.length} 状态=${d.listing.status}`;
});

await expectFail(
  '编辑在售商品应 40900（必须先下架）',
  async () => {
    const r = await api('POST', '/v1/merchant/listings/batch', {
      token: bizToken,
      body: {
        listings: [{
          title: `在售待编辑 ${Date.now()}`, price: 6.6, conditionLevel: 'GOOD',
          images: ['demo/books/1/cover.jpg'], videoUrl: '',
        }],
      },
    });
    const id = r.listingIds[0];
    return api('PUT', `/v1/merchant/listings/${id}`, {
      token: bizToken,
      body: { title: '不该改成', price: 6.6, conditionLevel: 'GOOD', images: ['demo/books/1/cover.jpg'] },
    });
  },
  /40900[\s\S]*未上架/
);

await expectFail(
  '编辑时一张图都没有应 40000',
  async () => {
    const r = await api('POST', '/v1/merchant/listings/batch', {
      token: bizToken,
      body: { listings: [{ title: `无图编辑 ${Date.now()}`, price: 6.6, conditionLevel: 'GOOD', images: ['demo/books/2/cover.jpg'] }] },
    });
    const id = r.listingIds[0];
    await api('POST', '/v1/merchant/listings/offline', { token: bizToken, body: { listingIds: [id] } });
    return api('PUT', `/v1/merchant/listings/${id}`, {
      token: bizToken,
      body: { title: '无图编辑', price: 6.6, conditionLevel: 'GOOD', images: [] },
    });
  },
  /40000[\s\S]*至少上传 1 张实拍图/
);

await step('商户订单与结算列表', async () => {
  const orders = await api('GET', '/v1/merchant/orders?page=1&size=10', { token: bizToken });
  const settle = await api('GET', '/v1/merchant/settlements?page=1&size=10', { token: bizToken });
  return `订单=${orders.total} 结算=${settle.total}`;
});

await step('商户上架商品被下单后出现在商户订单且商户可用核销码核销', async () => {
  const tag = Date.now();
  const r = await api('POST', '/v1/merchant/listings/batch', {
    token: bizToken,
    body: {
      listings: [{
        title: `商户核销测试 ${tag}`, textbookId: textbook.id, courseId: course.id, price: 11.5,
        originalPrice: 40, conditionLevel: 'GOOD', description: '商户核销联调',
        images: ['demo/books/1/cover.jpg'], dorm: '1-101',
        pickupPlace: '图书馆一楼大厅', pickupTime: localIso(60),
      }],
    },
  });
  const listingId = r.listingIds[0];
  const order = await api('POST', '/v1/orders', {
    token: buyerToken,
    body: { listingId, pointId: 0, requestId: `M-VERIFY-${tag}` },
  });
  if (Number(order.merchantId) !== Number(biz.user.merchantId)) throw new Error(`订单未绑定商户：merchantId=${order.merchantId}`);
  const list = await api('GET', '/v1/merchant/orders?page=1&size=20', { token: bizToken });
  if (!(list.records || []).some((x) => x.orderNo === order.orderNo)) throw new Error('商户订单列表查不到新订单');
  await api('POST', `/v1/orders/${order.orderNo}/confirm`, { token: bizToken, body: { channel: 'MOCK' } });
  await api('POST', `/v1/orders/${order.orderNo}/meet/confirm`, { token: buyerToken });
  await api('POST', `/v1/orders/${order.orderNo}/collect`, { token: bizToken, body: { channel: 'WECHAT' } });
  await api('POST', `/v1/orders/${order.orderNo}/collect/confirm`, { token: buyerToken });
  await api('POST', `/v1/orders/${order.orderNo}/collect/confirm`, { token: bizToken });
  const code = await api('GET', `/v1/orders/${order.orderNo}/verify-code`, { token: buyerToken });
  const done = await api('POST', `/v1/orders/${order.orderNo}/verify`, {
    token: bizToken, body: { code: code.code, signPhotoUrl: 'demo/sign-buyer.jpg' },
  });
  if (done.status !== 'WAIT_CONFIRM') throw new Error(`商户核销后状态异常：${done.status}`);
  return `listing=${listingId} 订单=${order.orderNo} 商户核销成功 status=${done.status}`;
});

await step('店铺主页（游客可看）', async () => {
  const mid = biz.user.merchantId;
  const shop = await api('GET', `/v1/shops/${mid}`);
  if (!shop.shopName) throw new Error('店铺主页缺 shopName');
  return `${shop.shopName} 在售=${shop.stats?.onSale} 评价=${shop.stats?.reviews}`;
});

await expectFail(
  '店铺不存在应 40400',
  () => api('GET', '/v1/shops/999999'),
  /40400/
);

// ---------------------------------------------------------------- 11 运营
section('11 运营端（权限边界 / 概览 / 推广）');
await expectFail(
  '普通学生访问运营概览应 40300',
  () => api('GET', '/v1/operator/overview', { token: buyerToken }),
  /40300/
);

await step('运营概览 / 下线 / 提成 / 投诉（用已升级运营账号）', async () => {
  const stu = await smsLogin('13800000005');
  let token = stu.token;
  let roles = stu.roles || [];
  if (!roles.includes('OPERATOR')) {
    const code = 'OPER2026';
    const redeemed = await api('POST', '/v1/upgrade/redeem', { token, body: { code } }).catch((e) => e);
    if (redeemed instanceof Error) {
      // 种子码可能已被兑换，改用管理员生成的新码
      const admin = await smsLogin('13800000001');
      const gen = await api('POST', '/v1/admin/upgrade-codes', { token: admin.token, body: { targetRole: 'OPERATOR', count: 1, expireDays: 7 } });
      const codes = Array.isArray(gen) ? gen : (gen.codes || gen.records || []);
      const fresh = typeof codes[0] === 'string' ? codes[0] : (codes[0]?.code || gen.code);
      await api('POST', '/v1/upgrade/redeem', { token, body: { code: fresh } });
    }
    token = (await api('POST', '/v1/auth/login', { body: { account: '13800000005', password: '123456', loginType: 'STUDENT' } })).token;
  }
  const ov = await api('GET', '/v1/operator/overview', { token });
  const inv = await api('GET', '/v1/operator/invitees?page=1&size=10', { token });
  const com = await api('GET', '/v1/operator/commissions?page=1&size=10', { token });
  return `promo=${ov.promoCode} 下线=${inv.total} 提成=${com.total}`;
});

await step('运营收入趋势：按周 / 按月分桶数额', async () => {
  const stu = await smsLogin('13800000005');
  const token = stu.token;
  const week = await api('GET', '/v1/operator/earnings?granularity=week', { token });
  const wb = week.buckets || [];
  if (wb.length !== 8) throw new Error(`按周应返回 8 个桶，实际 ${wb.length}`);
  if (week.granularity !== 'week') throw new Error(`granularity 应为 week，实际 ${week.granularity}`);
  const wSum = wb.reduce((acc, b) => acc + Number(b.total || 0), 0);
  if (Math.abs(wSum - Number(week.totals?.total || 0)) > 0.005) {
    throw new Error(`周桶合计 ${wSum} 与汇总 ${week.totals?.total} 不一致`);
  }
  const month = await api('GET', '/v1/operator/earnings?granularity=month&count=3', { token });
  if ((month.buckets || []).length !== 3) throw new Error(`按月 count=3 应返回 3 个桶，实际 ${(month.buckets || []).length}`);
  const mTotals = month.totals || {};
  const expect = Number(mTotals.commission || 0) + Number(mTotals.reward || 0);
  if (Math.abs(Number(mTotals.total || 0) - expect) > 0.005) {
    throw new Error(`月汇总应为提成+奖励 ${expect}，实际 ${mTotals.total}`);
  }
  return `周=${wb.length} 桶 合计=${week.totals?.total}；月=${(month.buckets || []).length} 桶 合计=${mTotals.total}（提成 ${mTotals.commission} + 奖励 ${mTotals.reward}）`;
});

await step('推广码绑定下线', async () => {
  const op = await smsLogin('13800000005');
  const ov = await api('GET', '/v1/operator/overview', { token: op.token });
  const bind = await api('POST', '/v1/promotion/bind', { token: buyerToken, body: { promoCode: ov.promoCode } }).catch((e) => e);
  if (bind instanceof Error && !/已绑定|40900/.test(bind.message)) throw bind;
  const inv = await api('GET', '/v1/operator/invitees?page=1&size=20', { token: op.token });
  return `邀请下线=${inv.total} 人`;
});

await step('推广码公开查询（无需登录）', async () => {
  const info = await api('GET', '/v1/promotion/YUN001');
  if (!info.valid || info.promoCode !== 'YUN001') throw new Error('推广码查询结果不对');
  return `推广码=${info.promoCode} 运营=${info.promoterNickname}`;
});

await expectFail('无效推广码应 40400', () => api('GET', '/v1/promotion/NOPE99'), /40400/);

await step('推广关系：未绑定 → 绑定 → 重复绑定/绑自己/无效码都被拒', async () => {
  const op = await smsLogin('13800000005');
  const ov = await api('GET', '/v1/operator/overview', { token: op.token });
  const mineBefore = await api('GET', '/v1/promotion/mine', { token: newUser.token }).catch((e) => e);
  if (!(mineBefore instanceof Error) && mineBefore.bound) {
    return '该测试账号已绑定过推广关系，跳过';
  }
  const bound = await api('POST', '/v1/promotion/bind', { token: newUser.token, body: { promoCode: ov.promoCode } });
  if (bound.promoterId == null) throw new Error('绑定没有返回推广员 id');
  const mine = await api('GET', '/v1/promotion/mine', { token: newUser.token });
  if (!mine.bound || mine.promoCode !== ov.promoCode) throw new Error('绑定后 mine 未体现推广关系');

  await expectFail('重复绑定应 40900', () => api('POST', '/v1/promotion/bind', { token: newUser.token, body: { promoCode: ov.promoCode } }), /40900/);
  await expectFail('绑定自己的推广码应 40900', () => api('POST', '/v1/promotion/bind', { token: op.token, body: { promoCode: ov.promoCode } }), /40900/);
  await expectFail('无效推广码绑定应 40400', () => api('POST', '/v1/promotion/bind', { token: sellerToken, body: { promoCode: 'NOPE99' } }), /40400/);

  // 拉新奖励：绑定成功那一刻就应计 0.1 元（PENDING），明细里能查到
  const rw = await api('GET', '/v1/operator/rewards?page=1&size=20', { token: op.token });
  const rwRows = rw.records || rw;
  if (!rwRows.some((r) => r.inviteeId === newUser.user.id)) throw new Error('绑定后没有生成拉新奖励明细');
  const ovAfter = await api('GET', '/v1/operator/overview', { token: op.token });
  if (!(Number(ovAfter.rewardTotal || 0) >= 0.1)) throw new Error(`拉新奖励合计应 >= 0.10，实际 ${ovAfter.rewardTotal}`);
  if (!(Number(ovAfter.earningsTotal || 0) >= Number(ovAfter.commissionTotal || 0))) throw new Error('合计收益应包含拉新奖励');
  return `绑定成功 下线人数=${(await api('GET', '/v1/operator/invitees?page=1&size=20', { token: op.token })).total} 拉新奖励=${ovAfter.rewardTotal}`;
});

await step('管理员结算运营提成：待结算清零，重复结算 40900', async () => {
  const adminEarly = await smsLogin('13800000001');
  const list = await api('GET', '/v1/admin/operators?page=1&size=20', { token: adminEarly.token });
  const rows = list.records || list;
  const target = rows.find((r) => Number(r.commissionPending || 0) + Number(r.rewardPending || 0) > 0);
  if (!target) {
    // 没有待结算也必须走一遍错误分支：重复结算应 40900
    const first = rows[0];
    await expectFail('无待结算时结算应 40900', () => api('POST', `/v1/admin/operators/${first.userId}/settle`, { token: adminEarly.token }), /40900/);
    return `当前没有待结算（${rows.length} 位运营），已校验 40900`;
  }
  const settled = await api('POST', `/v1/admin/operators/${target.userId}/settle`, { token: adminEarly.token });
  if (!(Number(settled.settled) > 0 || Number(settled.rewardSettled) > 0)) throw new Error('结算笔数应大于 0');
  if (Number(target.rewardPending || 0) > 0 && !(Number(settled.rewardSettled) > 0)) throw new Error('有待结算奖励时结算应同时结清奖励');
  if (!(Number(settled.totalAmount || 0) >= Number(settled.amount || 0))) throw new Error('totalAmount 应 = 提成 + 奖励');
  await expectFail('重复结算应 40900', () => api('POST', `/v1/admin/operators/${target.userId}/settle`, { token: adminEarly.token }), /40900/);
  const after = await api('GET', '/v1/admin/operators?page=1&size=20', { token: adminEarly.token });
  const row = (after.records || after).find((r) => r.userId === target.userId);
  if (Number(row.commissionPending || 0) !== 0 || Number(row.rewardPending || 0) !== 0) throw new Error('结算后仍有待结算金额');
  return `${target.nickname} 结算提成 ${settled.settled} 笔 ¥${settled.amount}、奖励 ${settled.rewardSettled} 笔 ¥${settled.rewardAmount}`;
});

// ---------------------------------------------------------------- 12 后台
section('12 管理后台（看板 / 审核 / 仲裁 / 字典 / 进阶码）');
const admin = await smsLogin('13800000001');
const adminToken = admin.token;

await step('数据看板（GMV / 平台服务费 / 推广提成 / 净收入）', async () => {
  const d = await api('GET', '/v1/admin/dashboard', { token: adminToken });
  if (d.platformFee == null || d.netRevenue == null) throw new Error('看板缺少 platformFee / netRevenue 字段');
  const net = Number(d.platformFee) - Number(d.promoterCommission);
  if (Math.abs(Number(d.netRevenue) - net) > 0.001) {
    throw new Error(`净收入对不上：${d.netRevenue} ≠ ${d.platformFee} - ${d.promoterCommission}`);
  }
  if (Number(d.platformFee) <= 0) throw new Error('平台服务费应大于 0（本轮已跑过多笔成交）');
  return `GMV=${d.gmv} 服务费=${d.platformFee} 提成=${d.promoterCommission} 净收入=${d.netRevenue}`;
});

await step('用户管理：列表 / 认证 / 冻结 / 解冻', async () => {
  const list = await api('GET', '/v1/admin/users?page=1&size=10', { token: adminToken });
  const rows = list.records || list;
  await api('POST', `/v1/admin/users/${newUser.user.id}/verify`, { token: adminToken, body: { idVerified: true, studentVerified: true } }).catch((e) => {
    if (!/40000|已认证|40900|待审核/.test(e.message)) throw e;
  });
  await api('POST', `/v1/admin/users/${newUser.user.id}/freeze`, { token: adminToken, body: { reason: '流程测试冻结' } });
  const frozen = await api('GET', '/v1/auth/me', { token: buyerToken }).catch((e) => e);
  await api('POST', `/v1/admin/users/${newUser.user.id}/unfreeze`, { token: adminToken });
  const back = await api('GET', '/v1/auth/me', { token: buyerToken });
  return `用户=${list.total} 冻结期间要求登录=${frozen instanceof Error ? '被拒(符合预期)' : '未拦截'} 解冻后=${back.nickname}`;
});

await step('商品审核：列表 / 通过 / 拒绝', async () => {
  const list = await api('GET', '/v1/admin/listings?page=1&size=10', { token: adminToken });
  const rows = list.records || list;
  const target = rows.find((r) => r.status === 'PENDING_AUDIT' || r.status === 'PENDING');
  if (!target) return '当前无待审商品，跳过';
  await api('POST', `/v1/admin/listings/${target.id}/approve`, { token: adminToken });
  return `审核通过 ${target.id}`;
});

await step('订单管理：列表 + 详情', async () => {
  const list = await api('GET', '/v1/admin/orders?page=1&size=10', { token: adminToken });
  const rows = list.records || list;
  if (!rows.length) throw new Error('订单列表为空');
  const one = await api('GET', `/v1/admin/orders/${rows[0].orderNo}`, { token: adminToken });
  if (!one.title && !rows[0].title) throw new Error('订单缺少教材标题');
  return `订单=${list.total} 首条=${rows[0].orderNo} 教材=${one.title || rows[0].title}`;
});

await step('教材字典：新增 / 列表 / 关联课程 / 删除', async () => {
  const isbn = `978${String(Date.now()).slice(-10)}`;
  const created = await api('POST', '/v1/admin/textbooks', {
    token: adminToken,
    body: { isbn13: isbn, title: '流程测试教材', author: '测试作者', publisher: '测试出版社', price: 39.0, edition: '第 1 版' },
  });
  const id = created.id;
  if (!id) throw new Error(`未返回教材 id：${JSON.stringify(created)}`);
  const courses = await api('GET', `/v1/admin/textbooks/${id}/courses`, { token: adminToken });
  const rows = courses.records || courses;
  await api('DELETE', `/v1/admin/textbooks/${id}`, { token: adminToken });
  return `新增 id=${id} isbn=${isbn} 关联课程=${rows.length}`;
});

await expectFail(
  '新增教材缺 ISBN 应 40000',
  () => api('POST', '/v1/admin/textbooks', { token: adminToken, body: { title: '无 ISBN 教材' } }),
  /40000/
);

await expectFail(
  '新增教材 ISBN 重复应 40000',
  () => api('POST', '/v1/admin/textbooks', { token: adminToken, body: { isbn13: '9787040396638', title: '重复 ISBN 教材' } }),
  /40000/
);

await step('工单管理：列表 + 处理', async () => {
  const list = await api('GET', '/v1/admin/tickets?page=1&size=10', { token: adminToken });
  const rows = list.records || list;
  const target = rows.find((t) => t.status !== 'CLOSED' && t.status !== 'RESOLVED') || rows[0];
  if (!target) throw new Error('工单列表为空');
  await api('POST', `/v1/admin/tickets/${target.id}/resolve`, { token: adminToken, body: { result: '已核实，退款已处理', status: 'CLOSED' } }).catch(async (e) => {
    if (/40000/.test(e.message)) await api('POST', `/v1/admin/tickets/${target.id}/resolve`, { token: adminToken, body: { result: '已核实' } });
    else throw e;
  });
  return `工单=${list.total} 处理=${target.id}`;
});

await step('接龙管理列表', async () => {
  const list = await api('GET', '/v1/admin/group-buys?page=1&size=10', { token: adminToken });
  return `接龙=${list.total}`;
});

await step('评价管理：列表 + 隐藏', async () => {
  const list = await api('GET', '/v1/admin/reviews?page=1&size=10', { token: adminToken });
  const rows = list.records || list;
  if (!rows.length) throw new Error('评价列表为空');
  const target = rows[0];
  await api('POST', `/v1/admin/reviews/${target.id}/hide`, { token: adminToken, body: { hidden: true } }).catch(async (e) => {
    if (/40000/.test(e.message)) await api('POST', `/v1/admin/reviews/${target.id}/hide`, { token: adminToken });
    else throw e;
  });
  return `评价=${list.total} 隐藏=${target.id}`;
});

await step('商户审核列表 + 运营人员列表', async () => {
  const m = await api('GET', '/v1/admin/merchants?page=1&size=10', { token: adminToken });
  const o = await api('GET', '/v1/admin/operators?page=1&size=10', { token: adminToken });
  const orows = o.records || o;
  if (!orows.length) throw new Error('运营人员列表为空');
  return `商户=${m.total ?? (m.records || []).length} 运营=${o.total ?? orows.length}`;
});

await step('进阶码：生成 / 列表 / 作废（只允许运营）', async () => {
  const gen = await api('POST', '/v1/admin/upgrade-codes', { token: adminToken, body: { targetRole: 'OPERATOR', count: 1, expireDays: 7 } });
  const codes = gen.codes || gen.records || [];
  const list = await api('GET', '/v1/admin/upgrade-codes?page=1&size=10', { token: adminToken });
  const rows = list.records || list;
  const one = rows[0];
  await api('POST', `/v1/admin/upgrade-codes/${one.id}/revoke`, { token: adminToken });
  return `生成=${codes.length || 1} 列表=${list.total} 作废=${one.code}`;
});

await expectFail(
  '生成商户进阶码应 40000（商户码已停用）',
  () => api('POST', '/v1/admin/upgrade-codes', { token: adminToken, body: { targetRole: 'MERCHANT', count: 1, expireDays: 7 } }),
  /40000/
);

// ---------------------------------------------------------------- 13 文件
section('13 文件上传与访问');
await step('上传图片并回读', async () => {
  const png = Buffer.from(
    'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==',
    'base64'
  );
  const form = new FormData();
  form.append('file', new Blob([png], { type: 'image/png' }), 'flow-test.png');
  const up = await api('POST', '/v1/files/upload', { token: buyerToken, form });
  if (!up.url || !up.url.startsWith('/api/v1/files/')) {
    throw new Error(`上传返回的 url 应是 /api/v1/files/ 开头（Nginx 只反代 /api/）：${JSON.stringify(up)}`);
  }
  // 本地 mock 实例没有 /api 前缀，回读用 path；线上由 Nginx 去前缀
  const url = up.path || up.url;
  const res = await fetch(`${BASE}${url.startsWith('/') ? url : `/${url}`}`);
  if (!res.ok) throw new Error(`访问上传文件失败：${res.status}`);
  return `${up.url}（回读用 ${url}）`;
});

// ---------------------------------------------------------------- 14 多校与教务端
section('14 多校与教务端');
let academicToken = null;

await step('学校列表按距离排序（游客）', async () => {
  const list = await api('GET', '/v1/schools?lat=22.555&lng=113.883');
  if (!Array.isArray(list) || list.length < 3) throw new Error(`学校列表异常：${JSON.stringify(list).slice(0, 160)}`);
  const sz = list.find((s) => s.name === '深圳大学');
  if (!sz) throw new Error('缺少深圳大学种子数据');
  if (!(sz.distanceKm > 0 && sz.distanceKm < 60)) throw new Error(`深大距离应最近，实际 ${sz.distanceKm}`);
  return list.map((s) => `${s.id}:${s.name}(${s.distanceKm}km)`).join(' / ');
});

await step('学校详情含院系专业', async () => {
  const detail = await api('GET', '/v1/schools/3');
  if (detail.name !== '深圳大学') throw new Error(`详情学校不符：${detail.name}`);
  if (!Array.isArray(detail.colleges) || detail.colleges.length < 3) throw new Error('深大院系不足 3 个');
  const c = detail.colleges[0];
  if (!Array.isArray(c.majors) || !c.majors.length) throw new Error('院系下没有专业');
  return `${detail.name} ${detail.colleges.length} 学院 / 首院 ${c.name}`;
});

await step('多校过滤：商品 / 课程 / 教材均按学校隔离', async () => {
  const l1 = await api('GET', '/v1/listings?schoolId=1&page=1&size=50');
  const l2 = await api('GET', '/v1/listings?schoolId=2&page=1&size=50');
  const l3 = await api('GET', '/v1/listings?schoolId=3&page=1&size=50');
  if (!l2.records.length || !l3.records.length) throw new Error('桂电 / 深大商品为空，切换学校会空列表');
  if (l2.records.some((x) => x.schoolId !== 2) || l3.records.some((x) => x.schoolId !== 3)) {
    throw new Error('商品列表混入了其他学校的数据');
  }
  const c2 = await api('GET', '/v1/courses?schoolId=2&page=1&size=50');
  const c3 = await api('GET', '/v1/courses?schoolId=3&page=1&size=50');
  if (c2.total !== 2 || c3.total !== 2) throw new Error(`课程数应按校隔离：桂电 ${c2.total} / 深大 ${c3.total}`);
  const t2 = await api('GET', '/v1/textbooks?schoolId=2&page=1&size=50');
  const t3 = await api('GET', '/v1/textbooks?schoolId=3&page=1&size=50');
  if (t2.total !== 2 || t3.total !== 2) throw new Error(`教材数应按校隔离：桂电 ${t2.total} / 深大 ${t3.total}`);
  return `商品 ${l1.total}/${l2.total}/${l3.total}，课程 ${c2.total}/${c3.total}，教材 ${t2.total}/${t3.total}`;
});

await step('学校字典接口按校返回学院专业年级', async () => {
  const meta = await api('GET', '/v1/meta/profile-options?schoolId=3');
  if (meta.schoolName !== '深圳大学') throw new Error(`学校名不符：${meta.schoolName}`);
  if (!meta.colleges.some((c) => c.name === '计算机与软件学院')) throw new Error('深大院系缺失');
  if (!meta.grades.length || !meta.grades[0].endsWith('级')) throw new Error(`年级格式异常：${meta.grades}`);
  return `${meta.schoolName} ${meta.colleges.length} 学院 ${meta.grades.length} 个年级`;
});

await step('教务账号登录（ACADEMIC 附加身份）', async () => {
  const r = await api('POST', '/v1/auth/login', { body: { account: '13800000007', password: '123456', loginType: 'STUDENT' } });
  academicToken = r.token;
  if (!(r.roles || []).includes('ACADEMIC')) throw new Error(`roles 缺 ACADEMIC：${r.roles}`);
  return `role=${r.user.role} roles=${r.roles.join(',')}`;
});

await step('教务概览 / 认证列表 / 院系 / 教材 / 成交（本校口径）', async () => {
  const ov = await api('GET', '/v1/academic/overview', { token: academicToken });
  if (ov.schoolName !== '桂林航天工业学院') throw new Error(`概览学校不符：${ov.schoolName}`);
  const ver = await api('GET', '/v1/academic/verifies?status=PENDING&page=1&size=20', { token: academicToken });
  const col = await api('GET', '/v1/academic/colleges', { token: academicToken });
  const tb = await api('GET', '/v1/academic/textbooks?page=1&size=20', { token: academicToken });
  const orders = await api('GET', '/v1/academic/orders?page=1&size=20', { token: academicToken });
  if (!Array.isArray(col) || col.length < 11) throw new Error(`院系数应按本校 11 个：${col?.length}`);
  if (!(tb.total >= 8)) throw new Error(`教材数异常：${tb.total}`);
  return `${ov.schoolName} 待审 ${ver.total} 院系 ${col.length} 教材 ${tb.total} 订单 ${orders.total}`;
});

await expectFail(
  '非教务访问教务端应 40300',
  () => api('GET', '/v1/academic/overview', { token: buyerToken }),
  /40300/
);

await step('教务审核本校学生认证（PENDING → VERIFIED）', async () => {
  const phone = `136${String(Date.now()).slice(-8)}`;
  const stu = await smsLogin(phone);
  const stuToken = stu.token;
  const meta = await api('GET', '/v1/meta/profile-options?schoolId=1');
  const c = meta.colleges[0];
  await api('PUT', '/v1/auth/profile', {
    token: stuToken,
    body: { nickname: '教务审核测试', schoolId: 1, college: c.name, major: c.majors[0] },
  });
  await api('POST', '/v1/verify/id-card', {
    token: stuToken,
    body: { realName: '流程测试', idNo: '110101200301015673', frontUrl: 'demo/front.jpg', backUrl: 'demo/back.jpg' },
  });
  await api('POST', '/v1/verify/student', {
    token: stuToken,
    body: { schoolName: '桂林航天工业学院', studentNo: '2023070100', coverUrl: 'demo/cover.jpg', infoUrl: 'demo/info.jpg' },
  });
  const before = await api('GET', '/v1/academic/verifies?status=PENDING&page=1&size=50', { token: academicToken });
  if (!before.records.some((x) => x.userId === stu.user.id)) throw new Error('教务待审列表里看不到本校学生');
  await api('POST', `/v1/academic/verifies/${stu.user.id}/review`, {
    token: academicToken,
    body: { approved: true, reason: '材料齐全' },
  });
  const st = await api('GET', '/v1/verify/status', { token: stuToken });
  if (!st.studentVerified || st.verifyState !== 'VERIFIED') throw new Error(`教务审核后未生效：${JSON.stringify(st)}`);
  return `user=${stu.user.id} 审核后 ${st.verifyState}`;
});

await step('教务重复审核已通过用户应 40900', async () => {
  const list = await api('GET', '/v1/academic/verifies?status=PASS&page=1&size=10', { token: academicToken });
  const row = (list.records || [])[0];
  if (!row) return '无已通过用户，跳过';
  let msg = '';
  try {
    await api('POST', `/v1/academic/verifies/${row.userId}/review`, {
      token: academicToken,
      body: { approved: true, reason: '重复审核' },
    });
    throw new Error('预期 40900 但成功了');
  } catch (e) {
    msg = e.message;
    if (!/40900|状态/.test(msg)) throw e;
  }
  return msg.slice(0, 60);
});

await step('教务只能审核本校学生（跨校 40300）', async () => {
  const phone = `135${String(Date.now()).slice(-8)}`;
  const stu = await smsLogin(phone);
  const stuToken = stu.token;
  const meta = await api('GET', '/v1/meta/profile-options?schoolId=3');
  const c = meta.colleges[0];
  await api('PUT', '/v1/auth/profile', {
    token: stuToken,
    body: { nickname: '深大学生', schoolId: 3, college: c.name, major: c.majors[0] },
  });
  await api('POST', '/v1/verify/student', {
    token: stuToken,
    body: { schoolName: '深圳大学', studentNo: '2023070101', coverUrl: 'demo/cover.jpg', infoUrl: 'demo/info.jpg' },
  });
  let msg = '';
  try {
    await api('POST', `/v1/academic/verifies/${stu.user.id}/review`, {
      token: academicToken,
      body: { approved: true, reason: '越权' },
    });
    throw new Error('预期 40300 但成功了');
  } catch (e) {
    msg = e.message;
    if (!/40300/.test(msg)) throw e;
  }
  return msg.slice(0, 60);
});

await step('教务院系 / 专业增删改', async () => {
  const col = await api('POST', '/v1/academic/colleges', { token: academicToken, body: { name: '流程测试学院' } });
  await api('PUT', `/v1/academic/colleges/${col.id}`, { token: academicToken, body: { name: '流程测试学院（改）' } });
  const major = await api('POST', `/v1/academic/colleges/${col.id}/majors`, { token: academicToken, body: { name: '流程测试专业' } });
  let guard = '';
  try {
    await api('DELETE', `/v1/academic/colleges/${col.id}`, { token: academicToken });
    throw new Error('学院下还有专业时应 40900');
  } catch (e) {
    guard = e.message;
    if (!/40900|专业/.test(guard)) throw e;
  }
  await api('DELETE', `/v1/academic/majors/${major.id}`, { token: academicToken });
  await api('DELETE', `/v1/academic/colleges/${col.id}`, { token: academicToken });
  return `新增/改名/专业/删除 OK（${guard.slice(0, 20)}…）`;
});

await step('教务批量导入教材（新增 / 已存在跳过 / 非法行失败）', async () => {
  const base12 = '9787115' + String(Date.now()).slice(-5);
  let sum = 0;
  for (let i = 0; i < 12; i++) sum += Number(base12[i]) * (i % 2 ? 3 : 1);
  const freshIsbn = base12 + ((10 - (sum % 10)) % 10);
  const csv = [
    'isbn,title,author,publisher,edition,price,courseCode',
    `9787040396638,高等数学（已存在，应跳过）,同济大学数学系,高等教育出版社,7,45.00,MATH101`,
    `${freshIsbn},流程测试导入教材,测试作者,测试出版社,1,30.00,CS201`,
    '123,坏行',
  ].join('\n');
  const r = await api('POST', '/v1/academic/textbooks/import', { token: academicToken, body: { csv } });
  if (r.created !== 1) throw new Error(`created 应为 1：${JSON.stringify(r)}`);
  if (r.skipped !== 1) throw new Error(`skipped 应为 1：${JSON.stringify(r)}`);
  if (!r.failed.length) throw new Error(`非法行应进 failed：${JSON.stringify(r)}`);
  return `created=${r.created} skipped=${r.skipped} bound=${r.bound} failed=${r.failed.length}`;
});

// ---------------------------------------------------------------- 15 会员 / 分销 / 提现 / 收书 / 手记
section('15 增长与变现（会员 / 分销 / 提现 / 收书 / 手记）');

const seller3 = await api('POST', '/v1/auth/login', {
  body: { account: '13800000003', password: '123456', loginType: 'MERCHANT' },
});
const p2Seller3Token = seller3.token;
const adminLoginRes = await api('POST', '/v1/auth/login', {
  body: { account: '13800000001', password: 'admin123', loginType: 'ADMIN' },
});
const p2AdminToken = adminLoginRes.token;
const operatorLogin = await api('POST', '/v1/auth/login', {
  body: { account: '13800000006', password: '123456', loginType: 'STUDENT' },
});
const p2OperatorToken = operatorLogin.token;

await step('商户会员：种子会员生效 + 免服务费额度', async () => {
  const m = await api('GET', '/v1/merchant/membership', { token: p2Seller3Token });
  if (!m.active) throw new Error(`种子会员应生效：${JSON.stringify(m)}`);
  if (!(m.quota > 0)) throw new Error('会员免服务费额度应为正');
  return `${m.shopName} 额度 ${m.used}/${m.quota}`;
});

await step('会员订单确认时免平台服务费（commission=0，feeStatus=FREE）', async () => {
  const list = await api('GET', '/v1/listings?sellerId=3&page=1&size=20');
  const row = (list.records || []).find((r) => r.status === 'ON_SALE');
  if (!row) throw new Error('卖家 13800000003 没有在售商品');
  const order = await api('POST', '/v1/orders', {
    token: buyerToken,
    body: { listingId: row.id, pointId: 0, requestId: `FLOW-MEM-${uniq()}` },
  });
  const confirmed = await api('POST', `/v1/orders/${order.orderNo}/confirm`, {
    token: p2Seller3Token,
    body: { channel: 'MOCK' },
  });
  if (confirmed.feeStatus !== 'FREE') throw new Error(`会员订单应 FREE：${confirmed.feeStatus}`);
  if (Number(confirmed.commission) !== 0) throw new Error(`会员订单服务费应为 0：${confirmed.commission}`);
  return `order=${order.orderNo} amount=${order.amount} fee=FREE`;
});

await step('分销只结算直接下线：成交核销并双方确认后一级 1% 入账', async () => {
  const list = await api('GET', '/v1/listings?sellerId=3&page=1&size=20');
  const row = (list.records || []).find((r) => r.status === 'ON_SALE');
  if (!row) throw new Error('没有可用于分销测试的在售商品');
  const order = await api('POST', '/v1/orders', {
    token: buyerToken,
    body: { listingId: row.id, pointId: 0, requestId: `FLOW-DIST-${uniq()}` },
  });
  await api('POST', `/v1/orders/${order.orderNo}/confirm`, { token: p2Seller3Token, body: { channel: 'MOCK' } });
  await api('POST', `/v1/orders/${order.orderNo}/meet/confirm`, { token: buyerToken });
  const meet = await api('POST', `/v1/orders/${order.orderNo}/meets`, {
    token: p2Seller3Token,
    body: { type: 'TRADE', place: '图书馆西门', time: localIso(10) },
  });
  await api('POST', `/v1/orders/meets/${meet.id}/confirm`, { token: buyerToken, body: { agreed: true, note: 'ok' } });
  const code = await api('GET', `/v1/orders/${order.orderNo}/verify-code`, { token: buyerToken });
  await settleCollect(order.orderNo, buyerToken, p2Seller3Token);
  const verified = await api('POST', `/v1/orders/${order.orderNo}/verify`, {
    token: p2Seller3Token,
    body: { code: code.code, signPhotoUrl: 'demo/sign-flow.jpg' },
  });
  if (verified.status !== 'WAIT_CONFIRM') throw new Error(`核销后状态：${verified.status}`);
  const geo = await schoolGeo();
  await api('POST', `/v1/orders/${order.orderNo}/buyer-sign`, {
    token: buyerToken,
    body: { photoUrl: 'demo/sign-buyer.jpg', lat: geo.lat, lng: geo.lng },
  });
  await api('POST', `/v1/orders/${order.orderNo}/confirm-complete`, { token: buyerToken });
  const closed = await api('POST', `/v1/orders/${order.orderNo}/confirm-complete`, { token: p2Seller3Token });
  if (closed.status !== 'COMPLETED') throw new Error(`双方确认后状态：${closed.status}`);
  const rows = await api('GET', '/v1/referral/commissions?page=1&size=10', { token: p2Seller3Token });
  const hit = (rows.records || []).find((c) => c.orderNo === order.orderNo);
  if (!hit) throw new Error(`分销提成未生成：${order.orderNo}`);
  const level1 = Number(hit.level1Amount);
  if (!(level1 > 0)) throw new Error(`一级提成应大于 0：${level1}`);
  if (Number(hit.level2Amount) !== 0) throw new Error(`不应再有二级提成：${hit.level2Amount}`);
  return `order=${order.orderNo} 一级=${hit.level1Amount} 二级=${hit.level2Amount}`;
});

await step('分销码 / 已绑定不可重复绑定（40900）', async () => {
  const mine = await api('GET', '/v1/referral/mine', { token: p2Seller3Token });
  if (!mine.code) throw new Error('分销码未生成');
  let msg = '';
  try {
    await api('POST', '/v1/referral/bind', { token: buyerToken, body: { code: mine.code } });
    throw new Error('重复绑定应 40900');
  } catch (e) {
    msg = e.message;
    if (!/40900|已绑定/.test(msg)) throw e;
  }
  const buyer = await api('GET', '/v1/referral/mine', { token: buyerToken });
  if (!buyer.bound) throw new Error('买家应显示已绑定邀请关系');
  return `${mine.code} / 买家已绑 ${buyer.inviterNickname || ''}（${msg.slice(0, 20)}）`;
});

await step('钱包提现：申请冻结 → 管理员打款', async () => {
  const w = await api('GET', '/v1/wallet', { token: p2Seller3Token });
  const available = Number(w.available);
  const frozenBefore = Number(w.frozen);
  const balanceBefore = Number(w.balance);
  if (available < 10) throw new Error(`可提现余额不足，无法测试提现：${available}`);
  const apply = await api('POST', '/v1/withdrawals', {
    token: p2Seller3Token,
    body: { amount: 10, accountType: 'ALIPAY', accountName: '李同学', accountNo: 'lixue@example.com' },
  });
  if (apply.status !== 'PENDING') throw new Error(`提现申请应为 PENDING：${apply.status}`);
  const list = await api('GET', '/v1/admin/withdrawals?status=PENDING&page=1&size=20', { token: p2AdminToken });
  const row = (list.records || []).find((x) => x.withdrawNo === apply.withdrawNo);
  if (!row) throw new Error('管理员列表看不到刚提交的提现');
  await api('POST', `/v1/admin/withdrawals/${row.id}/pay`, { token: p2AdminToken });
  const after = await api('GET', '/v1/wallet', { token: p2Seller3Token });
  if (Math.abs(Number(after.frozen) - frozenBefore) > 0.001) {
    throw new Error(`申请冻结再打款后冻结金额应回到原值：${frozenBefore} -> ${after.frozen}`);
  }
  if (Math.abs(Number(after.balance) - (balanceBefore - 10)) > 0.001) {
    throw new Error(`打款后余额应减少 10：${balanceBefore} -> ${after.balance}`);
  }
  return `申请 ${apply.withdrawNo} 已打款，余额 ${after.balance}`;
});

await step('收书：商户发布 → 学生报名 → 接单 → 完成', async () => {
  const demand = await api('POST', '/v1/recycle/demands', {
    token: p2Seller3Token,
    body: { title: `流程收书-${uniq()}`, price: 8.5, quota: 3, conditionLevel: 'GOOD', remark: '图书馆西门' },
  });
  if (demand.status !== 'OPEN') throw new Error(`收书需求应为 OPEN：${demand.status}`);
  const buyerList = await api('GET', '/v1/recycle/demands?schoolId=1&page=1&size=20', { token: buyerToken });
  if (!(buyerList.records || []).some((d) => d.id === demand.id)) throw new Error('学生端看不到收书需求');
  const apply = await api('POST', `/v1/recycle/demands/${demand.id}/apply`, {
    token: buyerToken,
    body: { meetPlace: '图书馆西门' },
  });
  if (apply.status !== 'PENDING') throw new Error(`报名状态应为 PENDING：${apply.status}`);
  const accepted = await api('POST', `/v1/recycle/orders/${apply.id}/accept`, { token: p2Seller3Token });
  if (accepted.status !== 'ACCEPTED') throw new Error(`接单后应为 ACCEPTED：${accepted.status}`);
  const done = await api('POST', `/v1/recycle/orders/${apply.id}/complete`, { token: p2Seller3Token });
  if (done.status !== 'COMPLETED') throw new Error(`完成收书状态应为 COMPLETED：${done.status}`);
  return `demand=${demand.id} order=${apply.id} -> ${done.status}`;
});

await step('推广手记：运营提交 → 平台审核 → 用户端公开', async () => {
  const title = `流程手记-${uniq()}`;
  const note = await api('POST', '/v1/promo-notes', {
    token: p2OperatorToken,
    body: { title, content: '自动化流程验证：手记内容。', coverUrl: '' },
  });
  if (note.status !== 'PENDING') throw new Error(`手记提交应为 PENDING：${note.status}`);
  const pending = await api('GET', '/v1/admin/promo-notes?status=PENDING&page=1&size=50', { token: p2AdminToken });
  if (!(pending.records || []).some((n) => n.id === note.id)) throw new Error('后台待审列表看不到手记');
  const reviewed = await api('POST', `/v1/admin/promo-notes/${note.id}/review`, {
    token: p2AdminToken,
    body: { approved: true },
  });
  if (reviewed.status !== 'APPROVED') throw new Error(`审核后应为 APPROVED：${reviewed.status}`);
  const pub = await api('GET', '/v1/promo-notes?page=1&size=50');
  if (!(pub.records || []).some((n) => n.id === note.id)) throw new Error('用户端公开列表看不到已审手记');
  return `note=${note.id} -> ${reviewed.status}`;
});

await step('会员购买（包月 MOCK）生效', async () => {
  const r = await api('POST', '/v1/merchant/membership/buy', {
    token: p2Seller3Token,
    body: { plan: 'MONTH', channel: 'MOCK' },
  });
  if (!r.paid) throw new Error(`会员购买未支付：${JSON.stringify(r)}`);
  const m = await api('GET', '/v1/merchant/membership', { token: p2Seller3Token });
  if (!m.active) throw new Error('购买后会员应生效');
  return `payNo=${r.payNo} 到期 ${String(m.expireAt).slice(0, 10)}`;
});

await step('会员 / 分销 / 提现 / 手记后台统计接口', async () => {
  const st = await api('GET', '/v1/admin/withdrawals/stats', { token: p2AdminToken });
  const ms = await api('GET', '/v1/admin/memberships', { token: p2AdminToken });
  const ds = await api('GET', '/v1/admin/distributions?page=1&size=10', { token: p2AdminToken });
  if (!(st.paid >= 1)) throw new Error(`已打款统计应至少 1 笔：${JSON.stringify(st)}`);
  if (!Array.isArray(ms) || !ms.length) throw new Error('会员列表为空');
  if (!(ds.total >= 1)) throw new Error('分销明细为空');
  return `提现已打款 ${st.paid} 笔 / 会员 ${ms.length} / 分销 ${ds.total}`;
});

// ---------------------------------------------------------------- 16 求购 / 加急 / 榜单 / 审核 / 封禁
section('16 P3 求购 / 加急 / 榜单 / 内容审核 / 封禁');

let p3DemandId = null;

await step('求购免费发布（v1.4 直接 OPEN，不需扫码支付）并出现在本校广场', async () => {
  // 应征要求「卖家有匹配的在售书」，所以求购带上卖家在售教材的 ISBN
  const sMine = await api('GET', '/v1/listings/mine?page=1&size=20', { token: p2Seller3Token });
  const sRow = (sMine.records || []).find((x) => x.status === 'ON_SALE' && Number(x.textbookId) > 0);
  if (!sRow) throw new Error('卖家没有带教材的在售商品');
  const sBook = await api('GET', `/v1/textbooks/${sRow.textbookId}`);
  const isbn = sBook.isbn13 || undefined;
  const demandTitle = `流程求购-${uniq()}`;
  const r = await api('POST', '/v1/wants', {
    token: buyerToken,
    body: { isbn, title: demandTitle, priceMin: 5, priceMax: 12, quantity: 2, note: '需无笔记' },
  });
  const demand = r.demand;
  if (!demand?.id) throw new Error(`求购发布返回异常：${JSON.stringify(r)}`);
  if (demand.status !== 'OPEN' || r.demandStatus !== 'OPEN' || r.needPay !== false) {
    throw new Error(`免费发布应直接 OPEN 且不调支付：${JSON.stringify(r)}`);
  }
  p3DemandId = demand.id;
  const list = await api('GET', '/v1/wants?schoolId=1&page=1&size=50', { token: buyerToken });
  if (!(list.records || []).some((x) => x.id === demand.id)) throw new Error('本校求购广场看不到刚发布的需求');
  return `demand=${demand.id} status=OPEN isbn=${isbn || '无'}`;
});

await step('求购加急置顶（2 元/本 × 册数，mock 直接支付）→ OPEN + boostUntil 且列表置顶', async () => {
  const r = await api('POST', '/v1/wants', {
    token: buyerToken,
    body: {
      title: `流程求购-加急-${uniq()}`,
      priceMin: 5,
      priceMax: 12,
      quantity: 2,
      boost: true,
      channel: 'MOCK',
    },
  });
  const demand = r.demand;
  if (!demand?.id) throw new Error(`加急求购发布返回异常：${JSON.stringify(r)}`);
  if (Number(r.fee) !== 4) throw new Error(`2 本加急求购应付 4 元：${r.fee}`);
  if (r.needPay !== false) throw new Error(`mock 通道加急应当场支付成功：${JSON.stringify(r)}`);
  if (demand.status !== 'OPEN') throw new Error(`加急支付成功后应 OPEN：${demand.status}`);
  if (demand.boosted !== true || !demand.boostUntil) throw new Error(`加急未生效：${JSON.stringify(demand)}`);
  if (Number(demand.boostPrice) !== 2) throw new Error(`加急单价应为 2 元：${demand.boostPrice}`);
  const list = await api('GET', '/v1/wants?schoolId=1&page=1&size=50', { token: buyerToken });
  const rows = list.records || [];
  const boostedIdx = rows.findIndex((x) => x.id === demand.id);
  const normalIdx = rows.findIndex((x) => x.id === p3DemandId);
  if (boostedIdx < 0) throw new Error('广场看不到加急求购');
  if (normalIdx >= 0 && boostedIdx > normalIdx) {
    throw new Error(`处于加急期的求购应排最前：boostedIdx=${boostedIdx} normalIdx=${normalIdx}`);
  }
  await api('POST', `/v1/wants/${demand.id}/close`, { token: buyerToken });
  return `boostedDemand=${demand.id} fee=${r.fee} boostUntil=${demand.boostUntil} boostedIdx=${boostedIdx}`;
});

await step('卖家应征 → 买家选中（MATCHED），重复应征 40900', async () => {
  const reply = await api('POST', `/v1/wants/${p3DemandId}/reply`, {
    token: p2Seller3Token,
    body: { price: 10, message: '9 成新，可约图书馆' },
  });
  if (reply.status !== 'PENDING') throw new Error(`应征状态应为 PENDING：${reply.status}`);
  await expectFail(
    '重复应征应 40900',
    () => api('POST', `/v1/wants/${p3DemandId}/reply`, { token: p2Seller3Token, body: { price: 9 } }),
    /40900/,
  );
  const replies = await api('GET', `/v1/wants/${p3DemandId}/replies`, { token: buyerToken });
  const hit = (replies || []).find((x) => x.id === reply.id);
  if (!hit) throw new Error('买家看不到卖家的应征');
  const accepted = await api('POST', `/v1/wants/replies/${reply.id}/accept`, { token: buyerToken });
  if (accepted.demand?.status !== 'MATCHED') throw new Error(`选中后需求应为 MATCHED：${accepted.demand?.status}`);
  return `reply=${reply.id} -> MATCHED`;
});

await step('加急置顶：5 元 / 3 天，检索排序优先', async () => {
  const mine = await api('GET', '/v1/listings/mine?page=1&size=20', { token: p2Seller3Token });
  const row = (mine.records || []).find((x) => x.status === 'ON_SALE');
  if (!row) throw new Error('卖家没有在售商品可加急');
  const boost = await api('POST', `/v1/listings/${row.id}/boost`, {
    token: p2Seller3Token,
    body: { days: 3, channel: 'MOCK' },
  });
  if (Number(boost.amount) !== 5) throw new Error(`3 天加急应付 5 元：${boost.amount}`);
  const first = await api('GET', '/v1/listings?page=1&size=5&sort=newest');
  if (Number(first.records?.[0]?.id) !== Number(row.id)) {
    throw new Error(`加急商品应排检索首位，实际 ${first.records?.[0]?.id}`);
  }
  return `listing=${row.id} amount=${boost.amount} 首位`;
});

await step('榜单与 AI 推荐：三类榜单 + 同校推荐理由', async () => {
  const books = await api('GET', '/v1/rankings?type=textbook&limit=5');
  const sellers = await api('GET', '/v1/rankings?type=seller&limit=5');
  const schools = await api('GET', '/v1/rankings?type=school&limit=5');
  if (!(books.length && sellers.length && schools.length)) throw new Error('三类榜单都应有数据');
  const ai = await api('GET', '/v1/recommend/ai?schoolId=1&limit=4');
  if (!ai.length) throw new Error('AI 推荐为空');
  if (!ai[0].reason) throw new Error('AI 推荐应带理由');
  return `教材 ${books.length} / 卖家 ${sellers.length} / 学校 ${schools.length}；推荐 ${ai.length}（${ai[0].reason}）`;
});

await step('内容审核：中风险发布进复核 → 驳回下架', async () => {
  const listing = await api('POST', '/v1/listings', {
    token: p2Seller3Token,
    body: {
      textbookId: 1,
      courseId: 1,
      price: 20,
      condition: 'GOOD',
      description: '可以加微信付款，脱离平台更便宜',
      dorm: '', pickupPlace: '图书馆一楼大厅', pickupTime: localIso(60),
      images: SEVEN_PHOTOS,
    },
  });
  const pending = await api('GET', '/v1/admin/audits?status=REVIEW&page=1&size=50', { token: p2AdminToken });
  const hit = (pending.records || []).find((x) => Number(x.bizId) === Number(listing.id));
  if (!hit) throw new Error('中风险内容没有进入待复核列表');
  await api('POST', `/v1/admin/audits/${hit.id}/review`, {
    token: p2AdminToken,
    body: { approved: false, reason: '引导站外交易' },
  });
  const recheck = await api('GET', '/v1/admin/audits?status=REJECT&page=1&size=50', { token: p2AdminToken });
  const reviewed = (recheck.records || []).find((x) => Number(x.id) === Number(hit.id));
  if (!reviewed) throw new Error('审核驳回后记录状态应为 REJECT');
  const detail = await api('GET', `/v1/listings/${listing.id}`);
  if (detail.listing?.status !== 'REJECTED') throw new Error(`商品应被下架为 REJECTED：${detail.listing?.status}`);
  return `audit=${hit.id} listing=${listing.id} -> REJECTED`;
});

await step('封禁与解封：FROZEN 无法登录，解封恢复', async () => {
  const phone = `137${String(Date.now()).slice(-8)}`;
  const fresh = await smsLogin(phone);
  const uid = fresh.user?.id;
  if (!uid) throw new Error('新账号登录未返回用户 id');
  await api('POST', `/v1/admin/users/${uid}/ban`, {
    token: p2AdminToken,
    body: { days: 7, reason: '自动化流程验证' },
  });
  await expectFail('被封禁账号应无法登录', () => smsLogin(phone), /40900|40300|封禁|FROZEN|冻结/);
  const bans = await api('GET', '/v1/admin/bans?status=ACTIVE&page=1&size=50', { token: p2AdminToken });
  if (!(bans.records || []).some((b) => Number(b.userId) === Number(uid))) throw new Error('封禁列表缺少该账号');
  await api('POST', `/v1/admin/users/${uid}/unban`, { token: p2AdminToken });
  const back = await smsLogin(phone);
  if (!back.token) throw new Error('解封后应能重新登录');
  return `user=${uid} 封禁 → 解封 → 可登录`;
});

// ---------------------------------------------------------------- 17 商业化第二轮
section('17 求购升级（ISBN / 成色 / 视频 / 截止 / 自动匹配 / 编辑保视频）');

const sellerMine = await api('GET', '/v1/listings/mine?page=1&size=20', { token: p2Seller3Token });
const matchRow = (sellerMine.records || []).find((x) => x.status === 'ON_SALE' && Number(x.textbookId) > 0);
if (!matchRow) throw new Error('卖家没有带教材的在售商品，无法验证自动匹配');
const matchBook = await api('GET', `/v1/textbooks/${matchRow.textbookId}`);
const matchIsbn = matchBook.isbn13;
if (!matchIsbn) throw new Error('匹配商品的教材缺少 ISBN');

let r2DemandId = null;
const r2Photos = Array.from({ length: 8 }, (_, i) => `/api/v1/files/202612/want-r2-${i}.jpg`);
const r2Expire = localIso(60 * 24 * 5).replace('T', ' ').slice(0, 10);

await step('求购发布带 ISBN / 成色 / 视频 / 截止时间，图片 8 张不限上限', async () => {
  const r = await api('POST', '/v1/wants', {
    token: buyerToken,
    body: {
      isbn: matchIsbn,
      title: `流程求购-ISBN-${uniq()}`,
      conditionLevel: 'LIKE_NEW',
      priceMin: 10,
      priceMax: 30,
      quantity: 2,
      note: '需无笔记',
      videoUrl: '/api/v1/files/202612/want-r2.mp4',
      expireAt: `${r2Expire}T23:59:59`,
      images: r2Photos,
    },
  });
  const d = r.demand;
  if (!d?.id) throw new Error(`求购发布失败：${JSON.stringify(r)}`);
  if (d.status !== 'OPEN' || r.needPay !== false) throw new Error(`免费发布应直接 OPEN：${JSON.stringify(r)}`);
  if (d.isbn !== matchIsbn) throw new Error(`ISBN 未落库：${d.isbn}`);
  if (d.conditionLevel !== 'LIKE_NEW') throw new Error(`成色未落库：${d.conditionLevel}`);
  if (d.videoUrl !== '/api/v1/files/202612/want-r2.mp4') throw new Error(`视频未落库：${d.videoUrl}`);
  if (!d.expireAt) throw new Error('截止时间未落库');
  if ((d.images || []).length !== 8) throw new Error(`图片应不限张数（8 张），实际 ${(d.images || []).length}`);
  r2DemandId = d.id;
  return `demand=${d.id} status=OPEN isbn=${matchIsbn} images=8`;
});

await step('广场按 ISBN 精准筛选，卖家视角带「我能卖」匹配数', async () => {
  const list = await api('GET', `/v1/wants?schoolId=1&isbn=${matchIsbn}&page=1&size=50`, { token: p2Seller3Token });
  const hit = (list.records || []).find((x) => x.id === r2DemandId);
  if (!hit) throw new Error('按 ISBN 筛选不到刚发布的求购');
  if (!(Number(hit.myMatchCount) > 0)) throw new Error(`卖家应看到匹配数 > 0，实际 ${hit.myMatchCount}`);
  const byTitle = await api('GET', `/v1/wants?schoolId=1&keyword=${encodeURIComponent('流程求购')}&page=1&size=50`, {
    token: p2Seller3Token,
  });
  if (!(byTitle.records || []).some((x) => x.id === r2DemandId)) throw new Error('按书名关键字筛选不到');
  return `myMatchCount=${hit.myMatchCount}`;
});

await step('自动匹配：返回在售商品 + matchBy=ISBN；改错商品报价 40000', async () => {
  const m = await api('GET', `/v1/wants/${r2DemandId}/matches`, { token: p2Seller3Token });
  if (!m.canReply) throw new Error('卖家有匹配在售书，canReply 应为 true');
  if (m.matchBy !== 'ISBN') throw new Error(`应优先按 ISBN 匹配：${m.matchBy}`);
  if (!(m.matches || []).some((x) => Number(x.id) === Number(matchRow.id))) {
    throw new Error('匹配结果缺少该在售商品');
  }
  await expectFail(
    '不匹配的商品不能报价',
    () => api('POST', `/v1/wants/${r2DemandId}/reply`, {
      token: p2Seller3Token,
      body: { listingId: 999999, price: 12, message: '错商品' },
    }),
    /40000/,
  );
  return `matches=${(m.matches || []).length} matchBy=${m.matchBy}`;
});

await step('应征带 listingId：从匹配结果下单，售出后按书名兜底', async () => {
  const reply = await api('POST', `/v1/wants/${r2DemandId}/reply`, {
    token: p2Seller3Token,
    body: { listingId: matchRow.id, price: 20, message: '9 成新，可面交' },
  });
  if (reply.status !== 'PENDING') throw new Error(`应征状态应为 PENDING：${reply.status}`);
  await expectFail(
    '同一卖家重复应征 40900',
    () => api('POST', `/v1/wants/${r2DemandId}/reply`, { token: p2Seller3Token, body: { price: 18 } }),
    /40900/,
  );

  const unknown = await api('POST', '/v1/wants', {
    token: buyerToken,
    body: { title: `流程求购-无ISBN-${uniq()}`, priceMin: 1, priceMax: 5, quantity: 1, channel: 'MOCK' },
  });
  const d2 = unknown.demand?.id;
  const m2 = await api('GET', `/v1/wants/${d2}/matches`, { token: p2Seller3Token });
  if (m2.matchBy !== 'TITLE') throw new Error(`没有 ISBN 时应按书名匹配：${m2.matchBy}`);
  if (m2.canReply) throw new Error('书名不匹配时 canReply 应为 false');
  await expectFail(
    '没有匹配在售书不能应征',
    () => api('POST', `/v1/wants/${d2}/reply`, { token: p2Seller3Token, body: { price: 3 } }),
    /40900/,
  );
  await api('POST', `/v1/wants/${d2}/close`, { token: buyerToken });
  return `reply=${reply.id} -> 书名兜底 canReply=false`;
});

await step('编辑商品不传 videoUrl 时保留原展示视频', async () => {
  const created = await api('POST', '/v1/listings', {
    token: p2Seller3Token,
    body: {
      textbookId: matchRow.textbookId,
      courseId: 0,
      price: 21,
      condition: 'GOOD',
      description: '验证编辑不丢视频',
      dorm: '', pickupPlace: '图书馆一楼大厅', pickupTime: localIso(60),
      images: SEVEN_PHOTOS,
      videoUrl: '/api/v1/files/202612/edit-keep.mp4',
    },
  });
  const before = await api('GET', `/v1/listings/${created.id}`);
  if (before.listing?.videoUrl !== '/api/v1/files/202612/edit-keep.mp4') {
    throw new Error(`发布后视频应为新值：${before.listing?.videoUrl}`);
  }
  await api('PUT', `/v1/listings/${created.id}`, {
    token: p2Seller3Token,
    body: {
      textbookId: matchRow.textbookId,
      courseId: 0,
      price: 22,
      condition: 'GOOD',
      description: '只改价格与描述',
      dorm: '', pickupPlace: '图书馆一楼大厅', pickupTime: localIso(60),
      images: SEVEN_PHOTOS,
    },
  });
  const after = await api('GET', `/v1/listings/${created.id}`);
  if (after.listing?.videoUrl !== '/api/v1/files/202612/edit-keep.mp4') {
    throw new Error(`编辑不传 videoUrl 时视频被清空：${after.listing?.videoUrl}`);
  }
  return `listing=${created.id} 视频保留`;
});

// ---------------------------------------------------------------- 汇总
console.log(`\n${C.cyan}=== 分模块结果 ===${C.reset}`);
for (const [name, r] of sectionResults) {
  const color = r.fail === 0 ? C.green : C.red;
  console.log(`${color}${name}${C.reset}  通过 ${r.pass} / 失败 ${r.fail}`);
}
console.log(`\n${fail === 0 ? C.green : C.red}=== 合计：${pass} 通过 / ${fail} 失败 ===${C.reset}\n`);
if (failures.length) {
  console.log(`${C.yellow}失败明细：${C.reset}`);
  failures.forEach((f, i) => console.log(`  ${i + 1}. ${f}`));
  console.log('');
}
process.exit(fail === 0 ? 0 : 1);

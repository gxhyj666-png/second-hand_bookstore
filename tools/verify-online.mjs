#!/usr/bin/env node
// 线上主链路只读抽查：部署完成后由 tools/update-server.ps1 自动调用。
// 用法：node tools/verify-online.mjs [BASE_URL]
//   BASE_URL 默认 https://114.55.1.139（sslip.io 域名未备案被阿里云拦截，改走 IP 直连 + Let's Encrypt IP 证书 HTTPS）；本地验证用 http://127.0.0.1:8088
// 原则：只读 —— 不注册、不下单、不改任何业务数据；登录只用种子演示账号拿 token。
// 任何一项失败即退出码 1，便于 CI/部署脚本判断。
const BASE = (process.argv[2] || process.env.BASE_URL || 'https://114.55.1.139').replace(/\/+$/, '');

const results = [];
function pass(name, detail = '') { results.push({ name, ok: true, detail }); }
function fail(name, detail) { results.push({ name, ok: false, detail }); }

async function req(path, opts = {}) {
  const res = await fetch(BASE + path, { ...opts, signal: AbortSignal.timeout(15000) });
  const text = await res.text();
  let json = null;
  try { json = JSON.parse(text); } catch { /* 静态资源等非 JSON */ }
  return { status: res.status, json, text };
}

async function check(name, fn) {
  try { await fn(); } catch (e) { fail(name, e.message); }
}

// 1. 首页与前端入口
await check('site 首页', async () => {
  const r = await req('/');
  if (r.status !== 200) throw new Error('HTTP ' + r.status);
  if (!r.text.includes('id="app"')) throw new Error('首页缺少 #app 挂载点');
  pass('site 首页', 'HTTP 200');
});

let entryPath = null;
await check('前端入口 bundle', async () => {
  const r = await req('/');
  const m = r.text.match(/assets\/index-[A-Za-z0-9_-]+\.js/);
  if (!m) throw new Error('index.html 未找到打包入口');
  entryPath = m[0];
  const js = await req('/' + entryPath);
  if (js.status !== 200 || js.text.length < 1000) throw new Error('入口资源异常 HTTP ' + js.status);
  pass('前端入口 bundle', entryPath + ' ' + js.text.length + 'B');
});

// 2. 游客可读接口
await check('GET /v1/pay/methods', async () => {
  const r = await req('/api/v1/pay/methods');
  if (r.status !== 200 || !r.json || r.json.code !== 0) throw new Error('HTTP ' + r.status + ' ' + (r.text || '').slice(0, 120));
  pass('GET /v1/pay/methods', 'wechat=' + r.json.data.wechat + ' alipay=' + r.json.data.alipay);
});

await check('GET /v1/schools', async () => {
  const r = await req('/api/v1/schools');
  if (r.status !== 200 || !r.json || r.json.code !== 0) throw new Error('HTTP ' + r.status);
  const n = Array.isArray(r.json.data) ? r.json.data.length : 0;
  if (!n) throw new Error('学校列表为空');
  pass('GET /v1/schools', n + ' 所');
});

await check('GET /v1/listings', async () => {
  const r = await req('/api/v1/listings?page=1&size=3');
  if (r.status !== 200 || !r.json || r.json.code !== 0) throw new Error('HTTP ' + r.status);
  const d = r.json.data || {};
  if (!Array.isArray(d.records)) throw new Error('分页结构异常');
  pass('GET /v1/listings', 'total=' + (d.total ?? '?'));
});

// 3. 演示账号登录 + 登录态接口（只读）
let token = null;
await check('演示买家密码登录', async () => {
  const r = await req('/api/v1/auth/login', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ account: '13800000002', password: '123456' }),
  });
  if (r.status !== 200 || !r.json || r.json.code !== 0) throw new Error('HTTP ' + r.status + ' ' + (r.json ? r.json.message : ''));
  token = r.json.data && r.json.data.token;
  if (!token) throw new Error('未返回 token');
  pass('演示买家密码登录', '13800000002');
});

if (token) {
  const auth = { Authorization: 'Bearer ' + token };
  await check('GET /v1/auth/me', async () => {
    const r = await req('/api/v1/auth/me', { headers: auth });
    if (r.status !== 200 || !r.json || r.json.code !== 0) throw new Error('HTTP ' + r.status);
    const u = r.json.data || {};
    if (!u.id && !u.userId) throw new Error('me 未返回用户 id');
    pass('GET /v1/auth/me', (u.nickname || u.phone || u.id) + '');
  });
  await check('GET /v1/auth/pay-accounts', async () => {
    const r = await req('/api/v1/auth/pay-accounts', { headers: auth });
    if (r.status !== 200 || !r.json || r.json.code !== 0) throw new Error('HTTP ' + r.status + ' ' + (r.json ? r.json.message : r.text.slice(0, 100)));
    pass('GET /v1/auth/pay-accounts', 'ok');
  });
  await check('GET /v1/orders', async () => {
    const r = await req('/api/v1/orders?role=buyer&page=1&size=3', { headers: auth });
    if (r.status !== 200 || !r.json || r.json.code !== 0) throw new Error('HTTP ' + r.status);
    const d = r.json.data || {};
    if (!Array.isArray(d.records)) throw new Error('订单分页结构异常');
    pass('GET /v1/orders', 'total=' + (d.total ?? '?'));
  });
}

// 汇总
const failed = results.filter((x) => !x.ok);
for (const r of results) console.log((r.ok ? 'PASS ' : 'FAIL ') + r.name + (r.detail ? '  ' + r.detail : ''));
console.log('VERIFY ' + (results.length - failed.length) + '/' + results.length + ' @ ' + BASE);
if (failed.length) {
  console.error('线上抽查失败：' + failed.map((x) => x.name).join('; '));
  process.exit(1);
}

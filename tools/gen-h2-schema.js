#!/usr/bin/env node
/**
 * 把 db/schema.sql（MySQL 8 DDL）机械转换为 H2 2.x（MODE=MySQL）可执行的开发库 DDL。
 *
 * 转换点：
 *  1. 去掉 DROP/CREATE DATABASE、USE 语句；
 *  2. CREATE TABLE 变成 CREATE TABLE IF NOT EXISTS；
 *  3. 普通 KEY/INDEX 行从建表语句里删除，改成建表之后单独的 CREATE INDEX IF NOT EXISTS
 *     （H2 的索引名是 schema 级唯一的，所以要加表名前缀，否则多张表的 idx_seller 会撞名）；
 *     UNIQUE KEY name (cols) 转成 CONSTRAINT name UNIQUE (cols)；
 *  4. 去掉列内联 COMMENT '...'、ON UPDATE CURRENT_TIMESTAMP；
 *  5. 去掉表尾 ENGINE=... DEFAULT CHARSET=... COMMENT=... 。
 *
 * 用法：node tools/gen-h2-schema.js
 */
const fs = require('fs');
const path = require('path');

const root = path.resolve(__dirname, '..');
const src = path.join(root, 'db', 'schema.sql');
const out = path.join(root, 'server', 'src', 'main', 'resources', 'schema-h2.sql');

const sql = fs.readFileSync(src, 'utf8');

// 注释块保留（H2 支持 -- 注释），只剔除库级语句
const lines = sql.split(/\r?\n/).filter((line) => {
  const t = line.trim();
  if (/^DROP DATABASE/i.test(t)) return false;
  if (/^CREATE DATABASE/i.test(t)) return false;
  if (/^USE\s+/i.test(t)) return false;
  return true;
});

const stripeComment = (s) => s.replace(/COMMENT\s+'(?:[^'\\]|\\.|'')*'/gi, '');

let currentTable = '';
const indexStatements = [];
/**
 * 旧 H2 库可能还没有这些索引列（列由 DataInitializer 迁移补），
 * schema-h2.sql 在迁移之前执行，先 ADD COLUMN IF NOT EXISTS 再建索引才不会启动失败。
 */
const INDEX_PRELUDES = {
  biz_pickup_point_idx_owner: 'ALTER TABLE biz_pickup_point ADD COLUMN IF NOT EXISTS owner_id BIGINT NOT NULL DEFAULT 0;',
  biz_want_demand_idx_want_boost: 'ALTER TABLE biz_want_demand ADD COLUMN IF NOT EXISTS boost_until DATETIME NULL;',
};
const result = lines.map((raw) => {
  let line = raw;
  const t = line.trim();

  const ct = t.match(/^CREATE\s+TABLE\s+(?:IF\s+NOT\s+EXISTS\s+)?`?(\w+)`?/i);
  if (ct) currentTable = ct[1];

  // 表级 KEY / INDEX：从 CREATE TABLE 里删掉，转成建表之后的 CREATE INDEX
  if (/^KEY\s+/i.test(t) || /^INDEX\s+/i.test(t)) {
    const key = t.match(/^(?:KEY|INDEX)\s+(\w+)\s*(\(.*?\))\s*,?$/i);
    if (key) {
      const indexName = `${currentTable}_${key[1]}`;
      if (INDEX_PRELUDES[indexName]) {
        indexStatements.push(INDEX_PRELUDES[indexName]);
      }
      indexStatements.push(`CREATE INDEX IF NOT EXISTS ${indexName} ON ${currentTable} ${key[2]};`);
    }
    return null;
  }

  // UNIQUE KEY name (cols) -> CONSTRAINT <table>_<name> UNIQUE (cols)
  // H2 的约束名在同一 schema 内必须全局唯一，MySQL 里各表可以重名，所以要加表名前缀
  const uk = t.match(/^UNIQUE\s+KEY\s+(\w+)\s*(\(.*?\))\s*,?$/i);
  if (uk) {
    return `    CONSTRAINT ${currentTable}_${uk[1]} UNIQUE ${uk[2]},`;
  }

  line = stripeComment(line);
  line = line.replace(/\s+ON\s+UPDATE\s+CURRENT_TIMESTAMP/gi, '');
  line = line.replace(/^CREATE\s+TABLE\s+(?!IF\s+NOT\s+EXISTS)/i, 'CREATE TABLE IF NOT EXISTS ');

  // 表尾 ENGINE=... 去掉，保留分号
  if (/\)\s*ENGINE\s*=/i.test(line)) {
    line = line.replace(/\)\s*ENGINE\s*=.*$/i, ');');
  }
  return line;
}).filter((l) => l !== null);

let text = result.join('\n');
// 去掉行尾空白与连续空行
text = text.split(/\r?\n/).map((l) => l.replace(/[ \t]+$/, '')).join('\n').replace(/\n{3,}/g, '\n\n');
// 删掉 KEY 行后，最后一个约束/列可能留下尾逗号，H2 不接受 ",)"
text = text.replace(/\s*,\s*\n(\s*\)\s*;)/g, '\n$1');
// "AUTO_INCREMENT ," 这类空格逗号统一成 ","
text = text.replace(/[ \t]+,/g, ',');

// 普通索引单独建：开发库也要有索引，否则 H2 上的慢查询表现和线上 MySQL 完全不是一回事
if (indexStatements.length) {
  text += `\n\n-- -----------------------------------------------------------------------------
-- 普通索引（MySQL 里写在 CREATE TABLE 的 KEY 行，H2 需要单独 CREATE INDEX）
-- -----------------------------------------------------------------------------
${indexStatements.join('\n')}\n`;
}

const header = `-- =============================================================================
-- 同窗书 · H2 开发库 DDL（由 tools/gen-h2-schema.js 从 db/schema.sql 自动生成，请勿手改）
-- 用途 : spring.sql.init 首次启动建表（MODE=MySQL, DATABASE_TO_LOWER=TRUE）
-- =============================================================================

`;
fs.writeFileSync(out, header + text, 'utf8');

// 自检
const tables = (text.match(/CREATE TABLE IF NOT EXISTS\s+(\w+)/gi) || []).length;
const leftovers = (text.match(/ENGINE=|UNIQUE KEY|\bKEY\s+\w+\s*\(|COMMENT\s+'/gi) || []).length;
console.log(`写入 ${path.relative(root, out)}：${tables} 张表，残留需清理片段 ${leftovers} 处`);
if (leftovers > 0) process.exitCode = 1;

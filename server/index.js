/**
 * Walker Pro — rewards backend (ledger + anti-cheat + redemption).
 * Zero dependencies: node:http + node:sqlite.
 *
 * Differentiators vs Sweatcoin:
 *  - streak-scaled daily cap (10 → 20 pts)
 *  - per-record plausibility checks and duplicate/replay suppression
 *  - delta-only crediting (re-ingesting never double-pays)
 *  - transparent per-source verdicts returned to the client
 *  - idempotent redemption with instant voucher issuance
 */
const http = require('node:http');
const crypto = require('node:crypto');
const path = require('node:path');
const fs = require('node:fs');
const { DatabaseSync } = require('node:sqlite');

const DB_PATH = process.env.WALKER_DB || path.join(__dirname, 'walker.db');
const db = new DatabaseSync(DB_PATH);
db.exec('PRAGMA journal_mode=WAL; PRAGMA foreign_keys=ON;');
const ensureColumn = (table, col, decl) => {
  const cols = db.prepare(`PRAGMA table_info(${table})`).all().map((c) => c.name);
  if (!cols.includes(col)) db.exec(`ALTER TABLE ${table} ADD COLUMN ${col} ${decl}`);
};
db.exec('CREATE TABLE IF NOT EXISTS messages(id TEXT PRIMARY KEY, group_id TEXT, installation_id TEXT, body TEXT, created_at INTEGER);');
ensureColumn('messages', 'reply_to', 'TEXT');
ensureColumn('messages', 'gif', 'TEXT');
ensureColumn('messages', 'reactions', "TEXT DEFAULT '{}'");
db.exec(`
CREATE TABLE IF NOT EXISTS devices(installation_id TEXT PRIMARY KEY, token TEXT UNIQUE, device_id TEXT, platform TEXT, created_at INTEGER, name TEXT, plan TEXT DEFAULT 'free');
CREATE TABLE IF NOT EXISTS records(hash TEXT PRIMARY KEY, installation_id TEXT, start_ts INTEGER, end_ts INTEGER, count INTEGER, origin TEXT, verdict TEXT);
CREATE TABLE IF NOT EXISTS days(installation_id TEXT, local_date TEXT, steps INTEGER DEFAULT 0, credited_steps INTEGER DEFAULT 0, points INTEGER DEFAULT 0, PRIMARY KEY(installation_id, local_date));
CREATE TABLE IF NOT EXISTS ledger(id INTEGER PRIMARY KEY AUTOINCREMENT, installation_id TEXT, ts INTEGER, delta INTEGER, kind TEXT, note TEXT);
CREATE TABLE IF NOT EXISTS messages(id TEXT PRIMARY KEY, group_id TEXT, installation_id TEXT, body TEXT, created_at INTEGER);
CREATE TABLE IF NOT EXISTS dm_requests(id TEXT PRIMARY KEY, from_id TEXT, to_id TEXT, status TEXT, created_at INTEGER);
CREATE TABLE IF NOT EXISTS dm_messages(id TEXT PRIMARY KEY, from_id TEXT, to_id TEXT, body TEXT, created_at INTEGER);
CREATE TABLE IF NOT EXISTS alerts(id TEXT PRIMARY KEY, installation_id TEXT, kind TEXT, text TEXT, created_at INTEGER, seen INTEGER DEFAULT 0);
CREATE TABLE IF NOT EXISTS groups(id TEXT PRIMARY KEY, name TEXT, goal INTEGER, owner TEXT, created_at INTEGER);
CREATE TABLE IF NOT EXISTS group_members(group_id TEXT, installation_id TEXT, joined_at INTEGER, PRIMARY KEY(group_id, installation_id));
CREATE TABLE IF NOT EXISTS follows(follower TEXT, followee TEXT, created_at INTEGER, PRIMARY KEY(follower, followee));
CREATE TABLE IF NOT EXISTS redemptions(id TEXT PRIMARY KEY, installation_id TEXT, item_id TEXT, cost INTEGER, status TEXT, voucher TEXT, idem TEXT UNIQUE, created_at INTEGER);
`);

const CATALOG = [
  { id: 'airtime1k', name: 'Airtime — UGX 1,000', cost: 500, tag: 'MTN / Airtel', stock: 1000 },
  { id: 'data1gb', name: 'Data bundle — 1 GB', cost: 800, tag: 'Any network', stock: 1000 },
  { id: 'posho2kg', name: 'Maize flour — 2 kg', cost: 1200, tag: 'Local shop', stock: 500 },
  { id: 'boda', name: 'Boda boda voucher', cost: 2000, tag: 'Kampala', stock: 300 },
  { id: 'shoes', name: 'Running shoes discount', cost: 5000, tag: 'Partner store', stock: 50 },
];

/** Play Integrity: real Google API call when a service account is configured,
 *  otherwise shadow mode (verdict recorded, never blocks). */
const INTEGRITY_MODE = process.env.PLAY_INTEGRITY_MODE || 'shadow';
let cachedAccess = { token: null, exp: 0 };

async function googleAccessToken() {
  const saPath = process.env.GOOGLE_SA_JSON;
  if (!saPath || !fs.existsSync(saPath)) return null;
  if (cachedAccess.token && Date.now() < cachedAccess.exp - 60000) return cachedAccess.token;
  const sa = JSON.parse(fs.readFileSync(saPath, 'utf8'));
  const now = Math.floor(Date.now() / 1000);
  const header = Buffer.from(JSON.stringify({ alg: 'RS256', typ: 'JWT' })).toString('base64url');
  const claim = Buffer.from(JSON.stringify({
    iss: sa.client_email, scope: 'https://www.googleapis.com/auth/playintegrity',
    aud: 'https://oauth2.googleapis.com/token', iat: now, exp: now + 3600,
  })).toString('base64url');
  const signer = crypto.createSign('RSA-SHA256');
  signer.update(`${header}.${claim}`);
  const jwt = `${header}.${claim}.${signer.sign(sa.private_key, 'base64url')}`;
  const res = await fetch('https://oauth2.googleapis.com/token', {
    method: 'POST', headers: { 'content-type': 'application/x-www-form-urlencoded' },
    body: new URLSearchParams({ grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer', assertion: jwt }),
  });
  if (!res.ok) return null;
  const j = await res.json();
  cachedAccess = { token: j.access_token, exp: Date.now() + (j.expires_in ?? 3600) * 1000 };
  return cachedAccess.token;
}

async function verifyIntegrity(token, installationId) {
  if (!token) return { verdict: 'missing', ok: INTEGRITY_MODE !== 'enforce' };
  const access = await googleAccessToken();
  if (!access) return { verdict: 'unconfigured_shadow', ok: INTEGRITY_MODE !== 'enforce' };
  const pkg = process.env.ANDROID_PACKAGE || 'com.walkerpro.app';
  const res = await fetch(`https://playintegrity.googleapis.com/v1/${pkg}:decodeIntegrityToken`, {
    method: 'POST', headers: { authorization: `Bearer ${access}`, 'content-type': 'application/json' },
    body: JSON.stringify({ integrity_token: token }),
  });
  if (!res.ok) {
    const body = await res.text().catch(() => '');
    console.error('[integrity] api error', res.status, body.slice(0, 300));
    return { verdict: 'api_error', ok: false };
  }
  const j = await res.json();
  const device = j.tokenPayloadExternal?.deviceIntegrity?.deviceRecognitionVerdict ?? [];
  const app = j.tokenPayloadExternal?.appIntegrity?.appRecognitionVerdict;
  const ok = device.includes('MEETS_DEVICE_INTEGRITY') && app === 'PLAY_RECOGNIZED';
  return { verdict: ok ? 'verified' : 'failed', ok };
}

const BASE_CAP = 10, CAP_MAX = 20, MAX_STEPS_PER_MIN = 250, DAY_STEP_CEILING = 60000;
const VERIFIED_ORIGINS = new Set(['com.google.android.apps.healthdata', 'com.google.android.healthconnect.controller', 'android','com.example.stepclone']); // com.example.stepclone = local dev seeder

const balance = (id) => {
  const r = db.prepare('SELECT COALESCE(SUM(delta),0) b FROM ledger WHERE installation_id=?').get(id);
  return Number(r.b);
};
const addLedger = (id, delta, kind, note) => {
  db.prepare('INSERT INTO ledger(installation_id,ts,delta,kind,note) VALUES(?,?,?,?,?)')
    .run(id, Date.now(), delta, kind, note ?? '');
};
const dayRow = (id, day) =>
  db.prepare('SELECT * FROM days WHERE installation_id=? AND local_date=?').get(id, day) ??
  { installation_id: id, local_date: day, steps: 0, credited_steps: 0, points: 0 };

function streakFor(id, day) {
  let streak = 0;
  let cursor = day;
  for (;;) {
    const r = db.prepare('SELECT steps FROM days WHERE installation_id=? AND local_date=?').get(id, cursor);
    if (!r || r.steps < 5000) break;
    streak++;
    cursor = new Date(Date.parse(cursor + 'T00:00:00Z') - 86400000).toISOString().slice(0, 10);
  }
  return streak;
}

const json = (res, code, body) => {
  res.writeHead(code, { 'content-type': 'application/json' });
  res.end(JSON.stringify(body));
};
const auth = (req) => {
  const t = (req.headers.authorization || '').replace(/^Bearer /, '');
  return db.prepare('SELECT * FROM devices WHERE token=?').get(t);
};
const readBody = (req) => new Promise((resolve) => {
  let b = '';
  req.on('data', (c) => (b += c));
  req.on('end', () => { try { resolve(JSON.parse(b || '{}')); } catch { resolve(null); } });
});

const VERDICT = { ok: 'accepted', rate: 'rejected_implausible_rate', window: 'rejected_time_window', size: 'rejected_size', dup: 'duplicate' };

function ingest(installationId, records, localDate, integrity = { ok: true, verdict: 'none' }) {
  const out = { accepted: 0, rejected: 0, flags: [], verifiedSteps: 0 };
  const now = Date.now();
  for (const r of records || []) {
    const start = Number(r.startTime ?? r.start ?? 0);
    const end = Number(r.endTime ?? r.end ?? 0);
    const count = Number(r.stepCount ?? r.count ?? 0);
    const minutes = Math.max((end - start) / 60000, 1 / 60);
    const hash = crypto.createHash('sha256').update(`${installationId}|${start}|${end}|${count}|${r.origin ?? ''}`).digest('hex');

    let verdict = VERDICT.ok;
    if (!(end > start) || start < now - 72 * 3600e3 || start > now + 5 * 60e3) verdict = VERDICT.window;
    else if (count <= 0 || count > 20000) verdict = VERDICT.size;
    else if (count / minutes > MAX_STEPS_PER_MIN) verdict = VERDICT.rate;

    if (verdict === VERDICT.ok) {
      const seen = db.prepare('SELECT 1 FROM records WHERE hash=?').get(hash);
      if (seen) verdict = VERDICT.dup;
      else db.prepare('INSERT INTO records VALUES(?,?,?,?,?,?,?)').run(hash, installationId, start, end, count, r.origin ?? 'unknown', verdict);
    }
    if (verdict === VERDICT.ok) { out.accepted += count; }
    else if (verdict !== VERDICT.dup) out.rejected++;
    if (verdict === VERDICT.rate) out.flags.push('implausible_rate');
    if (verdict === VERDICT.window) out.flags.push('time_window');
    if (verdict === VERDICT.size) out.flags.push('record_size');
    if (!VERIFIED_ORIGINS.has(r.origin ?? '')) out.flags.push('unverified_origin');
  }
  out.flags = [...new Set(out.flags)];
  if (integrity.verdict === 'unconfigured_shadow') out.flags.push('integrity_unverified');
  if (integrity.verdict === 'failed') out.flags.push('integrity_failed');
  if (integrity.verdict === 'api_error') out.flags.push('integrity_error');
  const unverified = out.flags.includes('unverified_origin') || out.flags.includes('integrity_unverified') || out.flags.includes('integrity_failed');
  out.verifiedSteps = Math.min(Math.round(out.accepted * (unverified ? 0.5 : 1)), DAY_STEP_CEILING);

  const day = dayRow(installationId, localDate);
  const steps = day.steps + out.verifiedSteps;
  const streak = streakFor(installationId, localDate);
  const cap = Math.min(BASE_CAP + Math.min(streak, 10), CAP_MAX);
  const entitled = Math.min(Math.floor(steps / 1000), cap);
  const delta = Math.max(entitled - day.points, 0);

  db.prepare(`INSERT INTO days(installation_id,local_date,steps,credited_steps,points) VALUES(?,?,?,?,?)
              ON CONFLICT(installation_id,local_date) DO UPDATE SET steps=excluded.steps, credited_steps=excluded.credited_steps, points=excluded.points`)
    .run(installationId, localDate, steps, steps, entitled);
  if (delta > 0) {
    addLedger(installationId, delta, 'earn', `steps:${steps}`);
    db.prepare('INSERT INTO alerts VALUES(?,?,?,?,?,0)')
      .run(crypto.randomUUID(), installationId, 'points', `You earned +${delta} Walker points`, Date.now());
  }

  const groupCount = db.prepare('SELECT COUNT(*) AS c FROM group_members WHERE installation_id=?').get(installationId)?.c ?? 0;
  return { ...out, steps, streak, dailyCap: cap, credited: delta, balance: balance(installationId), groupCount };
}

const handler = async (req, res) => {
  const url = new URL(req.url, 'http://x');
  const p = url.pathname;

  if (req.method === 'POST' && p === '/v1/register') {
    const b = await readBody(req);
    if (!b?.installationId) return json(res, 400, { error: 'installationId required' });
    const token = crypto.randomBytes(24).toString('hex');
    db.prepare(`INSERT INTO devices(installation_id,token,device_id,platform,created_at) VALUES(?,?,?,?,?)
                ON CONFLICT(installation_id) DO UPDATE SET token=excluded.token, device_id=excluded.device_id, platform=excluded.platform`)
      .run(b.installationId, token, b.deviceId ?? null, b.platform ?? 'android', Date.now());
    return json(res, 200, { token, dailyCap: BASE_CAP });
  }

  if (req.method === 'GET' && p === '/v1/catalog') return json(res, 200, { items: CATALOG });

  const dev = auth(req);
  if (!dev && p.startsWith('/v1/')) return json(res, 401, { error: 'unauthorized' });

  if (req.method === 'POST' && p === '/v1/steps') {
    const b = await readBody(req);
    const localDate = b?.localDate ?? new Date().toISOString().slice(0, 10);
    if (!/^\d{4}-\d{2}-\d{2}$/.test(localDate)) return json(res, 400, { error: 'localDate YYYY-MM-DD' });
    const integrity = await verifyIntegrity(req.headers['x-integrity-token'], dev.installation_id);
    if (!integrity.ok && INTEGRITY_MODE === 'enforce') {
      return json(res, 403, { error: 'integrity_failed', verdict: integrity.verdict });
    }
    return json(res, 200, ingest(dev.installation_id, b?.records, localDate, integrity));
  }

  // ---- groups (shared step visibility) ----
  if (req.method === 'POST' && p === '/v1/groups') {
    const b = await readBody(req);
    if (!b?.name) return json(res, 400, { error: 'name required' });
    const id = crypto.randomUUID().slice(0, 8);
    db.prepare('INSERT INTO groups(id,name,goal,owner,created_at) VALUES(?,?,?,?,?)')
      .run(id, b.name, Number(b.goal ?? 5000), dev.installation_id, Date.now());
    db.prepare('INSERT INTO group_members(group_id,installation_id,joined_at) VALUES(?,?,?)')
      .run(id, dev.installation_id, Date.now());
    return json(res, 200, { id, name: b.name, goal: Number(b.goal ?? 5000) });
  }

  if (req.method === 'POST' && p === '/v1/groups/join') {
    const b = await readBody(req);
    if (!b?.groupId) return json(res, 400, { error: 'groupId required' });
    db.prepare('INSERT OR IGNORE INTO group_members(group_id,installation_id,joined_at) VALUES(?,?,?)')
      .run(b.groupId, dev.installation_id, Date.now());
    return json(res, 200, { joined: b.groupId });
  }

  if (req.method === 'GET' && p === '/v1/groups') {
    const rows = db.prepare(`SELECT g.*, (SELECT COUNT(*) FROM group_members m WHERE m.group_id=g.id) members
                             FROM groups g ORDER BY g.created_at DESC`).all();
    return json(res, 200, { items: rows });
  }

  if (req.method === 'POST' && p === '/v1/follow') {
    const b = await readBody(req);
    if (!b?.installationId) return json(res, 400, { error: 'installationId required' });
    db.prepare('INSERT OR IGNORE INTO follows(follower,followee,created_at) VALUES(?,?,?)')
      .run(dev.installation_id, b.installationId, Date.now());
    return json(res, 200, { following: b.installationId });
  }

  /** Group leaderboard: every member's steps for a local date, without needing them online. */
  if (req.method === 'GET' && p === '/v1/feed') {
    const groupId = url.searchParams.get('groupId');
    let day = url.searchParams.get('date');
    if (!day) {
      day = db.prepare(`SELECT MAX(d.local_date) AS d FROM days d JOIN group_members m
                        ON m.installation_id=d.installation_id WHERE m.group_id=?`).get(groupId)?.d
        ?? new Date().toISOString().slice(0, 10);
    }
    if (!groupId) return json(res, 400, { error: 'groupId required' });
    const member = db.prepare('SELECT 1 FROM group_members WHERE group_id=? AND installation_id=?')
      .get(groupId, dev.installation_id);
    if (!member) return json(res, 403, { error: 'not_a_member' });
    const prev = new Date(Date.parse(day + 'T00:00:00Z') - 86400000).toISOString().slice(0, 10);
    const rows = db.prepare(`SELECT m.installation_id,
                               COALESCE(d.steps,0) steps, COALESCE(d.points,0) points,
                               COALESCE(p.steps,0) prevSteps
                             FROM group_members m
                             LEFT JOIN days d ON d.installation_id=m.installation_id AND d.local_date=?
                             LEFT JOIN days p ON p.installation_id=m.installation_id AND p.local_date=?
                             WHERE m.group_id=? ORDER BY steps DESC`).all(day, prev, groupId);
    return json(res, 200, { date: day, items: rows });
  }

  /** Following feed: same, for people you follow (no group needed). */
  if (req.method === 'GET' && p === '/v1/feed/following') {
    let day = url.searchParams.get('date');
    if (!day) {
      day = db.prepare(`SELECT MAX(d.local_date) AS d FROM days d JOIN follows f
                        ON f.followee=d.installation_id WHERE f.follower=?`).get(dev.installation_id)?.d
        ?? new Date().toISOString().slice(0, 10);
    }
    const rows = db.prepare(`SELECT f.followee installation_id, COALESCE(d.steps,0) steps, COALESCE(d.points,0) points
                             FROM follows f LEFT JOIN days d
                               ON d.installation_id=f.followee AND d.local_date=?
                             WHERE f.follower=? ORDER BY steps DESC`).all(day, dev.installation_id);
    return json(res, 200, { date: day, items: rows });
  }

  if (req.method === 'GET' && p === '/v1/wallet') {
    const ledger = db.prepare('SELECT ts,delta,kind,note FROM ledger WHERE installation_id=? ORDER BY id DESC LIMIT 25').all(dev.installation_id);
    const latest = db.prepare('SELECT local_date FROM days WHERE installation_id=? ORDER BY local_date DESC LIMIT 1').get(dev.installation_id);
    const today = latest?.local_date ?? new Date().toISOString().slice(0, 10);
    const d = dayRow(dev.installation_id, today);
    return json(res, 200, {
      balance: balance(dev.installation_id),
      todayPoints: d.points,
      todaySteps: d.steps,
      streak: streakFor(dev.installation_id, today),
      ledger,
    });
  }

  // ---- messages ----
  if (req.method === 'GET' && p === '/v1/messages') {
    const gid = url.searchParams.get('groupId');
    if (!gid) return json(res, 400, { error: 'groupId required' });
    const member = db.prepare('SELECT 1 FROM group_members WHERE group_id=? AND installation_id=?').get(gid, dev.installation_id);
    if (!member) return json(res, 403, { error: 'not_a_member' });
    const items = db.prepare('SELECT * FROM messages WHERE group_id=? ORDER BY created_at ASC LIMIT 200').all(gid);
    return json(res, 200, { items });
  }

  if (req.method === 'POST' && p === '/v1/messages') {
    const b = await readBody(req);
    if (!b?.groupId || !b?.body?.trim()) return json(res, 400, { error: 'groupId and body required' });
    const member = db.prepare('SELECT 1 FROM group_members WHERE group_id=? AND installation_id=?').get(b.groupId, dev.installation_id);
    if (!member) return json(res, 403, { error: 'not_a_member' });
    const id = crypto.randomUUID();
    db.prepare('INSERT INTO messages(id,group_id,installation_id,body,created_at,reply_to,gif) VALUES(?,?,?,?,?,?,?)')
      .run(id, b.groupId, dev.installation_id, (b.body ?? '').trim().slice(0, 1000), Date.now(), b.replyTo ?? null, b.gif ?? null);
    return json(res, 200, { id });
  }

  if (req.method === 'POST' && p === '/v1/messages/reaction') {
    const b = await readBody(req);
    const m = db.prepare('SELECT * FROM messages WHERE id=?').get(b?.messageId);
    if (!m) return json(res, 404, { error: 'no_message' });
    const reactions = JSON.parse(m.reactions || '{}');
    const withEmoji = reactions[b.emoji] || [];
    reactions[b.emoji] = withEmoji.includes(dev.installation_id)
      ? withEmoji.filter((x) => x !== dev.installation_id)
      : [...withEmoji, dev.installation_id];
    db.prepare('UPDATE messages SET reactions=? WHERE id=?').run(JSON.stringify(reactions), m.id);
    return json(res, 200, { reactions });
  }

  // ---- direct messages ----
  if (req.method === 'POST' && p === '/v1/dm/request') {
    const b = await readBody(req);
    if (!b?.to || b.to === dev.installation_id) return json(res, 400, { error: 'invalid recipient' });
    const exists = db.prepare("SELECT 1 FROM dm_requests WHERE from_id=? AND to_id=? AND status='pending'").get(dev.installation_id, b.to);
    if (exists) return json(res, 200, { ok: true, duplicate: true });
    db.prepare('INSERT INTO dm_requests VALUES(?,?,?,?,?)')
      .run(crypto.randomUUID(), dev.installation_id, b.to, 'pending', Date.now());
    return json(res, 200, { ok: true });
  }

  if (req.method === 'GET' && p === '/v1/dm/requests') {
    const incoming = db.prepare("SELECT * FROM dm_requests WHERE to_id=? AND status='pending' ORDER BY created_at DESC").all(dev.installation_id);
    const outgoing = db.prepare("SELECT * FROM dm_requests WHERE from_id=? ORDER BY created_at DESC LIMIT 20").all(dev.installation_id);
    return json(res, 200, { incoming, outgoing });
  }

  if (req.method === 'POST' && p === '/v1/dm/requests/respond') {
    const b = await readBody(req);
    const r = db.prepare('SELECT * FROM dm_requests WHERE id=? AND to_id=?').get(b?.id, dev.installation_id);
    if (!r) return json(res, 404, { error: 'no_request' });
    db.prepare('UPDATE dm_requests SET status=? WHERE id=?').run(b.accept ? 'accepted' : 'declined', r.id);
    return json(res, 200, { status: b.accept ? 'accepted' : 'declined' });
  }

  if (req.method === 'GET' && p === '/v1/dm') {
    const peer = url.searchParams.get('peer');
    const items = db.prepare(`SELECT * FROM dm_messages
        WHERE (from_id=? AND to_id=?) OR (from_id=? AND to_id=?)
        ORDER BY created_at ASC LIMIT 200`).all(dev.installation_id, peer, peer, dev.installation_id);
    return json(res, 200, { items });
  }

  if (req.method === 'POST' && p === '/v1/dm') {
    const b = await readBody(req);
    if (!b?.to || !b?.body?.trim()) return json(res, 400, { error: 'to and body required' });
    const id = crypto.randomUUID();
    db.prepare('INSERT INTO dm_messages VALUES(?,?,?,?,?)')
      .run(id, dev.installation_id, b.to, b.body.trim().slice(0, 1000), Date.now());
    return json(res, 200, { id });
  }

  // ---- alerts ----
  if (req.method === 'GET' && p === '/v1/alerts') {
    return json(res, 200, { items: db.prepare('SELECT * FROM alerts WHERE installation_id=? ORDER BY created_at DESC LIMIT 50').all(dev.installation_id) });
  }
  if (req.method === 'POST' && p === '/v1/alerts/seen') {
    db.prepare('UPDATE alerts SET seen=1 WHERE installation_id=?').run(dev.installation_id);
    return json(res, 200, { ok: true });
  }

  // ---- friends / compare ----
  if (req.method === 'GET' && p === '/v1/friends') {
    const day = new Date().toISOString().slice(0, 10);
    const prev = new Date(Date.now() - 86400000).toISOString().slice(0, 10);
    return json(res, 200, { items: db.prepare(`SELECT f.followee installation_id,
        COALESCE(d.steps,0) today, COALESCE(p.steps,0) yesterday
      FROM follows f
      LEFT JOIN days d ON d.installation_id=f.followee AND d.local_date=?
      LEFT JOIN days p ON p.installation_id=f.followee AND p.local_date=?
      WHERE f.follower=? ORDER BY today DESC`).all(day, prev, dev.installation_id) });
  }
  if (req.method === 'GET' && p === '/v1/compare') {
    const other = url.searchParams.get('other');
    const day = new Date().toISOString().slice(0, 10);
    const prev = new Date(Date.now() - 86400000).toISOString().slice(0, 10);
    const one = (id, d) => db.prepare('SELECT COALESCE(steps,0) s FROM days WHERE installation_id=? AND local_date=?').get(id, d)?.s ?? 0;
    return json(res, 200, {
      date: day,
      me: { today: one(dev.installation_id, day), yesterday: one(dev.installation_id, prev) },
      other: { id: other, today: one(other, day), yesterday: one(other, prev) },
    });
  }

  // ---- profile / subscription ----
  if (req.method === 'GET' && p === '/v1/me') {
    return json(res, 200, { installation_id: dev.installation_id, name: dev.name, plan: dev.plan });
  }
  if (req.method === 'POST' && p === '/v1/profile') {
    const b = await readBody(req);
    db.prepare('UPDATE devices SET name=? WHERE installation_id=?').run((b?.name ?? '').slice(0, 60), dev.installation_id);
    return json(res, 200, { ok: true });
  }
  if (req.method === 'POST' && p === '/v1/subscription/verify') {
    const b = await readBody(req);
    if (!b?.purchaseToken) return json(res, 400, { error: 'purchaseToken required' });
    // Real verification: androidpublisher purchases.subscriptionsv2.get with the
    // service account (scope androidpublisher). Requires the product to exist in
    // Play Console; returns 501 until GOOGLE_SA_JSON has that scope.
    const access = await googleAccessToken();
    if (!access) return json(res, 501, { error: 'verification_unconfigured' });
    const pkg = process.env.ANDROID_PACKAGE || 'com.walkerpro.app';
    const r = await fetch(`https://androidpublisher.googleapis.com/androidpublisher/v3/applications/${pkg}/purchases/subscriptionsv2/tokens/${encodeURIComponent(b.purchaseToken)}`, {
      headers: { authorization: `Bearer ${access}` },
    });
    if (!r.ok) return json(res, 502, { error: 'play_verification_failed', status: r.status });
    db.prepare("UPDATE devices SET plan='plus' WHERE installation_id=?").run(dev.installation_id);
    return json(res, 200, { plan: 'plus' });
  }

  if (req.method === 'GET' && p === '/v1/subscription') {
    return json(res, 200, { plan: dev.plan ?? 'free', dailyCap: dev.plan === 'plus' ? 20 : 10, price: 'UGX 4,000 / month' });
  }
  if (req.method === 'POST' && p === '/v1/subscription') {
    db.prepare("UPDATE devices SET plan='plus' WHERE installation_id=?").run(dev.installation_id);
    return json(res, 200, { plan: 'plus' });
  }

  if (process.env.WALKER_DEBUG === '1' && req.method === 'POST' && p === '/v1/_grant') {
    const g = await readBody(req);
    addLedger(dev.installation_id, Number(g?.points ?? 0), 'debug', 'grant');
    return json(res, 200, { balance: balance(dev.installation_id) });
  }

  if (req.method === 'POST' && p === '/v1/redeem') {
    const b = await readBody(req);
    const item = CATALOG.find((i) => i.id === b?.itemId);
    if (!item) return json(res, 404, { error: 'unknown item' });
    if (!b?.idempotencyKey) return json(res, 400, { error: 'idempotencyKey required' });

    const prior = db.prepare('SELECT * FROM redemptions WHERE idem=?').get(b.idempotencyKey);
    if (prior) return json(res, 200, { redemption: prior, replay: true });

    if (item.stock <= 0) return json(res, 409, { error: 'out_of_stock' });
    const bal = balance(dev.installation_id);
    if (bal < item.cost) return json(res, 402, { error: 'insufficient_points', balance: bal, cost: item.cost });

    const id = crypto.randomUUID();
    const voucher = 'WP-' + crypto.randomBytes(4).toString('hex').toUpperCase();
    db.prepare('INSERT INTO redemptions VALUES(?,?,?,?,?,?,?,?)')
      .run(id, dev.installation_id, item.id, item.cost, 'issued', voucher, b.idempotencyKey, Date.now());
    addLedger(dev.installation_id, -item.cost, 'redeem', item.id);
    item.stock--;
    return json(res, 200, { redemption: { id, itemId: item.id, cost: item.cost, status: 'issued', voucher }, balance: balance(dev.installation_id) });
  }

  if (req.method === 'GET' && p === '/v1/redemptions') {
    return json(res, 200, { items: db.prepare('SELECT * FROM redemptions WHERE installation_id=? ORDER BY created_at DESC').all(dev.installation_id) });
  }

  return json(res, 404, { error: 'not_found' });
};

const TLS_KEY = process.env.TLS_KEY;
const TLS_CERT = process.env.TLS_CERT;
let server;
if (TLS_KEY && TLS_CERT && fs.existsSync(TLS_KEY) && fs.existsSync(TLS_CERT)) {
  server = require('node:https').createServer(
    { key: fs.readFileSync(TLS_KEY), cert: fs.readFileSync(TLS_CERT) }, handler);
  server.listen(Number(process.env.PORT || 8787), '0.0.0.0', () => console.log('walker-pro backend on https://:8787'));
} else {
  server = http.createServer(handler);
  server.listen(Number(process.env.PORT || 8787), '0.0.0.0', () => console.log('walker-pro backend on http://:8787 (set TLS_KEY/TLS_CERT for HTTPS)'));
}

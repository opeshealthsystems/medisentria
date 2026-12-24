// A small stand-in for the demonstration: its synthetic sign-in and the few addresses the app uses. Invented data, in memory, this computer only.
// It serves the exported app too, like dev/preview.mjs, but never contacts the live demonstration.
// The replies follow dev/synthetic-idp.mjs (sign-in) and SurveillanceService/FoundationExceptions (reports and refusals).
import http from 'node:http';
import crypto from 'node:crypto';
import { readFile } from 'node:fs/promises';
import path from 'node:path';

const RETURN_TO = 'https://demo.medisentria.com/sign-in';
const TYPES = { '.html': 'text/html', '.js': 'text/javascript', '.css': 'text/css', '.png': 'image/png', '.ttf': 'font/ttf', '.ico': 'image/x-icon', '.json': 'application/json' };
const READ = ['surveillance.cases.read', 'surveillance.cases.report.read', 'surveillance.notifications.read'];
export const PEOPLE = {
  'officer.synthetic': { roles: ['surveillance_officer'], capabilities: [...READ, 'surveillance.cases.ingest'] },
  'facility1.synthetic': { roles: ['facility_admin', 'surveillance_officer', 'pharmacist'], capabilities: [...READ, 'surveillance.cases.ingest'] },
  'district.synthetic': { roles: ['district_officer'], capabilities: READ },
};
const uuid = (n) => `00000000-0000-4000-8000-${String(n).padStart(12, '0')}`;
const CODES = ['A00', 'B50', 'B05'];
const STATES = [['CANDIDATE', null], ['CLASSIFIED', 'CONFIRMED'], ['CLASSIFIED', 'SUSPECTED'], ['QUARANTINED', null]];

function seed() {
  const signals = Array.from({ length: 45 }, (_, i) => {
    const at = new Date(Date.now() - (i + 1) * 3600_000).toISOString(), [state, classification] = STATES[i % 4];
    return { signalId: uuid(i + 1), evidenceRef: `demo:register-${i + 1}`, sourceVersion: 'v1', patientLink: `link:demo-${i + 1}`, codeSystem: 'ICD-10-WHO', codeVersion: '2019', conditionCode: CODES[i % 3], eventTime: at, state, classification, ingestedBy: 'officer.synthetic', ingestedAt: at, notificationState: i === 1 ? 'SENT' : null, onsetDate: null };
  });
  const notifications = [
    { notificationId: uuid(901), signalId: uuid(2), recipientRef: 'authority:demo-1', deadline: new Date(Date.now() - 7200_000).toISOString(), state: 'SENT', overdue: true, receiptRef: null },
    { notificationId: uuid(902), signalId: uuid(3), recipientRef: 'authority:demo-2', deadline: new Date(Date.now() + 7200_000).toISOString(), state: 'ACKNOWLEDGED', overdue: false, receiptRef: 'receipt:demo-2' },
  ];
  const policies = [...CODES.map((c, i) => ({ policyId: uuid(800 + i), codeSystem: 'ICD-10-WHO', codeVersion: '2019', diseaseCode: c, notifyWithinHours: 24, effective: true })),
    { policyId: uuid(810), codeSystem: 'ICD-10-WHO', codeVersion: '2019', diseaseCode: 'A80', notifyWithinHours: 24, effective: false }];
  const report = { signalsPendingClassification: 12, quarantined: 11, classified: 22, notificationsAcknowledgedOnTime: 7, notificationsAwaitingReceipt: 1, notificationsOverdue: 3, notificationsEscalated: 0 };
  return { signals, notifications, policies, report };
}

export async function startMock({ root, port }) {
  const data = seed(), codes = new Map(), tokens = new Map(), asked = [];
  /** What a test may change: how sign-in and the server misbehave. */
  const ways = { wrongState: false, endSessions: false, loseReply: false, refuseReports: null };
  const server = http.createServer(async (req, res) => {
    const url = new URL(req.url, `http://127.0.0.1:${port}`), at = url.pathname;
    const send = (status, body, headers = {}) => { res.writeHead(status, { 'content-type': 'application/json', connection: 'close', ...headers }); res.end(JSON.stringify(body)); };
    try {
      const parts = []; for await (const c of req) parts.push(c);
      const raw = Buffer.concat(parts).toString();
      if (/^\/(api|synthetic)\//.test(at)) asked.push({ method: req.method, path: at, query: url.searchParams, body: raw });

      if (req.method === 'POST' && at === '/synthetic/authorize') {
        const f = new URLSearchParams(raw);
        if (!PEOPLE[f.get('user')] || f.get('redirect_uri') !== RETURN_TO || !f.get('code_challenge') || !f.get('state')) return send(400, { error: 'invalid_request' });
        const code = crypto.randomBytes(24).toString('base64url');
        codes.set(code, { person: f.get('user'), challenge: f.get('code_challenge') });
        res.writeHead(302, { location: `/sign-in?${new URLSearchParams({ code, state: ways.wrongState ? 'someone-elses-sign-in' : f.get('state') })}`, connection: 'close' }); return res.end();
      }
      if (req.method === 'POST' && at === '/synthetic/token') {
        const f = new URLSearchParams(raw), entry = codes.get(f.get('code')); codes.delete(f.get('code'));
        const proof = crypto.createHash('sha256').update(f.get('code_verifier') ?? '').digest('base64url');
        if (!entry || proof !== entry.challenge || f.get('client_id') !== 'medisentria-web' || f.get('redirect_uri') !== RETURN_TO || f.get('grant_type') !== 'authorization_code') return send(400, { error: 'invalid_grant' });
        const token = crypto.randomBytes(16).toString('hex'); tokens.set(token, entry.person);
        return send(200, { access_token: token, token_type: 'Bearer', expires_in: 1800 });
      }
      if (at.startsWith('/api/v1/')) {
        const person = tokens.get((req.headers.authorization ?? '').replace(/^Bearer /, ''));
        if (!person || ways.endSessions) return send(401, { error: 'UNAUTHENTICATED' });
        const may = (what) => PEOPLE[person].capabilities.includes(what), no = () => send(403, { error: 'FORBIDDEN', reason: 'CAPABILITY_NOT_GRANTED' });
        const page = (rows) => {
          const from = Number(url.searchParams.get('cursor') ?? 0), size = Number(url.searchParams.get('limit') ?? 200);
          return send(200, rows.slice(from, from + size), from + size < rows.length ? { 'X-Next-Cursor': String(from + size) } : {});
        };
        const route = `${req.method} ${at.slice('/api/v1'.length)}`;
        if (route === 'GET /foundation/access/me') return send(200, { subject: person, ...PEOPLE[person] });
        if (route === 'GET /surveillance/report') return may('surveillance.cases.report.read') ? send(200, data.report) : no();
        if (route === 'GET /surveillance/policies') return page(data.policies);
        if (route === 'GET /surveillance/notifications') return may('surveillance.notifications.read') ? page(data.notifications) : no();
        if (route === 'GET /surveillance/signals') return may('surveillance.cases.read') ? page(data.signals) : no();
        if (route.startsWith('GET /surveillance/signals/')) { const x = data.signals.find((s) => s.signalId === at.split('/').pop()); return x ? send(200, x) : send(404, { error: 'NOT_FOUND' }); }
        if (route === 'POST /surveillance/signals') {
          if (!may('surveillance.cases.ingest')) return no();
          if (ways.refuseReports) return send(ways.refuseReports.status, { error: 'REJECTED', reason: ways.refuseReports.reason });
          const c = JSON.parse(raw), same = data.signals.find((s) => s.signalId === c.signalId);
          if (same && Object.keys(c).some((k) => same[k] !== c[k])) return send(409, { error: 'CONFLICT', reason: 'REQUEST_ID_REUSED' });
          if (!same && data.signals.some((s) => s.evidenceRef === c.evidenceRef && s.sourceVersion === c.sourceVersion)) return send(409, { error: 'CONFLICT', reason: 'DUPLICATE_EVIDENCE' });
          const made = same ?? { ...c, state: 'CANDIDATE', classification: null, ingestedBy: person, ingestedAt: new Date().toISOString(), notificationState: null };
          if (!same) data.signals.unshift(made);
          if (ways.loseReply) return req.socket.destroy(); // the report arrived, but the phone never hears so
          return send(200, made);
        }
        return send(404, { error: 'NOT_FOUND' });
      }
      const file = path.join(root, path.normalize(decodeURIComponent(at)));
      const wanted = file.startsWith(root + path.sep) && path.extname(file) ? file : path.join(root, 'index.html');
      const body = await readFile(wanted);
      res.writeHead(200, { 'content-type': TYPES[path.extname(wanted)] ?? 'application/octet-stream' }); res.end(body);
    } catch (e) { if (!res.headersSent) send(e.code === 'ENOENT' ? 404 : 500, { error: String(e.message) }); }
  });
  await new Promise((ok, bad) => { server.once('error', bad); server.listen(port, '127.0.0.1', ok); });
  return {
    data, ways, asked,
    reportsSent: () => asked.filter((r) => r.method === 'POST' && r.path === '/api/v1/surveillance/signals').map((r) => JSON.parse(r.body)),
    stop: () => new Promise((ok) => { server.close(ok); server.closeAllConnections(); }),
  };
}

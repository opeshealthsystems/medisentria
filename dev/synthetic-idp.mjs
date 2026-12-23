// Synthetic OpenID Connect provider for local and CI testing ONLY. Synthetic users, in-memory signing key regenerated at every start.
// The application validates these tokens exactly like any other issuer's (signature via JWKS, issuer, audience, expiry, scope claims); there is no bypass in the application.
import http from 'node:http';
import crypto from 'node:crypto';

const PORT = Number(process.env.IDP_PORT ?? 9999);
const BASE = process.env.IDP_BASE ?? `http://127.0.0.1:${PORT}`;
const ISSUER = `${BASE}/synthetic`;
const CLIENT = 'medisentria-web';
// When set, sign-in only returns to addresses under this one (a demonstration that others can reach).
const RETURN_TO = process.env.IDP_RETURN_TO ?? '';
const TENANT = process.env.SYN_TENANT ?? '11111111-1111-4111-8111-111111111111';
const FACILITY = process.env.SYN_FACILITY ?? '22222222-2222-4222-8222-222222222222';
const USERS = {
  'admin.synthetic': 'Synthetic administrator',
  'registrar.synthetic': 'Synthetic facility registrar',
  'reviewer.synthetic': 'Synthetic government reviewer',
  'steward.synthetic': 'Synthetic registry steward',
  'chw.synthetic': 'Synthetic community health worker',
  'chwsup.synthetic': 'Synthetic community health worker supervisor',
  'chwsup2.synthetic': 'Synthetic community health worker supervisor (second)',
  'auditor.synthetic': 'Synthetic auditor',
  'officer.synthetic': 'Synthetic surveillance officer',
  'district.synthetic': 'Synthetic district officer',
  'malaria.synthetic': 'Synthetic malaria officer',
  'ncdofficer.synthetic': 'Synthetic noncommunicable diseases officer',
  'ncdclinician.synthetic': 'Synthetic NCD assigned clinician',
  'ncdclinician2.synthetic': 'Synthetic second NCD assigned clinician',
  'midwife.synthetic': 'Synthetic midwife',
  'midwife2.synthetic': 'Synthetic second midwife',
  'maternal.synthetic': 'Synthetic maternal health officer',
  'tbofficer.synthetic': 'Synthetic TB programme officer',
  'tbofficer2.synthetic': 'Synthetic second TB programme officer',
  'tbclinician.synthetic': 'Synthetic TB assigned clinician',
  'tbclinician2.synthetic': 'Synthetic second TB assigned clinician',
  'hivofficer.synthetic': 'Synthetic HIV programme officer',
  'hivclinician.synthetic': 'Synthetic assigned clinician',
  'hivclinician2.synthetic': 'Synthetic second assigned clinician',
  'clinician.synthetic': 'Synthetic clinical reviewer',
  'pcmanager.synthetic': 'Synthetic prevention campaign manager',
  'pcmanager2.synthetic': 'Synthetic second prevention campaign manager',
  'chwsupervisor.synthetic': 'Synthetic community health worker supervisor',
  'logofficer.synthetic': 'Synthetic logistics officer',
  'pharmacist.synthetic': 'Synthetic pharmacist',
  'pharmacist2.synthetic': 'Synthetic second pharmacist',
  'mortofficer.synthetic': 'Synthetic mortality officer',
  'civilofficer.synthetic': 'Synthetic civil registration officer',
  'civilsteward.synthetic': 'Synthetic civil registry steward',
  'certifier.synthetic': 'Synthetic death certifier',
  'mortcoder.synthetic': 'Synthetic cause-of-death coder',
  'vaccinator.synthetic': 'Synthetic vaccinator',
  'integration.synthetic': 'Synthetic integration administrator',
  'reporter.synthetic': 'Synthetic reporting officer',
  'reportreviewer.synthetic': 'Synthetic report reviewer',
  'facadmin.synthetic': 'Synthetic facility administrator',
  'subadmin.synthetic': 'Synthetic subscription administrator',
  'subadmin2.synthetic': 'Synthetic subscription administrator (second)',
  'analyst.synthetic': 'Synthetic analyst',
  'national.synthetic': 'Synthetic national programme officer',
  'devadmin.synthetic': 'Synthetic device administrator',
  'device.synthetic': 'Synthetic device operator',
  'fio.synthetic': 'Synthetic facility integration officer',
  'dqsteward.synthetic': 'Synthetic data steward',
  'dqofficer.synthetic': 'Synthetic facility data officer',
  'ntadmin.synthetic': 'Synthetic notification administrator',
  'ntreviewer.synthetic': 'Synthetic communications reviewer',
  'ntofficer.synthetic': 'Synthetic assigned officer',
  'wfadmin.synthetic': 'Synthetic workflow administrator',
  'formadmin.synthetic': 'Synthetic form administrator',
  'collector.synthetic': 'Synthetic data collector',
  'exadmin.synthetic': 'Synthetic integration administrator',
  'exclient.synthetic': 'Synthetic sending system',
  'docofficer.synthetic': 'Synthetic document officer',
  'privacy.synthetic': 'Synthetic privacy officer',
  'partner.synthetic': 'Synthetic partner developer',
  'epidemiologist.synthetic': 'Synthetic epidemiologist',
  'labverifier.synthetic': 'Synthetic laboratory verifier',
  'commander.synthetic': 'Synthetic incident commander',
  'ohofficer.synthetic': 'Synthetic One Health officer',
  'ohofficer2.synthetic': 'Synthetic One Health validator',
  'commander2.synthetic': 'Synthetic incident commander (receiving)',
  'emcoord.synthetic': 'Synthetic emergency coordinator',
  'emcoord2.synthetic': 'Synthetic emergency coordinator (fulfilment)',
  'emauth.synthetic': 'Synthetic emergency authority',
  'campplanner.synthetic': 'Synthetic campaign planner',
  'camplead.synthetic': 'Synthetic campaign site lead',
  'campepi.synthetic': 'Synthetic immunisation officer (campaign approvals)',
  'campreview.synthetic': 'Synthetic report reviewer (campaigns)',
  'ntdofficer.synthetic': 'Synthetic tropical disease officer',
  'ntdofficer2.synthetic': 'Synthetic tropical disease officer (verifier)',
  'ntdmanager.synthetic': 'Synthetic tropical disease campaign manager',
  'coldofficer.synthetic': 'Synthetic cold chain officer',
  'coldofficer2.synthetic': 'Synthetic cold chain officer (second)',
  'stockowner.synthetic': 'Synthetic stock owner',
  'vsreporter.synthetic': 'Synthetic vaccine safety reporter',
  'vsassessor.synthetic': 'Synthetic vaccine safety assessor',
  'vsassessor2.synthetic': 'Synthetic vaccine safety assessor (second)',
  'registrar.synthetic': 'Synthetic patient registration officer',
  'idsteward.synthetic': 'Synthetic patient identity steward',
  'idsteward2.synthetic': 'Synthetic patient identity steward (second)',
  'pvofficer.synthetic': 'Synthetic pharmacovigilance officer',
  'amrofficer.synthetic': 'Synthetic antimicrobial resistance officer',
  'amrofficer2.synthetic': 'Synthetic antimicrobial resistance officer (second)',
  'pvassessor.synthetic': 'Synthetic medicine safety assessor',
  'locsteward.synthetic': 'Synthetic language and calendar steward',
  'gateway.synthetic': 'Synthetic API gateway',
  'epi.synthetic': 'Synthetic immunisation programme officer',
  'policy.synthetic': 'Synthetic government reviewer (policy)',
  'progsteward.synthetic': 'Synthetic programme steward',
  'tracer.synthetic': 'Synthetic contact tracer',
  'tracer2.synthetic': 'Synthetic contact tracer (second)',
  'indsteward.synthetic': 'Synthetic indicator steward',
  'popsteward.synthetic': 'Synthetic population steward',
  'researcher.synthetic': 'Synthetic researcher',
  'researcher2.synthetic': 'Synthetic researcher (second)',
  'govreviewer.synthetic': 'Synthetic data governance reviewer',
  'geoanalyst.synthetic': 'Synthetic geospatial analyst',
  'georeviewer.synthetic': 'Synthetic report reviewer (maps)',
  'tenantregistrar.synthetic': 'Synthetic organisation registrar',
  'tenantadmin.synthetic': 'Synthetic organisation administrator',
  'supportagent.synthetic': 'Synthetic support agent',
  'supportagent2.synthetic': 'Synthetic support agent (second)',
  'sre.synthetic': 'Synthetic site reliability engineer',
  'sre2.synthetic': 'Synthetic site reliability engineer (second)',
  'fcanalyst.synthetic': 'Synthetic forecasting analyst',
  'fcepi.synthetic': 'Synthetic epidemiologist',
  'chofficer.synthetic': 'Synthetic child health officer',
  'chw.synthetic': 'Synthetic community health worker',
  'chw2.synthetic': 'Synthetic community health worker (second)',
  'chclinician.synthetic': 'Synthetic child health clinician',
  'chclinician2.synthetic': 'Synthetic child health clinician (second)',
  'facility1.synthetic': 'Synthetic facility officer (facility one)',
  'facility2.synthetic': 'Synthetic facility administrator (facility two)',
  'districtdash.synthetic': 'Synthetic district data officer (district one)',
  'districtdash2.synthetic': 'Synthetic district data officer (district two)',
  'regiondash.synthetic': 'Synthetic regional data officer (region one)',
  'amina.citizen': 'Invented citizen: Amina (app already linked)',
  'paul.citizen': 'Invented citizen: Paul (needs a code from a health centre)',
  'nobody.synthetic': 'Synthetic user with no grants',
};
const { publicKey, privateKey } = crypto.generateKeyPairSync('rsa', { modulusLength: 2048 });
const KID = `synthetic-${crypto.randomBytes(4).toString('hex')}`; // new key at every start, so a cached older key is never tried
const jwk = { ...publicKey.export({ format: 'jwk' }), kid: KID, use: 'sig', alg: 'RS256' };
const b64 = (b) => Buffer.from(b).toString('base64url');
const codes = new Map(); // code -> {user, challenge, redirect, exp}

function sign(claims) {
  const head = b64(JSON.stringify({ alg: 'RS256', kid: KID, typ: 'JWT' }));
  const body = b64(JSON.stringify(claims));
  const sig = crypto.sign('RSA-SHA256', Buffer.from(`${head}.${body}`), privateKey);
  return `${head}.${body}.${b64(sig)}`;
}
const cors = { 'access-control-allow-origin': '*', 'access-control-allow-headers': 'content-type', 'access-control-allow-methods': 'GET,POST,OPTIONS' };
const send = (res, status, body, type = 'application/json') => { res.writeHead(status, { 'content-type': type, ...cors }); res.end(typeof body === 'string' ? body : JSON.stringify(body)); };
const esc = (s) => String(s).replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));

http.createServer(async (req, res) => {
  const url = new URL(req.url, BASE);
  if (req.method === 'OPTIONS') return send(res, 204, '');
  if (url.pathname === '/synthetic/.well-known/openid-configuration') {
    return send(res, 200, { issuer: ISSUER, authorization_endpoint: `${ISSUER}/authorize`, token_endpoint: `${ISSUER}/token`, jwks_uri: `${ISSUER}/jwks`,
      response_types_supported: ['code'], code_challenge_methods_supported: ['S256'], id_token_signing_alg_values_supported: ['RS256'], subject_types_supported: ['public'] });
  }
  if (url.pathname === '/synthetic/jwks') return send(res, 200, { keys: [jwk] });
  if (req.method === 'GET' && url.pathname === '/synthetic/authorize') {
    const p = url.searchParams;
    if (p.get('client_id') !== CLIENT || p.get('response_type') !== 'code' || p.get('code_challenge_method') !== 'S256' || !p.get('code_challenge') || !p.get('redirect_uri')) return send(res, 400, { error: 'invalid_request' });
    const state = p.get('state') ?? '';
    const rows = Object.entries(USERS).map(([u, n]) => `<li><form method="post" action="${ISSUER}/authorize"><input type="hidden" name="user" value="${esc(u)}">`
      + ['redirect_uri', 'code_challenge'].map((k) => `<input type="hidden" name="${k}" value="${esc(p.get(k))}">`).join('') + `<input type="hidden" name="state" value="${esc(state)}">`
      + `<button type="submit">${esc(n)} (${esc(u)})</button></form></li>`).join('');
    return send(res, 200, `<!doctype html><html lang="en"><head><meta charset="utf-8"><title>Synthetic sign-in</title></head><body><main><h1>Synthetic sign-in (test only)</h1><p>Choose a synthetic user. No real credentials exist here.</p><ul>${rows}</ul></main></body></html>`, 'text/html');
  }
  if (req.method === 'POST' && url.pathname === '/synthetic/authorize') {
    const f = new URLSearchParams(await new Promise((r) => { let d = ''; req.on('data', (c) => (d += c)); req.on('end', () => r(d)); }));
    const user = f.get('user');
    if (!Object.hasOwn(USERS, user) || !f.get('redirect_uri')?.startsWith(RETURN_TO) || !f.get('code_challenge')) return send(res, 400, { error: 'invalid_request' });
    const code = crypto.randomBytes(24).toString('base64url');
    codes.set(code, { user, challenge: f.get('code_challenge'), redirect: f.get('redirect_uri'), exp: Date.now() + 60000 });
    const back = new URL(f.get('redirect_uri'));
    back.searchParams.set('code', code);
    if (f.get('state')) back.searchParams.set('state', f.get('state'));
    res.writeHead(302, { location: back.toString() });
    return res.end();
  }
  if (req.method === 'POST' && url.pathname === '/synthetic/token') {
    const form = new URLSearchParams(await new Promise((r) => { let d = ''; req.on('data', (c) => (d += c)); req.on('end', () => r(d)); }));
    const entry = codes.get(form.get('code'));
    codes.delete(form.get('code'));
    const verifier = form.get('code_verifier') ?? '';
    const ok = entry && entry.exp > Date.now() && form.get('redirect_uri') === entry.redirect && form.get('client_id') === CLIENT
      && b64(crypto.createHash('sha256').update(verifier).digest()) === entry.challenge;
    if (!ok) return send(res, 400, { error: 'invalid_grant' });
    const now = Math.floor(Date.now() / 1000);
    const claims = { iss: ISSUER, aud: ['medisentria'], sub: entry.user, tenant_id: TENANT, facility_id: FACILITY, // A citizen's sign-in carries the citizen permission only, so it cannot reach any staff address.
      scope: entry.user.endsWith('.citizen') ? 'foundation:read citizen:self' : 'foundation:read foundation:write surveillance:read surveillance:write',
      iat: now, exp: now + 1800, auth_time: now, amr: ['pwd', 'mfa'], jti: crypto.randomUUID() };
    return send(res, 200, { access_token: sign(claims), token_type: 'Bearer', expires_in: 1800 });
  }
  return send(res, 404, { error: 'not_found' });
}).listen(PORT, process.env.IDP_BIND ?? '127.0.0.1', () => console.log(`synthetic idp on ${ISSUER}`));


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
/** Invented people of the demonstration (deploy/demo/demo-boards.sql gives them their permissions). Offered only where the demonstration runs. */
const DEMO = RETURN_TO !== '';
const PEOPLE = [
  ['grace.ekani', 'Dr Grace Ekani', 'National surveillance director', 'Directrice nationale de la surveillance', 'The whole country: trends, outbreaks, programmes', 'Tout le pays : tendances, flambées, programmes'],
  ['samuel.ondoa', 'Samuel Ondoa', 'Regional health manager', 'Responsable régional de la santé', 'One region, its districts side by side', 'Une région, ses districts comparés'],
  ['aicha.bello', 'Aïcha Bello', 'District health officer', 'Responsable de district', 'One district: cases, reports, contacts', 'Un district : cas, rapports, contacts'],
  ['daniel.fotso', 'Daniel Fotso', 'Facility manager', 'Responsable de formation sanitaire', 'One health centre and its own figures', 'Un centre de santé et ses propres chiffres'],
  ['marie.tchoua', 'Dr Marie Tchoua', 'Epidemiologist', 'Épidémiologiste', 'Alerts, outbreaks, laboratory, One Health', 'Alertes, flambées, laboratoire, Une seule santé'],
  ['joseph.mbarga', 'Joseph Mbarga', 'Malaria programme manager', 'Responsable du programme paludisme', 'Malaria cases, stock and campaigns', 'Cas de paludisme, stocks et campagnes'],
  ['fatima.oumarou', 'Fatima Oumarou', 'Vaccination manager', 'Responsable de la vaccination', 'Doses, certificates, cold chain, safety', 'Doses, certificats, chaîne du froid, sécurité'],
  ['esther.nkeng', 'Dr Esther Nkeng', 'Clinician', 'Clinicienne', 'Mothers, children, HIV, TB, chronic disease', 'Mères, enfants, VIH, tuberculose, maladies chroniques'],
  ['paul.essomba', 'Paul Essomba', 'Pharmacist', 'Pharmacien', 'Medical stock, fridges, medicine safety', 'Stocks, réfrigérateurs, sécurité des médicaments'],
  ['ruth.manga', 'Ruth Manga', 'Data and reporting manager', 'Responsable des données', 'Data quality, reports, exchanges', 'Qualité des données, rapports, échanges'],
  ['andre.nguema', 'André Nguema', 'Ministry reviewer', 'Vérificateur du ministère', 'Approves rules, reports and publications', 'Approuve règles, rapports et publications'],
  ['claire.abena', 'Claire Abena', 'System administrator', 'Administratrice du système', 'People, settings, backups, monitoring', 'Personnes, réglages, sauvegardes, supervision'],
  ['victor.talla', 'Victor Talla', 'Auditor and privacy officer', 'Auditeur et protection des données', 'Audit trail, consent, requests', 'Piste d’audit, consentement, demandes'],
];
const CITIZENS = [
  ['amina.citizen', 'Amina', 'Citizen, app already linked', 'Citoyenne, application déjà liée', 'Her cards, her children, her messages', 'Ses cartes, ses enfants, ses messages'],
  ['paul.citizen', 'Paul', 'Citizen, first use', 'Citoyen, première utilisation', 'Needs a code from a health centre', 'A besoin d’un code d’un centre de santé'],
];
if (DEMO) for (const p of PEOPLE) USERS[p[0]] = p[1];
const nameOf = (u) => [...(DEMO ? PEOPLE : []), ...CITIZENS].find((p) => p[0] === u)?.[1] ?? USERS[u].replace(/^Synthetic (.)/, (_, c) => c.toUpperCase());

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

/** The page where a visitor picks an account. Plain HTML and one small script: the search and the language switch. Every account is one button that posts its form. */
function chooser(p, state) {
  const hidden = ['redirect_uri', 'code_challenge'].map((k) => `<input type="hidden" name="${k}" value="${esc(p.get(k))}">`).join('') + `<input type="hidden" name="state" value="${esc(state)}">`;
  const form = (u, inner, cls) => `<li><form method="post" action="${ISSUER}/authorize"><input type="hidden" name="user" value="${esc(u)}">${hidden}<button type="submit" class="${cls}">${inner}</button></form></li>`;
  const two = (en, fr) => `<span lang="en">${esc(en)}</span><span lang="fr">${esc(fr)}</span>`;
  const initials = (n) => n.replace(/^Dr /, '').split(' ').map((w) => w[0]).slice(0, 2).join('');
  const card = ([u, n, en, fr, den, dfr]) => form(u, `<span class="face" aria-hidden="true">${esc(initials(n))}</span><span class="who"><strong>${esc(n)}</strong><span class="job">${two(en, fr)}</span><span class="does">${two(den, dfr)}</span></span>`, 'person');
  const shown = new Set([...(DEMO ? PEOPLE : []), ...CITIZENS].map((x) => x[0]));
  const rest = Object.entries(USERS).filter(([u]) => !DEMO || !shown.has(u));
  const all = `<ul class="all" id="all">${rest.map(([u, n]) => form(u, `${esc(n)} (${esc(u)})`, 'plain')).join('')}</ul>`;
  return `<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1"><title>Synthetic sign-in · MEDISENTRIA</title><style>
:root{--ink:#08202B;--navy:#073656;--bone:#EFE9DC;--paper:#F2EEE4;--card:#FBF9F3;--amber:#8F4A00;--slate:#47606B;--rule:#CFC8B8}
*{box-sizing:border-box}body{margin:0;background:var(--paper);color:var(--ink);font:400 16px/1.5 Inter,system-ui,"Segoe UI",Roboto,sans-serif}
html[lang=en] [lang=fr],html[lang=fr] [lang=en]{display:none}
header{background:var(--ink);color:var(--bone)}.bar{max-width:1200px;margin:0 auto;padding:28px 24px;display:flex;flex-wrap:wrap;align-items:center;gap:20px 28px}
.bar img{width:112px;height:112px;flex:none}.bar div{flex:1 1 320px;min-width:0}h1{font:400 clamp(1.9rem,1.4rem + 2vw,2.75rem)/1.12 Georgia,"Times New Roman",serif;margin:0 0 8px}.bar p{margin:0;color:#C9D3D3;max-width:62ch}
.lang{flex:none!important;display:flex}.lang button{min-width:48px;min-height:44px;border:1px solid var(--bone);background:transparent;color:var(--bone);font:600 15px inherit;cursor:pointer}.lang button[aria-pressed=true]{background:var(--bone);color:var(--ink)}
main{max-width:1200px;margin:0 auto;padding:28px 24px 64px}h2{font:600 1.25rem/1.4 inherit;margin:0 0 4px;font-size:1.25rem}.lead{margin:0 0 16px;color:var(--slate)}section{margin:0 0 36px}
ul{list-style:none;margin:0;padding:0}.people{display:grid;grid-template-columns:repeat(auto-fill,minmax(min(100%,21rem),1fr));gap:12px}form{height:100%;margin:0}
button.person{width:100%;height:100%;min-height:104px;display:flex;gap:16px;align-items:flex-start;text-align:left;padding:16px;background:var(--card);border:1px solid var(--rule);border-radius:6px;color:inherit;font:inherit;cursor:pointer}
button.person:hover{border-color:var(--ink);background:#fff}.face{flex:none;width:48px;height:48px;display:grid;place-items:center;border-radius:50%;background:var(--navy);color:#fff;font-weight:600}.who{display:block;min-width:0}.who>*{display:block}.job{color:var(--amber);font-weight:600}.does{color:var(--slate);font-size:.9375rem}
details{border:1px solid var(--rule);border-radius:6px;background:var(--card);padding:0 16px}summary{min-height:56px;display:flex;align-items:center;cursor:pointer;font-weight:600}.find{width:100%;min-height:48px;margin:4px 0 12px;padding:0 14px;border:1px solid var(--slate);border-radius:4px;background:#fff;color:inherit;font:inherit}
.all{display:grid;grid-template-columns:repeat(auto-fill,minmax(min(100%,22rem),1fr));gap:6px;padding-bottom:16px}button.plain{width:100%;min-height:44px;height:100%;padding:8px 12px;text-align:left;background:#fff;border:1px solid var(--rule);border-radius:4px;color:inherit;font:inherit;font-size:.9375rem;cursor:pointer;overflow-wrap:anywhere}button.plain:hover{border-color:var(--ink)}
:focus-visible{outline:3px solid var(--amber);outline-offset:2px}header :focus-visible{outline-color:var(--bone)}li[hidden]{display:none}@media(max-width:600px){.bar img{width:72px;height:72px}.bar,main{padding-left:16px;padding-right:16px}}
</style></head><body><header><div class="bar"><img src="/seal.svg" alt="" onerror="this.remove()"><div><h1>${two('Choose who you want to be', 'Choisissez qui vous voulez être')}</h1><p>${two('Synthetic sign-in (test only). Every person and every figure here is invented. No password exists.', 'Connexion fictive (test uniquement). Toutes les personnes et tous les chiffres sont inventés. Aucun mot de passe n’existe.')}</p></div>
<div class="lang" role="group" aria-label="Language / Langue"><button type="button" data-l="en" aria-pressed="true">EN</button><button type="button" data-l="fr" aria-pressed="false">FR</button></div></div></header><main>
${DEMO ? `<section aria-labelledby="h-staff"><h2 id="h-staff">${two('People of the health system', 'Personnel du système de santé')}</h2><p class="lead">${two('Each one sees only what that job needs. Start with the national director for the widest view.', 'Chacun voit seulement ce que son travail exige. Commencez par la directrice nationale pour la vue la plus large.')}</p><ul class="people">${PEOPLE.map(card).join('')}</ul></section>
<section aria-labelledby="h-citizen"><h2 id="h-citizen">${two('Citizens, in the phone app', 'Citoyens, dans l’application mobile')}</h2><p class="lead">${two('Best opened on a phone.', 'À ouvrir de préférence sur un téléphone.')}</p><ul class="people">${CITIZENS.map(card).join('')}</ul></section>
<section><details><summary>${two('All other test accounts, one permission each', 'Tous les autres comptes de test, une permission chacun')}&nbsp;(${rest.length})</summary>` : `<section><h2>${two('Test accounts', 'Comptes de test')}</h2>`}
<input class="find" id="find" type="search" aria-label="Search accounts / Chercher un compte" placeholder="Search · Chercher" autocomplete="off">${all}${DEMO ? '</details></section>' : '</section>'}
</main><script>
var root=document.documentElement;function say(l){root.lang=l;document.querySelectorAll('.lang button').forEach(function(b){b.setAttribute('aria-pressed',String(b.dataset.l===l))});try{localStorage.setItem('medisentria.lang',l)}catch(e){}}
var l0='en';try{l0=localStorage.getItem('medisentria.lang')==='fr'?'fr':'en'}catch(e){}say(l0);
document.querySelectorAll('.lang button').forEach(function(b){b.addEventListener('click',function(){say(b.dataset.l)})});
document.getElementById('find').addEventListener('input',function(e){var q=e.target.value.toLowerCase();document.querySelectorAll('#all li').forEach(function(i){i.hidden=i.textContent.toLowerCase().indexOf(q)<0})});
</script></body></html>`;
}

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
    return send(res, 200, chooser(p, state), 'text/html; charset=utf-8');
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
    const claims = { iss: ISSUER, aud: ['medisentria'], sub: entry.user, name: nameOf(entry.user), tenant_id: TENANT, facility_id: FACILITY, // A citizen's sign-in carries the citizen permission only, so it cannot reach any staff address.
      scope: entry.user.endsWith('.citizen') ? 'foundation:read citizen:self' : 'foundation:read foundation:write surveillance:read surveillance:write',
      iat: now, exp: now + 1800, auth_time: now, amr: ['pwd', 'mfa'], jti: crypto.randomUUID() };
    return send(res, 200, { access_token: sign(claims), token_type: 'Bearer', expires_in: 1800 });
  }
  return send(res, 404, { error: 'not_found' });
}).listen(PORT, process.env.IDP_BIND ?? '127.0.0.1', () => console.log(`synthetic idp on ${ISSUER}`));


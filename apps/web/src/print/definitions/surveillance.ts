import { reasonText } from '../../codes';
import { conditionText, refText } from '../../format';
import { cell, dates, daysAgo, first, firstIn, get, kit, monthsBack, query, rowsChoice, rowsOf, sourceOf, today, toned, toneFor, type Block, type Ctx, type Definition } from './kit';
import { num, type Cell, type Num, type Tone } from '../model';
import { facilityNames } from './names';

const S = '/surveillance';
interface C { value: number | null; status: string }
interface Disease { conditionCode: string; cases: C; before: C; confirmed: C; suspected: C; overdue: C; trend: ({ month: string } & C)[]; places: C[] }
interface Bulletin { from: string; to: string; beforeFrom: string; places: (string | null)[]; diseases: Disease[]; smallCellThreshold: number; exact: boolean; newestCase: string | null; freshness: string }
interface Report { signalsPendingClassification: number; quarantined: number; classified: number; averageIngestionLatencyMinutes: number | null; notificationsAcknowledgedOnTime: number; notificationsAwaitingReceipt: number; notificationsOverdue: number; notificationsEscalated: number }
const has = (d: Disease) => [d.cases, d.before, d.overdue, ...d.trend].some((x) => x.value !== 0 || x.status !== 'OK');
const red = (v: Num): Num => ({ ...v, tone: (v.n ?? 0) > 0 ? 'critical' : undefined });

const diseaseBlocks = (c: Ctx, x: Bulletin): Block[] => {
  const k = kit(c), shown = x.diseases.filter(has), silent = x.diseases.filter((d) => !has(d));
  const change = (d: Disease): Cell => {
    const a = d.cases.value, b = d.before.value; if (a === null || b === null) return { n: null, gap: 'WITHHELD' }; if (a === b) return k.s('No change', 'Stable');
    if (b === 0) return k.s('None before', 'Aucun avant');
    const q = Math.round((a - b) / b * 100), text = `${q > 0 ? '+' : ''}${q}${k.l === 'fr' ? '\u00a0' : ''}%`; return q >= 100 && a - b >= 10 ? toned(text, 'critical') : q >= 25 ? toned(text, 'waiting') : text;
  };
  return [
    { type: 'table', title: k.s('Diseases in this period', 'Maladies sur la période'), empty: k.s('No case was reported in the last twelve months.', 'Aucun cas signalé au cours des douze derniers mois.'),
      columns: [{ label: k.s('Disease', 'Maladie'), grow: 1 }, { label: k.s('Cases', 'Cas'), align: 'right' }, { label: k.s('Period before', 'Période précédente'), align: 'right' }, { label: k.s('Change', 'Évolution'), align: 'right' }, { label: k.s('Confirmed', 'Confirmés'), align: 'right' }, { label: k.s('Suspected', 'Suspects'), align: 'right' }, { label: k.s('Overdue notifications', 'Notifications en retard'), align: 'right' }],
      rows: shown.map((d) => [{ text: conditionText(d.conditionCode, c.lang), strong: true }, cell(d.cases), cell(d.before), change(d), cell(d.confirmed), cell(d.suspected), red(cell(d.overdue))]),
      note: silent.length ? `${k.s('Watched, with no case in twelve months', 'Surveillées, sans cas depuis douze mois')} : ${silent.map((d) => conditionText(d.conditionCode, c.lang)).join(', ')}.`.replace(' :', c.lang === 'fr' ? ' :' : ':') : undefined },
    ...shown.map((d): Block => ({ type: 'months', title: `${conditionText(d.conditionCode, c.lang)}: ${k.s('cases by month', 'cas par mois')}`.replace(':', c.lang === 'fr' ? '\u00a0:' : ':'), points: d.trend.map((q) => ({ label: k.monthLabel(q.month), key: q.month, value: cell(q) })) })),
    { type: 'table', title: k.s('Cases in this period by place', 'Cas sur la période par lieu'), columns: [{ label: k.w('place'), grow: 1 }, ...shown.map((d) => ({ label: conditionText(d.conditionCode, c.lang).replace(/ \([^)]*\)$/, ''), align: 'right' as const }))],
      rows: shown.length ? x.places.map((name, i) => [name ?? k.t('dashx.unplaced'), ...shown.map((d) => cell(d.places[i]))]) : [] },
  ];
};
const rule = (c: Ctx, x: Bulletin) => (x.exact ? undefined : kit(c).s(`Counts below ${x.smallCellThreshold} are withheld and the others are rounded to the nearest ${x.smallCellThreshold}, to protect people.`, `Les nombres inférieurs à ${x.smallCellThreshold} ne sont pas publiés et les autres sont arrondis à ${x.smallCellThreshold} près, pour protéger les personnes.`));
const span = (c: Ctx, from: string, to: string) => `${kit(c).date(from)} – ${kit(c).date(to)}`;

export const bulletin: Definition = {
  kind: 'WEEKLY_BULLETIN', capability: 'surveillance.overview.report.read',
  choices: (c) => {
    const k = kit(c), list = Array.from({ length: 26 }, (_, i) => { const d = new Date(); d.setDate(d.getDate() - ((d.getDay() + 6) % 7) - 7 * i); const mon = daysAgo(0, d), sun = daysAgo(-6, d); return { mon, sun: sun > today() ? today() : sun, week: isoWeek(d) }; });
    return [{ id: 'week', label: k.s('Week', 'Semaine'), kind: 'select', value: `${list[1].mon}_${list[1].sun}`, options: list.map((w) => ({ value: `${w.mon}_${w.sun}`, label: `${k.s('Week', 'Semaine')} ${w.week} · ${k.date(w.mon)}` })) }];
  },
  build: async (c, v) => {
    const k = kit(c), [from, to] = v.week.split('_'), x = await get<Bulletin>(`${S}/disease-bulletin${query({ from, to })}`), week = isoWeek(new Date(`${from}T12:00:00`));
    const over = x.diseases.reduce((n, d) => n + (d.overdue.value ?? 0), 0), up = x.diseases.filter((d) => d.cases.value !== null && d.before.value !== null && d.cases.value - d.before.value >= 10 && d.cases.value >= 2 * d.before.value);
    return k.doc({
      kind: 'WEEKLY_BULLETIN', capability: 'surveillance.overview.report.read', aggregate: true, place: k.nation, title: k.s('Weekly surveillance bulletin', 'Bulletin hebdomadaire de surveillance'), subtitle: rule(c, x),
      period: { label: `${k.s('Week', 'Semaine')} ${week} · ${span(c, from, to)}`, start: from, end: to }, sources: [sourceOf(k.s('Case notifications', 'Notifications de cas'), x.newestCase, x.freshness)],
      blocks: [
        ...(over ? [{ type: 'text' as const, tone: 'critical' as Tone, text: k.s(`${over} notifications have passed their legal deadline and need action now.`, `${over} notifications ont dépassé le délai légal et demandent une action immédiate.`) }] : []),
        ...(up.length ? [{ type: 'text' as const, tone: 'waiting' as Tone, text: `${k.s('At least twice as many cases as the week before', 'Au moins deux fois plus de cas que la semaine précédente')}: ${up.map((d) => conditionText(d.conditionCode, c.lang)).join(', ')}.`.replace(':', c.lang === 'fr' ? '\u00a0:' : ':') }] : []),
        ...diseaseBlocks(c, x),
      ],
    });
  },
};
const isoWeek = (d: Date): number => { const q = new Date(Date.UTC(d.getFullYear(), d.getMonth(), d.getDate())); q.setUTCDate(q.getUTCDate() + 4 - (q.getUTCDay() || 7)); return Math.ceil(((q.getTime() - Date.UTC(q.getUTCFullYear(), 0, 1)) / 864e5 + 1) / 7); };

export const overview: Definition = {
  kind: 'SURVEILLANCE_OVERVIEW', capability: 'surveillance.overview.report.read',
  choices: (c) => dates(c, `${monthsBack(12)[11]}-01`, today()),
  build: async (c, v) => {
    const k = kit(c), [r, x, late] = await Promise.all([get<Report>(`${S}/report${query({ from: v.from, to: v.to })}`), get<Bulletin>(`${S}/disease-bulletin${query({ from: v.from, to: v.to })}`), first<{ notificationId: string; recipientRef: string; deadline: string; state: string; overdue: boolean }>(`${S}/notifications?status=OVERDUE`, 50)]);
    return k.doc({
      kind: 'SURVEILLANCE_OVERVIEW', capability: 'surveillance.overview.report.read', aggregate: true, place: k.nation, title: k.s('Disease surveillance overview', 'Aperçu de la surveillance des maladies'), subtitle: rule(c, x),
      period: { label: span(c, v.from, v.to), start: v.from, end: v.to }, sources: [sourceOf(k.s('Case notifications', 'Notifications de cas'), x.newestCase, x.freshness)],
      blocks: [
        { type: 'figures', title: k.s('Work and deadlines', 'Travail et délais'), items: [k.f('repOverdue', r.notificationsOverdue, 'act'), k.f('repEscalated', r.notificationsEscalated, 'act'), k.f('repPending', r.signalsPendingClassification, 'wait'), k.f('repAwaiting', r.notificationsAwaitingReceipt, 'wait'), k.f('repQuarantined', r.quarantined, 'wait'), k.f('repClassified', r.classified), k.f('repOnTime', r.notificationsAcknowledgedOnTime), { label: k.s('Average time to report', 'Délai moyen de signalement'), value: num(r.averageIngestionLatencyMinutes === null ? null : r.averageIngestionLatencyMinutes / 60, 'MISSING', 'h') }] },
        ...diseaseBlocks(c, x),
        { type: 'table', title: k.s('Notifications past their deadline', 'Notifications hors délai'), empty: k.s('No notification is overdue.', 'Aucune notification n’est en retard.'), columns: [{ label: k.t('notRecipient'), grow: 1 }, { label: k.s('Deadline', 'Échéance') }, { label: k.t('status') }], rows: late.items.map((n) => [refText(n.recipientRef), toned(k.time(n.deadline), 'critical'), k.state(n.state)]), more: late.more, total: r.notificationsOverdue },
      ],
    });
  },
};

interface Signal { signalId: string; evidenceRef: string; patientLink: string; conditionCode: string; codeSystem: string; codeVersion: string; eventTime: string; onsetDate: string | null; state: string; classification: string | null; reasonCode: string | null; ingestedAt: string; ingestedBy: string; notificationId: string | null; notificationState: string | null; episodeId: string | null; casePolicyVersion: number | null; sourceVersion: string }
interface Notification { recipientRef: string; legalBasis: string; deadline: string; version: number; state: string; route: string | null; receiptRef: string | null; overdue: boolean }
const STATES = ['CANDIDATE', 'QUARANTINED', 'SUSPECTED', 'PROBABLE', 'CONFIRMED', 'RETRACTED'];
export const cases: Definition = {
  kind: 'CASE_LIST', capability: 'surveillance.cases.read',
  choices: async (c) => {
    const k = kit(c), policies = await first<{ diseaseCode: string }>(`${S}/policies`, 200);
    const codes = [...new Set(policies.items.map((q) => q.diseaseCode))].sort((a, b) => conditionText(a, c.lang).localeCompare(conditionText(b, c.lang)));
    return [{ id: 'disease', label: k.s('Disease', 'Maladie'), kind: 'select', value: '', options: [{ value: '', label: k.w('all') }, ...codes.map((d) => ({ value: d, label: conditionText(d, c.lang) }))] },
      { id: 'state', label: k.t('status'), kind: 'select', value: c.search.get('status') ?? '', options: [{ value: '', label: k.w('all') }, ...STATES.map((s) => ({ value: s, label: k.state(s) }))] }, ...dates(c, daysAgo(30), today()), rowsChoice(c)];
  },
  build: async (c, v) => {
    const k = kit(c), q = query({ from: v.from, to: v.to, status: v.state, search: v.disease.toLowerCase() }), n = rowsOf(v);
    const [list, total] = await Promise.all([first<Signal>(`${S}/signals${q}`, n), get<{ total: number }>(`${S}/signals/total${q}`)]);
    const tone = (s: Signal): Tone => (s.classification === 'CONFIRMED' && s.state === 'CLASSIFIED' ? 'critical' : s.state === 'CANDIDATE' || s.state === 'QUARANTINED' ? 'waiting' : 'plain');
    return k.doc({
      kind: 'CASE_LIST', capability: 'surveillance.cases.read', personal: true, landscape: true, title: k.s('List of reported cases', 'Liste des cas signalés'), subtitle: [v.disease ? conditionText(v.disease, c.lang) : k.s('All diseases', 'Toutes les maladies'), v.state && k.state(v.state)].filter(Boolean).join(' · '),
      period: { label: span(c, v.from, v.to), start: v.from, end: v.to }, sources: [sourceOf(k.s('Case notifications', 'Notifications de cas'), list.items[0]?.ingestedAt ?? undefined)],
      blocks: [{ type: 'table', title: `${total.total.toLocaleString(c.lang === 'fr' ? 'fr-FR' : 'en-GB')} ${k.s('cases match', 'cas correspondent')}`, total: total.total, columns: [{ label: k.s('Disease', 'Maladie'), grow: 1 }, { label: k.s('Event', 'Événement') }, { label: k.s('Received', 'Reçu le') }, { label: k.t('status') }, { label: k.s('Notification', 'Notification') }, { label: k.s('Person reference', 'Référence de la personne'), grow: 1 }, { label: k.t('sigEvidence'), grow: 1 }],
        rows: list.items.map((s) => [conditionText(s.conditionCode, c.lang), k.date(s.eventTime), k.date(s.ingestedAt), toned(k.state(s.state === 'CLASSIFIED' && s.classification ? s.classification : s.state), tone(s)), s.notificationState ? k.state(s.notificationState) : k.s('None', 'Aucune'), short(s.patientLink), short(s.evidenceRef)]) }],
    });
  },
};
/** The last letters of a long reference are enough to find the record; the whole one is on screen. */
const short = (ref: string) => ref.replace(/([0-9a-f]{8})-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}/gi, '$1');

export const caseForm: Definition = {
  kind: 'CASE_NOTIFICATION', capability: 'surveillance.cases.read',
  build: async (c) => {
    const k = kit(c), s = await get<Signal>(`${S}/signals/${encodeURIComponent(c.recordId ?? '')}`), n = s.notificationId ? await get<Notification>(`${S}/notifications/${s.notificationId}`).catch(() => null) : null;
    const ev = await get<{ status?: string } | null>(`${S}/signals/${s.signalId}/evidence`).catch(() => null);
    return k.doc({
      kind: 'CASE_NOTIFICATION', capability: 'surveillance.cases.read', personal: true, title: k.s('Case notification', 'Notification d’un cas'), subtitle: conditionText(s.conditionCode, c.lang), sources: [sourceOf(k.s('Case register', 'Registre des cas'), s.ingestedAt)],
      blocks: [
        ...(n?.overdue ? [{ type: 'text' as const, tone: 'critical' as Tone, text: k.s(`The legal deadline passed on ${k.time(n.deadline)}. Notify now.`, `Le délai légal est dépassé depuis le ${k.time(n.deadline)}. Notifiez maintenant.`) }] : []),
        { type: 'facts', title: k.s('The case', 'Le cas'), items: [[k.s('Disease', 'Maladie'), { text: conditionText(s.conditionCode, c.lang) }], [k.t('status'), toned(k.state(s.state), s.state === 'CLASSIFIED' ? 'good' : s.state === 'RETRACTED' ? 'plain' : 'waiting')], [k.t('sigClassification'), s.classification ? toned(k.state(s.classification), s.classification === 'CONFIRMED' ? 'critical' : 'waiting') : ''], [k.t('sigEventTime'), k.time(s.eventTime)], [k.s('First symptoms', 'Premiers symptômes'), k.date(s.onsetDate)], [k.t('sigIngested'), k.time(s.ingestedAt)], [k.t('sigCodeSystem'), `${s.codeSystem} ${s.codeVersion}`], [k.s('Case definition version', 'Version de la définition de cas'), s.casePolicyVersion === null ? '' : String(s.casePolicyVersion)], [k.t('sigPatientLink'), s.patientLink], [k.t('sigEvidence'), `${s.evidenceRef} (${s.sourceVersion})`], ...(s.reasonCode ? [[k.t('sigReason'), reasonText(s.reasonCode, c.lang) ?? s.reasonCode] as [string, Cell]] : []), ...(ev?.status ? [[k.s('Evidence', 'Preuve'), k.t(`evs.${ev.status}`)] as [string, Cell]] : [])] },
        n ? { type: 'facts', title: k.s('Notification to the authority', 'Notification à l’autorité'), items: [[k.t('notRecipient'), refText(n.recipientRef)], [k.t('status'), toned(k.state(n.state), n.state === 'ACKNOWLEDGED' ? 'good' : n.overdue ? 'critical' : 'waiting')], [k.s('Deadline', 'Échéance'), toned(k.time(n.deadline), n.overdue ? 'critical' : 'plain')], [k.s('Legal basis', 'Base légale'), refText(n.legalBasis)], [k.s('Version', 'Version'), String(n.version)], [k.s('Receipt', 'Accusé de réception'), n.receiptRef ?? '']] }
          : { type: 'text', title: k.s('Notification to the authority', 'Notification à l’autorité'), tone: 'waiting', text: k.s('No notification has been prepared for this case.', 'Aucune notification n’a été préparée pour ce cas.') },
        { type: 'sign', title: k.s('Signatures', 'Signatures'), people: [k.s('Person who notifies', 'Personne qui notifie'), k.s('Received by the authority', 'Reçu par l’autorité')] },
      ],
    });
  },
};

interface Task { title: string; actionOwner: string; dueAt: string; done: boolean; overdue: boolean; doneAt: string | null }
interface Incident { incidentId: string; incidentRef: string; signalRef: string; conditionCode: string; status: string; commander: string; protocolRef: string | null; protocolVersion: number | null; reviewRef: string | null; caseRefs: { ref: string; at: string }[]; sampleRefs: { ref: string; at: string }[]; tasks: Task[]; createdAt: string }
const O = `${S}/outbreaks`;
const obTone = (s: string): Tone => (s === 'CONFIRMED' ? 'critical' : s === 'OPEN' || s === 'INVESTIGATING' ? 'waiting' : 'good');
const person = (a: string) => a.replace(/\.synthetic$/, '').replace(/[._]/g, ' ').replace(/^./, (x) => x.toUpperCase());
export const taskRows = (c: Ctx, tasks: { title: string; actionOwner: string; dueAt: string; overdue: boolean; done?: boolean; state?: string }[], state?: (s: string) => string): Cell[][] => {
  const k = kit(c);
  return tasks.map((q) => { const done = q.done || q.state === 'COMPLETED' || q.state === 'DONE'; return [q.title, person(q.actionOwner), k.time(q.dueAt), done ? toned(k.s('Done', 'Fait'), 'good') : q.overdue ? toned(k.s('Overdue', 'En retard'), 'critical') : toned(q.state && state ? state(q.state) : k.w('waiting'), 'waiting')]; });
};
export const taskColumns = (c: Ctx) => { const k = kit(c); return [{ label: k.s('Action', 'Action'), grow: 2 }, { label: k.s('Responsible', 'Responsable') }, { label: k.s('Due', 'Échéance') }, { label: k.t('status') }]; };

export const outbreak: Definition = {
  kind: 'OUTBREAK_SITUATION', capability: 'surveillance.outbreaks.read',
  build: async (c) => {
    const k = kit(c), x = await get<Incident>(`${O}/incidents/${encodeURIComponent(c.recordId ?? '')}`), late = x.tasks.filter((q) => q.overdue).length, done = x.tasks.filter((q) => q.done).length;
    const canSee = c.can('surveillance.overview.report.read'), b = canSee ? await get<Bulletin>(`${S}/disease-bulletin`).catch(() => null) : null, d = b?.diseases.find((q) => q.conditionCode === x.conditionCode);
    return k.doc({
      kind: 'OUTBREAK_SITUATION', capability: 'surveillance.outbreaks.read', aggregate: true, title: k.s('Outbreak situation report', 'Rapport de situation de la flambée'), subtitle: `${conditionText(x.conditionCode, c.lang)} · ${x.incidentRef}`, sources: [sourceOf(k.s('Outbreak response register', 'Registre de riposte'), undefined), ...(b ? [sourceOf(k.s('Case notifications', 'Notifications de cas'), b.newestCase, b.freshness)] : [])],
      blocks: [
        { type: 'figures', title: k.s('Response', 'Riposte'), items: [{ label: k.s('Actions overdue', 'Actions en retard'), value: num(late), tone: toneFor(num(late), 'act') }, { label: k.s('Actions done', 'Actions faites'), value: num(done) }, { label: k.s('Actions planned', 'Actions prévues'), value: num(x.tasks.length) }, { label: k.s('Linked cases', 'Cas liés'), value: num(x.caseRefs.length) }, { label: k.s('Linked samples', 'Prélèvements liés'), value: num(x.sampleRefs.length) }] },
        { type: 'facts', title: k.s('The outbreak', 'La flambée'), items: [[k.s('Disease', 'Maladie'), conditionText(x.conditionCode, c.lang)], [k.t('obStatus'), toned(k.t(`obs.${x.status}`), obTone(x.status))], [k.s('Opened on', 'Ouverte le'), k.time(x.createdAt)], [k.t('obCommanderIs'), person(x.commander)], [k.s('Protocol', 'Protocole'), x.protocolRef ? `${refText(x.protocolRef)}${x.protocolVersion ? ` v${x.protocolVersion}` : ''}` : toned(k.s('None attached', 'Aucun protocole joint'), 'waiting')], [k.s('Closing review', 'Revue de clôture'), x.reviewRef ?? k.s('Not closed', 'Non clôturée')]] },
        ...(d?.trend.some((q) => q.value !== 0) ? [{ type: 'months' as const, title: `${conditionText(x.conditionCode, c.lang)}, ${k.s('all reported cases by month', 'tous les cas signalés par mois')}`, points: d.trend.map((q) => ({ label: k.monthLabel(q.month), key: q.month, value: cell(q) })), note: rule(c, b!) }] : []),
        { type: 'table', title: k.s('Actions', 'Actions'), columns: taskColumns(c), rows: taskRows(c, x.tasks), empty: k.s('No action has been recorded yet.', 'Aucune action enregistrée.') },
        { type: 'sign', title: k.s('Approval', 'Validation'), people: [k.t('obCommanderIs')] },
      ],
    });
  },
};
export const outbreaks: Definition = {
  kind: 'OUTBREAK_LIST', capability: 'surveillance.outbreaks.read', choices: (c) => [rowsChoice(c)],
  build: async (c, v) => {
    const k = kit(c), n = rowsOf(v), [r, list] = await Promise.all([get<Record<string, number>>(`${O}/report`), first<Incident>(`${O}/incidents`, n)]);
    return k.doc({
      kind: 'OUTBREAK_LIST', capability: 'surveillance.outbreaks.read', aggregate: true, place: k.nation, title: k.s('Outbreaks and response', 'Flambées et riposte'), period: { label: k.s('Current position', 'Position actuelle') }, sources: [sourceOf(k.s('Outbreak response register', 'Registre de riposte'))],
      blocks: [
        { type: 'figures', title: k.t('obSummary'), items: [k.f('obRepConf', r.confirmed, 'act'), k.f('obRepOverdue', r.tasksOverdue, 'act'), k.f('obRepInv', r.investigating, 'wait'), k.f('obRepNoAction', r.noActionYet, 'wait'), k.f('obRepOpen', r.openIncidents), k.f('obRepOut', r.ruledOut), k.f('obRepClosed', r.closed), k.f('obRepLatency', r.meanHoursToFirstAction, 'plain', 'h')] },
        { type: 'table', title: k.t('obIncidents'), total: r.incidents, more: list.more, columns: [{ label: k.t('obRef') }, { label: k.t('obCondition'), grow: 1 }, { label: k.t('obStatus') }, { label: k.s('Opened', 'Ouverte le') }, { label: k.s('Actions', 'Actions'), align: 'right' }, { label: k.s('Overdue', 'En retard'), align: 'right' }], rows: list.items.map((x) => [x.incidentRef, conditionText(x.conditionCode, c.lang), toned(k.t(`obs.${x.status}`), obTone(x.status)), k.date(x.createdAt), num(x.tasks.length), red(num(x.tasks.filter((q) => q.overdue).length))]) },
      ],
    });
  },
};

interface LabResult { resultId: string; specimenRef: string; testCode: string; methodCode: string; resultValue: string; interpretation: string; resultKind: string; sourceVersion: number; state: string; reasonCode: string | null; effective: boolean; receivedBy: string; verifiedBy: string | null; receivedAt: string; verifiedAt: string | null; systemUri: string }
const L = `${S}/laboratory`;
const TESTS: Record<string, string> = { 'cholera-culture': 'Culture du choléra', 'malaria-rdt': 'Test rapide du paludisme', 'malaria-smear': 'Frottis du paludisme', 'measles-igm': 'IgM de la rougeole', 'yellow-fever-igm': 'IgM de la fièvre jaune', 'meningitis-pcr': 'PCR de la méningite' };
const testName = (s: string, lang: string) => { if (lang === 'fr' && TESTS[s]) return TESTS[s]; const q = s.replace(/[-_]/g, ' '); return q[0].toUpperCase() + q.slice(1).replace(/\b(rdt|igm|igg|pcr|dst|afb)\b/gi, (x) => x.toUpperCase().replace('IGM', 'IgM').replace('IGG', 'IgG')); };
const lbTone = (i: string): Tone => (i === 'POSITIVE' ? 'critical' : i === 'NEGATIVE' ? 'good' : 'waiting');
export const labResult: Definition = {
  kind: 'LABORATORY_RESULT', capability: 'surveillance.laboratory.read',
  build: async (c) => {
    const k = kit(c), x = await get<LabResult>(`${L}/results/${encodeURIComponent(c.recordId ?? '')}`), verified = x.state === 'VERIFIED';
    return k.doc({
      kind: 'LABORATORY_RESULT', capability: 'surveillance.laboratory.read', personal: true, title: k.s('Laboratory result', 'Résultat de laboratoire'), subtitle: testName(x.testCode, c.lang), sources: [sourceOf(k.s('Laboratory register', 'Registre du laboratoire'), x.receivedAt)],
      blocks: [
        ...(verified ? [] : [{ type: 'text' as const, tone: (x.state === 'UNVERIFIED' ? 'waiting' : 'critical') as Tone, text: x.state === 'UNVERIFIED' ? k.s('Not verified yet. Do not decide on treatment or notification from this slip.', 'Résultat non vérifié. Ne fondez ni traitement ni notification sur ce document.') : `${k.t(`lbs.${x.state}`)}. ${k.s('Do not use this slip.', 'N’utilisez pas ce document.')}` }]),
        { type: 'facts', title: k.s('Result', 'Résultat'), items: [[k.t('lbTest'), testName(x.testCode, c.lang)], [k.t('lbInterp'), toned(k.t(`lbi.${x.interpretation}`), lbTone(x.interpretation))], [k.s('Measured', 'Valeur'), c.lang === 'fr' ? ({ 'not detected': 'non détecté', detected: 'détecté' }[x.resultValue] ?? x.resultValue) : x.resultValue], [k.s('Method', 'Méthode'), x.methodCode], [k.t('lbSpecimen'), refText(x.specimenRef)], [k.t('lbVersion'), `${x.sourceVersion} · ${k.t(`lbk.${x.resultKind}`)}`]] },
        { type: 'facts', title: k.s('Verification', 'Vérification'), items: [[k.t('status'), toned(k.t(`lbs.${x.state}`), verified ? 'good' : x.state === 'UNVERIFIED' ? 'waiting' : 'critical')], [k.s('Received', 'Reçu le'), k.time(x.receivedAt)], [k.s('Verified on', 'Vérifié le'), k.time(x.verifiedAt)], [k.s('Verified by', 'Vérifié par'), x.verifiedBy ? person(x.verifiedBy) : '']] },
        { type: 'sign', people: [k.s('Biologist', 'Biologiste')] },
      ],
    });
  },
};
export const labSummary: Definition = {
  kind: 'LABORATORY_SUMMARY', capability: 'surveillance.laboratory.report.read',
  choices: (c) => { const k = kit(c), m = monthsBack(24); return [{ id: 'month', label: k.w('period'), kind: 'select', value: m[0], options: m.map((q) => ({ value: q, label: k.monthLong(q) })) }]; },
  build: async (c, v) => {
    interface Row { testCode: string; verifiedEffective: number; positive: number; negative: number; indeterminate: number; pendingVerification: number; corrected: number; denominator: number | null; positivityPercent: number | null; note: string }
    const k = kit(c), x = await get<{ rows: Row[] }>(`${L}/report?period=${v.month}`), sum = (f: (r: Row) => number) => num(x.rows.reduce((n, r) => n + f(r), 0));
    const end = v.month === today().slice(0, 7) ? today() : `${v.month}-${new Date(Number(v.month.slice(0, 4)), Number(v.month.slice(5)), 0).getDate()}`;
    return k.doc({
      kind: 'LABORATORY_SUMMARY', capability: 'surveillance.laboratory.report.read', aggregate: true, place: k.nation, title: k.s('Laboratory summary', 'Synthèse du laboratoire'), period: { label: k.monthLong(v.month), start: `${v.month}-01`, end }, sources: [sourceOf(k.s('Laboratory register', 'Registre du laboratoire'))],
      blocks: [
        { type: 'figures', title: k.s('All tests', 'Tous les examens'), items: [{ label: k.t('lbPositive'), value: sum((r) => r.positive) }, { label: k.t('lbPending'), value: sum((r) => r.pendingVerification), tone: toneFor(sum((r) => r.pendingVerification), 'wait') }, { label: k.t('lbVerifiedTotal'), value: sum((r) => r.verifiedEffective) }, { label: k.t('lbCorrected'), value: sum((r) => r.corrected) }] },
        { type: 'bars', title: k.s('Positive results by test', 'Résultats positifs par examen'), items: x.rows.map((r) => ({ label: testName(r.testCode, c.lang), key: r.testCode, value: num(r.positive) })) },
        { type: 'table', title: k.t('lbPositivity'), empty: k.t('lbNone'), note: k.t('lbReportHelp'), columns: [{ label: k.t('lbTest'), grow: 1 }, ...['lbVerifiedTotal', 'lbPositive', 'lbNegative', 'lbIndeterminate', 'lbPending', 'lbDenominator', 'lbPositivityPct'].map((q) => ({ label: k.t(q), align: 'right' as const }))],
          rows: x.rows.map((r) => [testName(r.testCode, c.lang), num(r.verifiedEffective), num(r.positive), num(r.negative), num(r.indeterminate), { ...num(r.pendingVerification), tone: r.pendingVerification ? 'waiting' : undefined }, num(r.denominator), num(r.positivityPercent, 'MISSING', '%')]) },
      ],
    });
  },
};

interface Contact { contactId: string; personLink: string; exposureDate: string; exposureKind: string; assignee: string | null; outcome: string | null; outcomeAt: string | null; escalated: boolean; escalationAcknowledgedAt: string | null }
interface SetView { incidentId: string; incidentRef: string; conditionCode: string; retentionUntil: string; restricted: boolean; closedAt: string | null; contacts: number; assigned: number }
export const contactList: Definition = {
  kind: 'CONTACT_LIST', capability: 'surveillance.contacts.read',
  choices: async (c) => { const k = kit(c), sets = await first<SetView>(`${S}/contacts/sets`, 200); return [{ id: 'incident', label: k.s('Outbreak', 'Flambée'), kind: 'select', value: sets.items[0]?.incidentId ?? '', options: sets.items.length ? sets.items.map((s) => ({ value: s.incidentId, label: `${s.incidentRef} · ${conditionText(s.conditionCode, c.lang)}` })) : [{ value: '', label: k.s('No contact list', 'Aucune liste') }] }, rowsChoice(c)]; },
  build: async (c, v) => {
    const k = kit(c), n = rowsOf(v), page = v.incident ? await firstIn<{ set: SetView; contacts: Contact[] }, Contact>(`${S}/contacts/incidents/${encodeURIComponent(v.incident)}`, n, (b) => b.contacts) : null, x = page?.body ?? null, list = page?.items ?? [];
    return k.doc({
      kind: 'CONTACT_LIST', capability: 'surveillance.contacts.read', personal: true, title: k.s('Contact list', 'Liste des contacts'), subtitle: x ? `${x.set.incidentRef} · ${conditionText(x.set.conditionCode, c.lang)}` : undefined, sources: [sourceOf(k.s('Contact register', 'Registre des contacts'))],
      blocks: [
        ...(x ? [{ type: 'figures' as const, title: k.t('ctSummary'), items: [k.f('ctRepContacts', x.set.contacts), k.f('ctRepAssigned', x.set.assigned), { label: k.s('Not assigned', 'Non attribués'), value: num(x.set.contacts - x.set.assigned), tone: toneFor(num(x.set.contacts - x.set.assigned), 'wait') }, { label: k.t('ctRepUnreachable'), value: num(list.filter((q) => q.outcome === 'UNREACHABLE').length), tone: toneFor(num(list.filter((q) => q.outcome === 'UNREACHABLE').length), 'act') }] }] : []),
        { type: 'table', title: k.t('ctContacts'), total: x?.set.contacts, more: page?.more, columns: [{ label: k.t('ctPersonShort'), grow: 1 }, { label: k.t('ctExposureDate') }, { label: k.t('ctKind') }, { label: k.t('ctAssignee') }, { label: k.t('ctOutcome') }, { label: k.s('Visited (tick)', 'Visité (cocher)') }], rows: list.map((q) => [q.personLink, k.date(q.exposureDate), k.t(`ctk.${q.exposureKind}`), q.assignee ? person(q.assignee) : toned(k.s('Nobody', 'Personne'), 'waiting'), q.outcome ? toned(k.t(`cto.${q.outcome}`), q.outcome === 'UNREACHABLE' || q.outcome === 'SYMPTOMATIC' ? 'critical' : 'good') : toned(k.w('waiting'), 'waiting'), '']) },
        ...(x ? [{ type: 'text' as const, text: k.s(`These data are kept until ${k.date(x.set.retentionUntil)}. Destroy this paper by then.`, `Ces données sont conservées jusqu’au ${k.date(x.set.retentionUntil)}. Détruisez ce papier au plus tard à cette date.`) }] : []),
      ],
    });
  },
};
export { facilityNames, person };

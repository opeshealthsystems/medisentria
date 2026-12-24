import { conditionText, refText } from '../../format';
import { reasonText } from '../../codes';
import { cell, dates, daysAgo, first, firstIn, get, kit, monthsBack, endOfMonth, pct, query, rowsChoice, rowsOf, sourceOf, today, toned, toneFor, type Block, type Ctx, type Definition } from './kit';
import { num, type Cell, type FigureItem, type Num, type Tone } from '../model';
import { facilityNames } from './names';
import { person, taskColumns, taskRows } from './surveillance';

const C = '/logistics/commodities';
interface Position { productCode: string; lotRef: string; locationRef: string; baseQuantity: number | null; baseUnit: string | null; quantity: number; unit: string; expiryDate: string | null; daysOfStock: number | null; status: string; health: string; observedAt: string }
/** Medicines by the name on the shelf; a code nobody has named stays a code. */
const PRODUCTS: Record<string, [string, string]> = { 'ACT-ADULT': ['Malaria treatment, adult', 'Traitement du paludisme, adulte'], 'ACT-CHILD': ['Malaria treatment, child', 'Traitement du paludisme, enfant'], 'ORS-SACHET': ['Oral rehydration salts', 'Sels de réhydratation orale'], 'RDT-MAL': ['Malaria rapid test', 'Test rapide du paludisme'], 'AMOXICILLIN-250': ['Amoxicillin 250 mg', 'Amoxicilline 250 mg'], 'PARACETAMOL-500': ['Paracetamol 500 mg', 'Paracétamol 500 mg'], 'ZINC-20': ['Zinc 20 mg', 'Zinc 20 mg'] };
export const product = (code: string, lang: string) => { const n = PRODUCTS[code]?.[lang === 'fr' ? 1 : 0]; return n ? `${n} (${code})` : code; };
const stockTone = (x: Position): Tone => (x.status === 'STOCKOUT' || x.status === 'EXPIRED' || x.health === 'STOCKOUT' || x.health === 'EXPIRED' ? 'critical' : /UNDER|RISK|STALE|NOT_APPROVED/.test(`${x.status} ${x.health}`) ? 'waiting' : /OK|ADEQUATE/.test(`${x.status} ${x.health}`) ? 'good' : 'plain');
const rank: Record<Tone, number> = { critical: 0, waiting: 1, plain: 2, info: 2, good: 3 };
export const stock: Definition = {
  kind: 'STOCK_REPORT', capability: 'logistics.commodities.report.read', choices: (c) => [rowsChoice(c)],
  build: async (c, v) => {
    const k = kit(c), n = rowsOf(v), r = await get<Record<string, number | string | null>>(`${C}/report`);
    const list: Position[] = []; let next: number | null = null, more = false;
    if (c.can('logistics.commodities.read')) { do { const b: { items: Position[]; nextCursor: number | null } = await get(`${C}/positions${query({ cursor: next === null ? undefined : String(next) })}`); list.push(...b.items); next = b.nextCursor; } while (next !== null && list.length < n); more = next !== null || list.length > n; }
    const rows = list.slice(0, n).sort((a, b) => rank[stockTone(a)] - rank[stockTone(b)] || a.productCode.localeCompare(b.productCode)), place = await facilityNames(rows.map((x) => x.locationRef));
    const soon = (d: string | null): Cell => { if (!d) return k.w('missing'); const left = (new Date(d).getTime() - Date.now()) / 864e5; return left < 0 ? toned(k.date(d), 'critical') : left < 90 ? toned(k.date(d), 'waiting') : k.date(d); };
    return k.doc({ kind: 'STOCK_REPORT', capability: 'logistics.commodities.report.read', aggregate: true, title: k.s('Stock and expiry report', 'Rapport sur les stocks et les péremptions'), place: k.nation, period: { label: k.s('Current position', 'Position actuelle') }, sources: [sourceOf(k.s('Stock register', 'Registre des stocks'), r.sourceWatermark as string | null)],
      blocks: [
        { type: 'figures', title: k.t('cmdSummary'), items: [k.f('cmdRepStockouts', r.stockouts, 'act'), k.f('cmdRepExpired', r.expired, 'act'), k.f('cmdRepExpiryRisk', r.expiryRisk, 'wait'), k.f('cmdRepUnderstock', r.understock, 'wait'), k.f('cmdRepStale', r.stale, 'wait'), { ...k.f('cmdRepNotReporting', r.activeFacilitiesNotReporting, 'wait'), note: k.s(`of ${r.activeFacilities} active facilities`, `sur ${r.activeFacilities} établissements actifs`) }, k.f('cmdRepOverstock', r.overstock), k.f('cmdRepMedianDays', r.medianDaysOfStock)] },
        ...(list.length ? [{ type: 'table' as const, title: k.s('Stock by product and place, most urgent first', 'Stock par produit et par lieu, le plus urgent en premier'), total: r.positions as number, more, columns: [{ label: k.t('cmdProduct'), grow: 1 }, { label: k.t('cmdLocation'), grow: 1 }, { label: k.t('cmdLot') }, { label: k.t('cmdBaseQuantity'), align: 'right' as const }, { label: k.t('cmdDaysOfStock'), align: 'right' as const }, { label: k.t('cmdExpiry') }, { label: k.t('cmdStatus') }],
          rows: rows.map((x): Cell[] => [product(x.productCode, c.lang), place(x.locationRef), x.lotRef, num(x.baseQuantity ?? null), num(x.daysOfStock), soon(x.expiryDate), toned(k.t(`cmds.${x.status !== 'OK' ? x.status : x.health}`), stockTone(x))]) }] : []),
      ] });
  },
};

const F = '/logistics/cold-chain';
interface Reading { sensorRef: string; lotRef: string; reading: number; unit: string; observedAt: string; assessment: string; sensorState: string }
interface Excursion { lotRef: string; productRef: string; sensorRef: string; locationRef: string; minC: number | null; maxC: number | null; detectedAt: string; state: string; readings: Reading[] }
export const cold: Definition = {
  kind: 'COLD_CHAIN_REPORT', capability: 'logistics.cold-chain.report.read', choices: (c) => [rowsChoice(c)],
  build: async (c, v) => {
    const k = kit(c), n = rowsOf(v), see = c.can('logistics.cold-chain.read'), r = await get<Record<string, number | null>>(`${F}/report`);
    const [ex, rd] = see ? await Promise.all([first<Excursion>(`${F}/excursions`, 100), first<Reading>(`${F}/readings`, n)]) : [{ items: [], more: false }, { items: [], more: false }];
    const deg = (q: number | null | undefined) => (q == null ? k.w('missing') : `${q.toLocaleString(c.lang === 'fr' ? 'fr-FR' : 'en-GB')}\u00a0°C`), worst = (x: Excursion) => x.readings.reduce<number | null>((a, q) => (a === null || Math.abs(q.reading - ((x.minC ?? 2) + (x.maxC ?? 8)) / 2) > Math.abs(a - ((x.minC ?? 2) + (x.maxC ?? 8)) / 2) ? q.reading : a), null);
    const open = (s: string) => !['RECONCILED', 'RELEASED', 'DISCARDED'].includes(s);
    // The newest reading of each fridge, side by side: the picture that a store keeper looks for.
    const latest = [...new Map([...rd.items].reverse().map((q) => [q.sensorRef, q])).values()].sort((a, b) => a.sensorRef.localeCompare(b.sensorRef)).slice(0, 40);
    return k.doc({ kind: 'COLD_CHAIN_REPORT', capability: 'logistics.cold-chain.report.read', aggregate: true, title: k.s('Cold chain temperature report', 'Rapport de température de la chaîne du froid'), place: k.nation, period: { label: k.s('Current position', 'Position actuelle') }, sources: [sourceOf(k.s('Temperature sensors', 'Capteurs de température'), rd.items[0]?.observedAt)],
      blocks: [
        { type: 'figures', title: k.t('ccSummary'), items: [k.f('ccRepOpenExcursions', r.openExcursions, 'act'), k.f('ccRepAwaiting', r.awaitingQuarantineRequest, 'act'), k.f('ccRepOpenQuarantines', r.openQuarantines, 'wait'), k.f('ccRepUncalibrated', r.uncalibratedSensorAlerts, 'wait'), k.f('ccRepSilent', r.sensorsSilent, 'wait'), k.f('ccRepNever', r.sensorsNeverReported, 'wait'), k.f('ccRepExcursions', r.excursions), k.f('ccRepDiscarded', r.discarded)] },
        ...(see ? [
          { type: 'table' as const, title: k.s('Temperature excursions', 'Excursions de température'), more: ex.more, total: r.excursions, empty: k.s('No excursion.', 'Aucune excursion.'), columns: [{ label: k.t('ccSensor') }, { label: k.t('ccProduct'), grow: 1 }, { label: k.t('ccLot') }, { label: k.s('Allowed', 'Autorisé') }, { label: k.s('Measured', 'Mesuré') }, { label: k.t('ccDetected') }, { label: k.t('ccStatus') }], rows: ex.items.map((x): Cell[] => [x.sensorRef, refText(x.productRef), x.lotRef, `${deg(x.minC)} – ${deg(x.maxC)}`, toned(deg(worst(x)), 'critical'), k.time(x.detectedAt), toned(k.t(`ccs.${x.state}`), open(x.state) ? (x.state === 'DETECTED' ? 'critical' : 'waiting') : 'good')]) },
          { type: 'bars' as const, title: k.s('Newest reading of each sensor', 'Dernière mesure de chaque capteur'), items: latest.map((q) => ({ label: `${q.sensorRef}, ${k.time(q.observedAt)}`, key: q.sensorRef, value: num(q.reading, 'MISSING', '°C'), tone: q.assessment === 'EXCURSION' ? 'critical' as const : q.assessment === 'WITHIN_LIMITS' ? 'good' as const : 'waiting' as const })) },
          { type: 'table' as const, title: k.s('Readings, newest first', 'Mesures, les plus récentes d’abord'), total: r.readings, more: rd.more, columns: [{ label: k.t('ccSensor'), grow: 1 }, { label: k.s('Time', 'Heure') }, { label: k.t('ccLot') }, { label: k.s('Temperature', 'Température'), align: 'right' as const }, { label: k.t('ccStatus') }], rows: rd.items.map((q): Cell[] => { const bad = q.assessment === 'EXCURSION'; return [q.sensorRef, k.time(q.observedAt), q.lotRef, bad ? toned(deg(q.reading), 'critical') : deg(q.reading), bad ? toned(k.s('Outside the limits', 'Hors limites'), 'critical') : q.assessment === 'WITHIN_LIMITS' ? toned(k.s('Within the limits', 'Dans les limites'), 'good') : toned(k.t(`ccs.${q.assessment}`), 'waiting')]; }) },
        ] : []),
      ] });
  },
};

const E = '/emergencies/coordination';
interface Emergency { emergencyId: string; emergencyRef: string; title: string; status: string; coordinator: string; level: string | null; levelRequests: { level: string; reasonCode: string; requestedAt: string; state: string }[]; actions: { title: string; actionOwner: string; dueAt: string; state: string; overdue: boolean }[]; resources: { kind: string; quantity: number; requestedBy: string; state: string }[]; communications: { audience: string; textRef: string; state: string }[]; createdAt: string }
export const emergency: Definition = {
  kind: 'EMERGENCY_SITUATION', capability: 'emergencies.coordination.read',
  choices: async (c) => { if (c.pageKind === 'record') return []; const k = kit(c), l = await first<Emergency>(`${E}/emergencies`, 100); return [{ id: 'event', label: k.s('Emergency', 'Urgence'), kind: 'select', options: l.items.length ? l.items.map((x) => ({ value: x.emergencyId, label: `${x.emergencyRef} · ${x.title}` })) : [{ value: '', label: k.s('No emergency', 'Aucune urgence') }] }]; },
  build: async (c, v) => {
    const k = kit(c), id = c.pageKind === 'record' ? c.recordId : v.event, source = [sourceOf(k.s('Emergency coordination register', 'Registre de coordination des urgences'))];
    if (!id) return k.doc({ kind: 'EMERGENCY_SITUATION', capability: 'emergencies.coordination.read', title: k.s('Emergency situation report', 'Rapport de situation d’urgence'), sources: source, blocks: [{ type: 'text', text: k.s('No emergency has been opened.', 'Aucune urgence n’a été ouverte.') }] });
    const x = await get<Emergency>(`${E}/emergencies/${encodeURIComponent(id)}`), late = num(x.actions.filter((q) => q.overdue).length), wait = num(x.resources.filter((q) => q.state !== 'FULFILLED').length);
    return k.doc({ kind: 'EMERGENCY_SITUATION', capability: 'emergencies.coordination.read', aggregate: true, title: k.s('Emergency situation report', 'Rapport de situation d’urgence'), subtitle: `${x.title} · ${x.emergencyRef}`, sources: source,
      blocks: [
        { type: 'facts', title: k.s('The emergency', 'L’urgence'), items: [[k.t('ecLevel'), toned(k.t(`ecl.${x.level ?? 'NONE'}`), x.level === 'LEVEL_3' || x.level === 'LEVEL_2' ? 'critical' : 'waiting')], [k.t('ecStatus'), toned(k.t(`ecs.${x.status}`), x.status === 'OPEN' ? 'waiting' : 'good')], [k.s('Opened on', 'Ouverte le'), k.time(x.createdAt)], [k.s('Coordinator', 'Coordonnateur'), person(x.coordinator)]] },
        { type: 'figures', title: k.s('Response', 'Riposte'), items: [{ label: k.s('Actions overdue', 'Actions en retard'), value: late, tone: toneFor(late, 'act') }, { label: k.s('Resources still missing', 'Ressources encore attendues'), value: wait, tone: toneFor(wait, 'wait') }, { label: k.s('Actions', 'Actions'), value: num(x.actions.length) }, { label: k.s('Messages issued', 'Messages publiés'), value: num(x.communications.filter((q) => q.state === 'ISSUED').length) }] },
        { type: 'table', title: k.t('ecActions'), columns: taskColumns(c), rows: taskRows(c, x.actions, (s) => k.t(`ecs.${s}`)), empty: k.s('No action has been recorded yet.', 'Aucune action enregistrée.') },
        { type: 'table', title: k.t('ecResources'), empty: k.s('No resource was requested.', 'Aucune ressource demandée.'), columns: [{ label: k.t('ecKind'), grow: 1 }, { label: k.t('ecQuantity'), align: 'right' }, { label: k.t('ecRequestedBy') }, { label: k.t('ecStatus') }], rows: x.resources.map((q) => [refText(q.kind), num(q.quantity), person(q.requestedBy), toned(k.t(`ecs.${q.state}`), q.state === 'FULFILLED' ? 'good' : 'waiting')]) },
        { type: 'table', title: k.t('ecLevels'), columns: [{ label: k.t('ecLevel') }, { label: k.t('ecReason'), grow: 1 }, { label: k.s('Asked on', 'Demandé le') }, { label: k.t('ecStatus') }], rows: x.levelRequests.map((q) => [k.t(`ecl.${q.level}`), reasonText(q.reasonCode, c.lang) || q.reasonCode, k.time(q.requestedAt), k.t(`ecs.${q.state}`)]) },
        { type: 'sign', title: k.s('Approval', 'Validation'), people: [k.s('Coordinator', 'Coordonnateur')] },
      ] });
  },
};

interface ByStatus { status: string; reports: number; seriousness?: string; reportType?: string }
const serious = (c: Ctx, r: { serious: number }): Block[] => (r.serious > 0 ? [{ type: 'text', tone: 'critical', text: kit(c).s(`${r.serious} serious reports. A report is a suspicion: it does not prove that the product was the cause.`, `${r.serious} déclarations graves. Une déclaration est une suspicion : elle ne prouve pas que le produit est en cause.`) }] : []);
export const medicine: Definition = {
  kind: 'MEDICINE_SAFETY_REPORT', capability: 'surveillance.pharmacovigilance.report.read',
  build: async (c) => {
    const k = kit(c), r = await get<Record<string, number | null> & { serious: number; byStatus: ByStatus[] }>('/surveillance/pharmacovigilance/report');
    return k.doc({ kind: 'MEDICINE_SAFETY_REPORT', capability: 'surveillance.pharmacovigilance.report.read', aggregate: true, place: k.nation, title: k.s('Medicine safety report', 'Rapport sur la sécurité des médicaments'), period: { label: k.s('Everything recorded, to date', 'Tout ce qui est enregistré, à ce jour') }, sources: [sourceOf(k.s('Medicine safety register', 'Registre de pharmacovigilance'))],
      blocks: [...serious(c, r), { type: 'figures', title: k.t('pvSummary'), items: [k.f('pvRepUrgent', r.urgentAwaitingAssessment, 'act'), k.f('pvRepSerious', r.serious, 'act'), k.f('pvRepAwaiting', r.awaitingAssessment, 'wait'), k.f('pvRepAssessed', r.assessed), k.f('pvRepTotal', r.reports), k.f('pvRepAdr', r.adr), k.f('pvRepQuality', r.quality), k.f('pvRepLatency', r.meanHoursToAssessment, 'plain', 'h')] },
        { type: 'figures', title: k.t('pvSignalsSummary'), items: [k.f('pvRepSignals', r.signalsForReview, 'wait'), k.f('pvRepSignalsReviewed', r.signalsReviewed), k.f('pvRepInvestigated', r.signalsInvestigated), k.f('pvRepDismissed', r.signalsDismissed)] },
        { type: 'table', title: k.t('pvByStatus'), empty: k.t('pvNone'), columns: [{ label: k.t('pvType'), grow: 1 }, { label: k.t('pvStatus'), grow: 1 }, { label: k.t('sumCount'), align: 'right' }], rows: r.byStatus.map((b) => [k.t(`pvt.${b.reportType}`), k.t(`pvs.${b.status}`), num(b.reports)]) }, { type: 'text', text: k.t('pvSignalNote') }] });
  },
};
export const vaccineSafety: Definition = {
  kind: 'VACCINE_SAFETY_REPORT', capability: 'surveillance.vaccine-safety.report.read',
  build: async (c) => {
    const k = kit(c), r = await get<Record<string, number | null> & { serious: number; byStatus: ByStatus[] }>('/surveillance/vaccine-safety/report');
    return k.doc({ kind: 'VACCINE_SAFETY_REPORT', capability: 'surveillance.vaccine-safety.report.read', aggregate: true, place: k.nation, title: k.s('Vaccine safety report', 'Rapport sur la sécurité des vaccins'), period: { label: k.s('Everything recorded, to date', 'Tout ce qui est enregistré, à ce jour') }, sources: [sourceOf(k.s('Vaccine safety register', 'Registre de la sécurité vaccinale'))],
      blocks: [...serious(c, r), { type: 'figures', title: k.t('vsSummary'), items: [k.f('vsRepUrgent', r.urgentAwaitingAssessment, 'act'), k.f('vsRepSerious', r.serious, 'act'), k.f('vsRepAwaiting', r.awaitingAssessment, 'wait'), k.f('vsRepUnknown', r.unknownExposure, 'wait'), k.f('vsRepTotal', r.reports), k.f('vsRepNonSerious', r.nonSerious), k.f('vsRepAssessed', r.assessed), k.f('vsRepLatency', r.meanHoursToAssessment, 'plain', 'h')] },
        { type: 'table', title: k.t('vsByStatus'), empty: k.t('vsNone'), columns: [{ label: k.t('vsSeriousness'), grow: 1 }, { label: k.t('vsStatus'), grow: 1 }, { label: k.t('sumCount'), align: 'right' }], rows: r.byStatus.map((b) => [toned(k.t(`vsr.${b.seriousness}`), b.seriousness === 'SERIOUS' ? 'critical' : 'plain'), k.t(`vss.${b.status}`), num(b.reports)]) }] });
  },
};

interface PRow { facilityRef: string; officialCode: string | null; expected: number; received: number; completenessPercent: string; timelinessPercent: string | null; casesReported: number | null; status: string; openTasks: number; unusual?: boolean; month?: string | null }
const months = (c: Ctx, n: number, start = 0) => { const k = kit(c), m = monthsBack(n); return { value: m[start], options: m.map((q) => ({ value: q, label: k.monthLong(q) })) }; };
export const performance: Definition = {
  kind: 'PERFORMANCE_REPORT', capability: 'reports.facility-performance.report.read',
  choices: (c) => { const k = kit(c); return [{ id: 'from', label: k.w('from'), kind: 'select', ...months(c, 24, 1) }, { id: 'to', label: k.w('to'), kind: 'select', ...months(c, 24, 1) }]; },
  build: async (c, v) => {
    const k = kit(c), [from, to] = v.from > v.to ? [v.to, v.from] : [v.from, v.to], r = await get<{ rows: PRow[]; facilitiesNoReport: number; excludedIneligible: number; overallCompletenessPercent: string | null }>(`/reports/performance/report${query({ period: from, periodEnd: to !== from ? to : undefined })}`);
    const place = await facilityNames(r.rows.map((x) => x.facilityRef)), monthly = r.rows.some((x) => x.month), order: Record<string, number> = { NO_REPORT_RECEIVED: 0, INCOMPLETE: 1, COMPLETE_BUT_LATE_OR_POOR: 2, NOT_YET_DUE: 3, ON_TRACK: 4 }, tone = (s: string): Tone => (s === 'ON_TRACK' ? 'good' : s === 'NO_REPORT_RECEIVED' ? 'critical' : s === 'NOT_YET_DUE' ? 'plain' : 'waiting');
    const rows = [...r.rows].sort((a, b) => (order[a.status] ?? 9) - (order[b.status] ?? 9)), scored = (q: Num): Num => ({ ...q, tone: q.n === null ? undefined : q.n >= 90 ? 'good' : q.n >= 80 ? 'waiting' : 'critical' });
    return k.doc({ kind: 'PERFORMANCE_REPORT', capability: 'reports.facility-performance.report.read', aggregate: true, place: k.nation, title: k.s('Facility reporting performance', 'Performance des établissements'), period: { label: from === to ? k.monthLong(from) : `${k.monthLong(from)} – ${k.monthLong(to)}`, start: `${from}-01`, end: endOfMonth(to) }, sources: [sourceOf(k.s('Facility reports received', 'Rapports reçus des établissements'))],
      blocks: [{ type: 'figures', items: [k.f('perfNoReportCount', r.facilitiesNoReport, 'act'), { label: k.t('perfOverall'), value: pct(r.overallCompletenessPercent) }, { label: k.t('perfTasks') === 'perfTasks' ? k.t('perfOpenTasks') : k.t('perfTasks'), value: num(r.rows.reduce((n, x) => n + x.openTasks, 0)), tone: toneFor(num(r.rows.reduce((n, x) => n + x.openTasks, 0)), 'wait') }, k.f('perfExcluded', r.excludedIneligible)] },
        { type: 'table', title: k.s('Facilities, those needing action first', 'Établissements, ceux qui demandent une action en premier'), total: rows.length, columns: [{ label: k.t('perfFacility'), grow: 1 }, ...(monthly ? [{ label: k.t('perfPeriod') }] : []), { label: k.t('perfReceived'), align: 'right' }, { label: k.t('perfCompleteness'), align: 'right' }, { label: k.t('perfTimeliness'), align: 'right' }, { label: k.t('perfCasesReported'), align: 'right' }, { label: k.t('status') }],
          rows: rows.slice(0, 500).map((x): Cell[] => [place(x.facilityRef) || (x.officialCode ?? ''), ...(monthly ? [x.month ? k.monthLong(x.month) : ''] : []), `${x.received} / ${x.expected}`, scored(pct(x.completenessPercent)), scored(pct(x.timelinessPercent)), num(x.casesReported), toned(k.t(`perfs.${x.status}`) + (x.unusual ? `, ${k.t('perfUnusual').toLowerCase()}` : ''), x.unusual && tone(x.status) === 'good' ? 'waiting' : tone(x.status))]) }] });
  },
};
export const quality: Definition = {
  kind: 'DATA_QUALITY_REPORT', capability: 'reports.data-quality.report.read', choices: (c) => [rowsChoice(c)],
  build: async (c, v) => {
    const k = kit(c), see = c.can('reports.data-quality.read'), r = await get<{ unresolvedByRule: Record<string, number>; unresolvedBySeverity: Record<string, number>; resolved: number; detectedByMonth: Record<string, number> }>('/reports/data-quality/report');
    const l = see ? await first<{ ruleCode: string; severity: string; observed: string; state: string; createdAt: string }>('/reports/data-quality/issues', rowsOf(v)) : null, open = Object.values(r.unresolvedBySeverity ?? {}).reduce((a, b) => a + b, 0);
    const ms = Object.entries(r.detectedByMonth ?? {}).sort(([a], [b]) => a.localeCompare(b)).slice(-12);
    return k.doc({ kind: 'DATA_QUALITY_REPORT', capability: 'reports.data-quality.report.read', aggregate: true, place: k.nation, title: k.s('Data quality report', 'Rapport sur la qualité des données'), period: { label: k.s('Everything recorded, to date', 'Tout ce qui est enregistré, à ce jour') }, sources: [sourceOf(k.s('Data quality checks', 'Contrôles de qualité des données'))],
      blocks: [{ type: 'figures', items: [{ label: k.s('Serious problems open', 'Problèmes graves ouverts'), value: num(r.unresolvedBySeverity?.HIGH ?? 0), tone: toneFor(num(r.unresolvedBySeverity?.HIGH ?? 0), 'act') }, { label: k.s('Medium problems open', 'Problèmes moyens ouverts'), value: num(r.unresolvedBySeverity?.MEDIUM ?? 0), tone: toneFor(num(r.unresolvedBySeverity?.MEDIUM ?? 0), 'wait') }, { label: k.t('dqUnresolved'), value: num(open) }, k.f('dqResolved', r.resolved)] },
        { type: 'bars', title: k.t('dqUnresolved'), items: Object.entries(r.unresolvedByRule ?? {}).sort((a, b) => b[1] - a[1]).map(([q, n]) => ({ label: k.t(`dqr.${q}`), key: q, value: num(n) })) },
        ...(ms.length ? [{ type: 'months' as const, title: k.t('dqTrend'), points: ms.map(([m, n]) => ({ label: k.monthLabel(m), key: m, value: num(n) })) }] : []),
        ...(l ? [{ type: 'table' as const, title: k.t('dqIssues'), more: l.more, total: null, columns: [{ label: k.t('dqRule'), grow: 1 }, { label: k.t('dqSeverity') }, { label: k.t('dqObserved'), grow: 1 }, { label: k.s('Found on', 'Constaté le') }, { label: k.t('status') }], rows: l.items.map((x): Cell[] => [k.t(`dqr.${x.ruleCode}`), toned(k.t(`dqv.${x.severity}`), x.state === 'RESOLVED' ? 'plain' : x.severity === 'HIGH' ? 'critical' : 'waiting'), x.observed, k.date(x.createdAt), toned(k.t(`dqs.${x.state}`), x.state === 'RESOLVED' ? 'good' : 'waiting')]) }] : [])] });
  },
};

const G = '/reports/government';
interface GReport { reportId: string; recipientRef: string; period: string; orgUnitRef: string; dueAt: string; version: number; state: string; preparedBy: string; values: { indicatorKey: string; elementRef: string; value: number | null }[]; withheld?: string[]; partial?: boolean; attempts: { httpStatus: number; receiptRef: string | null; occurredAt: string }[]; review?: { outstanding: string[] } }
export const government: Definition = {
  kind: 'GOVERNMENT_REPORT', capability: 'reports.facility.read',
  choices: async (c) => { if (c.pageKind === 'record') return []; const k = kit(c), l = await first<GReport>(`${G}/submissions`, 100); return [{ id: 'report', label: k.s('Report', 'Rapport'), kind: 'select', options: l.items.length ? l.items.map((x) => ({ value: x.reportId, label: `${k.monthLong(x.period.slice(0, 7))} · ${refText(x.recipientRef)} · v${x.version}` })) : [{ value: '', label: k.s('No report yet', 'Aucun rapport') }] }]; },
  build: async (c, v) => {
    const k = kit(c), id = c.pageKind === 'record' ? c.recordId : v.report, base = { kind: 'GOVERNMENT_REPORT', capability: 'reports.facility.read', title: k.s('Government report', 'Rapport officiel'), sources: [sourceOf(k.s('Government reporting register', 'Registre des rapports officiels'))] };
    if (!id) return k.doc({ ...base, blocks: [{ type: 'text', text: k.s('No report has been prepared.', 'Aucun rapport n’a été préparé.') }] });
    const x = await get<GReport>(`${G}/submissions/${encodeURIComponent(id)}`), place = await facilityNames([x.orgUnitRef]), held = new Set(x.withheld ?? []), m = x.period.slice(0, 7), good = /^ACCEPTED|RECONCILED/.test(x.state), last = x.attempts[x.attempts.length - 1];
    return k.doc({ ...base, aggregate: true, subtitle: `${k.s('For', 'Pour')} ${refText(x.recipientRef)}`, place: place(x.orgUnitRef) || k.nation, period: { label: k.monthLong(m), start: `${m}-01`, end: endOfMonth(m) },
      blocks: [
        ...(['DRAFT', 'VALIDATED', 'VALIDATION_FAILED'].includes(x.state) ? [{ type: 'text' as const, tone: 'waiting' as const, text: k.s('Draft: this report has not been approved. Do not send this paper as the official report.', 'Projet : ce rapport n’est pas approuvé. Ne transmettez pas ce papier comme rapport officiel.') }] : []),
        { type: 'facts', title: k.s('The report', 'Le rapport'), items: [[k.t('status'), toned(k.t(`grs.${x.state}`), good ? 'good' : /FAILED|REJECTED|ERROR/.test(x.state) ? 'critical' : 'waiting')], [k.s('Due', 'Échéance'), k.time(x.dueAt)], [k.s('Version', 'Version'), String(x.version)], [k.s('Prepared by', 'Établi par'), person(x.preparedBy)], ...(last ? [[k.s('Receipt', 'Accusé de réception'), last.receiptRef ?? k.w('missing')] as [string, Cell]] : [])] },
        { type: 'table', title: k.s('Figures', 'Chiffres'), columns: [{ label: k.t('sumItem'), grow: 1 }, { label: k.s('Code of the recipient', 'Code du destinataire') }, { label: k.t('sumCount'), align: 'right' }], rows: x.values.map((q): Cell[] => [k.t(`gri.${q.indicatorKey}`), q.elementRef, held.has(q.indicatorKey) ? num(null, 'WITHHELD') : num(q.value)]) },
        { type: 'sign', title: k.s('Approval', 'Validation'), people: [k.s('Prepared by', 'Établi par'), k.s('Approved by', 'Approuvé par')] },
      ] });
  },
};

interface ARow { seq: number; actor: string; action: string; resourceType: string; resourceRef: string; decision: string; reasonCode: string | null; occurredAt: string; hash: string }
export const audit: Definition = {
  kind: 'AUDIT_EXTRACT', capability: 'audit-trail.read', choices: (c) => [...dates(c, daysAgo(7), today()), { id: 'decision', label: kit(c).s('Result', 'Résultat'), kind: 'select', value: '', options: [{ value: '', label: kit(c).w('all') }, { value: 'DENY', label: kit(c).t('denied') }, { value: 'ALLOW', label: kit(c).t('allowed') }] }, rowsChoice(c)],
  build: async (c, v) => {
    const { registerQuery, asRegisterPage, EMPTY_FILTER } = await import('../../pages/audit'), { actionText } = await import('../../codes');
    const k = kit(c), n = rowsOf(v), rows: ARow[] = []; let next: number | null = null;
    do { const q: string | null = registerQuery({ ...EMPTY_FILTER, from: v.from, to: v.to, decision: v.decision }, next, Math.min(200, n - rows.length)); if (!q) break; const r: { items: ARow[]; nextBeforeSeq: number | null } = asRegisterPage<ARow>(await get<unknown>(q)); rows.push(...r.items); next = r.nextBeforeSeq; if (!r.items.length) break; } while (next !== null && rows.length < n);
    const check = await get<{ valid: boolean; verifiedCount: number; brokenAtSeq: number | null }>('/audit/verification').catch(() => null);
    return k.doc({ kind: 'AUDIT_EXTRACT', capability: 'audit-trail.read', personal: true, noData: true, landscape: true, title: k.s('Audit extract', 'Extrait du journal d’audit'), period: { label: `${k.date(v.from)} – ${k.date(v.to)}`, start: v.from, end: v.to }, sources: [sourceOf(k.s('Audit trail', 'Journal d’audit'), rows[0]?.occurredAt)],
      blocks: [...(check ? [{ type: 'text' as const, tone: check.valid ? 'good' as const : 'critical' as const, text: check.valid ? k.s(`The chain of ${check.verifiedCount.toLocaleString('en-GB')} entries is intact.`, `La chaîne de ${check.verifiedCount.toLocaleString('fr-FR')} entrées est intacte.`) : k.t('broken', { seq: check.brokenAtSeq ?? '?' }) }] : []),
        { type: 'table', title: k.s('Entries, newest first', 'Entrées, les plus récentes d’abord'), more: next !== null, columns: [{ label: k.s('No.', 'N°'), align: 'right' }, { label: k.s('Time', 'Heure') }, { label: k.s('Person', 'Personne') }, { label: k.s('Action', 'Action'), grow: 1 }, { label: k.s('Record', 'Élément'), grow: 1 }, { label: k.s('Result', 'Résultat') }, { label: k.t('integrityDigest') }],
          rows: rows.map((x): Cell[] => [String(x.seq), k.time(x.occurredAt), x.actor, actionText(x.action, c.lang), x.resourceRef, x.decision === 'DENY' ? toned(`${k.s('Refused', 'Refusé')}${x.reasonCode ? `: ${reasonText(x.reasonCode, c.lang) || x.reasonCode}` : ''}`, 'critical') : toned(k.s('Allowed', 'Autorisé'), 'good'), x.hash.slice(0, 12)]) }] });
  },
};
export { conditionText, cell, firstIn };
export type { FigureItem };

import { conditionText, refText } from '../../format';
import { conditionName } from '../../pages/ncdConditions';
import { cell, dates, first, firstIn, get, kit, monthsBack, endOfMonth, pct, query, rowsChoice, rowsOf, sourceOf, today, toned, toneFor, type Block, type Ctx, type Definition } from './kit';
import { num, type Cell, type FigureItem, type Num } from '../model';
import { facilityNames } from './names';

interface Ind { indicator: string; value: number | null; suppressed: boolean }
const VACCINES: Record<string, [string, string]> = { PENTA: ['Pentavalent', 'Pentavalent'], BCG: ['BCG (tuberculosis)', 'BCG (tuberculose)'], OPV: ['Oral polio', 'Polio oral'], IPV: ['Inactivated polio', 'Polio inactivé'], MR: ['Measles and rubella', 'Rougeole et rubéole'], MCV: ['Measles', 'Rougeole'], YF: ['Yellow fever', 'Fièvre jaune'], OCV: ['Oral cholera', 'Choléra oral'], PCV: ['Pneumococcal', 'Pneumocoque'], ROTA: ['Rotavirus', 'Rotavirus'], HPV: ['HPV', 'HPV'], MEN: ['Meningitis A', 'Méningite A'], COVID19: ['COVID-19', 'COVID-19'] };
export const vaccine = (code: string, lang: string) => { const n = VACCINES[code]?.[lang === 'fr' ? 1 : 0]; return n ? `${n} (${code})` : code; };

interface MCell { value: number | null; status: string }
interface Incidence { per1000: number | null; status: string; population: number | null; year: number | null; source: string | null }
interface Slice { from: string; to: string; area: { name: string } | null; path: { name: string }[]; regions: { code: string; name: string }[]; rowLevel: string; measures: string[]; total: MCell[]; incidence: Incidence; trend: { month: string; cells: MCell[] }[]; rows: { kind: string; code: string | null; name: string | null; cells: MCell[]; incidence: Incidence }[]; ageSexAllowed: boolean; ages: { group: string; cells: MCell[] }[]; sexes: { group: string; cells: MCell[] }[]; completeness: { expected: number; received: number; percent: string | null; facilities: number; reportingFacilities: number }; sourceWatermark: string | null; freshness: string; smallCellThreshold: number }
const M = '/programmes/malaria';
export const malaria: Definition = {
  kind: 'MALARIA_REPORT', capability: 'programmes.malaria.report.read',
  choices: async (c) => {
    const k = kit(c), months = monthsBack(36), opt = months.map((m) => ({ value: m, label: k.monthLong(m) })), x = await get<Slice>(`${M}/report/explore`);
    // Country, then its regions, then the districts of each region: the place decides whether the rows are regions, districts or facilities.
    const under = await Promise.all(x.regions.slice(0, 20).map((r) => get<Slice>(`${M}/report/explore${query({ area: r.code, from: months[0], to: months[0] })}`).then((q) => q.rows.filter((d) => d.kind === 'AREA' && d.code)).catch(() => [])));
    return [{ id: 'from', label: k.w('from'), kind: 'select', value: c.search.get('from') ?? months[11], options: opt }, { id: 'to', label: k.w('to'), kind: 'select', value: c.search.get('to') ?? months[0], options: opt },
      { id: 'area', label: k.w('place'), kind: 'select', value: c.search.get('area') ?? '', options: [{ value: '', label: k.nation }, ...x.regions.flatMap((r, i) => [{ value: r.code, label: r.name }, ...(under[i] ?? []).map((d) => ({ value: d.code!, label: `${r.name} · ${d.name ?? d.code}` }))])] }];
  },
  build: async (c, v) => {
    const k = kit(c), [from, to] = v.from > v.to ? [v.to, v.from] : [v.from, v.to], x = await get<Slice>(`${M}/report/explore${query({ from, to, area: v.area })}`);
    const name = (m: string) => k.t(`malx.${m}`), at = (m: string) => x.measures.indexOf(m), rate = (i: Incidence): Num => num(i.per1000, i.status === 'SUPPRESSED' ? 'WITHHELD' : 'MISSING'), n = x.completeness;
    const dead = (i: number, q: Num): Num => (x.measures[i] === 'DEATHS' && (q.n ?? 0) > 0 ? { ...q, tone: 'critical' } : q);
    return k.doc({
      kind: 'MALARIA_REPORT', capability: 'programmes.malaria.report.read', aggregate: true, title: k.s('Malaria report', 'Rapport sur le paludisme'), subtitle: k.t('dashx.note', { n: x.smallCellThreshold }), place: x.path.length ? x.path.map((a) => a.name).join(', ') : k.nation,
      period: { label: from === to ? k.monthLong(from) : `${k.monthLong(from)} – ${k.monthLong(to)}`, start: `${from}-01`, end: endOfMonth(to) }, sources: [sourceOf(k.s('Malaria programme register', 'Registre du programme paludisme'), x.sourceWatermark, x.freshness)],
      blocks: [
        { type: 'figures', title: k.s('In this period', 'Sur la période'), items: [...x.measures.map((m, i): FigureItem => { const q = cell(x.total[i]); return { label: name(m), value: q, tone: m === 'DEATHS' && (q.n ?? 0) > 0 ? 'critical' : toneFor(q, /OVERDUE/.test(m) ? 'act' : /NOT_REVIEWED|WITHOUT_OUTCOME/.test(m) ? 'wait' : 'plain') }; }), { label: k.t('malx.incidence'), value: rate(x.incidence) }, { label: k.s('Expected reports received', 'Rapports attendus reçus'), value: pct(n.percent), note: k.s(`${n.reportingFacilities} of ${n.facilities} facilities reported`, `${n.reportingFacilities} établissements sur ${n.facilities} ont transmis`) }] },
        ...x.measures.filter((m) => ['CONFIRMED_CASES', 'DEATHS'].includes(m)).map((m): Block => ({ type: 'months', title: name(m), points: x.trend.map((q) => ({ label: k.monthLabel(q.month), key: q.month, value: cell(q.cells[at(m)]), ...(m === 'DEATHS' ? { tone: 'critical' as const } : {}) })) })),
        { type: 'table', title: { REGION: k.s('By region', 'Par région'), DISTRICT: k.s('By district', 'Par district'), FACILITY: k.s('By facility', 'Par établissement') }[x.rowLevel] ?? k.t('dashx.places'), columns: [{ label: k.t('dashx.place'), grow: 1 }, ...x.measures.map((m) => ({ label: name(m), align: 'right' as const })), { label: k.t('malx.incidence'), align: 'right' }], rows: x.rows.map((r) => [r.name ?? k.t('dashx.unplaced'), ...r.cells.map((q, i) => dead(i, cell(q))), rate(r.incidence)]) },
        ...(x.ageSexAllowed ? ([['malx.age', x.ages], ['malx.sex', x.sexes]] as const).map(([t, g]): Block => ({ type: 'table', title: k.t(t), columns: [{ label: k.t(t), grow: 1 }, ...x.measures.map((m) => ({ label: name(m), align: 'right' as const }))], rows: g.map((r) => [k.t(`malx.g.${r.group}`), ...r.cells.map((q, i) => dead(i, cell(q)))]) })) : []),
        { type: 'text', text: `${k.t('malx.noPositivity')} ${k.t('malx.periodNote')}` },
      ],
    });
  },
};

const I = '/programmes/immunisation';
interface ImReport { scheduleVersion: string | null; people: number; activeDoses: number; voidedDoses: number; duplicateRegistrationsAbsorbed: number; peopleWithOverdueDoses: number; peopleWithUnknownHistory: number; coverage: { vaccineCode: string; doseNumber: number; given: number; registered: number; coveragePercent: string | null }[]; dropoutPercentByVaccine: Record<string, string> }
/** Coverage bands as in the immunisation programme: 90 and more is the target, under 80 needs action. */
const band = (n: number | null) => (n === null ? 'plain' : n >= 90 ? 'good' : n >= 80 ? 'waiting' : 'critical');
export const immunisation: Definition = {
  kind: 'IMMUNISATION_REPORT', capability: 'programmes.immunisation.report.read',
  build: async (c) => {
    const k = kit(c), r = await get<ImReport>(`${I}/report`), pick = (q: ImReport['coverage'][number]) => { const n = pct(q.coveragePercent); return { ...n, tone: band(n.n) } as Num; };
    return k.doc({
      kind: 'IMMUNISATION_REPORT', capability: 'programmes.immunisation.report.read', aggregate: true, place: k.nation, title: k.s('Immunisation coverage', 'Couverture vaccinale'), subtitle: r.scheduleVersion ? `${k.t('imInForce')}: ${r.scheduleVersion}` : k.t('imNoSchedule'), period: { label: k.s('All people registered, to date', 'Toutes les personnes enregistrées, à ce jour') }, sources: [sourceOf(k.s('Immunisation register', 'Registre de vaccination'))],
      blocks: [
        { type: 'figures', title: k.t('imRepTitle'), items: [k.f('imRepOverdue', r.peopleWithOverdueDoses, 'act'), k.f('imRepUnknown', r.peopleWithUnknownHistory, 'wait'), k.f('imRepPeople', r.people), k.f('imRepDoses', r.activeDoses)] },
        { type: 'bars', title: k.s('Coverage by vaccine and dose', 'Couverture par vaccin et par dose'), items: r.coverage.map((q) => ({ label: `${vaccine(q.vaccineCode, c.lang)}, ${k.t('imDose').toLowerCase()} ${q.doseNumber}`, key: `${q.vaccineCode}-${q.doseNumber}`, value: pct(q.coveragePercent), tone: band(pct(q.coveragePercent).n) })), note: k.s('Green: 90% or more. Amber: 80 to 89%. Red: under 80%.', 'Vert : 90 % ou plus. Orange : 80 à 89 %. Rouge : moins de 80 %.') },
        { type: 'table', title: k.t('imRepCoverage'), columns: [{ label: k.t('imVaccine'), grow: 1 }, { label: k.t('imDose'), align: 'right' }, { label: k.t('imRepGiven'), align: 'right' }, { label: k.t('imRepOf'), align: 'right' }, { label: k.t('imRepPct'), align: 'right' }], rows: r.coverage.map((q) => [vaccine(q.vaccineCode, c.lang), String(q.doseNumber), num(q.given), num(q.registered), pick(q)]) },
        { type: 'table', title: k.t('imRepDropout'), columns: [{ label: k.t('imVaccine'), grow: 1 }, { label: k.t('imRepDropout'), align: 'right' }], rows: Object.entries(r.dropoutPercentByVaccine ?? {}).map(([q, n]) => { const d = pct(n); return [vaccine(q, c.lang), { ...d, tone: d.n !== null && d.n > 10 ? 'critical' as const : undefined }]; }), note: k.s('A dropout above 10% needs action.', 'Un abandon supérieur à 10 % demande une action.') },
      ],
    });
  },
};
interface PersonView { personId: string; familyName: string; givenName: string; birthDate: string; gender: string; scheduleVersion: string | null; doses: { vaccineCode: string; doseNumber: number; administeredAt: string; batchRef: string | null; facilityRef: string; voided: boolean }[]; unknownHistory: string[]; followUp: { vaccineCode: string; doseNumber: number; status: string; dueOn: string | null }[] }
export const overdue: Definition = {
  kind: 'VACCINATION_OVERDUE', capability: 'programmes.immunisation.read', choices: (c) => [rowsChoice(c)],
  build: async (c, v) => {
    const k = kit(c), n = rowsOf(v), found = await first<PersonView>(`${I}/people/search`, n, JSON.stringify({ status: 'OVERDUE' })), more = found.more;
    const report = c.can('programmes.immunisation.report.read') ? await get<ImReport>(`${I}/report`).catch(() => null) : null;
    return k.doc({
      kind: 'VACCINATION_OVERDUE', capability: 'programmes.immunisation.read', personal: true, title: k.s('People with overdue vaccines', 'Personnes en retard de vaccination'), subtitle: k.s('For follow-up visits', 'Pour les visites de relance'), sources: [sourceOf(k.s('Immunisation register', 'Registre de vaccination'))],
      blocks: [{ type: 'table', title: k.t('imRepOverdue'), total: report?.peopleWithOverdueDoses, more, columns: [{ label: k.w('name'), grow: 1 }, { label: k.t('imBirth') }, { label: k.s('Overdue vaccines', 'Vaccins en retard'), grow: 1 }, { label: k.s('Due since', 'Dû depuis le') }, { label: k.s('Visited (tick)', 'Visité (cocher)') }],
        rows: found.items.map((q) => { const late = q.followUp.filter((f) => f.status === 'OVERDUE'); return [`${q.familyName.toUpperCase()} ${q.givenName}`, k.date(q.birthDate), late.map((f) => `${vaccine(f.vaccineCode, c.lang)} ${f.doseNumber}`).join(', '), toned(k.date(late.map((f) => f.dueOn ?? '').filter(Boolean).sort()[0]), 'critical'), '']; }) }],
    });
  },
};
export const record: Definition = {
  kind: 'VACCINATION_RECORD', capability: 'programmes.immunisation.read',
  build: async (c) => {
    const k = kit(c), x = await get<PersonView>(`${I}/people/${encodeURIComponent(c.recordId ?? '')}`), given = x.doses.filter((d) => !d.voided).sort((a, b) => a.administeredAt.localeCompare(b.administeredAt)), soon = new Date().getFullYear() + 25, next = x.followUp.filter((f) => f.status !== 'GIVEN' && !(f.dueOn && Number(f.dueOn.slice(0, 4)) > soon)); // a vaccine that is only given in an outbreak has no real date in the calendar
    const place = await facilityNames(given.map((d) => d.facilityRef));
    return k.doc({
      kind: 'VACCINATION_RECORD', capability: 'programmes.immunisation.read', personal: true, title: k.s('Vaccination record', 'Carnet de vaccination'), subtitle: `${x.familyName.toUpperCase()} ${x.givenName}`, sources: [sourceOf(k.s('Immunisation register', 'Registre de vaccination'))],
      blocks: [
        { type: 'facts', title: k.s('Person', 'Personne'), items: [[k.t('imFamily'), x.familyName], [k.t('imGiven'), x.givenName], [k.t('imBirth'), k.date(x.birthDate)], [k.s('Sex', 'Sexe'), k.t(`chg.${x.gender}`)], [k.s('Vaccination calendar', 'Calendrier vaccinal'), x.scheduleVersion ?? '']] },
        { type: 'table', title: k.s('Vaccines received', 'Vaccins reçus'), empty: k.s('No vaccine is recorded.', 'Aucun vaccin enregistré.'), columns: [{ label: k.t('imVaccine'), grow: 1 }, { label: k.t('imDose'), align: 'right' }, { label: k.s('Given on', 'Date') }, { label: k.s('Batch', 'Lot') }, { label: k.s('Facility', 'Établissement'), grow: 1 }], rows: given.map((d) => [vaccine(d.vaccineCode, c.lang), String(d.doseNumber), k.date(d.administeredAt), d.batchRef ?? k.w('missing'), place(d.facilityRef)]) },
        { type: 'table', title: k.s('Next vaccines', 'Prochains vaccins'), empty: k.s('Nothing is due.', 'Rien à faire pour le moment.'), columns: [{ label: k.t('imVaccine'), grow: 1 }, { label: k.t('imDose'), align: 'right' }, { label: k.s('Due on', 'À faire le') }, { label: k.t('status') }], rows: next.map((f) => [vaccine(f.vaccineCode, c.lang), String(f.doseNumber), k.date(f.dueOn), f.status === 'OVERDUE' ? toned(k.s('Late', 'En retard'), 'critical') : f.status === 'DUE' ? toned(k.s('Due now', 'À faire maintenant'), 'waiting') : f.status === 'UNKNOWN_HISTORY' ? toned(k.s('History unknown', 'Historique inconnu'), 'waiting') : k.s('Planned', 'Prévu')]) },
        ...(x.unknownHistory.length ? [{ type: 'text' as const, tone: 'waiting' as const, text: `${k.s('Not known whether these were given', 'On ignore si ces vaccins ont été faits')}: ${x.unknownHistory.map((q) => vaccine(q, c.lang)).join(', ')}.` }] : []),
        { type: 'text', text: k.s('This record is for care and school. It is not a certificate for travel.', 'Ce carnet sert aux soins et à l’école. Ce n’est pas un certificat de voyage.') },
        { type: 'sign', people: [k.s('Health worker', 'Agent de santé')] },
      ],
    });
  },
};

// ------------------------------------------------------------------ programme summaries: the figures of the programme's own report
interface Sum { path: string; kind: string; capability: string; title: [string, string]; source: [string, string]; choices?: Definition['choices']; q?: (v: Record<string, string>) => string; blocks: (c: Ctx, r: Record<string, unknown>, k: ReturnType<typeof kit>) => Block[] | Promise<Block[]>; period?: (r: Record<string, unknown>, k: ReturnType<typeof kit>) => { label: string; start?: string; end?: string } }
const summary = (s: Sum): Definition => ({
  kind: s.kind, capability: s.capability, choices: s.choices,
  build: async (c, v) => {
    const k = kit(c), r = await get<Record<string, unknown>>(`${s.path}${s.q ? s.q(v) : ''}`), mark = r.sourceWatermark;
    return k.doc({ kind: s.kind, capability: s.capability, aggregate: true, place: k.nation, title: k.s(...s.title), subtitle: typeof r.suppressionThreshold === 'number' ? k.s(`Counts below ${r.suppressionThreshold} are withheld.`, `Les nombres inférieurs à ${r.suppressionThreshold} ne sont pas publiés.`) : undefined, period: s.period?.(r, k) ?? { label: k.s('Everything recorded, to date', 'Tout ce qui est enregistré, à ce jour') }, sources: [sourceOf(k.s(...s.source), typeof mark === 'string' ? mark : mark === null ? null : undefined, r.freshness as string | undefined)], blocks: await s.blocks(c, r, k) });
  },
});
const cells = (k: ReturnType<typeof kit>, list: unknown, ns: string): FigureItem[] => ((list as Ind[]) ?? []).map((q) => ({ label: k.t(`${ns}.${q.indicator}`), value: cell(q) }));
/** The figures as large boxes, and the same cascade as bars so that a gap between two steps is seen. */
const steps = (title: string, items: FigureItem[]): Block => ({ type: 'bars', title, items: items.map((q) => ({ label: q.label, value: q.value })) });

export const hiv = summary({ path: '/programmes/hiv/report', kind: 'HIV_SUMMARY', capability: 'programmes.hiv.report.read', title: ['HIV programme summary', 'Synthèse du programme VIH'], source: ['HIV programme register', 'Registre du programme VIH'],
  blocks: (_c, r, k) => [{ type: 'figures', title: k.s('To follow', 'À suivre'), items: [k.f('hivRepOverdue', r.followUpOverdue, 'act'), k.f('hivRepUnverified', r.unverifiedMilestones, 'wait'), { label: k.t('hivRepPercent'), value: pct(r.suppressedPercentOfTested) }] }, steps(k.t('hivRepTitle'), cells(k, r.cascade, 'hivc')), { type: 'text', text: k.t('hivRepHelp') }] });
export const tb = summary({ path: '/programmes/tuberculosis/report', kind: 'TUBERCULOSIS_SUMMARY', capability: 'programmes.tuberculosis.report.read', title: ['Tuberculosis programme summary', 'Synthèse du programme tuberculose'], source: ['Tuberculosis register', 'Registre de la tuberculose'],
  blocks: async (_c, r, k) => { const by = (r.byFacility as { facilityRef: string; enrolled: number | null; suppressed: boolean }[]) ?? [], place = await facilityNames(by.map((q) => q.facilityRef));
    return [{ type: 'figures', title: k.s('To follow', 'À suivre'), items: [k.f('tbRepOverdue', r.followUpOverdue, 'act'), k.f('tbRepPendingTransfers', r.pendingTransfers, 'wait'), k.f('tbRepUnverified', r.unverifiedMilestones, 'wait'), { label: k.t('tbRepSuccess'), value: pct(r.treatmentSuccessPercent) }] }, steps(k.t('tbRepTitle'), cells(k, r.indicators, 'tbc')),
      { type: 'table', title: k.t('tbRepByFacility'), columns: [{ label: k.t('tbFacility'), grow: 1 }, { label: k.t('tbc.ENROLLED_CONFIRMED'), align: 'right' }], rows: by.map((q) => [place(q.facilityRef), cell({ value: q.enrolled, suppressed: q.suppressed })]) }, { type: 'text', text: k.t('tbRepHelp') }]; } });
export const ncd = summary({ path: '/programmes/noncommunicable-diseases/report', kind: 'NCD_SUMMARY', capability: 'programmes.noncommunicable-diseases.report.read', title: ['Noncommunicable diseases summary', 'Synthèse des maladies non transmissibles'], source: ['Noncommunicable diseases register', 'Registre des maladies non transmissibles'],
  blocks: (c, r, k) => [{ type: 'figures', title: k.t('ncdRepTitle'), items: [...cells(k, r.cells, 'ncdc').map((q, i) => { const id = (r.cells as Ind[])[i].indicator, act = /OVERDUE/.test(id) ? 'act' as const : /DUE$/.test(id) ? 'wait' as const : 'plain' as const; return { ...q, tone: toneFor(q.value, act) }; }), { label: k.t('ncdRepAdherence'), value: pct(r.followUpAdherencePercent) }, k.f('ncdRepUnverified', r.unverifiedMonitoring, 'wait')] },
    { type: 'bars', title: k.t('ncdRepByCondition'), items: ((r.activeByCondition as Ind[]) ?? []).map((q) => ({ label: conditionName(q.indicator, c.lang) === q.indicator ? conditionText(q.indicator, c.lang) : conditionName(q.indicator, c.lang), key: q.indicator, value: cell(q) })) }, { type: 'text', text: k.t('ncdRepHelp') }] });
export const maternal = summary({ path: '/programmes/maternal-health/report', kind: 'MATERNAL_SUMMARY', capability: 'programmes.maternal-health.report.read', title: ['Maternal and newborn health summary', 'Synthèse de la santé maternelle et néonatale'], source: ['Maternal health register', 'Registre de la santé maternelle'],
  blocks: (_c, r, k) => [{ type: 'figures', title: k.s('To follow', 'À suivre'), items: [k.f('mnRepUnverified', r.unverifiedEvents, 'wait'), k.f('mnRepLinks', r.unverifiedNewbornLinks, 'wait'), k.f('mnRepEddUnknown', r.expectedDeliveryUnknown, 'wait'), k.f('mnRepReferrals', r.referrals)] }, steps(k.t('mnRepTitle'), cells(k, r.indicators, 'mni')), { type: 'text', text: k.t('mnRepHelp') }] });
export const child = summary({ path: '/programmes/child-health/report', kind: 'CHILD_SUMMARY', capability: 'programmes.child-health.report.read', title: ['Child health summary', 'Synthèse de la santé de l’enfant'], source: ['Child health register', 'Registre de la santé de l’enfant'],
  choices: (c) => dates(c, `${monthsBack(12)[11]}-01`, today()), q: (v) => query({ periodStart: v.from, periodEnd: v.to }), period: (r, k) => ({ label: `${k.date(r.periodStart as string)} – ${k.date(r.periodEnd as string)}`, start: r.periodStart as string, end: r.periodEnd as string }),
  blocks: (_c, r, k) => [{ type: 'figures', title: k.s('To follow', 'À suivre'), items: [k.f('chRepUnverified', r.unverifiedMeasurements, 'wait'), { label: k.t('chRepCoverage'), value: pct(r.screeningCoveragePercent), note: r.denominatorAvailable ? `${r.denominatorSource ?? ''} (${r.denominatorYear ?? ''})` : k.t('chRepNoDenominator') }, { label: k.t('chRepCompletion'), value: pct(r.referralCompletionPercent) }] }, steps(k.t('chRepTitle'), cells(k, r.cells, 'chc')), { type: 'text', text: k.t('chRepHelp') }] });
interface NtdRow { programmeRef: string; conditionCode: string; status: string; confirmedCases: number; verifiedTreated: number; unverifiedEvents: number; approvedDenominator: number | null; coveragePercent: string | null; cohortsWithoutApprovedDenominator: number }
export const ntd: Definition = {
  kind: 'NTD_SUMMARY', capability: 'programmes.neglected-tropical-diseases.report.read',
  build: async (c) => {
    const k = kit(c), r = await get<{ programmes: NtdRow[] }>('/programmes/neglected-tropical-diseases/report'), rows = r.programmes ?? [], sum = (f: (x: NtdRow) => number) => num(rows.reduce((n, x) => n + f(x), 0));
    return k.doc({ kind: 'NTD_SUMMARY', capability: 'programmes.neglected-tropical-diseases.report.read', aggregate: true, place: k.nation, title: k.s('Neglected tropical diseases summary', 'Synthèse des maladies tropicales négligées'), period: { label: k.s('Everything recorded, to date', 'Tout ce qui est enregistré, à ce jour') }, sources: [sourceOf(k.s('Neglected tropical diseases register', 'Registre des maladies tropicales négligées'))],
      blocks: [{ type: 'figures', items: [{ label: k.t('ntdRepUnverified'), value: sum((x) => x.unverifiedEvents), tone: toneFor(sum((x) => x.unverifiedEvents), 'wait') }, { label: k.t('ntdRepNoDen'), value: sum((x) => x.cohortsWithoutApprovedDenominator), tone: toneFor(sum((x) => x.cohortsWithoutApprovedDenominator), 'wait') }, { label: k.t('ntdRepConfirmed'), value: sum((x) => x.confirmedCases) }, { label: k.t('ntdRepTreated'), value: sum((x) => x.verifiedTreated) }] },
        { type: 'table', title: k.t('ntdRepTitle'), empty: k.t('ntdNone'), columns: [{ label: k.t('ntdProgramme'), grow: 1 }, { label: k.s('Disease', 'Maladie'), grow: 1 }, { label: k.t('ntdRepConfirmed'), align: 'right' }, { label: k.t('ntdRepTreated'), align: 'right' }, { label: k.t('ntdDenominator'), align: 'right' }, { label: k.t('ntdCoverage'), align: 'right' }, { label: k.t('ntdRepUnverified'), align: 'right' }], rows: rows.map((x): Cell[] => [refText(x.programmeRef), conditionText(x.conditionCode, c.lang), num(x.confirmedCases), num(x.verifiedTreated), num(x.approvedDenominator), pct(x.coveragePercent), { ...num(x.unverifiedEvents), tone: x.unverifiedEvents ? 'waiting' : undefined }]) }, { type: 'text', text: k.t('ntdRepSource') }] });
  },
};

const V = '/surveillance/mortality', CV = '/integrations/civil-registration';
export const mortality = summary({ path: `${V}/report`, kind: 'MORTALITY_SUMMARY', capability: 'surveillance.mortality.report.read', title: ['Mortality summary', 'Synthèse de la mortalité'], source: ['Mortality register', 'Registre de la mortalité'],
  blocks: (_c, r, k) => [{ type: 'figures', title: k.t('moRepSummary'), items: [...((r.figures as { key: string; value: number | null; status: string }[]) ?? []).map((q) => ({ label: k.t(`mofig.${q.key}`), value: cell(q), tone: /AWAITING/.test(q.key) ? toneFor(cell(q), 'wait') : 'plain' as const })), { label: k.t('moRepCompleteness'), value: pct(r.outcomeCompletenessPercent) }, k.f('moRepOpen', r.openDiscrepancies, 'wait')] },
    { type: 'table', title: k.t('moRepByCause'), empty: k.t('moNone'), columns: [{ label: k.t('moCategory'), grow: 1 }, { label: k.t('moVersion') }, { label: k.t('moRepDeaths'), align: 'right' }], rows: ((r.byCause as { codeVersion: string; category: string; deaths: number | null; suppressed: boolean }[]) ?? []).map((q) => [conditionText(q.category, k.l), q.codeVersion, cell({ value: q.deaths, suppressed: q.suppressed })]) }, { type: 'text', text: k.t('moRepNote') }] });
interface Notice { noticeRef: string; eventType: string; eventDate: string; personLink: string; evidenceRef: string; recipientRef: string; preparedBy: string; validatedBy: string | null; issuerRef: string | null; state: string; officialRegistration: boolean; registrationReference: string | null; rejectionReason: string | null; events: { state: string; at: string }[]; createdAt: string }
export const notice: Definition = {
  kind: 'CIVIL_NOTICE', capability: 'integrations.civil-registration.read',
  build: async (c) => {
    const k = kit(c), x = await get<Notice>(`${CV}/notices/${encodeURIComponent(c.recordId ?? '')}`), tone = x.state === 'REGISTERED' ? 'good' as const : x.state === 'REJECTED' || x.state === 'SEND_FAILED' ? 'critical' as const : 'waiting' as const;
    return k.doc({ kind: 'CIVIL_NOTICE', capability: 'integrations.civil-registration.read', personal: true, title: x.eventType === 'BIRTH' ? k.s('Birth notice to the civil registry', 'Avis de naissance à l’état civil') : k.s('Death notice to the civil registry', 'Avis de décès à l’état civil'), subtitle: x.noticeRef, sources: [sourceOf(k.s('Civil registration notices', 'Avis à l’état civil'), x.createdAt)],
      blocks: [{ type: 'text', tone: x.officialRegistration ? 'good' : 'info', text: x.officialRegistration ? k.s(`Registered by the civil registry under ${x.registrationReference ?? ''}.`, `Enregistré par l’état civil sous la référence ${x.registrationReference ?? ''}.`) : k.s('This is a notice, not a civil status record. Only the civil registry issues the official record.', 'Ceci est un avis, pas un acte d’état civil. Seul l’état civil délivre l’acte officiel.') },
        { type: 'facts', title: k.s('The event', 'L’événement'), items: [[k.t('cvEventType'), k.t(`cvt.${x.eventType}`)], [k.t('cvEventDate'), k.date(x.eventDate)], [k.t('cvStage'), toned(k.t(`cvs.${x.state}`), tone)], [k.s('Sent to', 'Destinataire'), refText(x.recipientRef)], [k.s('Person reference', 'Référence de la personne'), x.personLink], [k.s('Evidence', 'Pièce justificative'), refText(x.evidenceRef)], [k.s('Prepared on', 'Établi le'), k.date(x.createdAt)], ...(x.rejectionReason ? [[k.s('Reason of refusal', 'Motif du refus'), toned(refText(x.rejectionReason), 'critical')] as [string, Cell]] : [])] },
        { type: 'form', title: k.s('To complete at the registry', 'À compléter à l’état civil'), fields: [{ label: k.s('Full name', 'Nom et prénoms'), span: 6 }, { label: k.s('Place of the event', 'Lieu de l’événement'), span: 3 }, { label: k.s('Act number', 'Numéro de l’acte'), span: 3 }] },
        { type: 'sign', people: [k.s('Health facility', 'Établissement de santé'), k.s('Civil registry', 'État civil')] }] });
  },
};
export { firstIn, first };

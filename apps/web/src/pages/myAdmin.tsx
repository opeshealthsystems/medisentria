import { useCallback, useEffect, useRef, useState } from 'react';
import { Activity, Archive, KeyRound, LifeBuoy, Network } from 'lucide-react';
import { api } from '../api';
import { useLoad } from '../components/useLoad';
import { allowed, area, paths, type AreaKey } from '../routes';
import { useSession } from '../session';
import { BarList, type Bar } from '../components/AreaBoard';
import { reasonText } from '../codes';
import type { Key } from '../i18n';
import { AttentionCard, Figure, HomeFrame, KpiGrid, SectionCard, num, type Attention, type Kpi, type Section } from './homeShared';

/** Shapes of the existing report replies (see teamAccess, monitoring, backups, supportIncidents, exchanges). Every report is computed by the server. */
interface AccessRep { expiringWithin30Days: unknown[]; deniedAccessesByReason: Record<string, number> }
interface MonRep { incidents: number; open: number; bySeverity?: Record<string, number> }
interface BackRep { scheduled?: number; validated?: number; quarantined?: number; restored?: number; passed?: number; failed?: number; backups: number; restoreSuccessRate: number | null; meanRtoMinutes: number | null; unresolvedExceptions: number }
interface SupRep { cases: number; open: number; breached: number; securityIncidents: number }
interface ExRep { outboxPending: number; outboxDeadLettered: number; quarantined: number }

const sum = (o: Record<string, number> | undefined) => (o && typeof o === 'object' ? Object.values(o).reduce((a, b) => a + (typeof b === 'number' ? b : 0), 0) : undefined);

export function MyAdmin() {
  const { t, lang, capabilities, can } = useSession();
  const cAccess = can('team-access.report.read'), cMon = can('operations.monitoring.report.read'), cBack = can('operations.backups.report.read');
  const cSup = can('support.incidents.report.read'), cEx = can('integrations.exchanges.report.read');

  const access = useLoad<AccessRep | null>(() => (cAccess ? api<AccessRep>('GET', '/access/report') : Promise.resolve(null)), [cAccess]);
  const mon = useLoad<MonRep | null>(() => (cMon ? api<MonRep>('GET', '/operations/monitoring/report') : Promise.resolve(null)), [cMon]);
  const back = useLoad<BackRep | null>(() => (cBack ? api<BackRep>('GET', '/operations/backups/report') : Promise.resolve(null)), [cBack]);
  const sup = useLoad<SupRep | null>(() => (cSup ? api<SupRep>('GET', '/support/incidents/report') : Promise.resolve(null)), [cSup]);
  const ex = useLoad<ExRep | null>(() => (cEx ? api<ExRep>('GET', '/integrations/exchanges/report') : Promise.resolve(null)), [cEx]);

  const [updated, setUpdated] = useState<Date | null>(null);
  const loads = [access, mon, back, sup, ex];
  const refresh = useCallback(() => { loads.forEach((l) => l.reload()); }, loads); // eslint-disable-line react-hooks/exhaustive-deps
  const ref = useRef(refresh); ref.current = refresh;
  useEffect(() => { const id = window.setInterval(() => { if (!document.hidden) ref.current(); }, 60_000); return () => window.clearInterval(id); }, []);
  useEffect(() => { if (loads.some((l) => l.data)) setUpdated(new Date()); }, [access.data, mon.data, back.data, sup.data, ex.data]); // eslint-disable-line react-hooks/exhaustive-deps

  const to = (k: AreaKey) => (allowed(area(k), 'workspace', capabilities) ? paths.area(k) : undefined);
  const NA = t('mwNA');
  const val = (v: unknown, l: { loading: boolean; error: string | null; reload: () => void }) => <Figure value={num(v)} state={l} />;
  const partial = [cAccess && access.error, cMon && mon.error, cBack && back.error, cSup && sup.error, cEx && ex.error].some(Boolean);
  const si = { size: 20, 'aria-hidden': true, focusable: false } as const;

  const expiring = access.data && Array.isArray(access.data.expiringWithin30Days) ? access.data.expiringWithin30Days.length : undefined;
  const denied = sum(access.data?.deniedAccessesByReason);
  const kpis: Kpi[] = [];
  if (cAccess) kpis.push({ key: 'exp', icon: <KeyRound {...si} />, tone: 'warning', label: t('maKpiExpiring'), value: val(expiring, access), to: to('teamAccess') });
  if (cMon) kpis.push({ key: 'mon', icon: <Activity {...si} />, tone: 'danger', label: t('maKpiIncidents'), value: val(mon.data?.open, mon), to: to('operationsMonitoring') });
  if (cBack) kpis.push({ key: 'bk', icon: <Archive {...si} />, tone: 'warning', label: t('maKpiBackupExceptions'), value: val(back.data?.unresolvedExceptions, back), to: to('operationsBackups') });
  if (cSup) kpis.push({ key: 'sup', icon: <LifeBuoy {...si} />, tone: 'info', label: t('maKpiSupportOpen'), value: val(sup.data?.open, sup), to: to('supportIncidents') });
  if (cEx) kpis.push({ key: 'ex', icon: <Network {...si} />, tone: 'danger', label: t('maKpiDeadLetters'), value: val(ex.data?.outboxDeadLettered, ex), to: to('integrationsExchanges') });

  // A failed refresh leaves the previous reply in useLoad: never raise (or clear) attention from it.
  const fresh = <T,>(l: { data: T | null; error: string | null }) => (l.error ? undefined : l.data);
  const monNow = fresh(mon), backNow = fresh(back), supNow = fresh(sup), exNow = fresh(ex);
  const att: Attention[] = [];
  const pos = (v: unknown) => (num(v) ?? 0) > 0;
  if (!access.error && pos(expiring)) att.push({ key: 'exp', tone: 'warning', label: t('maAttExpiring'), n: expiring!, to: to('teamAccess') });
  if (pos(monNow?.open)) att.push({ key: 'mon', tone: 'danger', label: t('maAttIncidents'), n: monNow!.open, to: to('operationsMonitoring') });
  if (pos(backNow?.unresolvedExceptions)) att.push({ key: 'bk', tone: 'warning', label: t('maAttBackups'), n: backNow!.unresolvedExceptions, to: to('operationsBackups') });
  if (pos(supNow?.breached)) att.push({ key: 'sup', tone: 'danger', label: t('maAttSla'), n: supNow!.breached, to: to('supportIncidents') });
  if (pos(exNow?.outboxDeadLettered)) att.push({ key: 'dl', tone: 'danger', label: t('maAttDeadLetters'), n: exNow!.outboxDeadLettered, to: to('integrationsExchanges') });
  if (pos(exNow?.quarantined)) att.push({ key: 'q', tone: 'warning', label: t('maAttQuarantined'), n: exNow!.quarantined, to: to('integrationsExchanges') });
  // A figure the server did not send is unknown, not zero: then the card must not say that nothing needs attention.
  const unknown = [cAccess && expiring, cMon && monNow?.open, cBack && backNow?.unresolvedExceptions, cSup && supNow?.breached, cEx && exNow?.outboxDeadLettered, cEx && exNow?.quarantined]
    .some((v) => v !== false && num(v) === undefined);
  const rate = num(back.data?.restoreSuccessRate);
  const rto = num(back.data?.meanRtoMinutes);

  const counts = (o: Record<string, number> | undefined, name: (k: string) => string): Bar[] => Object.entries(o ?? {}).filter(([, n]) => num(n)).sort((a, b) => b[1] - a[1]).slice(0, 6).map(([k, n]) => ({ key: k, label: name(k), value: n }));
  const states: Bar[] = (['validated', 'restored', 'passed', 'failed', 'quarantined'] as const).filter((k) => num(back.data?.[k])).map((k) => ({ key: k, label: t(`brs.${k.toUpperCase()}` as Key), value: back.data![k]!, tone: k === 'failed' || k === 'quarantined' ? 'act' : undefined }));
  const sections: Section[] = [
    { key: 'access', title: t('maSecAccess'), show: cAccess, state: access, to: to('teamAccess'), toLabel: t('mwOpen'), chart: <BarList title={t('vizDeniedWhy')} bars={counts(access.data?.deniedAccessesByReason, (k) => reasonText(k, lang))} />, rows: [
      { key: 'a', label: t('maKpiExpiring'), value: val(expiring, access) }, { key: 'b', label: t('maDenied'), value: val(denied, access) }] },
    { key: 'mon', title: t('maSecMonitoring'), show: cMon, state: mon, to: to('operationsMonitoring'), toLabel: t('mwOpen'), chart: <BarList title={t('vizSeverity')} bars={counts(mon.data?.bySeverity, (k) => t(`monsev.${k}` as Key))} />, rows: [
      { key: 'a', label: t('maIncidentsTotal'), value: val(mon.data?.incidents, mon) }, { key: 'b', label: t('maKpiIncidents'), value: val(mon.data?.open, mon) }] },
    { key: 'bk', title: t('maSecBackups'), show: cBack, state: back, to: to('operationsBackups'), toLabel: t('mwOpen'), chart: <BarList title={t('vizBackups')} bars={states} />, rows: [
      { key: 'a', label: t('maBackupsTotal'), value: val(back.data?.backups, back) },
      { key: 'b', label: t('maRestoreRate'), value: back.error || rate === undefined ? NA : `${rate} %` }, // the server already sends a percentage (0 to 100)
      { key: 'c', label: t('maMeanRto'), value: rto === undefined ? NA : `${rto} min` }] },
    { key: 'sup', title: t('maSecSupport'), show: cSup, state: sup, to: to('supportIncidents'), toLabel: t('mwOpen'), rows: [
      { key: 'a', label: t('maKpiSupportOpen'), value: val(sup.data?.open, sup) }, { key: 'b', label: t('maAttSla'), value: val(sup.data?.breached, sup) }, { key: 'c', label: t('maSecurityCases'), value: val(sup.data?.securityIncidents, sup) }] },
    { key: 'ex', title: t('maSecIntegrations'), show: cEx, state: ex, to: to('integrationsExchanges'), toLabel: t('mwOpen'), rows: [
      { key: 'a', label: t('maPending'), value: val(ex.data?.outboxPending, ex) }, { key: 'b', label: t('maKpiDeadLetters'), value: val(ex.data?.outboxDeadLettered, ex) }, { key: 'c', label: t('maAttQuarantined'), value: val(ex.data?.quarantined, ex) }] },
  ];
  const visible = sections.filter((s) => s.show);
  const ready = !visible.some((s) => s.state.loading);
  const allErr = visible.length > 0 && visible.every((s) => s.state.error);

  return (
    <HomeFrame title={t('nav.myAdmin')} lead={t('desc.myAdmin')} anyAllowed={visible.length > 0} partial={partial} onRefresh={refresh} updated={updated}>
      <KpiGrid kpis={kpis} label={t('maBasis')} />
      <div className="mw-cols mw-gap">
        <div className="hm-grid hm-grid--2 hm-grid--flush">{visible.map((s) => <SectionCard key={s.key} s={s} />)}</div>
        <div className="mw-side-col"><AttentionCard items={att} ready={ready} error={allErr} partial={partial} unknown={unknown} title={t('mwAttention')} none={t('maAttNone')} /></div>
      </div>
    </HomeFrame>
  );
}

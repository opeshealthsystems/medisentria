import { useCallback, useEffect, useRef, useState } from 'react';
import { FileOutput, KeyRound, ListChecks, ShieldCheck } from 'lucide-react';
import { api } from '../api';
import { useLoad } from '../components/useLoad';
import { StatusPill } from '../components/pattern/kit';
import { allowed, area, paths, type AreaKey } from '../routes';
import { useSession } from '../session';
import { BarList } from '../components/AreaBoard';
import { actionText, reasonText } from '../codes';
import { AttentionCard, Figure, HomeFrame, KpiGrid, SectionCard, num, type Attention, type Kpi, type Section } from './homeShared';

/** Shapes of the existing server replies (see pages/audit.tsx, teamAccess.tsx, exports.tsx). Every figure is computed by the server. */
interface Verification { valid: boolean; verifiedCount: number; brokenAtSeq: number | null }
interface Coverage { total: number; allowed: number; denied: number; byAction: Record<string, number>; integrity: Verification }
interface AccessRep { expiringWithin30Days: unknown[]; deniedAccessesByReason: Record<string, number> }
interface ExpRep { drafts: number; approved: number; sent: number; reconciled: number; sendFailed: number; rejected: number }
const sum = (o: Record<string, number> | undefined) => (o && typeof o === 'object' ? Object.values(o).reduce((a, b) => a + (typeof b === 'number' ? b : 0), 0) : undefined);

export function MyAudit() {
  const { t, lang, capabilities, can } = useSession();
  const cAudit = can('audit-trail.read'), cAccess = can('team-access.report.read'), cExp = can('reports.exports.report.read');
  const ver = useLoad<Verification | null>(() => (cAudit ? api<Verification>('GET', '/audit/verification') : Promise.resolve(null)), [cAudit]);
  const cov = useLoad<Coverage | null>(() => (cAudit ? api<Coverage>('GET', '/audit/coverage') : Promise.resolve(null)), [cAudit]);
  const access = useLoad<AccessRep | null>(() => (cAccess ? api<AccessRep>('GET', '/access/report') : Promise.resolve(null)), [cAccess]);
  const exp = useLoad<ExpRep | null>(() => (cExp ? api<ExpRep>('GET', '/reports/exports/report') : Promise.resolve(null)), [cExp]);

  const [updated, setUpdated] = useState<Date | null>(null);
  const loads = [ver, cov, access, exp];
  const refresh = useCallback(() => { loads.forEach((l) => l.reload()); }, loads); // eslint-disable-line react-hooks/exhaustive-deps
  const ref = useRef(refresh); ref.current = refresh;
  useEffect(() => { const id = window.setInterval(() => { if (!document.hidden) ref.current(); }, 60_000); return () => window.clearInterval(id); }, []);
  useEffect(() => { if (loads.some((l) => l.data)) setUpdated(new Date()); }, [ver.data, cov.data, access.data, exp.data]); // eslint-disable-line react-hooks/exhaustive-deps

  const to = (k: AreaKey) => (allowed(area(k), 'workspace', capabilities) ? paths.area(k) : undefined);
  const NA = t('mwNA');
  const val = (v: unknown, l: { loading: boolean; error: string | null; reload: () => void }) => <Figure value={num(v)} state={l} />;
  const partial = [cAudit && (ver.error || cov.error), cAccess && access.error, cExp && exp.error].some(Boolean);
  const si = { size: 20, 'aria-hidden': true, focusable: false } as const;

  const v = ver.data;
  const valid = v && typeof v.valid === 'boolean' ? v.valid : undefined;
  const integrity = ver.error ? <span className="mc-na">{NA}</span> : ver.loading ? <span className="mc-na">{NA}</span>
    : valid === undefined ? <span className="mc-na">{NA}</span>
    : valid ? <StatusPill tone="success">{t('auIntact')}</StatusPill> : <StatusPill tone="danger">{t('auBroken')}</StatusPill>;
  const expiring = access.data && Array.isArray(access.data.expiringWithin30Days) ? access.data.expiringWithin30Days.length : undefined;
  const denied = sum(access.data?.deniedAccessesByReason);
  const failed = num(exp.data?.sendFailed);
  const pending = num(exp.data?.drafts);

  const kpis: Kpi[] = [];
  if (cAudit) {
    kpis.push({ key: 'int', icon: <ShieldCheck {...si} />, tone: valid === false ? 'danger' : valid ? 'success' : 'neutral', label: t('auKpiIntegrity'), value: integrity, to: to('auditTrail') });
    kpis.push({ key: 'ent', icon: <ListChecks {...si} />, tone: 'info', label: t('auKpiEntries'), value: val(cov.data?.total, cov), to: to('auditTrail') });
    kpis.push({ key: 'den', icon: <ShieldCheck {...si} />, tone: 'warning', label: t('auKpiDenied'), value: val(cov.data?.denied, cov), to: to('auditTrail') });
  }
  if (cAccess) kpis.push({ key: 'exp', icon: <KeyRound {...si} />, tone: 'warning', label: t('auKpiExpiring'), value: val(expiring, access), to: to('teamAccess') });
  if (cExp) kpis.push({ key: 'xp', icon: <FileOutput {...si} />, tone: 'info', label: t('auKpiExports'), value: val(exp.data?.drafts, exp), to: to('reportsExports') });

  const att: Attention[] = [];
  if (!ver.error && valid === false) att.push({ key: 'br', tone: 'danger', label: t('auAttBroken'), n: num(v?.brokenAtSeq) ?? 1, to: to('auditTrail') });
  if (!access.error && (expiring ?? 0) > 0) att.push({ key: 'ex', tone: 'warning', label: t('auAttExpiring'), n: expiring!, to: to('teamAccess') });
  if (!exp.error && (failed ?? 0) > 0) att.push({ key: 'sf', tone: 'danger', label: t('auAttSendFailed'), n: failed!, to: to('reportsExports') });
  if (!exp.error && (pending ?? 0) > 0) att.push({ key: 'dr', tone: 'warning', label: t('auAttDrafts'), n: pending!, to: to('reportsExports') });

  // A figure the server did not send is unknown, not zero: then the card must not say that nothing needs attention.
  const unknown = (!!cAudit && valid === undefined) || (!!cAccess && expiring === undefined) || (!!cExp && (failed === undefined || pending === undefined));
  const top = (o: Record<string, number> | undefined, name: (k: string) => string, most: number) => Object.entries(o ?? {}).filter(([, n]) => num(n)).sort((a, b) => b[1] - a[1]).slice(0, most).map(([k, n]) => ({ key: k, label: name(k), value: n }));
  const sections: Section[] = [
    { key: 'trail', title: t('auSecTrail'), show: cAudit, state: { loading: ver.loading || cov.loading, error: ver.error ?? cov.error, reload: () => { ver.reload(); cov.reload(); } }, to: to('auditTrail'), toLabel: t('mwOpen'), chart: <BarList title={t('vizActions')} bars={top(cov.data?.byAction, (k) => actionText(k, lang), 8)} />, rows: [
      { key: 'a', label: t('auKpiIntegrity'), value: integrity }, { key: 'b', label: t('auVerified'), value: val(v?.verifiedCount, ver) },
      { key: 'c', label: t('auKpiEntries'), value: val(cov.data?.total, cov) }, { key: 'd', label: t('auAllowed'), value: val(cov.data?.allowed, cov) }, { key: 'e', label: t('auKpiDenied'), value: val(cov.data?.denied, cov) }] },
    { key: 'access', title: t('auSecAccess'), show: cAccess, state: access, to: to('teamAccess'), toLabel: t('mwOpen'), chart: <BarList title={t('vizDeniedWhy')} bars={top(access.data?.deniedAccessesByReason, (k) => reasonText(k, lang), 6)} />, rows: [
      { key: 'a', label: t('auKpiExpiring'), value: val(expiring, access) }, { key: 'b', label: t('auDeniedAccess'), value: val(denied, access) }] },
    { key: 'exports', title: t('auSecExports'), show: cExp, state: exp, to: to('reportsExports'), toLabel: t('mwOpen'), rows: [
      { key: 'a', label: t('auKpiExports'), value: val(exp.data?.drafts, exp) }, { key: 'b', label: t('auApproved'), value: val(exp.data?.approved, exp) },
      { key: 'c', label: t('auSent'), value: val(exp.data?.sent, exp) }, { key: 'd', label: t('auAttSendFailed'), value: val(exp.data?.sendFailed, exp) }] },
  ];
  const visible = sections.filter((s) => s.show);
  const ready = !visible.some((s) => s.state.loading);
  const allErr = visible.length > 0 && visible.every((s) => s.state.error);

  return (
    <HomeFrame title={t('nav.myAudit')} lead={t('desc.myAudit')} anyAllowed={visible.length > 0} partial={partial} onRefresh={refresh} updated={updated}>
      <KpiGrid kpis={kpis} label={t('auBasis')} />
      <div className="mw-cols mw-gap">
        <div className="hm-grid hm-grid--2 hm-grid--flush">{visible.map((s) => <SectionCard key={s.key} s={s} />)}</div>
        <div className="mw-side-col"><AttentionCard items={att} ready={ready} error={allErr} partial={partial} unknown={unknown} title={t('mwAttention')} none={t('auAttNone')} /></div>
      </div>
    </HomeFrame>
  );
}

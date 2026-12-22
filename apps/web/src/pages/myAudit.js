import { jsx as _jsx, jsxs as _jsxs } from "react/jsx-runtime";
import { useCallback, useEffect, useRef, useState } from 'react';
import { FileOutput, KeyRound, ListChecks, ShieldCheck } from 'lucide-react';
import { api } from '../api';
import { useLoad } from '../components/useLoad';
import { StatusPill } from '../components/pattern/kit';
import { allowed, area, paths } from '../routes';
import { useSession } from '../session';
import { AttentionCard, Figure, HomeFrame, KpiGrid, SectionCard, num } from './homeShared';
const sum = (o) => (o && typeof o === 'object' ? Object.values(o).reduce((a, b) => a + (typeof b === 'number' ? b : 0), 0) : undefined);
export function MyAudit() {
    const { t, capabilities, can } = useSession();
    const cAudit = can('audit-trail.read'), cAccess = can('team-access.report.read'), cExp = can('reports.exports.report.read');
    const ver = useLoad(() => (cAudit ? api('GET', '/audit/verification') : Promise.resolve(null)), [cAudit]);
    const cov = useLoad(() => (cAudit ? api('GET', '/audit/coverage') : Promise.resolve(null)), [cAudit]);
    const access = useLoad(() => (cAccess ? api('GET', '/access/report') : Promise.resolve(null)), [cAccess]);
    const exp = useLoad(() => (cExp ? api('GET', '/reports/exports/report') : Promise.resolve(null)), [cExp]);
    const [updated, setUpdated] = useState(null);
    const loads = [ver, cov, access, exp];
    const refresh = useCallback(() => { loads.forEach((l) => l.reload()); }, loads); // eslint-disable-line react-hooks/exhaustive-deps
    const ref = useRef(refresh);
    ref.current = refresh;
    useEffect(() => { const id = window.setInterval(() => { if (!document.hidden)
        ref.current(); }, 60_000); return () => window.clearInterval(id); }, []);
    useEffect(() => { if (loads.some((l) => l.data))
        setUpdated(new Date()); }, [ver.data, cov.data, access.data, exp.data]); // eslint-disable-line react-hooks/exhaustive-deps
    const to = (k) => (allowed(area(k), 'workspace', capabilities) ? paths.area(k) : undefined);
    const NA = t('mwNA');
    const val = (v, l) => _jsx(Figure, { value: num(v), state: l });
    const partial = [cAudit && (ver.error || cov.error), cAccess && access.error, cExp && exp.error].some(Boolean);
    const si = { size: 20, 'aria-hidden': true, focusable: false };
    const v = ver.data;
    const valid = v && typeof v.valid === 'boolean' ? v.valid : undefined;
    const integrity = ver.error ? _jsx("span", { className: "mc-na", children: NA }) : ver.loading ? _jsx("span", { className: "mc-na", children: NA })
        : valid === undefined ? _jsx("span", { className: "mc-na", children: NA })
            : valid ? _jsx(StatusPill, { tone: "success", children: t('auIntact') }) : _jsx(StatusPill, { tone: "danger", children: t('auBroken') });
    const expiring = access.data && Array.isArray(access.data.expiringWithin30Days) ? access.data.expiringWithin30Days.length : undefined;
    const denied = sum(access.data?.deniedAccessesByReason);
    const failed = num(exp.data?.sendFailed);
    const pending = num(exp.data?.drafts);
    const kpis = [];
    if (cAudit) {
        kpis.push({ key: 'int', icon: _jsx(ShieldCheck, { ...si }), tone: valid === false ? 'danger' : valid ? 'success' : 'neutral', label: t('auKpiIntegrity'), value: integrity, to: to('auditTrail') });
        kpis.push({ key: 'ent', icon: _jsx(ListChecks, { ...si }), tone: 'info', label: t('auKpiEntries'), value: val(cov.data?.total, cov), to: to('auditTrail') });
        kpis.push({ key: 'den', icon: _jsx(ShieldCheck, { ...si }), tone: 'warning', label: t('auKpiDenied'), value: val(cov.data?.denied, cov), to: to('auditTrail') });
    }
    if (cAccess)
        kpis.push({ key: 'exp', icon: _jsx(KeyRound, { ...si }), tone: 'warning', label: t('auKpiExpiring'), value: val(expiring, access), to: to('teamAccess') });
    if (cExp)
        kpis.push({ key: 'xp', icon: _jsx(FileOutput, { ...si }), tone: 'info', label: t('auKpiExports'), value: val(exp.data?.drafts, exp), to: to('reportsExports') });
    const att = [];
    if (!ver.error && valid === false)
        att.push({ key: 'br', tone: 'danger', label: t('auAttBroken'), n: num(v?.brokenAtSeq) ?? 1, to: to('auditTrail') });
    if (!access.error && (expiring ?? 0) > 0)
        att.push({ key: 'ex', tone: 'warning', label: t('auAttExpiring'), n: expiring, to: to('teamAccess') });
    if (!exp.error && (failed ?? 0) > 0)
        att.push({ key: 'sf', tone: 'danger', label: t('auAttSendFailed'), n: failed, to: to('reportsExports') });
    if (!exp.error && (pending ?? 0) > 0)
        att.push({ key: 'dr', tone: 'warning', label: t('auAttDrafts'), n: pending, to: to('reportsExports') });
    // A figure the server did not send is unknown, not zero: then the card must not say that nothing needs attention.
    const unknown = (!!cAudit && valid === undefined) || (!!cAccess && expiring === undefined) || (!!cExp && (failed === undefined || pending === undefined));
    const sections = [
        { key: 'trail', title: t('auSecTrail'), show: cAudit, state: { loading: ver.loading || cov.loading, error: ver.error ?? cov.error, reload: () => { ver.reload(); cov.reload(); } }, to: to('auditTrail'), toLabel: t('mwOpen'), rows: [
                { key: 'a', label: t('auKpiIntegrity'), value: integrity }, { key: 'b', label: t('auVerified'), value: val(v?.verifiedCount, ver) },
                { key: 'c', label: t('auKpiEntries'), value: val(cov.data?.total, cov) }, { key: 'd', label: t('auAllowed'), value: val(cov.data?.allowed, cov) }, { key: 'e', label: t('auKpiDenied'), value: val(cov.data?.denied, cov) }
            ] },
        { key: 'access', title: t('auSecAccess'), show: cAccess, state: access, to: to('teamAccess'), toLabel: t('mwOpen'), rows: [
                { key: 'a', label: t('auKpiExpiring'), value: val(expiring, access) }, { key: 'b', label: t('auDeniedAccess'), value: val(denied, access) }
            ] },
        { key: 'exports', title: t('auSecExports'), show: cExp, state: exp, to: to('reportsExports'), toLabel: t('mwOpen'), rows: [
                { key: 'a', label: t('auKpiExports'), value: val(exp.data?.drafts, exp) }, { key: 'b', label: t('auApproved'), value: val(exp.data?.approved, exp) },
                { key: 'c', label: t('auSent'), value: val(exp.data?.sent, exp) }, { key: 'd', label: t('auAttSendFailed'), value: val(exp.data?.sendFailed, exp) }
            ] },
    ];
    const visible = sections.filter((s) => s.show);
    const ready = !visible.some((s) => s.state.loading);
    const allErr = visible.length > 0 && visible.every((s) => s.state.error);
    return (_jsxs(HomeFrame, { title: t('nav.myAudit'), lead: t('desc.myAudit'), anyAllowed: visible.length > 0, partial: partial, onRefresh: refresh, updated: updated, children: [_jsx(KpiGrid, { kpis: kpis, label: t('auBasis') }), _jsx("p", { className: "mc-small mc-muted mw-basis", children: t('auBasis') }), _jsxs("div", { className: "mw-cols mw-gap", children: [_jsx("div", { className: "hm-grid", children: visible.map((s) => _jsx(SectionCard, { s: s }, s.key)) }), _jsx("div", { className: "mw-side-col", children: _jsx(AttentionCard, { items: att, ready: ready, error: allErr, partial: partial, unknown: unknown, title: t('mwAttention'), none: t('auAttNone') }) })] })] }));
}

import { jsx as _jsx, jsxs as _jsxs, Fragment as _Fragment } from "react/jsx-runtime";
import { ConfirmButton } from '../components/ConfirmButton';
import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { api, ApiError, downloadCsv } from '../api';
import { ACCOUNT_STATUSES, accountRecordId, accountsPath, parseRecordId, periodQuery, periodValid } from './accountSecurityQuery';
import { Async, Field, Form, Pager, Section, Table, useAction, when } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { eventText, reasonText } from '../codes';
import { paths } from '../routes';
import { useSession } from '../session';
export function AccountSecurityWorkspace() {
    const { t, can } = useSession();
    const [refresh, setRefresh] = useState(0);
    const bump = (r) => { if (r !== undefined)
        setRefresh((n) => n + 1); };
    const invite = useAction();
    const mfa = useAction();
    const end = useAction();
    const susp = useAction();
    const [inv, setInv] = useState({ subject: '', ref: '' });
    const [rev, setRev] = useState({ kind: 'SESSION', target: '' });
    const [sub, setSub] = useState('');
    return (_jsxs(Page, { areaKey: "accountSecurity", kind: "workspace", title: t('nav.accountSecurity'), description: t('desc.accountSecurity'), children: [can('account-security.invite') && (_jsxs(Section, { title: t('invite'), children: [_jsxs(Form, { busy: invite.busy, submitLabel: t('invite'), onSubmit: async () => { bump(await invite.run(() => api('POST', '/identity/invitations', { subject: inv.subject, invitationRef: inv.ref }))); }, children: [_jsx(Field, { label: t('grantSubject'), children: (id) => _jsx("input", { id: id, value: inv.subject, onChange: (e) => setInv({ ...inv, subject: e.target.value }), required: true }) }), _jsx(Field, { label: t('inviteRef'), children: (id) => _jsx("input", { id: id, value: inv.ref, onChange: (e) => setInv({ ...inv, ref: e.target.value }), required: true }) })] }), invite.status] })), _jsxs(Section, { title: t('enrol'), children: [_jsx("button", { className: "btn primary", disabled: mfa.busy, onClick: () => mfa.run(() => api('POST', '/identity/mfa-enrollments')), children: t('enrol') }), mfa.status] }), can('account-security.contain') && _jsxs(_Fragment, { children: [_jsxs(Section, { title: t('endSession'), children: [_jsxs(Form, { busy: end.busy, confirm: true, submitLabel: t('endSession'), onSubmit: async () => { bump(await end.run(() => api('POST', '/identity/revocations', rev))); }, children: [_jsx(Field, { label: t('kind'), children: (id) => _jsxs("select", { id: id, value: rev.kind, onChange: (e) => setRev({ ...rev, kind: e.target.value }), children: [_jsx("option", { value: "SESSION", children: t('kindSession') }), _jsx("option", { value: "DEVICE", children: t('kindDevice') }), _jsx("option", { value: "SUBJECT", children: t('kindSubject') })] }) }), _jsx(Field, { label: t('target'), children: (id) => _jsx("input", { id: id, value: rev.target, onChange: (e) => setRev({ ...rev, target: e.target.value }), required: true }) })] }), end.status] }), _jsxs(Section, { title: t('suspend'), children: [_jsx(Field, { label: t('grantSubject'), children: (id) => _jsx("input", { id: id, value: sub, onChange: (e) => setSub(e.target.value) }) }), _jsxs("div", { className: "row-actions", children: [_jsx(ConfirmButton, { label: t('suspend'), disabled: !sub || susp.busy, onConfirm: async () => { bump(await susp.run(() => api('POST', '/identity/suspensions', { subject: sub, suspended: true }))); } }), _jsx("button", { className: "btn", disabled: !sub || susp.busy, onClick: async () => { bump(await susp.run(() => api('POST', '/identity/suspensions', { subject: sub, suspended: false }))); }, children: t('reactivate') })] }), susp.status] })] }), can('account-security.read') && _jsx(AccountRegister, { refresh: refresh }), can('account-security.read') && _jsx(SecurityEvents, { refresh: refresh })] }));
}
function SecurityEvents({ refresh }) {
    const { t, lang } = useSession();
    const events = usePagedList('/identity/report/events');
    const reload = events.reload;
    useEffect(() => { if (refresh > 0)
        reload(); }, [refresh]); // eslint-disable-line react-hooks/exhaustive-deps
    return (_jsxs(Section, { title: t('securityEvents'), children: [_jsx(Async, { load: events, children: (rows) => (_jsx(Table, { paged: true, caption: t('securityEvents'), head: [t('when'), t('who'), t('what'), t('actions')], rows: rows.map((e) => [when(e.occurredAt, lang), e.subject ?? '', eventText(e.eventType, lang), _jsx(Link, { className: "btn small", to: paths.record('accountSecurity', e.seq), children: t('openRecord') }, e.seq)]) })) }), _jsx(Pager, { list: events, count: events.data?.length ?? 0 })] }));
}
function AccountRegister({ refresh }) {
    const { t, lang } = useSession();
    const [filter, setFilter] = useState({ status: '', search: '' });
    const [cursor, setCursor] = useState(null);
    const page = useLoad(() => api('GET', accountsPath({ ...filter, cursor })), [filter.status, filter.search, cursor, refresh]);
    return (_jsxs(Section, { title: t('acctRegister'), children: [_jsxs("div", { className: "filter-bar", children: [_jsx(Field, { label: t('status'), children: (id) => _jsxs("select", { id: id, value: filter.status, onChange: (e) => { setCursor(null); setFilter({ ...filter, status: e.target.value }); }, children: [_jsx("option", { value: "", children: t('acctAllStatuses') }), ACCOUNT_STATUSES.map((s) => _jsx("option", { value: s, children: t(`acctStatus_${s}`) }, s))] }) }), _jsx(Field, { label: t('acctSearch'), children: (id) => _jsx("input", { id: id, type: "search", value: filter.search, onChange: (e) => { setCursor(null); setFilter({ ...filter, search: e.target.value }); } }) })] }), _jsx(Async, { load: page, children: (r) => _jsxs(_Fragment, { children: [_jsx(Table, { caption: t('acctRegister'), head: [t('grantSubject'), t('status'), t('acctMfa'), t('acctSessionExpiry'), t('acctLastEvent'), t('actions')], rows: (r.items ?? []).map((a) => [a.subject, t(`acctStatus_${a.status}`), t(`acctMfa_${a.mfaStatus}`), when(a.sessionExpiry ?? undefined, lang), when(a.lastEventAt, lang), _jsx(Link, { className: "btn small", to: paths.record('accountSecurity', accountRecordId(a.subject)), children: t('openRecord') }, a.subject)]) }), _jsxs("div", { className: "row-actions", children: [cursor && _jsx("button", { className: "btn small", onClick: () => setCursor(null), children: t('acctFirstPage') }), r.nextCursor && _jsx("button", { className: "btn small", onClick: () => setCursor(r.nextCursor), children: t('acctNextPage') })] })] }) })] }));
}
/** Record route: "account-<id>" opens the account and its history; any other id is a security event number. */
export function AccountSecurityRecord({ id }) {
    const target = parseRecordId(id);
    return target.kind === 'account' ? _jsx(AccountRecord, { id: target.subject }) : _jsx(EventRecord, { id: target.seq });
}
function EventRecord({ id }) {
    const { t, lang } = useSession();
    const report = useLoad(() => api('GET', `/identity/report/events/${encodeURIComponent(id)}`).catch((e) => { if (e instanceof ApiError && e.status === 404)
        return null; throw e; }), [id]);
    if (report.loading && !report.data && !report.error)
        return _jsx(Page, { areaKey: "accountSecurity", kind: "record", title: t('recordTitle', { area: t('nav.accountSecurity') }), children: _jsx("p", { className: "muted", role: "status", children: t('loading') }) });
    const e = report.data;
    if (!e)
        return _jsx(Page, { areaKey: "accountSecurity", kind: "record", title: t('recordTitle', { area: t('nav.accountSecurity') }), children: _jsx("p", { role: "alert", children: t('recordMissing') }) });
    return (_jsx(Page, { areaKey: "accountSecurity", kind: "record", title: t('recordTitle', { area: t('nav.accountSecurity') }), recordLabel: `#${e.seq}`, children: _jsx(Section, { title: eventText(e.eventType, lang), children: _jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('eventNo') }), _jsx("dd", { children: e.seq }), _jsx("dt", { children: t('what') }), _jsx("dd", { children: eventText(e.eventType, lang) }), _jsx("dt", { children: t('who') }), _jsx("dd", { children: e.subject ? _jsx(Link, { to: paths.record('accountSecurity', accountRecordId(e.subject)), children: e.subject }) : '–' }), _jsx("dt", { children: t('requestedBy') }), _jsx("dd", { children: e.actor }), _jsx("dt", { children: t('when') }), _jsx("dd", { children: when(e.occurredAt, lang) })] }) }) }));
}
function AccountRecord({ id }) {
    const { t, lang } = useSession();
    const detail = useLoad(() => api('GET', `/identity/accounts/${encodeURIComponent(id ?? '')}`), [id]);
    const d = detail.data;
    return (_jsxs(Page, { areaKey: "accountSecurity", kind: "record", title: t('recordTitle', { area: t('nav.accountSecurity') }), recordLabel: d?.account.subject, children: [detail.error && _jsx("p", { role: "alert", children: t('recordMissing') }), !d && !detail.error && _jsx("p", { className: "muted", role: "status", children: t('loading') }), d && _jsxs(_Fragment, { children: [_jsx(Section, { title: d.account?.subject, children: _jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('status') }), _jsx("dd", { children: t(`acctStatus_${d.account?.status}`) }), _jsx("dt", { children: t('acctMfa') }), _jsx("dd", { children: t(`acctMfa_${d.account?.mfaStatus}`) }), _jsx("dt", { children: t('acctSessionExpiry') }), _jsx("dd", { children: when(d.account?.sessionExpiry ?? undefined, lang) || '–' }), _jsx("dt", { children: t('acctDevice') }), _jsx("dd", { children: d.account?.deviceRef ?? '–' }), _jsx("dt", { children: t('acctLastEvent') }), _jsx("dd", { children: when(d.account?.lastEventAt, lang) })] }) }), _jsx(Section, { title: t('acctTimeline'), children: _jsx(Table, { caption: t('acctTimeline'), head: [t('eventNo'), t('when'), t('what'), t('requestedBy')], rows: (d.timeline ?? []).map((e) => [String(e.seq), when(e.occurredAt, lang), eventText(e.eventType, lang), e.actor]) }) })] })] }));
}
export function AccountSecurityReports() {
    const { t, lang, can } = useSession();
    const [draft, setDraft] = useState({ from: '', to: '' });
    const [period, setPeriod] = useState('');
    const report = usePagedList(`/identity/report${period}`, undefined, undefined, (b) => { const { revocationsAndSuspensions, ...head } = b; return { items: revocationsAndSuspensions ?? [], head }; });
    const exp = useAction();
    const valid = periodValid(draft.from, draft.to);
    return (_jsxs(Page, { areaKey: "accountSecurity", kind: "reports", title: t('reportsTitle', { area: t('nav.accountSecurity') }), children: [_jsx("p", { className: "muted", children: t('sourceNote') }), _jsxs("div", { className: "filter-bar", children: [_jsx(Field, { label: t('acctPeriodFrom'), children: (id) => _jsx("input", { id: id, type: "date", value: draft.from, onChange: (e) => setDraft({ ...draft, from: e.target.value }) }) }), _jsx(Field, { label: t('acctPeriodTo'), children: (id) => _jsx("input", { id: id, type: "date", value: draft.to, onChange: (e) => setDraft({ ...draft, to: e.target.value }) }) }), _jsx("button", { className: "btn", disabled: !valid, onClick: () => setPeriod(periodQuery(draft.from, draft.to)), children: t('acctApply') })] }), !valid && _jsx("p", { role: "alert", children: t('acctPeriodInvalid') }), can('account-security.export') && _jsxs("p", { children: [_jsx("button", { className: "btn small", disabled: exp.busy || !valid, onClick: () => exp.run(() => downloadCsv(`/identity/report/export${periodQuery(draft.from, draft.to)}`, 'account-security-events.csv')), children: t('downloadCsvLabel') }), exp.status] }), report.error && _jsxs("div", { role: "alert", className: "notice error", children: [report.error, " ", _jsx("button", { className: "btn small", onClick: report.reload, children: t('retry') })] }), report.loading && _jsx("p", { className: "muted", role: "status", children: t('loading') }), report.head && _jsxs(_Fragment, { children: [_jsx(Section, { title: t('sessionsRegistered'), children: _jsx("p", { children: _jsx("strong", { children: report.head.registeredSessions }) }) }), _jsx(Section, { title: t('deniedByReason'), children: _jsx(Table, { caption: t('deniedByReason'), head: [t('result'), t('sumCount')], numeric: [1], rows: Object.entries(report.head.deniedByReason ?? {}).map(([k, v]) => [reasonText(k, lang), String(v)]) }) }), _jsxs(Section, { title: t('securityEvents'), children: [_jsx(Table, { paged: true, caption: t('securityEvents'), head: [t('when'), t('who'), t('what')], rows: (report.data ?? []).map((e) => [when(e.occurredAt, lang), e.subject ?? '', eventText(e.eventType, lang)]) }), _jsx(Pager, { list: report, count: report.data?.length ?? 0 })] })] })] }));
}

import { jsx as _jsx, jsxs as _jsxs, Fragment as _Fragment } from "react/jsx-runtime";
import { ConfirmButton } from '../components/ConfirmButton';
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { Async, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, Notice, Pager } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { paths } from '../routes';
import { useSession } from '../session';
const P = '/integrations/developer-portal';
const tone = (s) => (['APPROVED', 'SANDBOX_ACTIVE'].includes(s) ? 'success' : ['REVOKED', 'REJECTED'].includes(s) ? 'danger' : 'info');
function State({ s }) { const { t } = useSession(); return _jsx(StatusBadge, { text: t(`ptst.${s}`), tone: tone(s) }); }
const SANDBOX = ['sandbox.read', 'sandbox.write'];
const LIVE = ['exchange.send', 'exchange.receive', 'report.read'];
export function PortalWorkspace() {
    const { t, can } = useSession();
    const nav = useNavigate();
    const key = useRequestKey();
    const list = usePagedList(`${P}/clients`);
    const reg = useAction();
    const [f, setF] = useState({ name: '', environment: 'SANDBOX', certFingerprint: '', rateLimitPerMinute: '60', scopes: [] });
    const doReg = async () => {
        const clientId = key.forContent(f);
        const v = await reg.run(() => api('POST', `${P}/clients`, { clientId, name: f.name, environment: f.environment, contractVersion: 'v1', certFingerprint: f.environment === 'LIVE' ? f.certFingerprint : null, rateLimitPerMinute: Number(f.rateLimitPerMinute), scopes: f.scopes }));
        if (v) {
            key.done();
            nav(paths.record('integrationsPortal', v.clientId));
        }
    };
    const options = f.environment === 'SANDBOX' ? SANDBOX : LIVE;
    return (_jsxs(Page, { areaKey: "integrationsPortal", kind: "workspace", title: t('nav.integrationsPortal'), description: t('desc.integrationsPortal'), children: [can('integrations.developer-portal.register') && (_jsxs(Section, { title: t('ptRegister'), children: [_jsx("p", { className: "muted", children: t('ptRegisterHelp') }), _jsxs(Form, { busy: reg.busy, submitLabel: t('ptRegisterDo'), onSubmit: doReg, children: [_jsx(Field, { label: t('ptName'), children: (id) => _jsx("input", { id: id, value: f.name, onChange: (e) => setF({ ...f, name: e.target.value }), required: true, maxLength: 120 }) }), _jsx(Field, { label: t('ptEnv'), children: (id) => _jsxs("select", { id: id, value: f.environment, onChange: (e) => setF({ ...f, environment: e.target.value, scopes: [] }), children: [_jsx("option", { value: "SANDBOX", children: t('ptenv.SANDBOX') }), _jsx("option", { value: "LIVE", children: t('ptenv.LIVE') })] }) }), f.environment === 'LIVE' && _jsx(Field, { label: t('ptFingerprint'), children: (id) => _jsx("input", { id: id, value: f.certFingerprint, onChange: (e) => setF({ ...f, certFingerprint: e.target.value }), required: true, pattern: "[0-9a-f]{64}" }) }), _jsx(Field, { label: t('ptRate'), children: (id) => _jsx("input", { id: id, type: "number", min: 1, max: 6000, value: f.rateLimitPerMinute, onChange: (e) => setF({ ...f, rateLimitPerMinute: e.target.value }), required: true }) }), _jsxs("fieldset", { children: [_jsx("legend", { children: t('ptScopes') }), options.map((s) => _jsxs("label", { children: [_jsx("input", { type: "checkbox", checked: f.scopes.includes(s), onChange: (e) => setF({ ...f, scopes: e.target.checked ? [...f.scopes, s] : (f.scopes ?? []).filter((x) => x !== s) }) }), " ", s, " "] }, s))] })] }), reg.status] })), _jsxs(Section, { title: t('ptClients'), children: [_jsx(Async, { load: list, children: (rows) => rows.length === 0 ? _jsx("p", { className: "muted", children: t('ptNone') }) : (_jsx(Table, { paged: true, caption: t('ptClients'), head: [t('ptName'), t('ptEnv'), t('ptScopes'), t('status'), t('actions')], rows: rows.map((c) => [c.name, t(`ptenv.${c.environment}`), (c.scopes ?? []).join(', '), _jsx(State, { s: c.state }, "s"), _jsx(Link, { className: "btn small", to: paths.record('integrationsPortal', c.clientId), children: t('openRecord') }, c.clientId)]) })) }), _jsx(Pager, { list: list, count: list.data?.length ?? 0 })] })] }));
}
export function PortalRecordPage({ id }) {
    const { t, can } = useSession();
    const client = useLoad(() => api('GET', `${P}/clients/${encodeURIComponent(id ?? '')}`), [id]);
    const step = useAction();
    const key = useRequestKey();
    const [cur, setCur] = useState(null);
    const [secret, setSecret] = useState(null);
    const [text, setText] = useState('');
    const v = cur ?? client.data;
    const base = `${P}/clients/${encodeURIComponent(id ?? '')}`;
    const run = async (path, body) => { const r = await step.run(() => api('POST', `${base}/${path}`, body)); if (r)
        setCur(r); };
    const issue = async () => { const r = await step.run(() => api('POST', `${base}/credentials`, { credentialId: key.forContent({ id, n: v?.activeCredentials ?? 0 }) })); if (r) {
        key.done();
        setSecret(r.secret);
        client.reload();
        setCur(null);
    } };
    return (_jsxs(Page, { areaKey: "integrationsPortal", kind: "record", title: t('recordTitle', { area: t('nav.integrationsPortal') }), recordLabel: v?.name, children: [_jsx(Async, { load: client, children: () => null }), v && (_jsxs(Section, { title: v.name, children: [_jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('status') }), _jsx("dd", { children: _jsx(State, { s: v.state }) }), _jsx("dt", { children: t('ptEnv') }), _jsx("dd", { children: t(`ptenv.${v.environment}`) }), _jsx("dt", { children: t('ptScopes') }), _jsx("dd", { children: (v.scopes ?? []).join(', ') }), _jsx("dt", { children: t('ptRate') }), _jsx("dd", { children: v.rateLimitPerMinute }), _jsx("dt", { children: t('ptCredentials') }), _jsx("dd", { children: v.activeCredentials }), _jsx("dt", { children: t('ptConformance') }), _jsx("dd", { children: v.conformancePassed ? t('ptPassed') : t('ptNotPassed') })] }), secret && _jsxs(Notice, { kind: "warning", role: "alert", children: [t('ptSecretOnce'), " ", _jsx("code", { children: secret })] }), _jsx(Field, { label: t('ptReference'), children: (fid) => _jsx("input", { id: fid, value: text, onChange: (e) => setText(e.target.value), pattern: "[A-Za-z0-9_.:/#\\-]{1,200}" }) }), _jsxs("div", { className: "row-actions", "aria-live": "polite", children: [can('integrations.developer-portal.register') && ['SANDBOX_ACTIVE', 'APPROVED'].includes(v.state) && _jsx("button", { className: "btn small", disabled: step.busy, onClick: issue, children: t('ptIssue') }), can('integrations.developer-portal.decide') && v.environment === 'LIVE' && v.state === 'PENDING' && (_jsxs(_Fragment, { children: [_jsx("button", { className: "btn small", disabled: !text || step.busy, onClick: () => run('conformance', { passed: true, suiteRef: text }), children: t('ptRecordPass') }), _jsx("button", { className: "btn small", disabled: !text || step.busy, onClick: () => run('decision', { decision: 'APPROVE', approvalRef: text }), children: t('approve') }), _jsx("button", { className: "btn small", disabled: !text || step.busy, onClick: () => run('decision', { decision: 'REJECT', approvalRef: text }), children: t('reject') })] })), can('integrations.developer-portal.decide') && ['SANDBOX_ACTIVE', 'APPROVED'].includes(v.state) && _jsx(ConfirmButton, { label: t('ptRevoke'), disabled: !text || step.busy, onConfirm: () => run('decision', { decision: 'REVOKE', approvalRef: text }) })] }), step.status] }))] }));
}
export function PortalReports() {
    const { t } = useSession();
    const r = useLoad(() => api('GET', `${P}/report`));
    return (_jsx(Page, { areaKey: "integrationsPortal", kind: "reports", title: t('reportsTitle', { area: t('nav.integrationsPortal') }), children: _jsx(Async, { load: r, children: (x) => (_jsxs(_Fragment, { children: [_jsx(Section, { title: t('ptReadiness'), children: _jsx(Table, { caption: t('ptReadiness'), head: [t('status'), t('sumCount')], numeric: [1], rows: Object.entries(x.liveReadiness ?? {}).map(([k, n]) => [t(`ptr.${k}`), String(n)]) }) }), _jsx(Section, { title: t('ptClients'), children: _jsx(Table, { caption: t('ptClients'), head: [t('status'), t('sumCount')], numeric: [1], rows: Object.entries(x.clientsByState ?? {}).map(([k, n]) => [k, String(n)]) }) }), _jsx(Section, { title: t('ptUsage'), children: _jsx(Table, { caption: t('ptUsage'), head: [t('ptOutcome'), t('sumCount')], numeric: [1], rows: Object.entries(x.usageByOutcome ?? {}).map(([k, n]) => [t(`ptu.${k}`), String(n)]) }) })] })) }) }));
}

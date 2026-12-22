import { jsx as _jsx, jsxs as _jsxs, Fragment as _Fragment } from "react/jsx-runtime";
import { ConfirmButton } from '../components/ConfirmButton';
import { useState } from 'react';
import { Link } from 'react-router-dom';
import { api, downloadCsv } from '../api';
import { Async, Pager, Field, Form, Section, StatusBadge, Table, toneOf, useAction, useRequestKey, when } from '../components/ui';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { usePagedList } from '../components/usePagedList';
import { KNOWN_ROLES } from '../labels';
import { label, PURPOSE_LABELS, ROLE_LABELS, STATE_LABELS } from '../labels';
import { reasonText } from '../codes';
import { paths } from '../routes';
import { useSession } from '../session';
const PURPOSES = ['foundation_administration', 'registry_management', 'terminology_management', 'audit_review', 'disease_surveillance', 'malaria_programme', 'immunisation_programme', 'government_reporting', 'facility_performance', 'national_dashboard', 'offline_operations', 'data_quality', 'communication', 'workflow_operations', 'form_collection', 'data_exchange', 'document_management', 'api_access', 'report_export', 'outbreak_detection', 'laboratory_surveillance', 'outbreak_response', 'programme_definitions', 'contact_tracing', 'national_indicators', 'emergency_coordination', 'population_denominators', 'vaccination_campaigns', 'cold_chain_monitoring', 'vaccine_safety', 'pharmacovigilance', 'research_evaluation', 'geospatial_analysis', 'patient_identity', 'workforce_registry', 'tenant_lifecycle', 'information_governance', 'ntd_programme', 'backup_recovery', 'localisation', 'mortality_surveillance', 'tb_programme', 'hiv_programme', 'system_monitoring', 'support_operations', 'subscription_licensing', 'forecasting', 'community_health', 'maternal_health', 'ncd_programme', 'one_health_surveillance', 'child_health_programme', 'antimicrobial_resistance', 'civil_registration', 'commodity_monitoring', 'prevention_campaigns', 'area_dashboard'];
export function TeamAccessWorkspace() {
    const { t, lang, can } = useSession();
    const grants = usePagedList('/access/grants');
    const create = useAction();
    const key = useRequestKey();
    const [f, setF] = useState({ subject: '', role: 'auditor', purpose: 'audit_review', scope: 'tenant', from: '', to: '' });
    const set = (k) => (e) => setF({ ...f, [k]: e.target.value });
    const submit = async () => {
        const requestId = key.forContent(f);
        const ok = await create.run(() => api('POST', '/access/grants', {
            requestId, subject: f.subject, role: f.role, resourceScope: f.scope.trim(), purpose: f.purpose,
            validFrom: new Date(f.from).toISOString(), validTo: new Date(f.to).toISOString(),
        }));
        if (ok !== undefined)
            key.done();
        grants.reload();
    };
    return (_jsxs(Page, { areaKey: "teamAccess", kind: "workspace", title: t('nav.teamAccess'), description: t('desc.teamAccess'), children: [can('team-access.request') && (_jsxs(Section, { title: t('grantRequest'), children: [_jsxs(Form, { busy: create.busy, submitLabel: t('grantRequest'), onSubmit: submit, children: [_jsx(Field, { label: t('grantSubject'), children: (id) => _jsx("input", { id: id, value: f.subject, onChange: set('subject'), required: true }) }), _jsx(Field, { label: t('grantRole'), children: (id) => _jsx("select", { id: id, value: f.role, onChange: set('role'), children: KNOWN_ROLES.map((r) => _jsx("option", { value: r, children: label(ROLE_LABELS, r, lang) }, r)) }) }), _jsx(Field, { label: t('grantPurpose'), children: (id) => _jsx("select", { id: id, value: f.purpose, onChange: set('purpose'), children: PURPOSES.map((p) => _jsx("option", { value: p, children: label(PURPOSE_LABELS, p, lang) }, p)) }) }), _jsx(Field, { label: t('grantScope'), hint: t('grantScopeHint'), children: (id) => _jsx("input", { id: id, value: f.scope, onChange: set('scope'), required: true, pattern: "tenant|facility:[0-9a-fA-F-]{36}|area:[A-Z0-9][A-Z0-9_.\\-]{1,39}" }) }), _jsx(Field, { label: t('grantFrom'), children: (id) => _jsx("input", { id: id, type: "datetime-local", value: f.from, onChange: set('from'), required: true }) }), _jsx(Field, { label: t('grantTo'), children: (id) => _jsx("input", { id: id, type: "datetime-local", value: f.to, onChange: set('to'), required: true }) })] }), create.status] })), can('team-access.read') && (_jsxs(Section, { title: t('grants'), children: [_jsx(Async, { load: grants, children: (list) => (_jsx(Table, { caption: t('grants'), head: [t('grantSubject'), t('grantRole'), t('grantPurpose'), t('grantTo'), t('status'), t('actions')], rows: list.map((g) => [g.subject, label(ROLE_LABELS, g.role, lang), label(PURPOSE_LABELS, g.purpose, lang), when(g.validTo, lang), _jsx(StatusBadge, { text: label(STATE_LABELS, g.state, lang), tone: toneOf(g.state) }, "s"), _jsx(Link, { className: "btn small", to: paths.record('teamAccess', g.grantId), children: t('openRecord') }, g.grantId)]), paged: true })) }), _jsx(Pager, { list: grants, count: grants.data?.length ?? 0 })] }))] }));
}
export function TeamAccessRecord({ id }) {
    const { t, lang, can } = useSession();
    const decide = useAction();
    const [approval, setApproval] = useState('');
    const history = useLoad(() => (can('team-access.read') ? api('GET', `/access/grants/${encodeURIComponent(id ?? '')}`) : Promise.resolve(null)), [id]);
    const g = history.data?.grant;
    const act = async (decision) => {
        await decide.run(() => api('POST', `/access/grants/${encodeURIComponent(id ?? '')}/decision`, { decision, approvalRef: approval }));
        history.reload();
    };
    return (_jsxs(Page, { areaKey: "teamAccess", kind: "record", title: t('recordTitle', { area: t('nav.teamAccess') }), recordLabel: g?.subject, children: [_jsx(Async, { load: history, children: () => !g ? _jsx("p", { role: "alert", children: t('recordMissing') }) : null }), g && (_jsxs(Section, { title: g.subject, children: [_jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('grantSubject') }), _jsx("dd", { children: g.subject }), _jsx("dt", { children: t('grantRole') }), _jsx("dd", { children: label(ROLE_LABELS, g.role, lang) }), _jsx("dt", { children: t('grantPurpose') }), _jsx("dd", { children: label(PURPOSE_LABELS, g.purpose, lang) }), _jsx("dt", { children: t('grantFrom') }), _jsx("dd", { children: when(g.validFrom, lang) }), _jsx("dt", { children: t('grantTo') }), _jsx("dd", { children: when(g.validTo, lang) }), _jsx("dt", { children: t('requestedBy') }), _jsx("dd", { children: g.requestedBy }), _jsx("dt", { children: t('status') }), _jsx("dd", { children: _jsx(StatusBadge, { text: label(STATE_LABELS, g.state, lang), tone: toneOf(g.state) }) })] }), can('team-access.decide') && (g.state === 'REQUESTED' || g.state === 'APPROVED') && _jsxs(_Fragment, { children: [_jsx(Field, { label: t('grantApproval'), children: (fid) => _jsx("input", { id: fid, value: approval, onChange: (e) => setApproval(e.target.value) }) }), !approval && _jsx("p", { className: "muted", children: t('decisionNeedsRef') }), _jsxs("div", { className: "row-actions", children: [g.state === 'REQUESTED' && _jsxs(_Fragment, { children: [_jsx("button", { className: "btn small", disabled: !approval || decide.busy, onClick: () => act('APPROVE'), children: t('approve') }), _jsx(ConfirmButton, { className: "btn small", label: t('reject'), disabled: !approval || decide.busy, onConfirm: () => act('REJECT') })] }), g.state === 'APPROVED' && _jsx(ConfirmButton, { label: t('revoke'), disabled: !approval || decide.busy, onConfirm: () => act('REVOKE') })] }), decide.status] })] })), g && history.data && (_jsx(Section, { title: t('grantHistory'), children: _jsx(Table, { caption: t('grantHistory'), head: [t('when'), t('status'), t('grantApproval'), t('requestedBy')], rows: [[when(history.data.requestedAt, lang), label(STATE_LABELS, 'REQUESTED', lang), '–', g.requestedBy],
                        ...(history.data.decisions ?? []).map((d) => [when(d.occurredAt, lang), label(STATE_LABELS, d.state, lang), d.approvalRef ?? '–', d.actor])] }) }))] }));
}
export function TeamAccessReports() {
    const { t, lang, can } = useSession();
    const report = useLoad(() => api('GET', '/access/report'));
    const exp = useAction();
    return (_jsxs(Page, { areaKey: "teamAccess", kind: "reports", title: t('reportsTitle', { area: t('nav.teamAccess') }), children: [_jsx("p", { className: "muted", children: t('sourceNote') }), can('team-access.export') && _jsxs("p", { children: [_jsx("button", { className: "btn small", disabled: exp.busy, onClick: () => exp.run(() => downloadCsv('/access/register/export', 'team-access-grants.csv')), children: t('downloadCsvLabel') }), exp.status] }), _jsx(Async, { load: report, children: (r) => _jsxs(_Fragment, { children: [_jsx(Section, { title: t('deniedByReason'), children: _jsx(Table, { caption: t('deniedByReason'), head: [t('result'), t('sumCount')], numeric: [1], rows: Object.entries(r.deniedAccessesByReason ?? {}).map(([k, v]) => [reasonText(k, lang), String(v)]) }) }), _jsx(Section, { title: t('expiring'), children: _jsx(Table, { caption: t('expiring'), head: [t('grantSubject'), t('grantRole'), t('grantTo')], rows: (r.expiringWithin30Days ?? []).map((g) => [g.subject, label(ROLE_LABELS, g.role, lang), when(g.validTo, lang)]) }) })] }) })] }));
}

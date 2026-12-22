import { jsx as _jsx, jsxs as _jsxs, Fragment as _Fragment } from "react/jsx-runtime";
import { ConfirmButton } from '../components/ConfirmButton';
import { useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../api';
import { Async, Pager, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Notice } from '../components/ui';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { usePagedList } from '../components/usePagedList';
import { parseLines } from '../labels';
import { paths } from '../routes';
import { useSession } from '../session';
const F = '/administration/forms';
const tone = (s) => (s === 'APPROVED' ? 'success' : s === 'REJECTED' ? 'danger' : s === 'RETIRED' ? 'neutral' : 'info');
const num = (v) => (v ? Number(v) : null);
/** Lines: id, type, required (yes/no), English label, French label, then optional options (a|b) or range (min|max) or justification reference, then optional branch (field=value). */
function parseFields(text) {
    return parseLines(text).map(([id, type, req, en, fr, extra, branch]) => {
        const [bf, bv] = (branch ?? '').split('=');
        return { id, type, required: req === 'yes', labelEn: en, labelFr: fr, choices: type === 'CHOICE' && extra ? extra.split('|') : null,
            min: type === 'NUMBER' ? num(extra?.split('|')[0]) : null, max: type === 'NUMBER' ? num(extra?.split('|')[1]) : null,
            showIfField: bf || null, showIfValue: bv || null, justificationRef: type === 'IDENTIFIER' && extra ? extra : null };
    });
}
export function FormsWorkspace() {
    const { t, can } = useSession();
    const key = useRequestKey();
    const forms = usePagedList(`${F}/definitions`);
    const propose = useAction();
    const decide = useAction();
    const [df, setDf] = useState({ formKey: '', version: '1', fields: '' });
    const [approval, setApproval] = useState('');
    const doPropose = async () => { const formId = key.forContent(df); const v = await propose.run(() => api('POST', `${F}/definitions`, { formId, formKey: df.formKey, version: Number(df.version), fields: parseFields(df.fields) })); if (v) {
        key.done();
        forms.reload();
    } };
    const doDecide = async (id, decision) => { const v = await decide.run(() => api('POST', `${F}/definitions/${id}/decision`, { decision, approvalRef: approval })); if (v)
        forms.reload(); };
    return (_jsxs(Page, { areaKey: "forms", kind: "workspace", title: t('nav.forms'), description: t('desc.forms'), children: [can('administration.forms.design') && (_jsxs(Section, { title: t('fmDesign'), children: [_jsx("p", { className: "muted", children: t('fmDesignHelp') }), _jsxs(Form, { busy: propose.busy, submitLabel: t('fmProposeDo'), onSubmit: doPropose, children: [_jsx(Field, { label: t('fmKey'), children: (id) => _jsx("input", { id: id, value: df.formKey, onChange: (e) => setDf({ ...df, formKey: e.target.value }), required: true, pattern: "[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}" }) }), _jsx(Field, { label: t('fmVersion'), children: (id) => _jsx("input", { id: id, type: "number", min: 1, value: df.version, onChange: (e) => setDf({ ...df, version: e.target.value }), required: true }) }), _jsx(Field, { label: t('fmFields'), children: (id) => _jsx("textarea", { id: id, rows: 6, value: df.fields, onChange: (e) => setDf({ ...df, fields: e.target.value }), required: true }) })] }), propose.status] })), _jsxs(Section, { title: t('fmForms'), children: [can('administration.forms.decide') && _jsx(Field, { label: t('grantApproval'), children: (id) => _jsx("input", { id: id, value: approval, onChange: (e) => setApproval(e.target.value) }) }), _jsx(Async, { load: forms, children: (rows) => rows.length === 0 ? _jsx("p", { className: "muted", children: t('fmNone') }) : (_jsx(Table, { caption: t('fmForms'), head: [t('fmKey'), t('fmResponses'), t('status'), t('actions')], rows: rows.map((d) => [`${d.formKey} v${d.version}`, String(d.responses), _jsx(StatusBadge, { text: t(`fms.${d.state}`), tone: tone(d.state) }, "s"), _jsxs("span", { className: "row-actions", children: [_jsx(Link, { className: "btn small", to: paths.record('forms', d.formId), children: t('openRecord') }), d.state === 'PROPOSED' && can('administration.forms.decide') && (_jsxs(_Fragment, { children: [_jsx("button", { className: "btn small", disabled: !approval || decide.busy, onClick: () => doDecide(d.formId, 'APPROVE'), children: t('fmPublish') }), _jsx("button", { className: "btn small", disabled: !approval || decide.busy, onClick: () => doDecide(d.formId, 'REJECT'), children: t('reject') })] })), d.state === 'APPROVED' && can('administration.forms.decide') && _jsx(ConfirmButton, { label: t('fmRetire'), disabled: !approval || decide.busy, onConfirm: () => doDecide(d.formId, 'RETIRE') })] }, "a")]), paged: true })) }), _jsx(Pager, { list: forms, count: forms.data?.length ?? 0 }), decide.status] })] }));
}
function visible(f, answers, all) {
    if (!f.showIfField)
        return true;
    const src = all.find((x) => x.id === f.showIfField);
    return !!src && visible(src, answers, all) && answers[src.id] === f.showIfValue;
}
export function FormsRecordPage({ id }) {
    const { t, lang, can } = useSession();
    const form = useLoad(() => api('GET', `${F}/definitions/${encodeURIComponent(id ?? '')}`), [id]);
    const resps = usePagedList(`${F}/definitions/${encodeURIComponent(id ?? '')}/responses`);
    const submit = useAction();
    const key = useRequestKey();
    const [answers, setAnswers] = useState({});
    const [done, setDone] = useState(null);
    const v = form.data;
    const label = (f) => (lang === 'fr' ? f.labelFr : f.labelEn);
    const go = async () => {
        const shown = Object.fromEntries(Object.entries(answers).filter(([k, val]) => val !== '' && visible(v.fields.find((f) => f.id === k), answers, v.fields)));
        const r = await submit.run(() => api('POST', `${F}/definitions/${encodeURIComponent(id ?? '')}/responses`, { responseId: key.forContent({ id, shown }), answers: shown }));
        if (r) {
            key.done();
            setAnswers({});
            setDone(t('fmSaved', { v: String(r.version) }));
            resps.reload();
            form.reload();
        }
    };
    return (_jsxs(Page, { areaKey: "forms", kind: "record", title: t('recordTitle', { area: t('nav.forms') }), recordLabel: v ? `${v.formKey} v${v.version}` : undefined, children: [_jsx(Async, { load: form, children: () => null }), v && (_jsxs(_Fragment, { children: [_jsxs(Section, { title: `${v.formKey} v${v.version}`, children: [_jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('status') }), _jsx("dd", { children: _jsx(StatusBadge, { text: t(`fms.${v.state}`), tone: tone(v.state) }) }), _jsx("dt", { children: t('fmResponses') }), _jsx("dd", { children: v.responses })] }), _jsx(Table, { caption: t('fmFields'), head: [t('fmFieldId'), t('fmType'), t('fmRequired'), t('fmLabel'), t('fmBranch')], rows: (v.fields ?? []).map((f) => [f.id, t(`fmt.${f.type}`), f.required ? t('fmYes') : t('fmNo'), label(f), f.showIfField ? `${f.showIfField} = ${f.showIfValue}` : '—']) })] }), v.state === 'RETIRED' && _jsx(Notice, { kind: "warning", role: "status", children: t('fmRetiredNote') }), v.state === 'APPROVED' && can('administration.forms.submit') && (_jsxs(Section, { title: t('fmFill'), children: [_jsx(Form, { busy: submit.busy, submitLabel: t('fmSubmit'), onSubmit: go, children: (v.fields ?? []).filter((f) => visible(f, answers, v.fields)).map((f) => (_jsx(Field, { label: label(f), children: (fid) => f.type === 'CHOICE'
                                        ? _jsxs("select", { id: fid, value: answers[f.id] ?? '', onChange: (e) => setAnswers({ ...answers, [f.id]: e.target.value }), required: f.required, children: [_jsx("option", { value: "", children: "\u2014" }), f.choices.map((c) => _jsx("option", { value: c, children: c }, c))] })
                                        : f.type === 'BOOLEAN'
                                            ? _jsxs("select", { id: fid, value: answers[f.id] ?? '', onChange: (e) => setAnswers({ ...answers, [f.id]: e.target.value }), required: f.required, children: [_jsx("option", { value: "", children: "\u2014" }), _jsx("option", { value: "true", children: t('fmYes') }), _jsx("option", { value: "false", children: t('fmNo') })] })
                                            : _jsx("input", { id: fid, type: f.type === 'NUMBER' ? 'number' : f.type === 'DATE' ? 'date' : 'text', min: f.min ?? undefined, max: f.max ?? undefined, value: answers[f.id] ?? '', onChange: (e) => setAnswers({ ...answers, [f.id]: e.target.value }), required: f.required }) }, f.id))) }), done && _jsx("p", { role: "status", children: done }), submit.status] })), can('administration.forms.read') && (_jsxs(Section, { title: t('fmResponses'), children: [_jsx(Async, { load: resps, children: (rows) => rows.length === 0 ? _jsx("p", { className: "muted", children: t('fmNone') }) : (_jsx(Table, { caption: t('fmResponses'), head: [t('fmVersionUsed'), t('fmBy'), t('ntWhen')], rows: rows.map((r) => [`v${r.version}`, r.submittedBy, when(r.createdAt, lang)]), paged: true })) }), _jsx(Pager, { list: resps, count: resps.data?.length ?? 0 })] }))] }))] }));
}
export function FormsReports() {
    const { t } = useSession();
    const r = useLoad(() => api('GET', `${F}/report`));
    return (_jsx(Page, { areaKey: "forms", kind: "reports", title: t('reportsTitle', { area: t('nav.forms') }), children: _jsx(Async, { load: r, children: (x) => (_jsxs(_Fragment, { children: [_jsx(Section, { title: t('fmByState'), children: _jsx(Table, { caption: t('fmByState'), head: [t('status'), t('sumCount')], numeric: [1], rows: Object.entries(x.formsByState ?? {}).map(([k, n]) => [t(`fms.${k}`), String(n)]) }) }), _jsx(Section, { title: t('fmUse'), children: _jsx(Table, { caption: t('fmUse'), head: [t('fmKey'), t('fmResponses')], rows: Object.entries(x.responsesByVersion ?? {}).map(([k, n]) => [k, String(n)]) }) }), _jsx(Section, { title: t('fmPending'), children: (x.proposedNotPublished ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('fmNone') }) : _jsx("ul", { children: (x.proposedNotPublished ?? []).map((k) => _jsx("li", { children: k }, k)) }) })] })) }) }));
}

import { jsx as _jsx, jsxs as _jsxs, Fragment as _Fragment } from "react/jsx-runtime";
import { useState } from 'react';
import { api } from '../api';
import { Async, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, Notice } from '../components/ui';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { useSession } from '../session';
import { isOwnRequest } from './myApprovals';
const S = '/settings';
export function SettingsWorkspace() {
    const { t } = useSession();
    const catalogue = useLoad(() => api('GET', S));
    return (_jsxs(Page, { areaKey: "administrationSettings", kind: "workspace", title: t('nav.administrationSettings'), description: t('desc.administrationSettings'), children: [_jsx(Notice, { kind: "info", role: "note", children: t('setRule') }), _jsx(Async, { load: catalogue, children: (c) => (_jsxs(_Fragment, { children: [(c.settings ?? []).map((s) => _jsx(SettingCard, { s: s, reload: catalogue.reload }, s.key)), c.deployment && (_jsxs(Section, { title: t('setFixed'), children: [_jsx("p", { className: "muted", children: t('setFixedNote') }), _jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('setStepUp') }), _jsx("dd", { children: t('setSeconds', { n: c.deployment.stepUpSeconds }) }), _jsx("dt", { children: t('setSupportAccess') }), _jsx("dd", { children: t('setMinutes', { n: c.deployment.supportAccessMinutes }) })] })] }))] })) })] }));
}
function SettingCard({ s, reload }) {
    const { t, lang, can, subject } = useSession();
    const key = useRequestKey();
    const act = useAction();
    const [value, setValue] = useState('');
    const [reason, setReason] = useState('');
    const [notes, setNotes] = useState({});
    const [history, setHistory] = useState(null);
    const name = lang === 'fr' ? s.nameFr : s.nameEn;
    const unit = (n) => `${n} ${t(`setUnit.${s.unit}`)}`;
    const when = (iso) => (iso ? new Date(iso).toLocaleString(lang === 'fr' ? 'fr-CM' : 'en-CM', { timeZone: 'Africa/Douala' }) : '—');
    const min = s.raiseOnly ? s.value : s.floor;
    const loadHistory = async () => { const h = await act.run(() => api('GET', `${S}/history/${s.key}`)); if (h)
        setHistory(h); };
    const propose = async () => {
        const body = { key: s.key, value: Number(value), reason };
        const done = await act.run(() => api('POST', `${S}/proposals`, { proposalId: key.forContent(body), ...body }));
        if (done) {
            key.done();
            setValue('');
            setReason('');
            setHistory(null);
            reload();
        }
    };
    const decide = async (c, decision) => {
        const done = await act.run(() => api('POST', `${S}/proposals/${c.proposalId}/decision`, { decision, reason: notes[c.proposalId] ?? '' }));
        if (done) {
            setHistory(null);
            reload();
        }
    };
    return (_jsxs(Section, { title: name, children: [_jsx("p", { children: lang === 'fr' ? s.descriptionFr : s.descriptionEn }), _jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('setCurrent') }), _jsxs("dd", { children: [_jsx("strong", { children: unit(s.value) }), " ", _jsx(StatusBadge, { text: t(s.source === 'APPROVED' ? 'setApproved' : 'setDefault'), tone: s.source === 'APPROVED' ? 'success' : 'neutral' })] }), _jsx("dt", { children: t('setRange') }), _jsx("dd", { children: t('setRangeValue', { min: s.floor, max: s.ceiling }) })] }), (s.pending ?? []).map((c) => (_jsxs(Notice, { kind: "warning", role: "note", children: [_jsx("p", { children: t('setProposed', { from: c.previousValue, to: c.value, who: c.proposedBy }) }), _jsxs("p", { children: [t('setReason'), ": ", c.reason] }), can('administration.settings.decide') && (isOwnRequest(c.proposedBy, subject)
                        ? _jsx("p", { children: t('setOwn') })
                        : (_jsxs("div", { className: "row-actions", children: [_jsx(Field, { label: t('setDecisionReason'), children: (id) => _jsx("input", { id: id, value: notes[c.proposalId] ?? '', maxLength: 1000, onChange: (e) => setNotes({ ...notes, [c.proposalId]: e.target.value }) }) }), _jsx("button", { type: "button", className: "btn small", disabled: act.busy || !(notes[c.proposalId] ?? '').trim(), onClick: () => decide(c, 'APPROVE'), children: t('approve') }), _jsx("button", { type: "button", className: "btn small", disabled: act.busy || !(notes[c.proposalId] ?? '').trim(), onClick: () => decide(c, 'REJECT'), children: t('setReject') })] })))] }, c.proposalId))), can('administration.settings.propose') && (_jsxs(Form, { busy: act.busy, submitLabel: t('setProposeDo'), onSubmit: propose, children: [_jsx(Field, { label: t('setNewValue'), hint: s.raiseOnly ? t('setRaiseOnly') : undefined, children: (id) => _jsx("input", { id: id, type: "number", inputMode: "numeric", step: 1, min: min, max: s.ceiling, required: true, value: value, onChange: (e) => setValue(e.target.value) }) }), _jsx(Field, { label: t('setReason'), children: (id) => _jsx("input", { id: id, required: true, maxLength: 1000, value: reason, onChange: (e) => setReason(e.target.value) }) })] })), _jsx("div", { className: "row-actions", children: _jsx("button", { type: "button", className: "btn small", "aria-expanded": history !== null, onClick: () => (history === null ? loadHistory() : setHistory(null)), children: t(history === null ? 'setShowHistory' : 'setHideHistory') }) }), act.status, history !== null && (history.length === 0 ? _jsx("p", { className: "muted", children: t('setNoHistory') }) : (_jsx(Table, { caption: `${t('setHistory')}: ${name}`, head: [t('setChange'), t('setProposedBy'), t('setReason'), t('setOutcome'), t('setDecidedBy')], rows: history.map((c) => [`${c.previousValue} → ${c.value}`, `${c.proposedBy} · ${when(c.proposedAt)}`, c.reason, t(`setState.${c.state}`), c.decidedBy ? `${c.decidedBy} · ${when(c.decidedAt)} · ${c.decisionReason ?? ''}` : '—']) })))] }));
}

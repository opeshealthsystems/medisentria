import { jsx as _jsx, jsxs as _jsxs } from "react/jsx-runtime";
import { api } from '../api';
import { Section, useAction } from '../components/ui';
import { Page } from '../components/Page';
import { label, ROLE_LABELS } from '../labels';
import { useSession } from '../session';
/** Personal account only. Privileged security administration lives under the account-security area. */
export function Account() {
    const { t, lang, subject, roles, signOut } = useSession();
    const mfa = useAction();
    return (_jsxs(Page, { areaKey: "account", kind: "workspace", title: t('accountTitle'), description: t('desc.account'), children: [_jsxs(Section, { title: t('signedInAs'), children: [_jsx("p", { className: "subject", children: subject }), _jsxs("p", { children: [t('roles'), ": ", roles.length ? roles.map((r) => label(ROLE_LABELS, r, lang)).join(', ') : t('noRoles')] })] }), _jsxs(Section, { title: t('enrol'), children: [_jsx("button", { className: "btn primary", disabled: mfa.busy, onClick: () => mfa.run(() => api('POST', '/identity/mfa-enrollments')), children: t('enrol') }), mfa.status] }), _jsx("button", { className: "btn", onClick: signOut, children: t('signOut') })] }));
}

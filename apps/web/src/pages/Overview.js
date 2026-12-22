import { jsx as _jsx, jsxs as _jsxs } from "react/jsx-runtime";
import { Link } from 'react-router-dom';
import { User, UserX } from 'lucide-react';
import { usePub } from '../components/PublicShell';
import { useAuthText } from '../authText';
import '../auth.css';
import { Page } from '../components/Page';
import { Icon } from '../components/icons';
import { label, ROLE_LABELS } from '../labels';
import { paths, sidebar } from '../routes';
import { useSession } from '../session';
import './pageWidgets.css';
/** One short line per tile: the first sentence of the area description; CSS clamps it to a single line. */
const firstSentence = (text) => text.split(/(?<=[.!?])\s/)[0];
const DASHBOARDS = ['dashboardFacility', 'dashboardDistrict', 'dashboardRegion'];
/** The index of everything the signed-in person may open, grouped by section, under a welcome strip. No data beyond what the session already holds. */
export function Overview() {
    const { t, lang, capabilities, subject, roles } = useSession();
    const p = usePub();
    const a = useAuthText();
    const groups = sidebar(capabilities).map((g) => ({ ...g, items: (g.items ?? []).filter((a) => a.key !== 'overview') })).filter((g) => (g.items ?? []).length > 0);
    const mine = sidebar(capabilities).flatMap((g) => g.items).filter((a) => DASHBOARDS.includes(a.key));
    const count = groups.reduce((n, g) => n + (g.items ?? []).length, 0);
    const today = new Date().toLocaleDateString(lang, { weekday: 'long', year: 'numeric', month: 'long', day: 'numeric' });
    return (_jsxs(Page, { areaKey: "overview", kind: "workspace", title: count ? t('overviewTitle') : p('pub.naTitle'), description: count ? t('overviewBody') : undefined, children: [_jsxs("section", { className: "ov-welcome", "aria-label": t('ovWelcome'), children: [_jsxs("div", { className: "ov-welcome-who", children: [_jsx("p", { className: "ov-welcome-meta", children: t('ovWelcome') }), _jsx("p", { className: "ov-welcome-name", children: subject }), _jsxs("p", { className: "ov-welcome-meta", children: [roles.length ? roles.map((r) => label(ROLE_LABELS, r, lang)).join(', ') : t('noRoles'), " \u00B7 ", today] }), _jsx("p", { className: "ov-welcome-meta", children: t('ovScope') })] }), count > 0 && _jsx("p", { className: "ov-count", children: t('ovCount', { n: String(count) }) })] }), count === 0 && (_jsxs("section", { className: "no-access", "aria-label": p('pub.naTitle'), children: [_jsx("span", { className: "no-access-icon", children: _jsx(UserX, { size: 28, "aria-hidden": "true", focusable: "false" }) }), _jsxs("div", { className: "no-access-body", children: [_jsx("p", { className: "no-access-eyebrow", children: a('auth.naEyebrow') }), _jsx("p", { children: p('pub.naBody') }), _jsxs("ol", { className: "no-access-steps", children: [_jsxs("li", { children: [_jsx("span", { className: "no-access-num", "aria-hidden": "true", children: "1" }), _jsx("span", { children: p('pub.naStep1') })] }), _jsxs("li", { children: [_jsx("span", { className: "no-access-num", "aria-hidden": "true", children: "2" }), _jsx("span", { children: p('pub.naStep2') })] })] }), _jsx("p", { className: "no-access-note", children: a('auth.naHow') }), _jsxs(Link, { className: "btn", to: paths.area('account'), children: [_jsx(User, { size: 20, "aria-hidden": "true", focusable: "false" }), p('pub.naAccount')] })] })] })), mine.length > 0 && (_jsxs("section", { className: "card", "aria-labelledby": "ov-your-dashboard", children: [_jsxs("h2", { id: "ov-your-dashboard", children: [_jsx(Icon, { name: "gauge" }), " ", t('ovDashTitle')] }), _jsx("p", { className: "muted", children: t('ovDashBody') }), _jsx("div", { className: "action-bar", children: mine.map((a) => _jsx(Link, { className: "btn primary", to: paths.area(a.key), children: t(`ovDashOpen.${a.key}`) }, a.key)) })] })), groups.map((g) => (_jsxs("section", { className: "tile-group", "aria-labelledby": `ov-${g.group}`, children: [_jsx("h2", { id: `ov-${g.group}`, children: t(`group.${g.group}`) }), _jsx("div", { className: "grid", children: (g.items ?? []).map((a) => (_jsxs(Link, { to: paths.area(a.key), className: "card tile", children: [_jsxs("h3", { children: [_jsx(Icon, { name: a.icon }), " ", t(`nav.${a.key}`)] }), _jsx("p", { className: "muted tile-text", children: firstSentence(t(`desc.${a.key}`)) })] }, a.key))) })] }, g.group)))] }));
}

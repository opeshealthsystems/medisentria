import { jsx as _jsx, jsxs as _jsxs } from "react/jsx-runtime";
import { AlertOctagon, AlertTriangle, CheckCircle2, CircleDashed, Clock, Info, Send, XCircle } from 'lucide-react';
const ICON = { danger: AlertTriangle, 'danger-solid': AlertOctagon, warning: Clock, info: Send, success: CheckCircle2, neutral: CircleDashed };
/** Status pill: icon and word always together. The tone is chosen by the caller from the STORED status value, never by reading the word. */
export function StatusPill({ tone, children }) {
    const I = ICON[tone];
    return _jsxs("span", { className: `mc-pill mc-pill--${tone}`, children: [_jsx(I, { size: 16, "aria-hidden": "true", focusable: "false" }), children] });
}
export function Skeleton({ w = '100%', h = 20 }) {
    return _jsx("span", { className: "mc-skel", style: { width: w, height: h }, "aria-hidden": "true" });
}
export function NotAvailable({ children }) {
    return _jsx("span", { className: "mc-na", children: children });
}
export function Banner({ tone, icon, children, role }) {
    return _jsxs("div", { className: `mc-banner mc-banner--${tone}`, role: role ?? 'status', children: [icon ?? (tone === 'warning' ? _jsx(AlertTriangle, { size: 20, "aria-hidden": "true", focusable: "false" }) : _jsx(Info, { size: 20, "aria-hidden": "true", focusable: "false" })), _jsx("div", { children: children })] });
}
export function ErrorLine({ text, retryLabel, onRetry }) {
    return _jsxs("div", { className: "mc-banner mc-banner--warning", role: "alert", children: [_jsx(XCircle, { size: 20, "aria-hidden": "true", focusable: "false" }), _jsxs("div", { children: [text, " ", _jsx("button", { className: "mc-btn", type: "button", onClick: onRetry, children: retryLabel })] })] });
}

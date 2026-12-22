import { jsx as _jsx, jsxs as _jsxs } from "react/jsx-runtime";
import { useEffect, useRef, useState } from 'react';
import { useSession } from '../session';
/** The inline "Please confirm" group: focus starts on Confirm; "Keep as is" or Escape cancels. */
export function ConfirmInline({ label, onConfirm, onCancel, disabled }) {
    const { t } = useSession();
    const confirmRef = useRef(null);
    useEffect(() => { confirmRef.current?.focus(); }, []);
    return (_jsxs("span", { className: "confirm-inline", role: "group", "aria-label": label, onKeyDown: (e) => { if (e.key === 'Escape') {
            e.preventDefault();
            onCancel();
        } }, children: [_jsx("span", { role: "alert", className: "confirm-text", children: t('confirmAsk', { action: label }) }), _jsx("button", { ref: confirmRef, type: "button", className: "btn small danger", disabled: disabled, onClick: onConfirm, children: t('confirmDo') }), _jsx("button", { type: "button", className: "btn small", onClick: onCancel, children: t('confirmCancel') })] }));
}
/** Two-step state shared by ConfirmButton and confirming forms: cancelling returns focus to the control that opened the prompt. */
export function useConfirmStep(disabled) {
    const [asking, setAsking] = useState(false);
    const opener = useRef(null);
    const cancelled = useRef(false);
    useEffect(() => {
        if (!asking && cancelled.current) {
            cancelled.current = false;
            opener.current?.focus();
        }
    }, [asking]);
    useEffect(() => { if (disabled)
        setAsking(false); }, [disabled]);
    return { asking, opener, ask: () => setAsking(true), cancel: () => { cancelled.current = true; setAsking(false); }, done: () => setAsking(false) };
}
/**
 * A button for an action that cannot be undone from the page (revoke, dispose, void, retire, suspend, close).
 * The first press asks for confirmation inline; only "Confirm" runs the action. "Keep as is" or Escape cancels.
 * The server still decides: this only prevents an accidental press.
 */
export function ConfirmButton({ label, onConfirm, disabled, className = 'btn small' }) {
    const step = useConfirmStep(disabled);
    if (!step.asking)
        return _jsx("button", { ref: step.opener, type: "button", className: className, disabled: disabled, onClick: step.ask, children: label });
    return _jsx(ConfirmInline, { label: label, disabled: disabled, onCancel: step.cancel, onConfirm: () => { step.done(); onConfirm(); } });
}

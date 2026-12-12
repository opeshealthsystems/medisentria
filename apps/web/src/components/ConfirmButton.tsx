import { useEffect, useRef, useState } from 'react';
import { useSession } from '../session';

/** The inline "Please confirm" group: focus starts on Confirm; "Keep as is" or Escape cancels. */
export function ConfirmInline({ label, onConfirm, onCancel, disabled }: { label: string; onConfirm: () => unknown; onCancel: () => void; disabled?: boolean }) {
  const { t } = useSession();
  const confirmRef = useRef<HTMLButtonElement>(null);
  useEffect(() => { confirmRef.current?.focus(); }, []);
  return (
    <span className="confirm-inline" role="group" aria-label={label} onKeyDown={(e) => { if (e.key === 'Escape') { e.preventDefault(); onCancel(); } }}>
      <span role="alert" className="confirm-text">{t('confirmAsk', { action: label })}</span>
      <button ref={confirmRef} type="button" className="btn small danger" disabled={disabled} onClick={onConfirm}>{t('confirmDo')}</button>
      <button type="button" className="btn small" onClick={onCancel}>{t('confirmCancel')}</button>
    </span>
  );
}

/** Two-step state shared by ConfirmButton and confirming forms: cancelling returns focus to the control that opened the prompt. */
export function useConfirmStep<T extends HTMLElement>(disabled?: boolean) {
  const [asking, setAsking] = useState(false);
  const opener = useRef<T>(null);
  const cancelled = useRef(false);
  useEffect(() => {
    if (!asking && cancelled.current) { cancelled.current = false; opener.current?.focus(); }
  }, [asking]);
  useEffect(() => { if (disabled) setAsking(false); }, [disabled]);
  return { asking, opener, ask: () => setAsking(true), cancel: () => { cancelled.current = true; setAsking(false); }, done: () => setAsking(false) };
}

/**
 * A button for an action that cannot be undone from the page (revoke, dispose, void, retire, suspend, close).
 * The first press asks for confirmation inline; only "Confirm" runs the action. "Keep as is" or Escape cancels.
 * The server still decides: this only prevents an accidental press.
 */
export function ConfirmButton({ label, onConfirm, disabled, className = 'btn small' }: {
  label: string; onConfirm: () => unknown; disabled?: boolean; className?: string;
}) {
  const step = useConfirmStep<HTMLButtonElement>(disabled);
  if (!step.asking) return <button ref={step.opener} type="button" className={className} disabled={disabled} onClick={step.ask}>{label}</button>;
  return <ConfirmInline label={label} disabled={disabled} onCancel={step.cancel} onConfirm={() => { step.done(); onConfirm(); }} />;
}

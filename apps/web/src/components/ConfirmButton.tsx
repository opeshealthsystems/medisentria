import { useEffect, useRef, useState } from 'react';
import { useSession } from '../session';

/**
 * A button for an action that cannot be undone from the page (revoke, dispose, void, retire, suspend, close).
 * The first press asks for confirmation inline; only "Confirm" runs the action. "Keep as is" or Escape cancels.
 * The server still decides: this only prevents an accidental press.
 */
export function ConfirmButton({ label, onConfirm, disabled, className = 'btn small' }: {
  label: string; onConfirm: () => unknown; disabled?: boolean; className?: string;
}) {
  const { t } = useSession();
  const [asking, setAsking] = useState(false);
  const confirmRef = useRef<HTMLButtonElement>(null);
  useEffect(() => { if (asking) confirmRef.current?.focus(); }, [asking]);
  useEffect(() => { if (disabled) setAsking(false); }, [disabled]);
  if (!asking) return <button type="button" className={className} disabled={disabled} onClick={() => setAsking(true)}>{label}</button>;
  return (
    <span className="confirm-inline" role="group" aria-label={label} onKeyDown={(e) => { if (e.key === 'Escape') setAsking(false); }}>
      <span role="alert" className="confirm-text">{t('confirmAsk', { action: label })}</span>
      <button ref={confirmRef} type="button" className="btn small danger" disabled={disabled} onClick={() => { setAsking(false); onConfirm(); }}>{t('confirmDo')}</button>
      <button type="button" className="btn small" onClick={() => setAsking(false)}>{t('confirmCancel')}</button>
    </span>
  );
}

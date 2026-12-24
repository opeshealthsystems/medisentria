import { useSession } from '../session';
import './poweredBy.css';

export const OPES_URL = 'https://opeshealthsystems.com';

/** The credit every footer carries (owner rule): who makes the platform, linked to their website. */
export function PoweredBy({ className }: { className?: string }) {
  const { lang } = useSession();
  return (
    <p className={`powered-by${className ? ` ${className}` : ''}`}>
      {lang === 'fr' ? 'Propulsé par' : 'Powered by'} <a href={OPES_URL}>Opes Health Systems</a>
    </p>
  );
}

import { useEffect, type ReactElement, type ReactNode } from 'react';
import { Link } from 'react-router-dom';
import { ArrowRight } from 'lucide-react';
import { getConfig } from '../runtimeConfig';
import { SIGN_IN_PATH } from '../routes';
import { usePub } from './PublicShell';

/** The public pages' way in: sign-in, or on a website that only presents the platform (demoUrl set) the demonstration. */
export function SignInLink({ className, arrow = false, demoLabel, children }: { className?: string; arrow?: boolean; /** Shorter wording for the demonstration, where space is tight. */ demoLabel?: string; children: ReactNode }): ReactElement {
  const p = usePub();
  const { demoUrl } = getConfig();
  const icon = arrow && <ArrowRight size={18} aria-hidden="true" focusable="false" />;
  if (demoUrl) return <a className={className} href={demoUrl}>{demoLabel ?? p('pub.tryDemo')}{icon}</a>;
  return <Link className={className} to={SIGN_IN_PATH}>{children}{icon}</Link>;
}

/** On a presentation website there is no server behind the working pages: their addresses lead to the demonstration. */
export function DemoOr({ children }: { children: ReactElement }): ReactElement | null {
  const { demoUrl } = getConfig();
  useEffect(() => { if (demoUrl) window.location.replace(demoUrl); }, [demoUrl]);
  return demoUrl ? null : children;
}

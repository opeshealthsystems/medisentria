import type { ReactElement } from 'react';
import { Navigate, Route, Routes } from 'react-router-dom';
import { Layout } from './components/Layout';
import { PageHeader, Notice } from './components/ui';
import { canSee, routeFor, ROUTES, SIGN_IN_PATH, type AreaKey } from './routes';
import { useSession } from './session';
import { SignIn } from './pages/SignIn';
import { Overview } from './pages/Overview';
import { TeamAccess } from './pages/TeamAccess';
import { Facilities } from './pages/Facilities';
import { Regions } from './pages/Regions';
import { CodeSets } from './pages/CodeSets';
import { AuditTrail } from './pages/AuditTrail';
import { AccountSecurity } from './pages/AccountSecurity';

const PAGES: Record<AreaKey, () => ReactElement> = {
  overview: Overview, teamAccess: TeamAccess, facilities: Facilities, regions: Regions, codeSets: CodeSets, auditTrail: AuditTrail, accountSecurity: AccountSecurity,
};

function Guard({ area }: { area: AreaKey }) {
  const { token, roles, ready, t } = useSession();
  if (!token) return <Navigate to={SIGN_IN_PATH} replace />;
  if (!ready) return <p className="muted">{t('loading')}</p>;
  if (!canSee(routeFor(area), roles)) {
    return <><PageHeader title={t('notAllowedTitle')} /><Notice kind="info">{t('notAllowedBody')}</Notice></>;
  }
  const Page = PAGES[area];
  return <Page />;
}

export function App() {
  const { token } = useSession();
  return (
    <Routes>
      <Route path={SIGN_IN_PATH} element={token ? <Navigate to={routeFor('overview').path} replace /> : <SignIn />} />
      <Route element={token ? <Layout /> : <Navigate to={SIGN_IN_PATH} replace />}>
        {ROUTES.map((r) => <Route key={r.key} path={r.path} element={<Guard area={r.key} />} />)}
        <Route path="*" element={<Navigate to={routeFor('overview').path} replace />} />
      </Route>
    </Routes>
  );
}

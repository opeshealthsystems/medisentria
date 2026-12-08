import { Link } from 'react-router-dom';
import { PageHeader } from '../components/ui';
import { visibleRoutes } from '../routes';
import { useSession } from '../session';
import type { Key } from '../i18n';

export function Overview() {
  const { t, roles } = useSession();
  const areas = visibleRoutes(roles).filter((r) => r.key !== 'overview');
  return (
    <>
      <PageHeader title={t('overviewTitle')} description={t('overviewBody')} />
      <div className="grid">
        {areas.map((r) => (
          <Link key={r.key} to={r.path} className="card tile">
            <h2>{t(`nav.${r.key}` as Key)}</h2><p className="muted">{t(`desc.${r.key}` as Key)}</p>
          </Link>
        ))}
      </div>
    </>
  );
}

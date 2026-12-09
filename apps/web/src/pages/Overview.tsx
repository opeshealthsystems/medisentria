import { Link } from 'react-router-dom';
import { Notice } from '../components/ui';
import { Page } from '../components/Page';
import { Icon } from '../components/icons';
import { paths, sidebar } from '../routes';
import { useSession } from '../session';
import type { Key } from '../i18n';

export function Overview() {
  const { t, capabilities } = useSession();
  const areas = sidebar(capabilities).flatMap((g) => g.items).filter((a) => a.key !== 'overview');
  return (
    <Page areaKey="overview" kind="workspace" title={areas.length ? t('overviewTitle') : t('noAccessTitle')} description={areas.length ? t('overviewBody') : undefined}>
      {areas.length === 0 && <Notice kind="info">{t('noAccessBody')}</Notice>}
      <div className="grid">
        {areas.map((a) => (
          <Link key={a.key} to={paths.area(a.key)} className="card tile">
            <h2><Icon name={a.icon} /> {t(`nav.${a.key}` as Key)}</h2><p className="muted">{t(`desc.${a.key}` as Key)}</p>
          </Link>
        ))}
      </div>
    </Page>
  );
}

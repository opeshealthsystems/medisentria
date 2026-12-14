import { Link } from 'react-router-dom';
import { Notice } from '../components/ui';
import { Page } from '../components/Page';
import { Icon } from '../components/icons';
import { paths, sidebar } from '../routes';
import { useSession } from '../session';
import type { Key } from '../i18n';

/** One short line per tile: the first sentence of the area description; CSS clamps it to a single line. */
const firstSentence = (text: string): string => text.split(/(?<=[.!?])\s/)[0];

const DASHBOARDS = ['dashboardFacility', 'dashboardDistrict', 'dashboardRegion'] as const;

export function Overview() {
  const { t, capabilities } = useSession();
  const groups = sidebar(capabilities).map((g) => ({ ...g, items: (g.items ?? []).filter((a) => a.key !== 'overview') })).filter((g) => (g.items ?? []).length > 0);
  const mine = sidebar(capabilities).flatMap((g) => g.items).filter((a) => (DASHBOARDS as readonly string[]).includes(a.key));
  const count = groups.reduce((n, g) => n + (g.items ?? []).length, 0);
  return (
    <Page areaKey="overview" kind="workspace" title={count ? t('overviewTitle') : t('noAccessTitle')} description={count ? t('overviewBody') : undefined}>
      {count === 0 && <Notice kind="info">{t('noAccessBody')}</Notice>}
      {mine.length > 0 && (
        <section className="card" aria-labelledby="ov-your-dashboard">
          <h2 id="ov-your-dashboard"><Icon name="gauge" /> {t('ovDashTitle')}</h2>
          <p className="muted">{t('ovDashBody')}</p>
          <div className="action-bar">{mine.map((a) => <Link key={a.key} className="btn primary" to={paths.area(a.key)}>{t(`ovDashOpen.${a.key}` as Key)}</Link>)}</div>
        </section>
      )}
      {groups.map((g) => (
        <section key={g.group} className="tile-group" aria-labelledby={`ov-${g.group}`}>
          <h2 id={`ov-${g.group}`}>{t(`group.${g.group}` as Key)}</h2>
          <div className="grid">
            {(g.items ?? []).map((a) => (
              <Link key={a.key} to={paths.area(a.key)} className="card tile">
                <h3><Icon name={a.icon} /> {t(`nav.${a.key}` as Key)}</h3><p className="muted tile-text">{firstSentence(t(`desc.${a.key}` as Key))}</p>
              </Link>
            ))}
          </div>
        </section>
      ))}
    </Page>
  );
}

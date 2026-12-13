import { Link } from 'react-router-dom';
import { usePub } from '../components/PublicShell';
import { Page } from '../components/Page';
import { Icon } from '../components/icons';
import { paths, sidebar } from '../routes';
import { useSession } from '../session';
import type { Key } from '../i18n';

/** One short line per tile: the first sentence of the area description; CSS clamps it to a single line. */
const firstSentence = (text: string): string => text.split(/(?<=[.!?])\s/)[0];

export function Overview() {
  const { t, capabilities } = useSession();
  const p = usePub();
  const groups = sidebar(capabilities).map((g) => ({ ...g, items: (g.items ?? []).filter((a) => a.key !== 'overview') })).filter((g) => (g.items ?? []).length > 0);
  const count = groups.reduce((n, g) => n + (g.items ?? []).length, 0);
  return (
    <Page areaKey="overview" kind="workspace" title={count ? t('overviewTitle') : p('pub.naTitle')} description={count ? t('overviewBody') : undefined}>
      {count === 0 && (
        <section className="card no-access" aria-label={p('pub.naTitle')}>
          <p>{p('pub.naBody')}</p>
          <ol><li>{p('pub.naStep1')}</li><li>{p('pub.naStep2')}</li></ol>
          <Link className="btn" to={paths.area('account')}>{p('pub.naAccount')}</Link>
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

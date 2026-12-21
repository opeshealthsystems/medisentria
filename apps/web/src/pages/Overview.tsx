import { Link } from 'react-router-dom';
import { Page } from '../components/Page';
import { Icon } from '../components/icons';
import { Notice } from '../components/ui';
import { label, ROLE_LABELS } from '../labels';
import { paths, sidebar } from '../routes';
import { useSession } from '../session';
import type { Key } from '../i18n';
import './pageWidgets.css';

/** One short line per tile: the first sentence of the area description; CSS clamps it to a single line. */
const firstSentence = (text: string): string => text.split(/(?<=[.!?])\s/)[0];

/** The index of everything the signed-in person may open, grouped by section, under a welcome strip. No data beyond what the session already holds. */
export function Overview() {
  const { t, lang, capabilities, subject, roles } = useSession();
  const groups = sidebar(capabilities).map((g) => ({ ...g, items: (g.items ?? []).filter((a) => a.key !== 'overview') })).filter((g) => (g.items ?? []).length > 0);
  const count = groups.reduce((n, g) => n + (g.items ?? []).length, 0);
  const today = new Date().toLocaleDateString(lang, { weekday: 'long', year: 'numeric', month: 'long', day: 'numeric' });
  return (
    <Page areaKey="overview" kind="workspace" title={count ? t('overviewTitle') : t('noAccessTitle')} description={count ? t('overviewBody') : undefined}>
      <section className="ov-welcome" aria-label={t('ovWelcome')}>
        <div className="ov-welcome-who">
          <p className="ov-welcome-meta">{t('ovWelcome')}</p>
          <p className="ov-welcome-name">{subject}</p>
          <p className="ov-welcome-meta">{roles.length ? roles.map((r) => label(ROLE_LABELS, r, lang)).join(', ') : t('noRoles')} · {today}</p>
          <p className="ov-welcome-meta">{t('ovScope')}</p>
        </div>
        {count > 0 && <p className="ov-count">{t('ovCount', { n: String(count) })}</p>}
      </section>
      {count === 0 && <Notice kind="info">{t('noAccessBody')}</Notice>}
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

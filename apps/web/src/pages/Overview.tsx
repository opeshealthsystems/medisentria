import { Link } from 'react-router-dom';
import { User, UserX } from 'lucide-react';
import { usePub } from '../components/PublicShell';
import { useAuthText } from '../authText';
import '../auth.css';
import { Page } from '../components/Page';
import { Icon } from '../components/icons';
import { label, ROLE_LABELS } from '../labels';
import { paths, sidebar } from '../routes';
import { useSession } from '../session';
import type { Key } from '../i18n';
import './pageWidgets.css';

/** One short line per tile: the first sentence of the area description; CSS clamps it to a single line. */
const firstSentence = (text: string): string => text.split(/(?<=[.!?])\s/)[0];

const DASHBOARDS = ['dashboardFacility', 'dashboardDistrict', 'dashboardRegion'] as const;

/** The index of everything the signed-in person may open, grouped by section, under a welcome strip. No data beyond what the session already holds. */
export function Overview() {
  const { t, lang, capabilities, subject, roles } = useSession();
  const p = usePub();
  const a = useAuthText();
  const groups = sidebar(capabilities).map((g) => ({ ...g, items: (g.items ?? []).filter((a) => a.key !== 'overview') })).filter((g) => (g.items ?? []).length > 0);
  const mine = sidebar(capabilities).flatMap((g) => g.items).filter((a) => (DASHBOARDS as readonly string[]).includes(a.key));
  const count = groups.reduce((n, g) => n + (g.items ?? []).length, 0);
  const today = new Date().toLocaleDateString(lang, { weekday: 'long', year: 'numeric', month: 'long', day: 'numeric' });
  return (
    <Page areaKey="overview" kind="workspace" title={count ? t('overviewTitle') : p('pub.naTitle')} description={count ? t('overviewBody') : undefined}>
      <section className="ov-welcome" aria-label={t('ovWelcome')}>
        <div className="ov-welcome-who">
          <p className="ov-welcome-meta">{t('ovWelcome')}</p>
          <p className="ov-welcome-name">{subject}</p>
          <p className="ov-welcome-meta">{roles.length ? roles.map((r) => label(ROLE_LABELS, r, lang)).join(', ') : t('noRoles')} · {today}</p>
          <p className="ov-welcome-meta">{t('ovScope')}</p>
        </div>
        {count > 0 && <p className="ov-count">{t('ovCount', { n: String(count) })}</p>}
      </section>
      {count === 0 && (
        <section className="no-access" aria-label={p('pub.naTitle')}>
          <span className="no-access-icon"><UserX size={28} aria-hidden="true" focusable="false" /></span>
          <div className="no-access-body">
            <p className="no-access-eyebrow">{a('auth.naEyebrow')}</p>
            <p>{p('pub.naBody')}</p>
            <ol className="no-access-steps"><li><span className="no-access-num" aria-hidden="true">1</span><span>{p('pub.naStep1')}</span></li><li><span className="no-access-num" aria-hidden="true">2</span><span>{p('pub.naStep2')}</span></li></ol>
            <p className="no-access-note">{a('auth.naHow')}</p>
            <Link className="btn" to={paths.area('account')}><User size={20} aria-hidden="true" focusable="false" />{p('pub.naAccount')}</Link>
          </div>
        </section>
      )}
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

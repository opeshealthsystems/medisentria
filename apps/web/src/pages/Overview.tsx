import { Link } from 'react-router-dom';
import { User, UserX } from 'lucide-react';
import { usePub } from '../components/PublicShell';
import { useAuthText } from '../authText';
import '../auth.css';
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
  const a = useAuthText();
  const groups = sidebar(capabilities).map((g) => ({ ...g, items: (g.items ?? []).filter((a) => a.key !== 'overview') })).filter((g) => (g.items ?? []).length > 0);
  const count = groups.reduce((n, g) => n + (g.items ?? []).length, 0);
  return (
    <Page areaKey="overview" kind="workspace" title={count ? t('overviewTitle') : p('pub.naTitle')} description={count ? t('overviewBody') : undefined}>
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

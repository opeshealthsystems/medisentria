import { Link } from 'react-router-dom';
import { ArrowRight, User, UserX } from 'lucide-react';
import { api } from '../api';
import { usePub } from '../components/PublicShell';
import { useAuthText } from '../authText';
import '../auth.css';
import { Page } from '../components/Page';
import { Icon } from '../components/icons';
import { useLoad } from '../components/useLoad';
import { paths, sidebar, type AreaKey } from '../routes';
import { useSession } from '../session';
import type { Key } from '../i18n';
import { NextWork } from './nextWork';
import { GroupPanel, NationalSnapshot } from './areaRows';
import { AreaTrends, Headline, type Level, type View } from './areaFigures';
import './pageWidgets.css';
import './home.css';

/** The widest dashboard the person holds comes first; the others stay one click away. */
const DASHBOARDS = ['dashboard', 'dashboardRegion', 'dashboardDistrict', 'dashboardFacility'] as const;
const LEVEL: Partial<Record<AreaKey, Level>> = { dashboardRegion: 'REGION', dashboardDistrict: 'DISTRICT', dashboardFacility: 'FACILITY' };
const HOMES: readonly AreaKey[] = ['overview', 'myWork', 'myAdmin', 'myAudit', 'nationalOverview', 'myApprovals', 'myClinic', 'myRecords', ...DASHBOARDS];

function AreaSnapshot({ level }: { level: Level }) {
  const { t } = useSession();
  const load = useLoad(() => api<View>('GET', `/dashboard/${level.toLowerCase()}`), [level]);
  if (load.error) return <p className="muted">{load.error}</p>;
  if (!load.data) return <p className="muted" role="status">{t('loading')}</p>;
  const v = load.data;
  const whole = v.total ?? ((v.rows ?? []).length === 1 ? v.rows[0] : null);
  return <>{whole && <><p className="home-place">{whole.name}</p><Headline row={whole} /></>}<AreaTrends level={level} area={v.areaCode ?? null} limit={4} /></>;
}

/** The start page: the person's own dashboard, the next deadlines and every area they may open with its figures. Each block reads what the server grants this person, nothing more. */
export function Overview() {
  const { t, capabilities, can } = useSession();
  const p = usePub();
  const a = useAuthText();
  const all = sidebar(capabilities);
  const items = all.flatMap((g) => g.items ?? []).filter((x) => x.key !== 'overview');
  const groups = all.map((g) => ({ ...g, items: (g.items ?? []).filter((x) => !HOMES.includes(x.key)) })).filter((g) => g.items.length > 0);
  const mine = DASHBOARDS.filter((k) => items.some((x) => x.key === k));
  const homes = items.filter((x) => HOMES.includes(x.key) && !(DASHBOARDS as readonly string[]).includes(x.key));
  const count = items.length;
  const first = mine[0];
  const level = first && LEVEL[first];
  return (
    <Page areaKey="overview" kind="workspace" title={count ? t('overviewTitle') : p('pub.naTitle')}
      actions={homes.length > 0 && <nav className="home-go" aria-label={t('homeGo')}>{homes.map((x) => <Link key={x.key} className="btn small" to={paths.area(x.key)}><Icon name={x.icon} />{t(`nav.${x.key}` as Key)}</Link>)}</nav>}>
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
      {first && (
        <section className="card" aria-labelledby="ov-your-dashboard">
          <div className="home-head"><h2 id="ov-your-dashboard"><Icon name="gauge" /> {t('ovDashTitle')}</h2>
            <div className="home-open">{mine.map((k) => <Link key={k} className="btn small" to={paths.area(k)}>{t(`ovDashOpen.${k}` as Key)}<ArrowRight size={16} aria-hidden="true" focusable="false" /></Link>)}</div></div>
          {level ? <AreaSnapshot level={level} /> : <NationalSnapshot />}
        </section>
      )}
      {can('surveillance.overview.read') && <NextWork />}
      <div className="home-groups">{groups.map((g) => <GroupPanel key={g.group} group={g.group} items={g.items} />)}</div>
    </Page>
  );
}

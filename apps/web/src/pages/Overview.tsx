import { Link } from 'react-router-dom';
import { ArrowRight, CalendarClock, User, UserX } from 'lucide-react';
import { api } from '../api';
import { usePub } from '../components/PublicShell';
import { useAuthText } from '../authText';
import '../auth.css';
import { Page } from '../components/Page';
import { Icon } from '../components/icons';
import { StatusBadge, when } from '../components/ui';
import { useLoad } from '../components/useLoad';
import { loc, refText } from '../format';
import { label, ROLE_LABELS } from '../labels';
import { paths, sidebar, type AreaDef, type AreaKey } from '../routes';
import { useSession } from '../session';
import type { Key } from '../i18n';
import { AreaTrends, Headline, TrendGrid, useSeen, type Level, type Measure, type View } from './areaFigures';
import { HOME_CARDS, readFigure } from './homeCards';
import './pageWidgets.css';
import './home.css';

/** One short line per tile: the first sentence of the area description; CSS clamps it to a single line. */
const firstSentence = (text: string): string => text.split(/(?<=[.!?])\s/)[0];

/** The widest dashboard the person holds comes first; the others stay one click away. */
const DASHBOARDS = ['dashboard', 'dashboardRegion', 'dashboardDistrict', 'dashboardFacility'] as const;
const LEVEL: Partial<Record<AreaKey, Level>> = { dashboardRegion: 'REGION', dashboardDistrict: 'DISTRICT', dashboardFacility: 'FACILITY' };
const HOMES: readonly AreaKey[] = ['overview', 'myWork', 'myAdmin', 'myAudit', 'nationalOverview', 'myApprovals', 'myClinic', 'myRecords', ...DASHBOARDS];

function NationalSnapshot() {
  const { t } = useSession();
  const load = useLoad(() => api<{ measures?: Measure[] }>('GET', '/dashboard/explore'), []);
  if (load.error) return <p className="muted">{load.error}</p>;
  if (!load.data) return <p className="muted" role="status">{t('loading')}</p>;
  return <TrendGrid measures={Array.isArray(load.data.measures) ? load.data.measures : []} limit={6} />;
}

function AreaSnapshot({ level }: { level: Level }) {
  const { t } = useSession();
  const load = useLoad(() => api<View>('GET', `/dashboard/${level.toLowerCase()}`), [level]);
  if (load.error) return <p className="muted">{load.error}</p>;
  if (!load.data) return <p className="muted" role="status">{t('loading')}</p>;
  const v = load.data;
  const whole = v.total ?? ((v.rows ?? []).length === 1 ? v.rows[0] : null);
  return <>{whole && <><p className="home-place">{whole.name}</p><Headline row={whole} /></>}<AreaTrends level={level} area={v.areaCode ?? null} limit={4} /></>;
}

interface WorkItem { kind: 'NOTIFICATION' | 'FACILITY_REPORT'; id: string; officialCode: string | null; facilityName?: string | null; recipientRef: string | null; period: string | null; deadline: string; overdue: boolean }

/** The nearest deadlines of the person's own scope; each opens its record where they may read it. */
function NextWork() {
  const { t, lang, can } = useSession();
  const load = useLoad(() => api<WorkItem[]>('GET', '/surveillance/work?limit=5'), []);
  const rows = Array.isArray(load.data) ? load.data : [];
  const open = (w: WorkItem) => (w.kind === 'NOTIFICATION' ? (can('surveillance.notifications.read') ? paths.record('surveillanceNotifications', w.id) : null) : can('reports.facility-performance.read') ? paths.record('reportsFacilityPerformance', w.id) : null);
  return (
    <section className="card home-work" aria-labelledby="home-next">
      <div className="home-head"><h2 id="home-next"><CalendarClock size={20} aria-hidden="true" focusable="false" /> {t('homeNext')}</h2><Link className="btn small" to={paths.area('surveillanceOverview')}>{t('homeNextAll')}</Link></div>
      {load.error ? <p className="muted">{load.error}</p> : !load.data ? <p className="muted" role="status">{t('loading')}</p> : rows.length === 0 ? <p className="muted">{t('ovNoDeadlines')}</p> : (
        <ul className="home-list">{rows.map((w) => {
          const to = open(w);
          const body = <><span className="home-list-main"><strong>{w.kind === 'NOTIFICATION' ? `${t('ovNotification')}: ${refText(w.recipientRef)}` : `${t('ovReport')}: ${w.period ?? ''}`}</strong><span className="muted">{w.facilityName ?? w.officialCode ?? '—'}</span></span>
            <span className="home-list-end"><span>{when(w.deadline, lang)}</span>{w.overdue && <StatusBadge text={t('homeLate')} tone="danger" />}</span></>;
          return <li key={w.id}>{to ? <Link to={to}>{body}</Link> : <div>{body}</div>}</li>;
        })}</ul>
      )}
    </section>
  );
}

/** An area with its own figures, read from its report when the person may read that report. Without a report it stays a plain link. */
function AreaCard({ a }: { a: AreaDef }) {
  const { t, lang, can } = useSession();
  const source = HOME_CARDS[a.key];
  const ask = !!source && !!a.namespace && can(`${a.namespace}.report.read`);
  const [ref, seen] = useSeen<HTMLAnchorElement>();
  const load = useLoad<unknown>(() => (ask && seen ? api<unknown>('GET', source.path) : Promise.resolve(null)), [ask, seen, source?.path]);
  const figures = ask && load.data ? source.figures.map((x) => ({ ...x, n: readFigure(load.data, x.at) })) : [];
  return (
    <Link ref={ref} to={paths.area(a.key)} className={`card tile home-card${ask && !load.error ? '' : ' is-plain'}`}>
      <h3><Icon name={a.icon} /> {t(`nav.${a.key}` as Key)}</h3>
      {ask && !load.error && (figures.length > 0
        ? <dl className="home-figs">{figures.map((x) => (
          <div key={x.at} className={x.n && x.weight !== 'plain' ? `is-${x.weight}` : undefined}><dt>{t(x.label)}</dt>
            <dd>{x.n === null ? <span className="home-na">{t('areas.NO_DATA')}</span> : `${x.n.toLocaleString(loc(lang))}${x.percent ? ' %' : ''}`}</dd></div>))}</dl>
        : <div className="home-figs is-loading" aria-hidden="true" />)}
      <p className="muted tile-text">{firstSentence(t(`desc.${a.key}` as Key))}</p>
    </Link>
  );
}

/** The start page: the person's own dashboard, the next deadlines and every area they may open with its figures. Each block reads what the server grants this person, nothing more. */
export function Overview() {
  const { t, lang, capabilities, displayName, roles, can } = useSession();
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
  const today = new Date().toLocaleDateString(loc(lang), { weekday: 'long', year: 'numeric', month: 'long', day: 'numeric' });
  const names = roles.map((r) => label(ROLE_LABELS, r, lang));
  return (
    <Page areaKey="overview" kind="workspace" title={count ? t('overviewTitle') : p('pub.naTitle')} description={count ? t('overviewBody') : undefined}>
      <section className="ov-welcome" aria-label={t('ovWelcome')}>
        <div className="ov-welcome-who">
          <p className="ov-welcome-meta">{t('ovWelcome')}</p>
          <p className="ov-welcome-name">{displayName}</p>
          <p className="ov-welcome-meta">{names.length ? names.slice(0, 3).join(', ') + (names.length > 3 ? ` +${names.length - 3}` : '') : t('noRoles')} · {today}</p>
          {count > 0 && <p className="ov-count">{count === 1 ? t('ovCountOne') : t('ovCount', { n: String(count) })}</p>}
        </div>
        {homes.length > 0 && <nav className="home-go" aria-label={t('homeGo')}>{homes.map((x, i) => <Link key={x.key} className={`btn${i === 0 ? ' primary' : ''}`} to={paths.area(x.key)}><Icon name={x.icon} />{t(`nav.${x.key}` as Key)}</Link>)}</nav>}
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
      {first && (
        <section className="card" aria-labelledby="ov-your-dashboard">
          <div className="home-head"><h2 id="ov-your-dashboard"><Icon name="gauge" /> {t('ovDashTitle')}</h2>
            <div className="home-open">{mine.map((k) => <Link key={k} className="btn small" to={paths.area(k)}>{t(`ovDashOpen.${k}` as Key)}<ArrowRight size={16} aria-hidden="true" focusable="false" /></Link>)}</div></div>
          {level ? <AreaSnapshot level={level} /> : <NationalSnapshot />}
        </section>
      )}
      {can('surveillance.overview.read') && <NextWork />}
      <div className="home-groups">{groups.map((g) => (
        <section key={g.group} className={`tile-group span-${Math.min(g.items.length, 3)}`} aria-labelledby={`ov-${g.group}`}>
          <h2 id={`ov-${g.group}`}>{t(`group.${g.group}` as Key)}</h2>
          <div className="grid">{g.items.map((x) => <AreaCard key={x.key} a={x} />)}</div>
        </section>
      ))}</div>
    </Page>
  );
}

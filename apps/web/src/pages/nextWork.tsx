import { Link } from 'react-router-dom';
import { CalendarClock } from 'lucide-react';
import { api } from '../api';
import { StatusBadge, when } from '../components/ui';
import { monthName } from '../components/Trend';
import { useLoad } from '../components/useLoad';
import { refText } from '../format';
import { paths } from '../routes';
import { useSession } from '../session';
import './home.css';

interface WorkItem { kind: 'NOTIFICATION' | 'FACILITY_REPORT'; id: string; officialCode: string | null; facilityName?: string | null; recipientRef: string | null; period: string | null; deadline: string; overdue: boolean }

/** The nearest deadlines of the person's own scope; each opens its record where they may read it. */
export function NextWork({ narrow = false }: { narrow?: boolean }) {
  const { t, lang, can } = useSession();
  const load = useLoad(() => api<WorkItem[]>('GET', '/surveillance/work?limit=5'), []);
  const rows = Array.isArray(load.data) ? load.data : [];
  const open = (w: WorkItem) => (w.kind === 'NOTIFICATION' ? (can('surveillance.notifications.read') ? paths.record('surveillanceNotifications', w.id) : null) : can('reports.facility-performance.read') ? paths.record('reportsFacilityPerformance', w.id) : null);
  return (
    <section className={`card home-work${narrow ? ' is-narrow' : ''}`} aria-labelledby="home-next">
      <div className="home-head"><h2 id="home-next"><CalendarClock size={20} aria-hidden="true" focusable="false" /> {t('homeNext')}</h2><Link className="btn small" to={paths.area('surveillanceOverview')}>{t('homeNextAll')}</Link></div>
      {load.error ? <p className="muted">{load.error}</p> : !load.data ? <p className="muted" role="status">{t('loading')}</p> : rows.length === 0 ? <p className="muted">{t('ovNoDeadlines')}</p> : (
        <ul className="home-list">{rows.map((w) => {
          const to = open(w);
          const body = <><span className="home-list-main"><strong>{w.kind === 'NOTIFICATION' ? `${t('ovNotification')}: ${refText(w.recipientRef)}` : `${t('ovReport')}: ${w.period ? monthName(w.period, lang) : ''}`}</strong><span className="muted">{w.facilityName ?? w.officialCode ?? '—'}</span></span>
            <span className="home-list-end"><span>{when(w.deadline, lang)}</span>{w.overdue && <StatusBadge text={t('homeLate')} tone="danger" />}</span></>;
          return <li key={w.id}>{to ? <Link to={to}>{body}</Link> : <div>{body}</div>}</li>;
        })}</ul>
      )}
    </section>
  );
}

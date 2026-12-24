import { Link } from 'react-router-dom';
import { ChevronRight } from 'lucide-react';
import { api } from '../api';
import { Icon } from '../components/icons';
import { useLoad } from '../components/useLoad';
import { loc } from '../format';
import type { Key } from '../i18n';
import { paths, type AreaDef } from '../routes';
import { useSession } from '../session';
import { TrendGrid, useSeen, type Measure } from './areaFigures';
import { HOME_CARDS, missingWord, readFigure } from './homeCards';
import './home.css';

/** The first sentence of the area description, read out when a link is pointed at. */
const firstSentence = (text: string): string => text.split(/(?<=[.!?])\s/)[0];

/** Twelve months for the whole country, one small chart for each figure. */
export function NationalSnapshot() {
  const { t } = useSession();
  const load = useLoad(() => api<{ measures?: Measure[] }>('GET', '/dashboard/explore'), []);
  if (load.error) return <p className="muted">{load.error}</p>;
  if (!load.data) return <p className="muted" role="status">{t('loading')}</p>;
  return <TrendGrid measures={Array.isArray(load.data.measures) ? load.data.measures : []} limit={6} />;
}

/** An area with its own figures, read from its report once the row comes near the visible part of the page. */
function AreaRow({ a, path }: { a: AreaDef; path: string }) {
  const { t, lang } = useSession();
  const [ref, seen] = useSeen<HTMLAnchorElement>();
  const load = useLoad<unknown>(() => (seen ? api<unknown>('GET', path) : Promise.resolve(null)), [seen, path]);
  const figures = load.data ? HOME_CARDS[a.key]!.figures.map((x) => ({ ...x, n: readFigure(load.data, x.at) })) : [];
  return (
    <Link ref={ref} to={paths.area(a.key)} className="home-row">
      <h3><Icon name={a.icon} /> <span>{t(`nav.${a.key}` as Key)}</span></h3>
      {load.error ? <span className="home-na">{t('mwNA')}</span> : figures.length > 0
        ? <dl className="home-figs">{figures.map((x) => (
          <div key={x.at} className={x.n && x.weight !== 'plain' ? `is-${x.weight}` : undefined}><dt>{t(x.label)}</dt>
            <dd>{x.n === null ? <span className="home-na">{t(missingWord(load.data, x.at))}</span> : `${x.n.toLocaleString(loc(lang))}${x.percent ? ' %' : ''}`}</dd></div>))}</dl>
        : <span className="home-figs is-loading" aria-hidden="true" />}
      <ChevronRight className="home-row-go" size={20} aria-hidden="true" focusable="false" />
    </Link>
  );
}

/** One group of the menu as one panel: areas with figures as rows, areas without any as plain links, so nothing stands half empty. */
export function GroupPanel({ group, items, title }: { group: string; items: AreaDef[]; title?: string }) {
  const { t, can } = useSession();
  const asks = (a: AreaDef) => !!HOME_CARDS[a.key] && !!a.namespace && can(`${a.namespace}.report.read`);
  const rows = items.filter(asks), links = items.filter((a) => !asks(a));
  return (
    <section className="card home-panel" aria-labelledby={`ov-${group}`}>
      <h2 id={`ov-${group}`}>{title ?? t(`group.${group}` as Key)}</h2>
      {rows.map((a) => <AreaRow key={a.key} a={a} path={HOME_CARDS[a.key]!.path} />)}
      {links.length > 0 && <nav className="home-links" aria-label={`${t(`group.${group}` as Key)}: ${t('vizOther')}`}>{links.map((a) => <Link key={a.key} to={paths.area(a.key)} title={firstSentence(t(`desc.${a.key}` as Key))}><Icon name={a.icon} /><span>{t(`nav.${a.key}` as Key)}</span></Link>)}</nav>}
    </section>
  );
}

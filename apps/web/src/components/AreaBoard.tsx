import { useState, type ReactNode } from 'react';
import { ChevronDown, Plus } from 'lucide-react';
import { api } from '../api';
import { loc } from '../format';
import type { Key } from '../i18n';
import { HOME_CARDS, readFigure } from '../pages/homeCards';
import { area, type AreaKey } from '../routes';
import { useSession } from '../session';
import { KpiCard } from './ui';
import { useLoad } from './useLoad';
import '../pages/dashboards.css';

const TONE = { act: 'danger', wait: 'warning', plain: 'info' } as const;

/** The area's own figures at the top of its page: the same ones as on the start page, asked for only with the area's report permission. Shows nothing without it or when the report cannot be read. */
export function AreaStrip({ areaKey }: { areaKey: AreaKey }) {
  const { t, lang, can } = useSession();
  const source = HOME_CARDS[areaKey];
  const ns = area(areaKey).namespace;
  const ask = !!source && !!ns && can(`${ns}.report.read`);
  const load = useLoad<unknown>(() => (ask ? api<unknown>('GET', source.path) : Promise.resolve(null)), [ask, source?.path]);
  if (!ask || load.error || !load.data) return null;
  return (
    <ul className="dash-headline area-strip" aria-label={t('dashHeadline')}>
      {source.figures.map((x) => {
        const n = readFigure(load.data, x.at);
        const weight = x.weight ?? 'plain';
        return <li key={x.at}><KpiCard label={t(x.label as Key)} value={n === null ? '' : `${n.toLocaleString(loc(lang))}${x.percent ? ' %' : ''}`} unavailable={n === null ? t('areas.NO_DATA') : undefined} tone={n === null ? 'neutral' : weight === 'plain' ? 'info' : n > 0 ? TONE[weight] : 'success'} /></li>;
      })}
    </ul>
  );
}

/** A form that is not part of reading the page stays folded behind one button, so figures and lists come first. The form keeps what was typed while it is folded. */
export function Entry({ title, children, open = false }: { title: string; children: ReactNode; open?: boolean }) {
  const [shown, setShown] = useState(open);
  return (
    <section className={`card entry${shown ? ' is-open' : ''}`} aria-label={title}>
      <button type="button" className="entry-toggle" aria-expanded={shown} onClick={() => setShown(!shown)}><Plus size={20} aria-hidden="true" focusable="false" /><span>{title}</span><ChevronDown className="entry-arrow" size={20} aria-hidden="true" focusable="false" /></button>
      <div className="entry-body" hidden={!shown}>{children}</div>
    </section>
  );
}

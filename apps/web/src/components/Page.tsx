import { useEffect, useState, type ReactNode } from 'react';
import { Link } from 'react-router-dom';
import { allowed, area, paths, type AreaKey, type PageKind } from '../routes';
import { useSession } from '../session';
import type { Key } from '../i18n';
import { PageHeader, when } from './ui';
import { ViewScope } from './ViewScope';
import { PrintButton } from '../print/PrintButton';

/** Breadcrumbs, title, and links between an area's workspace and its reports. Titles never contain record content. */
export function Page({ areaKey, kind, title, description, recordLabel, actions, children }: {
  areaKey: AreaKey; kind: PageKind; title: string; description?: string; recordLabel?: string; /** Buttons at the end of the title line. */ actions?: ReactNode; children: ReactNode;
}) {
  const { t, lang, capabilities } = useSession();
  const [opened] = useState(() => new Date().toISOString());
  const a = area(areaKey);
  const areaName = t(`nav.${areaKey}` as Key);
  useEffect(() => { document.title = `${title} · ${t('appName')}`; }, [title, t]);

  const crumbs: { label: string; to?: string }[] = [{ label: t('nav.overview'), to: paths.home() }];
  if (areaKey !== 'overview') crumbs.push({ label: areaName, to: kind === 'workspace' ? undefined : paths.area(areaKey) });
  if (kind === 'record') crumbs.push({ label: recordLabel ?? t('viewDetails') });
  if (kind === 'reports') crumbs.push({ label: t('viewReports') });

  return (
    <>
      {/* One slim line, then the content: title, what the page is for, and the way back. */}
      <div className="page-top">
        <PageHeader title={title} description={description} />
        {areaKey !== 'overview' && (
          <nav aria-label={t('breadcrumb')} className="breadcrumbs">
            <ol>{crumbs.map((c, i) => (
              <li key={i}>{c.to ? <Link to={c.to}>{c.label}</Link> : <span aria-current={i === crumbs.length - 1 ? 'page' : undefined}>{c.label}</span>}</li>
            ))}</ol>
          </nav>
        )}
        {actions}
        <PrintButton areaKey={areaKey} kind={kind} />
      </div>
      <div className="page-sub">
        {a.hasReports && (
          <div className="action-bar" role="group" aria-label={areaName}>
            <Link className={`btn small${kind === 'workspace' ? ' active' : ''}`} to={paths.area(areaKey)} aria-current={kind === 'workspace' ? 'page' : undefined}>{areaName}</Link>
            {allowed(a, 'reports', capabilities) && <Link className={`btn small${kind === 'reports' ? ' active' : ''}`} to={paths.reports(areaKey)} aria-current={kind === 'reports' ? 'page' : undefined}>{t('viewReports')}</Link>}
          </div>
        )}
        <ViewScope areaKey={areaKey} />
      </div>
      {kind === 'reports' && <p className="muted report-basis">{t('reportBasis', { when: when(opened, lang) })}</p>}
      {children}
    </>
  );
}

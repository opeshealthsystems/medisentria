import { useCallback, useEffect, useMemo, useRef, useState, type KeyboardEvent, type ReactNode } from 'react';
import { Link } from 'react-router-dom';
import { Activity, AlertOctagon, ArrowRight, Bell, CheckCircle2, ClipboardList, FileText, FlaskConical, Inbox, MoreHorizontal, Printer, RefreshCw, Siren, Stethoscope, Timer } from 'lucide-react';
import { api, apiAll } from '../api';
import { useLoad } from '../components/useLoad';
import { usePattern } from '../components/pattern/PatternShell';
import { Banner, ErrorLine, NotAvailable, Skeleton, StatusPill, type Tone } from '../components/pattern/kit';
import { dictionaries, type Key } from '../i18n';
import { label, ROLE_LABELS } from '../labels';
import { allowed, area, paths } from '../routes';
import { useSession } from '../session';
import { conditionText, loc } from '../format';

/** Shapes of the existing server replies (see pages/surveillance.tsx). Every call is limited by the server to the facilities this person is granted. */
interface Signal { signalId: string; conditionCode: string; eventTime: string; evidenceRef: string; state: string; classification: string | null; ingestedAt: string; notificationId: string | null; notificationState: string | null }
interface Report { signalsPendingClassification: number; quarantined: number; classified: number; notificationsAcknowledgedOnTime: number; notificationsAwaitingReceipt: number; notificationsOverdue: number; notificationsEscalated: number }
interface LabResult { resultId: string; effective: boolean; episodeId: string | null }
interface Incident { incidentId: string; status: string }

const LIST_CAP = 200;            // the server returns the newest 200
const AUTO_REFRESH_MS = 60_000;
export type Group = 'waiting' | 'review' | 'setAside' | 'escalated' | 'done';
const GROUPS: Group[] = ['waiting', 'review', 'setAside', 'escalated', 'done'];
const OPEN_NOTIFICATION = ['PREPARED', 'SENT', 'ESCALATED'];

/** Which queue group a signal belongs to, from its STORED state values. */
export function groupOf(s: Pick<Signal, 'state' | 'notificationState'>): Group | null {
  if (s.state === 'RETRACTED') return null;
  if (s.notificationState === 'ESCALATED') return 'escalated';
  if (s.state === 'CANDIDATE') return 'waiting';
  if (s.state === 'QUARANTINED') return 'setAside';
  if (s.state === 'CLASSIFIED') return s.notificationState && OPEN_NOTIFICATION.includes(s.notificationState) ? 'review' : 'done';
  return null;
}
/** Pill tone from the stored state values (never from the word on screen). */
export function toneOfSignal(s: Pick<Signal, 'state' | 'notificationState'>, overdue: boolean): Tone {
  if (overdue || s.notificationState === 'ESCALATED') return 'danger';
  if (s.state === 'CANDIDATE' || s.state === 'QUARANTINED') return 'warning';
  if (s.state === 'CLASSIFIED') return s.notificationState && OPEN_NOTIFICATION.includes(s.notificationState) ? 'info' : 'success';
  return 'neutral';
}
const dict = (lang: 'en' | 'fr', key: string, fallback: string): string => ((dictionaries[lang] as Record<string, string>)[key] ?? fallback);
const chipKey = (g: Group) => `mwChip${g[0].toUpperCase()}${g.slice(1)}` as Key;

function Figure({ value, loading, error, na }: { value: number | undefined; loading: boolean; error: boolean; na: string }) {
  if (error) return <NotAvailable>{na}</NotAvailable>;
  if (loading || value === undefined) return <Skeleton w={64} h={32} />;
  return <>{value}</>;
}

export function MyWork() {
  const { t, lang, displayName, roles, can, capabilities } = useSession();
  const { notifications } = usePattern();
  const canOverview = can('surveillance.overview.read');
  const canCases = can('surveillance.cases.read');
  const canNotif = can('surveillance.notifications.read');
  const canLab = can('surveillance.laboratory.read');
  const canOutbreaks = can('surveillance.outbreaks.read');

  const report = useLoad<Report | null>(() => (canOverview ? api<Report>('GET', '/surveillance/report') : Promise.resolve(null)), [canOverview]);
  const signals = useLoad<Signal[] | null>(() => (canCases ? api<Signal[]>('GET', '/surveillance/signals') : Promise.resolve(null)), [canCases]);
  const lab = useLoad<LabResult[] | null>(() => (canLab ? apiAll<LabResult>('/surveillance/laboratory/results') : Promise.resolve(null)), [canLab]);
  const outbreaks = useLoad<Incident[] | null>(() => (canOutbreaks ? apiAll<Incident>('/surveillance/outbreaks/incidents') : Promise.resolve(null)), [canOutbreaks]);

  const [group, setGroup] = useState<Group>('waiting');
  const [menu, setMenu] = useState<string | null>(null);
  const [updated, setUpdated] = useState<Date | null>(null);
  const [busy, setBusy] = useState(false);
  const chipRefs = useRef<(HTMLButtonElement | null)[]>([]);

  // Without the report's overdue figure, the alert is counted from the list itself, so every page is read, not only the one the shell holds.
  const countFromList = canNotif && notifications.more && (!canOverview || !!report.error);
  const whole = useLoad<NonNullable<typeof notifications.data> | null>(() => (countFromList ? apiAll('/surveillance/notifications') : Promise.resolve(null)), [countFromList, notifications.data]);
  const notes = whole.data ?? notifications.data;
  const partialNotes = notifications.more && !whole.data;

  useEffect(() => { document.title = `${t('nav.myWork')} · ${t('appName')}`; }, [t]);

  // Refresh re-runs every load; a response that arrives after a newer request is ignored by useLoad, so nothing stale is shown.
  const refreshAll = useCallback(() => { setBusy(true); report.reload(); signals.reload(); lab.reload(); outbreaks.reload(); notifications.reload(); }, [report, signals, lab, outbreaks, notifications]);
  const refreshRef = useRef(refreshAll); refreshRef.current = refreshAll;
  useEffect(() => {
    const id = window.setInterval(() => { if (!document.hidden) refreshRef.current(); }, AUTO_REFRESH_MS);
    return () => window.clearInterval(id);
  }, []);
  // "Updated" is when fresh data last arrived from the server, never the page-load time.
  useEffect(() => { if (report.data || signals.data || notifications.data) { setUpdated(new Date()); setBusy(false); } }, [report.data, signals.data, notifications.data]);
  useEffect(() => { if (report.error || signals.error) setBusy(false); }, [report.error, signals.error]);

  const overdueBySignal = useMemo(() => new Map((notes ?? []).filter((n) => n.overdue).map((n) => [n.signalId, n])), [notes]);
  const notificationOf = useMemo(() => new Map((notes ?? []).map((n) => [n.signalId, n])), [notes]);
  const sorted = useMemo(() => [...(signals.data ?? [])].sort((a, b) => Date.parse(b.ingestedAt) - Date.parse(a.ingestedAt)), [signals.data]);
  const counts = useMemo(() => { const c: Record<Group, number> = { waiting: 0, review: 0, setAside: 0, escalated: 0, done: 0 }; for (const s of sorted) { const g = groupOf(s); if (g) c[g]++; } return c; }, [sorted]);
  const rows = sorted.filter((s) => groupOf(s) === group);
  const nextWaiting = sorted.filter((s) => groupOf(s) === 'waiting').sort((a, b) => Date.parse(a.eventTime) - Date.parse(b.eventTime))[0];

  const r = report.data;
  const overdue = r?.notificationsOverdue ?? (notes ?? []).filter((n) => n.overdue).length;
  const labUnlinked = lab.data ? lab.data.filter((x) => x.effective && !x.episodeId).length : undefined;
  const openOutbreaks = outbreaks.data ? outbreaks.data.filter((i) => i.status !== 'CLOSED' && i.status !== 'RULED_OUT').length : undefined;
  const partial = [canOverview && report.error, canCases && signals.error, canNotif && notifications.error, canLab && lab.error, canOutbreaks && outbreaks.error].some(Boolean);
  const NA = t('mwNA');
  const time = updated ? updated.toLocaleTimeString(loc(lang), { hour: '2-digit', minute: '2-digit' }) : null;
  const roleText = roles.length ? roles.map((x) => label(ROLE_LABELS, x, lang)).join(', ') : t('noRoles');
  const dateText = new Date().toLocaleDateString(loc(lang), { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' });
  const canReports = allowed(area('surveillanceCases'), 'reports', capabilities);
  const ok = (key: 'surveillanceCases' | 'surveillanceNotifications' | 'surveillanceOutbreaks' | 'surveillanceLaboratory') => allowed(area(key), 'workspace', capabilities);
  const toNotif = ok('surveillanceNotifications') ? paths.area('surveillanceNotifications') : undefined;
  const toCases = ok('surveillanceCases') ? paths.area('surveillanceCases') : undefined;
  const ic = (n: ReactNode) => n;
  const si = { size: 20, 'aria-hidden': true, focusable: false } as const;

  const kpis: { key: string; icon: ReactNode; tone: Tone; label: string; value: ReactNode; to?: string }[] = [];
  const fig = (v: number | undefined, l: { loading: boolean; error: string | null }) => <Figure value={v} loading={l.loading} error={!!l.error} na={NA} />;
  if (canOverview) {
    kpis.push({ key: 'waiting', icon: ic(<Inbox {...si} />), tone: 'warning', label: t('mwKpiWaiting'), value: fig(r?.signalsPendingClassification, report), to: toCases });
    kpis.push({ key: 'overdue', icon: ic(<AlertOctagon {...si} />), tone: 'danger', label: t('mwKpiOverdue'), value: fig(r?.notificationsOverdue, report), to: toNotif });
    kpis.push({ key: 'awaiting', icon: ic(<Bell {...si} />), tone: 'info', label: t('mwKpiAwaiting'), value: fig(r?.notificationsAwaitingReceipt, report), to: toNotif });
    kpis.push({ key: 'ontime', icon: ic(<CheckCircle2 {...si} />), tone: 'success', label: t('mwKpiOnTime'), value: fig(r?.notificationsAcknowledgedOnTime, report), to: toNotif });
    kpis.push({ key: 'aside', icon: ic(<Timer {...si} />), tone: 'warning', label: t('mwKpiSetAside'), value: fig(r?.quarantined, report), to: toCases });
  }
  if (canOutbreaks) kpis.push({ key: 'outbreaks', icon: ic(<Siren {...si} />), tone: 'info', label: t('mwKpiOutbreaks'), value: fig(openOutbreaks, outbreaks), to: ok('surveillanceOutbreaks') ? paths.area('surveillanceOutbreaks') : undefined });
  if (canLab) kpis.push({ key: 'lab', icon: ic(<FlaskConical {...si} />), tone: 'neutral', label: t('mwKpiLab'), value: fig(labUnlinked, lab), to: ok('surveillanceLaboratory') ? paths.area('surveillanceLaboratory') : undefined });

  const attention: { key: string; tone: Tone; label: string; n: number; to?: string }[] = [];
  if (r) {
    if (r.notificationsOverdue > 0) attention.push({ key: 'o', tone: 'danger', label: t('mwAttOverdue'), n: r.notificationsOverdue, to: toNotif });
    if (r.notificationsEscalated > 0) attention.push({ key: 'e', tone: 'danger', label: t('mwAttEscalated'), n: r.notificationsEscalated, to: toNotif });
    if (r.quarantined > 0) attention.push({ key: 'q', tone: 'warning', label: t('mwAttSetAside'), n: r.quarantined, to: toCases });
  }
  if (labUnlinked && labUnlinked > 0) attention.push({ key: 'l', tone: 'warning', label: t('mwAttLab'), n: labUnlinked, to: ok('surveillanceLaboratory') ? paths.area('surveillanceLaboratory') : undefined });

  const onChipKey = (e: KeyboardEvent, i: number) => {
    const d = e.key === 'ArrowRight' ? 1 : e.key === 'ArrowLeft' ? -1 : 0; if (!d) return;
    e.preventDefault(); const n = (i + d + GROUPS.length) % GROUPS.length; setGroup(GROUPS[n]); chipRefs.current[n]?.focus();
  };
  const pillText = (s: Signal, isOverdue: boolean) => {
    if (isOverdue) return t('mwNt.OVERDUE');
    if (s.notificationState === 'ESCALATED') return t('mwNt.ESCALATED');
    if (s.state === 'CLASSIFIED' && s.notificationState) return dict(lang, `mwNt.${s.notificationState}`, s.notificationState);
    return dict(lang, `mwSt.${s.state}`, s.state);
  };
  const action = (s: Signal) => (s.state === 'CANDIDATE' ? t('mwActClassify') : s.state === 'QUARANTINED' ? t('mwActReview') : t('mwActOpen'));

  return (
    <div className="mw">
      <header className="mw-head">
        <div><h1 id="page-title" tabIndex={-1} className="mc-h1">{t('nav.myWork')}</h1><p className="mc-muted mw-lead">{t('desc.myWork')}</p></div>
        <div className="mw-tools">
          <span className="mc-small mc-muted" role="status">{busy ? t('mwRefreshing') : time ? `${t('mwUpdated', { time })} · ${t('mwAuto')}` : ''}</span>
          <button type="button" className="mc-btn" onClick={refreshAll} disabled={busy}><RefreshCw size={16} aria-hidden="true" focusable="false" />{t('mwRefresh')}</button>
          <button type="button" className="mc-btn" onClick={() => window.print()}><Printer size={16} aria-hidden="true" focusable="false" />{t('mwPrint')}</button>
        </div>
      </header>

      {partial && <Banner tone="warning">{t('mwPartial')}</Banner>}

      <section className="mw-hero" aria-label={t('mwWelcome')}>
        <div className="mw-welcome">
          <p className="mc-small">{t('mwWelcome')}</p>
          <p className="mw-name">{displayName}</p>
          <p className="mc-small mc-muted">{roleText} · {dateText}</p>
          <p className="mc-small mc-muted">{t('mwScopeLine')}</p>
        </div>
        {canCases && (nextWaiting
          ? <Link className="mc-btn mc-btn--navy mw-big" to={paths.record('surveillanceCases', nextWaiting.signalId)}><Stethoscope size={20} aria-hidden="true" focusable="false" />{t('mwActionReview')}</Link>
          : <span className="mc-btn mc-btn--navy mw-big" aria-disabled="true">{signals.loading ? t('mwLoading') : t('mwActionNoSignal')}</span>)}
        {toCases && <Link className="mc-btn mw-big" to={toCases}><ClipboardList size={20} aria-hidden="true" focusable="false" />{t('mwActionRegister')}</Link>}
        {canReports && <Link className="mc-btn mw-big" to={paths.reports('surveillanceCases')}><FileText size={20} aria-hidden="true" focusable="false" />{t('mwActionReport')}</Link>}
      </section>

      {overdue > 0 && toNotif && (
        <div className="mc-alert mw-gap" role="alert">
          <AlertOctagon size={24} aria-hidden="true" focusable="false" />
          <div className="mc-alert-text"><strong>{overdue === 1 && (r || !partialNotes) ? t('mwAlertOne') : t('mwAlertMany', { n: !r && partialNotes ? `${overdue}+` : overdue })}</strong> <span>{t('mwAlertBody')}</span></div>
          <Link className="mc-btn mc-btn--danger" to={toNotif}>{t('mwAlertOpen')}<ArrowRight size={16} aria-hidden="true" focusable="false" /></Link>
        </div>
      )}

      {kpis.length > 0 && (
        <section className="mw-gap" aria-label={t('mwBasis')}>
          <ul className="mw-kpis">{kpis.map((k) => {
            const body = (
              <>
                <span className={`mw-dot mw-dot--${k.tone}`} aria-hidden="true">{k.icon}</span>
                {k.to && <ArrowRight className="mw-kpi-go" size={16} aria-hidden="true" focusable="false" />}
                <span className="mw-kpi-body"><span className="mc-small mc-muted">{k.label}</span><span className="mw-num">{k.value}</span></span>
              </>
            );
            return <li key={k.key}>{k.to ? <Link className="mc-card mw-kpi mw-kpi--link" to={k.to}>{body}</Link> : <div className="mc-card mw-kpi">{body}</div>}</li>;
          })}</ul>
          <p className="mc-small mc-muted mw-basis">{t('mwBasis')}{time ? ` · ${t('mwUpdated', { time })}` : ''}</p>
        </section>
      )}

      <div className="mw-cols mw-gap">
        <section className="mc-card mw-queue" aria-labelledby="mw-queue-h">
          <div className="mc-card-head"><h2 id="mw-queue-h" className="mc-h2">{t('mwQueue')}</h2>{toCases && <Link className="mc-btn" to={toCases}>{t('mwViewAll')}</Link>}</div>
          {!canCases ? <p className="mc-muted">{t('mwForbidden')}</p> : (
            <>
              <p className="mc-small mc-muted">{t('mwQueueHelp')}</p>
              <div className="mw-chips" role="tablist" aria-label={t('mwChips')}>
                {GROUPS.map((g, i) => (
                  <button key={g} ref={(el) => { chipRefs.current[i] = el; }} type="button" role="tab" id={`mw-tab-${g}`} aria-selected={group === g} aria-controls="mw-panel" tabIndex={group === g ? 0 : -1}
                    className="mw-chip" onClick={() => setGroup(g)} onKeyDown={(e) => onChipKey(e, i)}>
                    {t(chipKey(g))} <span className="mw-chip-n">{signals.data ? counts[g] : NA}</span>
                  </button>
                ))}
              </div>
              <div id="mw-panel" role="tabpanel" aria-labelledby={`mw-tab-${group}`}>
                {signals.error ? <ErrorLine text={t('mwError')} retryLabel={t('retry')} onRetry={signals.reload} />
                  : signals.loading ? <div className="mw-skel-rows" aria-busy="true"><span className="sr-only" role="status">{t('mwLoading')}</span>{[0, 1, 2, 3].map((i) => <Skeleton key={i} h={56} />)}</div>
                  : rows.length === 0 ? (
                    <div className="mc-empty"><Inbox size={32} aria-hidden="true" focusable="false" /><p><strong>{t('mwEmptyQueue')}</strong></p><p className="mc-small">{t('mwEmptyQueueNext')}</p>
                      {toCases && <Link className="mc-btn mc-btn--navy" to={toCases}>{t('mwActionRegister')}</Link>}</div>
                  ) : (
                    <table className="mw-table">
                      <caption className="sr-only">{t('mwCaption')}</caption>
                      <thead><tr><th scope="col">{t('mwColCondition')}</th><th scope="col">{t('mwColReported')}</th><th scope="col">{t('mwColSource')}</th><th scope="col">{t('mwColStatus')}</th><th scope="col">{t('mwColAction')}</th></tr></thead>
                      <tbody>{rows.slice(0, 25).map((s) => {
                        const od = overdueBySignal.has(s.signalId); const nt = notificationOf.get(s.signalId);
                        return (
                          <tr key={s.signalId} className={od || s.notificationState === 'ESCALATED' ? 'is-urgent' : undefined}>
                            <td data-label={t('mwColCondition')}><strong>{conditionText(s.conditionCode, lang)}</strong></td>
                            <td data-label={t('mwColReported')}>{new Date(s.eventTime).toLocaleString(loc(lang), { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' })}</td>
                            <td data-label={t('mwColSource')} className="mw-mono">{s.evidenceRef}</td>
                            <td data-label={t('mwColStatus')}><StatusPill tone={toneOfSignal(s, od)}>{pillText(s, od)}</StatusPill></td>
                            <td data-label={t('mwColAction')}><div className="mw-act">
                              <Link className="mc-btn mc-btn--navy" to={paths.record('surveillanceCases', s.signalId)}>{action(s)}</Link>
                              <span className="mc-rel">
                                <button type="button" className="mc-btn mw-more" aria-haspopup="true" aria-expanded={menu === s.signalId} onClick={() => setMenu(menu === s.signalId ? null : s.signalId)} onKeyDown={(e) => { if (e.key === 'Escape') setMenu(null); }}>
                                  <MoreHorizontal size={20} aria-hidden="true" focusable="false" /><span className="mw-more-text">{t('mwMore')}</span>
                                </button>
                                {menu === s.signalId && (
                                  <div className="mc-pop mc-pop--right" role="menu">
                                    <ul>
                                      <li><Link role="menuitem" to={paths.record('surveillanceCases', s.signalId)}><Activity size={20} aria-hidden="true" focusable="false" />{t('mwOpenRecord')}</Link></li>
                                      {nt && toNotif && <li><Link role="menuitem" to={paths.record('surveillanceNotifications', nt.notificationId)}><Bell size={20} aria-hidden="true" focusable="false" />{t('mwOpenNotification')}</Link></li>}
                                    </ul>
                                  </div>
                                )}
                              </span>
                            </div></td>
                          </tr>
                        );
                      })}</tbody>
                    </table>
                  )}
                {signals.data && signals.data.length >= LIST_CAP && <p className="mc-small mc-muted">{t('mwCutOff', { n: LIST_CAP })}</p>}
              </div>
            </>
          )}
        </section>

        <div className="mw-side-col">
          <section className="mc-card" aria-labelledby="mw-att-h">
            <div className="mc-card-head"><h2 id="mw-att-h" className="mc-h2">{t('mwAttention')}</h2></div>
            {!canOverview ? <p className="mc-muted">{t('mwForbidden')}</p> : report.error ? <ErrorLine text={t('mwError')} retryLabel={t('retry')} onRetry={report.reload} />
              : report.loading ? <Skeleton h={56} />
              : attention.length === 0 ? <p className="mw-ok"><CheckCircle2 size={20} aria-hidden="true" focusable="false" />{t('mwAttNone')}</p> : (
                <ul className="mw-att">{attention.map((a) => (
                  <li key={a.key}><div><strong>{a.label}</strong><StatusPill tone={a.tone}>{a.n}</StatusPill></div>{a.to && <Link className="mc-btn" to={a.to}>{t('mwOpen')}</Link>}</li>
                ))}</ul>
              )}
          </section>
          <section className="mc-card" aria-labelledby="mw-rep-h">
            <div className="mc-card-head"><h2 id="mw-rep-h" className="mc-h2">{t('mwReporting')}</h2></div>
            <p><NotAvailable>{t('mwReportingNA')}</NotAvailable></p>
          </section>
          <section className="mc-card" aria-labelledby="mw-rec-h">
            <div className="mc-card-head"><h2 id="mw-rec-h" className="mc-h2">{t('mwRecent')}</h2></div>
            {!canCases ? <p className="mc-muted">{t('mwForbidden')}</p> : signals.error ? <p><NotAvailable>{NA}</NotAvailable></p> : signals.loading ? <Skeleton h={80} /> : sorted.length === 0 ? <p className="mc-muted">{t('mwRecentNone')}</p> : (
              <ol className="mw-timeline">{sorted.slice(0, 5).map((s) => (
                <li key={s.signalId}><span className="mw-tl-dot" aria-hidden="true" /><div><span>{t('mwRecentItem', { code: conditionText(s.conditionCode, lang) })}</span><span className="mc-small mc-muted">{new Date(s.ingestedAt).toLocaleString(loc(lang), { dateStyle: 'medium', timeStyle: 'short' })}</span></div></li>
              ))}</ol>
            )}
          </section>
        </div>
      </div>

      {/* Printed "Daily summary": plain figures only, marked as synthetic. Hidden on screen. */}
      <section className="mc-print-only" aria-hidden="true">
        <h2>{t('mwPrintTitle')}</h2>
        <p>{dateText} · {t('mwScopeLine')}{time ? ` · ${t('mwUpdated', { time })}` : ''}</p>
        <table><tbody>
          {kpis.map((k) => <tr key={k.key}><th scope="row">{k.label}</th><td>{k.value}</td></tr>)}
          {GROUPS.map((g) => <tr key={g}><th scope="row">{t(chipKey(g))}</th><td>{signals.data ? counts[g] : NA}</td></tr>)}
        </tbody></table>
        <p className="mc-print-mark">{t('mwPrintWatermark')}</p>
      </section>
    </div>
  );
}

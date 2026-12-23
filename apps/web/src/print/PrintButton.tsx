import { lazy, Suspense, useState } from 'react';
import { useParams } from 'react-router-dom';
import { Printer } from 'lucide-react';
import { area, type AreaKey, type PageKind } from '../routes';
import { useSession } from '../session';
import { offered } from './catalogue';
import { p } from './words';

const PrintDialog = lazy(() => import('./PrintDialog').then((m) => ({ default: m.PrintDialog })));

/** One button in the title line of a page. It is there only when the person may read something that can be printed from it. */
export function PrintButton({ areaKey, kind = 'workspace', className = 'btn' }: { areaKey: AreaKey; kind?: PageKind; className?: string }) {
  const { lang, capabilities } = useSession(), { recordId } = useParams();
  const [open, setOpen] = useState(false);
  const entries = offered(areaKey, kind, area(areaKey).namespace, capabilities);
  if (!entries.length) return null;
  return (
    <>
      <button type="button" className={`${className} prn-open`} aria-haspopup="dialog" onClick={() => setOpen(true)}><Printer size={16} aria-hidden="true" focusable="false" />{p(lang, 'open')}</button>
      {open && <Suspense fallback={<span className="sr-only" role="status">{p(lang, 'loading')}</span>}><PrintDialog entries={entries} areaKey={areaKey} pageKind={kind} recordId={recordId} onClose={() => setOpen(false)} /></Suspense>}
    </>
  );
}

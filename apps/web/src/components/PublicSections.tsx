import { ArrowRight } from 'lucide-react';
import type { Bi } from '../content/bi';
import { CONTACT, ENQUIRY_URL } from '../content/contact';
import { FAQ, type FaqPath } from '../content/faq';
import { useSession } from '../session';
import { SignInLink } from './SignInLink';
import '../pages/marketing.css';

/** Picks the reader's language from a two-language text. */
export function useBi(): (text: Bi) => string {
  const { lang } = useSession();
  return (text) => text[lang];
}

const FAQ_TITLE: Bi = { en: 'Frequently asked questions', fr: 'Questions fréquentes' };
const pad = (n: number): string => String(n).padStart(2, '0');

/** Numbered items in a row on wide screens: used where the order matters. */
export function NumberedSteps({ items, columns = 4 }: { items: { name: Bi; body: Bi }[]; columns?: 3 | 4 }) {
  const x = useBi();
  return (
    <ol className="mk-steps" data-columns={columns}>
      {items.map((s, i) => <li key={s.name.en}><span className="mk-num p-num" aria-hidden="true">{pad(i + 1)}</span><h3 className="p-h3">{x(s.name)}</h3><p>{x(s.body)}</p></li>)}
    </ol>
  );
}

/** Name on the left, explanation on the right, separated by hairlines. */
export function RuledList({ items }: { items: { name: Bi; body: Bi }[] }) {
  const x = useBi();
  return <ul className="mk-ruled">{items.map((s) => <li key={s.name.en}><h3 className="p-h3">{x(s.name)}</h3><p>{x(s.body)}</p></li>)}</ul>;
}

/** Questions as headings with the answers always visible, so they can be read, searched and quoted without opening anything. */
export function FaqSection({ path, surface = 'paper' }: { path: FaqPath; surface?: 'paper' | 'bone' }) {
  const x = useBi();
  return (
    <section className={`p-surface-${surface} p-section`} id="faq" aria-labelledby="faq-title">
      <div className="p-container p-grid-12">
        <h2 id="faq-title" className="p-h2 p-col-4-lg">{x(FAQ_TITLE)}</h2>
        <div className="mk-faq p-col-8-lg">
          {FAQ[path].map(({ q, a }) => <div key={q.en}><h3 className="p-h3">{x(q)}</h3><p>{x(a)}</p></div>)}
        </div>
      </div>
    </section>
  );
}

/** Closing band: how to start, what to prepare, and the demonstration. */
export function ContactBand() {
  const x = useBi();
  return (
    <section className="p-surface-ink p-section" id="contact" aria-labelledby="contact-title">
      <div className="p-container p-grid-12">
        <div className="mk-stack p-col-7-lg">
          <h2 id="contact-title" className="p-h2">{x(CONTACT.title)}</h2>
          <p className="p-lead p-muted">{x(CONTACT.body)}</p>
          <div className="mk-actions">
            <a className="p-btn p-btn--primary p-on-ink" href={x(ENQUIRY_URL)}>{x(CONTACT.button)}<ArrowRight size={18} aria-hidden="true" focusable="false" /></a>
            <SignInLink className="p-btn p-btn--ghost p-on-ink">{x(CONTACT.demo)}</SignInLink>
          </div>
          <p className="p-small p-muted">{x(CONTACT.note)}</p>
        </div>
        <div className="mk-ready p-col-5-lg">
          <h3 className="p-h3">{x(CONTACT.readyTitle)}</h3>
          <ul>{CONTACT.ready.map((r) => <li key={r.en}>{x(r)}</li>)}</ul>
        </div>
      </div>
    </section>
  );
}

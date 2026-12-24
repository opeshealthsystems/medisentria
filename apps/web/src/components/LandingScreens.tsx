import { useLanding, type LandingKey } from '../landingText';
import { useSession } from '../session';

const FILES = import.meta.glob<string>('../assets/landing/screen-*.webp', { eager: true, query: '?url', import: 'default' });
const file = (name: string): string => FILES[`../assets/landing/screen-${name}.webp`];

/** Pictures taken from the public demonstration, in the reader's language and for the reader's screen: a whole page at 1600 x 1000, for phones a square part of it at 780 x 780. */
const SCREENS = ['1', '2', '3', '4', '5'] as const;

export function LandingScreens() {
  const l = useLanding();
  const { lang } = useSession();
  const text = (n: string, part: 't' | 'd' | 'a') => l(`scr.${part}${n}` as LandingKey);
  return (
    <section className="hm-sec hm-sec-alt p-section p-surface-bone" id="screens" aria-labelledby="scr-title">
      <div className="p-container">
        <div className="hm-head"><p className="p-kicker">{l('scr.eyebrow')}</p><h2 id="scr-title" className="p-h2">{l('scr.title')}</h2><p className="p-lead p-muted">{l('scr.lead')}</p></div>
        <div className="hm-screens">
          {SCREENS.map((n, i) => (
            <figure key={n} className="hm-screen" data-wide={i === 0}>
              <div className="hm-screen-frame">
                <div className="hm-screen-head"><b>{l('scr.plate', { n })}</b><span>{l('scr.invented')}</span></div>
                <picture>
                  <source media="(max-width: 767px)" srcSet={file(`${n}-${lang}-phone`)} width={780} height={780} />
                  <img src={file(`${n}-${lang}`)} width={1600} height={1000} alt={text(n, 'a')} loading="lazy" decoding="async" />
                </picture>
              </div>
              <figcaption><h3 className="p-h3">{text(n, 't')}</h3><p>{text(n, 'd')}</p></figcaption>
            </figure>
          ))}
        </div>
      </div>
    </section>
  );
}

import type { Doc } from './model';
import { cellText, numText, rowsShown, when } from './layout';
import { p } from './words';

/** The document as plain headings, lists and tables, in the order it is printed: for a screen reader, and for anyone who prefers text to the picture of a page. */
export function Reading({ doc }: { doc: Doc }) {
  const l = doc.lang;
  return (
    <div lang={l} className="prn-reading">
      <h3>{doc.title}</h3>
      {doc.subtitle && <p>{doc.subtitle}</p>}
      <p>{[doc.period && `${p(l, 'period')}: ${doc.period.label}`, doc.place && `${p(l, 'place')}: ${doc.place}`, `${p(l, 'preparedBy')}: ${doc.preparedBy}`, `${p(l, 'preparedAt')}: ${when(doc.preparedAt, l)}`].filter(Boolean).join('. ')}</p>
      {doc.blocks.map((b, i) => (
        <section key={i}>
          {'title' in b && b.title && <h4>{b.title}</h4>}
          {b.type === 'text' && <p>{b.text}</p>}
          {b.type === 'figures' && <ul>{b.items.map((f, j) => <li key={j}>{f.label}: {numText(f.value, l)}{f.tone && f.tone !== 'plain' && f.value.n !== null ? ` (${p(l, f.tone)})` : ''}</li>)}</ul>}
          {(b.type === 'months' || b.type === 'bars') && <ul>{(b.type === 'months' ? b.points : b.items).map((q, j) => <li key={j}>{q.label.replace('|', ' ')}: {numText(q.value, l)}</li>)}</ul>}
          {b.type === 'facts' && <ul>{b.items.map(([k, v], j) => <li key={j}>{k}: {cellText(v, l) || p(l, 'notStated')}</li>)}</ul>}
          {b.type === 'table' && (b.rows.length ? <><p>{rowsShown(b.rows.length, b.total, b.more, l)}</p><table><thead><tr>{b.columns.map((c, j) => <th key={j} scope="col">{c.label}</th>)}</tr></thead><tbody>{b.rows.map((r, j) => <tr key={j}>{r.map((c, n) => <td key={n}>{cellText(c, l)}</td>)}</tr>)}</tbody></table></> : <p>{b.blank ? b.columns.map((c) => c.label).join(', ') : b.empty ?? p(l, 'none')}</p>)}
          {b.type === 'form' && <ul>{b.fields.map((f, j) => <li key={j}>{f.label}{f.choices ? `: ${f.choices.join(', ')}` : ''}</li>)}</ul>}
          {b.type === 'sign' && <ul>{b.people.map((s) => <li key={s}>{s}</li>)}</ul>}
        </section>
      ))}
    </div>
  );
}

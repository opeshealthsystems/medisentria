// Turns the HTML that React writes (always well formed) into plain Markdown, for llms-full.txt.
const VOID = new Set(['area', 'br', 'col', 'hr', 'img', 'input', 'link', 'meta', 'source', 'wbr']);
const SKIP = new Set(['svg', 'nav', 'button', 'label', 'select', 'figure', 'script', 'style', 'aside']);
const BLOCK: Record<string, string> = { h1: '### ', h2: '### ', h3: '#### ', h4: '#### ', li: '- ', p: '', dt: '- ', dd: '', summary: '#### ', tr: '- ', section: '', div: '', article: '', ul: '', ol: '', dl: '', details: '', header: '', table: '' };
const decode = (s: string): string => s.replace(/&lt;/g, '<').replace(/&gt;/g, '>').replace(/&quot;/g, '"').replace(/&#x27;/g, "'").replace(/&amp;/g, '&');

/** The text of <main>, without navigation, form controls, figures and anything hidden from or meant only for screen readers. */
export function mainText(html: string): string {
  const main = /<main\b[^>]*>([\s\S]*)<\/main>/.exec(html)?.[1] ?? '';
  const lines: string[] = [];
  let line = '', prefix = '', depth = 0, skipFrom = -1;
  const flush = () => { const t = line.replace(/\s+/g, ' ').trim(); if (t) { lines.push(prefix + t); prefix = ''; } line = ''; };
  for (const [, close, name, attrs = '', text] of main.matchAll(/<(\/?)([a-z][a-z0-9]*)((?:\s[^>]*)?)>|([^<]+)/gi)) {
    if (text !== undefined) { if (skipFrom < 0) line += decode(text); continue; }
    if (close) {
      depth -= 1;
      if (skipFrom >= 0) { if (depth === skipFrom) skipFrom = -1; continue; }
      if (name === 'dt') line += ': '; else if (name in BLOCK) { flush(); prefix = ''; } else if (name === 'td' || name === 'th' || name === 'strong' || name === 'span') line += ' ';
      continue;
    }
    if (skipFrom < 0 && name in BLOCK && name !== 'dd') { flush(); prefix = BLOCK[name] || prefix; }
    if (VOID.has(name) || attrs.endsWith('/')) { line += ' '; continue; }
    if (skipFrom < 0 && (SKIP.has(name) || /aria-hidden="true"|class="[^"]*(?:sr-only|p-btn|p-link|hm-plates)|role="(?:status|search)"/.test(attrs))) skipFrom = depth;
    depth += 1;
  }
  flush();
  // Items of one list stay together; everything else is a paragraph of its own.
  return lines.reduce((out, l, i) => out + (i === 0 ? '' : l.startsWith('- ') && lines[i - 1].startsWith('- ') ? '\n' : '\n\n') + l, '');
}

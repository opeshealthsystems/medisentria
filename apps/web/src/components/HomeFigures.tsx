// Small line figures for the "What the platform does" section (Fig. 01 to 04). Decorative, no words inside, flat linework.

const hex = (cx: number, cy: number, r: number): string => Array.from({ length: 6 }, (_, i) => {
  const a = (Math.PI / 180) * (60 * i - 30);
  return `${(cx + r * Math.cos(a)).toFixed(1)},${(cy + r * Math.sin(a)).toFixed(1)}`;
}).join(' ');

const Frame = ({ children }: { children: React.ReactNode }) => (
  <svg viewBox="0 0 320 150" role="presentation" aria-hidden="true" focusable="false">{children}</svg>
);

export function FigEarly() {
  const pts = [[20, 108], [60, 100], [100, 106], [140, 92], [180, 96], [220, 80], [250, 64], [288, 26]];
  return (
    <Frame>
      <line x1="20" x2="300" y1="130" y2="130" className="f-stroke" />
      <line x1="20" x2="300" y1="56" y2="56" className="f-dash" />
      <polyline points={pts.map((p) => p.join(',')).join(' ')} className="f-stroke f-bold" />
      <circle cx="288" cy="26" r="6" className="f-amber" />
    </Frame>
  );
}

export function FigPicture() {
  const w = Math.sqrt(3) * 24;
  const cells: [number, number][] = [[0, 0], [w, 0], [-w, 0], [w / 2, 36], [-w / 2, 36], [w / 2, -36], [-w / 2, -36]];
  return (
    <Frame>
      {cells.map(([dx, dy], i) => <polygon key={i} points={hex(160 + dx, 75 + dy, 24)} className={i === 0 ? 'f-amber' : 'f-stroke'} />)}
      <circle cx={160} cy={75} r="4" className="f-solid" />
      <circle cx={160 + w} cy={75} r="3" className="f-solid" /><circle cx={160 - w / 2} cy={111} r="3" className="f-solid" />
    </Frame>
  );
}

export function FigProgrammes() {
  const rows: [number, number][] = [[26, 230], [58, 170], [90, 110], [122, 54]];
  return (
    <Frame>
      {rows.map(([y, fill]) => (
        <g key={y}>
          <rect x="30" y={y - 8} width="260" height="16" className="f-stroke" />
          <rect x="30" y={y - 8} width={fill} height="16" className="f-solid" />
        </g>
      ))}
    </Frame>
  );
}

export function FigRecords() {
  const xs = [40, 120, 200, 280];
  return (
    <Frame>
      <line x1="40" x2="280" y1="75" y2="75" className="f-stroke f-bold" />
      {xs.map((x, i) => <circle key={x} cx={x} cy="75" r={i === 2 ? 16 : 12} className={i === 2 ? 'f-amber' : 'f-paper'} />)}
      {xs.map((x) => <line key={`t${x}`} x1={x} x2={x} y1="108" y2="122" className="f-stroke" />)}
    </Frame>
  );
}

/** A phone holding saved reports, a broken line (no connection), and the platform it reaches when the person sends. */
export function FigPhone() {
  return (
    <svg viewBox="0 0 400 230" role="presentation" aria-hidden="true" focusable="false">
      <rect x="52" y="14" width="112" height="202" rx="12" className="f-stroke f-bold" />
      <line x1="94" x2="122" y1="26" y2="26" className="f-stroke" />
      {[44, 92, 140].map((y, i) => (
        <g key={y}>
          <rect x="64" y={y} width="88" height="38" className={i === 0 ? 'f-amber' : 'f-paper'} />
          <line x1="74" x2="126" y1={y + 14} y2={y + 14} className="f-stroke" /><line x1="74" x2="108" y1={y + 25} y2={y + 25} className="f-stroke" />
        </g>
      ))}
      <circle cx="108" cy="198" r="6" className="f-stroke" />
      <line x1="164" x2="262" y1="63" y2="63" className="f-dash" />
      <path d="M213 63 V115 H262" className="f-dash" />
      <polygon points={hex(304, 100, 44)} className="f-stroke f-bold" />
      <polygon points={hex(304, 100, 24)} className="f-paper" />
      <circle cx="304" cy="100" r="6" className="f-solid" />
      <circle cx="164" cy="63" r="5" className="f-amber" />
    </svg>
  );
}

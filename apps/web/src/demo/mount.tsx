import { createRoot } from 'react-dom/client';
import { DemoBanner } from './Banner';

export function mountDemoBanner(): void {
  const host = document.createElement('div');
  host.id = 'demo-banner-root';
  document.body.appendChild(host);
  createRoot(host).render(<DemoBanner />);
}

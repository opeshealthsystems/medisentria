/** Android browsers hand the app a ready-made question ("Install?"); it can be asked once. iPhones have no such question, so the app explains the two taps. */
export interface InstallEvent extends Event { prompt: () => Promise<unknown> }
let waiting: InstallEvent | null = null;
export const offerInstall = (e: InstallEvent) => { waiting = e; };
/** True when the phone took over; false when the person needs the explanation. */
export async function install(): Promise<boolean> { const e = waiting; waiting = null; if (!e) return false; await e.prompt(); return true; }
export const installed = () => window.matchMedia('(display-mode: standalone)').matches || (navigator as { standalone?: boolean }).standalone === true;

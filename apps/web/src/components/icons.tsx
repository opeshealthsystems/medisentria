import { Activity, Bell, RefreshCw, Bug, Syringe, Send, CircleUser, BookMarked, House, Hospital, MapPinned, ScrollText, ShieldCheck, UsersRound } from 'lucide-react';
import type { IconKey } from '../routes';

const MAP = { home: House, user: CircleUser, map: MapPinned, hospital: Hospital, book: BookMarked, users: UsersRound, shield: ShieldCheck, scroll: ScrollText, activity: Activity, bell: Bell, bug: Bug, syringe: Syringe, send: Send, refresh: RefreshCw } as const;

export function Icon({ name, size = 20 }: { name: IconKey; size?: number }) {
  const C = MAP[name];
  return <C size={size} strokeWidth={1.75} aria-hidden="true" focusable="false" />;
}

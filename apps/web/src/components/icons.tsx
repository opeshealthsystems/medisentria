import { Activity, Bell, RefreshCw, Bug, Syringe, Send, CircleUser, BookMarked, House, Hospital, MapPinned, ScrollText, ShieldCheck, UsersRound, Ambulance, Archive, Baby, BadgeCheck, ChartColumn, ChartLine, ClipboardCheck, ClipboardList, Database, Dna, FileSpreadsheet, FileText, FlaskConical, Gauge, Globe, HandHeart, HeartPulse, IdCard, KeyRound, Languages, LifeBuoy, Lock, Mail, Microscope, Network, Package, Pill, Plug, Scale, Server, Siren, Smartphone, Stethoscope, Thermometer, TrendingUp, Upload, Workflow } from 'lucide-react';
import type { IconKey } from '../routes';

const MAP = { home: House, user: CircleUser, map: MapPinned, hospital: Hospital, book: BookMarked, users: UsersRound, shield: ShieldCheck, scroll: ScrollText, activity: Activity, bell: Bell, bug: Bug, syringe: Syringe, send: Send, refresh: RefreshCw,
  ambulance: Ambulance, archive: Archive, baby: Baby, badgeCheck: BadgeCheck, chartColumn: ChartColumn, chartLine: ChartLine, clipboardCheck: ClipboardCheck, clipboardList: ClipboardList, database: Database, dna: Dna, fileSpreadsheet: FileSpreadsheet, fileText: FileText, flask: FlaskConical, gauge: Gauge, globe: Globe, handHeart: HandHeart, heartPulse: HeartPulse, idCard: IdCard, keyRound: KeyRound, languages: Languages, lifeBuoy: LifeBuoy, lock: Lock, mail: Mail, microscope: Microscope, network: Network, package: Package, pill: Pill, plug: Plug, scale: Scale, server: Server, siren: Siren, smartphone: Smartphone, stethoscope: Stethoscope, thermometer: Thermometer, trendingUp: TrendingUp, upload: Upload, workflow: Workflow } as const;

/** flexShrink 0 keeps every icon the same size when a long label would otherwise squeeze it. */
export function Icon({ name, size = 20 }: { name: IconKey; size?: number }) {
  const C = MAP[name];
  return <C size={size} strokeWidth={1.75} aria-hidden="true" focusable="false" style={{ flexShrink: 0 }} />;
}

import { createContext, useContext } from 'react';
import { api, ApiError } from '../api';
import type { CertificateData } from '../certificates/designs';
import type { Advice } from './words';

export interface Dose { vaccineCode: string; doseNumber: number; givenAt: string; batch: string | null; centre: string | null; source: string }
export interface FollowUp { vaccineCode: string; doseNumber: number; status: string; dueOn: string | null }
export interface Card { personId: string; givenName: string; familyName: string; birthDate: string; gender: string; doses: Dose[]; next: FollowUp[]; notKnown: string[] }
export interface Certificate extends CertificateData { certificateId: string; personId: string }
export interface Preferences { regionCode: string | null; due: boolean; notices: boolean; answers: boolean }
export interface Overview { linked: boolean; me: Card | null; linkedAt: string | null; children: Card[]; certificates: Certificate[]; unread: number; preferences: Preferences | null; vaccineNames: { code: string; en: string; fr: string }[] }
export interface Centre { centreId: string; name: string; place: string; code: string; days: string[]; opens: string; closes: string; vaccines: string[] }
export interface Notice { noticeId: string; titleEn: string; titleFr: string; bodyEn: string; bodyFr: string; regionCode: string | null; publishedOn: string }
export interface Region { code: string; name: string }
export interface AreaData { region: Region | null; regions: Region[]; trends: { conditionCode: string; level: string }[]; notices: Notice[]; advice: Advice[] }
export interface Concern { concernId: string; kind: string; place: string; since: string; howMany: string; details: string | null; sentAt: string; steps: { state: string; at: string }[] }
export interface Conversation { threadId: string; about: string; centre: string | null; topic: string; lastBody: string | null; lastAt: string; unread: boolean; messages: { messageId: string; fromStaff: boolean; body: string; at: string }[] }
export interface Correction { correctionId: string; field: string; wanted: string; sentAt: string; state: string }
export interface Texts { available: boolean; state: 'OFF' | 'WAITING' | 'ON'; number: string | null; prefix: string }
export interface Access { at: string; action: string; role: string | null }

export const BASE = '/my-health';
export const get = <T,>(path = '') => api<T>('GET', `${BASE}${path}`);
export const post = <T,>(path: string, body: unknown) => api<T>('POST', `${BASE}${path}`, body);
/** The parts of a dose plan that matter to a family: what is due or late now, and what comes later. */
export const dueNow = (c: Card) => c.next.filter((f) => f.status === 'DUE' || f.status === 'OVERDUE');
/** What comes next, within two years: a plan further away than that helps nobody. */
export const soon = (c: Card, now = Date.now()) => c.next.filter((f) => !['GIVEN', 'DUE', 'OVERDUE', 'UNKNOWN_HISTORY'].includes(f.status) && (!f.dueOn || new Date(f.dueOn).getTime() < now + 730 * 864e5)).slice(0, 4);
export const list = <T,>(v: T[] | null | undefined): T[] => (Array.isArray(v) ? v : []);

export interface CitizenState { data: Overview; reload: () => void; set: (o: Overview) => void }
export const Citizen = createContext<CitizenState | null>(null);
export const useCitizen = (): CitizenState => { const v = useContext(Citizen); if (!v) throw new Error('No citizen'); return v; };

// Certificates kept on the phone, only when the person asks for it. Nothing else is ever stored.
const KEEP = 'medisentria.keptCertificates';
export const kept = (): Certificate[] => { try { const v = JSON.parse(localStorage.getItem(KEEP) ?? '[]') as Certificate[]; return Array.isArray(v) ? v.filter((c) => c && typeof c.signedText === 'string' && typeof c.fingerprint === 'string') : []; } catch { return []; } };
export const keep = (all: Certificate[] | null) => { if (all) localStorage.setItem(KEEP, JSON.stringify(all)); else localStorage.removeItem(KEEP); };
export const isKeeping = () => localStorage.getItem(KEEP) !== null;
export { ApiError };

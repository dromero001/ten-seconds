import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';

export type Role = 'CUSTOMER' | 'OPERATOR';
export interface Who { name: string; role: Role }
export interface SessionState { token: string; who: Who | null }
export interface BankInfo {
  bic: string;
  password: string | null;
  users: { username: string; name: string; role: Role }[];
  examples: { iban: string; holder: string }[];
}
export interface Account { iban: string; holder: string; balanceInCents: number }
export interface Movement { id: number; at: string; reason: string; cents: number; payment: string; who: string | null }
export interface NameAnswer { result: 'MTCH' | 'CMTC' | 'NMTC' | 'NOAP'; registeredName: string | null }
/** A one-time code for one payment; what a real bank would send to the phone. Not the payee's bank's confirmation. */
export interface OneTimeCode { id: string; until: string; simulatedCode: string }
export interface Order { payer: string; payee: string; payeeName: string; amountInCents: number }
export interface Warning { decision: string; conclusive: boolean; reasons: string[] }
export type Status = 'SENT' | 'COMPLETED' | 'REJECTED' | 'UNCONFIRMED' | 'COMPLETED_LATE';
export interface Payment extends Order { id: string; status: Status; reason: string | null; timeStamp: string; paidByTheBank: boolean }
export interface Overview {
  byStatus: Partial<Record<Status, number>>;
  toRecoverInCents: number;
  notChecked: number;
  odd: { id: string; status: Status; amountInCents: number; timeStamp: string; inquiries: number; paidByTheBank: boolean }[];
  messagesNotDelivered: number;
  incidents: { payment: string; kind: string; at: string }[];
  failedSignIns: { username: string; at: string; outcome: string }[];
  answeredToday: { payments: number; overFiveSeconds: number };
}

/** The bank said no. `why` is the end of the name of a text; without one, nobody answered as expected. */
export class Problem extends Error {
  constructor(readonly status: number, readonly why: string | undefined, readonly body: unknown) {
    super(why ?? `status ${status}`);
  }
}

@Injectable({ providedIn: 'root' })
export class Api {
  private readonly http = inject(HttpClient);
  /** Only a page of ours can read it, so only a page of ours can change anything. */
  token = '';
  onSignedOut = () => { /* the session listens here */ };

  get<T>(url: string) {
    return this.send<T>('GET', url);
  }

  async send<T>(method: string, url: string, body?: unknown, headers: Record<string, string> = {}): Promise<T> {
    const ours = url.startsWith('/');
    try {
      return await firstValueFrom(this.http.request<T>(method, url, { body, headers: ours ? { ...headers, 'X-CSRF-TOKEN': this.token } : headers }));
    } catch (error) {
      if (!(error instanceof HttpErrorResponse)) throw error;
      if (ours && error.status === 401 && url !== '/api/session') this.onSignedOut();
      throw new Problem(error.status, error.error?.why, error.error);
    }
  }
}

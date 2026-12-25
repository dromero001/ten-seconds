import { Injectable, computed, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { Api, BankInfo, SessionState, Who } from './api';
import { home } from './routes';

/** As long as the bank waits (Regulation (EU) 2018/389, article 4.3 d). */
const IDLE_SECONDS = 5 * 60;
const WARNING_SECONDS = 60;

@Injectable({ providedIn: 'root' })
export class Session {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private lastSign = Date.now();
  private readonly idle = signal(0);

  readonly who = signal<Who | null>(null);
  readonly bank = signal<BankInfo | null>(null);
  /** Whether the session ended without the person asking for it. */
  readonly ended = signal(false);
  /** Seconds left before signing out, once there are few. */
  readonly secondsLeft = computed(() => {
    const left = IDLE_SECONDS - this.idle();
    return this.who() && left <= WARNING_SECONDS ? Math.max(0, left) : null;
  });

  async start() {
    this.api.onSignedOut = () => this.out(true);
    for (const sign of ['pointerdown', 'keydown'] as const) {
      // once the warning is on screen, only its button counts
      addEventListener(sign, () => { if (this.secondsLeft() === null) this.stay(); }, { passive: true });
    }
    setInterval(() => {
      this.idle.set(Math.floor((Date.now() - this.lastSign) / 1000));
      if (this.secondsLeft() === 0) void this.signOut(true);
    }, 1000);
    try {
      const [bank] = await Promise.all([this.api.get<BankInfo>('/api/bank'), this.load()]);
      this.bank.set(bank);
    } catch (error) {
      console.error(error); // the pages say it when they need the bank
    }
  }

  stay() {
    this.lastSign = Date.now();
    this.idle.set(0);
  }

  async signIn(username: string, password: string) {
    await this.load(); // the token may be from an old session
    await this.api.send('POST', '/api/session', { username, password });
    await this.load();
    this.ended.set(false);
    this.stay();
    await this.router.navigateByUrl(home(this.who()!.role));
  }

  async signOut(byItself = false) {
    this.out(byItself);
    await this.api.send('DELETE', '/api/session').catch(() => { /* it ends there too, a little later */ });
  }

  private out(byItself: boolean) {
    this.who.set(null);
    this.ended.set(byItself);
    void this.router.navigateByUrl('/sign-in');
  }

  private async load() {
    const state = await this.api.get<SessionState>('/api/session');
    this.api.token = state.token;
    this.who.set(state.who);
  }
}

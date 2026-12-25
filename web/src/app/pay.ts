import { Component, DestroyRef, ElementRef, computed, inject, signal, viewChild } from '@angular/core';
import { Account, Api, NameAnswer, OneTimeCode, Order, Payment, Problem, Warning } from './api';
import { cents, compactIban, groupedIban } from './format';
import { I18n } from './i18n';
import { Session } from './session';

type Step = 'form' | 'checked' | 'code' | 'held' | 'progress';
const FINAL = ['COMPLETED', 'REJECTED', 'COMPLETED_LATE'];

function sameOrder(a: Order, b: Order) {
  return a.payer === b.payer && a.payee === b.payee && a.payeeName === b.payeeName && a.amountInCents === b.amountInCents;
}

@Component({
  selector: 'ts-pay',
  template: `
    <section class="wide" aria-labelledby="title">
      <h1 id="title">{{ i18n.t('payTitle') }}</h1>
      @switch (step()) {
        @case ('form') {
          <form (submit)="check($event)" novalidate>
            <label for="payer">{{ i18n.t('payer') }}</label>
            <select id="payer" [value]="payer()" (change)="payer.set($any($event.target).value)">
              @for (a of accounts(); track a.iban) {
                <option [value]="a.iban">{{ a.holder }} · {{ grouped(a.iban) }} · {{ i18n.money(a.balanceInCents) }}</option>
              }
            </select>

            <label for="payee">{{ i18n.t('payee') }}</label>
            <input #payee id="payee" autocomplete="off" spellcheck="false" autocapitalize="characters" list="examples" [value]="to()"
                   (input)="to.set($any($event.target).value)" [attr.aria-describedby]="examples().length ? 'payee-help' : null"
                   [attr.aria-invalid]="wrong('NOT_AN_IBAN', 'SAME_ACCOUNT', 'BANK_NOT_REACHABLE')">
            @if (examples().length) {
              <datalist id="examples">@for (e of examples(); track e.iban) { <option [value]="e.iban">{{ e.holder }}</option> }</datalist>
              <p class="help" id="payee-help">{{ i18n.t('payeeHelp') }}</p>
            }

            <label for="name">{{ i18n.t('name') }}</label>
            <input id="name" autocomplete="off" maxlength="70" aria-describedby="name-help" [value]="name()"
                   (input)="name.set($any($event.target).value)" [attr.aria-invalid]="wrong('NOT_A_VALID_NAME')">
            <p class="help" id="name-help">{{ i18n.t('nameHelp') }}</p>

            <label for="amount">{{ i18n.t('amount') }}</label>
            <input id="amount" class="short" inputmode="decimal" autocomplete="off" [value]="amount()"
                   (input)="amount.set($any($event.target).value)" [attr.aria-invalid]="wrong('NOT_A_POSITIVE_AMOUNT', 'NOT_ENOUGH_MONEY')">

            <p class="problem" role="alert">@if (problem(); as why) { {{ i18n.of('why', why) }} }</p>
            <button class="main" [disabled]="busy()">{{ i18n.t('check') }}</button>
          </form>
        }
        @case ('checked') {
          <h2 #heading tabindex="-1" [class]="answer()!.result">{{ i18n.of('check', answer()!.result + '_title') }}</h2>
          <p>{{ i18n.of('check', answer()!.result, { name: answer()!.registeredName ?? '' }) }}</p>
          <p class="order">{{ described() }}</p>
          <p class="problem" role="alert">@if (problem(); as why) { {{ i18n.of('why', why) }} }</p>
          <button type="button" class="main" [disabled]="busy()" (click)="askForCode()">{{ i18n.t(answer()!.result === 'MTCH' ? 'goOn' : 'goOnAnyway') }}</button>
          <button type="button" (click)="toForm()">{{ i18n.t('back') }}</button>
        }
        @case ('code') {
          <h2 #heading tabindex="-1">{{ i18n.t('codeTitle') }}</h2>
          <p class="order">{{ described() }}</p>
          <p>{{ i18n.t('codeText') }}</p>
          <p class="info">{{ i18n.t('codeSimulated', { code: issued()!.simulatedCode }) }}</p>
          <form (submit)="submitCode($event)" novalidate>
            <label for="code">{{ i18n.t('code') }}</label>
            <input id="code" class="short" inputmode="numeric" autocomplete="one-time-code" maxlength="6" [value]="code()"
                   (input)="code.set($any($event.target).value)" [attr.aria-invalid]="wrong('WRONG_CODE', 'NOT_CONFIRMED')">
            <p class="problem" role="alert">@if (problem(); as why) { {{ i18n.of('why', why) }} }</p>
            <button class="main" [disabled]="busy()">{{ i18n.t('send', { amount: i18n.money(order()!.amountInCents) }) }}</button>
            <button type="button" (click)="toForm()">{{ i18n.t('back') }}</button>
          </form>
        }
        @case ('held') {
          <h2 #heading tabindex="-1" [class]="held()!.conclusive ? 'STOP' : 'WARN'">{{ i18n.t(held()!.conclusive ? 'stopTitle' : 'warnTitle') }}</h2>
          <p>{{ i18n.t(held()!.conclusive ? 'stopText' : 'warnText') }}</p>
          <ul class="reasons">
            @for (reason of held()!.reasons; track reason) {
              <li><strong>{{ i18n.of('reason', reason) }}</strong> {{ i18n.of('advice', reason) }}</li>
            }
          </ul>
          <p class="order">{{ described() }}</p>
          <p class="problem" role="alert">@if (problem(); as why) { {{ i18n.of('why', why) }} }</p>
          <button type="button" class="main" (click)="toForm()">{{ i18n.t('doNotSend') }}</button>
          @if (!held()!.conclusive) {
            <button type="button" [disabled]="busy()" (click)="send(held()!.decision)">{{ i18n.t('insist', { amount: i18n.money(order()!.amountInCents) }) }}</button>
          }
        }
        @case ('progress') {
          <div role="status">
            <h2 #heading tabindex="-1" [class]="payment()!.status">{{ i18n.of('status', payment()!.status) }}</h2>
            <div class="seconds" aria-hidden="true">@for (s of tenSeconds; track s) { <i [class.gone]="s < seconds()"></i> }</div>
            <p>{{ outcome() }}</p>
          </div>
          <p class="order">{{ described() }}</p>
          <button type="button" (click)="startAgain()">{{ i18n.t('again') }}</button>
        }
      }
    </section>
  `,
})
export default class Pay {
  protected readonly i18n = inject(I18n);
  protected readonly grouped = groupedIban;
  protected readonly tenSeconds = Array.from({ length: 10 }, (_, i) => i);
  private readonly api = inject(Api);
  private readonly session = inject(Session);
  private readonly heading = viewChild<ElementRef<HTMLElement>>('heading');
  private readonly payeeField = viewChild<ElementRef<HTMLElement>>('payee');

  protected readonly accounts = signal<Account[]>([]);
  protected readonly examples = computed(() => this.session.bank()?.examples ?? []);
  protected readonly payer = signal('');
  protected readonly to = signal('');
  protected readonly name = signal('');
  protected readonly amount = signal('');
  protected readonly code = signal('');

  protected readonly step = signal<Step>('form');
  protected readonly busy = signal(false);
  protected readonly problem = signal<string | null>(null);
  protected readonly order = signal<Order | null>(null);
  protected readonly answer = signal<NameAnswer | null>(null);
  /** The one-time code the bank issued for this order; the digits the customer types are in `code`. */
  protected readonly issued = signal<OneTimeCode | null>(null);
  protected readonly held = signal<Warning | null>(null);
  protected readonly payment = signal<Payment | null>(null);
  protected readonly seconds = signal(0);
  /** One for each order: sending it twice pays once. */
  private key = '';
  /** The order the key was last sent with, if any: the same order again keeps the key, however the answer got lost. */
  private sentWith: Order | null = null;
  private alive = true;
  private loading: Promise<void>;

  protected readonly described = computed(() => {
    const o = this.payment() ?? this.order();
    return o ? this.i18n.t('order', { amount: this.i18n.money(o.amountInCents), name: o.payeeName, iban: groupedIban(o.payee) }) : '';
  });
  protected readonly outcome = computed(() => {
    const p = this.payment()!;
    return p.status === 'REJECTED' ? this.i18n.of('rejected', p.reason) : p.paidByTheBank ? this.i18n.t('text_PAID_BY_THE_BANK') : this.i18n.of('text', p.status);
  });

  constructor() {
    inject(DestroyRef).onDestroy(() => this.alive = false);
    this.loading = this.loadAccounts();
    this.loading.catch(() => this.problem.set('UNKNOWN'));
  }

  private async loadAccounts() {
    this.accounts.set(await this.api.get<Account[]>('/api/accounts'));
    if (!this.payer()) this.payer.set(this.accounts()[0]?.iban ?? '');
  }

  protected wrong(...whys: string[]) {
    return whys.includes(this.problem() ?? '') || null;
  }

  protected check(event: Event) {
    event.preventDefault();
    const amountInCents = cents(this.amount());
    const order = { payer: '', payee: compactIban(this.to()), payeeName: this.name().trim(), amountInCents: amountInCents ?? 0 };
    const why = !order.payee ? 'NOT_AN_IBAN' : !order.payeeName ? 'NOT_A_VALID_NAME' : !amountInCents ? 'NOT_A_POSITIVE_AMOUNT' : null;
    this.problem.set(why);
    if (why) return;
    void this.attempt(async () => {
      // somebody quick may get here before their accounts do
      await this.loading.catch(() => this.loading = this.loadAccounts());
      order.payer = this.payer();
      this.answer.set(await this.api.send('POST', '/api/verifications', { payer: order.payer, payee: order.payee, name: order.payeeName }));
      this.order.set(order);
      if (!this.sentWith || !sameOrder(this.sentWith, order)) this.key = crypto.randomUUID();
      this.go('checked');
    });
  }

  protected askForCode() {
    void this.attempt(() => this.newCode());
  }

  private async newCode() {
    this.issued.set(await this.api.send('POST', '/api/codes', this.order()));
    this.code.set('');
    this.go('code');
  }

  protected submitCode(event: Event) {
    event.preventDefault();
    if (!/^\d{6}$/.test(this.code().trim())) return this.problem.set('NOT_CONFIRMED');
    this.send(null);
  }

  protected send(acceptedWarning: string | null) {
    void this.attempt(async () => {
      const body = { ...this.order(), codeId: this.issued()!.id, code: this.code().trim(), acceptedWarning };
      const start = performance.now();
      this.sentWith = this.order();
      try {
        this.payment.set(await this.api.send('POST', '/api/payments', body, { 'Idempotency-Key': this.key }));
      } catch (error) {
        if (error instanceof Problem && error.status === 409) {
          this.held.set(error.body as Warning);
          return this.go('held');
        }
        if (error instanceof Problem && error.why === 'CODE_NO_LONGER_GOOD') {
          await this.newCode();
        } else if (error instanceof Problem && error.why && error.why !== 'WRONG_CODE') {
          this.go('form'); // it is the payment that is wrong, not how it was confirmed
        }
        throw error;
      }
      this.go('progress');
      void this.follow(this.payment()!.id, start);
    });
  }

  private async follow(id: string, start: number) {
    while (this.alive && this.payment()?.id === id && !FINAL.includes(this.payment()!.status)) {
      const gone = (performance.now() - start) / 1000;
      this.seconds.set(gone);
      try {
        const now = await this.api.get<Payment>(`/api/payments/${id}`);
        if (this.payment()?.id === id) this.payment.set(now);
      } catch { /* our bank does not answer: keep asking */ }
      await new Promise(done => setTimeout(done, gone < 15 ? 200 : 1000));
    }
  }

  protected toForm() {
    this.held.set(null);
    this.go('form');
  }

  protected startAgain() {
    this.payment.set(null);
    this.order.set(null);
    this.sentWith = null;
    this.amount.set('');
    this.seconds.set(0);
    this.loading = this.loadAccounts();
    this.loading.catch(() => { /* checking the next one tries again */ });
    this.go('form');
  }

  /** Takes whoever cannot see the screen to what has changed. */
  private go(step: Step) {
    this.problem.set(null);
    this.step.set(step);
    setTimeout(() => (this.heading() ?? this.payeeField())?.nativeElement.focus());
  }

  private async attempt(work: () => Promise<void>) {
    this.busy.set(true);
    this.problem.set(null);
    try {
      await work();
    } catch (error) {
      this.problem.set(error instanceof Problem && error.why || 'UNKNOWN');
    } finally {
      this.busy.set(false);
    }
  }
}

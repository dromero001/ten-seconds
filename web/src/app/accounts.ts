import { Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Account, Api, Movement, Payment } from './api';
import { groupedIban } from './format';
import { I18n } from './i18n';
import { Movements } from './movements';
import { repeatedly } from './repeat';

@Component({
  selector: 'ts-accounts',
  imports: [RouterLink, Movements],
  template: `
    <section aria-labelledby="title">
      <h1 id="title">{{ i18n.t('accountsTitle') }}</h1>
      @for (account of accounts(); track account.iban) {
        <p class="soft">{{ account.holder }}<br>{{ grouped(account.iban) }}</p>
        <p class="balance">{{ i18n.t('balance') }} <strong>{{ i18n.money(account.balanceInCents) }}</strong></p>
      } @empty { <p>{{ i18n.t(failed() ? 'why_UNKNOWN' : 'loading') }}</p> }
      <p><a class="button main" routerLink="/pay">{{ i18n.t('nav_pay') }}</a></p>
      <div role="status">
        @if (toKnow().length) {
          <h2>{{ i18n.t('toKnow') }}</h2>
          <ul class="to-know">
            @for (p of toKnow(); track p.id) {
              <li>
                <strong [class]="p.status">{{ i18n.of('status', told(p)) }}</strong>
                <span>{{ i18n.t('order', { amount: i18n.money(p.amountInCents), name: p.payeeName, iban: grouped(p.payee) }) }}</span>
                <span class="soft">{{ p.paidByTheBank ? i18n.t('text_PAID_BY_THE_BANK') : i18n.of('text', told(p)) }}</span>
              </li>
            }
          </ul>
        }
      </div>
    </section>
    <section aria-labelledby="latest">
      <h2 id="latest">{{ i18n.t('latest') }}</h2>
      <ts-movements [movements]="movements()" />
      <p><a routerLink="/history">{{ i18n.t('allMovements') }}</a></p>
    </section>
  `,
})
export default class Accounts {
  protected readonly i18n = inject(I18n);
  protected readonly grouped = groupedIban;
  protected readonly accounts = signal<Account[]>([]);
  protected readonly movements = signal<Movement[]>([]);
  protected readonly toKnow = signal<Payment[]>([]);
  protected readonly failed = signal(false);
  private readonly api = inject(Api);

  constructor() {
    repeatedly(() => this.refresh(), 3000);
  }

  /** A payment that was in doubt and did not happen after all is told differently from one refused at once. */
  protected told(p: Payment) {
    return p.status === 'REJECTED' ? 'REJECTED_AFTER_DOUBT' : p.status;
  }

  private async refresh() {
    try {
      // the bank decides which payments the customer was promised news of
      const [accounts, toKnow] = await Promise.all([this.api.get<Account[]>('/api/accounts'), this.api.get<Payment[]>('/api/payments?toKnow=true')]);
      this.accounts.set(accounts);
      if (accounts[0]) this.movements.set((await this.api.get<Movement[]>(`/api/accounts/${accounts[0].iban}/movements`)).slice(0, 5));
      this.toKnow.set(toKnow);
      this.failed.set(false);
    } catch {
      this.failed.set(true);
    }
  }
}

import { Component, inject, signal } from '@angular/core';
import { Account, Api, Movement } from './api';
import { groupedIban } from './format';
import { I18n } from './i18n';
import { Movements } from './movements';

const PAGE = 20;

@Component({
  selector: 'ts-history',
  imports: [Movements],
  template: `
    <section class="wide" aria-labelledby="title">
      <h1 id="title">{{ i18n.t('historyTitle') }}</h1>
      @if (accounts().length > 1) {
        <label for="account">{{ i18n.t('account') }}</label>
        <select id="account" (change)="choose($any($event.target).value)">
          @for (a of accounts(); track a.iban) { <option [value]="a.iban">{{ a.holder }} · {{ grouped(a.iban) }}</option> }
        </select>
      }
      @if (loaded()) { <ts-movements [movements]="movements()" /> } @else { <p>{{ i18n.t(failed() ? 'why_UNKNOWN' : 'loading') }}</p> }
      @if (more()) { <button type="button" (click)="older()">{{ i18n.t('older') }}</button> }
    </section>
  `,
})
export default class History {
  protected readonly i18n = inject(I18n);
  protected readonly grouped = groupedIban;
  protected readonly accounts = signal<Account[]>([]);
  protected readonly movements = signal<Movement[]>([]);
  protected readonly loaded = signal(false);
  protected readonly failed = signal(false);
  protected readonly more = signal(false);
  private readonly api = inject(Api);
  private iban = '';

  constructor() {
    this.api.get<Account[]>('/api/accounts').then(accounts => {
      this.accounts.set(accounts);
      return accounts[0] && this.choose(accounts[0].iban);
    }).catch(() => this.failed.set(true));
  }

  protected async choose(iban: string) {
    this.iban = iban;
    this.movements.set([]);
    this.loaded.set(false);
    await this.read('');
  }

  protected older() {
    return this.read(`?before=${this.movements().at(-1)!.id}`);
  }

  private async read(from: string) {
    const iban = this.iban;
    try {
      const page = await this.api.get<Movement[]>(`/api/accounts/${iban}/movements${from}`);
      if (iban !== this.iban) return; // another account was chosen meanwhile
      this.movements.update(before => [...before, ...page]);
      this.more.set(page.length === PAGE);
      this.loaded.set(true);
    } catch {
      this.failed.set(true);
    }
  }
}

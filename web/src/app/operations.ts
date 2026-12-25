import { Component, inject, signal } from '@angular/core';
import { Api, Overview, Status } from './api';
import { I18n } from './i18n';
import { repeatedly } from './repeat';

interface Faults { lossPercent: number; duplicatePercent: number; delayMillis: number; roles: string[] }
const NOTHING: Faults = { lossPercent: 0, duplicatePercent: 0, delayMillis: 0, roles: [] };
const FAULTS: Record<string, Faults> = {
  none: NOTHING,
  late: { ...NOTHING, delayMillis: 12_000, roles: ['PAYMENT_RESULT'] },
  lost: { ...NOTHING, lossPercent: 100, roles: ['PAYMENT_RESULT'] },
  noOrder: { ...NOTHING, lossPercent: 100, roles: ['ORDER'] },
  // the order reaches the other bank too late and the answer comes back too late: unconfirmed at ten, rejected at fifteen
  slow: { ...NOTHING, delayMillis: 8_000 },
  twice: { ...NOTHING, duplicatePercent: 100 },
};

@Component({
  selector: 'ts-operations',
  template: `
    <section aria-labelledby="title">
      <h1 id="title">{{ i18n.t('operationsTitle') }}</h1>
      @if (overview(); as now) {
        <h2>{{ i18n.t('byStatus') }}</h2>
        <dl class="figures">
          @for (status of statuses; track status) { <div><dt>{{ i18n.of('count', status) }}</dt><dd>{{ now.byStatus[status] ?? 0 }}</dd></div> }
          <div><dt>{{ i18n.t('notChecked') }}</dt><dd>{{ now.notChecked }}</dd></div>
          <div><dt>{{ i18n.t('toRecover') }}</dt><dd>{{ i18n.money(now.toRecoverInCents) }}</dd></div>
          <div><dt>{{ i18n.t('notDelivered') }}</dt><dd>{{ now.messagesNotDelivered }}</dd></div>
          <div><dt>{{ i18n.t('overFiveSeconds') }}</dt><dd>{{ i18n.t('ofToday', { late: now.answeredToday.overFiveSeconds, all: now.answeredToday.payments }) }}</dd></div>
        </dl>
      } @else { <p>{{ i18n.t(failed() ? 'why_UNKNOWN' : 'loading') }}</p> }
    </section>

    <section aria-labelledby="faults">
      <h2 id="faults">{{ i18n.t('faults') }}</h2>
      <p>{{ i18n.t('faultsHelp') }}</p>
      <fieldset>
        <legend>{{ i18n.t('faultsLegend') }}</legend>
        @for (id of faultIds; track id) {
          <label class="tick"><input type="radio" name="fault" [value]="id" [checked]="fault() === id" (change)="misbehave(id)"><span>{{ i18n.of('fault', id) }}</span></label>
        }
      </fieldset>
      <label class="tick"><input type="checkbox" [checked]="silent()" (change)="silence($any($event.target).checked)"><span>{{ i18n.t('silence') }}</span></label>
      <p role="status">@if (result(); as text) { {{ i18n.t(text) }} }</p>
    </section>

    <section class="wide" aria-labelledby="odd">
      <h2 id="odd">{{ i18n.t('oddTitle') }}</h2>
      @if (overview()?.odd?.length) {
        <div class="scroll" role="group" aria-labelledby="odd" tabindex="0">
          <table>
            <thead><tr>
              <th scope="col">{{ i18n.t('col_time') }}</th><th scope="col">{{ i18n.t('col_status') }}</th><th scope="col">{{ i18n.t('col_amount') }}</th>
              <th scope="col">{{ i18n.t('col_inquiries') }}</th><th scope="col">{{ i18n.t('col_payment') }}</th>
            </tr></thead>
            <tbody>
              @for (p of overview()!.odd; track p.id) {
                <tr>
                  <td>{{ i18n.dateTime(p.timeStamp) }}</td>
                  <td>{{ i18n.of('count', p.status) }} @if (p.paidByTheBank) { ({{ i18n.t('byTheBank') }}) }</td>
                  <td class="number">{{ i18n.money(p.amountInCents) }}</td><td class="number">{{ p.inquiries }}</td><td><code>{{ p.id }}</code></td>
                </tr>
              }
            </tbody>
          </table>
        </div>
      } @else if (overview()) { <p>{{ i18n.t('oddNone') }}</p> }
      @if (overview()?.incidents?.length) {
        <h3 id="incidents">{{ i18n.t('incidentsTitle') }}</h3>
        <p>{{ i18n.t('incidentsHelp') }}</p>
        <div class="scroll" role="group" aria-labelledby="incidents" tabindex="0">
          <table>
            <thead><tr>
              <th scope="col">{{ i18n.t('col_when') }}</th><th scope="col">{{ i18n.t('col_what') }}</th><th scope="col">{{ i18n.t('col_payment') }}</th>
            </tr></thead>
            <tbody>
              @for (i of overview()!.incidents; track i.at + i.payment) {
                <tr><td>{{ i18n.dateTime(i.at) }}</td><td>{{ i18n.of('incident', i.kind) }}</td><td><code>{{ i.payment }}</code></td></tr>
              }
            </tbody>
          </table>
        </div>
      }
    </section>

    <section class="wide" aria-labelledby="sign-ins">
      <h2 id="sign-ins">{{ i18n.t('signInsTitle') }}</h2>
      @if (overview()?.failedSignIns?.length) {
        <div class="scroll" role="group" aria-labelledby="sign-ins" tabindex="0">
          <table>
            <thead><tr>
              <th scope="col">{{ i18n.t('col_when') }}</th><th scope="col">{{ i18n.t('col_who') }}</th><th scope="col">{{ i18n.t('col_what') }}</th>
            </tr></thead>
            <tbody>
              @for (s of overview()!.failedSignIns; track s.at + s.username) {
                <tr><td>{{ i18n.dateTime(s.at) }}</td><td>{{ s.username }}</td><td>{{ i18n.of('signIn', s.outcome) }}</td></tr>
              }
            </tbody>
          </table>
        </div>
      } @else if (overview()) { <p>{{ i18n.t('signInsNone') }}</p> }
    </section>
  `,
})
export default class Operations {
  protected readonly i18n = inject(I18n);
  protected readonly statuses: Status[] = ['SENT', 'COMPLETED', 'COMPLETED_LATE', 'UNCONFIRMED', 'REJECTED'];
  protected readonly faultIds = Object.keys(FAULTS);
  protected readonly overview = signal<Overview | null>(null);
  protected readonly failed = signal(false);
  protected readonly fault = signal<string | null>(null);
  protected readonly silent = signal(false);
  protected readonly result = signal<'faultsDone' | 'faultsFailed' | null>(null);
  private readonly api = inject(Api);

  constructor() {
    repeatedly(() => this.refresh(), 2000);
    void this.readFaults();
  }

  private async refresh() {
    try {
      this.overview.set(await this.api.get<Overview>('/api/operations'));
      this.failed.set(false);
    } catch {
      this.failed.set(true);
    }
  }

  /** The other bank's page may have changed them. Our bank passes the question on to the clearing system and the fraud check. */
  private async readFaults() {
    try {
      const now = await this.api.get<Faults>('/api/operations/faults');
      const same = (f: Faults) => f.lossPercent === now.lossPercent && f.duplicatePercent === now.duplicatePercent
        && f.delayMillis === now.delayMillis && f.roles.join() === now.roles.join();
      this.fault.set(this.faultIds.find(id => same(FAULTS[id])) ?? null);
      this.silent.set((await this.api.get<{ silent: boolean }>('/api/operations/silence')).silent);
    } catch { /* they are shown as unknown */ }
  }

  protected misbehave(id: string) {
    return this.change('/api/operations/faults', FAULTS[id], () => this.fault.set(id));
  }

  protected silence(silent: boolean) {
    return this.change('/api/operations/silence', { silent }, () => this.silent.set(silent));
  }

  private async change(url: string, body: unknown, done: () => void) {
    this.result.set(null);
    try {
      await this.api.send('PUT', url, body);
      done();
      this.result.set('faultsDone');
    } catch {
      this.result.set('faultsFailed');
    }
  }
}

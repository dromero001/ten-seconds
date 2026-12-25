import { Component, inject, input } from '@angular/core';
import { Movement } from './api';
import { I18n } from './i18n';

@Component({
  selector: 'ts-movements',
  template: `
    <ul class="movements">
      @for (m of movements(); track m.id) {
        <li>
          <span>{{ i18n.of('movement', m.reason) }} @if (m.who) { <span class="soft">{{ m.who }}</span> }</span>
          <b>{{ i18n.money(m.cents) }}</b>
          <time [attr.datetime]="m.at">{{ i18n.dateTime(m.at) }}</time>
        </li>
      } @empty { <li>{{ i18n.t('noMovements') }}</li> }
    </ul>
  `,
})
export class Movements {
  readonly movements = input.required<Movement[]>();
  protected readonly i18n = inject(I18n);
}

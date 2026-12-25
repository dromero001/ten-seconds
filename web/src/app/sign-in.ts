import { Component, inject, signal } from '@angular/core';
import { Problem } from './api';
import { I18n } from './i18n';
import { Session } from './session';

@Component({
  selector: 'ts-sign-in',
  template: `
    <section aria-labelledby="title">
      <h1 id="title">{{ i18n.t('signInTitle') }}</h1>
      @if (session.ended()) { <p class="info" role="status">{{ i18n.t('sessionEnded') }}</p> }
      <form (submit)="signIn($event)" novalidate>
        <label for="username">{{ i18n.t('username') }}</label>
        <input id="username" autocomplete="username" autocapitalize="none" spellcheck="false" [value]="username()" (input)="username.set($any($event.target).value)">
        <label for="password">{{ i18n.t('password') }}</label>
        <input id="password" type="password" autocomplete="current-password" [value]="password()" (input)="password.set($any($event.target).value)">
        <p class="problem" role="alert">@if (problem(); as why) { {{ i18n.of('why', why) }} }</p>
        <button class="main" [disabled]="busy()">{{ i18n.t('signIn') }}</button>
      </form>
    </section>
    @if (session.bank(); as bank) {
      @if (bank.password) {
        <section aria-labelledby="demo">
          <h2 id="demo">{{ i18n.t('demoTitle') }}</h2>
          <p>{{ i18n.t('demoText', { password: bank.password }) }}</p>
          <ul class="choices">
            @for (user of bank.users; track user.username) {
              <li><button type="button" (click)="fill(user.username, bank.password)">
                {{ user.role === 'OPERATOR' ? i18n.t('nav_operations') : user.name }}</button></li>
            }
          </ul>
        </section>
      }
    }
  `,
})
export default class SignIn {
  protected readonly i18n = inject(I18n);
  protected readonly session = inject(Session);
  protected readonly username = signal('');
  protected readonly password = signal('');
  protected readonly problem = signal<string | null>(null);
  protected readonly busy = signal(false);

  protected fill(username: string, password: string) {
    this.username.set(username);
    this.password.set(password);
  }

  protected async signIn(event: Event) {
    event.preventDefault();
    this.busy.set(true);
    this.problem.set(null);
    try {
      await this.session.signIn(this.username(), this.password());
    } catch (error) {
      this.problem.set(error instanceof Problem && error.why || 'UNKNOWN');
    } finally {
      this.busy.set(false);
    }
  }
}

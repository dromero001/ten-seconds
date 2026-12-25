import { Component, ElementRef, effect, inject, viewChild } from '@angular/core';
import { NavigationEnd, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { toSignal } from '@angular/core/rxjs-interop';
import { filter, map } from 'rxjs';
import { I18n } from './i18n';
import { Session } from './session';
import { TextName, languages, notReviewed } from './texts';

const TITLES: Record<string, TextName> = {
  '/sign-in': 'signInTitle', '/accounts': 'accountsTitle', '/pay': 'payTitle', '/history': 'historyTitle', '/operations': 'operationsTitle',
};

@Component({
  selector: 'ts-app',
  imports: [RouterOutlet, RouterLink, RouterLinkActive],
  template: `
    <a class="skip" href="#content" (click)="toContent($event)">{{ i18n.t('skip') }}</a>
    <header>
      <p class="brand">Ten Seconds @if (session.bank(); as bank) { <span>· {{ bank.bic }}</span> }</p>
      <div class="languages" role="group" [attr.aria-label]="i18n.t('language')">
        @for (one of languages; track one.lang) {
          <button type="button" [lang]="one.lang" [attr.aria-pressed]="i18n.lang() === one.lang" (click)="i18n.lang.set(one.lang)">{{ one.name }}</button>
        }
      </div>
      @if (session.who(); as who) {
        <div class="row">
        <nav [attr.aria-label]="i18n.t('nav')">
          @for (page of who.role === 'CUSTOMER' ? customerPages : operatorPages; track page.path) {
            <a [routerLink]="page.path" routerLinkActive="here" ariaCurrentWhenActive="page">{{ i18n.t(page.text) }}</a>
          }
        </nav>
        <p class="who">{{ who.name }} <button type="button" (click)="session.signOut()">{{ i18n.t('signOut') }}</button></p>
        </div>
      }
      <p class="notice">{{ i18n.t('notice') }} @if (notReviewed.includes(i18n.lang())) { {{ i18n.t('notReviewed') }} }</p>
    </header>
    <main id="content" tabindex="-1" #content><router-outlet /></main>

    <dialog #idle aria-labelledby="idle-title" aria-describedby="idle-text" (cancel)="session.stay()">
      <h2 id="idle-title">{{ i18n.t('idleTitle') }}</h2>
      <p id="idle-text">{{ i18n.t('idleText', { seconds: session.secondsLeft() ?? 0 }) }}</p>
      <button type="button" class="main" (click)="session.stay()">{{ i18n.t('stay') }}</button>
    </dialog>
  `,
})
export class App {
  protected readonly i18n = inject(I18n);
  protected readonly session = inject(Session);
  protected readonly languages = languages;
  protected readonly notReviewed = notReviewed;
  protected readonly customerPages: { path: string; text: TextName }[] = [
    { path: '/accounts', text: 'nav_accounts' }, { path: '/pay', text: 'nav_pay' }, { path: '/history', text: 'nav_history' }];
  protected readonly operatorPages: { path: string; text: TextName }[] = [{ path: '/operations', text: 'nav_operations' }];
  private readonly content = viewChild.required<ElementRef<HTMLElement>>('content');
  private readonly idle = viewChild.required<ElementRef<HTMLDialogElement>>('idle');
  private readonly router = inject(Router);
  private readonly path = toSignal(this.router.events.pipe(filter(e => e instanceof NavigationEnd), map(e => e.urlAfterRedirects)));

  constructor() {
    effect(() => {
      const title = TITLES[this.path() ?? ''];
      document.title = title ? `${this.i18n.t(title)} · Ten Seconds` : 'Ten Seconds';
    });
    // whoever uses a screen reader has to know that the page has changed; not on arrival, when nothing has yet
    let first = true;
    effect(() => {
      if (this.path() && !first) this.content().nativeElement.focus();
      if (this.path()) first = false;
    });
    effect(() => {
      const dialog = this.idle().nativeElement;
      const wanted = this.session.secondsLeft() !== null;
      if (wanted && !dialog.open) dialog.showModal();
      if (!wanted && dialog.open) dialog.close();
    });
  }

  protected toContent(event: Event) {
    event.preventDefault(); // with a base address, "#content" would leave this page
    this.content().nativeElement.focus();
  }
}

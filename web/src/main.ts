import { bootstrapApplication } from '@angular/platform-browser';
import { inject, provideAppInitializer, provideBrowserGlobalErrorListeners } from '@angular/core';
import { provideHttpClient, withFetch, withNoXsrfProtection } from '@angular/common/http';
import { provideRouter } from '@angular/router';
import { App } from './app/app';
import { Session } from './app/session';
import { routes } from './app/routes';

bootstrapApplication(App, {
  providers: [
    provideBrowserGlobalErrorListeners(),
    provideHttpClient(withFetch(), withNoXsrfProtection()), // our token travels in the answer, not in a cookie: see Api
    provideAppInitializer(() => inject(Session).start()),
    provideRouter(routes),
  ],
}).catch(error => console.error(error));

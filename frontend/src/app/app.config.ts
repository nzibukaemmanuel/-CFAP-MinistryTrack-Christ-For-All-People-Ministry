import { ApplicationConfig, inject, provideAppInitializer, provideBrowserGlobalErrorListeners } from '@angular/core';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { provideRouter, withComponentInputBinding } from '@angular/router';
import { firstValueFrom, forkJoin } from 'rxjs';
import { routes } from './app.routes';
import { AuthService } from './core/auth/auth.service';
import { apiErrorInterceptor } from './core/interceptors/api-error.interceptor';
import { authInterceptor } from './core/interceptors/auth.interceptor';
import { BrandingService } from './core/services/branding.service';

export const appConfig: ApplicationConfig = {
  providers: [
    provideBrowserGlobalErrorListeners(),
    provideRouter(routes, withComponentInputBinding()),
    // Order matters: auth is outermost so it sees the normalised ApiError (with .status) from the error interceptor.
    provideHttpClient(withInterceptors([authInterceptor, apiErrorInterceptor])),
    // Before first render: load configurable branding and silently resume any existing session.
    provideAppInitializer(() => firstValueFrom(forkJoin([inject(BrandingService).load(), inject(AuthService).restoreSession()]))),
  ],
};

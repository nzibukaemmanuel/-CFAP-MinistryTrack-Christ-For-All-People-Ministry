import { Injectable, Injector, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { NotificationsApi } from './notifications.api';

/** Splits a server-sent-events text stream into events; exported for tests. */
export function parseSse(buffer: string): { events: { name: string; data: string }[]; rest: string } {
  const parts = buffer.split(/\r?\n\r?\n/);
  const rest = parts.pop() ?? '';
  const events = parts.map(block => {
    let name = 'message'; const data: string[] = [];
    for (const line of block.split(/\r?\n/)) {
      if (line.startsWith('event:')) name = line.slice(6).trim();
      else if (line.startsWith('data:')) data.push(line.slice(5).trimStart());
    }
    return { name, data: data.join('\n') };
  }).filter(e => e.data !== '');
  return { events, rest };
}

/**
 * Live notifications: keeps one stream open to the server while someone is signed in and, the moment a notification is
 * created for them, updates the bell and shows a message. The browser's EventSource cannot send the access token, so the
 * stream is read with fetch. It reconnects by itself (and refreshes the token when it has expired).
 */
@Injectable({ providedIn: 'root' })
export class LiveNotifications {
  private readonly auth = inject(AuthService);
  private readonly api = inject(NotificationsApi);
  private readonly injector = inject(Injector);
  private abort: AbortController | null = null;
  private running = false;

  start(): void {
    if (this.running || typeof fetch === 'undefined') return;
    this.running = true;
    void this.loop();
  }

  stop(): void { this.running = false; this.abort?.abort(); this.abort = null; }

  private async loop(): Promise<void> {
    let delay = 2000;
    while (this.running) {
      try {
        if (!this.auth.accessToken) await firstValueFrom(this.auth.refresh());
        const ok = await this.connect();
        delay = ok ? 2000 : Math.min(delay * 2, 30000);
      } catch { delay = Math.min(delay * 2, 30000); }
      if (!this.running) break;
      await new Promise(r => setTimeout(r, delay));
    }
  }

  /** Returns true when a stream was opened (so the next retry is quick). */
  private async connect(): Promise<boolean> {
    this.abort = new AbortController();
    const res = await fetch('/api/v1/notifications/stream', {
      headers: { Authorization: `Bearer ${this.auth.accessToken}`, Accept: 'text/event-stream' }, signal: this.abort.signal, credentials: 'same-origin',
    });
    if (res.status === 401) { await firstValueFrom(this.auth.refresh()); return false; }
    if (!res.ok || !res.body) return false;
    const reader = res.body.getReader();
    const decoder = new TextDecoder();
    let buf = '';
    try {
      for (;;) {
        const { done, value } = await reader.read();
        if (done) break;
        const parsed = parseSse(buf + decoder.decode(value, { stream: true }));
        buf = parsed.rest;
        parsed.events.forEach(e => this.handle(e.name, e.data));
      }
    } catch { /* aborted or network drop: the loop reconnects */ }
    return true;
  }

  private handle(name: string, data: string): void {
    if (name !== 'notification') return;
    this.api.refreshCount();
    try {
      const p = JSON.parse(data) as { title?: string; message?: string };
      if (p.title) { const text = p.message ? `${p.title}: ${p.message}` : p.title; void import('../../core/services/toast.service').then(m => this.injector.get(m.ToastService).success(text)); }
    } catch { /* payload is informational only */ }
  }
}

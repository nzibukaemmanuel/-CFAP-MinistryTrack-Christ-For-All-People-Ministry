import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { PortalPostCard } from './portal-post';
import { PortalPost } from './portal.api';
import { PortalSearch } from './portal-search';
import { PortalList } from './portal-pages';
import { PortalAdmin } from './portal-admin';

const post = (over: Partial<PortalPost> = {}): PortalPost => ({
  id: 'p1', kind: 'UPDATE', title: 'Youth retreat', body: 'Great weekend', status: 'PUBLISHED', liveNow: false, createdAt: '2026-12-01T10:00:00Z', media: [], ...over,
});

describe('PortalPostCard', () => {
  function render(p: PortalPost): HTMLElement {
    TestBed.configureTestingModule({ providers: [provideHttpClient()] });
    const f: ComponentFixture<PortalPostCard> = TestBed.createComponent(PortalPostCard);
    f.componentRef.setInput('post', p);
    f.detectChanges();
    return f.nativeElement as HTMLElement;
  }

  it('shows photos, video and audio from the public media address', () => {
    const el = render(post({ media: [
      { id: 'i1', type: 'IMAGE', fileName: 'a.jpg', contentType: 'image/jpeg', size: 1 },
      { id: 'v1', type: 'VIDEO', fileName: 'a.mp4', contentType: 'video/mp4', size: 1 },
      { id: 'a1', type: 'AUDIO', fileName: 'a.mp3', contentType: 'audio/mpeg', size: 1 },
    ] }));
    expect(el.querySelector('img')?.getAttribute('src')).toBe('/api/v1/public/portal/media/i1');
    expect(el.querySelector('video source')?.getAttribute('src')).toContain('/media/v1');
    expect(el.querySelector('audio source')?.getAttribute('src')).toContain('/media/a1');
  });

  it('embeds only addresses from accepted video services and shows the live badge', () => {
    const ok = render(post({ liveNow: true, embedUrl: 'https://www.youtube-nocookie.com/embed/abc123' }));
    expect(ok.querySelector('iframe')).not.toBeNull();
    expect(ok.textContent).toContain('Live now');
    TestBed.resetTestingModule();
    const bad = render(post({ embedUrl: 'https://evil.example/embed/x' }));
    expect(bad.querySelector('iframe')).toBeNull();
  });
});

describe('PortalList', () => {
  it('lists published news without needing a sign-in', async () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])] });
    const f = TestBed.createComponent(PortalList);
    f.componentRef.setInput('kind', 'news');
    f.detectChanges();
    await Promise.resolve();
    TestBed.inject(HttpTestingController).expectOne('/api/v1/public/portal/announcements').flush({ success: true, data: [post({ kind: 'ANNOUNCEMENT', title: 'Sunday service moved' })], timestamp: '' });
    f.detectChanges();
    expect((f.nativeElement as HTMLElement).textContent).toContain('Sunday service moved');
  });
});

describe('PortalAdmin', () => {
  it('pages posts ten at a time and offers publish for drafts', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]),
      { provide: AuthService, useValue: { hasPermission: () => true } }] });
    const f = TestBed.createComponent(PortalAdmin);
    f.detectChanges();
    const req = TestBed.inject(HttpTestingController).expectOne(r => r.url === '/api/v1/portal/posts');
    expect(req.request.params.get('size')).toBe('10');
    expect(req.request.params.get('kind')).toBe('ANNOUNCEMENT');
    req.flush({ success: true, data: { items: [post({ kind: 'ANNOUNCEMENT', status: 'DRAFT', title: 'Draft note' })], page: 0, size: 10, totalItems: 1, totalPages: 1 }, timestamp: '' });
    f.detectChanges();
    const el = f.nativeElement as HTMLElement;
    expect(el.textContent).toContain('Draft note');
    expect(el.querySelectorAll('button[aria-haspopup=menu]').length).toBe(1);
  });
});

describe('PortalPostCard files and events', () => {
  it('shows attached files as downloads and the event date and place', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient()] });
    const f = TestBed.createComponent(PortalPostCard);
    f.componentRef.setInput('post', post({ kind: 'EVENT', eventAt: '2027-01-10T09:00:00Z', location: 'Main hall',
      media: [{ id: 'f1', type: 'FILE', fileName: 'programme.pdf', contentType: 'application/pdf', size: 2048 }] }));
    f.detectChanges();
    const el = f.nativeElement as HTMLElement;
    const link = el.querySelector('a[download]');
    expect(link?.getAttribute('href')).toBe('/api/v1/public/portal/media/f1');
    expect(link?.textContent).toContain('programme.pdf');
    expect(el.textContent).toContain('Main hall');
  });
});

describe('PortalAdmin proposals', () => {
  const labels = (perms: string[], p: Partial<PortalPost>) => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]),
      { provide: AuthService, useValue: { hasPermission: (x: string) => perms.includes(x) } }] });
    const f = TestBed.createComponent(PortalAdmin);
    f.detectChanges();
    const c = f.componentInstance as unknown as { actions(p: PortalPost): { label: string; hidden?: boolean }[]; tabs: [string, string][] };
    return { shown: c.actions(post(p)).filter(a => !a.hidden).map(a => a.label), tabs: c.tabs.map(t => t[1]) };
  };

  it('lets a leader edit and send a draft for review, but not publish', () => {
    const r = labels(['PORTAL_PROPOSE'], { status: 'DRAFT' });
    expect(r.shown).toEqual(['Edit and add media', 'Send for review']);
    expect(r.tabs).not.toContain('Activity events');
  });

  it('locks a leader out of a post that is waiting for review', () => {
    expect(labels(['PORTAL_PROPOSE'], { status: 'PENDING' }).shown).toEqual(['View']);
  });

  it('lets a reviewer publish or send back a pending post', () => {
    const r = labels(['PORTAL_MANAGE', 'PORTAL_PROPOSE'], { status: 'PENDING' });
    expect(r.shown).toEqual(expect.arrayContaining(['Publish', 'Send back with a reason', 'Archive']));
    expect(r.shown).not.toContain('Send for review');
    expect(r.tabs).toContain('Awaiting review');
  });
});

describe('PortalSearch', () => {
  it('searches the archive as the visitor types and filters, and shows the matches', async () => {
    vi.useFakeTimers();
    try {
      TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])] });
      const f = TestBed.createComponent(PortalSearch);
      f.detectChanges();
      const http = TestBed.inject(HttpTestingController);
      http.expectOne('/api/v1/public/portal/search/years').flush({ success: true, data: [2026, 2025], timestamp: '' });
      const first = http.expectOne(r => r.url === '/api/v1/public/portal/search');
      expect(first.request.params.has('q')).toBe(false);
      first.flush({ success: true, data: { items: [post({ title: 'Old harvest' })], page: 0, size: 10, totalItems: 1, totalPages: 1 }, timestamp: '' });
      f.detectChanges();
      const el = f.nativeElement as HTMLElement;
      expect(el.textContent).toContain('Old harvest');
      const box = el.querySelector('#ps-q') as HTMLInputElement;
      box.value = 'harvest'; box.dispatchEvent(new Event('input'));
      await vi.advanceTimersByTimeAsync(299);
      http.expectNone(r => r.url === '/api/v1/public/portal/search');
      await vi.advanceTimersByTimeAsync(2);
      const typed = http.expectOne(r => r.url === '/api/v1/public/portal/search');
      expect(typed.request.params.get('q')).toBe('harvest');
      typed.flush({ success: true, data: { items: [], page: 0, size: 10, totalItems: 0, totalPages: 0 }, timestamp: '' });
      f.detectChanges();
      expect(el.textContent).toContain('Nothing matches your search.');
    } finally { vi.useRealTimers(); }
  });
});

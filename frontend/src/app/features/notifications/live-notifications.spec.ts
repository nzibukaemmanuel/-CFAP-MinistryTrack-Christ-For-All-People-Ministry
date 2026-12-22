import { notificationLink } from './notifications.api';
import { parseSse } from './live-notifications';

describe('live notifications', () => {
  it('splits a stream into events and keeps an unfinished one for later', () => {
    const r = parseSse('event: ready\ndata: ok\n\n: keep-alive\n\nevent: notification\ndata: {"title":"New event: Conference"}\n\nevent: noti');
    expect(r.events.map(e => e.name)).toEqual(['ready', 'notification']);
    expect(JSON.parse(r.events[1].data).title).toBe('New event: Conference');
    expect(r.rest).toBe('event: noti');
  });

  it('sends people from a portal notification to the matching public page', () => {
    const n = (type: string) => ({ id: '1', type, title: 't', read: false, createdAt: '', entityType: 'PORTAL_POST', entityId: 'x' });
    expect(notificationLink(n('PORTAL_EVENT'))).toEqual(['/events']);
    expect(notificationLink(n('PORTAL_LIVE'))).toEqual(['/gallery']);
    expect(notificationLink(n('PORTAL_ANNOUNCEMENT'))).toEqual(['/news']);
  });
});

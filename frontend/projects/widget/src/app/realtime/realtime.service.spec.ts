import { describe, expect, it } from 'vitest';
import { widgetSocketUrl } from './realtime.service';

describe('widgetSocketUrl', () => {
  it('uses ws on plain http and wss on https, on the same host', () => {
    expect(widgetSocketUrl({ protocol: 'http:', host: 'widget.localhost:4302' })).toBe(
      'ws://widget.localhost:4302/ws/widget',
    );
    expect(widgetSocketUrl({ protocol: 'https:', host: 'widget.relay.cl' })).toBe(
      'wss://widget.relay.cl/ws/widget',
    );
  });

  it('never carries the visitor token in the URL', () => {
    expect(widgetSocketUrl({ protocol: 'https:', host: 'widget.relay.cl' })).not.toContain('token');
  });
});

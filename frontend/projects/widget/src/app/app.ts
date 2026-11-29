import { ChangeDetectionStrategy, Component, HostListener, OnInit, inject } from '@angular/core';
import { ChatView } from './chat/chat-view';
import { WidgetStore } from './chat/widget-store';
import { HostBridge } from './core/host-bridge';
import { parsePublicKey } from './core/public-key';
import { StartScreen } from './start/start-screen';

@Component({
  selector: 'rl-widget',
  imports: [StartScreen, ChatView],
  templateUrl: './app.html',
  styleUrl: './app.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class App implements OnInit {
  protected readonly store = inject(WidgetStore);
  protected readonly bridge = inject(HostBridge);

  /** The first letter of the store's name, for the mark next to it. */
  protected initialOf(name: string): string {
    return Array.from(name.trim())[0]?.toLocaleUpperCase('es') ?? '';
  }

  ngOnInit(): void {
    // The loader learns that the widget is ready once the first screen is decided, whatever it is.
    void this.store.boot(parsePublicKey(location.pathname)).finally(() => this.bridge.ready());
  }

  @HostListener('document:visibilitychange')
  onVisibilityChange(): void {
    this.store.onVisibilityChange();
  }
}

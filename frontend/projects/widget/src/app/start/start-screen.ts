import {
  ChangeDetectionStrategy,
  Component,
  ElementRef,
  Injector,
  afterNextRender,
  effect,
  inject,
  signal,
} from '@angular/core';
import { WidgetStore } from '../chat/widget-store';
import { HostBridge } from '../core/host-bridge';
import { MESSAGE_MAX_LENGTH, StartField, StartForm, emptyStartForm } from '../core/validation';

@Component({
  selector: 'rl-start-screen',
  templateUrl: './start-screen.html',
  styleUrl: './start-screen.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class StartScreen {
  protected readonly store = inject(WidgetStore);
  protected readonly maxLength = MESSAGE_MAX_LENGTH;
  protected readonly form = signal<StartForm>(emptyStartForm(this.store.channel()));
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly bridge = inject(HostBridge);
  private readonly injector = inject(Injector);
  private focusedOnOpen = false;

  constructor() {
    // The first time the panel is open, the first field gets the focus. Later openings leave the focus alone.
    effect(() => {
      if (this.bridge.open() && !this.focusedOnOpen) {
        this.focusedOnOpen = true;
        afterNextRender(
          () => this.host.nativeElement.querySelector<HTMLElement>('input, textarea')?.focus(),
          { injector: this.injector },
        );
      }
    });
  }

  protected update(field: StartField, event: Event): void {
    const value = (event.target as HTMLInputElement | HTMLTextAreaElement).value;
    this.form.update((current) => ({ ...current, [field]: value }));
  }

  protected selectTeam(teamId: string): void {
    this.store.selectTeam(teamId);
  }

  protected submit(event: Event): void {
    event.preventDefault();
    // The area is the store's selection; the form's own teamId is only the initial value.
    const form = { ...this.form(), teamId: this.store.selectedTeamId() };
    void this.store.start(form).then(() => {
      if (Object.keys(this.store.startErrors()).length > 0) {
        this.focusFirstInvalid();
      }
    });
  }

  private focusFirstInvalid(): void {
    afterNextRender(
      () => this.host.nativeElement.querySelector<HTMLElement>('[aria-invalid="true"]')?.focus(),
      { injector: this.injector },
    );
  }
}

import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  OnInit,
  computed,
  inject,
  input,
  output,
  signal,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { finalize } from 'rxjs';
import { Assignee } from '../api/models';
import { PanelApi } from '../api/panel-api';
import { fieldErrorsOf } from '../api/problem';
import { RlAlert, RlAvatar, RlButton, RlDialog } from '@relay/shared';
import { initialsOf } from '../ui/initials';
import { assigneeRoleLabel } from './inbox-rules';
import { InboxStore } from './inbox.store';

export type ReassignMode = 'assign' | 'reassign';

const LOAD_ERROR_MESSAGE = 'No pudimos cargar a las personas disponibles. Inténtalo de nuevo.';
const SAVE_ERROR_MESSAGE = 'No pudimos asignar la conversación. Inténtalo de nuevo.';

/**
 * Chooses the member a conversation goes to. It closes on success, and also when the server
 * reports a conflict or a missing conversation: the store has already shown that in the view.
 */
@Component({
  selector: 'rl-reassign-dialog',
  imports: [RlDialog, RlAlert, RlAvatar, RlButton],
  templateUrl: './reassign-dialog.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ReassignDialog implements OnInit {
  readonly conversationId = input.required<string>();
  readonly mode = input<ReassignMode>('reassign');
  readonly closed = output<void>();

  private readonly api = inject(PanelApi);
  private readonly store = inject(InboxStore);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly title = computed(() =>
    this.mode() === 'assign' ? 'Asignar conversación' : 'Reasignar conversación',
  );
  protected readonly roleLabel = assigneeRoleLabel;
  protected readonly initialsOf = initialsOf;
  protected readonly loadStatus = signal<'loading' | 'ready' | 'error'>('loading');
  protected readonly loadError = LOAD_ERROR_MESSAGE;
  protected readonly assignees = signal<readonly Assignee[]>([]);
  protected readonly selected = signal<string | null>(null);
  protected readonly submitting = signal(false);
  protected readonly formError = signal<string | null>(null);

  ngOnInit(): void {
    this.load();
  }

  protected load(): void {
    this.loadStatus.set('loading');
    this.selected.set(null);
    this.api
      .assignees(this.conversationId())
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (assignees) => {
          this.assignees.set(assignees);
          this.loadStatus.set('ready');
        },
        error: () => this.loadStatus.set('error'),
      });
  }

  protected choose(memberId: string): void {
    this.selected.set(memberId);
  }

  protected submit(): void {
    const memberId = this.selected();
    if (memberId === null || this.submitting()) {
      return;
    }

    this.formError.set(null);
    this.submitting.set(true);
    this.store
      .reassign(this.conversationId(), memberId)
      .pipe(
        finalize(() => this.submitting.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        complete: () => this.closed.emit(),
        error: (error: unknown) =>
          this.formError.set(fieldErrorsOf(error, ['memberId']).memberId ?? SAVE_ERROR_MESSAGE),
      });
  }
}

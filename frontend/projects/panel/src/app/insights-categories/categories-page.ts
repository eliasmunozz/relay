import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { LucidePlus } from '@lucide/angular';
import { finalize, forkJoin } from 'rxjs';
import { RlAlert, RlButton, RlConfirmDialog, RlGrid, RlPage, RlPageNav } from '@relay/shared';
import { PanelApi } from '../api/panel-api';
import { InsightCategory } from '../api/models';
import { statusOf } from '../api/problem';
import { SettingsNav } from '../settings/settings-nav';
import { CategoryDialog } from './category-dialog';

/** The dialog opens empty to create (category null) or with the category to edit. */
interface DialogRequest {
  readonly category: InsightCategory | null;
}

const OTHER_CATEGORY = 'Otro';
const LOAD_ERROR_MESSAGE = 'No pudimos cargar las categorías.';
const REFRESH_ERROR_MESSAGE = 'No pudimos actualizar la lista. Recarga la página.';
const DELETE_ERROR_MESSAGE = 'No pudimos eliminar. Inténtalo de nuevo.';
const GONE_MESSAGE = 'Esa categoría ya no existe. Actualizamos la lista.';

/** Puts a new category before "Otro", which the server keeps last; otherwise at the end. */
function withCreated(
  list: readonly InsightCategory[],
  created: InsightCategory,
): InsightCategory[] {
  const index = list.findIndex((item) => item.name === OTHER_CATEGORY);
  return index === -1
    ? [...list, created]
    : [...list.slice(0, index), created, ...list.slice(index)];
}

@Component({
  selector: 'rl-categories-page',
  imports: [
    RlAlert,
    RlButton,
    RlConfirmDialog,
    RlGrid,
    RlPage,
    RlPageNav,
    LucidePlus,
    SettingsNav,
    CategoryDialog,
  ],
  templateUrl: './categories-page.html',
  styleUrl: './categories-page.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class CategoriesPage {
  private readonly api = inject(PanelApi);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly categories = signal<InsightCategory[]>([]);
  /** True when AI is off for the organization: the categories are kept but nothing is analyzed. */
  protected readonly aiOff = signal(false);
  protected readonly loading = signal(true);
  protected readonly loadFailed = signal(false);
  protected readonly notice = signal<string | null>(null);
  protected readonly actionError = signal<string | null>(null);
  protected readonly dialog = signal<DialogRequest | null>(null);
  /** Category waiting for the delete confirmation. */
  protected readonly deleteTarget = signal<InsightCategory | null>(null);
  protected readonly deleteBusy = signal(false);

  protected readonly loadError = LOAD_ERROR_MESSAGE;

  constructor() {
    this.load();
  }

  protected load(): void {
    this.loading.set(true);
    this.loadFailed.set(false);
    forkJoin({
      categories: this.api.insightCategories(),
      status: this.api.insightsStatus(),
    })
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: ({ categories, status }) => {
          this.categories.set(categories);
          this.aiOff.set(!status.aiAvailable);
          this.loading.set(false);
        },
        error: () => {
          this.loading.set(false);
          this.loadFailed.set(true);
        },
      });
  }

  /** Reloads the list after a change, without the loading state. */
  private refresh(): void {
    this.api
      .insightCategories()
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (categories) => this.categories.set(categories),
        error: () => this.actionError.set(REFRESH_ERROR_MESSAGE),
      });
  }

  protected addCategory(): void {
    this.clearMessages();
    this.dialog.set({ category: null });
  }

  protected editCategory(category: InsightCategory): void {
    this.clearMessages();
    this.dialog.set({ category });
  }

  protected onSaved(request: DialogRequest, saved: InsightCategory): void {
    this.dialog.set(null);
    if (request.category === null) {
      this.categories.update((list) => withCreated(list, saved));
      this.notice.set('Categoría creada.');
    } else {
      this.categories.update((list) => list.map((item) => (item.id === saved.id ? saved : item)));
      this.notice.set('Categoría actualizada.');
    }
  }

  protected askDelete(category: InsightCategory): void {
    this.clearMessages();
    this.deleteTarget.set(category);
  }

  protected deleteMessage(category: InsightCategory): string {
    return `Las conversaciones ya clasificadas en «${category.name}» quedarán sin categoría. Las próximas se clasificarán con las que queden.`;
  }

  protected confirmDelete(): void {
    const category = this.deleteTarget();
    if (category === null || this.deleteBusy()) {
      return;
    }

    this.deleteBusy.set(true);
    this.api
      .deleteInsightCategory(category.id)
      .pipe(
        finalize(() => this.deleteBusy.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: () => {
          this.deleteTarget.set(null);
          this.categories.update((list) => list.filter((item) => item.id !== category.id));
          this.notice.set('Categoría eliminada.');
        },
        error: (error: unknown) => {
          this.deleteTarget.set(null);
          if (statusOf(error) === 404) {
            this.actionError.set(GONE_MESSAGE);
            this.refresh();
          } else {
            this.actionError.set(DELETE_ERROR_MESSAGE);
          }
        },
      });
  }

  private clearMessages(): void {
    this.notice.set(null);
    this.actionError.set(null);
  }
}

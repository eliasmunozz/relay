import { ChangeDetectionStrategy, Component, computed, inject, isDevMode } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import {
  LucideBot,
  LucideChartColumn,
  LucideChevronDown,
  LucideClock,
  LucideTags,
  LucideContact,
  LucideInbox,
  LucideKeyRound,
  LucideLayoutGrid,
  LucideLogOut,
  LucideNetwork,
  LucideSettings,
  LucideSparkles,
  LucideStore,
  LucideUsers,
} from '@lucide/angular';
import { RL_MENU, RlAvatar, RlNavFlyout, RlShell, RlShellTools } from '@relay/shared';
import { SessionState } from '../api/session-state';
import { canManageSettings } from '../settings/settings-rules';
import { initialsOf } from '../ui/initials';
import { roleLabel } from '../ui/labels';

/** Layout of the shell routes: the sidebar, the top bar tools every page shows, and the page. */
@Component({
  selector: 'rl-shell-layout',
  imports: [
    RouterLink,
    RouterLinkActive,
    RouterOutlet,
    RlShell,
    RlShellTools,
    RlNavFlyout,
    RlAvatar,
    RL_MENU,
    LucideBot,
    LucideChartColumn,
    LucideChevronDown,
    LucideClock,
    LucideTags,
    LucideContact,
    LucideInbox,
    LucideKeyRound,
    LucideLayoutGrid,
    LucideLogOut,
    LucideNetwork,
    LucideSparkles,
    LucideStore,
    LucideUsers,
  ],
  templateUrl: './shell-layout.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ShellLayout {
  private readonly session = inject(SessionState);

  protected readonly settingsIcon = LucideSettings;
  protected readonly devMode = isDevMode();

  protected readonly organizationName = computed(
    () => this.session.current()?.organizationName ?? '',
  );
  protected readonly canSwitchOrganization = computed(
    () => this.session.organizations().length > 1,
  );
  protected readonly userName = computed(() => this.session.user()?.name ?? '');
  protected readonly firstName = computed(() => this.userName().split(' ')[0] ?? '');
  protected readonly userEmail = computed(() => this.session.user()?.email ?? '');
  protected readonly userInitials = computed(() => initialsOf(this.userName()));
  protected readonly userRole = computed(() => {
    const role = this.session.role();
    return role ? roleLabel(role) : '';
  });

  /** Agents have no settings to manage, so the sidebar does not offer an empty page. */
  protected readonly managesSettings = computed(() => canManageSettings(this.session.role()));

  protected signOut(): void {
    void this.session.signOut();
  }
}

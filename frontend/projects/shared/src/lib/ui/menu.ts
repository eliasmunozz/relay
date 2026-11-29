import { CdkMenu, CdkMenuItem, CdkMenuTrigger } from '@angular/cdk/menu';
import { ConnectedPosition } from '@angular/cdk/overlay';
import { Directive, booleanAttribute, effect, inject, input } from '@angular/core';

const BELOW_START: ConnectedPosition[] = [
  { originX: 'start', originY: 'bottom', overlayX: 'start', overlayY: 'top', offsetY: 4 },
  { originX: 'start', originY: 'top', overlayX: 'start', overlayY: 'bottom', offsetY: -4 },
];

const BELOW_END: ConnectedPosition[] = [
  { originX: 'end', originY: 'bottom', overlayX: 'end', overlayY: 'top', offsetY: 4 },
  { originX: 'end', originY: 'top', overlayX: 'end', overlayY: 'bottom', offsetY: -4 },
];

/**
 * Opens a menu (`<ng-template #m><div rlMenu>…</div></ng-template>`) below the trigger: `[rlMenuTrigger]="m"`.
 * The CDK handles the keyboard (arrows, Home/End, typeahead), Escape and focus.
 */
@Directive({
  selector: '[rlMenuTrigger]',
  hostDirectives: [
    {
      directive: CdkMenuTrigger,
      inputs: ['cdkMenuTriggerFor: rlMenuTrigger', 'cdkMenuTriggerData: rlMenuTriggerData'],
      outputs: ['cdkMenuOpened: rlMenuOpened', 'cdkMenuClosed: rlMenuClosed'],
    },
  ],
})
export class RlMenuTrigger {
  readonly rlMenuAlign = input<'start' | 'end'>('start');
  private readonly trigger = inject(CdkMenuTrigger);

  constructor() {
    effect(() => {
      this.trigger.menuPosition = this.rlMenuAlign() === 'end' ? BELOW_END : BELOW_START;
    });
  }
}

@Directive({
  selector: '[rlMenu]',
  hostDirectives: [CdkMenu],
  host: { class: 'rl-menu' },
})
export class RlMenu {}

/** A menu entry; `(rlMenuItemTriggered)` runs on click, Enter or Space and closes the menu. */
@Directive({
  selector: '[rlMenuItem]',
  hostDirectives: [
    {
      directive: CdkMenuItem,
      inputs: ['cdkMenuItemDisabled: rlMenuItemDisabled'],
      outputs: ['cdkMenuItemTriggered: rlMenuItemTriggered'],
    },
  ],
  host: { class: 'rl-menu-item', '[class.is-danger]': 'danger()' },
})
export class RlMenuItem {
  readonly danger = input(false, { alias: 'rlMenuItemDanger', transform: booleanAttribute });
}

export const RL_MENU = [RlMenuTrigger, RlMenu, RlMenuItem] as const;

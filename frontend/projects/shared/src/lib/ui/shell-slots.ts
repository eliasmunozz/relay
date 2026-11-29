import { InjectionToken, Signal, TemplateRef } from '@angular/core';

/** What a shell lends its pages' top bar: the drawer button (start) and the tools on the right (end). */
export interface RlShellSlots {
  readonly start: Signal<TemplateRef<unknown> | undefined>;
  readonly end: Signal<TemplateRef<unknown> | undefined>;
}

export const RL_SHELL = new InjectionToken<RlShellSlots>('RL_SHELL');

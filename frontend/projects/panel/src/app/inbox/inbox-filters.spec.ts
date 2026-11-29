import { Type } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { PanelApi } from '../api/panel-api';
import { RealtimeClient } from '../api/realtime';
import { oneCompanyStructure } from '../testing/structure-fixtures';
import { AreaFilter } from './area-filter';
import { InboxStore } from './inbox.store';
import { SiteFilter } from './site-filter';

describe('inbox filters', () => {
  let store: InboxStore;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        // The store is real; only the server is replaced, and the structure is set directly.
        { provide: PanelApi, useValue: {} },
        { provide: RealtimeClient, useValue: {} },
      ],
    });
    store = TestBed.inject(InboxStore);
    store.structure.set(oneCompanyStructure());
  });

  afterEach(() => TestBed.resetTestingModule());

  function open<T>(fixture: ComponentFixture<T>): HTMLElement[] {
    (fixture.nativeElement as HTMLElement).querySelector('button')?.click();
    fixture.detectChanges();
    return Array.from(
      document.querySelectorAll<HTMLElement>('.cdk-overlay-container [role="menuitemradio"]'),
    );
  }

  function render<T>(component: Type<T>): ComponentFixture<T> {
    const fixture = TestBed.createComponent(component);
    fixture.detectChanges();
    return fixture;
  }

  it('lists all areas and each area, with the chosen one checked', () => {
    const fixture = render(AreaFilter);
    const items = open(fixture);

    expect(items.map((item) => item.textContent?.trim())).toEqual(['Todas las áreas', 'Ventas', 'Soporte']);
    expect(items.map((item) => item.getAttribute('aria-checked'))).toEqual(['true', 'false', 'false']);
  });

  it('filters by the chosen area and names it on the button', () => {
    const fixture = render(AreaFilter);
    open(fixture)[2].click();
    fixture.detectChanges();

    expect(store.areaId()).not.toBeNull();
    expect(store.teamsById()[store.areaId() ?? '']?.name).toBe('Soporte');
    expect(fixture.nativeElement.querySelector('button').getAttribute('aria-label')).toBe(
      'Filtrar por área: Soporte',
    );
  });

  it('lists the sites with what waits in each and filters by one', () => {
    const fixture = render(SiteFilter);
    const items = open(fixture);
    const names = items.map((item) => item.firstChild?.textContent?.trim());

    expect(names[0]).toBe('Todos los sitios');
    expect(items.length).toBe(1 + store.companies().flatMap((company) => company.sites).length);

    items[1].click();
    fixture.detectChanges();
    expect(store.selectedSiteId()).toBe(store.companies()[0].sites[0].id);
  });
});

import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { sessionExpiredInterceptor } from '../api/session-expired.interceptor';
import { CompanySchedule, StructureView } from '../api/models';
import { oneCompanyStructure, twoCompanyStructure } from '../testing/structure-fixtures';
import { norteSchedule, surSchedule } from '../testing/schedule-fixtures';
import { SchedulePage } from './schedule-page';

const NORTE_SCHEDULE_URL = '/api/panel/companies/co-norte/schedule';
const SOPORTE_HOURS_URL = '/api/panel/teams/t-soporte/hours';

describe('SchedulePage', () => {
  let fixture: ComponentFixture<SchedulePage>;
  let http: HttpTestingController;
  let element: HTMLElement;

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [SchedulePage],
      providers: [
        provideRouter([]),
        provideHttpClient(withInterceptors([sessionExpiredInterceptor])),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  function render(structure: StructureView, schedule: CompanySchedule = norteSchedule()): void {
    fixture = TestBed.createComponent(SchedulePage);
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
    http.expectOne('/api/panel/structure').flush(structure);
    fixture.detectChanges();
    http.expectOne(NORTE_SCHEDULE_URL).flush(schedule);
    fixture.detectChanges();
  }

  function field<T extends HTMLElement>(selector: string): T {
    const node = element.querySelector<T>(selector);
    if (!node) {
      throw new Error(`Missing ${selector}`);
    }
    return node;
  }

  function buttonIn(scope: ParentNode, label: string): HTMLButtonElement {
    const found = Array.from(scope.querySelectorAll<HTMLButtonElement>('button')).find(
      (button) => button.textContent?.trim() === label,
    );
    if (!found) {
      throw new Error(`Missing button ${label}`);
    }
    return found;
  }

  function area(name: string): HTMLElement {
    const found = Array.from(element.querySelectorAll<HTMLElement>('article.area')).find(
      (node) => node.querySelector('h3')?.textContent?.trim() === name,
    );
    if (!found) {
      throw new Error(`Missing area ${name}`);
    }
    return found;
  }

  function dayOf(scope: HTMLElement, name: string): HTMLElement {
    const found = Array.from(scope.querySelectorAll<HTMLElement>('fieldset.day')).find(
      (node) => node.querySelector('legend')?.textContent?.trim() === name,
    );
    if (!found) {
      throw new Error(`Missing day ${name}`);
    }
    return found;
  }

  /** The time inputs of a day, in row order: inicio, término for each range. */
  function timesOf(scope: HTMLElement, name: string): HTMLInputElement[] {
    return Array.from(dayOf(scope, name).querySelectorAll<HTMLInputElement>('input[type="time"]'));
  }

  /** Dialogs render in the CDK overlay, outside the page. */
  function confirmButton(): HTMLButtonElement {
    const found = document.querySelector<HTMLButtonElement>(
      '.cdk-overlay-container [data-confirm]',
    );
    if (!found) {
      throw new Error('Missing confirm button');
    }
    return found;
  }

  function setValue(input: HTMLInputElement | HTMLSelectElement, value: string): void {
    input.value = value;
    input.dispatchEvent(new Event(input instanceof HTMLSelectElement ? 'change' : 'input'));
    fixture.detectChanges();
  }

  function openEditor(name: string): HTMLElement {
    buttonIn(area(name), 'Editar horario').click();
    fixture.detectChanges();
    return area(name);
  }

  function saveArea(name: string): void {
    buttonIn(area(name), 'Guardar horario').click();
    fixture.detectChanges();
  }

  function holidayNames(): string[] {
    return Array.from(
      element.querySelectorAll<HTMLElement>('tbody td[data-label="Nombre"]'),
      (node) => (node.textContent ?? '').trim(),
    );
  }

  it('shows one company without the selector, its zone, its areas and its holidays', () => {
    render(oneCompanyStructure());

    expect(element.querySelector('#schedule-company')).toBeNull();
    expect(field<HTMLSelectElement>('#schedule-time-zone').value).toBe('America/Santiago');
    expect(area('Soporte').textContent).toContain('Lunes');
    expect(area('Soporte').textContent).toContain('09:00 – 13:00, 15:00 – 19:00');
    expect(area('Soporte').textContent).toContain('Sábado');
    expect(area('Ventas').textContent).toContain('Atiende siempre');
    expect(holidayNames()).toEqual(['Fiestas Patrias', 'Navidad']);
    expect(element.textContent).toContain('18 de septiembre de 2026');
  });

  it('shows the companies when there are several and loads the schedule of the one picked', () => {
    render(twoCompanyStructure());

    const selector = field<HTMLSelectElement>('#schedule-company');
    expect(Array.from(selector.options, (option) => option.value)).toEqual(['co-norte', 'co-sur']);

    setValue(selector, 'co-sur');
    http.expectOne('/api/panel/companies/co-sur/schedule').flush(surSchedule());
    fixture.detectChanges();

    expect(field<HTMLSelectElement>('#schedule-time-zone').value).toBe('America/Montevideo');
    expect(area('Logística').textContent).toContain('Atiende siempre');
    expect(holidayNames()).toEqual([]);
  });

  it('saves the time zone and shows the server message when it is not in the list', () => {
    render(oneCompanyStructure());

    setValue(field<HTMLSelectElement>('#schedule-time-zone'), 'UTC');
    buttonIn(element, 'Guardar zona horaria').click();

    const saved = http.expectOne({ method: 'PUT', url: '/api/panel/companies/co-norte/time-zone' });
    expect(saved.request.body).toEqual({ timeZone: 'UTC' });
    saved.flush({ timeZone: 'UTC' });
    fixture.detectChanges();
    expect(element.querySelector('rl-alert[data-tone="success"]')?.textContent).toContain(
      'Guardamos la zona horaria.',
    );

    buttonIn(element, 'Guardar zona horaria').click();
    http
      .expectOne({ method: 'PUT', url: '/api/panel/companies/co-norte/time-zone' })
      .flush(
        { errors: { timeZone: 'Elige una zona horaria de la lista.' } },
        { status: 400, statusText: 'Bad Request' },
      );
    fixture.detectChanges();
    expect(element.querySelector('#schedule-time-zone-error')?.textContent).toContain(
      'Elige una zona horaria de la lista.',
    );
  });

  it('edits the ranges of an area and sends them as "HH:mm", sorted', () => {
    render(oneCompanyStructure());

    const editor = openEditor('Soporte');
    expect(timesOf(editor, 'Lunes').map((input) => input.value)).toEqual([
      '09:00',
      '13:00',
      '15:00',
      '19:00',
    ]);

    buttonIn(dayOf(editor, 'Martes'), 'Agregar tramo').click();
    fixture.detectChanges();
    const [opens, closes] = timesOf(editor, 'Martes');
    setValue(opens, '08:30');
    setValue(closes, '10:00');

    saveArea('Soporte');
    const request = http.expectOne({ method: 'PUT', url: SOPORTE_HOURS_URL });
    expect(request.request.body).toEqual({
      ranges: [
        { weekday: 1, opens: '09:00', closes: '13:00' },
        { weekday: 1, opens: '15:00', closes: '19:00' },
        { weekday: 2, opens: '08:30', closes: '10:00' },
        { weekday: 6, opens: '10:00', closes: '14:00' },
      ],
    });
    request.flush([
      { weekday: 1, opens: '09:00:00', closes: '13:00:00' },
      { weekday: 1, opens: '15:00:00', closes: '19:00:00' },
      { weekday: 2, opens: '08:30:00', closes: '10:00:00' },
      { weekday: 6, opens: '10:00:00', closes: '14:00:00' },
    ]);
    fixture.detectChanges();

    expect(element.querySelector('rl-alert[data-tone="success"]')?.textContent).toContain(
      'Guardamos el horario de Soporte.',
    );
    expect(area('Soporte').querySelector('button.rl-btn-primary')).toBeNull();
    const tuesday = Array.from(area('Soporte').querySelectorAll<HTMLElement>('li.week-day')).find(
      (item) => item.querySelector('.day-name')?.textContent === 'Martes',
    );
    expect(tuesday?.querySelector('.day-times')?.textContent).toBe('08:30 – 10:00');
  });

  it('does not send a range that closes before it opens and says so next to the area', () => {
    render(oneCompanyStructure());

    const editor = openEditor('Soporte');
    setValue(timesOf(editor, 'Lunes')[1], '08:00');
    saveArea('Soporte');

    http.expectNone(SOPORTE_HOURS_URL);
    expect(area('Soporte').querySelector('[role="alert"]')?.textContent).toContain(
      'La hora de término debe ser posterior a la de inicio.',
    );
    expect(area('Ventas').querySelector('[role="alert"]')).toBeNull();
  });

  it('shows the server message for the ranges next to the area that failed', () => {
    render(oneCompanyStructure());

    openEditor('Soporte');
    saveArea('Soporte');
    http
      .expectOne(SOPORTE_HOURS_URL)
      .flush(
        { errors: { ranges: 'Los tramos de un mismo día no pueden cruzarse.' } },
        { status: 400, statusText: 'Bad Request' },
      );
    fixture.detectChanges();

    expect(area('Soporte').querySelector('[role="alert"]')?.textContent).toContain(
      'Los tramos de un mismo día no pueden cruzarse.',
    );
    expect(area('Ventas').querySelector('[role="alert"]')).toBeNull();
  });

  it('clears the ranges with "Atiende siempre" and saves an empty list', () => {
    render(oneCompanyStructure());

    const editor = openEditor('Soporte');
    buttonIn(editor, 'Atiende siempre').click();
    fixture.detectChanges();
    expect(editor.querySelectorAll('input[type="time"]')).toHaveLength(0);

    saveArea('Soporte');
    const request = http.expectOne({ method: 'PUT', url: SOPORTE_HOURS_URL });
    expect(request.request.body).toEqual({ ranges: [] });
    request.flush([]);
    fixture.detectChanges();

    expect(area('Soporte').textContent).toContain('Atiende siempre');
  });

  it('copies Monday to the workdays and leaves the weekend alone', () => {
    render(oneCompanyStructure());

    const editor = openEditor('Ventas');
    buttonIn(dayOf(editor, 'Lunes'), 'Agregar tramo').click();
    fixture.detectChanges();
    const [opens, closes] = timesOf(editor, 'Lunes');
    setValue(opens, '09:00');
    setValue(closes, '12:00');

    buttonIn(editor, 'Copiar el lunes a los días hábiles').click();
    fixture.detectChanges();
    saveArea('Ventas');

    const request = http.expectOne({ method: 'PUT', url: '/api/panel/teams/t-ventas/hours' });
    expect(request.request.body.ranges).toEqual(
      [1, 2, 3, 4, 5].map((weekday) => ({
        weekday,
        opens: '09:00',
        closes: '12:00',
      })),
    );
    request.flush(request.request.body.ranges);
  });

  it('checks the holiday form before sending and shows the server message for a repeated day', () => {
    render(oneCompanyStructure());

    buttonIn(element, 'Agregar feriado').click();
    fixture.detectChanges();
    http.expectNone({ method: 'POST', url: '/api/panel/companies/co-norte/holidays' });
    expect(element.querySelector('#holiday-day-error')?.textContent).toContain('Elige el día.');
    expect(element.querySelector('#holiday-name-error')?.textContent).toContain(
      'Escribe el nombre del feriado.',
    );

    setValue(field<HTMLInputElement>('#holiday-day'), '2026-09-18');
    setValue(field<HTMLInputElement>('#holiday-name'), 'Otro día');
    buttonIn(element, 'Agregar feriado').click();
    http
      .expectOne({ method: 'POST', url: '/api/panel/companies/co-norte/holidays' })
      .flush(
        { errors: { day: 'Ya hay un feriado ese día.' } },
        { status: 400, statusText: 'Bad Request' },
      );
    fixture.detectChanges();

    expect(element.querySelector('#holiday-day-error')?.textContent).toContain(
      'Ya hay un feriado ese día.',
    );
  });

  it('adds a holiday in its place by date and clears the form', () => {
    render(oneCompanyStructure());

    setValue(field<HTMLInputElement>('#holiday-day'), '2026-10-12');
    setValue(field<HTMLInputElement>('#holiday-name'), 'Día de la Raza');
    buttonIn(element, 'Agregar feriado').click();

    const request = http.expectOne({
      method: 'POST',
      url: '/api/panel/companies/co-norte/holidays',
    });
    expect(request.request.body).toEqual({ day: '2026-10-12', name: 'Día de la Raza' });
    request.flush({ id: 'hol-3', day: '2026-10-12', name: 'Día de la Raza' });
    fixture.detectChanges();

    expect(holidayNames()).toEqual(['Fiestas Patrias', 'Día de la Raza', 'Navidad']);
    expect(element.querySelector('rl-alert[data-tone="success"]')?.textContent).toContain(
      'Agregamos el feriado.',
    );
    expect(field<HTMLInputElement>('#holiday-name').value).toBe('');
  });

  it('deletes a holiday only after confirming it', () => {
    render(oneCompanyStructure());

    field<HTMLButtonElement>('button[aria-label="Quitar el feriado Navidad"]').click();
    fixture.detectChanges();
    http.expectNone({ method: 'DELETE', url: '/api/panel/holidays/hol-2' });
    expect(element.querySelector('rl-confirm-dialog')).not.toBeNull();

    confirmButton().click();
    http.expectOne({ method: 'DELETE', url: '/api/panel/holidays/hol-2' }).flush(null, {
      status: 204,
      statusText: 'No Content',
    });
    fixture.detectChanges();

    expect(holidayNames()).toEqual(['Fiestas Patrias']);
    expect(element.querySelector('rl-alert[data-tone="success"]')?.textContent).toContain(
      'Eliminamos el feriado.',
    );
  });

  it('shows a retry when the schedule cannot load and loads it again', () => {
    fixture = TestBed.createComponent(SchedulePage);
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
    http.expectOne('/api/panel/structure').flush(oneCompanyStructure());
    fixture.detectChanges();
    http
      .expectOne(NORTE_SCHEDULE_URL)
      .flush(null, { status: 500, statusText: 'Internal Server Error' });
    fixture.detectChanges();

    expect(element.querySelector('rl-alert[data-tone="danger"]')?.textContent).toContain(
      'No pudimos cargar el horario.',
    );

    buttonIn(element, 'Reintentar').click();
    http.expectOne('/api/panel/structure').flush(oneCompanyStructure());
    http.expectOne(NORTE_SCHEDULE_URL).flush(norteSchedule());
    fixture.detectChanges();

    expect(area('Soporte')).toBeTruthy();
  });
});

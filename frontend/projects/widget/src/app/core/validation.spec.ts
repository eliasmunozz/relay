import { describe, expect, it } from 'vitest';
import { WidgetChannel } from '../api/models';
import { StartForm, emptyStartForm, toStartRequest, validateStart } from './validation';

const KEY = 'pk_abcdefghijklmnopqrstuvwxyz';

function channel(overrides: Partial<WidgetChannel> = {}): WidgetChannel {
  return {
    name: 'Tienda',
    welcomeMessage: '',
    nameField: 'REQUIRED',
    emailField: 'OPTIONAL',
    rutField: 'OPTIONAL',
    teams: [
      { id: 't-ventas', name: 'Ventas', status: 'AVAILABLE', assistantName: null },
      { id: 't-postventa', name: 'Postventa', status: 'CLOSED', assistantName: null },
    ],
    ...overrides,
  };
}

function form(overrides: Partial<StartForm> = {}): StartForm {
  return { teamId: 't-ventas', name: 'Camila', email: '', rut: '', message: 'Hola', ...overrides };
}

describe('start form validation', () => {
  it('accepts a complete form', () => {
    expect(
      validateStart(form({ email: 'camila@correo.cl', rut: '11.111.111-1' }), channel()),
    ).toEqual({});
  });

  it('reports the required fields and the area choice', () => {
    const errors = validateStart(form({ teamId: '', name: ' ', message: '  ' }), channel());

    expect(errors).toEqual({
      teamId: 'Elige un área.',
      name: 'Escribe tu nombre.',
      message: 'Escribe un mensaje.',
    });
  });

  it('requires an email only when the field is REQUIRED, and checks its shape when filled', () => {
    expect(validateStart(form(), channel({ emailField: 'REQUIRED' })).email).toBe(
      'Escribe tu correo.',
    );
    expect(validateStart(form(), channel()).email).toBeUndefined();
    expect(validateStart(form({ email: 'camila@' }), channel()).email).toBe(
      'Escribe un correo válido.',
    );
  });

  it('checks the RUT when it is filled and ignores it when hidden', () => {
    expect(validateStart(form({ rut: '11.111.111-2' }), channel()).rut).toMatch(/^Revisa el RUT/);
    expect(
      validateStart(form({ rut: '11.111.111-2' }), channel({ rutField: 'HIDDEN' })).rut,
    ).toBeUndefined();
    expect(validateStart(form(), channel({ rutField: 'REQUIRED' })).rut).toBe('Escribe tu RUT.');
  });

  it('limits the message to 4000 characters', () => {
    const errors = validateStart(form({ message: 'a'.repeat(4001) }), channel());

    expect(errors.message).toBe('Usa como máximo 4000 caracteres.');
  });

  it('preselects the only team', () => {
    expect(
      emptyStartForm(
        channel({
          teams: [{ id: 't-solo', name: 'Solo', status: 'AVAILABLE', assistantName: null }],
        }),
      ).teamId,
    ).toBe('t-solo');
    expect(emptyStartForm(channel()).teamId).toBe('');
  });

  it('builds the request without hidden fields and with the normalized RUT', () => {
    const request = toStartRequest(
      form({ email: '', rut: '11.111.111-1', name: 'Camila' }),
      channel({ emailField: 'HIDDEN' }),
      KEY,
    );

    expect(request).toEqual({
      publicKey: KEY,
      teamId: 't-ventas',
      name: 'Camila',
      rut: '11111111-1',
      message: 'Hola',
    });
  });
});

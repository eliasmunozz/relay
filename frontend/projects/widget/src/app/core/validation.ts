import { StartConversationRequest, WidgetChannel } from '../api/models';
import { normalizeRut } from './rut';

/** Same limit as the server. */
export const MESSAGE_MAX_LENGTH = 4000;

export const START_FIELDS = ['teamId', 'name', 'email', 'rut', 'message'] as const;
export type StartField = (typeof START_FIELDS)[number];
export type StartForm = Record<StartField, string>;
export type StartErrors = Partial<Record<StartField, string>>;

const EMAIL_SHAPE = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

export function isValidEmail(value: string): boolean {
  return value.length <= 254 && EMAIL_SHAPE.test(value);
}

/** The start form before the visitor types: with a single area it is preselected. */
export function emptyStartForm(channel: WidgetChannel | null): StartForm {
  return {
    teamId: channel?.teams.length === 1 ? channel.teams[0].id : '',
    name: '',
    email: '',
    rut: '',
    message: '',
  };
}

/** Mirrors the server checks so the visitor sees them before sending; the server errors still win. */
export function validateStart(form: StartForm, channel: WidgetChannel): StartErrors {
  const errors: StartErrors = {};

  if (!channel.teams.some((team) => team.id === form.teamId)) {
    errors.teamId = 'Elige un área.';
  }

  const name = form.name.trim();
  if (channel.nameField === 'REQUIRED' && name === '') {
    errors.name = 'Escribe tu nombre.';
  }

  const email = form.email.trim();
  if (channel.emailField === 'REQUIRED' && email === '') {
    errors.email = 'Escribe tu correo.';
  } else if (channel.emailField !== 'HIDDEN' && email !== '' && !isValidEmail(email)) {
    errors.email = 'Escribe un correo válido.';
  }

  const rut = form.rut.trim();
  if (channel.rutField === 'REQUIRED' && rut === '') {
    errors.rut = 'Escribe tu RUT.';
  } else if (channel.rutField !== 'HIDDEN' && rut !== '' && normalizeRut(rut) === null) {
    errors.rut = 'Revisa el RUT. Por ejemplo: 11.111.111-1.';
  }

  const message = form.message.trim();
  if (message === '') {
    errors.message = 'Escribe un mensaje.';
  } else if (message.length > MESSAGE_MAX_LENGTH) {
    errors.message = `Usa como máximo ${MESSAGE_MAX_LENGTH} caracteres.`;
  }

  return errors;
}

/** The request body. Hidden fields are left out; the RUT goes in its normalized form. */
export function toStartRequest(
  form: StartForm,
  channel: WidgetChannel,
  publicKey: string,
): StartConversationRequest {
  const request: StartConversationRequest = {
    publicKey,
    teamId: form.teamId,
    message: form.message.trim(),
  };
  const name = form.name.trim();
  if (channel.nameField !== 'HIDDEN' && name !== '') {
    request.name = name;
  }
  const email = form.email.trim();
  if (channel.emailField !== 'HIDDEN' && email !== '') {
    request.email = email;
  }
  const rut = normalizeRut(form.rut);
  if (channel.rutField !== 'HIDDEN' && rut !== null) {
    request.rut = rut;
  }
  return request;
}

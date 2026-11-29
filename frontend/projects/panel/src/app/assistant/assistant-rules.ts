import { ValidationErrors } from '@angular/forms';
import {
  AiUnavailableReason,
  AssistantHandoff,
  AssistantInput,
  AssistantMode,
  AssistantTestMessage,
} from '../api/models';

export const ASSISTANT_NAME_MAX_LENGTH = 40;
export const INSTRUCTIONS_MAX_LENGTH = 4000;
export const KNOWLEDGE_MAX_LENGTH = 20000;
export const MAX_REPLIES_MIN = 1;
export const MAX_REPLIES_MAX = 30;
/** Longest text the owner can type in the test box, as the server accepts it. */
export const TEST_TEXT_MAX_LENGTH = 2000;
/** Turns the server takes in one test, the last one included. */
export const TEST_HISTORY_MAX = 20;

export const ASSISTANT_MODES: readonly AssistantMode[] = ['ALWAYS', 'OUTSIDE_HOURS', 'NO_AGENTS'];

export const ASSISTANT_MODE_LABELS: Readonly<Record<AssistantMode, string>> = {
  ALWAYS: 'Siempre',
  OUTSIDE_HOURS: 'Solo fuera de horario',
  NO_AGENTS: 'Fuera de horario o sin nadie conectado',
};

/** Why the assistant cannot answer now, as the owner reads it. */
export const AI_REASON_LABELS: Readonly<Record<AiUnavailableReason, string>> = {
  NOT_CONFIGURED: 'La IA no está configurada en el servidor.',
  DISABLED: 'La IA no está activada para tu organización. Pídela al equipo de Relay.',
  LIMIT_REACHED: 'Tu organización llegó a su tope mensual de IA. Se renueva a comienzo de mes.',
};

/** Fields the form checks on the client; the server checks the same limits and the rest. */
export type ClientField = 'name' | 'instructions' | 'knowledge' | 'maxReplies';

/** One line of the test transcript: a message, or the hand-off that ends the test. */
export type TestTurn =
  | {
      readonly kind: 'message';
      readonly role: AssistantTestMessage['role'];
      readonly name: string;
      readonly text: string;
    }
  | { readonly kind: 'handoff'; readonly text: string };

/** What the form holds, as the server expects it. Text fields are trimmed. */
export function buildAssistantInput(raw: {
  readonly enabled: boolean;
  readonly name: string;
  readonly instructions: string;
  readonly knowledge: string;
  readonly teamIds: readonly string[];
  readonly mode: AssistantMode;
  readonly maxReplies: number | null;
}): AssistantInput {
  return {
    enabled: raw.enabled,
    name: raw.name.trim(),
    instructions: raw.instructions.trim(),
    knowledge: raw.knowledge.trim(),
    teamIds: [...raw.teamIds],
    mode: raw.mode,
    maxReplies: Number(raw.maxReplies),
  };
}

/** The message under a field that the form itself rejects, or null while it is fine. */
export function clientMessage(field: ClientField, errors: ValidationErrors): string | null {
  switch (field) {
    case 'name':
      return errors['maxlength']
        ? `Usa como máximo ${ASSISTANT_NAME_MAX_LENGTH} caracteres.`
        : 'Escribe el nombre.';
    case 'instructions':
      return errors['maxlength'] ? 'Usa como máximo 4.000 caracteres.' : null;
    case 'knowledge':
      return errors['maxlength'] ? 'Usa como máximo 20.000 caracteres.' : null;
    case 'maxReplies':
      return `Elige entre ${MAX_REPLIES_MIN} y ${MAX_REPLIES_MAX} respuestas.`;
  }
}

/** The hand-off line of the test transcript. */
export function handoffLine(handoff: AssistantHandoff): string {
  const summary = handoff.summary?.trim();
  return `Derivaría a tu equipo: ${handoff.reason}${summary ? ` Resumen: ${summary}` : ''}`;
}

/**
 * The messages the test sends: the transcript so far, cut to what the server takes, then the new text.
 * Hand-offs are not messages and are left out.
 */
export function testMessagesOf(
  turns: readonly TestTurn[],
  visitorText: string,
): AssistantTestMessage[] {
  const history = turns.flatMap((turn): AssistantTestMessage[] =>
    turn.kind === 'message' ? [{ role: turn.role, text: turn.text }] : [],
  );
  return [...history.slice(-(TEST_HISTORY_MAX - 1)), { role: 'CONTACT', text: visitorText }];
}

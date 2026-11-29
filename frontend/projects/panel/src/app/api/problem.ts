import { HttpErrorResponse } from '@angular/common/http';
import { ProblemDetail } from './models';

/** The ProblemDetail body of a failed request, or an empty object when there is none. */
export function problemOf(error: unknown): ProblemDetail {
  if (error instanceof HttpErrorResponse && error.error && typeof error.error === 'object') {
    return error.error as ProblemDetail;
  }
  return {};
}

export function statusOf(error: unknown): number | null {
  return error instanceof HttpErrorResponse ? error.status : null;
}

/** Keeps only the server field errors for the given fields. */
export function fieldErrorsOf<F extends string>(
  error: unknown,
  fields: readonly F[],
): Partial<Record<F, string>> {
  const errors = problemOf(error).errors ?? {};
  const mapped: Partial<Record<F, string>> = {};
  for (const field of fields) {
    const message = errors[field];
    if (message) {
      mapped[field] = message;
    }
  }
  return mapped;
}

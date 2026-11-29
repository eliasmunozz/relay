import { HttpErrorResponse } from '@angular/common/http';
import { ProblemDetail } from './models';

/** Body of a failed HTTP call, or an empty object when the failure did not come from the server. */
export function problemOf(error: unknown): ProblemDetail {
  return error instanceof HttpErrorResponse && error.error ? (error.error as ProblemDetail) : {};
}

/** Status of a failed HTTP call, or null when the failure did not come from the server. */
export function statusOf(error: unknown): number | null {
  return error instanceof HttpErrorResponse ? error.status : null;
}

/** Picks the server messages for the given form fields out of a ProblemDetail. */
export function fieldErrorsOf<F extends string>(
  problem: ProblemDetail,
  fields: readonly F[],
): Partial<Record<F, string>> {
  const result: Partial<Record<F, string>> = {};
  for (const field of fields) {
    const message = problem.errors?.[field];
    if (message) {
      result[field] = message;
    }
  }
  return result;
}

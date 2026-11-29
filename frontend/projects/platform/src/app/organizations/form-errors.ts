import { AbstractControl, ValidationErrors } from '@angular/forms';

/**
 * The message to show under a field: the server message when there is one, otherwise the client
 * message once the control was touched and is invalid.
 */
export function visibleFieldError(
  control: AbstractControl | null,
  serverError: string | undefined,
  clientMessage: (errors: ValidationErrors) => string,
): string | null {
  if (serverError) {
    return serverError;
  }
  if (!control?.touched || control.valid) {
    return null;
  }
  return clientMessage(control.errors ?? {});
}

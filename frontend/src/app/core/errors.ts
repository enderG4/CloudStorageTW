import { HttpErrorResponse } from '@angular/common/http';

export function apiErrorMessage(error: unknown): string {
  if (error instanceof HttpErrorResponse) {
    if (error.status === 0) {
      return 'Serverul nu este disponibil.';
    }
    if (typeof error.error?.message === 'string') {
      return error.error.message;
    }
    return `Eroare ${error.status}.`;
  }
  if (error instanceof Error) {
    return error.message;
  }
  return 'A apărut o eroare.';
}

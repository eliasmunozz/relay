import { HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { VisitorSession } from '../core/visitor-session';
import { WIDGET_API } from './widget-api';

export const VISITOR_TOKEN_HEADER = 'X-Visitor-Token';

/** Sends the visitor token in a header on every widget call. It never goes in a URL. */
export const visitorTokenInterceptor: HttpInterceptorFn = (req, next) => {
  if (!req.url.startsWith(`${WIDGET_API}/`)) {
    return next(req);
  }
  const token = inject(VisitorSession).token();
  return next(token === null ? req : req.clone({ setHeaders: { [VISITOR_TOKEN_HEADER]: token } }));
};

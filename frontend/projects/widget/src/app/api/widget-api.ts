import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import {
  StartConversationRequest,
  StartedConversation,
  VisitorConversation,
  VisitorMessage,
  WidgetChannel,
} from './models';

/** Prefix of every widget call; the visitor token header is added to these by the interceptor. */
export const WIDGET_API = '/api/widget';

@Injectable({ providedIn: 'root' })
export class WidgetApi {
  private readonly http = inject(HttpClient);

  channel(publicKey: string): Observable<WidgetChannel> {
    return this.http.get<WidgetChannel>(`${WIDGET_API}/channels/${encodeURIComponent(publicKey)}`);
  }

  start(request: StartConversationRequest): Observable<StartedConversation> {
    return this.http.post<StartedConversation>(`${WIDGET_API}/conversations`, request);
  }

  conversations(): Observable<VisitorConversation[]> {
    return this.http.get<VisitorConversation[]>(`${WIDGET_API}/conversations`);
  }

  /** All messages, or only the ones after the given id (catch-up after a reconnect). */
  messages(conversationId: string, after?: string): Observable<VisitorMessage[]> {
    const params: Record<string, string> = after === undefined ? {} : { after };
    return this.http.get<VisitorMessage[]>(
      `${WIDGET_API}/conversations/${conversationId}/messages`,
      {
        params,
      },
    );
  }

  postMessage(conversationId: string, body: string): Observable<VisitorMessage> {
    return this.http.post<VisitorMessage>(
      `${WIDGET_API}/conversations/${conversationId}/messages`,
      {
        body,
      },
    );
  }

  markRead(conversationId: string, messageId: string): Observable<void> {
    return this.http.post<void>(`${WIDGET_API}/conversations/${conversationId}/read`, {
      messageId,
    });
  }

  /** Asks for a person while the assistant attends. Answers 204 also when there is nothing to hand off. */
  requestPerson(conversationId: string): Observable<void> {
    return this.http.post<void>(`${WIDGET_API}/conversations/${conversationId}/handoff`, null);
  }
}

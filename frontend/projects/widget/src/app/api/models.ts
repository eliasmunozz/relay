/** AI: the site's assistant answers; it moves to WAITING when it hands off to a person. */
export type ConversationStatus = 'WAITING' | 'AI' | 'ASSIGNED' | 'CLOSED';
export type SenderType = 'CONTACT' | 'MEMBER' | 'AI' | 'SYSTEM';
export type FieldMode = 'REQUIRED' | 'OPTIONAL' | 'HIDDEN';
/** AVAILABLE: in hours and someone attends it; NO_AGENTS: in hours, nobody connected; CLOSED: out of hours or holiday. */
export type TeamAvailability = 'AVAILABLE' | 'NO_AGENTS' | 'CLOSED';

export interface WidgetTeam {
  id: string;
  name: string;
  /** Read when the widget loads and again while the panel is open (see AVAILABILITY_REFRESH_MS). */
  status: TeamAvailability;
  /** The assistant's name when it would take a conversation of this area right now; null otherwise. */
  assistantName: string | null;
}

export interface WidgetChannel {
  name: string;
  welcomeMessage: string;
  nameField: FieldMode;
  emailField: FieldMode;
  rutField: FieldMode;
  /** In order; with one team the area choice is skipped. */
  teams: WidgetTeam[];
}

export interface VisitorConversation {
  id: string;
  teamId: string;
  teamName: string;
  status: ConversationStatus;
  createdAt: string;
  /** Members' messages the visitor has not read yet. */
  unread: number;
}

export interface VisitorMessage {
  id: string;
  conversationId: string;
  senderType: SenderType;
  senderName: string | null;
  /** Plain text, untrusted: rendered only with interpolation. */
  body: string;
  createdAt: string;
}

export interface StartedConversation {
  /** Null when the visitor already had a token. */
  token: string | null;
  conversation: VisitorConversation;
  messages: VisitorMessage[];
}

export interface StartConversationRequest {
  publicKey: string;
  teamId: string;
  name?: string;
  email?: string;
  rut?: string;
  message: string;
}

export interface VisitorRealtimeEvent {
  /** typing: the assistant is writing a reply (status AI, message null). */
  type: 'message' | 'conversation' | 'typing';
  message: VisitorMessage | null;
  status: ConversationStatus;
}

/** RFC 9457 body returned by the server on errors. */
export interface ProblemDetail {
  title?: string;
  status?: number;
  detail?: string;
  errors?: Record<string, string>;
}

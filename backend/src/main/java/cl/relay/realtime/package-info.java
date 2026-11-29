/**
 * Real time over STOMP: the panel's socket on the panel host (session cookie) and the widget's on the widget host
 * (visitor token in the CONNECT frame). Clients only subscribe; everything they send goes through the REST APIs.
 */
@org.springframework.modulith.ApplicationModule(displayName = "Realtime")
package cl.relay.realtime;

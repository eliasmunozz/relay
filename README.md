# Relay

Plataforma de atención al cliente para tiendas online, pensada como SaaS multitenant. Una tienda pega una línea de
código en su sitio y sus clientes pueden chatear con el equipo de ventas, despachos o postventa. Un asistente con IA
responde primero y deriva a una persona cuando hace falta. Las organizaciones pueden tener varias empresas, sitios y
áreas, cada una con su equipo, sus permisos y su horario.

## Qué incluye

- **Widget de chat** (`widget.<dominio>`): un script de unos 5 KB que dibuja el botón y abre el chat en un iframe
  aislado. Funciona en el sitio de cualquier tienda, pero solo en los dominios que la organización autorizó.
- **Panel** (`app.<dominio>`): bandeja compartida con cola por área, tomar y derivar conversaciones, mensajes en tiempo
  real, contactos, equipo con roles y accesos por área o sitio, horarios, categorías y reportes.
- **Asistente IA** (relAI): responde en el chat con las instrucciones y el conocimiento de cada sitio. Si no sabe, o si
  el cliente lo pide, deja la conversación en la cola de personas con un resumen.
- **Reportes con IA:** cada conversación cerrada se clasifica (categoría, tema, productos, sentimiento, si se
  resolvió) y el panel muestra gráficos por periodo, sitio y área, más un informe redactado por el modelo.
- **Plataforma** (`plataforma.<dominio>`): alta y suspensión de organizaciones, usuarios, y activación de la IA con un
  tope mensual de tokens por organización.

## Stack

| Parte | Tecnología |
|---|---|
| Backend | Java 25, Spring Boot 4, Spring Modulith, Spring Security, Spring Session JDBC |
| Tiempo real | WebSocket + STOMP de Spring |
| Base de datos | PostgreSQL 18 con row level security, migraciones con Flyway |
| Frontend | Angular (workspace pnpm): panel, plataforma, widget y una librería compartida; loader del widget en TypeScript sin framework |
| IA | API de Claude por HTTP (`RestClient`, sin SDK), con salida estructurada y herramientas |
| Build | Un solo jar: Maven instala Node y pnpm con versiones fijas y compila Angular dentro |

## Decisiones de diseño

- **Aislamiento entre organizaciones en la base de datos.** Cada tabla con `organization_id` tiene RLS y su política en
  la misma migración. La app se conecta con un rol sin superusuario ni `BYPASSRLS`. El tenant se fija al tomar cada
  conexión y en cada mensaje STOMP que toca la base, no solo al conectar.
- **El widget vive en otro host que el panel.** Un XSS dentro del iframe no alcanza la cookie del panel. Cada canal
  tiene su propia CSP `frame-ancestors` con los dominios de sus sitios, y el loader y el iframe validan el origen en
  cada `postMessage`.
- **El token del visitante nunca va en una URL.** Viaja en las cabeceras del `CONNECT` de STOMP y cada suscripción se
  autoriza en el servidor. El `Origin` del WebSocket se valida para evitar el secuestro de WebSockets entre sitios.
- **Seguridad por host.** Una `SecurityFilterChain` y una CSP con nonce para el panel, el widget y la plataforma,
  todas cerradas por defecto. CSRF en todo lo que modifica, rol y membresía releídos en cada petición, límite de
  intentos por IP, bloqueo temporal de cuentas y revocación de sesiones al cambiar la contraseña.
- **El texto del visitante no es de confianza.** Nunca se renderiza como HTML y nunca entra en las instrucciones del
  modelo. Si la API de la IA falla o tarda, la conversación pasa a una persona.
- **La IA es opcional.** Sin `RELAY_AI_API_KEY` queda apagada y todo lo demás funciona. Los tests usan un cliente
  falso, así que ninguno llama a la API real.
- **Monolito modular.** Un módulo de Spring Modulith por área (`conversations`, `members`, `structure`, `schedule`,
  `assistant`, `insights`, `realtime`...), con los límites verificados en tests.

## Probarlo

Solo necesita Docker:

```bash
docker compose up --build
```

La primera compilación tarda unos minutos. Después:

| Qué | URL | Usuario / contraseña |
|---|---|---|
| Tienda de ejemplo con el chat | http://tienda.localhost:8091/andes.html | — |
| Panel (propietaria) | http://app.localhost:8090 | `catalina@andesoutdoor.test` / `demo-relay-2026` |
| Panel (ejecutiva de ventas) | http://app.localhost:8090 | `javiera@andesoutdoor.test` / `demo-relay-2026` |
| Plataforma | http://plataforma.localhost:8090 | `admin@relay.local` / `relay-dev-1234` |
| Correos enviados | http://localhost:8026 | — |

Para ver el chat en vivo, abre la tienda en una ventana de incógnito y el panel en otra, escribe desde la tienda y
toma la conversación en la bandeja.

Para probar el asistente IA, pasa una clave de la API de Claude y actívala para la organización desde la plataforma:

```bash
RELAY_AI_API_KEY=<tu clave> docker compose up --build
```

## Desarrollo

```bash
cd backend
./mvnw -DskipFrontend verify   # tests del backend y límites de módulos; necesita Postgres
./mvnw package -DskipTests     # jar completo con las apps Angular
```

La CI (`.github/workflows/ci.yml`) corre los tests del backend contra un Postgres 18 y los del frontend.

## Licencia

El código está bajo la [licencia MIT](LICENSE).

package cl.relay.devdata.internal;

import cl.relay.devdata.internal.DemoScript.Handoff;
import cl.relay.devdata.internal.DemoScript.Insight;
import cl.relay.devdata.internal.DemoScript.Line;
import cl.relay.devdata.internal.DemoScript.Outcome;
import cl.relay.devdata.internal.DemoScript.Speaker;
import cl.relay.tenancy.TenantContext;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Writes the example organizations: Andes Outdoor (the full store, with its AI assistant and analysis), Café Origen (one
 * area) and Librería Antigua (suspended). Each one is skipped when its slug already exists, so running it again changes
 * nothing; {@code reset} deletes those three organizations first (and only them). Tenant rows are written with the
 * organization bound, so row level security applies as in the app. Nothing here calls the AI API.
 */
class DemoDataSeeder {

    static final String ANDES = "andes-outdoor";
    static final String CAFE = "cafe-origen";
    static final String LIBRERIA = "libreria-antigua";
    static final String ANDES_ONLINE_KEY = "pk_demo_andes_outdoor_online";
    static final String ANDES_OUTLET_KEY = "pk_demo_andes_outdoor_outlet";
    static final String CAFE_KEY = "pk_demo_cafe_origen_online";

    /** The name the assistant writes under; each message keeps the name it had when it was written. */
    static final String ASSISTANT_NAME = "relAI";

    /** The assistant's farewell when it hands a conversation to the team. */
    private static final String FAREWELL =
            "Te paso con una persona del equipo para seguir ayudándote. Te responderán aquí mismo.";

    /** The test store of the local environment, allowed to embed every demo channel. */
    private static final String TEST_STORE = "http://tienda.localhost:8091";

    private static final ZoneId SANTIAGO = ZoneId.of("America/Santiago");

    /** Chilean holidays; only the ones still ahead are written. */
    private static final Map<LocalDate, String> HOLIDAYS = Map.ofEntries(
            Map.entry(LocalDate.of(2026, 10, 31), "Día de las Iglesias Evangélicas y Protestantes"),
            Map.entry(LocalDate.of(2026, 11, 1), "Día de Todos los Santos"),
            Map.entry(LocalDate.of(2026, 12, 8), "Inmaculada Concepción"),
            Map.entry(LocalDate.of(2026, 12, 25), "Navidad"),
            Map.entry(LocalDate.of(2027, 1, 1), "Año Nuevo"),
            Map.entry(LocalDate.of(2027, 3, 26), "Viernes Santo"),
            Map.entry(LocalDate.of(2027, 3, 27), "Sábado Santo"),
            Map.entry(LocalDate.of(2027, 5, 1), "Día del Trabajo"),
            Map.entry(LocalDate.of(2027, 5, 21), "Día de las Glorias Navales"),
            Map.entry(LocalDate.of(2027, 6, 29), "San Pedro y San Pablo"),
            Map.entry(LocalDate.of(2027, 7, 16), "Día de la Virgen del Carmen"));

    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);

    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final String passwordHash;
    private final SecureRandom random = new SecureRandom();

    /** @param passwordHash the encoded password every demo user gets */
    DemoDataSeeder(JdbcClient jdbc, TransactionTemplate tx, Clock clock, String passwordHash) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.clock = clock;
        this.passwordHash = passwordHash;
    }

    void seed(boolean reset) {
        if (reset) {
            for (String slug : List.of(ANDES, CAFE, LIBRERIA)) {
                organizationId(slug).ifPresent(this::delete);
            }
        }
        List<String> created = new ArrayList<>();
        if (organizationId(ANDES).isEmpty()) {
            seedAndesOutdoor();
            created.add("Andes Outdoor");
        }
        if (organizationId(CAFE).isEmpty()) {
            seedCafeOrigen();
            created.add("Café Origen");
        }
        if (organizationId(LIBRERIA).isEmpty()) {
            seedLibreriaAntigua();
            created.add("Librería Antigua");
        }
        if (created.isEmpty()) {
            log.info("Demo data already present; set relay.dev.seed.reset=true to write it again");
        } else {
            log.info("Demo data written: {}", String.join(", ", created));
        }
    }

    // ---- Organizations ----

    private void seedAndesOutdoor() {
        UUID org = createOrganization("Andes Outdoor", ANDES, "ACTIVE", 120);
        inTenant(org, () -> {
            UUID company = insertCompany(org, "Andes Outdoor SpA");
            UUID online = insertSite(org, company, "Tienda online", TEST_STORE);
            UUID outlet = insertSite(org, company, "Outlet", "https://outlet.andesoutdoor.test");
            insertSite(org, company, "Ventas mayoristas", null);
            UUID ventas = insertTeam(org, company, "Ventas");
            UUID postventa = insertTeam(org, company, "Postventa");
            UUID despachos = insertTeam(org, company, "Despachos");

            Map<String, UUID> members = new HashMap<>();
            UUID owner = insertMember(org, "Catalina Rojas", "catalina@andesoutdoor.test", "OWNER", "ACTIVE");
            members.put("Catalina Rojas", owner);
            members.put(
                    "Matías Fuentes",
                    insertMember(org, "Matías Fuentes", "matias@andesoutdoor.test", "ADMIN", "ACTIVE"));
            UUID javiera = insertMember(org, "Javiera Soto", "javiera@andesoutdoor.test", "AGENT", "ACTIVE");
            UUID benjamin = insertMember(org, "Benjamín Muñoz", "benjamin@andesoutdoor.test", "AGENT", "ACTIVE");
            UUID fernanda = insertMember(org, "Fernanda Díaz", "fernanda@andesoutdoor.test", "AGENT", "ACTIVE");
            UUID tomas = insertMember(org, "Tomás Herrera", "tomas@andesoutdoor.test", "AGENT", "ACTIVE");
            UUID rodrigo = insertMember(org, "Rodrigo Pizarro", "rodrigo@andesoutdoor.test", "AGENT", "DISABLED");
            members.put("Javiera Soto", javiera);
            members.put("Benjamín Muñoz", benjamin);
            members.put("Fernanda Díaz", fernanda);
            members.put("Tomás Herrera", tomas);
            insertAccess(org, javiera, ventas, null);
            insertAccess(org, benjamin, ventas, null);
            insertAccess(org, benjamin, despachos, null);
            insertAccess(org, fernanda, postventa, null);
            insertAccess(org, tomas, postventa, outlet);
            insertAccess(org, rodrigo, ventas, null);
            insertInvitation(org, "sofia.lagos@andesoutdoor.test", "AGENT", owner);

            // Ventas every day, Postventa on weekdays and Saturday mornings, Despachos on weekdays with a lunch break
            for (int day = 1; day <= 7; day++) {
                insertHours(org, ventas, day, "09:00", "21:00");
            }
            for (int day = 1; day <= 5; day++) {
                insertHours(org, postventa, day, "09:00", "18:00");
                insertHours(org, despachos, day, "09:00", "13:00");
                insertHours(org, despachos, day, "14:00", "18:00");
            }
            insertHours(org, postventa, DayOfWeek.SATURDAY.getValue(), "10:00", "14:00");
            insertHolidays(org, company);

            UUID onlineChannel = insertChannel(
                    org,
                    online,
                    "Andes Outdoor",
                    ANDES_ONLINE_KEY,
                    "¡Hola! Somos el equipo de Andes Outdoor. Cuéntanos en qué te ayudamos.",
                    "REQUIRED",
                    "REQUIRED",
                    "OPTIONAL",
                    List.of(ventas, postventa, despachos));
            UUID outletChannel = insertChannel(
                    org,
                    outlet,
                    "Andes Outlet",
                    ANDES_OUTLET_KEY,
                    "Hola, bienvenido al Outlet de Andes Outdoor. ¿En qué te ayudamos?",
                    "OPTIONAL",
                    "OPTIONAL",
                    "HIDDEN",
                    List.of(ventas, postventa));

            // The AI part: its settings, the assistant of the online store and the categories of the analysis
            insertAiSettings(org);
            insertAssistant(org, online);
            Map<String, UUID> categories = insertCategories(org);

            Map<String, Place> places = Map.of(
                    "Tienda online", new Place(online, onlineChannel),
                    "Outlet", new Place(outlet, outletChannel));
            Map<String, UUID> teams = Map.of("Ventas", ventas, "Postventa", postventa, "Despachos", despachos);
            List<DemoScript> scripts = DemoConversations.andesOutdoor();
            insertConversations(org, scripts, places, teams, members, categories);
            insertAiUsage(org, (int)
                    scripts.stream().filter(script -> script.insight() != null).count());
            insertReport(org, owner);
        });
    }

    private void seedCafeOrigen() {
        UUID org = createOrganization("Café Origen", CAFE, "ACTIVE", 45);
        inTenant(org, () -> {
            UUID company = insertCompany(org, "Café Origen Ltda.");
            UUID site = insertSite(org, company, "Tienda online", TEST_STORE);
            UUID team = insertTeam(org, company, "Atención");
            UUID owner = insertMember(org, "Pablo Contreras", "pablo@cafeorigen.test", "OWNER", "ACTIVE");
            UUID channel = insertChannel(
                    org,
                    site,
                    "Café Origen",
                    CAFE_KEY,
                    "Hola, somos Café Origen. Escríbenos y te respondemos a la brevedad.",
                    "OPTIONAL",
                    "REQUIRED",
                    "HIDDEN",
                    List.of(team));
            insertConversations(
                    org,
                    DemoConversations.cafeOrigen(),
                    Map.of("Tienda online", new Place(site, channel)),
                    Map.of("Atención", team),
                    Map.of("Pablo Contreras", owner),
                    Map.of());
        });
    }

    private void seedLibreriaAntigua() {
        UUID org = createOrganization("Librería Antigua", LIBRERIA, "SUSPENDED", 200);
        inTenant(org, () -> {
            UUID company = insertCompany(org, "Librería Antigua");
            insertSite(org, company, "Tienda online", "https://libreriaantigua.test");
            insertTeam(org, company, "Atención");
            insertMember(org, "Elena Morales", "elena@libreriaantigua.test", "OWNER", "ACTIVE");
        });
    }

    // ---- Conversations ----

    private record Place(UUID site, UUID channel) {}

    /** A message as it will be written: its sender, the assistant's name when it is one, the text and the instant. */
    private record Written(
            String senderType,
            @Nullable UUID member,
            @Nullable String label,
            String body,
            Instant at) {}

    private void insertConversations(
            UUID org,
            List<DemoScript> scripts,
            Map<String, Place> places,
            Map<String, UUID> teams,
            Map<String, UUID> members,
            Map<String, UUID> categories) {
        Map<String, UUID> contacts = new HashMap<>();
        Instant now = clock.instant();
        for (DemoScript script : scripts) {
            Place place = require(places, script.site(), "site");
            UUID team = require(teams, script.team(), "area");
            UUID agent = script.agent() == null ? null : require(members, script.agent(), "member");
            boolean unattended = script.outcome() == Outcome.WAITING || script.outcome() == Outcome.AI;
            if ((agent == null) != unattended) {
                throw new IllegalStateException(
                        "Only a waiting or an AI conversation has no member: " + script.contactName());
            }
            boolean memberWrote = script.lines().stream().anyMatch(line -> line.speaker() == Speaker.MEMBER);
            if (script.outcome() == Outcome.AI && (memberWrote || script.handoff() != null)) {
                throw new IllegalStateException(
                        "An AI conversation has no member line and no hand-off: " + script.contactName());
            }
            UUID contact = contacts.computeIfAbsent(
                    script.email() == null ? "name:" + script.contactName() : script.email(),
                    key -> insertContact(org, script, now));
            insertConversation(org, script, place, team, contact, agent, categories, now);
        }
    }

    private void insertConversation(
            UUID org,
            DemoScript script,
            Place place,
            UUID team,
            UUID contact,
            @Nullable UUID agent,
            Map<String, UUID> categories,
            Instant now) {
        Instant start = now.minus(Duration.ofMinutes(script.startedMinutesAgo()));
        UUID conversation = uuidAt(start);
        List<Written> written = messages(script, start, agent);
        // A closed conversation ends with its closing note; the others with their last message
        Instant last = written.getLast().at();
        if (last.isAfter(now)) {
            throw new IllegalStateException("A demo conversation ends in the future: " + script.contactName());
        }
        boolean closed = script.outcome() == Outcome.CLOSED;
        if (script.insight() != null && !closed) {
            throw new IllegalStateException("Only a closed conversation has an insight: " + script.contactName());
        }

        jdbc.sql("""
                        INSERT INTO conversation (id, organization_id, channel_id, site_id, team_id, contact_id, status,
                                                  assigned_member_id, last_message_at, created_at, closed_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """)
                .params(
                        conversation,
                        org,
                        place.channel(),
                        place.site(),
                        team,
                        contact,
                        script.outcome().name(),
                        agent,
                        ts(last),
                        ts(start),
                        closed ? ts(last) : null)
                .update();

        UUID lastMessage = null;
        UUID lastContact = null;
        UUID lastReply = null;
        UUID lastMember = null;
        for (Written message : written) {
            UUID id = insertMessage(
                    org,
                    conversation,
                    message.senderType(),
                    message.member(),
                    message.label(),
                    message.body(),
                    message.at());
            lastMessage = id;
            if (message.senderType().equals("CONTACT")) {
                lastContact = id;
            } else if (message.senderType().equals("MEMBER")) {
                lastMember = id;
                lastReply = id;
            } else if (message.senderType().equals("AI")) {
                lastReply = id;
            }
        }

        // Read pointers: the queue and the assistant's conversations are unread by the member, the closed ones were
        // read, an assigned one up to the member's last reply; the visitor has read up to the last reply
        UUID agentRead = switch (script.outcome()) {
            case WAITING, AI -> null;
            case CLOSED -> lastMessage;
            case ASSIGNED -> script.unread() ? lastMember : lastMessage;
        };
        UUID contactRead = lastReply == null ? lastContact : lastReply;
        jdbc.sql("UPDATE conversation SET agent_last_read_id = ?, contact_last_read_id = ? WHERE id = ?")
                .params(agentRead, contactRead, conversation)
                .update();

        if (script.insight() != null) {
            insertInsight(org, conversation, script.insight(), categories, lastMessage, last, now);
        }
    }

    /**
     * What the conversation says, in order: the lines, the assistant's hand-off, the note of the member who took it and
     * the closing note. Every message gets its own instant, increasing, so the ids sort like the time.
     */
    private static List<Written> messages(DemoScript script, Instant start, @Nullable UUID agent) {
        List<Line> lines = script.lines();
        String agentName = script.agent();
        Handoff handoff = script.handoff();
        int handoffAt = handoff == null ? -1 : handoffIndex(script);
        List<Written> written = new ArrayList<>();
        boolean taken = false;
        for (int i = 0; i < lines.size(); i++) {
            Line line = lines.get(i);
            Instant at = start.plus(Duration.ofMinutes(line.minute()));
            if (line.speaker() == Speaker.MEMBER && !taken) {
                // The member took it just before answering
                written.add(
                        new Written("SYSTEM", null, null, agentName + " tomó la conversación.", at.minusSeconds(20)));
                taken = true;
            }
            written.add(
                    switch (line.speaker()) {
                        case CONTACT -> new Written("CONTACT", null, null, line.body(), at);
                        case MEMBER -> new Written("MEMBER", agent, null, line.body(), at);
                        case AI -> new Written("AI", null, ASSISTANT_NAME, line.body(), at);
                    });
            if (handoff != null && i == handoffAt) {
                written.add(new Written("AI", null, ASSISTANT_NAME, FAREWELL, at.plusSeconds(5)));
                written.add(new Written("SYSTEM", null, null, handoffNote(handoff), at.plusSeconds(6)));
            }
        }
        if (script.outcome() == Outcome.CLOSED) {
            Instant closedAt = written.getLast().at().plusSeconds(60);
            written.add(new Written("SYSTEM", null, null, "Conversación cerrada por " + agentName + ".", closedAt));
        }
        for (int i = 1; i < written.size(); i++) {
            if (!written.get(i).at().isAfter(written.get(i - 1).at())) {
                throw new IllegalStateException(
                        "The messages of a demo conversation are out of order: " + script.contactName());
            }
        }
        return written;
    }

    /**
     * Index of the line after which the assistant hands the conversation over: the last assistant line before the first
     * member line, or the last line when no member wrote.
     */
    private static int handoffIndex(DemoScript script) {
        List<Line> lines = script.lines();
        int firstMember = lines.size();
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).speaker() == Speaker.MEMBER) {
                firstMember = i;
                break;
            }
        }
        int index = firstMember - 1;
        if (firstMember < lines.size()) {
            while (index >= 0 && lines.get(index).speaker() != Speaker.AI) {
                index--;
            }
        }
        if (index < 0 || lines.subList(0, index + 1).stream().noneMatch(line -> line.speaker() == Speaker.AI)) {
            throw new IllegalStateException("A hand-off needs an assistant line before it: " + script.contactName());
        }
        return index;
    }

    /** The note the app writes when the assistant hands a conversation over. */
    private static String handoffNote(Handoff handoff) {
        return "La IA derivó la conversación. Motivo: " + handoff.reason()
                + (handoff.summary() == null ? "" : " Resumen: " + handoff.summary());
    }

    private void insertInsight(
            UUID org,
            UUID conversation,
            Insight insight,
            Map<String, UUID> categories,
            @Nullable UUID analyzed,
            Instant closedAt,
            Instant now) {
        UUID category = require(categories, insight.category(), "insight category");
        // The analysis runs ten minutes after the conversation closed, never in the future
        Instant analyzedAt = closedAt.plus(Duration.ofMinutes(10));
        if (analyzedAt.isAfter(now)) {
            analyzedAt = now;
        }
        jdbc.sql("""
                        INSERT INTO conversation_insight (conversation_id, organization_id, category_id, topic, kind,
                                                          sentiment, resolved, products, summary, analyzed_message_id,
                                                          model, analyzed_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """)
                .params(
                        conversation,
                        org,
                        category,
                        insight.topic(),
                        insight.kind(),
                        insight.sentiment(),
                        insight.resolved(),
                        insight.products().toArray(String[]::new),
                        insight.summary(),
                        analyzed,
                        DemoAi.MODEL,
                        ts(analyzedAt))
                .update();
    }

    private UUID insertMessage(
            UUID org,
            UUID conversation,
            String senderType,
            @Nullable UUID member,
            @Nullable String label,
            String body,
            Instant at) {
        UUID id = uuidAt(at);
        jdbc.sql("""
                        INSERT INTO message (id, organization_id, conversation_id, sender_type, sender_member_id,
                                             sender_label, body, created_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                        """)
                .params(id, org, conversation, senderType, member, label, body, ts(at))
                .update();
        return id;
    }

    private UUID insertContact(UUID org, DemoScript script, Instant now) {
        Instant firstSeen = now.minus(Duration.ofMinutes(script.startedMinutesAgo() + 1L));
        String rut = script.rutNumber() == null ? null : script.rutNumber() + "-" + checkDigit(script.rutNumber());
        return jdbc.sql("""
                        INSERT INTO contact (organization_id, name, email, rut, created_at) VALUES (?, ?, ?, ?, ?)
                        RETURNING id
                        """)
                .params(org, script.contactName(), script.email(), rut, ts(firstSeen))
                .query(UUID.class)
                .single();
    }

    // ---- AI ----

    private void insertAiSettings(UUID org) {
        jdbc.sql("INSERT INTO ai_settings (organization_id, enabled, monthly_token_limit) VALUES (?, true, 2000000)")
                .param(org)
                .update();
    }

    /** The assistant of the online store: on for every conversation, with its instructions and knowledge. */
    private void insertAssistant(UUID org, UUID site) {
        jdbc.sql("""
                        INSERT INTO ai_assistant (organization_id, site_id, enabled, name, instructions, knowledge,
                                                  team_ids, mode, max_replies, updated_at)
                        VALUES (?, ?, true, ?, ?, ?, '{}', 'ALWAYS', 8, now())
                        """)
                .params(org, site, ASSISTANT_NAME, DemoAi.ASSISTANT_INSTRUCTIONS, DemoAi.ASSISTANT_KNOWLEDGE)
                .update();
    }

    private Map<String, UUID> insertCategories(UUID org) {
        Map<String, UUID> categories = new HashMap<>();
        for (DemoAi.Category category : DemoAi.CATEGORIES) {
            UUID id = jdbc.sql("""
                            INSERT INTO insight_category (organization_id, name, description) VALUES (?, ?, ?)
                            RETURNING id
                            """)
                    .params(org, category.name(), category.description())
                    .query(UUID.class)
                    .single();
            categories.put(category.name(), id);
        }
        return categories;
    }

    /**
     * The calls of the current month in Santiago, spread between its first day and now (or the last few minutes when the
     * month began less than a day ago).
     */
    private void insertAiUsage(UUID org, int classified) {
        Instant now = clock.instant();
        Instant monthStart = YearMonth.from(now.atZone(SANTIAGO))
                .atDay(1)
                .atStartOfDay(SANTIAGO)
                .toInstant();
        Instant from = monthStart;
        if (monthStart.isAfter(now.minus(Duration.ofDays(1)))) {
            from = now.minus(Duration.ofMinutes(10));
            if (from.isBefore(monthStart)) {
                from = monthStart;
            }
        }
        Instant to = now.minus(Duration.ofMinutes(1));
        List<DemoAi.Usage> usage = DemoAi.usage(classified);
        Duration step = Duration.ofMillis(Duration.between(from, to).toMillis() / (usage.size() + 1));
        for (int i = 0; i < usage.size(); i++) {
            DemoAi.Usage call = usage.get(i);
            Instant at = from.plus(step.multipliedBy(i + 1L));
            jdbc.sql("""
                            INSERT INTO ai_usage (id, organization_id, purpose, model, input_tokens, output_tokens,
                                                  created_at)
                            VALUES (?, ?, ?, ?, ?, ?, ?)
                            """)
                    .params(uuidAt(at), org, call.purpose(), DemoAi.MODEL, call.input(), call.output(), ts(at))
                    .update();
        }
    }

    /**
     * The report of the last 29 days up to yesterday, written yesterday by the owner. The counts are the conversations of
     * that period, and how many of them had an analysis.
     */
    private void insertReport(UUID org, UUID owner) {
        Instant now = clock.instant();
        LocalDate today = LocalDate.now(clock.withZone(SANTIAGO));
        LocalDate from = today.minusDays(29);
        LocalDate to = today.minusDays(1);
        Instant start = from.atStartOfDay(SANTIAGO).toInstant();
        Instant end = to.plusDays(1).atStartOfDay(SANTIAGO).toInstant();
        long conversations = jdbc.sql("SELECT count(*) FROM conversation WHERE created_at >= ? AND created_at < ?")
                .params(ts(start), ts(end))
                .query(Long.class)
                .single();
        long analyzed =
                jdbc.sql("""
                        SELECT count(*) FROM conversation c
                        JOIN conversation_insight i ON i.conversation_id = c.id
                        WHERE c.created_at >= ? AND c.created_at < ?
                        """).params(ts(start), ts(end)).query(Long.class).single();
        jdbc.sql("""
                        INSERT INTO insight_report (organization_id, period_from, period_to, scope_label, conversations,
                                                    analyzed, headline, findings, recommendations, model, created_by,
                                                    created_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?::jsonb, ?, ?, ?)
                        """)
                .params(
                        org,
                        from,
                        to,
                        DemoAi.REPORT_SCOPE,
                        (int) conversations,
                        (int) analyzed,
                        DemoAi.REPORT_HEADLINE,
                        DemoAi.findingsJson(),
                        DemoAi.recommendationsJson(),
                        DemoAi.MODEL,
                        owner,
                        ts(now.minus(Duration.ofDays(1))))
                .update();
    }

    // ---- Structure, team and hours ----

    private UUID createOrganization(String name, String slug, String status, int daysAgo) {
        Instant created = clock.instant().minus(Duration.ofDays(daysAgo));
        return tx.execute(transaction -> jdbc.sql("""
                        INSERT INTO organization (name, slug, status, created_at) VALUES (?, ?, ?, ?) RETURNING id
                        """)
                .params(name, slug, status, ts(created))
                .query(UUID.class)
                .single());
    }

    private UUID insertCompany(UUID org, String name) {
        return jdbc.sql("INSERT INTO company (organization_id, name, time_zone) VALUES (?, ?, ?) RETURNING id")
                .params(org, name, SANTIAGO.getId())
                .query(UUID.class)
                .single();
    }

    private UUID insertSite(UUID org, UUID company, String name, @Nullable String url) {
        return jdbc.sql("INSERT INTO site (organization_id, company_id, name, url) VALUES (?, ?, ?, ?) RETURNING id")
                .params(org, company, name, url)
                .query(UUID.class)
                .single();
    }

    private UUID insertTeam(UUID org, UUID company, String name) {
        return jdbc.sql("INSERT INTO team (organization_id, company_id, name) VALUES (?, ?, ?) RETURNING id")
                .params(org, company, name)
                .query(UUID.class)
                .single();
    }

    /** The user is shared when the email already has an account (it keeps its own name and password). */
    private UUID insertMember(UUID org, String name, String email, String role, String status) {
        UUID user = jdbc.sql("""
                        INSERT INTO app_user (email, name, password_hash) VALUES (?, ?, ?)
                        ON CONFLICT (email) DO UPDATE SET email = EXCLUDED.email
                        RETURNING id
                        """)
                .params(email, name, passwordHash)
                .query(UUID.class)
                .single();
        return jdbc.sql("INSERT INTO member (organization_id, user_id, role, status) VALUES (?, ?, ?, ?) RETURNING id")
                .params(org, user, role, status)
                .query(UUID.class)
                .single();
    }

    private void insertAccess(UUID org, UUID member, UUID team, @Nullable UUID site) {
        jdbc.sql("INSERT INTO team_access (organization_id, member_id, team_id, site_id) VALUES (?, ?, ?, ?)")
                .params(org, member, team, site)
                .update();
    }

    /** A pending invitation whose link nobody has: it only shows up in the lists. */
    private void insertInvitation(UUID org, String email, String role, UUID invitedBy) {
        byte[] token = new byte[32];
        random.nextBytes(token);
        jdbc.sql("""
                        INSERT INTO invitation (organization_id, email, role, token_hash, invited_by, expires_at)
                        VALUES (?, ?, ?, ?, ?, ?)
                        """)
                .params(
                        org,
                        email,
                        role,
                        HexFormat.of().formatHex(token),
                        invitedBy,
                        ts(clock.instant().plus(Duration.ofDays(6))))
                .update();
    }

    private void insertHours(UUID org, UUID team, int weekday, String opens, String closes) {
        jdbc.sql("INSERT INTO team_hours (organization_id, team_id, weekday, opens, closes) VALUES (?, ?, ?, ?, ?)")
                .params(org, team, weekday, LocalTime.parse(opens), LocalTime.parse(closes))
                .update();
    }

    private void insertHolidays(UUID org, UUID company) {
        LocalDate today = LocalDate.now(clock.withZone(SANTIAGO));
        HOLIDAYS.forEach((day, name) -> {
            if (!day.isBefore(today)) {
                jdbc.sql("INSERT INTO holiday (organization_id, company_id, day, name) VALUES (?, ?, ?, ?)")
                        .params(org, company, day, name)
                        .update();
            }
        });
    }

    private UUID insertChannel(
            UUID org,
            UUID site,
            String name,
            String publicKey,
            String welcome,
            String nameField,
            String emailField,
            String rutField,
            List<UUID> teams) {
        UUID channel = jdbc.sql("""
                        INSERT INTO channel (organization_id, site_id, name, public_key, welcome_message, name_field,
                                             email_field, rut_field, allowed_origins)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ARRAY[?])
                        RETURNING id
                        """)
                .params(org, site, name, publicKey, welcome, nameField, emailField, rutField, TEST_STORE)
                .query(UUID.class)
                .single();
        for (int i = 0; i < teams.size(); i++) {
            jdbc.sql("INSERT INTO channel_team (organization_id, channel_id, team_id, position) VALUES (?, ?, ?, ?)")
                    .params(org, channel, teams.get(i), i)
                    .update();
        }
        return channel;
    }

    // ---- Reset ----

    /** Deletes one demo organization with every row it owns, and the users left without any organization. */
    private void delete(UUID org) {
        List<UUID> users = callInTenant(org, () -> {
            List<UUID> ids =
                    jdbc.sql("SELECT user_id FROM member").query(UUID.class).list();
            // The AI rows first: the report and the analysis point at members and conversations
            for (String table : List.of(
                    "insight_report",
                    "conversation_insight",
                    "insight_failure",
                    "insight_category",
                    "ai_usage",
                    "ai_assistant",
                    "ai_settings",
                    "message",
                    "conversation",
                    "visitor_token",
                    "contact",
                    "holiday",
                    "team_hours",
                    "channel_team",
                    "channel",
                    "invitation",
                    "team_access",
                    "member",
                    "team",
                    "site",
                    "company")) {
                jdbc.sql("DELETE FROM " + table).update();
            }
            return ids;
        });
        tx.executeWithoutResult(status -> {
            jdbc.sql("DELETE FROM organization WHERE id = ?").param(org).update();
            for (UUID user : users) {
                jdbc.sql("DELETE FROM app_user WHERE id = ? AND NOT user_has_other_memberships(?, ?)")
                        .params(user, user, org)
                        .update();
            }
        });
    }

    // ---- Helpers ----

    private Optional<UUID> organizationId(String slug) {
        return jdbc.sql("SELECT id FROM organization WHERE slug = ?")
                .param(slug)
                .query(UUID.class)
                .optional();
    }

    private void inTenant(UUID org, Runnable action) {
        TenantContext.runAs(org, () -> tx.executeWithoutResult(status -> action.run()));
    }

    private <T> T callInTenant(UUID org, Supplier<T> action) {
        return TenantContext.callAs(org, () -> tx.execute(status -> action.get()));
    }

    private static <T> T require(Map<String, T> values, String key, String what) {
        T value = values.get(key);
        if (value == null) {
            throw new IllegalStateException("Unknown " + what + " in the demo data: " + key);
        }
        return value;
    }

    private static Timestamp ts(Instant instant) {
        return Timestamp.from(instant);
    }

    /**
     * A UUIDv7 for a past instant: message ids sort by creation (clients ask for what came after an id), so backdated
     * rows need ids from their own time, not from when the seeder ran.
     */
    private UUID uuidAt(Instant at) {
        long millis = at.toEpochMilli();
        long randA = random.nextInt(1 << 12);
        long msb = (millis << 16) | 0x7000L | randA;
        long lsb = (random.nextLong() & 0x3FFFFFFFFFFFFFFFL) | 0x8000000000000000L;
        return new UUID(msb, lsb);
    }

    /** Module 11 check digit of a RUT. */
    static String checkDigit(int number) {
        int sum = 0;
        int factor = 2;
        for (int n = number; n > 0; n /= 10) {
            sum += (n % 10) * factor;
            factor = factor == 7 ? 2 : factor + 1;
        }
        int digit = 11 - (sum % 11);
        return digit == 11 ? "0" : digit == 10 ? "K" : Integer.toString(digit);
    }
}

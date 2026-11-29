package cl.relay.structure.internal;

import cl.relay.structure.FieldMode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

/** The web chat of a site, identified to the widget by its public key. The areas it offers are in channel_team. */
@Entity
@Table(name = "channel")
public class Channel {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    @Column(name = "site_id", nullable = false, updatable = false)
    private UUID siteId;

    @Column(nullable = false)
    private String name;

    @Column(name = "public_key", nullable = false)
    private String publicKey;

    @Column(name = "welcome_message", nullable = false)
    private String welcomeMessage;

    @Enumerated(EnumType.STRING)
    @Column(name = "name_field", nullable = false)
    private FieldMode nameField;

    @Enumerated(EnumType.STRING)
    @Column(name = "email_field", nullable = false)
    private FieldMode emailField;

    @Enumerated(EnumType.STRING)
    @Column(name = "rut_field", nullable = false)
    private FieldMode rutField;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "allowed_origins", nullable = false)
    private String[] allowedOrigins;

    @Column(nullable = false)
    private boolean enabled;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Channel() {}

    public Channel(
            UUID organizationId,
            UUID siteId,
            String name,
            String publicKey,
            String welcomeMessage,
            FieldMode nameField,
            FieldMode emailField,
            FieldMode rutField,
            List<String> allowedOrigins,
            boolean enabled) {
        this.organizationId = organizationId;
        this.siteId = siteId;
        this.name = name;
        this.publicKey = publicKey;
        this.welcomeMessage = welcomeMessage;
        this.nameField = nameField;
        this.emailField = emailField;
        this.rutField = rutField;
        this.allowedOrigins = allowedOrigins.toArray(String[]::new);
        this.enabled = enabled;
        this.createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    public UUID id() {
        return id;
    }

    public UUID organizationId() {
        return organizationId;
    }

    public UUID siteId() {
        return siteId;
    }

    public String name() {
        return name;
    }

    public String publicKey() {
        return publicKey;
    }

    public String welcomeMessage() {
        return welcomeMessage;
    }

    public FieldMode nameField() {
        return nameField;
    }

    public FieldMode emailField() {
        return emailField;
    }

    public FieldMode rutField() {
        return rutField;
    }

    public List<String> allowedOrigins() {
        return List.of(allowedOrigins);
    }

    public boolean enabled() {
        return enabled;
    }

    public void change(
            String name,
            String welcomeMessage,
            FieldMode nameField,
            FieldMode emailField,
            FieldMode rutField,
            List<String> allowedOrigins,
            boolean enabled) {
        this.name = name;
        this.welcomeMessage = welcomeMessage;
        this.nameField = nameField;
        this.emailField = emailField;
        this.rutField = rutField;
        this.allowedOrigins = allowedOrigins.toArray(String[]::new);
        this.enabled = enabled;
    }

    /** A new key: the snippet already pasted in the store stops working. */
    public void rotateKey(String publicKey) {
        this.publicKey = publicKey;
    }
}

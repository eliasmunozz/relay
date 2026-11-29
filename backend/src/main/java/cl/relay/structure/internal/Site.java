package cl.relay.structure.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.hibernate.annotations.UuidGenerator;
import org.jspecify.annotations.Nullable;

/** A store of a company ("sitio" in the UI); its web chat is a {@link Channel}. */
@Entity
@Table(name = "site")
public class Site {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    @Column(name = "company_id", nullable = false, updatable = false)
    private UUID companyId;

    @Column(nullable = false)
    private String name;

    @Column
    private @Nullable String url;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Site() {}

    public Site(UUID organizationId, UUID companyId, String name, @Nullable String url) {
        this.organizationId = organizationId;
        this.companyId = companyId;
        this.name = name;
        this.url = url;
        this.createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    public UUID id() {
        return id;
    }

    public UUID organizationId() {
        return organizationId;
    }

    public UUID companyId() {
        return companyId;
    }

    public String name() {
        return name;
    }

    public @Nullable String url() {
        return url;
    }

    public void change(String name, @Nullable String url) {
        this.name = name;
        this.url = url;
    }
}

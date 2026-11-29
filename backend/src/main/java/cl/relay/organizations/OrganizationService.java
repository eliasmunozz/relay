package cl.relay.organizations;

import cl.relay.organizations.internal.Organization;
import cl.relay.organizations.internal.OrganizationRepository;
import cl.relay.structure.Companies;
import cl.relay.tenancy.TenantTransactions;
import java.sql.SQLException;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Creates, lists and suspends the organizations (tenants) of Relay. */
@Service
public class OrganizationService {

    /** SQLSTATE of a unique violation; the only unique constraint an organization insert can hit is its slug. */
    private static final String UNIQUE_VIOLATION = "23505";

    private final OrganizationRepository organizations;
    private final Companies companies;
    private final TenantTransactions tenantTransactions;

    OrganizationService(
            OrganizationRepository organizations, Companies companies, TenantTransactions tenantTransactions) {
        this.organizations = organizations;
        this.companies = companies;
        this.tenantTransactions = tenantTransactions;
    }

    @Transactional(readOnly = true)
    public List<OrganizationSummary> list() {
        return organizations.findAllByOrderByCreatedAtDescIdDesc().stream()
                .map(OrganizationService::summary)
                .toList();
    }

    @Transactional(readOnly = true)
    public OrganizationSummary get(UUID id) {
        return summary(find(id));
    }

    @Transactional
    public OrganizationSummary create(NewOrganization request) {
        String name = request.name().strip();
        String slug = request.slug().strip().toLowerCase(Locale.ROOT);
        if (organizations.existsBySlug(slug)) {
            throw new SlugAlreadyTakenException(slug);
        }
        Organization organization;
        try {
            organization = organizations.saveAndFlush(new Organization(name, slug));
        } catch (DataIntegrityViolationException e) {
            if (isUniqueViolation(e)) {
                throw new SlugAlreadyTakenException(slug);
            }
            throw e;
        }
        // The connection was taken before this organization existed, so bind it for this transaction only.
        tenantTransactions.bindCurrentTransaction(organization.id());
        // Every organization starts with one default company.
        companies.createDefault(organization.id(), name);
        return summary(organization);
    }

    @Transactional
    public OrganizationSummary suspend(UUID id) {
        Organization organization = find(id);
        organization.suspend();
        return summary(organization);
    }

    @Transactional
    public OrganizationSummary reactivate(UUID id) {
        Organization organization = find(id);
        organization.reactivate();
        return summary(organization);
    }

    private Organization find(UUID id) {
        return organizations.findById(id).orElseThrow(() -> new OrganizationNotFoundException(id));
    }

    private static OrganizationSummary summary(Organization organization) {
        return new OrganizationSummary(
                organization.id(),
                organization.name(),
                organization.slug(),
                organization.status(),
                organization.createdAt());
    }

    private static boolean isUniqueViolation(DataIntegrityViolationException e) {
        return e.getMostSpecificCause() instanceof SQLException sql && UNIQUE_VIOLATION.equals(sql.getSQLState());
    }
}

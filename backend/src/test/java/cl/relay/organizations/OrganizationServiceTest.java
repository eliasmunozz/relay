package cl.relay.organizations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import cl.relay.tenancy.TenantContext;
import java.util.Locale;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;

@SpringBootTest
class OrganizationServiceTest {

    @Autowired
    private OrganizationService organizations;

    @Autowired
    private JdbcClient jdbc;

    @Test
    void createStripsNameAndSlugAndReturnsAnActiveOrganization() {
        String slug = uniqueSlug();

        OrganizationSummary created =
                organizations.create(new NewOrganization("  Tienda Sur  ", " " + slug.toUpperCase(Locale.ROOT) + " "));

        assertThat(created.id()).isNotNull();
        assertThat(created.name()).isEqualTo("Tienda Sur");
        assertThat(created.slug()).isEqualTo(slug);
        assertThat(created.status()).isEqualTo(OrganizationStatus.ACTIVE);
        assertThat(created.createdAt()).isNotNull();
    }

    @Test
    void duplicateSlugIsRejectedWhateverItsCase() {
        String slug = uniqueSlug();
        organizations.create(new NewOrganization("Primera", slug));

        assertThrows(SlugAlreadyTakenException.class, () -> organizations.create(new NewOrganization("Segunda", slug)));
        assertThrows(
                SlugAlreadyTakenException.class,
                () -> organizations.create(new NewOrganization("Tercera", slug.toUpperCase(Locale.ROOT))));
    }

    @Test
    void listShowsNewestFirst() {
        OrganizationSummary older = organizations.create(new NewOrganization("Antigua", uniqueSlug()));
        OrganizationSummary newer = organizations.create(new NewOrganization("Nueva", uniqueSlug()));

        var ids = organizations.list().stream().map(OrganizationSummary::id).toList();

        assertThat(ids.indexOf(newer.id())).isLessThan(ids.indexOf(older.id()));
    }

    @Test
    void suspendAndReactivateAreIdempotent() {
        UUID id =
                organizations.create(new NewOrganization("Ciclo", uniqueSlug())).id();

        assertThat(organizations.suspend(id).status()).isEqualTo(OrganizationStatus.SUSPENDED);
        assertThat(organizations.suspend(id).status()).isEqualTo(OrganizationStatus.SUSPENDED);
        assertThat(organizations.reactivate(id).status()).isEqualTo(OrganizationStatus.ACTIVE);
        assertThat(organizations.reactivate(id).status()).isEqualTo(OrganizationStatus.ACTIVE);
    }

    @Test
    void unknownOrganizationCannotBeSuspendedOrReactivated() {
        UUID unknown = UUID.randomUUID();

        assertThrows(OrganizationNotFoundException.class, () -> organizations.suspend(unknown));
        assertThrows(OrganizationNotFoundException.class, () -> organizations.reactivate(unknown));
    }

    @Test
    void everyOrganizationStartsWithADefaultCompanyNamedLikeIt() throws Exception {
        OrganizationSummary org = organizations.create(new NewOrganization("Con nombre", uniqueSlug()));

        String companyName = TenantContext.callAs(
                org.id(),
                () -> jdbc.sql("select name from company").query(String.class).single());

        assertThat(companyName).isEqualTo("Con nombre");
    }

    @Test
    void rowLevelSecurityOnCompanyOnlyShowsTheBoundOrganization() throws Exception {
        OrganizationSummary orgA = organizations.create(new NewOrganization("Alfa", uniqueSlug()));
        OrganizationSummary orgB = organizations.create(new NewOrganization("Beta", uniqueSlug()));

        assertThat(companiesVisibleTo(orgA.id())).isEqualTo(1L);
        assertThat(companiesVisibleTo(orgB.id())).isEqualTo(1L);
        assertThat(countCompaniesOf(orgA.id(), orgB.id())).isZero();
        assertThat(countCompaniesOf(orgB.id(), orgA.id())).isZero();
        assertThat(jdbc.sql("select count(*) from company").query(Long.class).single())
                .isZero();
    }

    @Test
    void insertingACompanyForAnotherOrganizationIsRejected() {
        OrganizationSummary orgA = organizations.create(new NewOrganization("Origen", uniqueSlug()));
        OrganizationSummary orgB = organizations.create(new NewOrganization("Destino", uniqueSlug()));

        DataAccessException failure = assertThrows(
                DataAccessException.class,
                () -> TenantContext.callAs(
                        orgA.id(),
                        () -> jdbc.sql("insert into company (organization_id, name) values (?, ?)")
                                .param(orgB.id())
                                .param("Intrusa")
                                .update()));

        assertThat(failure.getMostSpecificCause()).hasMessageContaining("row-level security");
    }

    private long companiesVisibleTo(UUID organizationId) throws Exception {
        return TenantContext.callAs(
                organizationId,
                () -> jdbc.sql("select count(*) from company").query(Long.class).single());
    }

    private long countCompaniesOf(UUID boundTo, UUID owner) throws Exception {
        return TenantContext.callAs(
                boundTo,
                () -> jdbc.sql("select count(*) from company where organization_id = ?")
                        .param(owner)
                        .query(Long.class)
                        .single());
    }

    private static String uniqueSlug() {
        return "org-" + UUID.randomUUID().toString().substring(0, 8);
    }
}

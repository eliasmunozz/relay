package cl.relay.structure;

import cl.relay.structure.internal.Company;
import cl.relay.structure.internal.CompanyRepository;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Companies of an organization, as far as the organization itself needs them (its first one). */
@Service
public class Companies {

    private final CompanyRepository companies;

    Companies(CompanyRepository companies) {
        this.companies = companies;
    }

    /**
     * The company every organization starts with, named like it. Joins the transaction that creates the organization,
     * which has already bound the organization for the tenant rules.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void createDefault(UUID organizationId, String name) {
        companies.saveAndFlush(new Company(organizationId, name));
    }
}

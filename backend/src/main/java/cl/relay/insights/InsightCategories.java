package cl.relay.insights;

import cl.relay.tenancy.TenantContext;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The categories of an organization. It starts with a default e-commerce list the first time they are needed;
 * deleting a category leaves its conversations without one until they are analyzed again.
 */
@Service
public class InsightCategories {

    /** The starting list: name and the hint the model reads. */
    static final List<InsightCategory> DEFAULTS = List.of(
            category(
                    "Despacho y seguimiento",
                    "Estado del pedido, plazos de entrega, cambio de dirección, retiro en tienda."),
            category("Cambios y devoluciones", "Cambio de talla o de producto, devoluciones y reembolsos."),
            category("Stock y tallas", "Disponibilidad, tallas, colores y características de los productos."),
            category("Pagos y precios", "Medios de pago, cobros, cuotas, boletas y facturas."),
            category("Garantía y fallas", "Productos defectuosos, reparaciones y garantía."),
            category("Promociones", "Descuentos, cupones, ofertas y envío gratis."),
            category("Otro", "Lo que no calza en las demás categorías."));

    private static final int NAME_MAX = 60;
    private static final int DESCRIPTION_MAX = 300;

    private final JdbcClient jdbc;
    private final TransactionTemplate tx;

    InsightCategories(JdbcClient jdbc, PlatformTransactionManager transactionManager) {
        this.jdbc = jdbc;
        this.tx = new TransactionTemplate(transactionManager);
    }

    /** The organization's categories by name, creating the default list when it has none yet. */
    public List<InsightCategory> list(UUID organizationId) {
        return TenantContext.callAs(
                organizationId,
                () -> tx.execute(status -> {
                    List<InsightCategory> categories = read();
                    if (!categories.isEmpty()) {
                        return categories;
                    }
                    for (InsightCategory category : DEFAULTS) {
                        jdbc.sql("""
                                INSERT INTO insight_category (organization_id, name, description) VALUES (?, ?, ?)
                                ON CONFLICT DO NOTHING
                                """)
                                .params(organizationId, category.name(), category.description())
                                .update();
                    }
                    return read();
                }));
    }

    public InsightCategory create(UUID organizationId, @Nullable String name, @Nullable String description) {
        String cleanName = name(name);
        String cleanDescription = description(description);
        return TenantContext.callAs(
                organizationId,
                () -> tx.execute(status -> {
                    try {
                        return jdbc.sql("""
                                INSERT INTO insight_category (organization_id, name, description) VALUES (?, ?, ?)
                                RETURNING id, name, description
                                """)
                                .params(organizationId, cleanName, cleanDescription)
                                .query(InsightCategories::map)
                                .single();
                    } catch (DuplicateKeyException e) {
                        throw duplicate();
                    }
                }));
    }

    public InsightCategory update(UUID organizationId, UUID id, @Nullable String name, @Nullable String description) {
        String cleanName = name(name);
        String cleanDescription = description(description);
        return TenantContext.callAs(
                organizationId,
                () -> tx.execute(status -> {
                    try {
                        return jdbc.sql("""
                                UPDATE insight_category SET name = ?, description = ? WHERE id = ?
                                RETURNING id, name, description
                                """)
                                .params(cleanName, cleanDescription, id)
                                .query(InsightCategories::map)
                                .optional()
                                .orElseThrow(InsightCategoryNotFoundException::new);
                    } catch (DuplicateKeyException e) {
                        throw duplicate();
                    }
                }));
    }

    public void delete(UUID organizationId, UUID id) {
        TenantContext.runAs(
                organizationId,
                () -> tx.executeWithoutResult(status -> {
                    if (jdbc.sql("DELETE FROM insight_category WHERE id = ?")
                                    .param(id)
                                    .update()
                            == 0) {
                        throw new InsightCategoryNotFoundException();
                    }
                }));
    }

    private List<InsightCategory> read() {
        return jdbc.sql("SELECT id, name, description FROM insight_category ORDER BY name = 'Otro', name")
                .query(InsightCategories::map)
                .list();
    }

    private static InsightCategory map(java.sql.ResultSet rs, int row) throws java.sql.SQLException {
        return new InsightCategory(rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("description"));
    }

    private static String name(@Nullable String name) {
        String clean = name == null ? "" : name.strip();
        if (clean.isEmpty()) {
            throw new InvalidInsightCategoryException("name", "Escribe el nombre.");
        }
        if (clean.length() > NAME_MAX) {
            throw new InvalidInsightCategoryException("name", "Usa como máximo 60 caracteres.");
        }
        return clean;
    }

    private static @Nullable String description(@Nullable String description) {
        String clean = description == null ? "" : description.strip();
        if (clean.length() > DESCRIPTION_MAX) {
            throw new InvalidInsightCategoryException("description", "Usa como máximo 300 caracteres.");
        }
        return clean.isEmpty() ? null : clean;
    }

    private static InvalidInsightCategoryException duplicate() {
        return new InvalidInsightCategoryException("name", "Ya existe una categoría con ese nombre.");
    }

    private static InsightCategory category(String name, String description) {
        return new InsightCategory(new UUID(0, 0), name, description);
    }
}

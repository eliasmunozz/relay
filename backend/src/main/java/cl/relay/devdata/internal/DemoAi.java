package cl.relay.devdata.internal;

import java.util.ArrayList;
import java.util.List;

/**
 * The AI part of the example data: the assistant's texts, the insight categories, the calls of the month and the
 * report. Nothing here calls the API; the model name is only the one the rows are attributed to.
 */
final class DemoAi {

    static final String MODEL = "claude-haiku-5-5";

    /** Calls of the assistant written in the month. */
    private static final int ASSISTANT_CALLS = 30;

    private DemoAi() {}

    /** The assistant's instructions, as the owner wrote them. */
    static final String ASSISTANT_INSTRUCTIONS = """
            Atiende a los clientes de la tienda online de Andes Outdoor con un tono cercano y breve (2 a 4 frases). Responde dudas de productos, tallas, despachos, cambios y garantía usando solo la información de la tienda. Si el cliente quiere revisar un pedido puntual, pídele el número de pedido y deriva a una persona: no tienes acceso a los pedidos. Deriva también los reclamos, los problemas con pagos y cuando el cliente pida hablar con alguien.
            """;

    /** The knowledge the assistant answers from, one fact per line. */
    static final String ASSISTANT_KNOWLEDGE = """
            Despachos: a todo Chile por Chilexpress y Starken. Santiago: 1 a 2 días hábiles. Regiones: 3 a 5 días hábiles. Envío gratis en compras sobre $49.990; bajo ese monto, desde $3.990 según la comuna. El número de seguimiento llega por correo cuando el pedido sale de bodega (conviene revisar la carpeta de spam).
            Retiro en tienda: Av. Providencia 2124, Providencia. Lunes a sábado de 10:00 a 20:00. El pedido queda listo para retiro en 24 horas hábiles y se avisa por correo.
            Cambios y devoluciones: 30 días desde la compra, con la boleta o el número de pedido, producto sin uso y con etiquetas. El primer cambio de talla es gratis. Las devoluciones se reembolsan al mismo medio de pago en 5 a 10 días hábiles.
            Garantía: 6 meses por fallas de fabricación (12 meses en carpas y sacos de dormir). Se revisa con fotos del producto y la boleta.
            Medios de pago: tarjetas de crédito y débito con Webpay, hasta 6 cuotas sin interés en compras sobre $79.990, y transferencia.
            Productos destacados:
            - Chaqueta Torres Pro: impermeable 20.000 mm, tallas S a XXL, horma regular (si estás entre dos tallas y usarás capas debajo, elige la mayor). $129.990.
            - Carpa Altiplano 3P: 3 personas, 2,9 kg, doble techo, resiste vientos de hasta 60 km/h. Colores verde y naranjo. $189.990.
            - Saco de dormir Volcán -5°: confort 0 °C, límite -5 °C; largo regular hasta 1,80 m y largo L hasta 1,95 m. $74.990.
            - Mochila Cumbre 40L: espaldar ajustable, cubre mochila incluido. $69.990.
            - Zapatillas Sendero GTX: membrana impermeable, tallas 36 a 46, calzan normal. $99.990.
            Horario de atención de personas: Ventas todos los días de 9:00 a 21:00; Postventa de lunes a viernes de 9:00 a 18:00 y sábados de 10:00 a 14:00; Despachos de lunes a viernes de 9:00 a 18:00.
            """;

    /** An insight category the organization starts with. */
    record Category(String name, String description) {}

    static final List<Category> CATEGORIES = List.of(
            new Category(
                    "Despacho y seguimiento",
                    "Estado del pedido, plazos de entrega, cambio de dirección, retiro en tienda."),
            new Category("Cambios y devoluciones", "Cambio de talla o de producto, devoluciones y reembolsos."),
            new Category("Stock y tallas", "Disponibilidad, tallas, colores y características de los productos."),
            new Category("Pagos y precios", "Medios de pago, cobros, cuotas, boletas y facturas."),
            new Category("Garantía y fallas", "Productos defectuosos, reparaciones y garantía."),
            new Category("Promociones", "Descuentos, cupones, ofertas y envío gratis."),
            new Category("Otro", "Lo que no calza en las demás categorías."));

    /** One call to the API as the usage table keeps it. */
    record Usage(String purpose, int input, int output) {}

    /**
     * The calls of the month: the connection test, one classification per analyzed conversation, the assistant's
     * answers and two reports. The token counts follow fixed formulas, so the page shows the same numbers each time.
     *
     * @param classified how many conversations were analyzed
     */
    static List<Usage> usage(int classified) {
        List<Usage> usage = new ArrayList<>();
        usage.add(new Usage("CONNECTION_TEST", 12, 5));
        int next = 0;
        for (int i = 0; i < ASSISTANT_CALLS; i++) {
            usage.add(new Usage("ASSISTANT", 2500 + (i * 311) % 2001, 60 + (i * 37) % 141));
            // The classifications are spread over the assistant's calls in proportion
            while (next < classified && next * ASSISTANT_CALLS < (i + 1) * classified) {
                usage.add(new Usage("CLASSIFY", 1200 + (next * 397) % 1301, 150 + (next * 53) % 151));
                next++;
            }
            if (i == 9) {
                usage.add(new Usage("REPORT", 6480, 1046));
            }
            if (i == 24) {
                usage.add(new Usage("REPORT", 5210, 1287));
            }
        }
        while (next < classified) {
            usage.add(new Usage("CLASSIFY", 1200 + (next * 397) % 1301, 150 + (next * 53) % 151));
            next++;
        }
        return usage;
    }

    static final String REPORT_SCOPE = "Todos los sitios · Todas las áreas";

    static final String REPORT_HEADLINE = "La mayoría quedó conforme; garantías y cobros concentran las quejas.";

    /** A finding of the report: a title and a short explanation. */
    record Finding(String title, String detail) {}

    static final List<Finding> REPORT_FINDINGS = List.of(
            new Finding(
                    "Despacho y seguimiento",
                    "Es el tema que más se consulta. Muchas dudas se resuelven con el plazo de despacho y con el "
                            + "número de seguimiento, que a veces cae en la carpeta de spam."),
            new Finding(
                    "Garantías y fallas",
                    "Varios clientes reportaron cierres, cremalleras o membranas dañadas. La mayoría se resolvió con "
                            + "una etiqueta de devolución y un cambio, y algunos casos quedaron pendientes de recepción."),
            new Finding(
                    "Pagos y cobros",
                    "Aparecieron cobros duplicados y pagos rechazados. La transferencia sirvió como alternativa "
                            + "cuando la tarjeta falló."),
            new Finding(
                    "Asistente y derivaciones",
                    "relAI respondió dudas de tallas, envíos y cambios. Cuando el caso requería revisar un pedido o "
                            + "un reclamo, la conversación pasó a una persona con un resumen."),
            new Finding(
                    "Compras con buena respuesta",
                    "La mayoría de las conversaciones terminó con un tono positivo. Las consultas de tallas de "
                            + "chaquetas y sacos fueron las que más se concretaron en compra."));

    static final List<String> REPORT_RECOMMENDATIONS = List.of(
            "Enviar el número de seguimiento junto con la confirmación de compra "
                    + "y recordar revisar la carpeta de spam.",
            "Revisar con el courier las entregas en portería y las direcciones incompletas antes de despachar.",
            "Revisar los cobros duplicados y avisar al cliente cuando el reembolso esté en trámite.",
            "Ajustar la guía de tallas del asistente para chaquetas y sacos, y revisar cada semana las derivaciones "
                    + "por reclamo.");

    /** The findings as the jsonb column takes them: an array of {"title", "detail"} objects. */
    static String findingsJson() {
        StringBuilder json = new StringBuilder("[");
        for (Finding finding : REPORT_FINDINGS) {
            if (json.length() > 1) {
                json.append(',');
            }
            json.append("{\"title\":")
                    .append(quote(finding.title()))
                    .append(",\"detail\":")
                    .append(quote(finding.detail()))
                    .append('}');
        }
        return json.append(']').toString();
    }

    /** The recommendations as the jsonb column takes them: an array of strings. */
    static String recommendationsJson() {
        StringBuilder json = new StringBuilder("[");
        for (String recommendation : REPORT_RECOMMENDATIONS) {
            if (json.length() > 1) {
                json.append(',');
            }
            json.append(quote(recommendation));
        }
        return json.append(']').toString();
    }

    /** A JSON string literal, escaping what must be escaped. */
    private static String quote(String value) {
        StringBuilder literal = new StringBuilder("\"");
        for (char c : value.toCharArray()) {
            switch (c) {
                case '"' -> literal.append("\\\"");
                case '\\' -> literal.append("\\\\");
                case '\n' -> literal.append("\\n");
                default -> literal.append(c);
            }
        }
        return literal.append('"').toString();
    }
}

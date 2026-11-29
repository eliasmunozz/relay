package cl.relay.devdata.internal;

import static cl.relay.devdata.internal.DemoScript.assistant;
import static cl.relay.devdata.internal.DemoScript.member;
import static cl.relay.devdata.internal.DemoScript.visitor;

import cl.relay.devdata.internal.DemoScript.Outcome;
import java.util.List;

/** The conversations of the example organizations, written in neutral Spanish as real chats would read. */
final class DemoConversations {

    private DemoConversations() {}

    static List<DemoScript> andesOutdoor() {
        return List.of(
                // WAITING: nobody has taken them yet
                new DemoScript(
                        "Daniela Sepúlveda",
                        "daniela.sepulveda@correo.test",
                        21088345,
                        "Tienda online",
                        "Postventa",
                        Outcome.WAITING,
                        null,
                        false,
                        30,
                        List.of(
                                visitor(
                                        0,
                                        "Hola, compré una chaqueta Torres Pro ayer y me quedó chica. "
                                                + "¿Se puede cambiar por una talla más?"),
                                visitor(2, "El pedido es #48190. ¿Me pueden ayudar? Gracias."))),
                new DemoScript(
                        "Sebastián Carrasco",
                        null,
                        16123456,
                        "Tienda online",
                        "Ventas",
                        Outcome.WAITING,
                        null,
                        false,
                        12,
                        List.of(
                                visitor(
                                        0,
                                        "Hola, ¿tienen la carpa Altiplano 3P disponible "
                                                + "para entrega en Valdivia?"),
                                visitor(
                                        1,
                                        "Y si la retiro en la tienda de Providencia, "
                                                + "¿cuánto demora que esté lista?"))),
                new DemoScript(
                        "Pamela Salinas",
                        "pamela.salinas@correo.test",
                        null,
                        "Tienda online",
                        "Despachos",
                        Outcome.WAITING,
                        null,
                        false,
                        45,
                        List.of(
                                visitor(
                                        0,
                                        "Hola, hice el pedido #48255 ayer y el seguimiento "
                                                + "sigue en 'preparando'."),
                                visitor(
                                        3,
                                        "¿Me pueden decir cuándo sale? "
                                                + "Lo necesito para un viaje a Puerto Varas el fin de semana."))),
                new DemoScript(
                        "Andrés Carrasco",
                        "andres.carrasco@mail.test",
                        null,
                        "Outlet",
                        "Ventas",
                        Outcome.WAITING,
                        null,
                        false,
                        3,
                        List.of(
                                visitor(
                                        0,
                                        "Hola, ¿el saco de dormir Volcán -5° del outlet "
                                                + "tiene largo regular? Mido 1,80 m."),
                                visitor(2, "Si queda, lo quiero comprar hoy mismo."))),
                new DemoScript(
                        "Trinidad Bravo",
                        "trinidad.bravo@correo.test",
                        11234567,
                        "Outlet",
                        "Postventa",
                        Outcome.WAITING,
                        null,
                        false,
                        80,
                        List.of(
                                visitor(
                                        0,
                                        "Compré unas zapatillas Sendero GTX del outlet y la suela "
                                                + "de una se está despegando."),
                                visitor(
                                        4,
                                        "Son talla 41 y tengo la boleta del pedido #47650. "
                                                + "¿Cómo hago para devolverlas?"))),

                // ASSIGNED, unread: the visitor wrote after the last reply
                new DemoScript(
                        "Felipe Morales",
                        "felipe.morales@mail.test",
                        16043921,
                        "Tienda online",
                        "Despachos",
                        Outcome.ASSIGNED,
                        "Benjamín Muñoz",
                        true,
                        150,
                        List.of(
                                visitor(
                                        0,
                                        "Hola, mi pedido #48102 aparece como entregado, "
                                                + "pero no llegó nada a mi casa."),
                                member(
                                        6,
                                        "Hola Felipe, lamento mucho esto. Estoy revisando el seguimiento "
                                                + "del pedido #48102 con el courier. ¿Me confirmas la dirección de despacho?"),
                                visitor(
                                        11,
                                        "Es Los Olmos 1450, Ñuñoa. El courier dice que lo dejaron "
                                                + "en portería, pero el conserje no sabe nada."),
                                member(
                                        14,
                                        "Gracias por confirmarlo. Ya abrí un caso con el courier por la "
                                                + "portería. Te escribo apenas tenga respuesta."),
                                visitor(
                                        20,
                                        "Perfecto, espero que sea rápido. "
                                                + "Si no aparece, ¿me pueden reenviar el pedido?"))),
                new DemoScript(
                        "Carolina Ibáñez",
                        "carolina.ibanez@mail.test",
                        14890023,
                        "Tienda online",
                        "Ventas",
                        Outcome.ASSIGNED,
                        "Javiera Soto",
                        true,
                        40,
                        List.of(
                                visitor(
                                        0,
                                        "Hola, ¿la mochila Cumbre 40L viene en verde musgo? "
                                                + "En la web solo veo la negra."),
                                member(
                                        4,
                                        "Hola Carolina, sí, la Cumbre 40L está en verde musgo, negro y arena, "
                                                + "a $69.990. El verde musgo tiene stock."),
                                visitor(9, "El verde musgo. ¿Tienen envío gratis a Antofagasta?"),
                                member(
                                        14,
                                        "Sí, el envío es gratis sobre $49.990 y a Antofagasta llega en "
                                                + "3 a 5 días hábiles. También puedes retirar en tienda en Providencia."),
                                visitor(22, "Gracias, lo pienso un rato y te escribo."))),
                new DemoScript(
                        "Antonia Campos",
                        "antonia.campos@mail.test",
                        22011398,
                        "Tienda online",
                        "Postventa",
                        Outcome.ASSIGNED,
                        "Fernanda Díaz",
                        true,
                        200,
                        List.of(
                                visitor(
                                        0,
                                        "Hola, la chaqueta Torres Pro que compré tiene el cierre "
                                                + "que se traba a la mitad."),
                                member(
                                        6,
                                        "Lamento el inconveniente, Antonia. ¿Me puedes enviar una foto del cierre "
                                                + "y el número de pedido? Así abrimos la garantía."),
                                visitor(15, "Te mando las fotos esta noche. El pedido es #47980."),
                                member(
                                        21,
                                        "Perfecto, con eso revisamos el caso. Te llegará un correo con la "
                                                + "etiqueta para enviarnos la chaqueta sin costo."),
                                visitor(48, "Gracias. ¿Ese correo llega hoy?"))),

                // ASSIGNED, read: the last line is from the member or the visitor
                new DemoScript(
                        "Matías Contreras",
                        "matias.contreras@mail.test",
                        null,
                        "Tienda online",
                        "Ventas",
                        Outcome.ASSIGNED,
                        "Benjamín Muñoz",
                        false,
                        95,
                        List.of(
                                visitor(
                                        0,
                                        "Buenas, ¿tienen las zapatillas Sendero GTX en talla 42 " + "y color negro?"),
                                member(
                                        3,
                                        "Hola Matías. Tenemos talla 42 en negro, queda solo una unidad. "
                                                + "¿Quieres que te la reserve?"),
                                visitor(8, "Sí, por favor. ¿Aceptan transferencia?"),
                                member(
                                        11,
                                        "Sí, aceptamos transferencia bancaria y tarjetas. "
                                                + "Si pagas por transferencia, te envío los datos ahora mismo."))),
                new DemoScript(
                        "Constanza Vega",
                        "constanza.vega@correo.test",
                        12876543,
                        "Tienda online",
                        "Despachos",
                        Outcome.ASSIGNED,
                        "Benjamín Muñoz",
                        false,
                        60,
                        List.of(
                                visitor(
                                        0,
                                        "Hola, quisiera cambiar la dirección de despacho del pedido #48231 "
                                                + "antes de que salga."),
                                member(
                                        4,
                                        "Hola Constanza, el pedido todavía está en bodega, así que sí podemos "
                                                + "cambiarla. ¿Cuál es la nueva dirección?"),
                                visitor(7, "Av. Providencia 2200, depto 504, Providencia."),
                                member(
                                        12,
                                        "Listo, la dirección quedó actualizada. "
                                                + "Te avisaremos cuando el pedido salga, con el número de seguimiento."))),
                new DemoScript(
                        "Diego Fuentes",
                        "diego.fuentes@mail.test",
                        null,
                        "Outlet",
                        "Ventas",
                        Outcome.ASSIGNED,
                        "Javiera Soto",
                        false,
                        180,
                        List.of(
                                visitor(0, "Hola, vi en el outlet la chaqueta Cerro Negro. ¿Queda en talla L?"),
                                member(
                                        5,
                                        "Hola Diego. Sí, queda una talla L de la chaqueta Cerro Negro "
                                                + "en el outlet, a $83.990 en vez de $119.990."),
                                visitor(
                                        9,
                                        "Genial. ¿Me puedes confirmar si tiene la misma garantía "
                                                + "que las demás?"))),
                new DemoScript(
                        "Valentina Araya",
                        "valentina.araya@correo.test",
                        19234567,
                        "Tienda online",
                        "Postventa",
                        Outcome.ASSIGNED,
                        "Fernanda Díaz",
                        false,
                        130,
                        List.of(
                                visitor(
                                        0,
                                        "Hola, ¿cuánto demora un cambio de talla de las zapatillas " + "Sendero GTX?"),
                                member(
                                        4,
                                        "Hola Valentina, el cambio demora unos 5 días hábiles desde que "
                                                + "recibimos el par de vuelta. ¿Me indicas el número de pedido?"),
                                visitor(9, "El pedido es #48077. Quiero cambiar de talla 39 a 40."),
                                member(
                                        15,
                                        "Anotado. Te enviaremos la etiqueta de devolución por correo. "
                                                + "Si la talla 40 está disponible, la despachamos apenas recibamos el par."))),

                // CLOSED: full conversations, resolved and closed with a goodbye
                new DemoScript(
                                "Camila Reyes",
                                "camila.reyes@correo.test",
                                14567890,
                                "Tienda online",
                                "Ventas",
                                Outcome.CLOSED,
                                "Javiera Soto",
                                false,
                                9000,
                                List.of(
                                        visitor(
                                                0,
                                                "Hola, ¿la chaqueta Torres Pro tiene talla S? "
                                                        + "Quiero saber qué talla me conviene."),
                                        member(
                                                4,
                                                "Hola Camila. La chaqueta Torres Pro es de corte ajustado. "
                                                        + "Si buscas un calce cómodo con una capa debajo, te recomiendo la talla M. "
                                                        + "¿Me dices tu medida de pecho?"),
                                        visitor(9, "Tengo 88 cm de pecho. ¿Entonces M?"),
                                        member(
                                                13,
                                                "Con 88 cm de pecho, la talla M te calza bien según nuestra guía de tallas. "
                                                        + "Hay stock en negro y azul petróleo."),
                                        visitor(18, "Perfecto, pido la M negra. ¿Cuánto cuesta el envío a Concepción?"),
                                        member(
                                                22,
                                                "La chaqueta cuesta $129.990 y, como pasa de $49.990, el envío a "
                                                        + "Concepción es gratis. Llega en 3 a 5 días hábiles."),
                                        visitor(27, "Listo, ya compré. Gracias, que tengas buen día."),
                                        member(31, "¡Gracias a ti, Camila! Que disfrutes la chaqueta.")))
                        .withInsight(
                                "Stock y tallas",
                                "Talla de la chaqueta Torres Pro",
                                "PURCHASE",
                                "POSITIVE",
                                true,
                                List.of("Chaqueta Torres Pro"),
                                "Consultó la talla con 88 cm de pecho y compró la M negra con envío gratis a Concepción."),
                new DemoScript(
                                "Camila Reyes",
                                "camila.reyes@correo.test",
                                14567890,
                                "Tienda online",
                                "Postventa",
                                Outcome.CLOSED,
                                "Fernanda Díaz",
                                false,
                                1500,
                                List.of(
                                        visitor(
                                                0,
                                                "Hola, la chaqueta Torres Pro del pedido #47910 tiene un hilo "
                                                        + "suelto en la manga."),
                                        member(
                                                7,
                                                "Hola Camila, lamento que llegara con esa falla. "
                                                        + "¿Me puedes enviar una foto del hilo?"),
                                        visitor(12, "Te la envío ahora. ¿Es un defecto de fábrica?"),
                                        member(
                                                17,
                                                "Por la foto, parece un defecto de costura y está dentro de la garantía. "
                                                        + "Te enviaremos una etiqueta de devolución. ¿Prefieres cambio o reembolso?"),
                                        visitor(23, "Prefiero cambio por la misma talla, por favor."),
                                        member(
                                                28,
                                                "Anotado. Te enviaremos la etiqueta por correo en las próximas horas. "
                                                        + "Cuando recibamos la chaqueta, despachamos la nueva."),
                                        visitor(40, "Ya me llegó la etiqueta, gracias."),
                                        member(46, "Perfecto, Camila. Gracias a ti y que tengas buen día.")))
                        .withInsight(
                                "Garantía y fallas",
                                "Hilo suelto en la manga de la chaqueta",
                                "COMPLAINT",
                                "NEUTRAL",
                                true,
                                List.of("Chaqueta Torres Pro"),
                                "Chaqueta con un hilo suelto en la manga; se aprobó el cambio por la misma talla con etiqueta de devolución."),
                new DemoScript(
                                "Daniela Sepúlveda",
                                "daniela.sepulveda@correo.test",
                                21088345,
                                "Tienda online",
                                "Despachos",
                                Outcome.CLOSED,
                                "Benjamín Muñoz",
                                false,
                                4000,
                                List.of(
                                        visitor(
                                                0,
                                                "Hola, ¿el pedido #48040 ya salió de bodega? "
                                                        + "Necesito saber cuándo llega."),
                                        member(
                                                5,
                                                "Hola Daniela. Sí, el pedido #48040 salió ayer en la mañana. "
                                                        + "Puedes seguirlo con el número de seguimiento que te llegó al confirmar la compra."),
                                        visitor(9, "No me llegó nada, ¿me lo puedes reenviar?"),
                                        member(
                                                14,
                                                "Claro, te lo reenvío ahora mismo. "
                                                        + "Revisa también la carpeta de spam, a veces llega ahí."),
                                        visitor(19, "Ya lo encontré, estaba en spam. Gracias."),
                                        member(
                                                22,
                                                "Me alegra que lo encontraras, Daniela. Que disfrutes tu compra, "
                                                        + "y cualquier cosa, escríbenos.")))
                        .withInsight(
                                "Despacho y seguimiento",
                                "Pedido #48040 sin correo de envío",
                                "QUESTION",
                                "POSITIVE",
                                true,
                                List.of(),
                                "Preguntó si su pedido ya había salido de bodega; el correo de seguimiento estaba en spam y lo encontró."),
                new DemoScript(
                                "Felipe Morales",
                                "felipe.morales@mail.test",
                                16043921,
                                "Tienda online",
                                "Ventas",
                                Outcome.CLOSED,
                                "Javiera Soto",
                                false,
                                2600,
                                List.of(
                                        visitor(
                                                0,
                                                "Hola, ¿tienen la carpa Altiplano 3P para dos personas? "
                                                        + "Quiero saber el precio y el stock."),
                                        member(
                                                4,
                                                "Hola Felipe. La carpa Altiplano 3P tiene stock y cuesta $189.990. "
                                                        + "Es de tres plazas, así que para dos sobra espacio."),
                                        visitor(8, "Para un trekking en diez días. ¿Qué tal con lluvia?"),
                                        member(
                                                13,
                                                "Es de doble capa y resiste lluvia intensa. En una tormenta fuerte "
                                                        + "conviene armar bien tensado el toldo. Puedes ver la ficha para más detalles."),
                                        visitor(17, "Bueno, la compro. ¿Cómo pago?"),
                                        member(
                                                21,
                                                "Puedes pagar con tarjeta o transferencia. Si eliges tarjeta, "
                                                        + "te llega el enlace de pago al correo."),
                                        visitor(25, "Listo, ya pagué. El pedido es #48102, ¿cierto?"),
                                        member(
                                                29,
                                                "Exacto, el pedido #48102 quedó confirmado. "
                                                        + "Gracias por tu compra, Felipe. Que disfrutes el trekking.")))
                        .withInsight(
                                "Pagos y precios",
                                "Compra de la carpa Altiplano 3P",
                                "PURCHASE",
                                "POSITIVE",
                                true,
                                List.of("Carpa Altiplano 3P"),
                                "Consultó precio, stock y lluvia de la carpa Altiplano 3P, y la compró pagando con tarjeta."),
                new DemoScript(
                                "Francisca Núñez",
                                "francisca.nunez@correo.test",
                                null,
                                "Outlet",
                                "Postventa",
                                Outcome.CLOSED,
                                "Tomás Herrera",
                                false,
                                700,
                                List.of(
                                        visitor(
                                                0,
                                                "Hola, compré unas zapatillas Sendero GTX del outlet y me quedan "
                                                        + "grandes. ¿Puedo cambiar la talla?"),
                                        member(
                                                6,
                                                "Hola Francisca. Las compras del outlet también tienen cambio dentro de "
                                                        + "30 días, siempre que el par esté sin uso. "
                                                        + "¿Me indicas el número de pedido y la talla que necesitas?"),
                                        visitor(10, "Pedido #47702. Necesito talla 37."),
                                        member(
                                                15,
                                                "Gracias. Tenemos talla 37 de las Sendero GTX en el outlet. "
                                                        + "Te envío la etiqueta de devolución y, cuando recibamos el par, "
                                                        + "despachamos el cambio."),
                                        visitor(19, "Perfecto. ¿Cuánto demora?"),
                                        member(
                                                24,
                                                "Unos 5 días hábiles desde que recibimos el par. "
                                                        + "Te avisaremos por correo cuando el cambio salga."),
                                        visitor(27, "Muchas gracias por la ayuda."),
                                        member(31, "A ti, Francisca. Que tengas buen día.")))
                        .withInsight(
                                "Cambios y devoluciones",
                                "Cambio de talla de zapatillas del outlet",
                                "QUESTION",
                                "POSITIVE",
                                true,
                                List.of("Zapatillas Sendero GTX"),
                                "Pidió cambiar unas Sendero GTX del outlet a talla 37; se envió la etiqueta de devolución y el cambio quedó confirmado."),
                new DemoScript(
                                "Cristóbal Lagos",
                                "cristobal.lagos@mail.test",
                                null,
                                "Tienda online",
                                "Ventas",
                                Outcome.CLOSED,
                                "Javiera Soto",
                                false,
                                12000,
                                List.of(
                                        visitor(
                                                0,
                                                "Buenas, ¿venden sacos de dormir para niños? Mi hijo tiene 10 años."),
                                        member(
                                                4,
                                                "Hola Cristóbal. No tenemos saco específico para niños. "
                                                        + "El Volcán -5° es de adulto, pero si tu hijo mide más de 1,40 m, puede servirle."),
                                        visitor(9, "Mide 1,42 m. ¿Y el precio?"),
                                        member(
                                                13,
                                                "Con 1,42 m le quedaría algo holgado, pero abriga bien para campamento. "
                                                        + "El precio es $74.990 y el envío es gratis sobre $49.990."),
                                        visitor(19, "Bueno, lo compro entonces. Gracias."),
                                        member(
                                                22,
                                                "Excelente, Cristóbal. Que disfruten el campamento, "
                                                        + "y cualquier duda, escríbenos.")))
                        .withInsight(
                                "Stock y tallas",
                                "Saco de dormir Volcán -5° para un niño",
                                "PURCHASE",
                                "POSITIVE",
                                true,
                                List.of("Saco de dormir Volcán -5°"),
                                "Consultó si el saco Volcán -5° sirve para su hijo de 10 años y lo compró tras la recomendación de talla."),
                new DemoScript(
                                "Macarena Figueroa",
                                "macarena.figueroa@correo.test",
                                null,
                                "Tienda online",
                                "Postventa",
                                Outcome.CLOSED,
                                "Fernanda Díaz",
                                false,
                                3300,
                                List.of(
                                        visitor(
                                                0,
                                                "Hola, el saco de dormir Volcán -5° llegó con la cremallera trabada."),
                                        member(
                                                5,
                                                "Hola Macarena, lamento el problema. "
                                                        + "¿Puedes enviarme una foto de la cremallera y el número de pedido?"),
                                        visitor(12, "Pedido #47940. Te mando la foto en un momento."),
                                        member(
                                                16,
                                                "Recibí la foto, gracias. Es una cremallera defectuosa, así que lo cubrimos "
                                                        + "con la garantía y te enviamos un saco nuevo sin costo."),
                                        visitor(22, "Qué bien. ¿Tengo que devolver el que está malo?"),
                                        member(
                                                27,
                                                "Sí, te enviaremos una etiqueta de devolución. "
                                                        + "Cuando recibamos el saco, despachamos el nuevo."),
                                        visitor(33, "Perfecto, muchas gracias."),
                                        member(36, "Gracias a ti, Macarena. Que disfrutes tus salidas.")))
                        .withInsight(
                                "Garantía y fallas",
                                "Cremallera trabada del saco Volcán -5°",
                                "COMPLAINT",
                                "NEGATIVE",
                                true,
                                List.of("Saco de dormir Volcán -5°"),
                                "El saco llegó con la cremallera trabada; se cambió por uno nuevo con garantía y se envió etiqueta de devolución."),
                new DemoScript(
                                "Nicolás Espinoza",
                                null,
                                17654321,
                                "Tienda online",
                                "Despachos",
                                Outcome.CLOSED,
                                "Catalina Rojas",
                                false,
                                15000,
                                List.of(
                                        visitor(
                                                0,
                                                "Hola, hace diez días compré una mochila Cumbre 40L "
                                                        + "y todavía no llega. ¿Me ayudas?"),
                                        member(
                                                5,
                                                "Hola Nicolás, lo siento mucho. Revisemos el pedido. "
                                                        + "¿Me das el número de pedido?"),
                                        visitor(9, "Pedido #47655."),
                                        member(
                                                14,
                                                "Veo que el pedido quedó retenido por una dirección incompleta. "
                                                        + "¿Me confirmas la calle y el número?"),
                                        visitor(18, "Los Aromos 880, depto 12, Ñuñoa."),
                                        member(
                                                23,
                                                "Gracias. Ya corregimos la dirección. El pedido sale hoy por la tarde "
                                                        + "y te avisamos el seguimiento por este mismo chat."),
                                        visitor(30, "Muchas gracias, quedo atento."),
                                        member(34, "Gracias a ti, Nicolás. Que disfrutes la mochila cuando llegue.")))
                        .withInsight(
                                "Despacho y seguimiento",
                                "Pedido retenido por dirección incompleta",
                                "COMPLAINT",
                                "NEGATIVE",
                                true,
                                List.of("Mochila Cumbre 40L"),
                                "Llevaba diez días sin llegar porque la dirección estaba incompleta; se corrigió y el pedido salió esa tarde."),
                new DemoScript(
                                "Paula Riquelme",
                                "paula.riquelme@mail.test",
                                null,
                                "Tienda online",
                                "Postventa",
                                Outcome.CLOSED,
                                "Fernanda Díaz",
                                false,
                                1100,
                                List.of(
                                        visitor(
                                                0,
                                                "Hola, la mochila Cumbre 40L que compré tiene un cierre de bolsillo "
                                                        + "que se rompió al primer uso."),
                                        member(
                                                6,
                                                "Hola Paula, lamento eso. "
                                                        + "¿Me puedes enviar el número de pedido y una foto del cierre?"),
                                        visitor(11, "Pedido #48060. Ahí va la foto."),
                                        member(
                                                15,
                                                "Gracias, Paula. Confirmamos que es una falla de fabricación. "
                                                        + "¿Prefieres el reembolso del monto o un cambio por otra mochila?"),
                                        visitor(20, "Reembolso, por favor."),
                                        member(
                                                26,
                                                "Listo, el reembolso se hace a la misma tarjeta en unos 5 días hábiles. "
                                                        + "Te llegará un correo cuando esté procesado."),
                                        visitor(30, "Perfecto, gracias por la rapidez."),
                                        member(33, "Gracias a ti, Paula. Que tengas buen día.")))
                        .withInsight(
                                "Cambios y devoluciones",
                                "Cierre de bolsillo roto en la mochila",
                                "COMPLAINT",
                                "NEUTRAL",
                                true,
                                List.of("Mochila Cumbre 40L"),
                                "Cierre de bolsillo roto al primer uso; se confirmó falla de fabricación y se acordó reembolso a la misma tarjeta."),
                new DemoScript(
                                "Rodrigo Tapia",
                                "rodrigo.tapia@correo.test",
                                null,
                                "Tienda online",
                                "Ventas",
                                Outcome.CLOSED,
                                "Benjamín Muñoz",
                                false,
                                7200,
                                List.of(
                                        visitor(0, "Buenas, ¿tienen descuento al comprar más de un producto?"),
                                        member(
                                                3,
                                                "Hola Rodrigo. Por ahora no tenemos descuentos por cantidad, "
                                                        + "pero el envío es gratis sobre $49.990, así que puede convenir juntar productos."),
                                        visitor(
                                                8,
                                                "Ah, bueno. Estoy pensando en la chaqueta Torres Pro "
                                                        + "y el saco Volcán -5°."),
                                        member(
                                                12,
                                                "Entonces superas los $49.990 y el envío sale gratis. "
                                                        + "¿Qué talla necesitas? La chaqueta tiene L y XL en stock."),
                                        visitor(18, "L. Y el saco, ¿tiene talla?"),
                                        member(
                                                22,
                                                "El saco Volcán -5° no viene por talla, sino en largo regular y largo "
                                                        + "extendido. ¿Cuánto mides?"),
                                        visitor(27, "Mido 1,75, así que regular está bien."),
                                        member(
                                                31,
                                                "Perfecto, queda anotado. Si decides comprar hoy, escríbenos y te "
                                                        + "ayudamos con el pago. Que disfrutes el viaje, Rodrigo."),
                                        visitor(36, "Gracias, lo compro hoy mismo. ¡Buen día!")))
                        .withInsight(
                                "Promociones",
                                "Descuento al llevar varios productos",
                                "QUESTION",
                                "POSITIVE",
                                true,
                                List.of("Chaqueta Torres Pro", "Saco de dormir Volcán -5°"),
                                "Preguntó por descuentos por cantidad; se le explicó que no hay, pero el envío era gratis con su compra. Anunció que compraría hoy."),
                new DemoScript(
                                "Isidora Maldonado",
                                "isidora.maldonado@mail.test",
                                18321765,
                                "Tienda online",
                                "Despachos",
                                Outcome.CLOSED,
                                "Benjamín Muñoz",
                                false,
                                500,
                                List.of(
                                        visitor(0, "Hola, ¿hacen envíos a Chiloé?"),
                                        member(
                                                4,
                                                "Hola Isidora. Sí, despachamos a Chiloé por courier. Llega en 5 a 7 días "
                                                        + "hábiles y el envío es gratis desde $49.990."),
                                        visitor(9, "¿Y puedo cambiar la dirección después de comprar?"),
                                        member(
                                                13,
                                                "Mientras el pedido no haya salido de bodega, sí. "
                                                        + "Escríbenos con el número de pedido y la nueva dirección."),
                                        visitor(17, "Perfecto, gracias. Compro hoy mismo la mochila Cumbre 40L."),
                                        member(
                                                21,
                                                "Genial, Isidora. Que disfrutes la mochila. "
                                                        + "Si necesitas cambiar la dirección, escríbenos por aquí.")))
                        .withInsight(
                                "Despacho y seguimiento",
                                "Envío a Chiloé y cambio de dirección",
                                "PURCHASE",
                                "POSITIVE",
                                true,
                                List.of("Mochila Cumbre 40L"),
                                "Consultó envíos a Chiloé y si podía cambiar la dirección después de comprar; compró la mochila Cumbre 40L."),
                new DemoScript(
                                "Mauricio Saavedra",
                                null,
                                null,
                                "Tienda online",
                                "Postventa",
                                Outcome.CLOSED,
                                "Catalina Rojas",
                                false,
                                19000,
                                List.of(
                                        visitor(
                                                0,
                                                "Hola, las zapatillas Sendero GTX que compré tienen la membrana rota "
                                                        + "a los tres meses de uso."),
                                        member(
                                                6,
                                                "Hola Mauricio, lamentamos la falla. Como las zapatillas tienen garantía, "
                                                        + "lo revisamos. ¿Me indicas el número de pedido y la talla?"),
                                        visitor(11, "Pedido #47580, talla 43. ¿Tengo que llevarlas a algún lado?"),
                                        member(
                                                16,
                                                "No hace falta. Te enviamos una etiqueta de devolución por este chat y, "
                                                        + "cuando recibamos el par, te mandamos uno nuevo."),
                                        visitor(22, "Ok, ¿cuándo llega la etiqueta?"),
                                        member(
                                                25,
                                                "En unos minutos te la dejo en este mismo chat. Puedes imprimirla "
                                                        + "o mostrarla en el celular en cualquier sucursal del courier."),
                                        visitor(29, "Listo, ya la recibí. Gracias."),
                                        member(33, "Gracias a ti, Mauricio. Que las disfrutes en la próxima salida.")))
                        .withInsight(
                                "Garantía y fallas",
                                "Membrana rota de las zapatillas Sendero GTX",
                                "COMPLAINT",
                                "NEUTRAL",
                                false,
                                List.of("Zapatillas Sendero GTX"),
                                "Membrana rota a los tres meses de uso; se envió etiqueta de devolución y el cambio por un par nuevo quedó pendiente de recepción."),
                new DemoScript(
                                "Gonzalo Peña",
                                null,
                                13987654,
                                "Tienda online",
                                "Ventas",
                                Outcome.CLOSED,
                                "Javiera Soto",
                                false,
                                10500,
                                List.of(
                                        visitor(0, "Hola, ¿la carpa Altiplano 3P trae piquetas y cuerdas?"),
                                        member(
                                                3,
                                                "Hola Gonzalo. Sí, viene con set de piquetas, cuerdas de tensión y bolsa "
                                                        + "de transporte. ¿Para cuántas noches la necesitas?"),
                                        visitor(10, "Para unos cuatro días en el sur. ¿Aguanta viento fuerte?"),
                                        member(
                                                14,
                                                "Tiene buena resistencia si se arma con todas las cuerdas tensas y en un "
                                                        + "lugar protegido. Con viento muy fuerte, busca un sector resguardado."),
                                        visitor(19, "Ok, entonces la compro. ¿Cuál es el plazo de envío a Temuco?"),
                                        member(
                                                24,
                                                "A Temuco llega en 3 a 5 días hábiles. "
                                                        + "Como el total supera los $49.990, el envío es gratis."),
                                        visitor(28, "Gracias, ya compré."),
                                        member(32, "Gracias a ti, Gonzalo. Que disfrutes el sur.")))
                        .withInsight(
                                "Stock y tallas",
                                "Carpa Altiplano 3P para el sur",
                                "PURCHASE",
                                "POSITIVE",
                                true,
                                List.of("Carpa Altiplano 3P"),
                                "Preguntó por piquetas, viento y plazo a Temuco de la carpa Altiplano 3P; compró con envío gratis."),
                new DemoScript(
                                "Sebastián Orellana",
                                "sebastian.orellana@mail.test",
                                null,
                                "Tienda online",
                                "Despachos",
                                Outcome.CLOSED,
                                "Benjamín Muñoz",
                                false,
                                2300,
                                List.of(
                                        visitor(
                                                0,
                                                "Hola, hice el pedido #48020 y no me llegó el correo "
                                                        + "de confirmación de envío."),
                                        member(
                                                5,
                                                "Hola Sebastián. Revisé y el pedido #48020 salió ayer. "
                                                        + "El correo lo enviamos a la dirección que indicaste al comprar."),
                                        visitor(
                                                10,
                                                "Ah, es que escribí mal mi correo al comprar. ¿Lo puedes corregir?"),
                                        member(
                                                16,
                                                "Claro, corregimos tu correo y te reenviamos el número de seguimiento."),
                                        visitor(21, "Perfecto, ya llegó. Gracias."),
                                        member(
                                                25,
                                                "Excelente, Sebastián. Que disfrutes la compra, "
                                                        + "y cualquier cosa, escríbenos.")))
                        .withInsight(
                                "Otro",
                                "Correo mal escrito en el pedido #48020",
                                "OTHER",
                                "POSITIVE",
                                true,
                                List.of(),
                                "Corrigió el correo de su pedido #48020 y recibió de nuevo el número de seguimiento."),

                // CLOSED: the assistant answered first and handed over to the team (Tienda online)
                new DemoScript(
                                "Ignacia Zúñiga",
                                "ignacia.zuniga@correo.test",
                                17456123,
                                "Tienda online",
                                "Ventas",
                                Outcome.CLOSED,
                                "Javiera Soto",
                                false,
                                11700,
                                List.of(
                                        visitor(
                                                0,
                                                "Hola, ¿cuánto demora el envío de la chaqueta Torres Pro a Viña del Mar?"),
                                        assistant(
                                                1,
                                                "¡Hola! Los envíos a regiones demoran entre 3 y 5 días hábiles, por Chilexpress "
                                                        + "o Starken. ¿Quieres saber también sobre el envío gratis?"),
                                        visitor(
                                                3,
                                                "Sí, por favor. ¿Y cuánto cuesta si la compro sola? "
                                                        + "Prefiero que me atienda una persona."),
                                        assistant(
                                                4,
                                                "Las compras sobre $49.990 tienen envío gratis; bajo ese monto, el envío cuesta "
                                                        + "desde $3.990 según la comuna. Te derivo con una persona del equipo."),
                                        member(
                                                9,
                                                "Hola Ignacia, soy Javiera, de Ventas. ¿Qué talla usas normalmente en chaquetas?"),
                                        visitor(
                                                12,
                                                "Normalmente uso M, pero quiero una chaqueta para usar con capas debajo."),
                                        member(
                                                15,
                                                "Entonces te conviene la L: la Torres Pro tiene horma regular, así que con capas "
                                                        + "debajo queda cómoda. Te dejo el carrito listo para confirmar."),
                                        visitor(19, "Perfecto, la pido en L. Gracias, Javiera."),
                                        member(
                                                22,
                                                "Gracias a ti, Ignacia. Cualquier duda con el pedido, escríbenos por aquí.")))
                        .withHandoff(
                                "El cliente pidió hablar con una persona.",
                                "Quiere la chaqueta Torres Pro para Viña del Mar y pregunta por el envío.")
                        .withInsight(
                                "Despacho y seguimiento",
                                "Envío a Viña del Mar y envío gratis",
                                "QUESTION",
                                "NEUTRAL",
                                true,
                                List.of("Chaqueta Torres Pro"),
                                "Preguntó por el plazo y el costo de envío a Viña del Mar; pidió una persona y decidió comprar la talla L."),
                new DemoScript(
                                "Ricardo Alarcón",
                                "ricardo.alarcon@mail.test",
                                null,
                                "Tienda online",
                                "Postventa",
                                Outcome.CLOSED,
                                "Fernanda Díaz",
                                false,
                                13900,
                                List.of(
                                        visitor(
                                                0,
                                                "Hola, compré el saco de dormir Volcán -5° hace cinco meses y el cierre "
                                                        + "ya no sube bien."),
                                        member(
                                                5,
                                                "Hola Ricardo, lamento el problema. Como el saco tiene 12 meses de garantía, "
                                                        + "lo revisamos. ¿Me puedes enviar una foto del cierre y el número de pedido?"),
                                        visitor(10, "Pedido #47811. Te mando la foto ahora."),
                                        member(
                                                15,
                                                "Recibida la foto, gracias. Es una falla de fabricación del cierre, así que "
                                                        + "cubrimos el cambio con garantía sin costo."),
                                        visitor(20, "Qué bueno. ¿Tengo que devolver el saco?"),
                                        member(
                                                24,
                                                "Sí, te enviamos la etiqueta de devolución por correo. Cuando recibamos el saco, "
                                                        + "despachamos el nuevo."),
                                        visitor(29, "Listo, muchas gracias."),
                                        member(32, "A ti, Ricardo. Que disfrutes tus salidas.")))
                        .withInsight(
                                "Garantía y fallas",
                                "Cierre del saco Volcán -5° que no sube",
                                "COMPLAINT",
                                "POSITIVE",
                                true,
                                List.of("Saco de dormir Volcán -5°"),
                                "Cierre defectuoso a los cinco meses; dentro de los 12 meses de garantía se cambió el saco sin costo."),
                new DemoScript(
                                "Marcela Ortiz",
                                "marcela.ortiz@correo.test",
                                null,
                                "Outlet",
                                "Ventas",
                                Outcome.CLOSED,
                                "Javiera Soto",
                                false,
                                16800,
                                List.of(
                                        visitor(
                                                0,
                                                "Hola, ¿la chaqueta Cerro Negro del outlet se puede pagar en cuotas?"),
                                        member(
                                                4,
                                                "Hola Marcela. Sí, en compras sobre $79.990 puedes pagar hasta en 6 cuotas "
                                                        + "sin interés con tarjeta de crédito o débito, con Webpay."),
                                        visitor(8, "Perfecto. ¿Y la talla M todavía está?"),
                                        member(
                                                12,
                                                "Revisé y queda talla M en el outlet, así que puedes comprarla hoy mismo."),
                                        visitor(15, "Listo, la compro con cuotas. Gracias, Javiera."),
                                        member(18, "Gracias a ti, Marcela. Que disfrutes la chaqueta.")))
                        .withInsight(
                                "Pagos y precios",
                                "Pago en cuotas de la chaqueta Cerro Negro del outlet",
                                "QUESTION",
                                "POSITIVE",
                                true,
                                List.of("Chaqueta Cerro Negro"),
                                "Preguntó si podía pagar en cuotas una chaqueta del outlet; se le explicó el pago en 6 cuotas sin interés y compró la talla M."),
                new DemoScript(
                                "Jorge Villalobos",
                                null,
                                10234567,
                                "Tienda online",
                                "Despachos",
                                Outcome.CLOSED,
                                "Benjamín Muñoz",
                                false,
                                19500,
                                List.of(
                                        visitor(0, "Hola, ¿cuánto demora el despacho a Santiago?"),
                                        assistant(
                                                1,
                                                "Hola, a Santiago el despacho demora entre 1 y 2 días hábiles, por Chilexpress o "
                                                        + "Starken. ¿En qué más te puedo ayudar?"),
                                        visitor(
                                                3,
                                                "Hice el pedido #48233 hace cuatro días y no me ha llegado el seguimiento. "
                                                        + "¿Me ayudas a revisarlo?"),
                                        assistant(
                                                4,
                                                "Lo siento por la espera. No tengo acceso a los pedidos, así que te derivo a una "
                                                        + "persona del equipo de Despachos para revisar tu pedido."),
                                        member(
                                                9,
                                                "Hola Jorge, soy Benjamín, de Despachos. Ya estoy revisando el pedido #48233 con el courier."),
                                        visitor(
                                                12,
                                                "Gracias. ¿Me puedes avisar por aquí cuando tenga el número de seguimiento?"),
                                        member(
                                                16,
                                                "Claro. Apenas el courier nos confirme la salida, te escribimos por este mismo "
                                                        + "chat y por correo.")))
                        .withHandoff(
                                "El cliente necesita revisar un pedido puntual.",
                                "Pedido #48233 sin número de seguimiento a los cuatro días; pregunta por el plazo.")
                        .withInsight(
                                "Despacho y seguimiento",
                                "Revisión de un pedido sin seguimiento",
                                "QUESTION",
                                "NEUTRAL",
                                false,
                                List.of(),
                                "Preguntó por el envío a Santiago y por el pedido #48233; la asistente lo derivó a Despachos."),
                new DemoScript(
                                "Paola Estrada",
                                "paola.estrada@mail.test",
                                null,
                                "Tienda online",
                                "Despachos",
                                Outcome.CLOSED,
                                "Benjamín Muñoz",
                                false,
                                22300,
                                List.of(
                                        visitor(
                                                0,
                                                "Hola, hice un pedido ayer. ¿Puedo retirarlo en la tienda de Providencia?"),
                                        member(
                                                4,
                                                "Hola Paola. Sí, puedes retirarlo en Av. Providencia 2124, de lunes a sábado "
                                                        + "de 10:00 a 20:00. El pedido queda listo en 24 horas hábiles."),
                                        visitor(
                                                7,
                                                "Perfecto. ¿Me avisan cuando esté listo, al mismo correo de la compra?"),
                                        member(
                                                10,
                                                "Sí, te llega un correo al mismo email de la compra. Revisa también la carpeta de spam."),
                                        visitor(14, "Listo, gracias."),
                                        member(17, "Gracias a ti, Paola. Que tengas buen día.")))
                        .withInsight(
                                "Despacho y seguimiento",
                                "Retiro en tienda en Providencia",
                                "QUESTION",
                                "POSITIVE",
                                true,
                                List.of(),
                                "Quería retirar en la tienda de Providencia un pedido de ayer; se le indicó el horario y el aviso por correo."),
                new DemoScript(
                                "Héctor Valdés",
                                null,
                                null,
                                "Outlet",
                                "Postventa",
                                Outcome.CLOSED,
                                "Tomás Herrera",
                                false,
                                24900,
                                List.of(
                                        visitor(
                                                0,
                                                "Hola, compré una mochila Cumbre 40L en el outlet hace 12 días. "
                                                        + "¿Todavía la puedo devolver?"),
                                        member(
                                                4,
                                                "Hola Héctor. Sí, las compras del outlet tienen 30 días para devolución, siempre "
                                                        + "que la mochila esté sin uso y con etiquetas."),
                                        visitor(8, "Está sin uso, con las etiquetas. ¿Qué tengo que hacer?"),
                                        member(
                                                12,
                                                "Envíame el número de pedido o la boleta, y te mando la etiqueta de devolución por correo."),
                                        visitor(16, "El pedido es #47866. Gracias."),
                                        member(
                                                20,
                                                "Recibido. Cuando recibamos la mochila, el reembolso se hace a la misma tarjeta "
                                                        + "en 5 a 10 días hábiles."),
                                        visitor(24, "Perfecto, muchas gracias."),
                                        member(27, "A ti, Héctor. Que tengas buen día.")))
                        .withInsight(
                                "Cambios y devoluciones",
                                "Devolución de una mochila del outlet",
                                "QUESTION",
                                "NEUTRAL",
                                true,
                                List.of("Mochila Cumbre 40L"),
                                "Quería devolver una mochila del outlet a los 12 días; se le explicó el plazo de 30 días y el reembolso a su tarjeta."),
                new DemoScript(
                                "Ana Lucía Mardones",
                                "ana.mardones@correo.test",
                                null,
                                "Tienda online",
                                "Postventa",
                                Outcome.CLOSED,
                                "Fernanda Díaz",
                                false,
                                33100,
                                List.of(
                                        visitor(
                                                0,
                                                "Hola, compré la chaqueta Torres Pro en M. ¿Cuánto tiempo tengo para cambiarla "
                                                        + "si no me queda?"),
                                        assistant(
                                                1,
                                                "Hola, tienes 30 días desde la compra para cambiarla. Necesitas la boleta o el "
                                                        + "número de pedido, y el producto debe estar sin uso y con etiquetas. "
                                                        + "El primer cambio de talla es gratis."),
                                        visitor(
                                                4,
                                                "Gracias. Oye, el cierre de la chaqueta se traba a la mitad y no sube. Es nueva."),
                                        assistant(
                                                5,
                                                "Lamento el problema. Un reclamo por un producto defectuoso lo revisa una persona "
                                                        + "de Postventa, así que te derivo ahora mismo."),
                                        member(
                                                9,
                                                "Hola Ana Lucía, soy Fernanda, de Postventa. Lamento que el cierre falle tan "
                                                        + "pronto. ¿Me mandas una foto y el número de pedido?"),
                                        visitor(13, "Te mando la foto en un rato. El pedido es #48198."),
                                        member(
                                                17,
                                                "Gracias. Con la foto abrimos la garantía. Te llegará un correo con la etiqueta "
                                                        + "para enviarnos la chaqueta sin costo."),
                                        visitor(22, "Perfecto, gracias. Ya te mandé la foto."),
                                        member(26, "Recibida, Ana Lucía. Te escribiremos cuando la etiqueta salga.")))
                        .withHandoff(
                                "Reclamo por un producto defectuoso.",
                                "Chaqueta Torres Pro nueva con el cierre trabado; pide revisar la garantía.")
                        .withInsight(
                                "Garantía y fallas",
                                "Cierre de la chaqueta Torres Pro trabado",
                                "COMPLAINT",
                                "NEGATIVE",
                                true,
                                List.of("Chaqueta Torres Pro"),
                                "Chaqueta nueva con el cierre trabado; la asistente derivó el reclamo y Postventa abrió la garantía con etiqueta sin costo."),
                new DemoScript(
                                "Patricio Órdenes",
                                "patricio.ordenes@mail.test",
                                null,
                                "Tienda online",
                                "Ventas",
                                Outcome.CLOSED,
                                "Benjamín Muñoz",
                                false,
                                35800,
                                List.of(
                                        visitor(0, "Hola, ¿la carpa Altiplano 3P sigue disponible en naranjo?"),
                                        member(
                                                3,
                                                "Hola Patricio. Sí, la Altiplano 3P está en naranjo y en verde, y hay stock en naranjo."),
                                        visitor(7, "Excelente. ¿También se puede pagar con transferencia?"),
                                        member(
                                                10,
                                                "Sí, aceptamos transferencia y tarjetas. Si pagas por transferencia, te envío "
                                                        + "los datos ahora mismo."),
                                        visitor(14, "Perfecto, la transfiero hoy."),
                                        member(
                                                18,
                                                "Gracias, Patricio. Cuando recibamos la transferencia, despachamos la carpa. "
                                                        + "Que disfrutes el campamento.")))
                        .withInsight(
                                "Stock y tallas",
                                "Disponibilidad de la carpa Altiplano 3P en naranjo",
                                "PURCHASE",
                                "POSITIVE",
                                true,
                                List.of("Carpa Altiplano 3P"),
                                "Consultó stock en naranjo de la carpa Altiplano 3P; había disponibilidad y decidió pagar por transferencia."),
                new DemoScript(
                                "Yasna Miranda",
                                "yasna.miranda@correo.test",
                                null,
                                "Tienda online",
                                "Ventas",
                                Outcome.CLOSED,
                                "Javiera Soto",
                                false,
                                38200,
                                List.of(
                                        visitor(
                                                0,
                                                "Hola, me cobraron dos veces la mochila Cumbre 40L. Aparecen dos cargos en mi tarjeta."),
                                        member(
                                                5,
                                                "Hola Yasna, lo siento mucho. ¿Me das el número de pedido y los últimos cuatro dígitos de la tarjeta?"),
                                        visitor(9, "Pedido #48075. Tarjeta terminada en 4410."),
                                        member(
                                                15,
                                                "Gracias. Revisé y veo dos cargos por el mismo pedido. Ya solicitamos la anulación "
                                                        + "del cargo repetido."),
                                        visitor(18, "¿Cuándo me devuelven la plata?"),
                                        member(
                                                23,
                                                "La devolución puede demorar de 5 a 10 días hábiles en reflejarse en tu tarjeta. "
                                                        + "Te avisamos por correo cuando esté procesada."),
                                        visitor(27, "Ok. Espero que sea rápido."),
                                        member(
                                                30,
                                                "Entiendo, Yasna. Gracias por avisarnos. Cualquier novedad te escribimos por correo.")))
                        .withInsight(
                                "Pagos y precios",
                                "Cobro duplicado de la mochila Cumbre 40L",
                                "COMPLAINT",
                                "NEGATIVE",
                                false,
                                List.of("Mochila Cumbre 40L"),
                                "Doble cargo por un mismo pedido; se pidió anular el cobro repetido y la devolución quedó en trámite."),
                new DemoScript(
                                "Rafael Cáceres",
                                "rafael.caceres@mail.test",
                                null,
                                "Tienda online",
                                "Ventas",
                                Outcome.CLOSED,
                                "Benjamín Muñoz",
                                false,
                                42500,
                                List.of(
                                        visitor(0, "Hola, ¿qué talla de saco Volcán -5° me sirve si mido 1,88 m?"),
                                        assistant(
                                                1,
                                                "El saco Volcán -5° tiene largo regular hasta 1,80 m y largo L hasta 1,95 m. "
                                                        + "Con 1,88 m te conviene el largo L."),
                                        visitor(3, "Ok. Y si no me sirve después, ¿lo puedo cambiar?"),
                                        assistant(
                                                4,
                                                "Sí, tienes 30 días desde la compra para cambiarlo. El producto debe estar sin uso "
                                                        + "y con etiquetas, y el primer cambio de talla es gratis."),
                                        visitor(
                                                6,
                                                "Perfecto. Intenté pagar con tarjeta y Webpay me rechazó la compra. ¿Qué hago?"),
                                        assistant(
                                                7,
                                                "Lamento el inconveniente. Los problemas con pagos los revisa una persona del "
                                                        + "equipo, así que te derivo ahora mismo."),
                                        member(
                                                11,
                                                "Hola Rafael, soy Benjamín, de Ventas. Vi que Webpay rechazó el pago del saco "
                                                        + "Volcán -5°. ¿Quieres intentar con otra tarjeta o prefieres transferencia?"),
                                        visitor(15, "Mejor transferencia, por favor."),
                                        member(
                                                18,
                                                "Listo, te envío los datos de transferencia ahora mismo. Cuando llegue el pago, "
                                                        + "despachamos el saco."),
                                        visitor(22, "Perfecto, ya transferí. Gracias."),
                                        member(26, "Recibido, Rafael. Que disfrutes el saco en tus salidas.")))
                        .withHandoff(
                                "El cliente tiene un problema con un pago.",
                                "Tarjeta rechazada en Webpay al comprar el saco Volcán -5°; pide pagar por transferencia.")
                        .withInsight(
                                "Pagos y precios",
                                "Pago rechazado en Webpay",
                                "COMPLAINT",
                                "NEUTRAL",
                                true,
                                List.of("Saco de dormir Volcán -5°"),
                                "La tarjeta fue rechazada al comprar el saco Volcán -5°; la asistente lo derivó y se acordó pagar por transferencia."),
                new DemoScript(
                                "Carmen Gloria Peñaloza",
                                null,
                                null,
                                "Tienda online",
                                "Postventa",
                                Outcome.CLOSED,
                                "Fernanda Díaz",
                                false,
                                45000,
                                List.of(
                                        visitor(
                                                0,
                                                "Hola, la carpa Altiplano 3P llegó con una varilla rota en el arco."),
                                        member(
                                                5,
                                                "Hola Carmen Gloria, lamento el problema. ¿Me puedes enviar una foto de la varilla y el número de pedido?"),
                                        visitor(10, "Pedido #47999. Ahí va la foto."),
                                        member(
                                                14,
                                                "Gracias. Es una falla de fabricación dentro de los 12 meses de garantía de la "
                                                        + "carpa, así que te enviamos una varilla nueva sin costo."),
                                        visitor(20, "Qué alivio. ¿Cuánto demora?"),
                                        member(
                                                24,
                                                "Entre 1 y 2 días hábiles si estás en Santiago, y de 3 a 5 si estás en regiones. "
                                                        + "Te avisaremos por correo cuando salga."),
                                        visitor(28, "Perfecto, gracias por la rapidez."),
                                        member(31, "A ti, Carmen Gloria. Que disfrutes la carpa.")))
                        .withInsight(
                                "Garantía y fallas",
                                "Varilla rota de la carpa Altiplano 3P",
                                "COMPLAINT",
                                "POSITIVE",
                                true,
                                List.of("Carpa Altiplano 3P"),
                                "Varilla rota al llegar; dentro de los 12 meses de garantía se envió una varilla nueva sin costo."),
                new DemoScript(
                                "Nelson Parra",
                                "nelson.parra@correo.test",
                                null,
                                "Outlet",
                                "Ventas",
                                Outcome.CLOSED,
                                "Javiera Soto",
                                false,
                                47900,
                                List.of(
                                        visitor(
                                                0,
                                                "Hola, compré unas zapatillas Sendero GTX del outlet. "
                                                        + "¿Cuánto demora el envío a Punta Arenas?"),
                                        member(
                                                4,
                                                "Hola Nelson. A regiones el despacho demora de 3 a 5 días hábiles, por Chilexpress "
                                                        + "o Starken. ¿Me confirmas la dirección completa para revisar el plazo?"),
                                        visitor(9, "Av. Bulnes 0450, depto 3, Punta Arenas. ¿Ahí llega igual?"),
                                        member(
                                                14,
                                                "Sí, llega igual, aunque en algunas zonas extremas el plazo puede extenderse. "
                                                        + "Lo confirmamos con el courier y te escribimos por correo."),
                                        visitor(18, "Ok, quedo atento. ¿Me avisas por aquí si hay cambios?"),
                                        member(22, "Claro, Nelson. Te escribimos por este chat y por correo.")))
                        .withInsight(
                                "Despacho y seguimiento",
                                "Envío a Punta Arenas de un pedido del outlet",
                                "QUESTION",
                                "NEUTRAL",
                                false,
                                List.of("Zapatillas Sendero GTX"),
                                "Consultó el plazo de envío a Punta Arenas; quedó pendiente de confirmar la dirección con el courier."),

                // AI: the assistant is attending these two right now (Tienda online)
                new DemoScript(
                        "Gustavo Pinto",
                        "gustavo.pinto@mail.test",
                        null,
                        "Tienda online",
                        "Ventas",
                        Outcome.AI,
                        null,
                        false,
                        6,
                        List.of(
                                visitor(0, "Hola, ¿la carpa Altiplano 3P sirve para dos personas con su equipaje?"),
                                assistant(
                                        1,
                                        "Hola, soy relAI, el asistente de Andes Outdoor. La carpa Altiplano 3P es para tres "
                                                + "personas, así que para dos sobra espacio. Pesa 2,9 kg y tiene doble techo."),
                                visitor(3, "Y si hay viento fuerte en la cordillera, ¿aguanta?"))),
                new DemoScript(
                        "Mónica Vergara",
                        "monica.vergara@correo.test",
                        null,
                        "Tienda online",
                        "Ventas",
                        Outcome.AI,
                        null,
                        false,
                        3,
                        List.of(
                                visitor(0, "Hola, ¿tienen la chaqueta Torres Pro en talla XL?"),
                                assistant(
                                        1,
                                        "Sí, la Torres Pro va de la S a la XXL. Es de horma regular: si estás entre dos "
                                                + "tallas y usarás capas debajo, conviene elegir la mayor. ¿Cuál es tu medida de pecho?"))),

                // WAITING: the assistant handed them over to the queue (Tienda online)
                new DemoScript(
                                "Lorena Pacheco",
                                "lorena.pacheco@correo.test",
                                null,
                                "Tienda online",
                                "Despachos",
                                Outcome.WAITING,
                                null,
                                false,
                                18,
                                List.of(
                                        visitor(0, "Hola, ¿cuánto demora el despacho a Concepción?"),
                                        assistant(
                                                1,
                                                "Hola, a regiones el despacho demora entre 3 y 5 días hábiles, por Chilexpress o "
                                                        + "Starken. Si tu compra supera $49.990, el envío es gratis."),
                                        visitor(
                                                3,
                                                "Gracias. Hice el pedido #48267 hace cuatro días y todavía dice 'preparando'. "
                                                        + "¿Me pueden decir por qué?"),
                                        assistant(
                                                4,
                                                "Entiendo. No tengo acceso a los pedidos, así que para revisar el pedido #48267 "
                                                        + "te derivo a una persona del equipo de Despachos.")))
                        .withHandoff(
                                "El cliente necesita revisar un pedido puntual.",
                                "Pedido #48267 en estado preparando hace cuatro días; quiere saber por qué no ha salido."),
                new DemoScript(
                                "Ximena Sáez",
                                "ximena.saez@mail.test",
                                null,
                                "Tienda online",
                                "Postventa",
                                Outcome.WAITING,
                                null,
                                false,
                                11,
                                List.of(
                                        visitor(0, "Buenas, ¿la mochila Cumbre 40L tiene garantía?"),
                                        assistant(
                                                1,
                                                "Sí, las mochilas tienen 6 meses de garantía por fallas de fabricación. Para "
                                                        + "revisarla necesitas fotos del producto y la boleta."),
                                        visitor(
                                                3,
                                                "Se me rompió el cierre principal de la mochila. ¿Me la pueden cambiar?"),
                                        assistant(
                                                4,
                                                "Lamento el problema. Un reclamo por un producto defectuoso lo revisa una persona "
                                                        + "de Postventa, así que te derivo ahora mismo.")))
                        .withHandoff(
                                "Reclamo por un producto defectuoso.",
                                "Cierre principal de la mochila Cumbre 40L roto; pide cambio."),

                // ASSIGNED: the assistant handed it over and Javiera Soto took it; still open (Tienda online)
                new DemoScript(
                                "Bárbara Núñez",
                                "barbara.nunez@correo.test",
                                null,
                                "Tienda online",
                                "Ventas",
                                Outcome.ASSIGNED,
                                "Javiera Soto",
                                true,
                                30,
                                List.of(
                                        visitor(0, "Hola, ¿el saco Volcán -5° sirve para dormir a 0 °C?"),
                                        assistant(
                                                1,
                                                "El saco Volcán -5° tiene confort de 0 °C y límite de -5 °C, así que sí sirve para "
                                                        + "dormir a 0 °C."),
                                        visitor(
                                                3,
                                                "Mido 1,88 m. ¿Qué largo me conviene? Prefiero que me ayude alguien del equipo."),
                                        assistant(
                                                4,
                                                "Con 1,88 m te conviene el largo L, que llega hasta 1,95 m. Te derivo con una "
                                                        + "persona del equipo de Ventas."),
                                        member(
                                                8,
                                                "Hola Bárbara, soy Javiera, de Ventas. Vi tu consulta por el saco Volcán -5°. "
                                                        + "El largo L es el adecuado para tu estatura."),
                                        visitor(11, "Gracias, Javiera. ¿Tienen stock del largo L ahora?"),
                                        member(
                                                15,
                                                "Sí, hay stock del largo L. Si quieres, te dejo el enlace directo para comprarlo."),
                                        visitor(19, "Perfecto, lo reviso esta noche y te escribo.")))
                        .withHandoff(
                                "El cliente pidió hablar con una persona.",
                                "Mide 1,88 m; quiere el saco Volcán -5° en largo L y revisar el stock."));
    }

    static List<DemoScript> cafeOrigen() {
        return List.of(
                // WAITING: nobody has taken it yet
                new DemoScript(
                        "Gabriela Ponce",
                        "gabriela.ponce@correo.test",
                        null,
                        "Tienda online",
                        "Atención",
                        Outcome.WAITING,
                        null,
                        false,
                        20,
                        List.of(
                                visitor(0, "Hola, ¿el café de Etiopía es de cosecha de este año?"),
                                visitor(2, "Lo quiero para regalar esta semana. ¿Alcanza a llegar?"))),

                // ASSIGNED, unread: the visitor wrote after the last reply
                new DemoScript(
                        "Esteban Vidal",
                        "esteban.vidal@mail.test",
                        15872211,
                        "Tienda online",
                        "Atención",
                        Outcome.ASSIGNED,
                        "Pablo Contreras",
                        true,
                        60,
                        List.of(
                                visitor(
                                        0,
                                        "Hola, compré la suscripción mensual, pero la bolsa de este mes "
                                                + "llegó molida y yo la quería en grano."),
                                member(
                                        5,
                                        "Hola Esteban, lo revisamos. ¿Me confirmas el número de pedido "
                                                + "y si tienes molinillo en casa?"),
                                visitor(9, "Pedido #2217. No tengo molinillo, por eso la pedí en grano."),
                                member(
                                        14,
                                        "Gracias por avisarnos. Te enviamos la bolsa del próximo envío en grano, "
                                                + "sin costo. ¿Te acomoda?"),
                                visitor(21, "Sí, gracias. ¿Cuándo sale?"))),

                // CLOSED: full conversations, resolved and closed with a goodbye
                new DemoScript(
                        "Lucía Brito",
                        "lucia.brito@correo.test",
                        13548910,
                        "Tienda online",
                        "Atención",
                        Outcome.CLOSED,
                        "Pablo Contreras",
                        false,
                        2000,
                        List.of(
                                visitor(
                                        0,
                                        "Hola, quiero comprar el molinillo Brisa Manual. "
                                                + "¿Sirve para prensa francesa?"),
                                member(
                                        4,
                                        "Hola Lucía. Sí, el molinillo Brisa Manual tiene molienda gruesa, ideal "
                                                + "para prensa francesa. Puedes ajustarlo según el tiempo de extracción."),
                                visitor(9, "Perfecto. ¿Tiene garantía?"),
                                member(
                                        13,
                                        "Tiene garantía de un año por defectos de fabricación. "
                                                + "Los detalles están en la ficha del producto."),
                                visitor(18, "Listo, lo compro entonces. Gracias."),
                                member(
                                        22,
                                        "Gracias por tu compra, Lucía. Que disfrutes tu primer café molido "
                                                + "en casa."))),
                new DemoScript(
                        "Martín Quiroga",
                        null,
                        17902244,
                        "Tienda online",
                        "Atención",
                        Outcome.CLOSED,
                        "Pablo Contreras",
                        false,
                        7000,
                        List.of(
                                visitor(0, "Hola, quiero pausar mi suscripción de café porque estaré un mes fuera."),
                                member(
                                        6,
                                        "Hola Martín. Podemos pausarla por aquí. "
                                                + "¿Desde qué fecha necesitas la pausa y hasta cuándo?"),
                                visitor(10, "Desde el 3 del próximo mes hasta el 3 del siguiente."),
                                member(
                                        15,
                                        "Listo, pausamos la suscripción desde el 3 del próximo mes y la "
                                                + "reactivamos automáticamente el día que indicas. "
                                                + "No se cobrará durante la pausa."),
                                visitor(21, "Excelente, gracias por la ayuda."),
                                member(
                                        25,
                                        "A ti, Martín. Que disfrutes el viaje, y nos vemos con el café de vuelta."))));
    }
}

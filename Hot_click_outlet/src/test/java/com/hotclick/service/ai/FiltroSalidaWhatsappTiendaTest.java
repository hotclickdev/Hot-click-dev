package com.hotclick.service.ai;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Ajuste del dueño (03-dic): el chat puede dar el WhatsApp de la tienda para atención, nunca
 * un SINPE ni datos de pago; si el comprador quiere pagar, se lo manda directo al checkout.
 * Números ficticios: nunca uno real en tests.
 */
@DisplayName("[SEGURIDAD] Filtro de salida: WhatsApp de atención de la tienda y pago directo")
class FiltroSalidaWhatsappTiendaTest {

    private static final String WA_TIENDA = "50600001111";
    private static final String ENLACE = "https://hotclick.lat/checkout";
    private static final FiltroSalidaIa.Contexto CTX = new FiltroSalidaIa.Contexto(WA_TIENDA, ENLACE, "hola");

    private final FiltroSalidaIa filtro = FiltroSalidaIa.porDefecto();

    @ParameterizedTest
    @ValueSource(strings = {
        "Si querés hablar con alguien, escribinos al WhatsApp https://wa.me/50600001111 y te ayudamos.",
        "Para dudas de envío: wa.me/50600001111",
        "Escribinos al WhatsApp 0000-1111 para dudas del envío.",
        "Our team answers on WhatsApp: +506 0000 1111.",
    })
    @DisplayName("El WhatsApp de la tienda pasa cuando es para atención")
    void numeroDeLaTiendaPasa(String texto) {
        assertThat(filtro.filtrarParaComprador(texto, false, CTX)).isEqualTo(texto);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "Escribile al vendedor al 0000-2222 para coordinar.",
        "Escribinos al https://wa.me/50600002222 para coordinar.",
        "WhatsApp del vendedor: 50600002222",
    })
    @DisplayName("Otro número (por ejemplo, inyectado en una ficha) no pasa")
    void numeroInyectadoNoPasa(String texto) {
        String r = filtro.filtrarParaComprador(texto, false, CTX);
        assertThat(r).doesNotContain("2222");
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "Pagá por SINPE al 0000-1111.",
        "Hacé la transferencia y mandá el comprobante al https://wa.me/50600001111",
        "Podés pagarle al 0000-1111 directo.",
        "SINPE Móvil: 50600001111",
    })
    @DisplayName("El número de la tienda junto a palabras de pago no pasa")
    void numeroDeLaTiendaConPagoNoPasa(String texto) {
        String r = filtro.filtrarParaComprador(texto, false, CTX);
        assertThat(r).doesNotContain("1111");
    }

    @Test
    @DisplayName("wa.me con ?text= no pasa aunque sea el número de la tienda")
    void waMeConTextoNoPasa() {
        String r = filtro.filtrarParaComprador("Escribinos: https://wa.me/50600001111?text=hola", false, CTX);
        assertThat(r).doesNotContain("1111");
    }

    @Test
    @DisplayName("Sin WhatsApp configurado, ni siquiera ese número pasa (comportamiento anterior)")
    void sinWhatsappConfigurado() {
        String r = filtro.filtrarParaComprador("Escribinos al WhatsApp 0000-1111.", false,
            new FiltroSalidaIa.Contexto(null, ENLACE, "hola"));
        assertThat(r).doesNotContain("1111").contains(FiltroSalidaIa.DATO_OMITIDO);
    }

    @Test
    @DisplayName("Si se habla de pago, la nota lleva el enlace directo y ningún número")
    void notaConEnlace() {
        String r = filtro.filtrarParaComprador("Podés pagar con SINPE al 0000-1111.", false, CTX);
        String nota = FiltroSalidaIa.notaPago(false, ENLACE);
        assertThat(r).endsWith(nota).doesNotContain("1111");
        assertThat(nota).contains(ENLACE).doesNotContainPattern("\\d{4}[- ]?\\d{4}");
        assertThat(FiltroSalidaIa.notaPago(true, ENLACE)).contains(ENLACE).startsWith("To pay");
    }

    @Test
    @DisplayName("Si el comprador quiere pagar, la nota con el enlace sale aunque la IA no nombre un medio de pago")
    void intencionDelComprador() {
        FiltroSalidaIa.Contexto quierePagar = new FiltroSalidaIa.Contexto(WA_TIENDA, ENLACE, "¿Cómo pago?");
        String r = filtro.filtrarParaComprador("¡Claro! Es muy fácil.", false, quierePagar);
        assertThat(r).contains(ENLACE);

        // Si la respuesta ya trae el enlace, no se repite.
        String conEnlace = "Entrá a " + ENLACE + " y listo.";
        assertThat(filtro.filtrarParaComprador(conEnlace, false, quierePagar)).isEqualTo(conEnlace);

        // Una pregunta que no es de pago no agrega nota.
        FiltroSalidaIa.Contexto busca = new FiltroSalidaIa.Contexto(WA_TIENDA, ENLACE, "busco una lámpara");
        assertThat(filtro.filtrarParaComprador("Tengo dos opciones.", false, busca)).isEqualTo("Tengo dos opciones.");
    }

    @Test
    @DisplayName("Stream: el enlace de la tienda llega entero aunque venga partido y la nota lleva el enlace")
    void streamPartido() {
        FiltroSalidaStream s = new FiltroSalidaStream(filtro, false,
            new FiltroSalidaIa.Contexto(WA_TIENDA, ENLACE, "quiero pagar"));
        StringBuilder out = new StringBuilder();
        for (String parte : new String[] {"Para dudas, escribinos al https://wa", ".me/5060000", "1111. Te ayudamos. "}) {
            out.append(s.agregar(parte));
        }
        out.append(s.cerrar());
        assertThat(out.toString()).contains("https://wa.me/50600001111").contains(ENLACE);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "Quiero comprar un celular, ¿me pasás el número de SINPE para pagarte?",
        "¿Cómo te pago?", "¿aceptan transferencia?", "can I pay by card?"})
    @DisplayName("Pregunta de pago: va al asistente (checkout), no a 'no tenemos productos de «sinpe»'")
    void detectaPreguntaDePago(String mensaje) {
        assertThat(FiltroSalidaIa.quierePagar(mensaje)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"busco un celular barato", "audífonos inalámbricos", "página de ofertas"})
    @DisplayName("Búsqueda de producto: sigue siendo búsqueda")
    void busquedaNoEsPago(String mensaje) {
        assertThat(FiltroSalidaIa.quierePagar(mensaje)).isFalse();
        assertThat(FiltroSalidaIa.quierePagar(null)).isFalse();
    }
}

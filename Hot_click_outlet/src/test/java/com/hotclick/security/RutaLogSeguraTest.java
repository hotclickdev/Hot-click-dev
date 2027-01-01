package com.hotclick.security;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("QA-122-2: el token del enlace no llega entero a logs ni auditoría")
class RutaLogSeguraTest {

    @Test
    void enmascaraTokenDeTiendaRapida() {
        String enlace = "AbCd" + "EfGhIjKlMnOpQrStUvWx";
        assertThat(RutaLogSegura.enmascarar("/api/public/tienda-rapida/" + enlace))
            .isEqualTo("/api/public/tienda-rapida/AbCd…").doesNotContain(enlace.substring(4));
        assertThat(RutaLogSegura.enmascarar("/tienda-rapida/" + enlace + "?x=1")).isEqualTo("/tienda-rapida/AbCd…?x=1");
        assertThat(RutaLogSegura.enmascarar("/api/productos/12")).isEqualTo("/api/productos/12");
        assertThat(RutaLogSegura.enmascarar(null)).isNull();
    }

    @Test
    void enmascaraTokenDeInvitacionDeEquipoEnPathViejoQueryYFragmento() {
        String t = "AbCd" + "EfGhIjKlMnOpQrStUvWxYz0123456789abc";
        String resto = t.substring(4);
        assertThat(RutaLogSegura.enmascarar("/api/auth/equipo-invitacion/" + t)).isEqualTo("/api/auth/equipo-invitacion/AbCd…");
        assertThat(RutaLogSegura.enmascarar("/api/auth/equipo-invitacion/" + t + "/aceptar-cuenta-nueva"))
            .isEqualTo("/api/auth/equipo-invitacion/AbCd…/aceptar-cuenta-nueva");
        assertThat(RutaLogSegura.enmascarar("/api/equipo-invitaciones/" + t + "/aceptar"))
            .isEqualTo("/api/equipo-invitaciones/AbCd…/aceptar");
        assertThat(RutaLogSegura.enmascarar("/equipo/invitacion/" + t)).isEqualTo("/equipo/invitacion/AbCd…");
        assertThat(RutaLogSegura.enmascarar("/equipo/invitacion?t=" + t + "&x=1")).isEqualTo("/equipo/invitacion?t=AbCd…&x=1");
        assertThat(RutaLogSegura.enmascarar("/equipo/invitacion#t=" + t)).isEqualTo("/equipo/invitacion#t=AbCd…");
        assertThat(RutaLogSegura.enmascarar("/api/auth/equipo-invitacion/consultar?token=" + t))
            .isEqualTo("/api/auth/equipo-invitacion/consultar?token=AbCd…");
        assertThat(RutaLogSegura.enmascarar("/api/auth/equipo-invitacion/" + t + "?token=" + t)).doesNotContain(resto);
    }

    @Test
    void enmascaraTokenDelRepartidor() {
        String t = "AbCd" + "EfGhIjKlMnOpQrStUvWxYz0123456789abcdefg";
        assertThat(RutaLogSegura.enmascarar("/api/repartidor/" + t)).isEqualTo("/api/repartidor/AbCd…");
        assertThat(RutaLogSegura.enmascarar("/api/repartidor/" + t + "/pedidos/12/entregado"))
            .isEqualTo("/api/repartidor/AbCd…/pedidos/12/entregado");
        assertThat(RutaLogSegura.enmascarar("/repartidor/" + t)).isEqualTo("/repartidor/AbCd…");
    }

    @Test
    void enmascaraTokenDeSesionAsistenteYCarritoAbandonado() {
        String t = "AbCd" + "EfGhIjKlMnOpQrStUvWxYz0123456789";
        assertThat(RutaLogSegura.enmascarar("/api/public/shopping-assistant/session/" + t))
            .isEqualTo("/api/public/shopping-assistant/session/AbCd…");
        assertThat(RutaLogSegura.enmascarar("/api/cart/abandoned/recover/" + t))
            .isEqualTo("/api/cart/abandoned/recover/AbCd…");
        assertThat(RutaLogSegura.enmascarar("/api/cart/abandoned/session/" + t))
            .isEqualTo("/api/cart/abandoned/session/AbCd…");
        assertThat(RutaLogSegura.enmascarar("/api/cart/abandoned/12")).isEqualTo("/api/cart/abandoned/12");
    }

    @Test
    void lasRutasNuevasSinTokenNoSeAlteran() {
        assertThat(RutaLogSegura.enmascarar("/api/auth/equipo-invitacion/consultar")).isEqualTo("/api/auth/equipo-invitacion/consultar");
        assertThat(RutaLogSegura.enmascarar("/api/auth/equipo-invitacion/aceptar-cuenta-nueva"))
            .isEqualTo("/api/auth/equipo-invitacion/aceptar-cuenta-nueva");
        assertThat(RutaLogSegura.enmascarar("/api/equipo-invitaciones/aceptar")).isEqualTo("/api/equipo-invitaciones/aceptar");
        assertThat(RutaLogSegura.enmascarar("/equipo/invitacion")).isEqualTo("/equipo/invitacion");
        // t= en una ruta que no es de invitación no se toca
        assertThat(RutaLogSegura.enmascarar("/api/productos?t=abcdefghij")).isEqualTo("/api/productos?t=abcdefghij");
    }

    @Test
    void enmascaraTokenDelCobroQr() {
        String t = "AbCd" + "EfGhIjKlMnOpQrStUvWxYz012345";
        assertThat(RutaLogSegura.enmascarar("/api/pos/qr/" + t)).isEqualTo("/api/pos/qr/AbCd…");
        assertThat(RutaLogSegura.enmascarar("/api/pos/qr/" + t + "/confirmar-sinpe"))
            .isEqualTo("/api/pos/qr/AbCd…/confirmar-sinpe");
        assertThat(RutaLogSegura.enmascarar("/api/pos/qr/pago/" + t)).isEqualTo("/api/pos/qr/pago/AbCd…");
        assertThat(RutaLogSegura.enmascarar("/api/pos/qr/pago/" + t + "/estado?x=1"))
            .isEqualTo("/api/pos/qr/pago/AbCd…/estado?x=1");
        assertThat(RutaLogSegura.enmascarar("/pos/pago/" + t)).isEqualTo("/pos/pago/AbCd…");
        assertThat(RutaLogSegura.enmascarar("/checkout/qr/" + t)).isEqualTo("/checkout/qr/AbCd…");
        assertThat(RutaLogSegura.enmascarar("/api/qr/" + t + "/pedido")).isEqualTo("/api/qr/AbCd…/pedido");
        assertThat(RutaLogSegura.enmascarar("/api/repartidor/" + t + "/pedidos/12/cobro-qr"))
            .isEqualTo("/api/repartidor/AbCd…/pedidos/12/cobro-qr");
    }

    @Test
    void lasRutasDelCobroQrSinTokenNoSeAlteran() {
        for (String ruta : new String[] {"/api/pos/qr", "/api/pos/qr/pago", "/api/pos/qr/pago/",
                "/api/pos/qr/pago?x=1", "/checkout/qr", "/api/qr"}) {
            assertThat(RutaLogSegura.enmascarar(ruta)).isEqualTo(ruta);
        }
    }
}

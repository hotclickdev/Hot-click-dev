package com.hotclick.monitoreo;

import io.sentry.Breadcrumb;
import io.sentry.Hint;
import io.sentry.SentryEvent;
import io.sentry.protocol.Message;
import io.sentry.protocol.Request;
import io.sentry.protocol.SentryException;
import io.sentry.protocol.User;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class SentryRedaccionPiiTest {

    private final SentryRedaccionPii cb = new SentryRedaccionPii();

    @Test
    void redactaCorreoTelefonoYCedulaEnMensajeExcepcionYExtras() {
        SentryEvent ev = new SentryEvent();
        Message m = new Message();
        m.setMessage("cliente ana.p@correo.com tel +506 0000-0004 ced 1-1234-5678");
        ev.setMessage(m);
        SentryException ex = new SentryException();
        ex.setValue("fallo para 304560789 / 00000004");
        ev.setExceptions(List.of(ex));
        ev.setExtra("contacto", "x@y.cr");
        ev.setExtra("pedido", 42);

        SentryEvent out = cb.execute(ev, new Hint());

        assertThat(out.getMessage().getMessage()).doesNotContain("ana.p@correo.com", "0000-0004", "1-1234-5678")
                .contains("[correo]", "[telefono]", "[cedula]");
        assertThat(out.getExceptions().get(0).getValue()).doesNotContain("304560789", "00000004");
        assertThat(out.getExtras().get("contacto")).isEqualTo("[correo]");
        assertThat(out.getExtras().get("pedido")).isEqualTo("42");
    }

    @Test
    void redactaIbanCrConYSinEspaciosAntesQueCedula() {
        assertThat(SentryRedaccionPii.redactar("iban CR05015202001026284066")).isEqualTo("iban [iban]");
        assertThat(SentryRedaccionPii.redactar("iban CR05 0152 0200 1026 2840 66")).isEqualTo("iban [iban]");
    }

    @Test
    void limpiaBreadcrumbs() {
        SentryEvent ev = new SentryEvent();
        Breadcrumb b = new Breadcrumb();
        b.setMessage("login ana@x.com");
        b.setData("tel", "0000-0004");
        ev.setBreadcrumbs(List.of(b));

        Breadcrumb out = cb.execute(ev, new Hint()).getBreadcrumbs().get(0);

        assertThat(out.getMessage()).isEqualTo("login [correo]");
        assertThat(out.getData().get("tel")).isEqualTo("[telefono]");
    }

    @Test
    void quitaUsuario() {
        SentryEvent ev = new SentryEvent();
        User u = new User();
        u.setEmail("ana@x.com");
        u.setIpAddress("10.0.0.1");
        u.setUsername("ana");
        ev.setUser(u);

        assertThat(cb.execute(ev, new Hint()).getUser()).isNull();
    }

    @Test
    void redactaTags() {
        SentryEvent ev = new SentryEvent();
        ev.setTag("cliente", "ana@x.com");

        assertThat(cb.execute(ev, new Hint()).getTag("cliente")).isEqualTo("[correo]");
    }

    @Test
    void limpiaRequest() {
        SentryEvent ev = new SentryEvent();
        Request r = new Request();
        r.setCookies("JSESSIONID=abc");
        r.setHeaders(Map.of("Authorization", "Bearer x"));
        r.setQueryString("email=ana@x.com");
        r.setData(Map.of("cedula", "112345678"));
        ev.setRequest(r);

        Request out = cb.execute(ev, new Hint()).getRequest();

        assertThat(out.getCookies()).isNull();
        assertThat(out.getHeaders()).isNull();
        assertThat(out.getQueryString()).isNull();
        assertThat(out.getData()).isNull();
    }

    @Test
    void siFallaDescartaElEvento() {
        SentryEvent roto = new SentryEvent();
        roto.setBreadcrumbs(java.util.Arrays.asList((Breadcrumb) null));

        assertThat(cb.execute(roto, new Hint())).isNull();
    }

    @Test
    void nullSeguro() {
        assertThat(SentryRedaccionPii.redactar(null)).isNull();
        assertThat(cb.execute(new SentryEvent(), new Hint())).isNotNull();
    }

    @Test
    void redactaTokensEnTextoLibre() {
        String relleno = "A".repeat(35);
        assertThat(SentryRedaccionPii.redactar("Authorization: " + "Bear" + "er " + "x".repeat(12)))
                .isEqualTo("Authorization: Bearer [token]");
        assertThat(SentryRedaccionPii.redactar("bot 123456789:" + relleno + " falló"))
                .isEqualTo("bot [token] falló");
        assertThat(SentryRedaccionPii.redactar("slack " + "xox" + "b-0000000000-ficticio"))
                .isEqualTo("slack [token]");
        assertThat(SentryRedaccionPii.redactar("jwt " + "eyJ" + "hbGc.eyJzdWIi.firma_falsa"))
                .isEqualTo("jwt [token]");
    }

    @Test
    void redactaTokenDeBotEnUrlDeTelegram() {
        String token = "123456789:" + "A".repeat(35);
        String url = "https://api.telegram.org/" + "bot" + token + "/sendMessage";
        String out = SentryRedaccionPii.redactar("POST " + url + " falló");
        assertThat(out).isEqualTo("POST https://api.telegram.org/bot[token]/sendMessage falló");
        assertThat(out).doesNotContain(token);
    }

    @Test
    void redactaBasicAuth() {
        assertThat(SentryRedaccionPii.redactar("Authorization: " + "Bas" + "ic " + "dXN1YXJpbzpjbGF2ZQ" + "=="))
                .isEqualTo("Authorization: Basic [token]");
    }

    @Test
    void redactaClavesSkPk() {
        String relleno = "0".repeat(24);
        assertThat(SentryRedaccionPii.redactar("k " + "sk" + "_live_" + relleno)).isEqualTo("k [token]");
        assertThat(SentryRedaccionPii.redactar("k " + "sk" + "_test_" + relleno)).isEqualTo("k [token]");
        assertThat(SentryRedaccionPii.redactar("k " + "pk" + "_live_" + relleno)).isEqualTo("k [token]");
    }

    @Test
    void redactaTokenGithub() {
        assertThat(SentryRedaccionPii.redactar("gh " + "gh" + "p_" + "Z".repeat(36))).isEqualTo("gh [token]");
    }

    @Test
    void redactaAwsKeyId() {
        assertThat(SentryRedaccionPii.redactar("aws " + "AK" + "IA" + "X".repeat(16) + " fin"))
                .isEqualTo("aws [token] fin");
    }

    @Test
    void enmascaraTokenDeInvitacionEnUrlDeRequestMensajeYTransaccion() {
        String t = "AbCd" + "EfGhIjKlMnOpQrStUvWxYz0123456789abc";
        String resto = t.substring(4);
        SentryEvent ev = new SentryEvent();
        Request req = new Request();
        req.setUrl("https://hotclick.lat/api/auth/equipo-invitacion/" + t + "/aceptar-cuenta-nueva");
        ev.setRequest(req);
        ev.setTransaction("POST /api/equipo-invitaciones/" + t + "/aceptar");
        Message m = new Message();
        m.setMessage("falla en /equipo/invitacion/" + t);
        ev.setMessage(m);

        SentryEvent out = cb.execute(ev, new Hint());

        assertThat(out.getRequest().getUrl()).contains("/equipo-invitacion/AbCd…").doesNotContain(resto);
        assertThat(out.getTransaction()).doesNotContain(resto);
        assertThat(out.getMessage().getMessage()).doesNotContain(resto);
    }

    @Test
    void cortaElDetalleDeBaseDeDatosConLaFilaEntera() {
        assertThat(SentryRedaccionPii.redactar("could not execute\n  Detail: Failing row contains (1, Ana Prueba,\nSan Jose)."))
                .isEqualTo("could not execute\n  Detail: [redactado]");
        assertThat(SentryRedaccionPii.redactar("duplicate key. Key (nombre_comercial)=(Ana Prueba) already exists."))
                .isEqualTo("duplicate key. Key (nombre_comercial)= [redactado]");
    }

    @Test
    void redactaHashDeContrasena() {
        String bcrypt = "$2a" + "$10$" + "b".repeat(53);
        String argon = "$argon2id" + "$v=19$m=4096,t=3,p=1$c2Fs$aGFzaA";
        assertThat(SentryRedaccionPii.redactar("fallo " + bcrypt + " y " + argon)).isEqualTo("fallo [hash] y [hash]");
    }

    @Test
    void redactaCamposSecretosYNombres() {
        assertThat(SentryRedaccionPii.redactar("{\"nombre\":\"Ana \\\"La\\\" Prueba\",\"clave\": \"abc 123\",\"id\":7}"))
                .isEqualTo("{\"nombre\":[redactado],\"clave\": [redactado],\"id\":7}");
        assertThat(SentryRedaccionPii.redactar("Usuario(id=7, nombre=Ana Prueba Uno, contrasena=abc123, rol=ADMIN)"))
                .isEqualTo("Usuario(id=7, nombre=[redactado], contrasena=[redactado], rol=ADMIN)");
        assertThat(SentryRedaccionPii.redactar("GET /x?token=abcDEF123&otp=000111"))
                .isEqualTo("GET /x?token=[redactado]&otp=[redactado]");
        assertThat(SentryRedaccionPii.redactar("correo={} className=Foo")).isEqualTo("correo={} className=Foo");
    }

    @Test
    void unCuerpoGrandeEntreComillasNoRevientaLaPila() {
        String grande = "{\"clave\":\"" + "x\\n".repeat(20_000) + "\"}";

        assertThat(SentryRedaccionPii.redactar(grande)).isEqualTo("{\"clave\":[redactado]");
    }

    @Test
    void quitaLosParametrosSueltos() {
        SentryEvent ev = new SentryEvent();
        Message m = new Message();
        m.setMessage("hola {}");
        m.setParams(List.of("Ana Prueba"));
        ev.setMessage(m);

        assertThat(cb.execute(ev, new Hint()).getMessage().getParams()).isNull();
    }

    @Test
    void redactaCorreosConYSinSubdominios() {
        assertThat(SentryRedaccionPii.redactar("de ana.p+1@correo.com.")).isEqualTo("de [correo].");
        assertThat(SentryRedaccionPii.redactar("<ana_p@mail.sede.ejemplo.co.cr>")).isEqualTo("<[correo]>");
        assertThat(SentryRedaccionPii.redactar("para=ana-p@sub.ejemplo.lat fin")).isEqualTo("para=[correo] fin");
    }

    @Test
    void cortaElDetalleDeUnLoteSql() {
        assertThat(SentryRedaccionPii.redactar("error Batch entry 0 insert into x values ('Ana Prueba') was aborted"))
                .isEqualTo("error Batch entry 0 [redactado]");
    }

    @Test
    void redactaNombresYDireccionesCompuestos() {
        for (String campo : List.of("nombre_cliente", "direccion_entrega", "nombre_titular", "ubicacion_otras_senas",
                "razon_social", "razonSocial", "firstName", "lastName", "fullName", "customerName", "shipping_address")) {
            assertThat(SentryRedaccionPii.redactar(campo + "=Ana Prueba Uno, id=7"))
                    .isEqualTo(campo + "=[redactado], id=7");
        }
        assertThat(SentryRedaccionPii.redactar("{\"nombre_cliente\":\"Ana\",\"id\":7}"))
                .isEqualTo("{\"nombre_cliente\":[redactado],\"id\":7}");
        assertThat(SentryRedaccionPii.redactar("address={street=Calle 1, city=Uno}\nid=7"))
                .isEqualTo("address=[redactado]\nid=7");
        assertThat(SentryRedaccionPii.redactar("<Emisor><Nombre>Ana Prueba</Nombre><OtrasSenas>casa azul</OtrasSenas></Emisor>"))
                .isEqualTo("<Emisor><Nombre>[redactado]</Nombre><OtrasSenas>[redactado]</OtrasSenas></Emisor>");
        assertThat(SentryRedaccionPii.redactar("hostname=web1 className=Foo nombre={}"))
                .isEqualTo("hostname=web1 className=Foo nombre={}");
    }

    @Test
    void redactaTarjetaSeguidaEIbanConGuiones() {
        assertThat(SentryRedaccionPii.redactar("t " + "4".repeat(16) + " fin")).isEqualTo("t [tarjeta] fin");
        assertThat(SentryRedaccionPii.redactar("iban CR05-0152-0200-1026-2840-66")).isEqualTo("iban [iban]");
    }

    @Test
    void recortaLosTextosLargosSinDejarDatosPartidos() {
        String relleno = "palabra ".repeat(1_100);
        String antes = relleno.substring(0, SentryRedaccionPii.MAX_TEXTO - 6);

        String out = SentryRedaccionPii.redactar(antes + "ana.partida@correo.com y mas " + relleno);

        assertThat(out).endsWith("…[recortado]").doesNotContain("ana.p");
        assertThat(out.length()).isLessThanOrEqualTo(SentryRedaccionPii.MAX_TEXTO + 20);
        assertThat(SentryRedaccionPii.redactar("{\"clave\":\"abc " + relleno)).doesNotContain("abc", "palabra");
    }

    @Test
    void cadaTextoDeCienKilobytesSeRedactaEnMilisegundos() {
        List<String> repetidos = java.util.stream.Stream.of("a", "a.", "@", "a@", "a@a.", "a@" + "a-", "1 ", "1-", "CR1", "eyJ-",
                        "Key (", "Detail ", "\\\"", "clave=\"\\\\", "nombre_", "nombre", "<nombre", "<", "address={", "Bearer ",
                        "1:", "::", "/repartidor/", "x ")
                .map(t -> t.repeat(100_000 / t.length() + 1))
                .toList();
        List<String> grandes = java.util.stream.Stream.concat(repetidos.stream(),
                java.util.stream.Stream.of("a@" + "b.".repeat(50_000), "{\"clave\":\"" + "x\\n".repeat(40_000)))
                .toList();
        SentryRedaccionPii.redactar("calentar ana@x.com nombre=a");

        org.junit.jupiter.api.Assertions.assertTimeoutPreemptively(java.time.Duration.ofSeconds(3), () -> {
            for (String grande : grandes) {
                long inicio = System.nanoTime();
                SentryRedaccionPii.redactar(grande);
                assertThat(java.time.Duration.ofNanos(System.nanoTime() - inicio))
                        .as("texto que empieza por %s", grande.substring(0, 12))
                        .isLessThan(java.time.Duration.ofMillis(500));
            }
        });
    }
}

package com.hotclick.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.repository.WebAuthnCredentialRepository;
import com.hotclick.security.HotClickCredentialRepository;
import com.yubico.webauthn.data.ByteArray;
import com.yubico.webauthn.data.PublicKeyCredentialDescriptor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("[Passkeys] retos de login: vencimiento, tope y sin enumeración")
class WebAuthnServiceRetosTest {

    private static final String CON_LLAVES = "ana@correo.com";
    private static final String SECRETO = "secreto-ficticio-de-prueba-para-derivar-la-subclave";
    private static final long SEG = 1_000_000_000L;
    private static final ObjectMapper JSON = new ObjectMapper();

    private HotClickCredentialRepository credenciales;
    private WebAuthnService servicio;

    @BeforeEach
    void preparar() {
        credenciales = mock(HotClickCredentialRepository.class);
        when(credenciales.getCredentialIdsForUsername(anyString())).thenReturn(Set.of());
        when(credenciales.getCredentialIdsForUsername(CON_LLAVES)).thenReturn(llavesReales());
        servicio = nuevoServicio(SECRETO);
    }

    private WebAuthnService nuevoServicio(String secreto) {
        return new WebAuthnService(credenciales, mock(WebAuthnCredentialRepository.class),
            mock(UsuarioRepository.class), JSON, "hotclick.lat", "HotClick", secreto);
    }

    private static Set<PublicKeyCredentialDescriptor> llavesReales() {
        return Set.of(PublicKeyCredentialDescriptor.builder().id(new ByteArray(new byte[]{1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16})).build());
    }

    @SuppressWarnings("unchecked")
    private RetosPendientes<Object> retos() {
        return (RetosPendientes<Object>) ReflectionTestUtils.getField(servicio, "pendingAuthentications");
    }

    private static JsonNode opciones(String json) throws Exception {
        return JSON.readTree(json).get("publicKey");
    }

    private static Set<String> campos(JsonNode nodo) {
        Set<String> campos = new HashSet<>();
        nodo.fieldNames().forEachRemaining(campos::add);
        return campos;
    }

    /** Ids de las llaves permitidas, en el orden de la respuesta, como texto base64url. */
    private static List<String> ids(JsonNode opciones) {
        List<String> ids = new ArrayList<>();
        opciones.get("allowCredentials").forEach(k -> ids.add(k.get("id").asText()));
        return ids;
    }

    private static int bytesDe(String base64url) {
        try {
            return ByteArray.fromBase64Url(base64url).getBytes().length;
        } catch (com.yubico.webauthn.data.exception.Base64UrlException e) {
            throw new AssertionError("id mal formado: " + base64url, e);
        }
    }

    // ── sin enumeración ──────────────────────────────────────────────────────

    @Test
    @DisplayName("cuenta con llaves, cuenta sin llaves y correo inexistente: mismas opciones en forma, con una o dos llaves de largo plausible")
    void mismaFormaExistaONoLaCuenta() throws Exception {
        JsonNode real = opciones(servicio.startAuthentication(CON_LLAVES));
        JsonNode sinLlaves = opciones(servicio.startAuthentication("sinllaves@correo.com"));
        JsonNode inexistente = opciones(servicio.startAuthentication("nadie@correo.com"));

        assertThat(campos(sinLlaves)).isEqualTo(campos(real));
        assertThat(campos(inexistente)).isEqualTo(campos(real));
        for (JsonNode n : new JsonNode[]{real, sinLlaves, inexistente}) {
            assertThat(n.get("allowCredentials").size()).isBetween(1, 2);
            assertThat(n.get("challenge").asText()).isNotBlank();
            for (String id : ids(n)) assertThat(bytesDe(id)).isBetween(WebAuthnService.LARGO_MIN_ID, WebAuthnService.LARGO_MAX_ID);
        }
        assertThat(campos(inexistente.get("allowCredentials").get(0))).isEqualTo(campos(real.get("allowCredentials").get(0)));
    }

    @Test
    @DisplayName("el relleno varía en cantidad (1 o 2) y en largo (16 a 64 bytes) según el correo, no es siempre lo mismo")
    void rellenoVariaCantidadYLargo() throws Exception {
        Set<Integer> cantidades = new HashSet<>();
        Set<Integer> largos = new HashSet<>();
        for (int i = 0; i < 300; i++) {
            JsonNode n = opciones(servicio.startAuthentication("azar" + i + "@correo.com"));
            cantidades.add(n.get("allowCredentials").size());
            for (String id : ids(n)) {
                int largo = bytesDe(id);
                assertThat(largo).isBetween(WebAuthnService.LARGO_MIN_ID, WebAuthnService.LARGO_MAX_ID);
                largos.add(largo);
            }
        }

        assertThat(cantidades).containsExactlyInAnyOrder(1, 2);
        assertThat(largos.size()).isGreaterThan(20);
        assertThat(largos).contains(WebAuthnService.LARGO_MIN_ID, WebAuthnService.LARGO_MAX_ID);
    }

    @Test
    @DisplayName("el relleno es estable para un mismo correo, distinto entre correos y el reto cambia en cada llamada")
    void rellenoEstable() throws Exception {
        JsonNode a1 = opciones(servicio.startAuthentication("nadie@correo.com"));
        JsonNode a2 = opciones(servicio.startAuthentication("nadie@correo.com"));
        JsonNode otro = opciones(servicio.startAuthentication("otro@correo.com"));
        JsonNode mayusculas = opciones(servicio.startAuthentication("  NADIE@correo.com "));

        assertThat(ids(a2)).isEqualTo(ids(a1));
        assertThat(ids(mayusculas)).isEqualTo(ids(a1));
        assertThat(ids(otro)).isNotEqualTo(ids(a1));
        assertThat(a2.get("challenge").asText()).isNotEqualTo(a1.get("challenge").asText());
    }

    @Test
    @DisplayName("el relleno sobrevive al reinicio y es igual en otra instancia con el mismo secreto; con otro secreto cambia")
    void rellenoEstableEntreInstancias() throws Exception {
        List<String> antes = new ArrayList<>();
        List<String> otroSecreto = new ArrayList<>();
        WebAuthnService reiniciado = nuevoServicio(SECRETO);
        WebAuthnService distinto = nuevoServicio("otro-secreto-ficticio-de-prueba-para-derivar-subclave");
        for (int i = 0; i < 20; i++) {
            String correo = "nadie" + i + "@correo.com";
            antes.addAll(ids(opciones(servicio.startAuthentication(correo))));
            assertThat(ids(opciones(reiniciado.startAuthentication(correo)))).isEqualTo(ids(opciones(servicio.startAuthentication(correo))));
            otroSecreto.addAll(ids(opciones(distinto.startAuthentication(correo))));
        }

        assertThat(otroSecreto).isNotEqualTo(antes);
        assertThat(antes).doesNotContainAnyElementsOf(otroSecreto);
    }

    @Test
    @DisplayName("el id de relleno no contiene el secreto ni el correo")
    void rellenoNoFiltraNada() throws Exception {
        String id = ids(opciones(servicio.startAuthentication("nadie@correo.com"))).get(0);
        String texto = new String(ByteArray.fromBase64Url(id).getBytes(), java.nio.charset.StandardCharsets.ISO_8859_1);

        assertThat(texto).doesNotContain("nadie").doesNotContain(SECRETO);
    }

    @Test
    @DisplayName("solo las cuentas con llaves reales guardan reto: probar correos al azar no llena la memoria")
    void soloGuardaConLlavesReales() throws Exception {
        for (int i = 0; i < 20_000; i++) servicio.startAuthentication("azar" + i + "@correo.com");
        servicio.startAuthentication("sinllaves@correo.com");
        assertThat(retos().tamano()).isZero();

        servicio.startAuthentication(CON_LLAVES);
        assertThat(retos().tamano()).isEqualTo(1);
    }

    @Test
    @DisplayName("correo vacío o nulo se rechaza antes de tocar nada")
    void correoVacio() {
        assertThatThrownBy(() -> servicio.startAuthentication(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> servicio.startAuthentication("   ")).isInstanceOf(IllegalArgumentException.class);
    }

    // ── tope, vencimiento y un solo uso ──────────────────────────────────────

    @Test
    @DisplayName("tope: con más cuentas con llaves que el máximo, los retos pendientes no pasan de 10 000")
    void topeDeRetos() throws Exception {
        when(credenciales.getCredentialIdsForUsername(anyString())).thenReturn(llavesReales());

        for (int i = 0; i < WebAuthnService.MAX_RETOS + 50; i++) servicio.startAuthentication("u" + i + "@correo.com");

        assertThat(retos().tamano()).isEqualTo(WebAuthnService.MAX_RETOS);
        assertThat(retos().descartadosPorTope()).isEqualTo(50);
    }

    @Test
    @DisplayName("vencimiento: pasados 5 minutos el reto ya no existe (finish da vacío) y la limpieza lo quita")
    void vencimiento() throws Exception {
        AtomicLong reloj = new AtomicLong(1_000 * SEG);
        ReflectionTestUtils.setField(servicio, "pendingAuthentications",
            new RetosPendientes<>(WebAuthnService.TTL_RETO, WebAuthnService.MAX_RETOS, reloj::get));

        servicio.startAuthentication(CON_LLAVES);
        servicio.startAuthentication("otra@correo.com");   // sin llaves: no guarda nada
        assertThat(retos().tamano()).isEqualTo(1);

        reloj.addAndGet(WebAuthnService.TTL_RETO.toNanos());
        servicio.purgarRetosVencidos();
        assertThat(retos().tamano()).isZero();
        assertThat(servicio.finishAuthentication(CON_LLAVES, "{}")).isEmpty();
    }

    @Test
    @DisplayName("un reto vigente se consume con el primer intento de finish, sin importar mayúsculas del correo")
    void unSoloIntento() throws Exception {
        servicio.startAuthentication(CON_LLAVES);
        assertThat(retos().tamano()).isEqualTo(1);

        // La respuesta inválida lanza (el reto existía y se gastó); el segundo intento ya no encuentra reto.
        assertThatThrownBy(() -> servicio.finishAuthentication("  ANA@Correo.com ", "{}")).isInstanceOf(Exception.class);
        assertThat(servicio.finishAuthentication(CON_LLAVES, "{}")).isEmpty();
        assertThat(retos().tamano()).isZero();
    }

    @Test
    @DisplayName("el vencimiento por defecto es de 5 minutos")
    void ttlPorDefecto() {
        assertThat(WebAuthnService.TTL_RETO).isEqualTo(Duration.ofMinutes(5));
    }
}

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
import java.util.HashSet;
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
    private static final long SEG = 1_000_000_000L;
    private static final ObjectMapper JSON = new ObjectMapper();

    private HotClickCredentialRepository credenciales;
    private WebAuthnService servicio;

    @BeforeEach
    void preparar() {
        credenciales = mock(HotClickCredentialRepository.class);
        when(credenciales.getCredentialIdsForUsername(anyString())).thenReturn(Set.of());
        when(credenciales.getCredentialIdsForUsername(CON_LLAVES)).thenReturn(llavesReales());
        servicio = new WebAuthnService(credenciales, mock(WebAuthnCredentialRepository.class),
            mock(UsuarioRepository.class), JSON, "hotclick.lat", "HotClick");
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

    // ── sin enumeración ──────────────────────────────────────────────────────

    @Test
    @DisplayName("cuenta con llaves, cuenta sin llaves y correo inexistente: mismas opciones en forma, cada una con una llave")
    void mismaFormaExistaONoLaCuenta() throws Exception {
        JsonNode real = opciones(servicio.startAuthentication(CON_LLAVES));
        JsonNode sinLlaves = opciones(servicio.startAuthentication("sinllaves@correo.com"));
        JsonNode inexistente = opciones(servicio.startAuthentication("nadie@correo.com"));

        assertThat(campos(sinLlaves)).isEqualTo(campos(real));
        assertThat(campos(inexistente)).isEqualTo(campos(real));
        for (JsonNode n : new JsonNode[]{real, sinLlaves, inexistente}) {
            assertThat(n.get("allowCredentials")).hasSize(1);
            assertThat(n.get("challenge").asText()).isNotBlank();
        }
        assertThat(campos(inexistente.get("allowCredentials").get(0))).isEqualTo(campos(real.get("allowCredentials").get(0)));
    }

    @Test
    @DisplayName("la llave de relleno es estable para un mismo correo, distinta entre correos y el reto cambia en cada llamada")
    void rellenoEstable() throws Exception {
        JsonNode a1 = opciones(servicio.startAuthentication("nadie@correo.com"));
        JsonNode a2 = opciones(servicio.startAuthentication("nadie@correo.com"));
        JsonNode otro = opciones(servicio.startAuthentication("otro@correo.com"));
        JsonNode mayusculas = opciones(servicio.startAuthentication("  NADIE@correo.com "));

        String id = a1.get("allowCredentials").get(0).get("id").asText();
        assertThat(a2.get("allowCredentials").get(0).get("id").asText()).isEqualTo(id);
        assertThat(mayusculas.get("allowCredentials").get(0).get("id").asText()).isEqualTo(id);
        assertThat(otro.get("allowCredentials").get(0).get("id").asText()).isNotEqualTo(id);
        assertThat(a2.get("challenge").asText()).isNotEqualTo(a1.get("challenge").asText());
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
    @DisplayName("vencimiento: pasados 5 minutos el reto ya no existe (finish dice false) y la limpieza lo quita")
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
        assertThat(servicio.finishAuthentication(CON_LLAVES, "{}")).isFalse();
    }

    @Test
    @DisplayName("un reto vigente se consume con el primer intento de finish, sin importar mayúsculas del correo")
    void unSoloIntento() throws Exception {
        servicio.startAuthentication(CON_LLAVES);
        assertThat(retos().tamano()).isEqualTo(1);

        // La respuesta inválida lanza (el reto existía y se gastó); el segundo intento ya no encuentra reto.
        assertThatThrownBy(() -> servicio.finishAuthentication("  ANA@Correo.com ", "{}")).isInstanceOf(Exception.class);
        assertThat(servicio.finishAuthentication(CON_LLAVES, "{}")).isFalse();
        assertThat(retos().tamano()).isZero();
    }

    @Test
    @DisplayName("el vencimiento por defecto es de 5 minutos")
    void ttlPorDefecto() {
        assertThat(WebAuthnService.TTL_RETO).isEqualTo(Duration.ofMinutes(5));
    }
}

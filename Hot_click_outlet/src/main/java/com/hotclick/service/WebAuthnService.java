package com.hotclick.service;
import com.hotclick.utils.Constants;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotclick.model.WebAuthnCredential;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.repository.WebAuthnCredentialRepository;
import com.hotclick.security.HotClickCredentialRepository;
import com.yubico.webauthn.*;
import com.yubico.webauthn.data.*;
import com.yubico.webauthn.exception.AssertionFailedException;
import com.yubico.webauthn.exception.RegistrationFailedException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.ByteBuffer;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Optional;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

@Service
public class WebAuthnService {

    private static final Logger log = LoggerFactory.getLogger(WebAuthnService.class);

    /** Un reto sin usar vence a los 5 minutos: el flujo normal (pedir opciones y tocar la llave) dura segundos. */
    static final Duration TTL_RETO = Duration.ofMinutes(5);
    /** Tope de retos pendientes por tipo; al llegar se descartan los más viejos (ver {@link RetosPendientes}). */
    static final int MAX_RETOS = 10_000;

    private final RelyingParty rp;
    private final WebAuthnCredentialRepository credRepo;
    private final UsuarioRepository usuarioRepo;
    private final ObjectMapper mapper;

    // Retos en memoria: correo → opciones pendientes, con vencimiento y tope.
    private final RetosPendientes<PublicKeyCredentialCreationOptions> pendingRegistrations   = new RetosPendientes<>(TTL_RETO, MAX_RETOS);
    private final RetosPendientes<AssertionRequest>                   pendingAuthentications = new RetosPendientes<>(TTL_RETO, MAX_RETOS);

    private static final SecureRandom ALEATORIO = new SecureRandom();

    /** Etiqueta fija de la subclave de relleno derivada de jwt.secret (no cambiar: cambiaría el relleno de todas las cuentas). */
    static final String ETIQUETA_RELLENO = "hotclick/webauthn/llave-de-relleno/v1";

    /** Subclave HMAC para derivar las llaves de relleno (ver {@link #opcionesDeRelleno}); nunca el secreto JWT en crudo. */
    private final byte[] llaveDeRelleno;

    public WebAuthnService(
            HotClickCredentialRepository credentialRepo,
            WebAuthnCredentialRepository credRepo,
            UsuarioRepository usuarioRepo,
            ObjectMapper mapper,
            @Value("${webauthn.rp-id:hotclick.lat}") String rpId,
            @Value("${webauthn.rp-name:HotClick}") String rpName,
            @Value("${jwt.secret:}") String jwtSecret) {

        this.credRepo    = credRepo;
        this.usuarioRepo = usuarioRepo;
        this.mapper      = mapper;
        this.llaveDeRelleno = subclaveDeRelleno(jwtSecret);

        this.rp = RelyingParty.builder()
            .identity(RelyingPartyIdentity.builder().id(rpId).name(rpName).build())
            .credentialRepository(credentialRepo)
            .allowOriginPort(true)
            .allowOriginSubdomain(false)
            .build();
    }

    // ── Registro ────────────────────────────────────────────────────────────

    public String startRegistration(String email, String deviceName) throws JsonProcessingException {
        var user = usuarioRepo.findByCorreo(email)
            .orElseThrow(() -> new IllegalArgumentException("Usuario no encontrado"));

        var userIdentity = UserIdentity.builder()
            .name(email)
            .displayName(user.getNombre() != null ? user.getNombre() : email)
            .id(new ByteArray(longToBytes(user.getId())))
            .build();

        var options = StartRegistrationOptions.builder()
            .user(userIdentity)
            .authenticatorSelection(AuthenticatorSelectionCriteria.builder()
                .userVerification(UserVerificationRequirement.PREFERRED)
                .build())
            .build();

        var creationOptions = rp.startRegistration(options);
        pendingRegistrations.guardar(claveCorreo(email), creationOptions);
        return creationOptions.toCredentialsCreateJson();
    }

    @Transactional
    public void finishRegistration(String email, String responseJson, String deviceName)
            throws IOException, RegistrationFailedException {

        var pending = pendingRegistrations.sacar(claveCorreo(email));
        if (pending == null) throw new IllegalStateException("No hay un registro de passkey pendiente. Iniciá el registro de nuevo.");

        var user = usuarioRepo.findByCorreo(email)
            .orElseThrow(() -> new IllegalArgumentException("Usuario no encontrado"));

        var response = PublicKeyCredential.parseRegistrationResponseJson(responseJson);
        var result   = rp.finishRegistration(FinishRegistrationOptions.builder()
            .request(pending)
            .response(response)
            .build());

        var cred = new WebAuthnCredential();
        cred.setUsuario(user);
        cred.setCredentialId(result.getKeyId().getId().getBase64Url());
        cred.setPublicKeyCose(result.getPublicKeyCose().getBase64Url());
        cred.setSignCount(result.getSignatureCount());
        try { cred.setAaguid(result.getAaguid().getBase64Url()); } catch (Exception e) { log.warn("aaguid error: {}", e.getMessage()); }
        cred.setTransports(result.getKeyId().getTransports()
            .map(t -> {
                try { return mapper.writeValueAsString(t); } catch (Exception e) { return null; }
            }).orElse(null));
        cred.setDeviceName(deviceName);
        credRepo.save(cred);
    }

    // ── Autenticación ───────────────────────────────────────────────────────

    /**
     * Opciones para tocar la llave. La respuesta tiene la misma forma exista o no la cuenta y tenga o no llaves
     * (ver {@link #opcionesDeRelleno}), y solo se guarda reto cuando hay llaves reales: quien prueba correos al azar
     * no llena ni desplaza los retos de las cuentas verdaderas.
     */
    public String startAuthentication(String email) throws JsonProcessingException {
        String clave = claveCorreo(email);
        if (clave == null || clave.isEmpty()) throw new IllegalArgumentException("Correo requerido");
        var request = rp.startAssertion(StartAssertionOptions.builder()
            .username(email)
            .userVerification(UserVerificationRequirement.PREFERRED)
            .build());
        boolean conLlaves = request.getPublicKeyCredentialRequestOptions().getAllowCredentials()
            .map(l -> !l.isEmpty()).orElse(false);
        if (!conLlaves) return opcionesDeRelleno(clave).toCredentialsGetJson();
        pendingAuthentications.guardar(clave, request);
        return request.toCredentialsGetJson();
    }

    /**
     * Opciones con llaves inventadas, para la cuenta que no existe o no tiene llaves: mismo formato que las reales
     * y un reto nuevo. Cuántas son (1 o 2) y el largo de cada id (16 a 64 bytes) salen del correo y de una subclave
     * de jwt.secret, así que son estables entre llamadas, entre instancias y entre reinicios (una cuenta real tampoco
     * cambia) y no se pueden calcular de afuera. No se guarda nada: el finish da 401.
     *
     * Límite conocido: no es indistinguible del todo. Los ids reales se concentran en pocos largos y una cuenta con
     * 3 o más llaves reales no tiene equivalente; el relleno solo quita las señales fáciles (error distinto, lista
     * vacía, cantidad o largo fijos).
     */
    private AssertionRequest opcionesDeRelleno(String clave) {
        var plantilla = rp.startAssertion(StartAssertionOptions.builder()
            .userVerification(UserVerificationRequirement.PREFERRED)
            .build());
        int cantidad = 1 + (derivar(clave, "cantidad", 1)[0] & 1);
        List<PublicKeyCredentialDescriptor> llavesFalsas = new ArrayList<>(cantidad);
        for (int i = 0; i < cantidad; i++) {
            int largo = LARGO_MIN_ID + (derivar(clave, "largo" + i, 1)[0] & 0xFF) % (LARGO_MAX_ID - LARGO_MIN_ID + 1);
            llavesFalsas.add(PublicKeyCredentialDescriptor.builder()
                .id(new ByteArray(derivar(clave, "id" + i, largo))).build());
        }
        var opciones = plantilla.getPublicKeyCredentialRequestOptions().toBuilder()
            .allowCredentials(llavesFalsas)
            .build();
        return plantilla.toBuilder().publicKeyCredentialRequestOptions(opciones).build();
    }

    static final int LARGO_MIN_ID = 16;
    static final int LARGO_MAX_ID = 64;

    /** Subclave = HMAC-SHA256(jwt.secret, etiqueta fija). Sin jwt.secret (no debería pasar) cae a una llave al azar de este proceso. */
    private static byte[] subclaveDeRelleno(String jwtSecret) {
        if (jwtSecret == null || jwtSecret.isBlank()) {
            log.warn("[webauthn] jwt.secret vacío: el relleno de login/start cambiará con cada reinicio");
            byte[] aleatoria = new byte[32];
            ALEATORIO.nextBytes(aleatoria);
            return aleatoria;
        }
        return hmac(jwtSecret.getBytes(StandardCharsets.UTF_8), ETIQUETA_RELLENO.getBytes(StandardCharsets.UTF_8));
    }

    /** {@code largo} bytes estables para (correo, propósito): HMAC con contador, al estilo HKDF-expand. */
    private byte[] derivar(String clave, String proposito, int largo) {
        byte[] base = (clave + '\0' + proposito + '\0').getBytes(StandardCharsets.UTF_8);
        byte[] salida = new byte[largo];
        byte[] bloque = new byte[0];
        int pos = 0;
        for (byte contador = 1; pos < largo; contador++) {
            byte[] entrada = new byte[bloque.length + base.length + 1];
            System.arraycopy(bloque, 0, entrada, 0, bloque.length);
            System.arraycopy(base, 0, entrada, bloque.length, base.length);
            entrada[entrada.length - 1] = contador;
            bloque = hmac(llaveDeRelleno, entrada);
            int n = Math.min(bloque.length, largo - pos);
            System.arraycopy(bloque, 0, salida, pos, n);
            pos += n;
        }
        return salida;
    }

    private static byte[] hmac(byte[] llave, byte[] datos) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(llave, "HmacSHA256"));
            return mac.doFinal(datos);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Quita los retos vencidos aunque nadie vuelva a pedir uno. Por instancia (memoria local): sin ShedLock a propósito. */
    @Scheduled(fixedDelay = 60_000, initialDelay = 60_000)
    public void purgarRetosVencidos() {
        int n = pendingAuthentications.purgarVencidos() + pendingRegistrations.purgarVencidos();
        if (n > 0) log.debug("[webauthn] retos vencidos descartados: {}", n);
    }

    /** Llave del reto: el correo sin espacios y en minúsculas, para que start y finish coincidan aunque cambie la caja. */
    static String claveCorreo(String correo) {
        return correo == null ? null : correo.trim().toLowerCase(Locale.ROOT);
    }

    /**
     * Verifica la aserción contra el reto pendiente. Devuelve el correo de la cuenta dueña de la llave que firmó
     * (el que sale de la verificación, no el que mandó el cliente) o vacío si no hay reto o la verificación falla.
     */
    @Transactional
    public Optional<String> finishAuthentication(String email, String responseJson)
            throws IOException, AssertionFailedException {

        var pending = pendingAuthentications.sacar(claveCorreo(email));
        if (pending == null) return Optional.empty();

        var response = PublicKeyCredential.parseAssertionResponseJson(responseJson);
        var result   = rp.finishAssertion(FinishAssertionOptions.builder()
            .request(pending)
            .response(response)
            .build());

        if (!result.isSuccess()) return Optional.empty();

        // Actualizar sign_count anti-replay
        credRepo.findByCredentialId(result.getCredential().getCredentialId().getBase64Url())
            .ifPresent(c -> {
                c.setSignCount(result.getSignatureCount());
                c.setLastUsedAt(LocalDateTime.now(Constants.ZONA_CR));
                credRepo.save(c);
            });

        return Optional.ofNullable(result.getUsername());
    }

    public boolean tieneCredenciales(String email) {
        return usuarioRepo.findByCorreo(email)
            .map(u -> credRepo.existsByUsuario_Id(u.getId()))
            .orElse(false);
    }

    private static byte[] longToBytes(long v) {
        return ByteBuffer.allocate(8).putLong(v).array();
    }
}

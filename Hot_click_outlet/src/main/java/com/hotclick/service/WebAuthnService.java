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

    /** Llave solo de este proceso para derivar el id de llave de relleno (ver {@link #opcionesDeRelleno}). */
    private final byte[] llaveDeRelleno = new byte[32];

    public WebAuthnService(
            HotClickCredentialRepository credentialRepo,
            WebAuthnCredentialRepository credRepo,
            UsuarioRepository usuarioRepo,
            ObjectMapper mapper,
            @Value("${webauthn.rp-id:hotclick.lat}") String rpId,
            @Value("${webauthn.rp-name:HotClick}") String rpName) {

        this.credRepo    = credRepo;
        this.usuarioRepo = usuarioRepo;
        this.mapper      = mapper;
        new SecureRandom().nextBytes(llaveDeRelleno);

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
     * Opciones con una llave inventada, para la cuenta que no existe o no tiene llaves: mismo formato que las
     * reales y un reto nuevo. El id sale de una llave secreta de este proceso y del correo, así que es estable entre
     * llamadas (uno real tampoco cambia) y no se puede calcular de afuera. No se guarda nada: el finish da 401.
     */
    private AssertionRequest opcionesDeRelleno(String clave) {
        var plantilla = rp.startAssertion(StartAssertionOptions.builder()
            .userVerification(UserVerificationRequirement.PREFERRED)
            .build());
        var llaveFalsa = PublicKeyCredentialDescriptor.builder().id(idDeRelleno(clave)).build();
        var opciones = plantilla.getPublicKeyCredentialRequestOptions().toBuilder()
            .allowCredentials(List.of(llaveFalsa))
            .build();
        return plantilla.toBuilder().publicKeyCredentialRequestOptions(opciones).build();
    }

    private ByteArray idDeRelleno(String clave) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(llaveDeRelleno, "HmacSHA256"));
            return new ByteArray(mac.doFinal(clave.getBytes(StandardCharsets.UTF_8)));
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

    @Transactional
    public boolean finishAuthentication(String email, String responseJson)
            throws IOException, AssertionFailedException {

        var pending = pendingAuthentications.sacar(claveCorreo(email));
        if (pending == null) return false;

        var response = PublicKeyCredential.parseAssertionResponseJson(responseJson);
        var result   = rp.finishAssertion(FinishAssertionOptions.builder()
            .request(pending)
            .response(response)
            .build());

        if (!result.isSuccess()) return false;

        // Actualizar sign_count anti-replay
        credRepo.findByCredentialId(result.getCredential().getCredentialId().getBase64Url())
            .ifPresent(c -> {
                c.setSignCount(result.getSignatureCount());
                c.setLastUsedAt(LocalDateTime.now(Constants.ZONA_CR));
                credRepo.save(c);
            });

        return true;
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

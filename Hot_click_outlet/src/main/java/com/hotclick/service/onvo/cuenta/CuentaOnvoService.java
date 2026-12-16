package com.hotclick.service.onvo.cuenta;

import com.hotclick.model.Empresa;
import com.hotclick.model.EmpresaCuentaOnvo;
import com.hotclick.repository.EmpresaCuentaOnvoRepository;
import com.hotclick.repository.EmpresaRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.HttpClientErrorException;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Cuenta conectada ONVO por empresa. Fail-closed: si ONVO está deshabilitado, sin llave o falla,
 * el registro sigue y la cuenta queda {@code PENDIENTE_ONVO}; el poller reintenta. Solo el estado
 * {@code active} de ONVO (GET) la deja ACTIVA; nada se da por activo sin esa confirmación.
 */
@Service
public class CuentaOnvoService {

    private static final Logger log = LoggerFactory.getLogger(CuentaOnvoService.class);
    static final int MAX_BUSINESS_NAME = 50;
    static final List<String> ESTADOS_POR_CREAR = List.of(EmpresaCuentaOnvo.PENDIENTE_ONVO);
    static final List<String> ESTADOS_POR_CONSULTAR = List.of(
        EmpresaCuentaOnvo.PENDIENTE_ONBOARDING, EmpresaCuentaOnvo.EN_APROBACION, EmpresaCuentaOnvo.INACTIVA,
        EmpresaCuentaOnvo.ACTIVA, EmpresaCuentaOnvo.SUSPENDIDA);

    private final EmpresaCuentaOnvoRepository repo;
    private final EmpresaRepository empresaRepository;
    private final OnvoCuentaConectadaClient client;
    private final TransactionTemplate tx;
    private final boolean habilitado;
    private final Duration vigenciaOnboarding;
    private final int lote;
    private Clock clock = Clock.systemDefaultZone();

    public CuentaOnvoService(EmpresaCuentaOnvoRepository repo, EmpresaRepository empresaRepository,
                             OnvoCuentaConectadaClient client, PlatformTransactionManager txManager,
                             @Value("${payments.onvo.enabled:false}") boolean habilitado,
                             @Value("${onvo.cuentas.onboarding-vigencia:P7D}") Duration vigenciaOnboarding,
                             @Value("${onvo.cuentas.poller.lote:50}") int lote) {
        this.repo = repo;
        this.empresaRepository = empresaRepository;
        this.client = client;
        // REQUIRES_NEW: se ejecuta también desde afterCommit del registro, donde unirse a la tx no persiste.
        this.tx = new TransactionTemplate(txManager);
        this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.habilitado = habilitado;
        this.vigenciaOnboarding = vigenciaOnboarding;
        this.lote = lote;
    }

    void setClock(Clock clock) { this.clock = clock; }

    /**
     * Se llama dentro de la transacción del registro: deja la fila PENDIENTE_ONVO (outbox) y,
     * después del commit, intenta crear la cuenta en ONVO. Nunca lanza hacia el registro.
     */
    public void alRegistrarEmpresa(Empresa empresa) {
        if (empresa == null || empresa.getId() == null) return;
        Long empresaId = empresa.getId();
        try {
            if (repo.findByEmpresaId(empresaId).isEmpty()) {
                EmpresaCuentaOnvo c = new EmpresaCuentaOnvo();
                c.setEmpresaId(empresaId);
                repo.save(c);
            }
        } catch (RuntimeException e) {
            log.error("[onvo-cuentas] No se pudo dejar pendiente la cuenta de empresa={}: {}", empresaId, e.getClass().getSimpleName());
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCommit() { intentarCrearSeguro(empresaId); }
            });
        } else {
            intentarCrearSeguro(empresaId);
        }
    }

    private void intentarCrearSeguro(Long empresaId) {
        try {
            intentarCrear(empresaId);
        } catch (RuntimeException e) {
            log.warn("[onvo-cuentas] Creación diferida falló empresa={}: {}", empresaId, e.getClass().getSimpleName());
        }
    }

    /** Intenta crear la cuenta conectada. Devuelve el estado local resultante. */
    public String intentarCrear(Long empresaId) {
        return tx.execute(s -> {
            EmpresaCuentaOnvo c = repo.findByEmpresaId(empresaId).orElse(null);
            if (c == null) return null;
            if (c.getOnvoAccountId() != null) return c.getEstado();
            if (!habilitado) {
                return pendiente(c, "ONVO deshabilitado (payments.onvo.enabled=false)", false);
            }
            Empresa e = empresaRepository.findById(empresaId).orElse(null);
            if (e == null) return pendiente(c, "Empresa inexistente", true);
            try {
                OnvoCuentaConectadaClient.CuentaCreada creada = client.crear(businessName(e));
                c.setOnvoAccountId(creada.id());
                c.setOnvoStatus(creada.status());
                c.setEstado(mapear(creada.status()));
                c.setOnboardingUrl(creada.onboardingUrl());
                c.setOnboardingExpiraEn(creada.onboardingUrl() != null ? ahora().plus(vigenciaOnboarding) : null);
                c.setUltimoError(null);
                c.setUltimaConsultaEn(ahora());
                repo.save(c);
                log.info("[onvo-cuentas] Cuenta conectada creada empresa={} estado={}", empresaId, c.getEstado());
                return c.getEstado();
            } catch (OnvoCuentaConectadaClient.OnvoNoConfiguradoException ex) {
                return pendiente(c, "ONVO sin llave", false);
            } catch (RuntimeException ex) {
                return pendiente(c, "Error ONVO: " + ex.getClass().getSimpleName(), true);
            }
        });
    }

    private String pendiente(EmpresaCuentaOnvo c, String motivo, boolean contarIntento) {
        c.setEstado(EmpresaCuentaOnvo.PENDIENTE_ONVO);
        c.setUltimoError(motivo.length() > 300 ? motivo.substring(0, 300) : motivo);
        if (contarIntento) c.setIntentos(c.getIntentos() + 1);
        repo.save(c);
        log.warn("[onvo-cuentas] Cuenta queda PENDIENTE_ONVO empresa={} motivo={}", c.getEmpresaId(), c.getUltimoError());
        return EmpresaCuentaOnvo.PENDIENTE_ONVO;
    }

    /** Un ciclo del poller: reintenta creaciones pendientes y consulta estados (ONVO no manda webhook). */
    public void ciclo() {
        for (EmpresaCuentaOnvo c : repo.findByEstadoInOrderByActualizadoEnAsc(ESTADOS_POR_CREAR, PageRequest.of(0, lote))) {
            intentarCrearSeguro(c.getEmpresaId());
        }
        if (!habilitado) return;
        for (EmpresaCuentaOnvo c : repo.findByEstadoInAndOnvoAccountIdIsNotNullOrderByActualizadoEnAsc(ESTADOS_POR_CONSULTAR, PageRequest.of(0, lote))) {
            try {
                consultar(c.getId());
            } catch (RuntimeException e) {
                log.warn("[onvo-cuentas] Consulta de estado falló cuenta={}: {}", c.getId(), e.getClass().getSimpleName());
            }
        }
    }

    /** GET del estado; si sigue en onboarding y el enlace venció, lo regenera (POST onboarding-link). */
    public String consultar(Long cuentaId) {
        return tx.execute(s -> {
            EmpresaCuentaOnvo c = repo.findById(cuentaId).orElse(null);
            if (c == null || c.getOnvoAccountId() == null) return c == null ? null : c.getEstado();
            try {
                OnvoCuentaConectadaClient.CuentaEstado st = client.consultar(c.getOnvoAccountId());
                c.setOnvoStatus(st.status());
                c.setEstado(mapear(st.status()));
                c.setUltimoError(null);
            } catch (HttpClientErrorException.NotFound e) {
                cuentaInexistente(c);
                c.setUltimaConsultaEn(ahora());
                repo.save(c);
                return c.getEstado();
            } catch (RuntimeException e) {
                // Sin confirmación de ONVO nunca se sube a ACTIVA; una ACTIVA que no se pudo consultar se mantiene.
                c.setUltimoError("Error consultando estado: " + e.getClass().getSimpleName());
            }
            c.setUltimaConsultaEn(ahora());
            if (EmpresaCuentaOnvo.PENDIENTE_ONBOARDING.equals(c.getEstado()) && onboardingVencido(c)) {
                regenerar(c);
            }
            repo.save(c);
            return c.getEstado();
        });
    }

    private void regenerar(EmpresaCuentaOnvo c) {
        try {
            String url = client.regenerarOnboarding(c.getOnvoAccountId());
            c.setOnboardingUrl(url);
            c.setOnboardingExpiraEn(url != null ? ahora().plus(vigenciaOnboarding) : null);
        } catch (OnvoCuentaConectadaClient.OnboardingCompletadoException e) {
            c.setOnboardingUrl(null);
            c.setOnboardingExpiraEn(null);
            c.setEstado(EmpresaCuentaOnvo.EN_APROBACION);
        } catch (HttpClientErrorException.NotFound e) {
            cuentaInexistente(c);
        } catch (RuntimeException e) {
            // No se puede regenerar: se descarta el enlace vencido para no mostrarlo; se reintenta el próximo ciclo.
            c.setOnboardingUrl(null);
            c.setUltimoError("Enlace de onboarding vencido, no se pudo regenerar: " + e.getClass().getSimpleName());
        }
    }

    /**
     * S-058: ONVO ya no conoce el id (404, p. ej. cuentas de prueba borradas). Una cuenta ACTIVA nunca se toca
     * (solo queda el aviso en ultimo_error: un 404 suelto no debe apagar cobros). El resto queda INACTIVA, sin id
     * ni enlace y con el motivo: el poller ya no la consulta (sin loops) y, cuando el propietario pida su
     * enlace en «Métodos de cobro», {@code intentarCrear} crea una cuenta nueva una sola vez.
     */
    private void cuentaInexistente(EmpresaCuentaOnvo c) {
        if (EmpresaCuentaOnvo.ACTIVA.equals(c.getEstado())) {
            c.setUltimoError("ONVO respondió 404 al consultar una cuenta ACTIVA; no se modificó, revisar a mano");
            log.warn("[onvo-cuentas] 404 en cuenta ACTIVA empresa={}: sin cambios", c.getEmpresaId());
            return;
        }
        c.setOnvoAccountId(null);
        c.setOnvoStatus("not_found");
        c.setEstado(EmpresaCuentaOnvo.INACTIVA);
        c.setOnboardingUrl(null);
        c.setOnboardingExpiraEn(null);
        c.setUltimoError("La cuenta ya no existe en ONVO (404): INACTIVA; se crea una nueva cuando el propietario pida su enlace");
        log.warn("[onvo-cuentas] Cuenta inexistente en ONVO empresa={}: marcada INACTIVA", c.getEmpresaId());
    }

    boolean onboardingVencido(EmpresaCuentaOnvo c) {
        return c.getOnboardingUrl() == null || c.getOnboardingExpiraEn() == null
            || !c.getOnboardingExpiraEn().isAfter(ahora());
    }

    /** Enlace de onboarding vigente o vacío si no hay o venció. */
    public Optional<String> onboardingUrlVigente(Long empresaId) {
        return repo.findByEmpresaId(empresaId)
            .filter(c -> !onboardingVencido(c))
            .map(EmpresaCuentaOnvo::getOnboardingUrl);
    }

    /**
     * Id para onBehalfOf: solo si la cuenta está ACTIVA (confirmada por GET). En cualquier otro caso
     * null: el cobro sigue como hoy, a nombre de la plataforma (no se bloquea).
     */
    public String onBehalfOfPara(Empresa empresa) {
        if (empresa == null || empresa.getId() == null) return null;
        try {
            return repo.findByEmpresaId(empresa.getId())
                .filter(EmpresaCuentaOnvo::isActiva)
                .map(EmpresaCuentaOnvo::getOnvoAccountId)
                .orElse(null);
        } catch (RuntimeException e) {
            return null;
        }
    }

    static String mapear(String onvoStatus) {
        if (onvoStatus == null) return EmpresaCuentaOnvo.PENDIENTE_ONBOARDING;
        return switch (onvoStatus.trim().toLowerCase(Locale.ROOT)) {
            case "active" -> EmpresaCuentaOnvo.ACTIVA;
            case "awaiting_approval" -> EmpresaCuentaOnvo.EN_APROBACION;
            case "pending_onboarding" -> EmpresaCuentaOnvo.PENDIENTE_ONBOARDING;
            case "temporally_suspended", "permanently_suspended", "restricted" -> EmpresaCuentaOnvo.SUSPENDIDA;
            case "inactive", "deleted" -> EmpresaCuentaOnvo.INACTIVA;
            default -> EmpresaCuentaOnvo.INACTIVA;
        };
    }

    static String businessName(Empresa e) {
        String n = e.getNombreComercial() != null && !e.getNombreComercial().isBlank()
            ? e.getNombreComercial() : e.getNombreEmpresa();
        n = n == null || n.isBlank() ? "Negocio HotClick" : n.trim();
        return n.length() > MAX_BUSINESS_NAME ? n.substring(0, MAX_BUSINESS_NAME).trim() : n;
    }

    /**
     * Estado de la cuenta ONVO para el propietario (pantalla «Métodos de cobro»). Con {@code pedirEnlace}
     * deja la cuenta creada y un enlace de registro vigente (lo regenera si venció). Nunca da por activa
     * una cuenta: el estado sale de lo que ONVO confirmó.
     */
    public Map<String, Object> estadoParaPropietario(Long empresaId, boolean pedirEnlace) {
        // tenant-global-ok: la empresa sale del token en el controlador; sin empresa solo se informa SIN_CUENTA
        EmpresaCuentaOnvo c = empresaId == null ? null : repo.findByEmpresaId(empresaId).orElse(null);
        if (pedirEnlace && empresaId != null) {
            if (c == null) {
                try {
                    EmpresaCuentaOnvo nueva = new EmpresaCuentaOnvo();
                    nueva.setEmpresaId(empresaId);
                    repo.save(nueva);
                } catch (RuntimeException e) {
                    log.warn("[onvo-cuentas] No se pudo dejar pendiente la cuenta de empresa={}: {}", empresaId, e.getClass().getSimpleName());
                }
            }
            intentarCrearSeguro(empresaId);
            c = repo.findByEmpresaId(empresaId).orElse(null);
            if (c != null && EmpresaCuentaOnvo.PENDIENTE_ONBOARDING.equals(c.getEstado()) && onboardingVencido(c)) {
                try {
                    consultar(c.getId());
                } catch (RuntimeException e) {
                    log.warn("[onvo-cuentas] No se pudo renovar el enlace empresa={}: {}", empresaId, e.getClass().getSimpleName());
                }
                c = repo.findByEmpresaId(empresaId).orElse(null);
            }
        }
        if (!pedirEnlace && refrescarAlAbrir(c)) {
            try {
                consultar(c.getId());
            } catch (RuntimeException e) {
                log.warn("[onvo-cuentas] No se pudo refrescar el estado empresa={}: {}", empresaId, e.getClass().getSimpleName());
            }
            c = repo.findByEmpresaId(empresaId).orElse(c);
        }
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("estado", c == null ? "SIN_CUENTA" : c.getEstado());
        boolean enlaceVigente = c != null && EmpresaCuentaOnvo.PENDIENTE_ONBOARDING.equals(c.getEstado()) && !onboardingVencido(c);
        r.put("enlace", enlaceVigente ? c.getOnboardingUrl() : null);
        return r;
    }

    /** ONVO no manda webhook: al abrir la pantalla se consulta si el registro sigue en curso (máx. una vez cada 15 s). */
    private boolean refrescarAlAbrir(EmpresaCuentaOnvo c) {
        if (!habilitado || c == null || c.getOnvoAccountId() == null) return false;
        boolean enCurso = EmpresaCuentaOnvo.PENDIENTE_ONBOARDING.equals(c.getEstado())
            || EmpresaCuentaOnvo.EN_APROBACION.equals(c.getEstado());
        return enCurso && (c.getUltimaConsultaEn() == null || c.getUltimaConsultaEn().isBefore(ahora().minusSeconds(15)));
    }

    private LocalDateTime ahora() { return LocalDateTime.now(clock); }
}

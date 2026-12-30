package com.hotclick.service.suscripcion;

import com.hotclick.model.Empresa;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.SuscripcionRepository;
import com.hotclick.service.AuditoriaAdminRegistroService;
import com.hotclick.utils.Constants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Set;

/**
 * Política de los meses gratis de los planes de pago, una sola vez por negocio, sin perder nunca los días que le
 * queden del trial Emprendedor. Los meses salen de {@link TrialPlanesPagoConfig} (por plan): PYME y NEGOCIO_PLUS 1 mes
 * y EMPRENDEDOR 1 mes para quien no obtuvo puesto en el cupo (del negocio 71 en adelante). Los primeros N del cupo
 * Emprendedor reciben el trial de {@link TrialEmprendedorConfig} (2 meses) y NO reciben además este mes.
 *
 * <p>Elegible = plan con beneficio, días &gt; 0, nunca marcado, SIN historial de plan de pago (PYME/NEGOCIO_PLUS que se
 * haya activado alguna vez, o plan actual de pago), NO en impago (tienda suspendida o plan PAST_DUE / VENCIDO: esos
 * pagan de inmediato) y, si el destino es EMPRENDEDOR, sin puesto de cupo (ya tuvo su trial) ni cupo pendiente de
 * aprobación. La marca se escribe con un UPDATE condicional, nunca con {@code save()} de la entidad.
 */
@Service
public class TrialPlanesPagoService {

    private static final Logger log = LoggerFactory.getLogger(TrialPlanesPagoService.class);
    private static final Set<String> PLANES_DE_PAGO = Set.of("PYME", "NEGOCIO_PLUS");
    private static final Set<String> ESTADOS_PLAN_IMPAGO = Set.of("PAST_DUE", "VENCIDO");

    private final TrialPlanesPagoConfig config;
    private final EmpresaRepository empresaRepo;
    private final SuscripcionRepository suscripcionRepo;

    @Autowired(required = false)
    private AuditoriaAdminRegistroService auditoria;

    @Autowired(required = false)
    private CacheManager cacheManager;

    /** Mensualidad Emprendedor (V300). Opcional: sin él, o con el interruptor apagado, nada cambia. */
    @Autowired(required = false)
    private SuscripcionEmprendedorService emprendedorMensual;

    /** Defensa en profundidad del endpoint de soporte: sin scope (o sin admin real) no se libera nada. */
    @Autowired(required = false)
    private com.hotclick.security.CompanyScope companyScope;

    @Autowired
    public TrialPlanesPagoService(TrialPlanesPagoConfig config, EmpresaRepository empresaRepo,
                                  SuscripcionRepository suscripcionRepo) {
        this.config = config;
        this.empresaRepo = empresaRepo;
        this.suscripcionRepo = suscripcionRepo;
    }

    /** Solo política en memoria (tests): sin consulta de historial ni escritura. */
    public TrialPlanesPagoService(TrialPlanesPagoConfig config) {
        this(config, null, null);
    }

    /** true si el plan está en la lista, hay días y el negocio cumple todas las condiciones de elegibilidad. */
    public boolean elegible(Empresa empresa, String planDestino) {
        if (empresa == null || config.diasOferta(planDestino) <= 0 || empresa.getPrimerMesGratisUsadoEn() != null) {
            return false;
        }
        if (SuspensionImpago.estaSuspendida(empresa.getEstadoEmpresa())
            || ESTADOS_PLAN_IMPAGO.contains(String.valueOf(empresa.getEstadoPlan()))) {
            return false;
        }
        if ("EMPRENDEDOR".equalsIgnoreCase(planDestino)
            && (TrialEmprendedorService.tuvoTrial(empresa)
                || Constants.ESTADO_PLAN_PENDIENTE_CUPO.equals(empresa.getEstadoPlan()))) {
            return false;
        }
        if (tieneHistorialDePago(empresa)) return false;
        // Destino EMPRENDEDOR: una suscripción Emprendedor ya activada (cualquier proveedor) cuenta como mes usado.
        return !("EMPRENDEDOR".equalsIgnoreCase(planDestino) && suscripcionRepo != null && empresa.getId() != null
            && suscripcionRepo.tuvoEmprendedorActivado(empresa.getId()));
    }

    private boolean tieneHistorialDePago(Empresa empresa) {
        String actual = empresa.getPlanSaas() == null ? "" : empresa.getPlanSaas().toUpperCase(Locale.ROOT);
        if (PLANES_DE_PAGO.contains(actual)) return true;
        return suscripcionRepo != null && empresa.getId() != null && suscripcionRepo.tuvoPlanDePago(empresa.getId());
    }

    /** Disponibilidad para el panel: el negocio recibiría el mes gratis en algún plan configurado. */
    public boolean disponible(Empresa empresa) {
        return config.planes().stream().anyMatch(p -> elegible(empresa, p));
    }

    /**
     * Días de trial para un alta de plan de pago: si es elegible, max(días que quedan de Emprendedor, N); si no, solo
     * los días de Emprendedor que queden (comportamiento previo, nunca se pierden). 0 = cobro inmediato.
     */
    public int diasTrial(Empresa empresa, String planDestino, LocalDate hoy) {
        return aplicar(empresa, planDestino, TrialEmprendedorService.diasRestantes(empresa, hoy));
    }

    /** Igual que {@link #diasTrial} pero partiendo de unos días base (Emprendedor o de la suscripción vieja), una sola vez. */
    public int aplicar(Empresa empresa, String planDestino, int diasBase) {
        if (!elegible(empresa, planDestino)) return diasBase;
        // V300: con la mensualidad Emprendedor encendida y el cobro ya iniciado, los días gratis son los que le quedan
        // de su ventana (una sola vez), no el mes normal. Apagada o sin cobro iniciado: comportamiento de siempre.
        if ("EMPRENDEDOR".equalsIgnoreCase(planDestino) && emprendedorMensual != null) {
            int ventana = emprendedorMensual.diasGratisParaAlta(empresa);
            if (ventana >= 0) return Math.max(diasBase, ventana);
        }
        return Math.max(diasBase, config.diasDe(planDestino));
    }

    /** Días gratis configurados para el plan (meses del plan × días por mes); 0 si el plan no tiene beneficio. */
    public int diasConfigurados(String planDestino) {
        return config.diasDe(planDestino);
    }

    /** Marca incondicional bajo el lock del alta (UPDATE condicional en BD; la entidad en memoria también). */
    public void marcarUsado(Empresa empresa) {
        LocalDateTime ahora = LocalDateTime.now(Constants.ZONA_CR);
        empresa.setPrimerMesGratisUsadoEn(ahora);
        if (empresaRepo != null && empresa.getId() != null) {
            int filas = empresaRepo.marcarPrimerMesGratis(empresa.getId(), ahora);
            if (filas == 0) {
                log.warn("[primer-mes-gratis] la marca ya estaba escrita empresa={}", empresa.getId());
            }
        }
    }

    /**
     * Marca que el negocio ya recibió el primer mes gratis (si el plan era elegible y se concedieron días). UPDATE
     * condicional {@code WHERE primer_mes_gratis_usado_en IS NULL}; la entidad en memoria se actualiza igual.
     */
    public boolean marcarSiCorresponde(Empresa empresa, String planDestino, int diasConcedidos) {
        if (diasConcedidos <= 0 || !elegible(empresa, planDestino)) return false;
        marcarUsado(empresa);
        return true;
    }

    /**
     * Soporte: libera la marca de un negocio (p. ej. abandonó antes de guardar la tarjeta). Motivo obligatorio y
     * asiento de auditoría. Devuelve true si había marca. La elegibilidad igual exige no tener historial de pago.
     *
     * <p>Decisión (29-nov-2026): liberar la marca NO devuelve ni toca el cupo de los primeros N de Emprendedor (ese
     * contador vive en {@code CupoEmprendedorService} y solo baja al rechazar o borrar el negocio, nunca por esta vía).
     * Un negocio liberado vuelve a ser elegible a lo sumo para el mes normal de su plan, nunca para los 2 meses del
     * cupo: así soporte no puede usarlo para regalar el beneficio mayor dos veces.
     */
    @Transactional
    public boolean liberarMarca(Long empresaId, String motivo) {
        exigirAdmin();
        if (empresaId == null || motivo == null || motivo.isBlank()) {
            throw new IllegalArgumentException("El motivo es obligatorio.");
        }
        empresaRepo.findById(empresaId)
            .orElseThrow(() -> new java.util.NoSuchElementException("Empresa no encontrada"));
        boolean habia = empresaRepo.limpiarPrimerMesGratis(empresaId) > 0;
        if (auditoria != null) {
            auditoria.registrar("PRIMER_MES_GRATIS_LIBERAR", "Empresa", empresaId, empresaId,
                (habia ? "Marca liberada. " : "Sin marca previa. ") + "Motivo: " + motivo.trim());
        }
        if (cacheManager != null) {
            Cache c = cacheManager.getCache("tenantInfo");
            if (c != null) c.evict(empresaId);
        }
        log.info("[primer-mes-gratis] marca liberada por admin empresa={} habia={}", empresaId, habia);
        return habia;
    }

    /** Solo un ADMIN de plataforma sin impersonar (mismo patrón que FiscalVerificacionService). */
    private void exigirAdmin() {
        if (companyScope == null || !companyScope.isAdminIT() || companyScope.isImpersonating()) {
            throw new com.hotclick.exception.TenantAccessDeniedException(
                "Solo un administrador de plataforma libera el primer mes gratis");
        }
    }
}

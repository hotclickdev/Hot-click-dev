package com.hotclick.service.suscripcion;

import com.hotclick.model.Empresa;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.SuscripcionEmprendedorRepository;
import com.hotclick.repository.SuscripcionRepository;
import com.hotclick.utils.Constants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Mensualidad opcional del plan Emprendedor (pedido del dueño 2026-12-20), TODA detrás de
 * {@code suscripcion_emprendedor_enabled} (apagada por defecto: sin cambios en dinero ni pantallas).
 *
 * <p>El cobro real lo hace el billing ONVO existente (mismo flujo, recordatorios e impago que PYME/NEGOCIO_PLUS); este
 * servicio solo (1) marca cuándo empieza el cobro de un negocio y sus días gratis (una vez), (2) opcionalmente, con
 * {@code exigir_pago}, lo pasa a REQUIERE_MEMBRESIA al terminar los días gratis (preparar sí, vender no; nunca
 * suspende por error de ONVO) y (3) arma el aviso para el panel. El monto publicado sale de {@link PreciosPlanesConfig}
 * (el mismo que ONVO verifica) y solo se muestra si coincide con el monto de la config: nada del cliente lo decide.
 */
@Service
public class SuscripcionEmprendedorService {

    private static final Logger log = LoggerFactory.getLogger(SuscripcionEmprendedorService.class);
    private static final String PLAN = "EMPRENDEDOR";

    private final SuscripcionEmprendedorConfigLector lector;
    private final SuscripcionEmprendedorRepository repo;
    private final EmpresaRepository empresaRepo;
    private final SuscripcionRepository suscripcionRepo;
    private final PreciosPlanesConfig precios;
    private final Clock clock;

    @Autowired(required = false)
    private CacheManager cacheManager;

    @Autowired
    public SuscripcionEmprendedorService(SuscripcionEmprendedorConfigLector lector, SuscripcionEmprendedorRepository repo,
                                         EmpresaRepository empresaRepo, SuscripcionRepository suscripcionRepo,
                                         PreciosPlanesConfig precios) {
        this(lector, repo, empresaRepo, suscripcionRepo, precios, Clock.system(Constants.ZONA_CR));
    }

    SuscripcionEmprendedorService(SuscripcionEmprendedorConfigLector lector, SuscripcionEmprendedorRepository repo,
                                  EmpresaRepository empresaRepo, SuscripcionRepository suscripcionRepo,
                                  PreciosPlanesConfig precios, Clock clock) {
        this.lector = lector;
        this.repo = repo;
        this.empresaRepo = empresaRepo;
        this.suscripcionRepo = suscripcionRepo;
        this.precios = precios;
        this.clock = clock;
    }

    public boolean activo() {
        return lector.leer().enabled();
    }

    public LocalDate hoy() {
        return LocalDate.now(clock);
    }

    /** Resumen del job para logs. */
    public record Resultado(int iniciados, int exigidos) {}

    /** Cuerpo del job diario. Cada negocio en su propia transacción corta: un fallo no afecta a los demás. */
    public Resultado procesar() {
        SuscripcionEmprendedorConfig cfg = lector.leer();
        if (!cfg.enabled()) return new Resultado(0, 0);
        LocalDate hoy = hoy();
        int iniciados = 0;
        int exigidos = 0;
        for (Long id : repo.idsSinCobroIniciado()) {
            try {
                if (iniciarCobro(id, hoy, cfg)) iniciados++;
            } catch (RuntimeException e) {
                log.warn("[suscripcion-emprendedor] no se pudo iniciar el cobro empresa={}: {}", id, e.getClass().getSimpleName());
            }
        }
        if (cfg.exigirPago()) {
            for (Long id : repo.idsConCobroIniciado(hoy)) {
                try {
                    if (exigirPago(id, hoy)) exigidos++;
                } catch (RuntimeException e) {
                    log.warn("[suscripcion-emprendedor] no se pudo exigir pago empresa={}: {}", id, e.getClass().getSimpleName());
                }
            }
        }
        if (iniciados + exigidos > 0) {
            log.info("[suscripcion-emprendedor] cobros iniciados={} exigidos={}", iniciados, exigidos);
        }
        return new Resultado(iniciados, exigidos);
    }

    /**
     * Marca el inicio de cobro de UN negocio (una sola vez). cobro_desde = el día que corresponde, pero nunca anterior
     * a hoy (si el interruptor se enciende tarde, los días gratis arrancan hoy y no ya vencidos).
     */
    @Transactional
    public boolean iniciarCobro(Long id, LocalDate hoy, SuscripcionEmprendedorConfig cfg) {
        Empresa e = empresaRepo.findByIdForUpdate(id).orElse(null);
        if (e == null || !SuscripcionEmprendedorPolicy.debeEmpezarCobro(e, hoy, cfg.diasGracia())) return false;
        if (tieneSuscripcionVigente(id) || tuvoPlanDePago(id)) return false; // nunca a quien ya paga o pagó otro plan
        LocalDate corresponde = SuscripcionEmprendedorPolicy.cobroCorrespondeDesde(e, cfg.diasGracia());
        LocalDate desde = corresponde.isBefore(hoy) ? hoy : corresponde;
        boolean tuvoHistorial = suscripcionRepo.tuvoEmprendedorActivado(id);
        int gratis = SuscripcionEmprendedorPolicy.diasGratisAlEmpezar(e, cfg.diasGratis(), tuvoHistorial);
        LocalDate hasta = gratis > 0 ? desde.plusDays(gratis - 1L) : null;
        int filas = repo.marcarInicioCobro(id, desde, hasta);
        if (filas > 0) evictTenant(id);
        return filas > 0;
    }

    /** Pasa a REQUIERE_MEMBRESIA al terminar los días gratis; solo si sigue sano y sin suscripción vigente. */
    @Transactional
    public boolean exigirPago(Long id, LocalDate hoy) {
        Empresa e = empresaRepo.findByIdForUpdate(id).orElse(null);
        if (e == null || !SuscripcionEmprendedorPolicy.esCandidata(e)
            || !SuscripcionEmprendedorPolicy.gratisTerminado(e, hoy)) {
            return false;
        }
        if (tieneSuscripcionVigente(id)) return false;
        e.setEstadoPlan(Constants.ESTADO_PLAN_REQUIERE_MEMBRESIA);
        empresaRepo.save(e);
        evictTenant(id);
        return true;
    }

    /**
     * Días de trial a mandar a ONVO si el negocio ya está en su ventana gratis de inicio de cobro; -1 si no aplica
     * (interruptor apagado o cobro sin iniciar): entonces rige el comportamiento de siempre.
     */
    public int diasGratisParaAlta(Empresa e) {
        if (e == null || !activo() || e.getSuscripcionEmprendedorCobroDesde() == null) return -1;
        return SuscripcionEmprendedorPolicy.diasGratisRestantes(e, hoy());
    }

    /**
     * Aviso para «Mi plan». null (no se muestra nada) con el interruptor apagado, si no es Emprendedor sano, si aún
     * no cumple el mes, o si el monto publicado no coincide con el de la config (fail-closed).
     */
    public Map<String, Object> aviso(Long empresaId) {
        SuscripcionEmprendedorConfig cfg = lector.leer();
        if (!cfg.enabled() || empresaId == null) return null;
        Empresa e = empresaRepo.findById(empresaId).orElse(null);
        if (e == null || !SuscripcionEmprendedorPolicy.esCandidata(e)) return null;
        LocalDate hoy = hoy();
        LocalDate desde = e.getSuscripcionEmprendedorCobroDesde();
        if (desde == null) {
            LocalDate corresponde = SuscripcionEmprendedorPolicy.cobroCorrespondeDesde(e, cfg.diasGracia());
            if (corresponde == null || hoy.isBefore(corresponde)) return null; // aún en el mes de gracia: nada
            desde = corresponde;
        }
        Optional<BigDecimal> publicado = precios.precioPublicoUsd(PLAN);
        boolean enCrc = precios.monedaPublica().filter("CRC"::equals).isPresent();
        if (publicado.isEmpty() || !enCrc || publicado.get().compareTo(BigDecimal.valueOf(cfg.montoCrc())) != 0) {
            log.warn("[suscripcion-emprendedor] monto publicado distinto del configurado: no se muestra el cobro");
            return null;
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("montoCrc", cfg.montoCrc());
        m.put("moneda", "CRC");
        m.put("cobroDesde", desde);
        int gratis = SuscripcionEmprendedorPolicy.diasGratisRestantes(e, hoy);
        if (gratis > 0) {
            m.put("diasGratisRestantes", gratis);
            m.put("gratisHasta", e.getSuscripcionEmprendedorGratisHasta());
        }
        return m;
    }

    private boolean tieneSuscripcionVigente(Long id) {
        return suscripcionRepo.findActivaByEmpresaId(id).isPresent();
    }

    private boolean tuvoPlanDePago(Long id) {
        return suscripcionRepo.tuvoPlanDePago(id);
    }

    private void evictTenant(Long empresaId) {
        if (cacheManager == null) return;
        Cache c = cacheManager.getCache("tenantInfo");
        if (c != null) c.evict(empresaId);
    }
}

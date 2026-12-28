package com.hotclick.service.onvo.cuenta;

import com.hotclick.model.EnlacePagoOnvo;
import com.hotclick.payment.OnvoPaymentProvider;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.EnlacePagoOnvoRepository;
import com.hotclick.service.OnvoService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * Enlaces de pago único de ONVO para cobrar una factura tardía de un negocio. Se crean a nombre de HotClick
 * (sin onBehalfOf). El pago lo confirma siempre una relectura por GET a ONVO, nunca el cuerpo del webhook.
 * La cancelación expira la sesión en ONVO y es fail-closed: sin confirmación de ONVO el enlace sigue CREADO.
 */
@Service
public class EnlacePagoOnvoService {

    private static final Logger log = LoggerFactory.getLogger(EnlacePagoOnvoService.class);

    public static final int MONTO_MIN_CRC = 1_000;
    public static final int MONTO_MAX_CRC = 10_000_000;
    public static final int MOTIVO_MIN = 5;
    public static final int MOTIVO_MAX = 200;
    public static final int MAX_LIST_ENLACES = 50;
    static final String TIPO_METADATA = "ENLACE_FACTURA_TARDIA";

    /** Resultado del webhook checkout-session.succeeded para una sesión. */
    public enum ResultadoWebhook { NO_ES_ENLACE, PAGADO, DUPLICADO, NO_VERIFICADO, DATOS_DISTINTOS, NO_CONSULTABLE }

    /** Conflicto de negocio (409): enlace ya abierto, no cancelable, ONVO sin confirmar. */
    public static class EnlaceConflictoException extends RuntimeException {
        public EnlaceConflictoException(String m) { super(m); }
    }

    private final EnlacePagoOnvoRepository repo;
    private final EmpresaRepository empresaRepository;
    private final OnvoService onvoService;
    private final OnvoPaymentProvider provider;
    private final com.hotclick.service.fiscal.ConfiguracionFiscalService config;
    private final String appUrl;
    private final int lote;

    public EnlacePagoOnvoService(EnlacePagoOnvoRepository repo, EmpresaRepository empresaRepository,
                                 OnvoService onvoService, OnvoPaymentProvider provider,
                                 com.hotclick.service.fiscal.ConfiguracionFiscalService config,
                                 @Value("${app.url:http://localhost:3000}") String appUrl,
                                 @Value("${onvo.enlaces.lote:50}") int lote) {
        this.repo = repo;
        this.empresaRepository = empresaRepository;
        this.onvoService = onvoService;
        this.provider = provider;
        this.config = config;
        this.appUrl = appUrl;
        this.lote = lote;
    }

    /** Factura del negocio (opcional) a la que se ata un enlace: tiene que ser de ese negocio. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.hotclick.repository.FacturaNegocioRepository facturas;

    void setFacturasParaTest(com.hotclick.repository.FacturaNegocioRepository r) { this.facturas = r; }

    /** V299: avisa a quien espera el pago (recargo por factura de pedido). Opcional: sin publicador no hay aviso. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private org.springframework.context.ApplicationEventPublisher publicador;

    void setPublicadorParaTest(org.springframework.context.ApplicationEventPublisher p) { this.publicador = p; }

    /** Sin factura: el enlace no queda atado y no se cancela solo al recibir una factura. */
    public EnlacePagoOnvo crear(Long empresaId, Integer montoCrc, String motivo) {
        return crear(empresaId, montoCrc, motivo, null);
    }

    /**
     * El monto, el motivo y la factura se validan acá (servidor). La factura, si viene, tiene que ser del negocio:
     * solo esa factura cancela el enlace cuando HotClick la aprueba.
     */
    public EnlacePagoOnvo crear(Long empresaId, Integer montoCrc, String motivo, Long facturaNegocioId) {
        // Apagado por defecto hasta validar con el sandbox de ONVO. Listar, cancelar y el webhook siguen funcionando.
        if (config == null || !config.enlacesPagoActivos()) {
            throw new EnlaceConflictoException("Enlaces de pago desactivados");
        }
        if (montoCrc == null || montoCrc < MONTO_MIN_CRC || montoCrc > MONTO_MAX_CRC) {
            throw new IllegalArgumentException("El monto debe estar entre " + MONTO_MIN_CRC + " y " + MONTO_MAX_CRC + " colones");
        }
        String m = motivo == null ? "" : motivo.trim();
        if (m.length() < MOTIVO_MIN || m.length() > MOTIVO_MAX) {
            throw new IllegalArgumentException("El motivo debe tener entre " + MOTIVO_MIN + " y " + MOTIVO_MAX + " caracteres");
        }
        if (empresaId == null || !empresaRepository.existsById(empresaId)) {
            throw new IllegalArgumentException("Empresa no encontrada");
        }
        if (facturaNegocioId != null
            && (facturas == null || facturas.findByIdAndEmpresaId(facturaNegocioId, empresaId).isEmpty())) {
            throw new IllegalArgumentException("La factura no es de este negocio");
        }
        if (!repo.findByEmpresaIdAndEstado(empresaId, EnlacePagoOnvo.CREADO).isEmpty()) {
            throw new EnlaceConflictoException("El negocio ya tiene un enlace de pago abierto. Cancelalo o esperá a que se pague.");
        }
        OnvoService.OnvoCheckoutSession sesion = onvoService.crearCheckoutSession(
            montoCrc, m, appUrl + "/admin?enlacePago=ok", appUrl + "/admin?enlacePago=cancelado", null,
            Map.of("tipo", TIPO_METADATA, "empresaId", String.valueOf(empresaId)));
        EnlacePagoOnvo e = new EnlacePagoOnvo();
        e.setEmpresaId(empresaId);
        e.setMontoCrc(montoCrc);
        e.setMotivo(m);
        e.setFacturaNegocioId(facturaNegocioId);
        e.setOnvoSessionId(sesion.id());
        e.setUrl(sesion.url());
        try {
            e = repo.saveAndFlush(e);
        } catch (org.springframework.dao.DataIntegrityViolationException ex) {
            // Dos altas a la vez: el índice único parcial deja pasar solo un enlace abierto por negocio.
            provider.expirarSesionParaCancelar(sesion.id());
            throw new EnlaceConflictoException("El negocio ya tiene un enlace de pago abierto. Cancelalo o esperá a que se pague.");
        } catch (RuntimeException ex) {
            log.error("[onvo-enlace] Sesión creada en ONVO pero no se pudo guardar empresa={} sesion={}",
                empresaId, OnvoService.enmascarar(sesion.id()));
            provider.expirarSesionParaCancelar(sesion.id());
            throw ex;
        }
        log.info("[onvo-enlace] Enlace creado id={} empresa={} monto={}", e.getId(), empresaId, montoCrc);
        return e;
    }

    /** Cancela (expire en ONVO). Si ONVO no confirma, el enlace sigue CREADO y se avisa. */
    public EnlacePagoOnvo cancelar(Long enlaceId) {
        EnlacePagoOnvo e = repo.findById(enlaceId).orElseThrow(() -> new IllegalArgumentException("Enlace no encontrado"));
        if (!e.abierto()) throw new EnlaceConflictoException("El enlace ya está " + e.getEstado());
        boolean expirada;
        try {
            expirada = provider.expirarSesionParaCancelar(e.getOnvoSessionId());
        } catch (RuntimeException ex) {
            log.warn("[onvo-enlace] Expire falló id={}: {}", enlaceId, ex.getClass().getSimpleName());
            throw new EnlaceConflictoException("ONVO no respondió; el enlace sigue abierto. Reintentá.");
        }
        if (!expirada) {
            // Posible carrera: se pagó justo antes de cancelar. Se relee para no dejar un pago sin registrar.
            if (confirmarPagadoPorGet(e) == ResultadoWebhook.PAGADO) {
                throw new EnlaceConflictoException("El enlace ya fue pagado; no se puede cancelar.");
            }
            throw new EnlaceConflictoException("ONVO no confirmó la cancelación; el enlace sigue abierto.");
        }
        LocalDateTime ahora = LocalDateTime.now();
        if (repo.marcarCancelado(enlaceId, ahora) == 0) {
            // Carrera: otro hilo lo cerró mientras expirábamos la sesión (p. ej. se pagó). No se pisa a CANCELADO.
            String estado = repo.findById(enlaceId).map(EnlacePagoOnvo::getEstado).orElse(e.getEstado());
            throw new EnlaceConflictoException("El enlace ya está " + estado);
        }
        e.setEstado(EnlacePagoOnvo.CANCELADO);
        e.setCerradoEn(ahora);
        log.info("[onvo-enlace] Enlace cancelado id={}", enlaceId);
        return e;
    }

    /** Webhook checkout-session.succeeded: idempotente; solo marca PAGADO si ONVO confirma paid por GET. */
    @Transactional
    public ResultadoWebhook confirmarPorWebhook(String sessionId) {
        EnlacePagoOnvo e = repo.findByOnvoSessionId(sessionId).orElse(null);
        if (e == null) return ResultadoWebhook.NO_ES_ENLACE;
        if (EnlacePagoOnvo.PAGADO.equals(e.getEstado())) return ResultadoWebhook.DUPLICADO;
        return confirmarPagadoPorGet(e);
    }

    private ResultadoWebhook confirmarPagadoPorGet(EnlacePagoOnvo e) {
        Map<?, ?> sesion;
        try {
            sesion = onvoService.obtenerCheckoutSession(e.getOnvoSessionId());
        } catch (RuntimeException ex) {
            return ResultadoWebhook.NO_CONSULTABLE;
        }
        if (sesion == null || sesion.isEmpty()) return ResultadoWebhook.NO_CONSULTABLE;
        if (!"paid".equalsIgnoreCase(String.valueOf(sesion.get("paymentStatus")))) return ResultadoWebhook.NO_VERIFICADO;
        if (!montoYMonedaCoinciden(e, sesion)) {
            log.error("[ALERTA-PAGO] Enlace {} pagado con monto o moneda distintos a los del enlace: no se marca PAGADO", e.getId());
            return ResultadoWebhook.DATOS_DISTINTOS;
        }
        if (!EnlacePagoOnvo.CREADO.equals(e.getEstado())) {
            log.warn("[onvo-enlace] Pago recibido en un enlace {}: id={}", e.getEstado(), e.getId());
        }
        // Update atómico: con dos entregas a la vez, una sola gana y publica el aviso.
        LocalDateTime ahora = LocalDateTime.now();
        if (repo.marcarPagado(e.getId(), ahora) == 0) {
            return ResultadoWebhook.DUPLICADO;
        }
        e.setEstado(EnlacePagoOnvo.PAGADO);
        e.setPagadoEn(ahora);
        e.setCerradoEn(ahora);
        log.info("[onvo-enlace] Enlace pagado id={} empresa={}", e.getId(), e.getEmpresaId());
        if (publicador != null) {
            try {
                publicador.publishEvent(new com.hotclick.service.fiscal.obligacion.EnlacePagoPagadoEvent(e.getId(), e.getEmpresaId()));
            } catch (RuntimeException ex) {
                log.warn("[onvo-enlace] aviso de pago no entregado id={}: {}", e.getId(), ex.getClass().getSimpleName());
            }
        }
        return ResultadoWebhook.PAGADO;
    }

    /** Ids de los enlaces abiertos atados a una factura del negocio. Sin factura, ninguno. */
    public List<Long> idsAbiertosDeFactura(Long empresaId, Long facturaNegocioId) {
        if (empresaId == null || facturaNegocioId == null) return List.of();
        return repo.findByEmpresaIdAndFacturaNegocioIdAndEstado(empresaId, facturaNegocioId, EnlacePagoOnvo.CREADO)
            .stream().mapToLong(EnlacePagoOnvo::getId).boxed().toList();
    }

    /** Ids de los enlaces abiertos de una empresa (a lo sumo uno por la regla de creación). */
    public List<Long> idsAbiertosDe(Long empresaId) {
        return repo.findByEmpresaIdAndEstado(empresaId, EnlacePagoOnvo.CREADO)
            .stream().mapToLong(EnlacePagoOnvo::getId).boxed().toList();
    }

    /** Ids de los enlaces abiertos más antiguos, por lote, para la conciliación. */
    public List<Long> idsAbiertosLote() {
        return repo.findByEstadoOrderByCreadoEnAsc(EnlacePagoOnvo.CREADO, PageRequest.of(0, lote))
            .stream().mapToLong(EnlacePagoOnvo::getId).boxed().toList();
    }

    /** ONVO cobra en unidad menor (colones x 100, igual que se envió): el total y la moneda tienen que coincidir. */
    static boolean montoYMonedaCoinciden(EnlacePagoOnvo e, Map<?, ?> sesion) {
        Object total = sesion.get("amountTotal");
        Object moneda = sesion.get("currency");
        if (total == null || moneda == null) return false;
        try {
            return new java.math.BigDecimal(String.valueOf(total)).compareTo(java.math.BigDecimal.valueOf(e.getMontoCrc() * 100L)) == 0
                && "CRC".equalsIgnoreCase(String.valueOf(moneda));
        } catch (NumberFormatException ex) {
            return false;
        }
    }

    /** Red de seguridad si el webhook se pierde: relee uno abierto y lo cierra como PAGADO o EXPIRADO. */
    public void conciliarUno(Long enlaceId) {
        EnlacePagoOnvo e = repo.findById(enlaceId).orElse(null);
        if (e == null || !e.abierto()) return;
        Map<?, ?> s = onvoService.obtenerCheckoutSession(e.getOnvoSessionId());
        if (s == null || s.isEmpty()) return;
        if ("paid".equalsIgnoreCase(String.valueOf(s.get("paymentStatus")))) {
            confirmarPagadoPorGet(e);
        } else if ("expired".equalsIgnoreCase(String.valueOf(s.get("status")))) {
            e.setEstado(EnlacePagoOnvo.EXPIRADO);
            e.setCerradoEn(LocalDateTime.now());
            repo.save(e);
        }
    }

    /** Los más recientes, con tope. */
    public List<EnlacePagoOnvo> listar(Long empresaId) {
        return repo.findByEmpresaIdOrderByCreadoEnDesc(empresaId, PageRequest.of(0, MAX_LIST_ENLACES));
    }

    /** Solo los abiertos de la empresa de la sesión (aviso al negocio). */
    public List<EnlacePagoOnvo> abiertosDe(Long empresaId) {
        return repo.findByEmpresaIdAndEstado(empresaId, EnlacePagoOnvo.CREADO);
    }
}

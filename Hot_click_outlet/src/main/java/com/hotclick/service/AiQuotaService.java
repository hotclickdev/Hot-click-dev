package com.hotclick.service;
import com.hotclick.service.ai.UsoTokens;
import com.hotclick.utils.Constants;

import com.hotclick.model.AiUso;
import com.hotclick.model.Empresa;
import com.hotclick.model.Plan;
import com.hotclick.repository.AiUsoRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.security.RateLimiter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Controla el consumo mensual de créditos de IA por empresa.
 *
 * Límites leídos directamente de Plan.maxCreditosAi:
 *   -1 = ilimitado   (NEGOCIO_PLUS / ADMIN)
 *    0 = sin consultas (EMPRENDEDOR hoy: V105 lo dejó en 0; si se le da cupo, además va detrás del flag 'copilot_emprendedor')
 *   80 = 80/mes      (PYME)
 *
 * El flujo atómico correcto es:
 *   1. verificarYReservar()  — decrementa el slot ANTES del call HTTP a Claude
 *   2. actualizarTokens()    — actualiza tokens IN/OUT DESPUÉS del call
 * No llamar registrarUso() si ya se usó verificarYReservar().
 *
 * Plan ilimitado (-1): también se cuenta cada llamada y rige un tope diario de seguridad
 * ({@code hotclick.ia.copilot.tope-diario-ilimitado}, 300 por negocio; el plan interno ADMIN no lo lleva).
 * Si la IA no responde, {@link #devolverConsulta(Long)} devuelve la consulta (ver {@link ReservaConsultaIa}).
 */
@Service
public class AiQuotaService {

    @Autowired private AiUsoRepository     aiUsoRepository;
    @Autowired private EmpresaRepository   empresaRepository;
    @Autowired private FeatureFlagService  featureFlagService;
    @Autowired private RateLimiter         rateLimiter;

    /** Tope de consultas por día y negocio para planes ilimitados; 0 o menos = sin tope. */
    @Value("${hotclick.ia.copilot.tope-diario-ilimitado:300}")
    private int topeDiarioIlimitado = 300;

    private static final int VENTANA_DIA_SEG = 24 * 60 * 60;

    /** Resultado de reservar una consulta de IA. */
    public enum ResultadoReserva {
        OK(""),
        SIN_PLAN("Tu plan no incluye consultas con Hot. Podés mejorar tu plan para usarlas."),
        CUOTA_MENSUAL_AGOTADA("Ya usaste todas las consultas con Hot de este mes. Se renuevan el mes que viene, o podés mejorar tu plan."),
        TOPE_DIARIO("Llegaste al tope diario de uso razonable de consultas con Hot. Volvé a intentarlo mañana.");

        private final String mensaje;
        ResultadoReserva(String mensaje) { this.mensaje = mensaje; }

        /** Texto para el usuario cuando se negó la reserva (vacío si fue OK). */
        public String mensajeUsuario() { return mensaje; }
    }

    // ── API pública ───────────────────────────────────────────────────────────

    /** Retorna true si la empresa puede hacer al menos un call de IA este mes. */
    @Transactional(readOnly = true)
    public boolean puedeUsarAi(Long empresaId) {
        Empresa empresa = empresaRepository.findById(empresaId).orElse(null);
        if (empresa == null) return false;

        int limite = resolverLimite(empresa);
        if (limite < 0) return true;   // ilimitado
        if (limite == 0) return false;

        LocalDate hoy = LocalDate.now(Constants.ZONA_CR);
        AiUso uso = aiUsoRepository.findByEmpresaIdAndAnioAndMes(
            empresaId, hoy.getYear(), hoy.getMonthValue()).orElse(null);
        int llamadas = (uso != null) ? uso.getLlamadas() : 0;
        return llamadas < limite;
    }

    /**
     * Check-and-reserve atómico: incrementa el contador de llamadas con
     * WHERE llamadas < limite (UPSERT condicional).
     * Llamar ANTES del request HTTP a Claude. Retorna true si el slot fue reservado.
     * Elimina el race condition TOCTOU que tendría puedeUsarAi() + registrarUso().
     */
    @Transactional
    public boolean verificarYReservar(Long empresaId) {
        return reservar(empresaId) == ResultadoReserva.OK;
    }

    /** ¿Hay cupo para una consulta? Solo mira, no reserva (para decidir antes de gastar un clasificador). */
    @Transactional(readOnly = true)
    public ResultadoReserva verificarCupo(Long empresaId) {
        Empresa empresa = empresaRepository.findById(empresaId).orElse(null);
        if (empresa == null) return ResultadoReserva.SIN_PLAN;
        int limite = resolverLimite(empresa);
        if (limite == 0) return ResultadoReserva.SIN_PLAN;
        if (limite < 0) return ResultadoReserva.OK; // el tope diario se aplica al reservar
        return puedeUsarAi(empresaId) ? ResultadoReserva.OK : ResultadoReserva.CUOTA_MENSUAL_AGOTADA;
    }

    /** Igual que {@link #verificarYReservar} pero dice POR QUÉ se negó, para dar un mensaje claro. */
    @Transactional
    public ResultadoReserva reservar(Long empresaId) {
        Empresa empresa = empresaRepository.findById(empresaId).orElse(null);
        if (empresa == null) return ResultadoReserva.SIN_PLAN;

        int limite = resolverLimite(empresa);
        if (limite == 0) return ResultadoReserva.SIN_PLAN;

        LocalDate hoy = LocalDate.now(Constants.ZONA_CR);
        if (limite < 0) {
            // Ilimitado: tope diario de seguridad (salvo el plan interno ADMIN) y se cuenta siempre.
            if (!"ADMIN".equals(empresa.getPlanSaas()) && topeDiarioIlimitado > 0
                    && !rateLimiter.tryAcquireEstricto("empresa:" + empresaId + ":ai:diario",
                        topeDiarioIlimitado, VENTANA_DIA_SEG)) {
                return ResultadoReserva.TOPE_DIARIO;
            }
            aiUsoRepository.upsertIncrement(empresaId, hoy.getYear(), hoy.getMonthValue(), 1, 0, 0, 0L, 0L);
            return ResultadoReserva.OK;
        }

        List<Object[]> result = aiUsoRepository.reservarSlot(
            empresaId, hoy.getYear(), hoy.getMonthValue(), limite);
        return result.isEmpty() ? ResultadoReserva.CUOTA_MENSUAL_AGOTADA : ResultadoReserva.OK;
    }

    /**
     * Devuelve una consulta reservada que no produjo respuesta (falla de la IA). Atómico en SQL y sin bajar de 0.
     * Usar solo a través de {@link ReservaConsultaIa}, que evita la doble devolución.
     * El contador diario del plan ilimitado no se devuelve: es un tope de seguridad, no de facturación.
     */
    @Transactional
    public boolean devolverConsulta(Long empresaId) {
        LocalDate hoy = LocalDate.now(Constants.ZONA_CR);
        return aiUsoRepository.liberarSlot(empresaId, hoy.getYear(), hoy.getMonthValue()) > 0;
    }

    /** Incrementa contadores completos (llamadas + tokens). Usar cuando NO se usó verificarYReservar(). */
    @Transactional
    public void registrarUso(Long empresaId, int tokensEntrada, int tokensSalida) {
        registrarUso(empresaId, UsoTokens.de(tokensEntrada, tokensSalida));
    }

    /** Igual que {@link #registrarUso(Long, int, int)} pero con los tokens de caché. */
    @Transactional
    public void registrarUso(Long empresaId, UsoTokens uso) {
        LocalDate hoy = LocalDate.now(Constants.ZONA_CR);
        aiUsoRepository.upsertIncrement(empresaId, hoy.getYear(), hoy.getMonthValue(),
            1, uso.entrada(), uso.salida(), uso.cacheLectura(), uso.cacheEscritura());
    }

    /** Actualiza solo tokens IN/OUT después del call a Claude. Llamadas ya fue incrementado por verificarYReservar(). */
    @Transactional
    public void actualizarTokens(Long empresaId, int tokensEntrada, int tokensSalida) {
        actualizarTokens(empresaId, UsoTokens.de(tokensEntrada, tokensSalida));
    }

    /**
     * Suma los tokens de una llamada a Claude (entrada, salida y caché) al mes de la empresa
     * sin tocar {@code llamadas}. UPSERT: persiste aunque aún no exista fila del mes.
     */
    @Transactional
    public void actualizarTokens(Long empresaId, UsoTokens uso) {
        if (uso == null || uso.esVacio()) return;
        LocalDate hoy = LocalDate.now(Constants.ZONA_CR);
        aiUsoRepository.actualizarTokens(empresaId, hoy.getYear(), hoy.getMonthValue(),
            uso.entrada(), uso.salida(), uso.cacheLectura(), uso.cacheEscritura());
    }

    /** Resumen del consumo del mes actual para el dashboard. */
    @Transactional(readOnly = true)
    public Map<String, Object> getUsoMes(Long empresaId) {
        Empresa empresa = empresaRepository.findById(empresaId).orElse(null);
        LocalDate hoy = LocalDate.now(Constants.ZONA_CR);
        AiUso uso = aiUsoRepository.findByEmpresaIdAndAnioAndMes(
            empresaId, hoy.getYear(), hoy.getMonthValue()).orElse(null);

        int limite   = empresa != null ? resolverLimite(empresa) : 0;
        String plan  = nombrePlanAi(empresa);
        int llamadas = (uso != null) ? uso.getLlamadas() : 0;
        long teInput  = (uso != null) ? uso.getTokensEntrada() : 0L;
        long tsOutput = (uso != null) ? uso.getTokensSalida() : 0L;

        Map<String, Object> m = new LinkedHashMap<>();
        m.put("plan",          plan);
        m.put("llamadas",      llamadas);
        m.put("limite",        limite);
        m.put("tokensEntrada", teInput);
        m.put("tokensSalida",  tsOutput);
        m.put("habilitado",    limite != 0);
        m.put("porcentaje",    limite > 0 ? Math.min(100, llamadas * 100 / limite) : 0);
        return m;
    }

    // ── Resolución del límite ─────────────────────────────────────────────────

    /**
     * Resuelve el límite de créditos de IA para la empresa.
     * Prioridad:
     *   1. planSaas == "ADMIN"           → -1 (ilimitado, bypass total)
     *   2. empresa.getPlan().maxCreditosAi  → valor del Plan entity
     *   3. Fallback legacy por planSaas     → para empresas sin plan asignado
     */
    private int resolverLimite(Empresa empresa) {
        // ADMIN siempre es ilimitado independientemente del plan
        if ("ADMIN".equals(empresa.getPlanSaas())) return -1;

        Plan plan = empresa.getPlan();
        if (plan != null) {
            int limite = plan.getMaxCreditosAi();
            // EMPRENDEDOR es plan gratuito — su acceso al Copilot es temporal y vive
            // detrás del flag 'copilot_emprendedor' (activo por defecto, V47) para poder
            // cortarlo sin deploy cuando se decida reservar la IA solo para planes pagos.
            if (limite != 0 && "EMPRENDEDOR".equals(plan.getNombre())
                    && !featureFlagService.isEnabled("copilot_emprendedor", empresa.getId())) {
                return 0;
            }
            return limite;
        }

        // Fallback para empresas que aún no tienen plan FK asignado
        return switch (empresa.getPlanSaas().toUpperCase(Locale.ROOT)) {
            case "ENTERPRISE" -> 500;
            case "PRO"        -> 50;
            default           -> 0;
        };
    }

    private static String nombrePlanAi(Empresa empresa) {
        if (empresa == null) return "Sin plan";
        if (empresa.getPlan() != null) return empresa.getPlan().getNombre();
        return empresa.getPlanSaas();
    }
}

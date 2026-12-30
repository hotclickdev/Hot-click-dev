package com.hotclick.scheduler;

import com.hotclick.model.PayoutRequest;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.service.EncargoService;
import com.hotclick.service.InventoryForecastService;
import com.hotclick.service.SuscripcionService;
import com.hotclick.service.fiscal.facturanegocio.FacturaNegocioCalculo;
import com.hotclick.service.fiscal.facturanegocio.FacturaNegocioGeneracionService;
import com.hotclick.service.payment.ReservaTiendaVencidaService;
import com.hotclick.service.suscripcion.RenovacionesSuscripcionService;
import com.hotclick.service.suscripcion.TrialEmprendedorService;
import com.hotclick.service.wallet.WalletLiquidacionService;
import com.hotclick.utils.Constants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Solo simulación local: corre en orden, una vez, los jobs diarios para un día simulado.
 *
 * <p>Llama a los servicios de cada job y no a los métodos {@code @SchedulerLock}: ShedLock intercepta la llamada
 * y, con {@code lockAtLeastFor}, un segundo día simulado dentro de esos minutos se saltaría sin avisar.
 *
 * <p>Dos fechas: {@code fecha} es el calendario simulado y decide si hoy es día de corte de tarjeta
 * y de la factura del negocio (1 y 16). {@code hoyDatos} es el día en que viven los datos; el guion que envejece la base 1 día por ciclo
 * los mantiene en el día real, así que por defecto es hoy. Sin ese guion, quien llama pasa {@code hoyDatos = fecha}.
 *
 * <p>De la retención de datos (02:30) solo entra el vencimiento de encargos aprobados sin pagar, que es lógica de
 * negocio. Fuera de este recorrido: el resto de la retención y los carritos abandonados (solo tienen el método con
 * ShedLock; siguen con su cron normal), y la aprobación automática de pagos a negocios (hoy no hace nada).
 */
@Service
@Profile("sim & (dev | test) & !prod & !production & !staging")
public class SimAvanzarDiaService {

    private static final Logger log = LoggerFactory.getLogger(SimAvanzarDiaService.class);

    private final FacturaNegocioGeneracionService facturaNegocio;
    private final RenovacionesSuscripcionService renovaciones;
    private final SuscripcionService suscripciones;
    private final TrialEmprendedorService trialEmprendedor;
    private final ReservaTiendaVencidaService reservasTienda;
    private final WalletLiquidacionService liquidacion;
    private final LiquidacionWalletScheduler liquidacionScheduler;
    private final EmpresaRepository empresas;
    private final InventoryForecastService pronostico;
    private final EncargoService encargos;

    @SuppressWarnings("java:S107") // un colaborador por job diario; agruparlos solo escondería el orden
    public SimAvanzarDiaService(FacturaNegocioGeneracionService facturaNegocio,
                                RenovacionesSuscripcionService renovaciones,
                                SuscripcionService suscripciones,
                                TrialEmprendedorService trialEmprendedor,
                                ReservaTiendaVencidaService reservasTienda,
                                WalletLiquidacionService liquidacion,
                                LiquidacionWalletScheduler liquidacionScheduler,
                                EmpresaRepository empresas,
                                InventoryForecastService pronostico,
                                EncargoService encargos) {
        this.facturaNegocio = facturaNegocio;
        this.renovaciones = renovaciones;
        this.suscripciones = suscripciones;
        this.trialEmprendedor = trialEmprendedor;
        this.reservasTienda = reservasTienda;
        this.liquidacion = liquidacion;
        this.liquidacionScheduler = liquidacionScheduler;
        this.empresas = empresas;
        this.pronostico = pronostico;
        this.encargos = encargos;
    }

    /** Devuelve, en orden, el resultado de cada paso. Un paso que falla no detiene los siguientes. */
    public Map<String, Object> avanzarDia(LocalDate fecha, LocalDate hoyDatos) {
        Map<String, Object> pasos = new LinkedHashMap<>();
        paso(pasos, "facturaNegocio", () -> facturaDelNegocio(fecha, hoyDatos));
        // La retención de las 02:30 marca VENCIDO el encargo aprobado sin pagar; sin este paso nunca vence en la simulación.
        paso(pasos, "encargosVencidos", encargos::marcarVencidos);
        paso(pasos, "renovaciones",() -> renovaciones.generarRenovaciones(hoyDatos));
        paso(pasos, "trialsVencidos", suscripciones::expirarTrialsVencidos);
        paso(pasos, "pastDueVencidos", suscripciones::expirarPastDueVencidos);
        paso(pasos, "cancelacionesVencidas", suscripciones::cerrarCancelacionesVencidas);
        paso(pasos, "trialEmprendedor", () -> cerrarTrialsEmprendedor(hoyDatos));
        paso(pasos, "reservasTiendaVencidas", () -> reservasTienda.ejecutar(LocalDateTime.now(Constants.ZONA_CR)));
        paso(pasos, "liquidacion", () -> liquidar(fecha, hoyDatos));
        paso(pasos, "abcPronostico", this::analisisAbc);

        Map<String, Object> r = new LinkedHashMap<>();
        r.put("fecha", fecha.toString());
        r.put("hoyDatos", hoyDatos.toString());
        r.put("pasos", pasos);
        return r;
    }

    private static void paso(Map<String, Object> pasos, String nombre, Supplier<Object> accion) {
        try {
            pasos.put(nombre, accion.get());
        } catch (RuntimeException e) {
            log.warn("[sim-avanzar-dia] paso {} falló: {}", nombre, e.getClass().getSimpleName());
            pasos.put(nombre, Map.of("error", e.getClass().getSimpleName()));
        }
    }

    /**
     * La quincena se factura solo el día de corte simulado (1 y 16), como el job real, donde la quincena cerrada
     * no cambia en 15 días y repetirlo no crea nada. Con la base envejecida, {@code quincenaCerrada(hoyDatos)}
     * es la misma quincena de datos todos los días, pero los pedidos se corren un día por ciclo y entran a ella:
     * cada día salía una factura nueva y la misma venta quedaba en varias. El período es la quincena cerrada del
     * calendario simulado, llevada al día de los datos.
     */
    private Map<String, Object> facturaDelNegocio(LocalDate fecha, LocalDate hoyDatos) {
        Map<String, Object> r = new LinkedHashMap<>();
        if (fecha.equals(FacturaNegocioCalculo.quincenaDe(fecha).desde())) {
            FacturaNegocioCalculo.Periodo simulada = FacturaNegocioCalculo.quincenaCerrada(fecha);
            long desfase = ChronoUnit.DAYS.between(hoyDatos, fecha);
            r.putAll(facturaNegocio.generar(new FacturaNegocioCalculo.Periodo(
                simulada.desde().minusDays(desfase), simulada.hasta().minusDays(desfase))));
        } else {
            r.put("omitida", "no es día de corte (1 o 16)");
        }
        r.put("vencidas", facturaNegocio.vencer(hoyDatos));
        return r;
    }

    private int cerrarTrialsEmprendedor(LocalDate hoy) {
        int n = 0;
        for (Long id : trialEmprendedor.idsTrialVencidos(hoy)) {
            if (trialEmprendedor.cerrarTrial(id, hoy)) n++;
        }
        return n;
    }

    /** Igual que {@link LiquidacionWalletScheduler#ejecutarPara}, pero el día de corte sale del calendario simulado. */
    private Map<String, Integer> liquidar(LocalDate fecha, LocalDate hoyDatos) {
        LocalDateTime corte = hoyDatos.atStartOfDay();
        Map<String, Integer> r = new LinkedHashMap<>();
        r.put(PayoutRequest.LIQ_CONTRA_ENTREGA, 0);
        r.put(PayoutRequest.LIQ_TARJETA, 0);
        r.put("omitidas", 0);
        for (Long empresaId : liquidacion.empresasConVentasSinLiquidar(corte)) {
            liquidarUna(r, empresaId, PayoutRequest.LIQ_CONTRA_ENTREGA, corte);
            if (liquidacionScheduler.esDiaDeCorteTarjeta(empresaId, fecha.getDayOfMonth())) {
                liquidarUna(r, empresaId, PayoutRequest.LIQ_TARJETA, corte);
            }
        }
        return r;
    }

    /** Como el scheduler: si una liquidación falla (otro payout abierto, etc.) se cuenta y se sigue. */
    private void liquidarUna(Map<String, Integer> r, Long empresaId, String tipo, LocalDateTime corte) {
        try {
            if (liquidacion.liquidar(empresaId, tipo, corte).isPresent()) r.merge(tipo, 1, Integer::sum);
        } catch (RuntimeException e) {
            r.merge("omitidas", 1, Integer::sum);
            log.warn("[sim-avanzar-dia] liquidación empresa={} {} omitida: {}", empresaId, tipo, e.getClass().getSimpleName());
        }
    }

    private Map<String, Integer> analisisAbc() {
        int ok = 0;
        int errores = 0;
        long cursor = 0L;
        List<Long> ids = empresas.findIdsByEstadoAfterCursor("ACTIVO", cursor, PageRequest.of(0, 50));
        while (!ids.isEmpty()) {
            for (Long id : ids) {
                try {
                    pronostico.actualizarAnalisisEmpresa(id);
                    ok++;
                } catch (RuntimeException e) {
                    errores++;
                    log.warn("[sim-avanzar-dia] ABC empresa={} falló: {}", id, e.getClass().getSimpleName());
                }
            }
            cursor = ids.get(ids.size() - 1);
            ids = empresas.findIdsByEstadoAfterCursor("ACTIVO", cursor, PageRequest.of(0, 50));
        }
        return Map.of("empresas", ok, "errores", errores);
    }
}

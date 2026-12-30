package com.hotclick.service.fondo;

import com.hotclick.model.Empresa;
import com.hotclick.model.FondoBlancoUso;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.FondoBlancoUsoRepository;
import com.hotclick.service.suscripcion.MembresiaPlan;
import com.hotclick.utils.Constants;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Cupo mensual del botón "Fondo blanco" por negocio.
 *
 * <p>Plan gratis (o sin plan, o con el pago sin confirmar): {@code hotclick.fondo-blanco.cupo-gratis} fotos al mes.
 * Planes pagos ({@code hotclick.fondo-blanco.planes-pago}): {@code hotclick.fondo-blanco.cupo-pago}.
 * La reserva es un UPDATE condicional (sin carreras); si el trabajo falla el cupo se devuelve.
 */
@Service
public class CupoFondoBlancoService {

    /** Uso y tope del mes; {@code limite} 0 = sin cupo. */
    public record Cupo(int usados, int limite) {
        public int restantes() {
            return Math.max(0, limite - usados);
        }
    }

    private final FondoBlancoUsoRepository repo;
    private final EmpresaRepository empresas;
    private final Clock clock;

    @Value("${hotclick.fondo-blanco.cupo-gratis:10}")
    int cupoGratis = 10;

    @Value("${hotclick.fondo-blanco.cupo-pago:100}")
    int cupoPago = 100;

    @Value("${hotclick.fondo-blanco.planes-pago:PYME,NEGOCIO_PLUS}")
    String planesPago = "PYME,NEGOCIO_PLUS";

    @org.springframework.beans.factory.annotation.Autowired
    public CupoFondoBlancoService(FondoBlancoUsoRepository repo, EmpresaRepository empresas) {
        this(repo, empresas, Clock.system(Constants.ZONA_CR));
    }

    CupoFondoBlancoService(FondoBlancoUsoRepository repo, EmpresaRepository empresas, Clock clock) {
        this.repo = repo;
        this.empresas = empresas;
        this.clock = clock;
    }

    /** Tope mensual del negocio según su plan. */
    public int limite(Long empresaId) {
        // Con JOIN FETCH del plan: sin transacción, findById dejaba plan como proxy LAZY y getPlan().getNombre()
        // lanzaba LazyInitializationException (mismo patrón que B-13) en GET /cupo y al encolar.
        Empresa e = empresas.findByIdWithPlan(empresaId).orElse(null);
        if (e == null) return 0;
        if (MembresiaPlan.sinConfirmar(e.getEstadoPlan())) return Math.max(0, cupoGratis);
        String nombre = e.getPlan() != null ? e.getPlan().getNombre() : e.getPlanSaas();
        return planesDePago().contains(normalizar(nombre)) ? Math.max(0, cupoPago) : Math.max(0, cupoGratis);
    }

    public Cupo consultar(Long empresaId) {
        LocalDate hoy = LocalDate.now(clock);
        int usados = repo.findByEmpresaIdAndAnioAndMes(empresaId, hoy.getYear(), hoy.getMonthValue())
            .map(FondoBlancoUso::getUsados).orElse(0);
        return new Cupo(usados, limite(empresaId));
    }

    /** Reserva una foto del cupo del mes. false si ya no queda. */
    public boolean reservar(Long empresaId) {
        int limite = limite(empresaId);
        if (limite <= 0) return false;
        LocalDate hoy = LocalDate.now(clock);
        asegurarFila(empresaId, hoy);
        return repo.reservar(empresaId, hoy.getYear(), hoy.getMonthValue(), limite) == 1;
    }

    /** Devuelve una foto reservada en el mes indicado (el trabajo falló). */
    public void devolver(Long empresaId, LocalDate mesReserva) {
        repo.devolver(empresaId, mesReserva.getYear(), mesReserva.getMonthValue());
    }

    public LocalDate hoy() {
        return LocalDate.now(clock);
    }

    private void asegurarFila(Long empresaId, LocalDate hoy) {
        if (repo.findByEmpresaIdAndAnioAndMes(empresaId, hoy.getYear(), hoy.getMonthValue()).isPresent()) return;
        try {
            repo.saveAndFlush(new FondoBlancoUso(empresaId, hoy.getYear(), hoy.getMonthValue()));
        } catch (DataIntegrityViolationException carrera) {
            // Otro pedido creó la fila al mismo tiempo: el UPDATE condicional sigue siendo correcto.
        }
    }

    private Set<String> planesDePago() {
        if (planesPago == null) return Set.of();
        return Arrays.stream(planesPago.split(","))
            .map(CupoFondoBlancoService::normalizar)
            .filter(s -> !s.isEmpty())
            .collect(Collectors.toUnmodifiableSet());
    }

    private static String normalizar(String s) {
        return s == null ? "" : s.trim().toUpperCase(Locale.ROOT);
    }
}

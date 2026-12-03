package com.hotclick.service.suscripcion;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Meses gratis de los planes de pago, por plan y por negocio (una vez por negocio, ver {@link TrialPlanesPagoService}).
 * Todo sale de configuración, nada va fijo en código:
 * <ul>
 *   <li>{@code hotclick.trial-planes-pago.dias} (TRIAL_PLANES_PAGO_DIAS, por defecto 30): días de UN mes; 0 lo
 *       desactiva todo.</li>
 *   <li>{@code hotclick.trial-planes-pago.planes} (TRIAL_PLANES_PAGO_PLANES, por defecto
 *       PYME,NEGOCIO_PLUS,EMPRENDEDOR): planes con beneficio.</li>
 *   <li>{@code hotclick.trial-planes-pago.meses} (TRIAL_PLANES_PAGO_MESES, por defecto vacío = 1 mes en cada plan):
 *       meses por plan, p. ej. {@code PYME=1,NEGOCIO_PLUS=1,EMPRENDEDOR=1}; 0 apaga ese plan.</li>
 * </ul>
 * EMPRENDEDOR aquí es el mes de quien NO obtuvo puesto en el cupo (del negocio 71 en adelante). Los primeros N (cupo)
 * reciben el trial de {@code hotclick.trial-emprendedor.dias} (60 = 2 meses), ver {@link TrialEmprendedorConfig}.
 * Días fuera de 0..365, meses fuera de 0..12 o un plan desconocido abortan el arranque.
 */
@Component
public class TrialPlanesPagoConfig {

    static final int MAX_DIAS = 365;
    static final int MAX_MESES = 12;
    private static final Set<String> PLANES_PERMITIDOS = Set.of("PYME", "NEGOCIO_PLUS", "EMPRENDEDOR");

    private final int dias;
    private final Set<String> planes;
    private final Map<String, Integer> meses;

    /** Un mes en cada plan listado (atajo de tests). */
    public TrialPlanesPagoConfig(int dias, String planes) {
        this(dias, planes, null);
    }

    @Autowired
    public TrialPlanesPagoConfig(@Value("${hotclick.trial-planes-pago.dias:30}") int dias,
                                 @Value("${hotclick.trial-planes-pago.planes:PYME,NEGOCIO_PLUS,EMPRENDEDOR}") String planes,
                                 @Value("${hotclick.trial-planes-pago.meses:}") String meses) {
        if (dias < 0 || dias > MAX_DIAS) {
            throw new IllegalStateException("hotclick.trial-planes-pago.dias debe estar entre 0 y " + MAX_DIAS);
        }
        Set<String> lista = new LinkedHashSet<>();
        if (planes != null) {
            Arrays.stream(planes.split(","))
                .map(p -> p.trim().toUpperCase(Locale.ROOT))
                .filter(p -> !p.isEmpty())
                .forEach(lista::add);
        }
        for (String p : lista) {
            if (!PLANES_PERMITIDOS.contains(p)) {
                throw new IllegalStateException("hotclick.trial-planes-pago.planes solo admite PYME, NEGOCIO_PLUS y EMPRENDEDOR: " + p);
            }
        }
        Map<String, Integer> porPlan = new LinkedHashMap<>();
        lista.forEach(p -> porPlan.put(p, 1));
        if (meses != null && !meses.isBlank()) {
            for (String par : meses.split(",")) {
                if (par.isBlank()) continue;
                String[] kv = par.split("=");
                String plan = kv[0].trim().toUpperCase(Locale.ROOT);
                if (kv.length != 2 || !PLANES_PERMITIDOS.contains(plan)) {
                    throw new IllegalStateException("hotclick.trial-planes-pago.meses debe ser PLAN=meses (PYME, NEGOCIO_PLUS, EMPRENDEDOR): " + par.trim());
                }
                int m;
                try {
                    m = Integer.parseInt(kv[1].trim());
                } catch (NumberFormatException e) {
                    throw new IllegalStateException("hotclick.trial-planes-pago.meses: valor no numérico para " + plan);
                }
                if (m < 0 || m > MAX_MESES) {
                    throw new IllegalStateException("hotclick.trial-planes-pago.meses debe estar entre 0 y " + MAX_MESES + " (" + plan + ")");
                }
                if (lista.contains(plan)) porPlan.put(plan, m);
            }
        }
        this.dias = dias;
        this.planes = Set.copyOf(lista);
        this.meses = Map.copyOf(porPlan);
    }

    /** Días de UN mes gratis (el {@code trialPeriodDays} base que se manda a ONVO); 0 = desactivado. */
    public int dias() {
        return dias;
    }

    public Set<String> planes() {
        return planes;
    }

    /** Meses gratis configurados para el plan (0 si no tiene beneficio). */
    public int mesesDe(String planNombre) {
        if (planNombre == null || dias <= 0) return 0;
        return meses.getOrDefault(planNombre.toUpperCase(Locale.ROOT), 0);
    }

    /** Días gratis del plan = meses configurados × días por mes; 0 si no hay beneficio. */
    public int diasDe(String planNombre) {
        return mesesDe(planNombre) * dias;
    }

    /** Oferta genérica del plan (no por negocio): sus días si el plan tiene beneficio; si no, 0. */
    public int diasOferta(String planNombre) {
        return diasDe(planNombre);
    }

    public static boolean esPlanDePagoConTrial(String planNombre) {
        return planNombre != null && PLANES_PERMITIDOS.contains(planNombre.toUpperCase(Locale.ROOT));
    }
}

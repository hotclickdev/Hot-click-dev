package com.hotclick.service.suscripcion;

import com.hotclick.service.CupoEmprendedorService;
import org.springframework.stereotype.Component;

import java.util.Locale;

/**
 * Oferta de meses gratis que la web muestra, calculada SIEMPRE en el servidor (la UI no decide cifras):
 * <ul>
 *   <li>PYME y NEGOCIO_PLUS: los días de {@link TrialPlanesPagoConfig} (1 mes).</li>
 *   <li>EMPRENDEDOR con cupo disponible: el trial de {@link TrialEmprendedorConfig} (2 meses, primeros N negocios).</li>
 *   <li>EMPRENDEDOR sin cupo: el mes normal de {@link TrialPlanesPagoConfig} (1 mes).</li>
 * </ul>
 * Es la oferta genérica; que un negocio concreto la reciba lo decide {@link TrialPlanesPagoService} / el cupo.
 */
@Component
public class OfertaMesesGratis {

    private final TrialPlanesPagoConfig planes;
    private final TrialEmprendedorConfig emprendedor;
    private final CupoEmprendedorService cupo;

    public OfertaMesesGratis(TrialPlanesPagoConfig planes, TrialEmprendedorConfig emprendedor,
                             CupoEmprendedorService cupo) {
        this.planes = planes;
        this.emprendedor = emprendedor;
        this.cupo = cupo;
    }

    /** Días gratis a ofrecer para el plan (0 = nada). Solo EMPRENDEDOR consulta el cupo (una lectura). */
    public int diasOferta(String planNombre) {
        if (planNombre == null) return 0;
        if ("EMPRENDEDOR".equals(planNombre.toUpperCase(Locale.ROOT))) {
            return diasEmprendedor(cupo != null && cupo.estadoPublico().hayCupoGratis());
        }
        return planes.diasOferta(planNombre);
    }

    /** EMPRENDEDOR: con cupo, los días del trial del cupo; sin cupo, el mes normal del plan. */
    public int diasEmprendedor(boolean hayCupo) {
        return hayCupo ? emprendedor.dias() : planes.diasOferta("EMPRENDEDOR");
    }

    /** Días del trial de los primeros N (cupo). */
    public int diasConCupo() {
        return emprendedor.dias();
    }

    /** Días del mes de Emprendedor para quien no obtuvo puesto. */
    public int diasSinCupo() {
        return planes.diasOferta("EMPRENDEDOR");
    }
}

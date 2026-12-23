package com.hotclick.exception;

import com.hotclick.model.Pedido;
import com.hotclick.model.PoliticaDevolucion;

/** La política de devoluciones no permite cancelar el pedido en su estado actual (409). No se tocó nada. */
public class DevolucionNoPermitidaException extends RuntimeException {

    private final PoliticaDevolucion.Motivo motivo;

    public DevolucionNoPermitidaException(PoliticaDevolucion.Motivo motivo) {
        super(PoliticaDevolucion.mensaje(motivo));
        this.motivo = motivo;
    }

    /** Código estable para la pantalla. */
    public String getCodigo() { return "DEVOLUCION_" + motivo.name(); }

    /** Lanza si la política no permite cancelar o devolver el pedido como está ahora. */
    public static void exigir(Pedido pedido) {
        PoliticaDevolucion.Evaluacion e = PoliticaDevolucion.evaluar(pedido);
        if (!e.permitida()) throw new DevolucionNoPermitidaException(e.motivo());
    }
}

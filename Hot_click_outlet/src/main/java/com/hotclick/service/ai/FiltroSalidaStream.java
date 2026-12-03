package com.hotclick.service.ai;

/**
 * Aplica {@link FiltroSalidaIa} a una respuesta que llega por partes (stream SSE).
 *
 * <p>Retiene el texto hasta un fin de frase seguro ({@code . ! ?} o salto de línea, seguido de
 * espacio) para que un teléfono, correo o enlace no quede partido entre dos envíos y se escape
 * del filtro. No corta si lo anterior al fin de frase es un dígito o un separador de número
 * ("8888. 8888" se evalúa entero). Al cerrar entrega el resto filtrado y, si la respuesta
 * completa mencionó un medio de pago, la nota que remite al checkout.
 *
 * <p>No es thread-safe: una instancia por respuesta.
 */
public final class FiltroSalidaStream {

    private final FiltroSalidaIa filtro;
    private final boolean ingles;
    private final FiltroSalidaIa.Contexto ctx;
    private final StringBuilder pendiente = new StringBuilder();
    private final StringBuilder completo = new StringBuilder();

    public FiltroSalidaStream(FiltroSalidaIa filtro, boolean ingles) {
        this(filtro, ingles, FiltroSalidaIa.Contexto.NINGUNO);
    }

    /** Con el WhatsApp de atención de la tienda y el enlace de pago (ver {@link FiltroSalidaIa.Contexto}). */
    public FiltroSalidaStream(FiltroSalidaIa filtro, boolean ingles, FiltroSalidaIa.Contexto ctx) {
        this.filtro = filtro;
        this.ingles = ingles;
        this.ctx = ctx == null ? FiltroSalidaIa.Contexto.NINGUNO : ctx;
    }

    /** Agrega un fragmento; devuelve el texto filtrado que ya se puede enviar (puede ser ""). */
    public String agregar(String fragmento) {
        if (fragmento == null || fragmento.isEmpty()) return "";
        pendiente.append(fragmento);
        completo.append(fragmento);
        int corte = ultimoCorteSeguro(pendiente);
        if (corte <= 0) return "";
        String listo = pendiente.substring(0, corte);
        String resto = pendiente.substring(corte);
        pendiente.setLength(0);
        pendiente.append(resto);
        return filtro.filtrarSinNota(listo, ctx.whatsappTienda());
    }

    /** Resto filtrado más la nota de pago si corresponde. "" si no hay nada. */
    public String cerrar() {
        String resto = pendiente.isEmpty() ? "" : filtro.filtrarSinNota(pendiente.toString(), ctx.whatsappTienda());
        pendiente.setLength(0);
        if (FiltroSalidaIa.requiereNotaPago(completo.toString(), ctx)) {
            return resto.stripTrailing() + "\n\n" + FiltroSalidaIa.notaPago(ingles, ctx.enlacePago());
        }
        return resto;
    }

    /** true si llegó algún texto del modelo. */
    public boolean huboTexto() {
        return !completo.isEmpty();
    }

    static int ultimoCorteSeguro(CharSequence s) {
        for (int i = s.length() - 2; i >= 0; i--) {
            char c = s.charAt(i);
            boolean finFrase = c == '\n' || ((c == '.' || c == '!' || c == '?') && Character.isWhitespace(s.charAt(i + 1)));
            if (finFrase && !anteriorEsParteDeNumero(s, i)) return i + 1;
        }
        return -1;
    }

    private static boolean anteriorEsParteDeNumero(CharSequence s, int i) {
        int j = i - 1;
        while (j >= 0 && Character.isSpaceChar(s.charAt(j))) j--;
        if (j < 0) return false;
        char p = s.charAt(j);
        return Character.isDigit(p) || "+-.()/".indexOf(p) >= 0;
    }
}

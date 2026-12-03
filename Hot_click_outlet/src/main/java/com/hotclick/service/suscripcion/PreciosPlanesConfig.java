package com.hotclick.service.suscripcion;

import com.hotclick.exception.PlanSinPrecioException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;
import java.util.Optional;

/**
 * Precio mensual en USD por plan, leído SOLO de configuración (sin valores por defecto en código).
 * Si la propiedad viene vacía, el plan no tiene precio y quien lo pida recibe {@link PlanSinPrecioException}.
 */
@Component
public class PreciosPlanesConfig {

    private final BigDecimal emprendedor;
    private final BigDecimal pyme;
    private final BigDecimal negocioPlus;
    private final String moneda;

    /** Moneda en la que se cobran los planes: sale de {@code hotclick.planes.moneda}; vacía = sin moneda (fail-closed). */
    @Autowired
    public PreciosPlanesConfig(
            @Value("${hotclick.planes.emprendedor.precio-mensual-usd:}") String emprendedor,
            @Value("${hotclick.planes.pyme.precio-mensual-usd:}") String pyme,
            @Value("${hotclick.planes.negocio-plus.precio-mensual-usd:}") String negocioPlus,
            @Value("${hotclick.planes.moneda:}") String moneda) {
        this.moneda = moneda == null || moneda.isBlank() ? null : moneda.trim().toLowerCase(Locale.ROOT);
        this.emprendedor = enMonedaDeCobro(parse(emprendedor), this.moneda);
        this.pyme = enMonedaDeCobro(parse(pyme), this.moneda);
        this.negocioPlus = enMonedaDeCobro(parse(negocioPlus), this.moneda);
    }

    /**
     * Colones: la mensualidad se cobra y se muestra en colones ENTEROS. Si la configuración trae fracción (p. ej.
     * 12900.50) se redondea half-up ANTES de pasar a la unidad menor (×100) que ONVO recibe, así lo publicado, lo
     * comparado contra el price de ONVO y lo anotado en el ledger son el mismo monto. Un precio que redondea a 0 cuenta
     * como sin precio. USD y cualquier otra moneda no se tocan.
     */
    static BigDecimal enMonedaDeCobro(BigDecimal precio, String monedaMinuscula) {
        if (precio == null || !"crc".equals(monedaMinuscula)) return precio;
        BigDecimal entero = precio.setScale(0, RoundingMode.HALF_UP);
        return entero.signum() > 0 ? entero : null;
    }

    /** Sin moneda configurada (solo precios): para quien no valida cobros de billing. */
    public PreciosPlanesConfig(String emprendedor, String pyme, String negocioPlus) {
        this(emprendedor, pyme, negocioPlus, null);
    }

    /** Moneda de cobro de los planes (minúsculas); vacío si no está configurada. */
    public Optional<String> moneda() {
        return Optional.ofNullable(moneda);
    }

    static BigDecimal parse(String v) {
        if (v == null || v.isBlank()) return null;
        try {
            BigDecimal d = new BigDecimal(v.trim());
            return d.signum() > 0 ? d : null; // 0 o negativo = sin precio
        } catch (NumberFormatException e) {
            return null; // valor mal escrito = sin precio (409), nunca 0
        }
    }

    public Optional<BigDecimal> precioUsd(String nombrePlan) {
        if (nombrePlan == null) return Optional.empty();
        return Optional.ofNullable(switch (nombrePlan.toUpperCase(Locale.ROOT)) {
            case "EMPRENDEDOR" -> emprendedor;
            case "PYME" -> pyme;
            case "NEGOCIO_PLUS" -> negocioPlus;
            default -> null;
        });
    }

    /**
     * Mensualidad USD que se puede PUBLICAR (catálogo /api/planes, /api/billing/planes, monto pendiente de una tienda
     * suspendida): es el mismo valor que {@link PrecioPlanOnvo} compara contra el price de ONVO, así lo publicado es lo
     * que ONVO cobra. Fail-closed: vacío si el precio falta, es 0/negativo o está mal escrito, y también si
     * {@code hotclick.planes.moneda} no es CRC ni USD (vacía, nula u otra): sin moneda confirmada no se publica un monto.
     * El monto está en la moneda de {@link #monedaPublica()} (CRC, USD, etc.); el nombre «Usd» es legado.
     * Nunca sale de la tabla plan (precio_usd viejo de V89/V105).
     */
    public Optional<BigDecimal> precioPublicoUsd(String nombrePlan) {
        if (!monedaValida()) return Optional.empty();
        return precioUsd(nombrePlan).filter(v -> v.signum() > 0);
    }

    /** Moneda ISO en mayúsculas (p. ej. «CRC», «USD») que acompaña al monto publicado; vacío si no está configurada. */
    public Optional<String> monedaPublica() {
        return monedaValida() ? Optional.of(moneda.toUpperCase(Locale.ROOT)) : Optional.empty();
    }

    /** Solo CRC o USD (las que la web sabe mostrar); cualquier otro valor cuenta como moneda no configurada. */
    private boolean monedaValida() {
        return moneda != null && moneda.matches("crc|usd");
    }

    /** Precio configurado y mayor que 0, o 409 PLAN_SIN_PRECIO (0 o negativo cuenta como sin precio). */
    public BigDecimal requerir(String nombrePlan) {
        return precioUsd(nombrePlan).filter(v -> v.signum() > 0)
            .orElseThrow(() -> new PlanSinPrecioException(nombrePlan));
    }
}

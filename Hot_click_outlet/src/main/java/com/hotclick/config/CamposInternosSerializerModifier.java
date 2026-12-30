package com.hotclick.config;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.BeanDescription;
import com.fasterxml.jackson.databind.SerializationConfig;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.ser.BeanPropertyWriter;
import com.fasterxml.jackson.databind.ser.BeanSerializerModifier;
import com.hotclick.model.Bodega;
import com.hotclick.model.Cotizacion;
import com.hotclick.model.CotizacionItem;
import com.hotclick.model.EncargoPersonalizado;
import com.hotclick.model.Empresa;
import com.hotclick.model.Pedido;
import com.hotclick.model.PedidoItem;
import com.hotclick.model.Producto;
import com.hotclick.security.VisibilidadEmpleado;
import com.hotclick.security.VisibilidadEmpleado.Dato;
import com.hotclick.service.contacto.ContactoTextoFiltro;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

/**
 * Omite del JSON los campos internos de Producto y Bodega salvo para el dueño o ADMIN.
 * De Bodega el público solo recibe {@link #BODEGA_PUBLICOS} (más la dirección si hay retiro).
 * Varios endpoints públicos devuelven la entidad completa; filtrar aquí cubre a todos.
 */
public class CamposInternosSerializerModifier extends BeanSerializerModifier {

    static final Set<String> PRODUCTO_INTERNOS = Set.of(
        "precioCompra", "margenGanancia", "roiPorcentaje", "costoAlmacenaje", "linkAmazon",
        "proveedorPrincipal", "clasificacionAbc", "demandaDiariaAvg", "tiempoReordenDias",
        "stockMinimo", "stockMaximo", "fechaUltimaCompra", "fechaUltimaVenta", "numeroLocal", "sku");

    /**
     * Lo único que la API pública necesita de una bodega: agrupar el carrito por origen (id),
     * mostrar de dónde sale el paquete (nombre, provincia, cantón) y ofrecer retiro en tienda.
     * Lista blanca: cualquier campo nuevo de Bodega queda oculto al público hasta que se agregue acá.
     */
    static final Set<String> BODEGA_PUBLICOS = Set.of("id", "nombreBodega", "provincia", "canton", "permiteRetiroCliente", "aceptaEfectivo",
        "envioPropio", "envioPropioTarifaCrc");

    /** El checkout la muestra para retiro en tienda; sin retiro no hay motivo para publicarla. */
    static final Set<String> BODEGA_SOLO_CON_RETIRO = Set.of("direccionExacta");

    /**
     * Contacto directo del negocio cuando un endpoint devuelve la entidad Empresa (p. ej. cotización pública).
     * Solo lo ven el dueño o ADMIN, o cualquiera si el plan es PYME o NEGOCIO_PLUS (ContactoPublicoPolicy).
     */
    static final Set<String> EMPRESA_CONTACTO = Set.of("correoEmpresa", "telefonoEmpresa", "numeroWhatsapp", "instagram");

    /** Texto libre del vendedor que se publica: sin contacto directo si el plan no lo permite (ContactoTextoFiltro). */
    static final Set<String> PRODUCTO_TEXTO_LIBRE = Set.of(
        "nombreProducto", "tituloProducto", "descripcionCorta", "descripcionLarga", "especificaciones", "comoUsar",
        "metaTitle", "metaDescription", "metaKeywords", "metaTitleEn", "metaTitlePt", "metaTitleFr",
        "metaDescriptionEn", "metaDescriptionPt", "metaDescriptionFr", "talla", "colorVariante", "modelo",
        "marcaTexto", "instruccionesPersonalizacion", "tags");
    static final Set<String> ENCARGO_TEXTO_VENDEDOR = Set.of("mensajeVendedor", "motivoRechazo", "productoNombre");
    static final Set<String> COTIZACION_TEXTO_VENDEDOR = Set.of("observaciones", "terminos", "mensajeEnviado");
    static final Set<String> COTIZACION_ITEM_TEXTO = Set.of("nombre", "descripcion");

    /**
     * P7-01: costo, margen y nota interna del operador; el comprador ve su pedido sin ellos.
     * Con el margen y el subtotal se calcula el costo del vendedor, por eso también se oculta.
     */
    static final Set<String> PEDIDO_INTERNOS = Set.of("costoTotalProductos", "utilidadBruta", "margenGananciaPedido", "resolucionNota");
    static final Set<String> PEDIDO_ITEM_INTERNOS = Set.of("costoUnitarioMomento", "utilidadItem");

    /**
     * Marcas operativas del pedido: cuándo se descontó, reservó o repuso el stock, por qué canal entró, si fue una
     * cobranza de prueba, si ya se generó o se envió la factura y la tarifa de zona que se le aplicó al negocio.
     * Al comprador no le sirven (ninguna pantalla suya las lee) y describen cómo opera el negocio por dentro.
     * Lo que el comprador SÍ usa queda visible: {@code grupoPago} agrupa sus paquetes de un mismo checkout y
     * {@code notificaciones} alimenta el historial de su pedido.
     */
    static final Set<String> PEDIDO_OPERATIVOS = Set.of(
        "stockDescontadoEn", "stockReservadoEn", "stockRepuestoEn", "origen", "esPrueba",
        "facturaGenerada", "facturaEnviadaWhatsapp", "envioZona", "envioMontoZona");

    private static final Set<String> PEDIDO_OCULTOS_AL_COMPRADOR = unir(PEDIDO_INTERNOS, PEDIDO_OPERATIVOS);

    private final transient LongNullablePredicate puedeVerInternos;
    private final transient LongNullablePredicate permiteContactoPublico;
    private transient Supplier<VisibilidadEmpleado> empleado;

    /** Lo que el dueño puede ocultarle a su equipo, por dato. */
    static final Set<String> EMPLEADO_COSTOS = Set.of("precioCompra", "margenGanancia", "roiPorcentaje", "costoAlmacenaje",
        "costoTotalProductos", "utilidadBruta", "margenGananciaPedido", "costoUnitarioMomento", "utilidadItem");
    static final Set<String> EMPLEADO_EXISTENCIAS = Set.of("stock", "stockActual", "stockDisponible", "stockMinimo",
        "stockMaximo", "advertenciasStock");
    /** El catálogo público no los publica: se recortan también cuando el equipo consulta esas rutas. */
    static final Set<String> EMPLEADO_UMBRALES = Set.of("stockMinimo", "stockMaximo");
    static final Set<String> EMPLEADO_BODEGA = Set.of("bodega");

    /** Activa el recorte por configuración del dueño; sin llamarlo nada cambia. */
    public CamposInternosSerializerModifier conEmpleado(Supplier<VisibilidadEmpleado> proveedor) {
        this.empleado = proveedor;
        return this;
    }

    public CamposInternosSerializerModifier(LongNullablePredicate puedeVerInternos) {
        this(puedeVerInternos, empresaId -> false);
    }

    public CamposInternosSerializerModifier(LongNullablePredicate puedeVerInternos,
                                            LongNullablePredicate permiteContactoPublico) {
        this.puedeVerInternos = puedeVerInternos;
        this.permiteContactoPublico = permiteContactoPublico;
    }

    @Override
    public List<BeanPropertyWriter> changeProperties(SerializationConfig config, BeanDescription desc,
                                                     List<BeanPropertyWriter> props) {
        Class<?> tipo = desc.getBeanClass();
        if (Producto.class.isAssignableFrom(tipo)) {
            List<BeanPropertyWriter> base = envolver(props, PRODUCTO_INTERNOS,
                bean -> puedeVerInternos.test(((Producto) bean).getEmpresaId()));
            Predicate<Object> filtrar = bean -> filtraContacto(((Producto) bean).getEmpresaId());
            List<BeanPropertyWriter> resultado = new ArrayList<>(base.size());
            for (BeanPropertyWriter p : base) {
                if (PRODUCTO_TEXTO_LIBRE.contains(p.getName())) {
                    resultado.add(new CampoTextoFiltrado(p, filtrar, ContactoTextoFiltro::ocultar));
                } else if ("videoUrl".equals(p.getName())) {
                    resultado.add(new CampoTextoFiltrado(p, filtrar, ContactoTextoFiltro::videoSinRedes));
                } else {
                    resultado.add(p);
                }
            }
            List<BeanPropertyWriter> segunEquipo = ocultarAlEmpleado(resultado, Map.of(
                Dato.COSTOS, EMPLEADO_COSTOS, Dato.EXISTENCIAS, EMPLEADO_EXISTENCIAS, Dato.BODEGA, EMPLEADO_BODEGA),
                (bean, dato) -> empleado.get().oculta((Producto) bean, dato));
            return ocultarAlEmpleado(segunEquipo, Map.of(Dato.EXISTENCIAS, EMPLEADO_UMBRALES),
                (bean, dato) -> empleado.get().oculta(((Producto) bean).getEmpresaId(), dato));
        }
        if (EncargoPersonalizado.class.isAssignableFrom(tipo)) {
            return filtrarTexto(props, ENCARGO_TEXTO_VENDEDOR,
                bean -> filtraContacto(((EncargoPersonalizado) bean).getEmpresaId()));
        }
        if (Cotizacion.class.isAssignableFrom(tipo)) {
            return filtrarTexto(props, COTIZACION_TEXTO_VENDEDOR,
                bean -> filtraContacto(empresaDe((Cotizacion) bean)));
        }
        if (CotizacionItem.class.isAssignableFrom(tipo)) {
            return filtrarTexto(props, COTIZACION_ITEM_TEXTO,
                bean -> filtraContacto(empresaDe(((CotizacionItem) bean).getCotizacion())));
        }
        if (Bodega.class.isAssignableFrom(tipo)) {
            return filtrarBodega(props);
        }
        if (Pedido.class.isAssignableFrom(tipo)) {
            return ocultarAlEmpleado(envolver(props, PEDIDO_OCULTOS_AL_COMPRADOR,
                    bean -> puedeVerInternos.test(((Pedido) bean).getEmpresaId())),
                Map.of(Dato.COSTOS, EMPLEADO_COSTOS, Dato.EXISTENCIAS, EMPLEADO_EXISTENCIAS),
                (bean, dato) -> empleado.get().oculta(((Pedido) bean).getEmpresaId(), dato));
        }
        if (PedidoItem.class.isAssignableFrom(tipo)) {
            return ocultarAlEmpleado(envolver(props, PEDIDO_ITEM_INTERNOS, bean -> {
                    Pedido p = ((PedidoItem) bean).getPedido();
                    return p != null && puedeVerInternos.test(p.getEmpresaId());
                }),
                Map.of(Dato.COSTOS, EMPLEADO_COSTOS),
                (bean, dato) -> {
                    Pedido p = ((PedidoItem) bean).getPedido();
                    return p != null && empleado.get().oculta(p.getEmpresaId(), dato);
                });
        }
        if (Empresa.class.isAssignableFrom(tipo)) {
            return envolver(props, EMPRESA_CONTACTO, bean -> {
                Long id = ((Empresa) bean).getId();
                return puedeVerInternos.test(id) || permiteContactoPublico.test(id);
            });
        }
        return props;
    }

    /** Envuelve encima de los filtros existentes: el campo sale solo si ninguno lo corta. */
    private List<BeanPropertyWriter> ocultarAlEmpleado(List<BeanPropertyWriter> props, Map<Dato, Set<String>> porDato,
                                                       BiPredicate<Object, Dato> oculto) {
        if (empleado == null) return props;
        List<BeanPropertyWriter> resultado = new ArrayList<>(props);
        porDato.forEach((dato, nombres) -> resultado.replaceAll(p -> nombres.contains(p.getName())
            ? conCondicion(p, bean -> !oculto.test(bean, dato)) : p));
        return resultado;
    }

    /**
     * Suma una condición sin perder la que ya tenía el campo: envolver un {@link CampoCondicional} en otro
     * reemplazaría su filtro (el exterior no llama al interior) y el costo saldría al público.
     */
    private static CampoCondicional conCondicion(BeanPropertyWriter p, Predicate<Object> extra) {
        return new CampoCondicional(p, p instanceof CampoCondicional previo ? previo.visible.and(extra) : extra);
    }

    /** Teléfono, correo, encargado, coordenadas, horarios, capacidad y auditoría: solo dueño o ADMIN. */
    private List<BeanPropertyWriter> filtrarBodega(List<BeanPropertyWriter> props) {
        Predicate<Object> esDelDueno = bean -> puedeVerInternos.test(((Bodega) bean).getEmpresaId());
        Predicate<Object> conRetiro = bean -> Boolean.TRUE.equals(((Bodega) bean).getPermiteRetiroCliente())
            || esDelDueno.test(bean);
        List<BeanPropertyWriter> resultado = new ArrayList<>(props.size());
        for (BeanPropertyWriter p : props) {
            String nombre = p.getName();
            if (BODEGA_PUBLICOS.contains(nombre)) {
                resultado.add(p);
            } else {
                resultado.add(new CampoCondicional(p, BODEGA_SOLO_CON_RETIRO.contains(nombre) ? conRetiro : esDelDueno));
            }
        }
        return resultado;
    }

    /** Dueño o ADMIN ven su texto tal cual; el resto lo ve filtrado salvo plan PYME o NEGOCIO_PLUS. */
    private boolean filtraContacto(Long empresaId) {
        return !puedeVerInternos.test(empresaId) && !permiteContactoPublico.test(empresaId);
    }

    private static Long empresaDe(Cotizacion c) {
        return c != null && c.getEmpresa() != null ? c.getEmpresa().getId() : null;
    }

    private static List<BeanPropertyWriter> filtrarTexto(List<BeanPropertyWriter> props, Set<String> nombres,
                                                         Predicate<Object> filtrar) {
        List<BeanPropertyWriter> resultado = new ArrayList<>(props.size());
        for (BeanPropertyWriter p : props) {
            resultado.add(nombres.contains(p.getName())
                ? new CampoTextoFiltrado(p, filtrar, ContactoTextoFiltro::ocultar) : p);
        }
        return resultado;
    }

    private static Set<String> unir(Set<String> a, Set<String> b) {
        Set<String> union = new java.util.HashSet<>(a);
        union.addAll(b);
        return Set.copyOf(union);
    }

    /** Lista mutable: Jackson quita propiedades después (p. ej. por @JsonIgnoreProperties en la referencia). */
    private static List<BeanPropertyWriter> envolver(List<BeanPropertyWriter> props, Set<String> nombres,
                                                     Predicate<Object> visible) {
        List<BeanPropertyWriter> resultado = new ArrayList<>(props.size());
        for (BeanPropertyWriter p : props) {
            resultado.add(nombres.contains(p.getName()) ? new CampoCondicional(p, visible) : p);
        }
        return resultado;
    }

    /** Admite empresaId null: un recurso sin empresa solo lo ve ADMIN. */
    @FunctionalInterface
    public interface LongNullablePredicate {
        boolean test(Long empresaId);
    }

    static final class CampoCondicional extends BeanPropertyWriter {

        private final transient Predicate<Object> visible;

        CampoCondicional(BeanPropertyWriter base, Predicate<Object> visible) {
            super(base);
            this.visible = visible;
        }

        @Override
        public void serializeAsField(Object bean, JsonGenerator gen, SerializerProvider prov) throws Exception {
            if (visible.test(bean)) {
                super.serializeAsField(bean, gen, prov);
            }
        }

        @Override
        public void serializeAsElement(Object bean, JsonGenerator gen, SerializerProvider prov) throws Exception {
            if (visible.test(bean)) {
                super.serializeAsElement(bean, gen, prov);
            } else {
                serializeAsPlaceholder(bean, gen, prov);
            }
        }
    }

    /**
     * Escribe el texto pasado por {@code transformar} cuando {@code filtrar} es verdadero.
     * Si la transformación devuelve null (p. ej. un video que no es de un video concreto), el campo no se escribe.
     */
    static final class CampoTextoFiltrado extends BeanPropertyWriter {

        private final transient Predicate<Object> filtrar;
        private final transient UnaryOperator<String> transformar;

        CampoTextoFiltrado(BeanPropertyWriter base, Predicate<Object> filtrar, UnaryOperator<String> transformar) {
            super(base);
            this.filtrar = filtrar;
            this.transformar = transformar;
        }

        @Override
        public void serializeAsField(Object bean, JsonGenerator gen, SerializerProvider prov) throws Exception {
            Object valor = get(bean);
            if (!(valor instanceof String texto) || !filtrar.test(bean)) {
                super.serializeAsField(bean, gen, prov);
                return;
            }
            String nuevo = transformar.apply(texto);
            if (nuevo == null) return;
            gen.writeStringField(getName(), nuevo);
        }
    }
}

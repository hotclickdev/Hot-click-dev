package com.hotclick.service.fiscal.obligacion;

import com.hotclick.model.Empresa;
import com.hotclick.model.EnlacePagoOnvo;
import com.hotclick.model.ObligacionFacturaPedido;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.EnlacePagoOnvoRepository;
import com.hotclick.repository.ObligacionFacturaPedidoRepository;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.service.fiscal.ConfiguracionFiscalService;
import com.hotclick.utils.Constants;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Vistas (mapas listos para JSON) de las obligaciones: lado negocio y lado administrador. Los datos del comprador para
 * emitir la factura (cédula, nombre, correo) solo se entregan al propietario del negocio dueño de la obligación.
 */
@Service
public class ObligacionFacturaVista {

    static final int MAX = 200;

    private final ObligacionFacturaPedidoRepository repo;
    private final ObligacionFacturaAcceso datos;
    private final PedidoRepository pedidos;
    private final EmpresaRepository empresas;
    private final EnlacePagoOnvoRepository enlaces;
    private final ConfiguracionFiscalService config;
    private final Clock clock;

    public ObligacionFacturaVista(ObligacionFacturaPedidoRepository repo, PedidoRepository pedidos, EmpresaRepository empresas,
                                  EnlacePagoOnvoRepository enlaces, ConfiguracionFiscalService config) {
        this.repo = repo;
        this.datos = new ObligacionFacturaAcceso(repo);
        this.pedidos = pedidos;
        this.empresas = empresas;
        this.enlaces = enlaces;
        this.config = config;
        this.clock = Clock.system(Constants.ZONA_CR);
    }

    /** Lo que ve el negocio: sus obligaciones, el aviso de suspensión y el enlace de pago si lo hay. */
    @Transactional(readOnly = true)
    public Map<String, Object> delNegocio(Long empresaId, boolean propietario) {
        return delNegocio(empresaId, propietario, propietario);
    }

    /**
     * {@code verDinero}: el recargo y el enlace de pago solo salen al propietario, al ADMIN y a la sesión de soporte
     * (N-029 / H-2); el resto del equipo ve el estado y los plazos de cada obligación.
     */
    @Transactional(readOnly = true)
    public Map<String, Object> delNegocio(Long empresaId, boolean propietario, boolean verDinero) {
        Map<String, Object> m = new LinkedHashMap<>();
        boolean activo = config.facturaRecargoActivo();
        m.put("activo", activo);
        Empresa e = empresas.findById(empresaId).orElse(null);
        m.put("suspendido", e != null && e.isSuspendidoFactura());
        List<Map<String, Object>> lista = new ArrayList<>();
        LocalDateTime ahora = LocalDateTime.now(clock);
        List<ObligacionFacturaPedido> propias = repo.findByEmpresaIdOrderBySolicitadaEnDesc(empresaId, PageRequest.of(0, 100));
        Map<Long, String> numeros = numeros(propias);
        Map<Long, EnlacePagoOnvo> enlacesPorId = enlaces.findAllById(propias.stream().map(ObligacionFacturaPedido::getEnlacePagoId).filter(java.util.Objects::nonNull).distinct().toList())
            .stream().collect(java.util.stream.Collectors.toMap(EnlacePagoOnvo::getId, en -> en));
        for (ObligacionFacturaPedido o : propias) {
            if (ObligacionFacturaPedido.ANULADA.equals(o.getEstado())) continue;
            Map<String, Object> f = new LinkedHashMap<>();
            f.put("id", o.getId());
            f.put("numeroPedido", numeros.get(o.getPedidoId()));
            f.put("estado", o.getEstado());
            f.put("modalidad", o.getModalidad());
            f.put("solicitadaEn", o.getSolicitadaEn());
            f.put("fechaLimite", o.getFechaLimite());
            f.put("diasRestantes", Math.max(0L, ObligacionFacturaCalculo.dias(ahora, o.getFechaLimite())));
            if (verDinero) f.put("recargoCrc", o.getRecargoCrc());
            f.put("puedeSubirXml", o.getXmlPath() == null && Set.of(ObligacionFacturaPedido.SOLICITADA, ObligacionFacturaPedido.VENCIDA,
                ObligacionFacturaPedido.SUSPENDIDA).contains(o.getEstado()));
            f.put("tieneXml", o.getXmlPath() != null);
            if (propietario && ObligacionFacturaPedido.MOD_NEGOCIO.equals(o.getModalidad()) && o.getXmlPath() == null
                && Set.of(ObligacionFacturaPedido.SOLICITADA, ObligacionFacturaPedido.VENCIDA, ObligacionFacturaPedido.SUSPENDIDA).contains(o.getEstado())) {
                Map<String, Object> r = new LinkedHashMap<>();
                r.put("cedula", o.getReceptorCedula());
                r.put("nombre", o.getReceptorNombre());
                r.put("correo", o.getReceptorCorreo());
                f.put("receptor", r);
            }
            if (verDinero && o.getEnlacePagoId() != null) {
                java.util.Optional.ofNullable(enlacesPorId.get(o.getEnlacePagoId())).filter(EnlacePagoOnvo::abierto)
                    .filter(en -> en.getUrl() != null && en.getUrl().startsWith("https://"))
                    .ifPresent(en -> { f.put("enlaceUrl", en.getUrl()); f.put("enlaceMontoCrc", en.getMontoCrc()); });
            }
            lista.add(f);
        }
        m.put("obligaciones", lista);
        return m;
    }

    /** Listado del administrador con filtro por estado, totales y tablero de lo que quedó atascado. */
    @Transactional(readOnly = true)
    public Map<String, Object> delAdmin(String estado) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("activo", config.facturaRecargoActivo());
        Map<String, Long> porEstado = new LinkedHashMap<>();
        for (String st : List.of(ObligacionFacturaPedido.SOLICITADA, ObligacionFacturaPedido.CUMPLIDA, ObligacionFacturaPedido.VENCIDA,
            ObligacionFacturaPedido.RECARGO_PAGADO, ObligacionFacturaPedido.ANULADA, ObligacionFacturaPedido.SUSPENDIDA,
            ObligacionFacturaPedido.PENDIENTE_EMISION_HOTCLICK)) porEstado.put(st, 0L);
        for (Object[] r : repo.contarPorEstado()) porEstado.put((String) r[0], ((Number) r[1]).longValue()); // una sola consulta agrupada
        m.put("conteos", porEstado);
        m.put("recargoPorCobrarCrc", repo.sumarRecargo(ObligacionFacturaPedido.POR_PAGAR));
        m.put("recargoCobradoCrc", repo.sumarRecargo(Set.of(ObligacionFacturaPedido.RECARGO_PAGADO)));
        List<ObligacionFacturaPedido> filas = (estado == null || estado.isBlank())
            ? datos.recientes(MAX)
            : repo.findByEstadoInOrderByActualizadoEnDesc(Set.of(estado), PageRequest.of(0, MAX));
        List<Map<String, Object>> lista = new ArrayList<>();
        List<Map<String, Object>> atascadas = new ArrayList<>();
        List<Map<String, Object>> suspendidos = new ArrayList<>();
        List<ObligacionFacturaPedido> vencidas = repo.findByEstadoInOrderByActualizadoEnDesc(Set.of(ObligacionFacturaPedido.VENCIDA), PageRequest.of(0, MAX));
        List<ObligacionFacturaPedido> susp = repo.findByEstadoInOrderByActualizadoEnDesc(Set.of(ObligacionFacturaPedido.SUSPENDIDA), PageRequest.of(0, MAX));
        List<ObligacionFacturaPedido> todas = new ArrayList<>(filas);
        todas.addAll(vencidas);
        todas.addAll(susp);
        Map<Long, String> numeros = numeros(todas);
        Map<Long, Empresa> negocios = empresas.findAllById(susp.stream().map(ObligacionFacturaPedido::getEmpresaId).distinct().toList())
            .stream().collect(java.util.stream.Collectors.toMap(Empresa::getId, en -> en));
        for (ObligacionFacturaPedido o : filas) lista.add(fila(o, numeros));
        for (ObligacionFacturaPedido o : vencidas) {
            if (o.getEnlacePagoId() == null) atascadas.add(fila(o, numeros));
        }
        LocalDateTime ahora = LocalDateTime.now(clock);
        for (ObligacionFacturaPedido o : susp) {
            Map<String, Object> f = fila(o, numeros);
            f.put("diasSuspendido", o.getSuspendidaEn() == null ? 0L : ObligacionFacturaCalculo.dias(o.getSuspendidaEn(), ahora));
            java.util.Optional.ofNullable(negocios.get(o.getEmpresaId())).ifPresent(e -> {
                f.put("negocio", e.getNombreComercial() != null ? e.getNombreComercial() : e.getNombreEmpresa());
                f.put("correo", e.getCorreoEmpresa());
                f.put("telefono", e.getTelefonoEmpresa());
            });
            suspendidos.add(f);
        }
        m.put("obligaciones", lista);
        m.put("atascadas", atascadas);
        m.put("suspendidos", suspendidos);
        m.put("aContactar", suspendidos.stream().filter(f -> f.get("aContactarEn") != null && !Boolean.TRUE.equals(f.get("contactado"))).count());
        return m;
    }

    /** Números de pedido de todas las filas en una sola consulta (sin buscar pedido por pedido). */
    private Map<Long, String> numeros(List<ObligacionFacturaPedido> filas) {
        Map<Long, String> m = new java.util.HashMap<>();
        pedidos.findAllById(filas.stream().map(ObligacionFacturaPedido::getPedidoId).distinct().toList())
            .forEach(pd -> m.put(pd.getId(), pd.getNumeroPedido()));
        return m;
    }

    private Map<String, Object> fila(ObligacionFacturaPedido o, Map<Long, String> numeros) {
        Map<String, Object> f = new LinkedHashMap<>();
        f.put("id", o.getId());
        f.put("empresaId", o.getEmpresaId());
        f.put("pedidoId", o.getPedidoId());
        f.put("numeroPedido", numeros.get(o.getPedidoId()));
        f.put("estado", o.getEstado());
        f.put("modalidad", o.getModalidad());
        f.put("solicitadaEn", o.getSolicitadaEn());
        f.put("fechaLimite", o.getFechaLimite());
        f.put("recargoCrc", o.getRecargoCrc());
        f.put("suspendidaEn", o.getSuspendidaEn());
        f.put("aContactarEn", o.getAContactarEn());
        f.put("contactado", o.isContactado());
        f.put("contactoNota", o.getContactoNota());
        f.put("enlaceIntentos", o.getEnlaceIntentos());
        f.put("enlaceUltimoError", o.getEnlaceUltimoError());
        return f;
    }
}

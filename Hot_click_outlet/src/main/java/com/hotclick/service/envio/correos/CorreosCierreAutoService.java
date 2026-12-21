package com.hotclick.service.envio.correos;

import com.hotclick.model.Pedido;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.service.AuditoriaAdminRegistroService;
import com.hotclick.service.PedidoService;
import com.hotclick.service.envio.ContraEntregaPolitica;
import com.hotclick.service.pedido.PedidoEstadoMaquina;
import com.hotclick.utils.Constants;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Cierra como ENTREGADO un pedido por Correos cuando el rastreo de la guía lo prueba. Cada cierre va en su propia
 * transacción: bloquea el pedido, vuelve a mirar que siga en ENVIADO con la misma guía de Correos y recién entonces
 * pasa por {@link PedidoService#cambiarEstado(Long, String, String)}, el mismo camino del admin (verificación de pago,
 * stock, correo al comprador y acreditación al negocio). Si el pedido ya cambió, no hace nada (idempotente).
 */
@Service
public class CorreosCierreAutoService {

    public static final String ACCION_AUDITORIA = "PEDIDO_CORREOS_CIERRE_AUTO";
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private final PedidoRepository pedidos;
    private final PedidoService pedidoService;
    private final AuditoriaAdminRegistroService auditoria;

    public CorreosCierreAutoService(PedidoRepository pedidos, PedidoService pedidoService,
                                    AuditoriaAdminRegistroService auditoria) {
        this.pedidos = pedidos;
        this.pedidoService = pedidoService;
        this.auditoria = auditoria;
    }

    /** Pedidos por Correos en ENVIADO con guía, despachados desde {@code desde} (o sin fecha de envío), por id. */
    @Transactional(readOnly = true)
    public List<CandidatoCierreCorreos> candidatos(LocalDateTime desde, int maximo) {
        return pedidos.candidatosCierreAutoCorreos(desde, PageRequest.of(0, maximo));
    }

    /** @return true si este llamado lo cerró; false si el pedido ya no está en condiciones (otro lo cerró o cambió). */
    @Transactional
    public boolean cerrar(CandidatoCierreCorreos candidato, CorreosSeguimiento seguimiento) {
        Pedido pedido = pedidos.findByIdForUpdate(candidato.pedidoId()).orElse(null);
        if (!sigueEnviadoPorCorreos(pedido, candidato.numeroGuia())) return false;
        String estadoPrevio = pedido.getEstadoPedido();
        pedidoService.cambiarEstado(pedido.getId(), Constants.PEDIDO_ENTREGADO, nota(seguimiento));
        auditoria.registrar(ACCION_AUDITORIA, "PEDIDO", pedido.getId(), pedido.getEmpresaId(),
            "Cierre automático por rastreo de Correos: " + estadoPrevio + " → ENTREGADO (entrega "
                + seguimiento.fechaEntrega().format(FECHA) + ")");
        return true;
    }

    static boolean sigueEnviadoPorCorreos(Pedido pedido, String numeroGuia) {
        return pedido != null
            && Constants.PEDIDO_ENVIADO.equals(PedidoEstadoMaquina.normalizarActual(pedido.getEstadoPedido()))
            && ContraEntregaPolitica.esEnvioNormal(pedido.getMetodoEnvio())
            && numeroGuia != null && numeroGuia.equals(pedido.getNumeroGuia())
            && (pedido.getUrlTracking() == null || pedido.getUrlTracking().contains("correos.go.cr"));
    }

    private static String nota(CorreosSeguimiento seguimiento) {
        return "Correos de Costa Rica registró la entrega el " + seguimiento.fechaEntrega().format(FECHA) + ".";
    }
}

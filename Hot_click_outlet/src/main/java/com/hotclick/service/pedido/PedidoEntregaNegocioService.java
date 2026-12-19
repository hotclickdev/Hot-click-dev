package com.hotclick.service.pedido;

import com.hotclick.exception.PedidoNoDespachableException;
import com.hotclick.exception.TenantAccessDeniedException;
import com.hotclick.model.Pedido;
import com.hotclick.security.CompanyScope;
import com.hotclick.security.PropietarioGuard;
import com.hotclick.service.AuditoriaAdminRegistroService;
import com.hotclick.service.PedidoService;
import com.hotclick.utils.Constants;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.Set;

/**
 * R-002 (opción B, aprobada por el dueño): el negocio marca «Entregado» desde su panel SOLO cuando la entrega no
 * depende de una guía: retiro en tienda ({@code RETIRO} o {@code RETIRO_EN_TIENDA}) o entrega propia
 * ({@code ENVIO_PROPIO_NEGOCIO}). En Correos, encomienda o a domicilio por la plataforma la guía es la prueba y el
 * negocio no cierra la entrega.
 *
 * <p>No tiene lógica de dinero propia: delega en {@link PedidoService#cambiarEstado(Long, String, String)}, el mismo
 * camino que usan el comprador, el admin y el repartidor para llegar a ENTREGADO (ahí ocurren la verificación de pago,
 * el descuento de stock, el correo al comprador y la acreditación al negocio). Esto solo agrega la regla por método de
 * envío, el permiso por rol y la auditoría de quién lo marcó.
 *
 * <p>Permiso: PROPIETARIO, ADMIN de equipo y EDITOR del negocio (los roles que ya despachan pedidos) y el ADMIN de
 * plataforma. LECTOR (solo mira) y CAJERO (solo POS) reciben 403. El pedido debe ser de la empresa de la sesión.
 */
@Service
public class PedidoEntregaNegocioService {

    public static final String ACCION_AUDITORIA = "PEDIDO_NEGOCIO_MARCA_ENTREGADO";
    public static final String MSG_ROL = "Tu rol no puede marcar pedidos como entregados.";
    public static final String MSG_METODO_ENVIO =
        "Solo se puede marcar como entregado un pedido de retiro en tienda o con entrega propia del negocio. "
            + "Los envíos por Correos o encomienda se cierran con la guía.";
    public static final String MSG_ESTADO = "Este pedido está en estado %s y no se puede marcar como entregado.";

    /** Estados de los que el negocio puede pasar a ENTREGADO: pago ya confirmado y todavía sin cerrar ni cancelar. */
    static final Set<String> ESTADOS_ORIGEN = Set.of(
        Constants.PEDIDO_PAGADO, Constants.PEDIDO_CONFIRMADO, Constants.PEDIDO_PREPARANDO,
        Constants.PEDIDO_EN_PREPARACION, Constants.PEDIDO_LISTO_RETIRO, Constants.PEDIDO_ENVIADO);

    private static final Set<String> METODOS_PERMITIDOS = Set.of(
        Constants.ENVIO_RETIRO, "RETIRO", Constants.ENVIO_PROPIO_NEGOCIO);

    private final PedidoService pedidoService;
    private final CompanyScope companyScope;
    private final PropietarioGuard propietarioGuard;
    private final AuditoriaAdminRegistroService auditoria;

    public PedidoEntregaNegocioService(PedidoService pedidoService, CompanyScope companyScope,
                                       PropietarioGuard propietarioGuard, AuditoriaAdminRegistroService auditoria) {
        this.pedidoService = pedidoService;
        this.companyScope = companyScope;
        this.propietarioGuard = propietarioGuard;
        this.auditoria = auditoria;
    }

    /** Retiro en tienda o entrega propia (valor normalizado). Misma regla que {@code puedeMarcarEntregado} del front. */
    public static boolean metodoPermiteMarcar(String metodoEnvio) {
        return metodoEnvio != null && METODOS_PERMITIDOS.contains(metodoEnvio.trim().toUpperCase(Locale.ROOT));
    }

    /**
     * @throws com.hotclick.exception.RecursoNoEncontradoException (404) si el pedido no existe
     * @throws TenantAccessDeniedException (403) si es de otra empresa o el rol no puede
     * @throws PedidoNoDespachableException (409) si el método de envío o el estado no lo permiten
     */
    @Transactional
    public Pedido marcarEntregado(Long id) {
        Pedido pedido = pedidoService.buscarPorId(id);
        Long empresaId = pedido.getEmpresaId();
        companyScope.assertCanAccessNullable(empresaId);
        if (empresaId != null && (propietarioGuard.esLector(empresaId) || propietarioGuard.esCajero(empresaId))) {
            throw new TenantAccessDeniedException(MSG_ROL);
        }
        String estado = PedidoEstadoMaquina.normalizarActual(pedido.getEstadoPedido());
        if (!metodoPermiteMarcar(pedido.getMetodoEnvio())) {
            throw new PedidoNoDespachableException(MSG_METODO_ENVIO);
        }
        if (Constants.PEDIDO_ENTREGADO.equals(estado) || Constants.PEDIDO_COMPLETADO.equals(estado)) {
            return pedido; // idempotente: ya está cerrado, no se vuelve a tocar ni a auditar
        }
        if (!ESTADOS_ORIGEN.contains(estado)) {
            throw new PedidoNoDespachableException(String.format(MSG_ESTADO, estado));
        }
        Pedido resultado = pedidoService.cambiarEstado(pedido.getId(), Constants.PEDIDO_ENTREGADO, null);
        auditoria.registrar(ACCION_AUDITORIA, "PEDIDO", pedido.getId(), empresaId,
            "Marcado entregado por el negocio (" + pedido.getMetodoEnvio() + "): estado " + estado + " → "
                + resultado.getEstadoPedido());
        return resultado;
    }
}

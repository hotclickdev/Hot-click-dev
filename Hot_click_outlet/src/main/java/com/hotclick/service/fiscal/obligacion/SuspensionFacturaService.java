package com.hotclick.service.fiscal.obligacion;

import com.hotclick.model.Empresa;
import com.hotclick.repository.EmpresaRepository;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * Suspende y reactiva un negocio por un recargo de factura sin pagar. Reutiliza la tienda pausada (oculta la tienda
 * y el catálogo, 410 TIENDA_PAUSADA) y recuerda si ya estaba pausada para devolverla como estaba. El bloqueo del POS
 * y de las ventas lo hace {@code MembresiaSinPagarVentaInterceptor} leyendo {@code suspendido_factura}. Idempotente.
 */
@Service
public class SuspensionFacturaService {

    private final EmpresaRepository empresas;

    public SuspensionFacturaService(EmpresaRepository empresas) { this.empresas = empresas; }

    /** @return true si esta llamada suspendió al negocio (false si ya lo estaba o no existe). */
    @Transactional
    @CacheEvict(value = "tenantInfo", key = "#empresaId")
    public boolean suspender(Long empresaId, LocalDateTime ahora) {
        Empresa e = empresas.findById(empresaId).orElse(null);
        if (e == null || e.isSuspendidoFactura()) return false;
        e.setPausaPreviaSuspension(e.isTiendaPausada());
        e.setSuspendidoFactura(true);
        e.setSuspendidoFacturaEn(ahora);
        e.setTiendaPausada(true);
        empresas.save(e);
        return true;
    }

    /** @return true si esta llamada reactivó al negocio. */
    @Transactional
    @CacheEvict(value = "tenantInfo", key = "#empresaId")
    public boolean reactivar(Long empresaId) {
        Empresa e = empresas.findById(empresaId).orElse(null);
        if (e == null || !e.isSuspendidoFactura()) return false;
        e.setTiendaPausada(e.isPausaPreviaSuspension());
        e.setSuspendidoFactura(false);
        e.setSuspendidoFacturaEn(null);
        e.setPausaPreviaSuspension(false);
        empresas.save(e);
        return true;
    }
}

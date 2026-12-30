package com.hotclick.service.facturacion;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.hotclick.controller.FacturaController;
import com.hotclick.dto.ComprobanteEmitido;
import com.hotclick.model.ComprobanteFiscal;
import com.hotclick.model.Empresa;
import com.hotclick.model.Pedido;
import com.hotclick.security.CompanyScope;
import com.hotclick.security.PropietarioGuard;
import com.hotclick.service.FacturacionService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Regresión patrón LAZY (QA 2026-12-11): {@code POST /api/facturas/emitir/{pedidoId}} devolvía la entidad
 * {@code ComprobanteFiscal}. Con {@code open-in-view=false} Jackson tocaba {@code empresa} y {@code pedido}
 * (LAZY) con la sesión cerrada → 500 con el comprobante ya emitido; y, cargados, exponían la empresa con sus
 * datos de Hacienda. Ahora responde {@link ComprobanteEmitido}, el mismo DTO del listado.
 */
@DisplayName("[REGRESION LAZY] emitir responde ComprobanteEmitido, sin empresa ni pedido")
class FacturaEmitirRespuestaDtoTest {

    @Test
    @DisplayName("emitir → 202 con ComprobanteEmitido; el JSON no trae empresa ni pedido")
    void emitirRespondeDto() throws Exception {
        CompanyScope scope = mock(CompanyScope.class);
        when(scope.isAdminIT()).thenReturn(true);
        FacturacionService svc = mock(FacturacionService.class);

        Empresa empresa = new Empresa();
        empresa.setId(1L);
        empresa.setNombreEmpresa("EMPRESA-NO-DEBE-SALIR");
        Pedido pedido = new Pedido();
        pedido.setId(5L);
        ComprobanteFiscal cf = new ComprobanteFiscal();
        cf.setId(77L);
        cf.setEmpresa(empresa);
        cf.setPedido(pedido);
        cf.setTipo(ComprobanteFiscal.TIPO_TIQUETE);
        when(svc.emitir(eq(5L), any())).thenReturn(cf);

        FacturaController ctrl = new FacturaController(svc, mock(FacturaConsultaService.class),
            mock(PropietarioGuard.class), scope);
        ResponseEntity<?> r = ctrl.emitir(5L, null);

        assertThat(r.getStatusCode().value()).isEqualTo(202);
        assertThat(r.getBody()).isInstanceOf(ComprobanteEmitido.class);
        assertThat(((ComprobanteEmitido) r.getBody()).id()).isEqualTo(77L);

        String json = new ObjectMapper().registerModule(new JavaTimeModule()).writeValueAsString(r.getBody());
        assertThat(json)
            .doesNotContain("EMPRESA-NO-DEBE-SALIR")
            .doesNotContain("\"empresa\"")
            .doesNotContain("\"pedido\"");
    }
}

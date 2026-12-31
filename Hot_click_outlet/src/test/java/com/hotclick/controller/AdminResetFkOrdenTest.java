package com.hotclick.controller;

import com.hotclick.security.CompanyScope;
import com.hotclick.security.PropietarioGuard;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

/** P9-04 condición de Seguridad: encargos y reportes de producto se borran antes que pedidos y productos. */
@ExtendWith(MockitoExtension.class)
class AdminResetFkOrdenTest {

    @Mock JdbcTemplate jdbc;
    @Mock CompanyScope companyScope;
    @Mock PropietarioGuard propietarioGuard;
    @Mock org.springframework.security.crypto.password.PasswordEncoder passwordEncoder;
    @InjectMocks AdminResetController controller;

    @org.junit.jupiter.api.BeforeEach
    void encender() {
        org.springframework.test.util.ReflectionTestUtils.setField(controller, "borradoDeNegocioHabilitado", true);
    }

    @Test
    void apagado_respondeNoEncontradoYNoBorra() {
        org.springframework.test.util.ReflectionTestUtils.setField(controller, "borradoDeNegocioHabilitado", false);
        when(companyScope.getCurrentEmpresaId()).thenReturn(5L);

        assertThat(controller.resetearDatos(java.util.Map.of("password", "clave")).getStatusCode().value()).isEqualTo(404);
        verifyNoInteractions(jdbc, passwordEncoder);
    }

    @Test
    void borraEncargoYReporteProductoAntesDePedidoYProducto() {
        when(companyScope.getCurrentEmpresaId()).thenReturn(5L);
        com.hotclick.model.Usuario dueno = new com.hotclick.model.Usuario();
        dueno.setContrasenaHash("hash");
        when(companyScope.getCurrentUser()).thenReturn(dueno);
        when(passwordEncoder.matches("clave", "hash")).thenReturn(true);
        controller.resetearDatos(java.util.Map.of("password", "clave"));

        List<String> sql = new ArrayList<>();
        mockingDetails(jdbc).getInvocations().forEach(inv -> {
            if ("update".equals(inv.getMethod().getName())) sql.add(inv.getArgument(0));
        });

        int encargo = indice(sql, "DELETE FROM hot_click_encargo_tb");
        int reporte = indice(sql, "DELETE FROM hot_click_reporte_producto_tb");
        int pedido = indice(sql, "DELETE FROM hot_click_pedido_tb ");
        int producto = indice(sql, "DELETE FROM hot_click_producto_tb ");
        assertThat(encargo).isNotNegative().isLessThan(pedido).isLessThan(producto);
        assertThat(reporte).isNotNegative().isLessThan(producto);
    }

    @Test
    void sinPasswordOIncorrecta_noBorraNada() {
        when(companyScope.getCurrentEmpresaId()).thenReturn(5L);
        com.hotclick.model.Usuario dueno = new com.hotclick.model.Usuario();
        dueno.setContrasenaHash("hash");
        when(companyScope.getCurrentUser()).thenReturn(dueno);
        when(passwordEncoder.matches("mala", "hash")).thenReturn(false);

        assertThat(controller.resetearDatos(null).getStatusCode().value()).isEqualTo(400);
        assertThat(controller.resetearDatos(java.util.Map.of("password", "mala")).getStatusCode().value()).isEqualTo(400);
        verifyNoInteractions(jdbc);
    }

    private static int indice(List<String> sql, String prefijo) {
        for (int i = 0; i < sql.size(); i++) if (sql.get(i).startsWith(prefijo)) return i;
        return -1;
    }
}

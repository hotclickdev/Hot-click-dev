package com.hotclick.legal;

import com.hotclick.model.Usuario;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.service.SesionesUsuarioService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** La exportación ARCO no expone identificadores internos (el id no le aporta nada al titular). Datos ficticios. */
@DisplayName("CuentaTitularService.exportar no incluye el id interno")
class CuentaTitularExportarTest {

    @Test
    void exportaDatosDelTitularSinId() {
        PedidoRepository pedidoRepository = mock(PedidoRepository.class);
        when(pedidoRepository.findByUsuarioFinalIdWithItems(anyLong())).thenReturn(List.of());
        CuentaTitularService servicio = new CuentaTitularService(
            mock(UsuarioRepository.class), pedidoRepository, mock(SesionesUsuarioService.class));

        Usuario u = new Usuario();
        u.setId(42L);
        u.setNombre("Ana");
        u.setApellidoPaterno("Ficticia");
        u.setCorreo("titular.ficticio@ejemplo.test");
        u.setTelefono("22223333");
        u.setIdentificacion("EMP-abc123");

        Map<String, Object> datos = servicio.exportar(u);

        assertThat(datos).doesNotContainKey("id");
        assertThat(datos).containsKeys("nombre", "apellidoPaterno", "correo", "telefono", "pedidos");
        assertThat(datos.get("nombre")).isEqualTo("Ana");
        // identificación interna (EMP-) no es una cédula real: sale nula
        assertThat(datos.get("identificacion")).isNull();
    }
}

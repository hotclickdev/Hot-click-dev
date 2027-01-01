package com.hotclick.service.pos;

import com.hotclick.model.Empresa;
import com.hotclick.model.PosQrSesion;
import com.hotclick.model.Producto;
import com.hotclick.model.Usuario;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.PosQrSesionRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
@MockitoSettings(strictness = Strictness.LENIENT)
class PosQrSessionRegistroTest {

    @Mock private PosQrSesionRepository posQrRepo;
    @Mock private UsuarioRepository usuarioRepo;
    @Mock private EmpresaRepository empresaRepo;
    @Mock private ProductoRepository productoRepo;
    @Mock private PosQrStockReserva stockReserva;

    @InjectMocks private PosQrSessionService service;

    @Test
    void elRegistroDeCreacionNoLlevaElTokenCompleto(CapturedOutput salida) {
        Empresa empresa = mock(Empresa.class);
        when(empresa.getEstadoEmpresa()).thenReturn("ACTIVO");
        Producto producto = mock(Producto.class);
        when(producto.getEmpresaId()).thenReturn(1L);
        when(producto.getEstado()).thenReturn(Constants.ESTADO_ACTIVO);
        when(producto.getPrecioEfectivo()).thenReturn(1000);
        when(usuarioRepo.findById(1L)).thenReturn(Optional.of(new Usuario()));
        when(empresaRepo.findById(1L)).thenReturn(Optional.of(empresa));
        when(productoRepo.findEmpresaIdById(10L)).thenReturn(Optional.of(1L));
        when(productoRepo.findById(10L)).thenReturn(Optional.of(producto));
        when(posQrRepo.save(any(PosQrSesion.class))).thenAnswer(i -> i.getArgument(0));

        Map<String, Object> item = new HashMap<>(Map.of("productoId", 10L, "cantidad", 1));
        PosQrSesion sesion = service.crearSesion(1L, 1L, null, PosQrMetodos.SINPE, List.of(item), null, null, null);

        assertThat(salida).contains(PosQrVentaService.mascararToken(sesion.getToken()))
            .doesNotContain(sesion.getToken());
    }
}

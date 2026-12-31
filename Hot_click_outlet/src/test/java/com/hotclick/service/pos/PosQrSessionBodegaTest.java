package com.hotclick.service.pos;

import com.hotclick.exception.RecursoNoEncontradoException;
import com.hotclick.model.Bodega;
import com.hotclick.model.Empresa;
import com.hotclick.model.Usuario;
import com.hotclick.repository.BodegaRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.PosQrSesionRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("Sesión QR: la bodega se valida antes de generar el cobro")
class PosQrSessionBodegaTest {

    @Mock PosQrSesionRepository posQrRepo;
    @Mock UsuarioRepository usuarioRepo;
    @Mock EmpresaRepository empresaRepo;
    @Mock ProductoRepository productoRepo;
    @Mock BodegaRepository bodegaRepo;
    @Mock PosQrStockReserva stockReserva;
    @InjectMocks PosQrSessionService service;

    @BeforeEach
    void setUp() {
        Empresa empresa = new Empresa();
        empresa.setId(1L);
        empresa.setEstadoEmpresa("ACTIVO");
        when(productoRepo.findEmpresaIdById(10L)).thenReturn(Optional.of(1L));
        when(usuarioRepo.findById(5L)).thenReturn(Optional.of(new Usuario()));
        when(empresaRepo.findById(1L)).thenReturn(Optional.of(empresa));
    }

    private void crear(Long bodegaId) {
        Map<String, Object> item = new HashMap<>(Map.of("productoId", 10L, "cantidad", 1));
        service.crearSesion(5L, 1L, null, "TARJETA", null, new ArrayList<>(List.of(item)), null, null, bodegaId, false);
    }

    @Test
    void bodegaDeOtroNegocioNoGeneraQr() {
        Empresa otra = new Empresa();
        otra.setId(2L);
        Bodega ajena = new Bodega();
        ajena.setEmpresa(otra);
        when(bodegaRepo.findById(3L)).thenReturn(Optional.of(ajena));

        assertThatThrownBy(() -> crear(3L))
            .isInstanceOf(RecursoNoEncontradoException.class)
            .hasMessage(PosProductoDeEmpresa.MENSAJE_BODEGA_NO_ENCONTRADA);
        verifyNoInteractions(posQrRepo, stockReserva);
    }

    @Test
    void bodegaInexistenteNoGeneraQr() {
        when(bodegaRepo.findById(4L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> crear(4L))
            .isInstanceOf(RecursoNoEncontradoException.class)
            .hasMessage(PosProductoDeEmpresa.MENSAJE_BODEGA_NO_ENCONTRADA);
        verifyNoInteractions(posQrRepo, stockReserva);
    }

    @Test
    void negocioSinBodegaActivaNoGeneraQr() {
        when(bodegaRepo.findByEmpresaIdAndEstado(1L, Constants.ESTADO_ACTIVO)).thenReturn(List.of());

        assertThatThrownBy(() -> crear(null))
            .isInstanceOf(IllegalStateException.class)
            .hasMessage("No hay bodega configurada");
        verifyNoInteractions(posQrRepo, stockReserva);
    }
}

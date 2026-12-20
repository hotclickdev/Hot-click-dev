package com.hotclick.service.pos;

import com.hotclick.model.PosQrSesion;
import com.hotclick.repository.PosQrSesionRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("B1 PR 927: cancelar solo cambia una sesión PENDIENTE")
class PosQrCancelarEstadoTest {

    /** El mismo código de QR que arma {@link PosQrMetodosTest#sesion}. */
    private static final String QR_CAJA = PosQrMetodosTest.sesion("SINPE", "SINPE").getToken();

    @Mock PosQrSesionRepository posQrRepo;
    @InjectMocks PosQrSessionService service;

    private PosQrSesion sesionEn(String estado) {
        PosQrSesion s = PosQrMetodosTest.sesion("SINPE", "SINPE");
        s.setEstado(estado);
        when(posQrRepo.findByToken(QR_CAJA)).thenReturn(Optional.of(s));
        return s;
    }

    @Test
    @DisplayName("Sesión PAGADO (con venta) no pasa a CANCELADO")
    void pagadoNoSeCancela() {
        PosQrSesion s = sesionEn("PAGADO");
        assertThatThrownBy(() -> service.cancelar(QR_CAJA, 9L)).hasMessage(PosQrSessionService.MSG_NO_CANCELABLE);
        assertThat(s.getEstado()).isEqualTo("PAGADO");
        verify(posQrRepo, never()).save(any());
    }

    @Test
    @DisplayName("Sesión en reembolso pendiente tampoco")
    void reembolsoNoSeCancela() {
        PosQrSesion s = sesionEn(PosQrSesion.ESTADO_REEMBOLSO_PENDIENTE);
        assertThatThrownBy(() -> service.cancelar(QR_CAJA, 9L)).isInstanceOf(IllegalStateException.class);
        assertThat(s.getEstado()).isEqualTo(PosQrSesion.ESTADO_REEMBOLSO_PENDIENTE);
    }

    @Test
    @DisplayName("Ya cancelada o vencida: idempotente, sin guardar")
    void cerradaEsIdempotente() {
        sesionEn("CANCELADO");
        service.cancelar(QR_CAJA, 9L);
        sesionEn("EXPIRADO");
        service.cancelar(QR_CAJA, 9L);
        verify(posQrRepo, never()).save(any());
    }

    @Test
    @DisplayName("PENDIENTE sin pasarela: pasa a CANCELADO")
    void pendienteSeCancela() {
        PosQrSesion s = sesionEn("PENDIENTE");
        service.cancelar(QR_CAJA, 9L);
        assertThat(s.getEstado()).isEqualTo("CANCELADO");
        verify(posQrRepo).save(s);
    }
}

package com.hotclick.service;

import com.hotclick.model.TurnoCaja;
import com.hotclick.repository.TurnoCajaRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * actualizarTotales solo suma en turnos ABIERTO: un turno CERRADO no puede acumular
 * ventas después del cierre (ni por webhooks de pago tardíos ni por carreras de polling).
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("TurnoCajaService — actualizarTotales solo en turno ABIERTO")
class TurnoCajaServiceTest {

    private static final Long TURNO_ID = 7L;

    @Mock private TurnoCajaRepository turnoCajaRepository;

    @InjectMocks private TurnoCajaService service;

    private TurnoCaja turnoConEstado(String estado) {
        TurnoCaja turno = new TurnoCaja();
        turno.setId(TURNO_ID);
        turno.setEstado(estado);
        when(turnoCajaRepository.findByIdForUpdate(TURNO_ID)).thenReturn(Optional.of(turno));
        return turno;
    }

    @Test
    @DisplayName("turno ABIERTO: EFECTIVO suma a totalEfectivo, cuenta la transacción y guarda")
    void abierto_efectivoSuma() {
        TurnoCaja turno = turnoConEstado("ABIERTO");
        turno.setTotalEfectivo(1000);
        turno.setNumTransacciones(2);

        service.actualizarTotales(TURNO_ID, "EFECTIVO", 500);

        assertThat(turno.getTotalEfectivo()).isEqualTo(1500);
        assertThat(turno.getNumTransacciones()).isEqualTo(3);
        verify(turnoCajaRepository).save(turno);
    }

    @Test
    @DisplayName("turno ABIERTO: SINPE, TARJETA y TRANSFERENCIA suman en su columna")
    void abierto_otrosMetodosSuman() {
        TurnoCaja turno = turnoConEstado("ABIERTO");
        turno.setTotalSinpe(0);
        turno.setTotalTarjeta(0);
        turno.setTotalTransferencia(0);

        service.actualizarTotales(TURNO_ID, "SINPE", 100);
        service.actualizarTotales(TURNO_ID, "TARJETA", 200);
        service.actualizarTotales(TURNO_ID, "TRANSFERENCIA", 300);

        assertThat(turno.getTotalSinpe()).isEqualTo(100);
        assertThat(turno.getTotalTarjeta()).isEqualTo(200);
        assertThat(turno.getTotalTransferencia()).isEqualTo(300);
    }

    @Test
    @DisplayName("turno CERRADO: no altera totales ni numTransacciones y no guarda")
    void cerrado_noSumaNiGuarda() {
        TurnoCaja turno = turnoConEstado("CERRADO");
        turno.setTotalEfectivo(1000);
        turno.setTotalSinpe(2000);
        turno.setTotalTarjeta(3000);
        turno.setTotalTransferencia(4000);
        turno.setNumTransacciones(5);

        service.actualizarTotales(TURNO_ID, "EFECTIVO", 500);

        assertThat(turno.getTotalEfectivo()).isEqualTo(1000);
        assertThat(turno.getTotalSinpe()).isEqualTo(2000);
        assertThat(turno.getTotalTarjeta()).isEqualTo(3000);
        assertThat(turno.getTotalTransferencia()).isEqualTo(4000);
        assertThat(turno.getNumTransacciones()).isEqualTo(5);
        verify(turnoCajaRepository, never()).save(any());
    }
}

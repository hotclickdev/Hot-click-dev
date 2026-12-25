package com.hotclick.integration;

import com.hotclick.model.Empresa;
import com.hotclick.model.PosQrSesion;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.PosQrSesionRepository;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * H-2: si el barrido libera la reserva entre la lectura y el guardado de {@code cancelar}, el UPDATE de la
 * cancelación no puede reponer {@code stock_reservado=true} (el siguiente {@code soltarReserva} devolvería
 * las unidades por segunda vez). Sin transacción de test a propósito: cada paso confirma en la base.
 */
@DisplayName("[POS] cancelar no repone la marca de reserva que soltó el barrido")
class PosQrCancelarCarreraBarridoTest extends BaseIntegrationTest {

    @Autowired private PosQrSesionRepository sesionRepo;
    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private PlatformTransactionManager tm;

    @AfterEach
    void limpiar() { sesionRepo.deleteAll(); }

    @Test
    @DisplayName("barrido concurrente entre la lectura y el flush: stock_reservado queda en false")
    void barridoConcurrenteNoSeDeshace() {
        Empresa e = new Empresa();
        String slug = "qr-carrera-" + System.nanoTime();
        e.setNombreEmpresa("Carrera"); e.setSlug(slug); e.setCorreoEmpresa(slug + "@test.cr");
        e.setEstadoEmpresa("ACTIVO"); e.setFechaRegistro(LocalDateTime.now(Constants.ZONA_CR));
        e = empresaRepository.saveAndFlush(e);

        PosQrSesion s = new PosQrSesion();
        s.setToken("tok" + System.nanoTime());
        s.setEmpresa(e);
        s.setUsuario(usuarioRepository.saveAndFlush(crearUsuario("carrera-" + System.nanoTime() + "@test.cr", "Carrera",
            obtenerOCrearRol(Constants.ROL_ADMIN, 10))));
        s.setItemsJson("[{\"nombre\":\"X\",\"cantidad\":1}]");
        s.setTotal(5000);
        s.setMetodoPago("SINPE");
        s.setMetodosHabilitados("SINPE");
        s.setEstado("PENDIENTE");
        s.setStockReservado(true);
        s.setFechaExpiracion(LocalDateTime.now(Constants.ZONA_CR).plusMinutes(30));
        Long id = sesionRepo.saveAndFlush(s).getId();

        TransactionTemplate cancelar = new TransactionTemplate(tm);
        TransactionTemplate barrido = new TransactionTemplate(tm);
        barrido.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        cancelar.executeWithoutResult(st -> {
            PosQrSesion leida = sesionRepo.findById(id).orElseThrow();   // lee stock_reservado=true
            assertThat(leida.isStockReservado()).isTrue();
            Integer soltadas = barrido.execute(x -> sesionRepo.soltarReserva(id)); // el barrido gana
            assertThat(soltadas).isEqualTo(1);
            leida.setEstado(PosQrSesion.ESTADO_CANCELADO);
            sesionRepo.save(leida);                                       // el flush ocurre al confirmar
        });

        PosQrSesion final_ = sesionRepo.findById(id).orElseThrow();
        assertThat(final_.getEstado()).isEqualTo(PosQrSesion.ESTADO_CANCELADO);
        assertThat(final_.isStockReservado()).as("la marca soltada por el barrido no se repone").isFalse();
        Integer segunda = barrido.execute(x -> sesionRepo.soltarReserva(id));
        assertThat(segunda).as("no hay segunda liberación").isZero();
    }
}

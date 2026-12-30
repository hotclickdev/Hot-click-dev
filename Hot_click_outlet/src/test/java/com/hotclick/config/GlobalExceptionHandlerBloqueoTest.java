package com.hotclick.config;

import com.hotclick.dto.ResponseDTO;
import jakarta.persistence.LockTimeoutException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/** CONC: choque de bloqueo en la base → 409 reintentable (Retry-After), no 500; sin mensaje interno. */
@DisplayName("GlobalExceptionHandler — choque de bloqueo en la base")
class GlobalExceptionHandlerBloqueoTest {

    private static final String MENSAJE = "Otra operación está usando estos datos. Intenta de nuevo en unos segundos.";
    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    @DisplayName("bloqueo no obtenido (lock pesimista y CannotAcquireLock) → 409 con Retry-After y código estable")
    void bloqueoNoObtenido_409() {
        for (PessimisticLockingFailureException ex : new PessimisticLockingFailureException[] {
                new PessimisticLockingFailureException("lock detalle-interno-Z"),
                new CannotAcquireLockException("deadlock detalle-interno-Z")}) {
            ResponseEntity<ResponseDTO> r = handler.handleBloqueoBase(ex);
            assertThat(r.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
            assertThat(r.getHeaders().getFirst("Retry-After")).isEqualTo("2");
            assertThat(r.getBody().getMessage()).isEqualTo(MENSAJE);
            assertThat(r.getBody().getData()).isEqualTo(java.util.Map.of("codigo", "BLOQUEO_EN_CURSO"));
            assertThat(String.valueOf(r.getBody())).doesNotContain("detalle-interno-Z");
        }
    }

    @Test
    @DisplayName("tiempo agotado (LockTimeoutException de JPA) → 409 con Retry-After")
    void lockTimeout_409() {
        ResponseEntity<ResponseDTO> r = handler.handleBloqueoBaseJpa(
                new LockTimeoutException("lock_timeout detalle-interno-Z"));
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(r.getHeaders().getFirst("Retry-After")).isEqualTo("2");
        assertThat(r.getBody().getMessage()).isEqualTo(MENSAJE);
        assertThat(String.valueOf(r.getBody())).doesNotContain("detalle-interno-Z");
    }

    @Test
    @DisplayName("error común no relacionado (RuntimeException) sigue → 500 genérico")
    void errorComun_500() {
        ResponseEntity<ResponseDTO> r = handler.handleGeneral(new RuntimeException("detalle-interno-Z"));
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(r.getBody().getMessage()).isEqualTo("Error interno del servidor");
        assertThat(String.valueOf(r.getBody())).doesNotContain("detalle-interno-Z");
    }
}

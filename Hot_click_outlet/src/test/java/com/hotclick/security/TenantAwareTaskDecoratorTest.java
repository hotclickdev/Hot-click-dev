package com.hotclick.security;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/** Con la cola llena (CallerRunsPolicy) la tarea decorada corre en el mismo hilo que la encoló. */
@DisplayName("TenantAwareTaskDecorator — el hilo que ejecuta conserva su negocio")
class TenantAwareTaskDecoratorTest {

    private final TenantAwareTaskDecorator decorator = new TenantAwareTaskDecorator();

    @AfterEach
    void limpiar() {
        TenantContext.clear();
    }

    @Test
    void enElMismoHiloQueEncolaElNegocioSigueDespues() {
        TenantContext.set(42L);
        AtomicReference<Long> dentro = new AtomicReference<>();
        decorator.decorate(() -> dentro.set(TenantContext.get())).run();
        assertThat(dentro.get()).isEqualTo(42L);
        assertThat(TenantContext.get()).isEqualTo(42L);
    }

    @Test
    void restauraElValorPrevioTambienSiLaTareaFalla() {
        TenantContext.set(42L);
        Runnable tarea = decorator.decorate(() -> { throw new IllegalStateException("boom"); });
        TenantContext.set(7L);
        org.assertj.core.api.Assertions.assertThatThrownBy(tarea::run).isInstanceOf(IllegalStateException.class);
        assertThat(TenantContext.get()).isEqualTo(7L);
    }

    @Test
    void enUnHiloSinNegocioQuedaLimpio() {
        TenantContext.set(42L);
        Runnable tarea = decorator.decorate(() -> { });
        TenantContext.clear();
        tarea.run();
        assertThat(TenantContext.get()).isNull();
    }
}

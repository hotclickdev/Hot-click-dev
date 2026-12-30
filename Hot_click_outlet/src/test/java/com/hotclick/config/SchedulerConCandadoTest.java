package com.hotclick.config;

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AssignableTypeFilter;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.util.ClassUtils;

import java.lang.reflect.Method;
import java.util.Set;
import java.util.TreeSet;

import static org.assertj.core.api.Assertions.assertThat;

/** Todo {@code @Scheduled} lleva {@code @SchedulerLock}, salvo los que trabajan sobre la memoria de cada instancia. */
class SchedulerConCandadoTest {

    /** Cada instancia debe limpiar lo suyo: con candado, las demás nunca vaciarían su memoria. */
    private static final Set<String> SOLO_MEMORIA_LOCAL = Set.of(
        "AvisoModeracionAdmin.vaciarAgrupados",
        "WebAuthnService.purgarRetosVencidos");

    @Test
    void todoTrabajoProgramadoTieneCandadoOEsDeMemoriaLocal() {
        var scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AssignableTypeFilter(Object.class));
        Set<String> sinCandado = new TreeSet<>();
        int total = 0;
        for (var bd : scanner.findCandidateComponents("com.hotclick")) {
            Class<?> clase = ClassUtils.resolveClassName(bd.getBeanClassName(), getClass().getClassLoader());
            for (Method m : clase.getDeclaredMethods()) {
                // getAnnotationsByType también ve @Schedules y los @Scheduled repetidos.
                if (m.getAnnotationsByType(Scheduled.class).length == 0) continue;
                total++;
                if (!m.isAnnotationPresent(SchedulerLock.class)) {
                    sinCandado.add(clase.getSimpleName() + "." + m.getName());
                }
            }
        }
        assertThat(total).as("debe encontrar los @Scheduled del repo").isGreaterThan(30);
        assertThat(sinCandado)
            .as("sin @SchedulerLock: agregalo, o sumalo a la lista solo si no toca la base ni servicios externos")
            .containsExactlyInAnyOrderElementsOf(SOLO_MEMORIA_LOCAL);
    }
}

package com.hotclick.controller.security;

import com.hotclick.model.SecurityAuditLog;
import com.hotclick.repository.SecurityAuditLogRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Descarga CSV de eventos por páginas: tres lecturas para 2.500 eventos,
 * sin filas repetidas si llegan eventos durante la descarga, tope de 50.000
 * filas y normalización de page/size en getEvents.
 */
@DisplayName("Descarga de eventos por páginas")
class SecurityEventsPaginasTest {

    private final SecurityAuditLogRepository repo = mock(SecurityAuditLogRepository.class);
    private final SecurityEventsHandler handler = new SecurityEventsHandler();
    private final List<Pageable> lecturas = new ArrayList<>();

    private SecurityEventsPaginasTest preparar() {
        ReflectionTestUtils.setField(handler, "auditRepo", repo);
        return this;
    }

    private static SecurityAuditLog evento(long id, LocalDateTime ts) {
        SecurityAuditLog e = new SecurityAuditLog();
        e.setId(id);
        e.setTimestamp(ts);
        e.setEventType("LOGIN_SUCCESS");
        e.setSeverity("LOW");
        e.setIpAddress("10.0.0." + (id % 250));
        e.setEmail("u" + id + "@x.com");
        e.setEndpoint("/e/" + id);
        e.setUserAgent("UA-" + id);
        return e;
    }

    /** Simula la consulta por páginas: timestamp desc, id desc, filtra por fecha y paginación del Pageable. */
    private void simular(List<SecurityAuditLog> datos, Runnable alPrimeraPaginaSiguiente) {
        boolean[] inyectados = {false};
        when(repo.findByTimestampAfterOrderByTimestampDesc(any(), any(Pageable.class))).thenAnswer(inv -> {
            LocalDateTime from = inv.getArgument(0);
            Pageable pg = inv.getArgument(1);
            lecturas.add(pg);
            if (pg.getPageNumber() > 0 && !inyectados[0] && alPrimeraPaginaSiguiente != null) {
                inyectados[0] = true;
                alPrimeraPaginaSiguiente.run();
            }
            List<SecurityAuditLog> ordenada = datos.stream()
                .filter(e -> e.getTimestamp().isAfter(from))
                .sorted(Comparator.comparing(SecurityAuditLog::getTimestamp, Comparator.reverseOrder())
                    .thenComparing(SecurityAuditLog::getId, Comparator.reverseOrder()))
                .toList();
            int desde = (int) pg.getOffset();
            if (desde >= ordenada.size()) return new PageImpl<>(List.of(), pg, ordenada.size());
            int hasta = Math.min(desde + pg.getPageSize(), ordenada.size());
            return new PageImpl<>(ordenada.subList(desde, hasta), pg, ordenada.size());
        });
    }

    private static List<String> filasDeDatos(MockHttpServletResponse resp) throws java.io.UnsupportedEncodingException {
        List<String> lineas = resp.getContentAsString().lines().toList();
        assertThat(lineas.get(0)).isEqualTo("timestamp,tipo,severidad,ip,email,endpoint,userAgent");
        List<String> filas = new ArrayList<>(lineas.subList(1, lineas.size()));
        filas.removeIf(l -> l.startsWith("AVISO:"));
        return filas;
    }

    @Test
    void exporta2500EventosEnTresLecturasDe1000() throws Exception {
        preparar();
        LocalDateTime base = LocalDateTime.now();
        List<SecurityAuditLog> datos = IntStream.rangeClosed(1, 2500)
            .mapToObj(i -> evento(i, base.plusMinutes(i)))
            .collect(Collectors.toCollection(ArrayList::new));
        simular(datos, null);

        MockHttpServletResponse resp = new MockHttpServletResponse();
        handler.exportEventosCsv("24h", resp);

        assertThat(resp.getHeader("Content-Disposition")).startsWith("attachment; filename=\"security-log-");
        assertThat(resp.getContentType()).isEqualTo("text/csv; charset=UTF-8");

        List<String> filas = filasDeDatos(resp);
        assertThat(filas).hasSize(2500);
        assertThat(filas).doesNotHaveDuplicates();
        assertThat(filas.get(0)).contains("/e/2500");
        assertThat(filas.get(filas.size() - 1)).contains("/e/1");

        assertThat(lecturas).hasSize(3);
        assertThat(lecturas).extracting(Pageable::getPageNumber).containsExactly(0, 1, 2);
        assertThat(lecturas).allSatisfy(pg -> {
            assertThat(pg.getPageSize()).isEqualTo(1000);
            assertThat(pg.getSort().getOrderFor("timestamp")).isNotNull();
            assertThat(pg.getSort().getOrderFor("timestamp").getDirection()).isEqualTo(Sort.Direction.DESC);
            assertThat(pg.getSort().getOrderFor("id")).isNotNull();
            assertThat(pg.getSort().getOrderFor("id").getDirection()).isEqualTo(Sort.Direction.DESC);
        });
    }

    @Test
    void omiteFilasYaEscritasCuandoLleganEventosDuranteLaDescarga() throws Exception {
        preparar();
        LocalDateTime base = LocalDateTime.now();
        List<SecurityAuditLog> datos = IntStream.rangeClosed(1, 2500)
            .mapToObj(i -> evento(i, base.plusMinutes(i)))
            .collect(Collectors.toCollection(ArrayList::new));
        // Al pedir la segunda página entran 10 eventos nuevos (los más recientes van al frente).
        simular(datos, () -> IntStream.rangeClosed(2501, 2510)
            .forEach(i -> datos.add(evento(i, base.plusMinutes(i)))));

        MockHttpServletResponse resp = new MockHttpServletResponse();
        handler.exportEventosCsv("24h", resp);

        List<String> filas = filasDeDatos(resp);
        assertThat(filas).hasSize(2500);
        assertThat(filas).doesNotHaveDuplicates();
        assertThat(filas.stream().map(f -> f.split(",")[5]).collect(Collectors.toSet()))
            .isEqualTo(IntStream.rangeClosed(1, 2500).mapToObj(i -> "/e/" + i).collect(Collectors.toSet()));
    }

    @Test
    void truncaEnElTopeDe50000FilasYAvisaEnLaUltimaLinea() throws Exception {
        preparar();
        LocalDateTime base = LocalDateTime.now();
        List<SecurityAuditLog> datos = IntStream.rangeClosed(1, 50150)
            .mapToObj(i -> evento(i, base.plusMinutes(i)))
            .collect(Collectors.toCollection(ArrayList::new));
        simular(datos, null);

        MockHttpServletResponse resp = new MockHttpServletResponse();
        handler.exportEventosCsv("24h", resp);

        List<String> lineas = resp.getContentAsString().lines().toList();
        List<String> filas = filasDeDatos(resp);
        assertThat(filas).hasSize(50_000);
        assertThat(filas).doesNotHaveDuplicates();
        assertThat(lineas.get(lineas.size() - 1))
            .contains("AVISO")
            .contains("50000");
    }

    @Test
    void getEventsNormalizaPaginaNegativaYTamanoInvalido() {
        preparar();
        when(repo.findByTimestampAfterOrderByTimestampDesc(any(), any(Pageable.class)))
            .thenAnswer(inv -> {
                lecturas.add(inv.getArgument(1));
                return Page.empty();
            });

        ResponseEntity<Map<String, Object>> resp = handler.getEvents(-1, 10, null, null, "24h");
        assertThat(lecturas.get(0).getPageNumber()).isZero();
        assertThat(lecturas.get(0).getPageSize()).isEqualTo(10);
        assertThat(resp.getBody()).containsEntry("page", 0);

        lecturas.clear();
        handler.getEvents(0, 0, null, null, "24h");
        assertThat(lecturas.get(0).getPageSize()).isEqualTo(1);

        lecturas.clear();
        handler.getEvents(0, -5, null, null, "24h");
        assertThat(lecturas.get(0).getPageSize()).isEqualTo(1);

        lecturas.clear();
        handler.getEvents(0, 250, null, null, "24h");
        assertThat(lecturas.get(0).getPageSize()).isEqualTo(100);

        lecturas.clear();
        handler.getEvents(4, 20, null, null, "24h");
        assertThat(lecturas.get(0).getPageNumber()).isEqualTo(4);
        assertThat(lecturas.get(0).getPageSize()).isEqualTo(20);
    }
}

package com.hotclick.service.suscripcion;

import com.hotclick.model.Empresa;
import com.hotclick.repository.EmpresaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Base real (H2) con proxies de Spring: el job escribe cobro_desde con transacción real, una segunda corrida no
 * cambia nada, y con el interruptor apagado no se toca nada. Base exclusiva para no ensuciar la H2 compartida.
 */
@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@TestPropertySource(properties = "spring.datasource.url=" + SuscripcionEmprendedorIntegracionTest.URL)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Import({SuscripcionEmprendedorService.class, SuscripcionEmprendedorCobroTx.class,
    SuscripcionEmprendedorConfigLector.class, SuscripcionEmprendedorIntegracionTest.Cfg.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@DisplayName("Mensualidad Emprendedor: transacción real, cobro_desde una sola vez (H2)")
class SuscripcionEmprendedorIntegracionTest {

    static final String URL = "jdbc:h2:mem:susc_emprendedor_it;DB_CLOSE_DELAY=-1;MODE=PostgreSQL;NON_KEYWORDS=VALUE";

    @TestConfiguration
    static class Cfg {
        @Bean PreciosPlanesConfig preciosPlanesConfig() {
            return new PreciosPlanesConfig("5000", "12900", "28900", "crc");
        }
    }

    @Autowired SuscripcionEmprendedorService servicio;
    @Autowired SuscripcionEmprendedorCobroTx tx;
    @Autowired EmpresaRepository empresas;
    @Autowired JdbcTemplate jdbc;

    private Long empresaId;

    @BeforeEach
    void preparar() {
        empresas.deleteAll();
        jdbc.update("DELETE FROM hot_click_config_fiscal_tb");
        jdbc.update("INSERT INTO hot_click_config_fiscal_tb (id, regimen_hotclick, extra_no_inscrito_pct, dias_enviar_factura,"
            + " onvo_pago_minimo_crc, onvo_costo_pago_crc, salario_base_crc, tope_ia_mes_usd, limite_preguntas_dia,"
            + " hacienda_mensaje_receptor_habilitado, tolerancia_factura_negocio_crc, base_factura_negocio,"
            + " onvo_cobro_a_nombre_negocio, onvo_enlaces_pago, suscripcion_emprendedor_enabled,"
            + " suscripcion_emprendedor_monto_crc, suscripcion_emprendedor_dias_gracia, suscripcion_emprendedor_dias_gratis,"
            + " suscripcion_emprendedor_exigir_pago, suscripcion_emprendedor_aviso_previo_dias) VALUES (1, 'REGIMEN_GENERAL', 13.00, 5, 1000, 500, 462200, 20.00, 30, FALSE, 1,"
            + " 'NETO', FALSE, FALSE, TRUE, 5000, 30, 10, FALSE, 30)");
        Empresa e = new Empresa();
        e.setNombreEmpresa("Negocio IT");
        e.setSlug("negocio-it-" + System.nanoTime());
        e.setCorreoEmpresa("it" + System.nanoTime() + "@example.com");
        e.setPlanSaas("EMPRENDEDOR");
        e.setEstadoEmpresa("ACTIVO");
        e.setEstadoPlan("ACTIVO");
        e.setFechaAprobacion(LocalDateTime.now().minusDays(45));
        empresaId = empresas.saveAndFlush(e).getId();
    }

    @Test
    void elBeanDeTransaccionesEstaProxeado() {
        assertThat(AopUtils.isAopProxy(tx)).isTrue();
    }

    @Test
    void escribeCobroDesdeUnaVezYLaSegundaCorridaNoCambiaNada() {
        assertThat(servicio.procesar().iniciados()).isEqualTo(1);
        Empresa e1 = empresas.findById(empresaId).orElseThrow();
        LocalDate desde = e1.getSuscripcionEmprendedorCobroDesde();
        LocalDate hasta = e1.getSuscripcionEmprendedorGratisHasta();
        assertThat(desde).isNotNull();
        assertThat(hasta).isEqualTo(desde.plusDays(9)); // 10 días gratis
        assertThat(servicio.aviso(empresaId)).containsEntry("montoCrc", 5000);

        assertThat(servicio.procesar().iniciados()).isZero();
        Empresa e2 = empresas.findById(empresaId).orElseThrow();
        assertThat(e2.getSuscripcionEmprendedorCobroDesde()).isEqualTo(desde);
        assertThat(e2.getSuscripcionEmprendedorGratisHasta()).isEqualTo(hasta);
        assertThat(e2.getEstadoPlan()).isEqualTo("ACTIVO"); // exigir_pago apagado: nada cambia
    }

    @Test
    void interruptorApagadoNoEscribeNada() {
        jdbc.update("UPDATE hot_click_config_fiscal_tb SET suscripcion_emprendedor_enabled = FALSE WHERE id = 1");
        assertThat(servicio.procesar().iniciados()).isZero();
        assertThat(empresas.findById(empresaId).orElseThrow().getSuscripcionEmprendedorCobroDesde()).isNull();
        assertThat(servicio.aviso(empresaId)).isNull();
    }

    @Test
    void reRegistroConLaMismaCedulaPagaSinGratisConConsultasReales() {
        Empresa primera = empresas.findById(empresaId).orElseThrow();
        primera.setRucCedula("3-101-777888");
        empresas.saveAndFlush(primera);
        servicio.procesar(); // la primera queda programada (antigua: cobro_desde ya escrito)
        assertThat(empresas.findById(empresaId).orElseThrow().getSuscripcionEmprendedorGratisHasta()).isNotNull();

        Empresa segunda = new Empresa();
        segunda.setNombreEmpresa("Negocio IT 2");
        segunda.setSlug("negocio-it2-" + System.nanoTime());
        segunda.setCorreoEmpresa("it2" + System.nanoTime() + "@example.com");
        segunda.setPlanSaas("EMPRENDEDOR");
        segunda.setEstadoEmpresa("ACTIVO");
        segunda.setEstadoPlan("ACTIVO");
        segunda.setRucCedula("3101777888"); // misma cédula sin guiones
        segunda.setFechaAprobacion(LocalDateTime.now().minusDays(2));
        Long id2 = empresas.saveAndFlush(segunda).getId();
        assertThat(servicio.procesar().iniciados()).isEqualTo(1);
        Empresa e2 = empresas.findById(id2).orElseThrow();
        assertThat(e2.getSuscripcionEmprendedorCobroDesde()).isNotNull();
        assertThat(e2.getSuscripcionEmprendedorGratisHasta()).isNull(); // sin días gratis
    }
}

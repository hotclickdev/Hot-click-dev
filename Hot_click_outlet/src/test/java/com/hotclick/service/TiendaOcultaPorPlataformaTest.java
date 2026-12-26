package com.hotclick.service;

import com.hotclick.exception.ReactivacionSinPagoException;
import com.hotclick.model.Empresa;
import com.hotclick.model.SancionPlataforma;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.repository.SancionPlataformaRepository;
import com.hotclick.repository.SolicitudAprobacionRepository;
import com.hotclick.security.CompanyScope;
import com.hotclick.service.consola.SancionPlataformaService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** S-984-1 (V307): lo que oculta un administrador no lo republica el dueño. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("Tienda oculta por la plataforma")
class TiendaOcultaPorPlataformaTest {

    private static final long ID = 9L;

    @Mock EmpresaRepository empresaRepository;
    @Mock SancionPlataformaRepository sancionRepo;
    @Mock AuditoriaAdminRegistroService auditoria;
    @Mock CompanyScope companyScope;
    @Mock ProductoRepository productoRepository;
    @Mock SolicitudAprobacionRepository solicitudAprobacionRepository;
    @Mock ProductoService productoService;
    @Mock UbicacionDespachoService ubicacionDespachoService;
    @Mock CupoEmprendedorAprobacionService cupoEmprendedorAprobacionService;

    @InjectMocks EmpresaAdminService admin;
    @InjectMocks EmpresaPerfilService perfil;
    @InjectMocks EmpresaAprobacionService aprobacion;

    private Empresa empresa;

    @BeforeEach
    void setUp() {
        empresa = new Empresa();
        empresa.setId(ID);
        empresa.setNombreEmpresa("PRUEBA QA");
        empresa.setEstadoEmpresa("ACTIVO");
        empresa.setVisibilidadPublica(true);
        when(empresaRepository.findByIdForUpdate(ID)).thenReturn(Optional.of(empresa));
        when(empresaRepository.findById(ID)).thenReturn(Optional.of(empresa));
    }

    private void auditada(String detalle) {
        verify(auditoria).registrarSiAdmin("EMPRESA_VISIBILIDAD", "EMPRESA", ID, ID, detalle);
    }

    @Test
    @DisplayName("El administrador la oculta: queda la marca y la auditoría")
    void adminOculta() {
        assertThat(admin.cambiarVisibilidad(ID, false)).isFalse();

        assertThat(empresa.getVisibilidadPublica()).isFalse();
        assertThat(empresa.isOcultaPorPlataforma()).isTrue();
        verify(empresaRepository).save(empresa);
        auditada("Oculta por la plataforma");
    }

    @Test
    @DisplayName("El dueño no la republica: error claro, sin guardar y con la marca puesta")
    void duenoNoRepublica() {
        empresa.setVisibilidadPublica(false);
        empresa.setOcultaPorPlataforma(true);

        assertThatThrownBy(() -> perfil.toggleVisibilidad(ID, true))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage(EmpresaPerfilService.MSG_OCULTA_PLATAFORMA);

        assertThat(empresa.getVisibilidadPublica()).isFalse();
        assertThat(empresa.isOcultaPorPlataforma()).isTrue();
        verify(empresaRepository, never()).save(any());
    }

    @Test
    @DisplayName("Que el dueño la pause no le quita la marca")
    void pausarNoQuitaLaMarca() {
        empresa.setVisibilidadPublica(false);
        empresa.setOcultaPorPlataforma(true);

        perfil.toggleVisibilidad(ID, false);

        assertThat(empresa.isOcultaPorPlataforma()).isTrue();
        assertThatThrownBy(() -> perfil.toggleVisibilidad(ID, true)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("Si la pausó el propio dueño, no hay marca y la vuelve a publicar")
    void duenoPausaYRepublica() {
        perfil.toggleVisibilidad(ID, false);
        assertThat(empresa.isOcultaPorPlataforma()).isFalse();

        perfil.toggleVisibilidad(ID, true);
        assertThat(empresa.getVisibilidadPublica()).isTrue();
    }

    @Test
    @DisplayName("El administrador la muestra: se quita la marca, se audita y el dueño vuelve a manejarla")
    void adminMuestra() {
        empresa.setVisibilidadPublica(false);
        empresa.setOcultaPorPlataforma(true);

        assertThat(admin.cambiarVisibilidad(ID, true)).isTrue();

        assertThat(empresa.isOcultaPorPlataforma()).isFalse();
        auditada("Visible en el catálogo");
        perfil.toggleVisibilidad(ID, false);
        perfil.toggleVisibilidad(ID, true);
        assertThat(empresa.getVisibilidadPublica()).isTrue();
    }

    @Test
    @DisplayName("Mostrarla con sanción o impago se rechaza: la marca sigue y no se audita")
    void mostrarRechazadoConservaLaMarca() {
        empresa.setVisibilidadPublica(false);
        empresa.setOcultaPorPlataforma(true);
        when(sancionRepo.existsByEmpresaIdAndActivaTrue(ID)).thenReturn(true);
        assertThatThrownBy(() -> admin.cambiarVisibilidad(ID, true)).isInstanceOf(IllegalArgumentException.class);

        empresa.setEstadoEmpresa("SUSPENDIDO_IMPAGO");
        assertThatThrownBy(() -> admin.cambiarVisibilidad(ID, true)).isInstanceOf(ReactivacionSinPagoException.class);

        assertThat(empresa.isOcultaPorPlataforma()).isTrue();
        verify(empresaRepository, never()).save(any());
        verifyNoInteractions(auditoria);
    }

    @Test
    @DisplayName("Al vencer una sanción no se republica si además la ocultó un administrador")
    void sancionVencidaNoRepublica() {
        empresa.setVisibilidadPublica(false);
        empresa.setOcultaPorPlataforma(true);
        SancionPlataforma vencida = sancionVencida();

        new SancionPlataformaService(sancionRepo, empresaRepository, auditoria, companyScope).cerrarVencidas();

        assertThat(vencida.isActiva()).isFalse();
        assertThat(empresa.getVisibilidadPublica()).isFalse();
        verify(empresaRepository, never()).save(any());
    }

    @Test
    @DisplayName("Al vencer una sanción sin la marca, el catálogo vuelve como siempre")
    void sancionVencidaSinMarcaRepublica() {
        empresa.setVisibilidadPublica(false);
        sancionVencida();

        new SancionPlataformaService(sancionRepo, empresaRepository, auditoria, companyScope).cerrarVencidas();

        assertThat(empresa.getVisibilidadPublica()).isTrue();
    }

    private SancionPlataforma sancionVencida() {
        SancionPlataforma fila = new SancionPlataforma();
        fila.setEmpresaId(ID);
        fila.setActiva(true);
        fila.setRestituirVisibilidad(true);
        fila.setFin(LocalDateTime.now().minusDays(2));
        when(sancionRepo.findByActivaTrue()).thenReturn(List.of(fila));
        return fila;
    }

    @Test
    @DisplayName("Aprobar o reactivar desde la plataforma levanta la marca")
    void aprobarLevantaLaMarca() {
        empresa.setEstadoEmpresa("INACTIVO");
        empresa.setVisibilidadPublica(false);
        empresa.setOcultaPorPlataforma(true);

        aprobacion.aprobarYPublicar(ID);

        assertThat(empresa.isOcultaPorPlataforma()).isFalse();
        assertThat(empresa.getVisibilidadPublica()).isTrue();
        // H-3: levantar el bloqueo también queda en EMPRESA_VISIBILIDAD.
        auditada("Bloqueo de la plataforma levantado al aprobar o reactivar");
    }

    /** H-1: la copia vieja (leída sin bloqueo) está visible; la fila real ya fue ocultada por el administrador. */
    private Empresa copiaVieja() {
        Empresa vieja = new Empresa();
        vieja.setId(ID);
        vieja.setNombreEmpresa("PRUEBA QA");
        vieja.setEstadoEmpresa("ACTIVO");
        vieja.setVisibilidadPublica(true);
        vieja.setOcultaPorPlataforma(false);
        when(empresaRepository.findById(ID)).thenReturn(Optional.of(vieja));
        admin.cambiarVisibilidad(ID, false); // el administrador la oculta sobre la fila bloqueada
        return vieja;
    }

    @Test
    @DisplayName("H-1: guardar el perfil con una copia vieja no republica la tienda ni borra la marca")
    void guardadoConCopiaViejaNoPisaLaMarca() {
        copiaVieja();

        perfil.update(ID, java.util.Map.of("descripcion", "nueva"));

        verify(empresaRepository, never()).save(org.mockito.ArgumentMatchers.argThat(
            e -> e != empresa && Boolean.TRUE.equals(e.getVisibilidadPublica())));
        assertThat(empresa.getVisibilidadPublica()).isFalse();
        assertThat(empresa.isOcultaPorPlataforma()).isTrue();
        assertThat(empresa.getDescripcion()).isEqualTo("nueva");
    }

    @Test
    @DisplayName("H-1: guardar datos fiscales también parte de la fila bloqueada")
    void fiscalConCopiaViejaNoPisaLaMarca() {
        copiaVieja();

        perfil.updateFiscal(ID, java.util.Map.of("ambienteHacienda", "STAG"), false);

        assertThat(empresa.getVisibilidadPublica()).isFalse();
        assertThat(empresa.isOcultaPorPlataforma()).isTrue();
    }

    @Test
    @DisplayName("El perfil del negocio informa la marca para que el panel la explique")
    void perfilInformaLaMarca() {
        assertThat(perfil.obtener(ID)).containsEntry("ocultaPorPlataforma", false);
        empresa.setOcultaPorPlataforma(true);
        assertThat(perfil.obtener(ID)).containsEntry("ocultaPorPlataforma", true);
    }
}

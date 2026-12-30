package com.hotclick.service;

import com.hotclick.model.Bodega;
import com.hotclick.model.Empresa;
import com.hotclick.repository.BodegaRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("UbicacionDespachoService — activosSinUbicacion en una sola consulta")
class UbicacionDespachoListaTest {

    @Mock private BodegaRepository bodegaRepository;
    @Mock private EmpresaRepository empresaRepository;
    @InjectMocks private UbicacionDespachoService service;

    private Empresa empresa(Long id, String nombre) {
        Empresa empresa = new Empresa();
        empresa.setId(id);
        empresa.setNombreComercial(nombre);
        return empresa;
    }

    private Bodega bodega(Empresa empresa, String provincia, String canton, String direccion) {
        Bodega bodega = new Bodega();
        bodega.setEmpresa(empresa);
        bodega.setProvincia(provincia);
        bodega.setCanton(canton);
        bodega.setDireccionExacta(direccion);
        return bodega;
    }

    @Test
    @DisplayName("ubicación completa en la bodega de venta en línea → fuera de la lista y sin consultar bodegas")
    void conUbicacionEnVentaOnline_noConsultaBodegas() {
        Empresa bruma = empresa(7L, "Bruma Café");
        bruma.setBodegaVentaOnline(bodega(bruma, "San José", "Santa Ana", "Santa Ana centro"));
        when(empresaRepository.findByEstadoEmpresaOrderByFechaRegistroAsc("ACTIVO")).thenReturn(List.of(bruma));

        assertThat(service.activosSinUbicacion()).isEmpty();
        verifyNoInteractions(bodegaRepository);
    }

    @Test
    @DisplayName("sin bodega de venta en línea con ubicación, pero otra bodega activa completa → fuera de la lista")
    void conUbicacionEnOtraBodega_fueraDeLaLista() {
        Empresa bruma = empresa(7L, "Bruma Café");
        when(empresaRepository.findByEstadoEmpresaOrderByFechaRegistroAsc("ACTIVO")).thenReturn(List.of(bruma));
        when(bodegaRepository.findByEmpresaIdInAndEstado(List.of(7L), Constants.ESTADO_ACTIVO))
            .thenReturn(List.of(bodega(bruma, "San José", "Santa Ana", "Santa Ana centro")));

        assertThat(service.activosSinUbicacion()).isEmpty();
    }

    @Test
    @DisplayName("bodega activa incompleta (falta cantón) → queda en la lista")
    void bodegaIncompleta_quedaEnLaLista() {
        Empresa bruma = empresa(7L, "Bruma Café");
        bruma.setVisibilidadPublica(true);
        when(empresaRepository.findByEstadoEmpresaOrderByFechaRegistroAsc("ACTIVO")).thenReturn(List.of(bruma));
        when(bodegaRepository.findByEmpresaIdInAndEstado(List.of(7L), Constants.ESTADO_ACTIVO))
            .thenReturn(List.of(bodega(bruma, "San José", null, "Santa Ana centro")));

        List<Map<String, Object>> filas = service.activosSinUbicacion();
        assertThat(filas).hasSize(1);
        assertThat(filas.get(0)).containsEntry("id", 7L)
            .containsEntry("nombreComercial", "Bruma Café")
            .containsEntry("visibilidadPublica", true);
    }

    @Test
    @DisplayName("negocio sin bodegas activas → queda en la lista")
    void sinBodegas_quedaEnLaLista() {
        Empresa bruma = empresa(7L, "Bruma Café");
        when(empresaRepository.findByEstadoEmpresaOrderByFechaRegistroAsc("ACTIVO")).thenReturn(List.of(bruma));
        when(bodegaRepository.findByEmpresaIdInAndEstado(List.of(7L), Constants.ESTADO_ACTIVO))
            .thenReturn(List.of());

        assertThat(service.activosSinUbicacion()).extracting(f -> f.get("id")).containsExactly(7L);
    }

    @Test
    @DisplayName("sin negocios activos → lista vacía sin consultar bodegas")
    void sinActivos_noConsultaBodegas() {
        when(empresaRepository.findByEstadoEmpresaOrderByFechaRegistroAsc("ACTIVO")).thenReturn(List.of());

        assertThat(service.activosSinUbicacion()).isEmpty();
        verifyNoInteractions(bodegaRepository);
    }

    @Test
    @DisplayName("20 negocios candidatos → las bodegas se buscan en una sola consulta, con todos los ids")
    void variosNegocios_unaSolaConsulta() {
        List<Empresa> activos = LongStream.rangeClosed(1, 20)
            .mapToObj(i -> empresa(i, "Negocio " + i))
            .toList();
        when(empresaRepository.findByEstadoEmpresaOrderByFechaRegistroAsc("ACTIVO")).thenReturn(activos);
        when(bodegaRepository.findByEmpresaIdInAndEstado(any(), eq(Constants.ESTADO_ACTIVO))).thenReturn(List.of());

        List<Map<String, Object>> filas = service.activosSinUbicacion();

        ArgumentCaptor<Collection<Long>> ids = ArgumentCaptor.forClass(Collection.class);
        verify(bodegaRepository, times(1)).findByEmpresaIdInAndEstado(ids.capture(), eq(Constants.ESTADO_ACTIVO));
        assertThat(ids.getValue()).containsExactlyInAnyOrderElementsOf(LongStream.rangeClosed(1, 20).boxed().toList());
        assertThat(filas).extracting(f -> f.get("id")).containsExactlyElementsOf(LongStream.rangeClosed(1, 20).boxed().toList());
    }
}

package com.hotclick.rag.controller.shoppingassistant;

import com.hotclick.model.Empresa;
import com.hotclick.rag.dto.ProductoContexto;
import com.hotclick.rag.service.VectorSearchService;
import com.hotclick.service.BusquedaFotoVision;
import com.hotclick.service.ClaudeVisionService;
import com.hotclick.service.GoogleVisionService;
import com.hotclick.service.encargofoto.EncargoFotoSugerencias;
import com.hotclick.service.producto.ProductoCatalogQueries;
import com.hotclick.service.shoppingassistant.AsistenteCuotaDiaria;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("B\u00fasqueda por foto - tienda y categor\u00eda de cada resultado (Figma 27:882)")
class ShoppingAssistantImageSearchHandlerTest {

    private static final byte[] PNG = { (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A };

    /** Interruptor de encargos: apagado salvo que la prueba lo encienda. */
    private final EncargoFotoSugerencias encargos = mock(EncargoFotoSugerencias.class);

    private static VectorSearchService.ResultadoFoto hallados(VectorSearchService.ProductoPuntuado... productos) {
        return new VectorSearchService.ResultadoFoto(List.of(productos), List.of());
    }

    private static VectorSearchService.ProductoPuntuado puntuado(long id, String nombre, Double distancia) {
        return new VectorSearchService.ProductoPuntuado(
            new ProductoContexto(id, nombre, "S" + id, 5000, null, null, 3, null, "Muebles", null, null), distancia);
    }

    @Test
    @DisplayName("La similitud es la medida: un primer lugar flojo da confianza BAJA y no «muy parecido»")
    @SuppressWarnings("unchecked")
    void similitudMedidaYConfianza() {
        VectorSearchService vector = mock(VectorSearchService.class);
        BusquedaFotoVision vision = mock(BusquedaFotoVision.class);
        GoogleVisionService.VisionResult resultado = new GoogleVisionService.VisionResult();
        resultado.labelsFisicos.add("Chair");
        when(vision.analizar(any())).thenReturn(resultado);
        ShoppingAssistantImageSearchHandler handler = new ShoppingAssistantImageSearchHandler(
            mock(ShoppingAssistantTenantGuard.class), vector, vision, mock(ProductoCatalogQueries.class), cuotaLibre(), encargos);
        MockMultipartFile foto = new MockMultipartFile("image", "f.png", "image/png", PNG);

        when(vector.buscarParaFoto(nullable(Long.class), anyString(), anyInt(), anyBoolean()))
            .thenReturn(hallados(puntuado(1, "Silla", 0.33), puntuado(2, "Banco", null)));
        Map<String, Object> baja = handler.searchByImage(foto, "hotclick", null).getBody();
        assertThat(baja).containsEntry("confianza", "BAJA").doesNotContainKey("encargos");
        List<Map<String, Object>> productos = (List<Map<String, Object>>) baja.get("productos");
        assertThat(productos.get(0)).containsEntry("similarity", 67);
        assertThat(productos.get(1)).containsEntry("similarity", null);

        when(vector.buscarParaFoto(nullable(Long.class), anyString(), anyInt(), anyBoolean()))
            .thenReturn(hallados(puntuado(1, "Silla", 0.10)));
        assertThat(handler.searchByImage(foto, "hotclick", null).getBody()).containsEntry("confianza", "ALTA");

        when(encargos.habilitadas()).thenReturn(true);
        when(encargos.para(anyString(), any())).thenReturn(Map.of("negocios", List.of()));
        assertThat(handler.searchByImage(foto, "hotclick", null).getBody()).containsKey("encargos");
    }

    @Test
    @DisplayName("Cada producto trae la categor\u00eda del cat\u00e1logo y la tienda solo si es visible")
    @SuppressWarnings("unchecked")
    void incluyeTiendaYCategoria() throws Exception {
        ShoppingAssistantTenantGuard guard = mock(ShoppingAssistantTenantGuard.class);
        VectorSearchService vector = mock(VectorSearchService.class);
        BusquedaFotoVision vision = mock(BusquedaFotoVision.class);
        ProductoCatalogQueries queries = mock(ProductoCatalogQueries.class);

        GoogleVisionService.VisionResult resultado = new GoogleVisionService.VisionResult();
        resultado.labelsFisicos.add("Chair");
        when(vision.analizar(any())).thenReturn(resultado);
        when(vector.buscarParaFoto(nullable(Long.class), anyString(), anyInt(), anyBoolean()))
            .thenReturn(hallados(puntuado(10, "Silla", 0.1), puntuado(11, "Banco", 0.2)));
        when(queries.tiendasVisibles(anyCollection())).thenReturn(Map.of(10L, "Casa Luna"));

        ShoppingAssistantImageSearchHandler handler = new ShoppingAssistantImageSearchHandler(guard, vector, vision, queries, cuotaLibre(), encargos);
        Map<String, Object> body = handler.searchByImage(new MockMultipartFile("image", "f.png", "image/png", PNG), "hotclick", null).getBody();

        List<Map<String, Object>> productos = (List<Map<String, Object>>) body.get("productos");
        assertThat(productos.get(0)).containsEntry("empresaNombre", "Casa Luna").containsEntry("categoria", "Muebles");
        assertThat(productos.get(1)).containsEntry("empresaNombre", null).containsEntry("categoria", "Muebles");
        verify(guard, never()).requireEmpresaActivaForImageSearch(anyString());
    }

    @Test
    @DisplayName("Informa si el an\u00e1lisis de im\u00e1genes est\u00e1 disponible (hay clave de Vision)")
    void informaDisponibilidadDelAnalisis() throws Exception {
        for (boolean configurada : new boolean[] { true, false }) {
            ShoppingAssistantTenantGuard guard = mock(ShoppingAssistantTenantGuard.class);
            VectorSearchService vector = mock(VectorSearchService.class);
            BusquedaFotoVision vision = mock(BusquedaFotoVision.class);
            ProductoCatalogQueries queries = mock(ProductoCatalogQueries.class);
            when(vision.estaConfigurada()).thenReturn(configurada);
            when(vision.analizar(any())).thenReturn(new GoogleVisionService.VisionResult());
            when(queries.tiendasVisibles(anyCollection())).thenReturn(Map.of());

            ShoppingAssistantImageSearchHandler handler = new ShoppingAssistantImageSearchHandler(guard, vector, vision, queries, cuotaLibre(), encargos);
            Map<String, Object> body = handler.searchByImage(new MockMultipartFile("image", "f.png", "image/png", PNG), "hotclick", null).getBody();

            assertThat(body).containsEntry("analisisDisponible", configurada).containsEntry("encontrado", false);
        }
    }

    @Test
    @DisplayName("La etiqueta de Vision entra a la búsqueda aunque no haya entidades web")
    void buscaConEtiquetaCuandoNoHayEntidadesWeb() {
        ShoppingAssistantTenantGuard guard = mock(ShoppingAssistantTenantGuard.class);
        VectorSearchService vector = mock(VectorSearchService.class);
        BusquedaFotoVision vision = mock(BusquedaFotoVision.class);
        ProductoCatalogQueries queries = mock(ProductoCatalogQueries.class);

        GoogleVisionService.VisionResult resultado = new GoogleVisionService.VisionResult();
        resultado.etiquetas.add("Sillón verde");
        when(vision.analizar(any())).thenReturn(resultado);
        when(vector.buscarParaFoto(nullable(Long.class), anyString(), anyInt(), anyBoolean())).thenReturn(hallados());
        when(queries.tiendasVisibles(anyCollection())).thenReturn(Map.of());

        ShoppingAssistantImageSearchHandler handler = new ShoppingAssistantImageSearchHandler(guard, vector, vision, queries, cuotaLibre(), encargos);
        handler.searchByImage(new MockMultipartFile("image", "f.png", "image/png", PNG), "hotclick", null);

        verify(vector).buscarParaFoto(isNull(), eq("Sillón verde"), eq(5), eq(true));
        verify(guard, never()).requireEmpresaActivaForImageSearch(anyString());
    }

    @Test
    @DisplayName("Una tienda concreta sigue exigiendo que esa empresa esté activa")
    void tiendaAjenaExigeEmpresaActiva() {
        ShoppingAssistantTenantGuard guard = mock(ShoppingAssistantTenantGuard.class);
        VectorSearchService vector = mock(VectorSearchService.class);
        BusquedaFotoVision vision = mock(BusquedaFotoVision.class);
        ProductoCatalogQueries queries = mock(ProductoCatalogQueries.class);

        Empresa empresa = new Empresa();
        empresa.setId(7L);
        when(guard.requireEmpresaActivaForImageSearch("casa-luna")).thenReturn(empresa);
        GoogleVisionService.VisionResult resultado = new GoogleVisionService.VisionResult();
        resultado.labelsFisicos.add("Chair");
        when(vision.analizar(any())).thenReturn(resultado);
        when(vector.buscarParaFoto(eq(7L), anyString(), anyInt(), eq(false))).thenReturn(hallados());
        when(queries.tiendasVisibles(anyCollection())).thenReturn(Map.of());

        ShoppingAssistantImageSearchHandler handler = new ShoppingAssistantImageSearchHandler(guard, vector, vision, queries, cuotaLibre(), encargos);
        handler.searchByImage(new MockMultipartFile("image", "f.png", "image/png", PNG), "casa-luna", null);

        verify(vector).buscarParaFoto(eq(7L), eq("Chair"), eq(5), eq(false));
    }

    private org.springframework.http.ResponseEntity<Map<String, Object>> buscarCon(
            GoogleVisionService.VisionResult resultado, VectorSearchService vector) {
        BusquedaFotoVision vision = mock(BusquedaFotoVision.class);
        when(vision.estaConfigurada()).thenReturn(true);
        when(vision.analizar(any())).thenReturn(resultado);
        return new ShoppingAssistantImageSearchHandler(mock(ShoppingAssistantTenantGuard.class), vector, vision,
            mock(ProductoCatalogQueries.class), cuotaLibre(), encargos)
            .searchByImage(new MockMultipartFile("image", "f.png", "image/png", PNG), "hotclick", null);
    }

    @Test
    @DisplayName("F4: si el proveedor falla responde 503 claro y no busca; sin coincidencias sigue en 200")
    void falloDelProveedorNoEsSinCoincidencias() {
        VectorSearchService vector = mock(VectorSearchService.class);
        GoogleVisionService.VisionResult fallido = new GoogleVisionService.VisionResult();
        fallido.fallo = true;

        var resp = buscarCon(fallido, vector);

        assertThat(resp.getStatusCode().value()).isEqualTo(503);
        assertThat(resp.getBody()).containsEntry("analisisFallo", true)
            .containsEntry("message", "No pudimos analizar la foto, probá de nuevo");
        verifyNoInteractions(vector);

        var vacio = buscarCon(new GoogleVisionService.VisionResult(), vector);
        assertThat(vacio.getStatusCode().value()).isEqualTo(200);
        assertThat(vacio.getBody()).containsEntry("encontrado", false).doesNotContainKey("analisisFallo");
    }

    @Test
    @DisplayName("F4: un error parcial con etiquetas útiles igual busca")
    void errorParcialConEtiquetasBusca() {
        VectorSearchService vector = mock(VectorSearchService.class);
        GoogleVisionService.VisionResult parcial = new GoogleVisionService.VisionResult();
        parcial.fallo = true;
        parcial.labelsFisicos.add("Chair");
        when(vector.buscarParaFoto(isNull(), anyString(), anyInt(), anyBoolean())).thenReturn(hallados());

        assertThat(buscarCon(parcial, vector).getStatusCode().value()).isEqualTo(200);
        verify(vector).buscarParaFoto(isNull(), eq("Chair"), eq(5), eq(true));
    }

    @Test
    @DisplayName("F7: la coincidencia completa de nombre sube a «muy parecido» y a confianza ALTA aunque no se haya medido")
    @SuppressWarnings("unchecked")
    void coincidenciaDeNombreSubeLaSimilitud() {
        VectorSearchService vector = mock(VectorSearchService.class);
        GoogleVisionService.VisionResult resultado = new GoogleVisionService.VisionResult();
        resultado.etiquetas.add("Sillón verde");
        when(vector.buscarParaFoto(isNull(), anyString(), anyInt(), anyBoolean()))
            .thenReturn(hallados(puntuado(1, "Mesa", 0.33), puntuado(2, "Sillón de sala verde", null)));

        Map<String, Object> body = buscarCon(resultado, vector).getBody();

        assertThat(body).containsEntry("confianza", "ALTA");
        List<Map<String, Object>> productos = (List<Map<String, Object>>) body.get("productos");
        assertThat(productos.get(0)).containsEntry("similarity", 67);
        assertThat(productos.get(1)).containsEntry("similarity", SimilitudFoto.ALTA);
    }

    @Test
    @DisplayName("El análisis que falla devuelve el cupo del día; el que sale bien o encuentra poco lo gasta")
    void analisisFallidoDevuelveElCupo() {
        MockMultipartFile foto = new MockMultipartFile("image", "f.png", "image/png", PNG);
        VectorSearchService vector = mock(VectorSearchService.class);
        when(vector.buscarParaFoto(isNull(), anyString(), anyInt(), anyBoolean())).thenReturn(hallados());
        GoogleVisionService.VisionResult fallido = new GoogleVisionService.VisionResult();
        fallido.fallo = true;
        GoogleVisionService.VisionResult parcial = new GoogleVisionService.VisionResult();
        parcial.fallo = true;
        parcial.labelsFisicos.add("Chair");

        BusquedaFotoVision vision = mock(BusquedaFotoVision.class);
        when(vision.estaConfigurada()).thenReturn(true);
        AsistenteCuotaDiaria cuota = cuotaLibre();
        ShoppingAssistantImageSearchHandler handler = new ShoppingAssistantImageSearchHandler(
            mock(ShoppingAssistantTenantGuard.class), vector, vision, mock(ProductoCatalogQueries.class), cuota, encargos);

        when(vision.analizar(any())).thenReturn(parcial, new GoogleVisionService.VisionResult());
        handler.searchByImage(foto, "hotclick", null);
        handler.searchByImage(foto, "hotclick", null);
        verify(cuota, never()).devolver(any());

        when(vision.analizar(any())).thenReturn(fallido).thenThrow(new IllegalStateException("caído"));
        handler.searchByImage(foto, "hotclick", null);
        verify(cuota, times(1)).devolver(AsistenteCuotaDiaria.Reserva.OK);
        assertThatThrownBy(() -> handler.searchByImage(foto, "hotclick", null)).isInstanceOf(ResponseStatusException.class);
        verify(cuota, times(2)).devolver(AsistenteCuotaDiaria.Reserva.OK);
    }

    @Test
    @DisplayName("Claude caído: 503 de análisis, cupo devuelto y nada a Google; sin etiquetas válidas: 200 y cupo gastado")
    void claudeCaidoNoEsSinCoincidencias() {
        MockMultipartFile foto = new MockMultipartFile("image", "f.png", "image/png", PNG);
        VectorSearchService vector = mock(VectorSearchService.class);
        ClaudeVisionService claude = mock(ClaudeVisionService.class);
        GoogleVisionService google = mock(GoogleVisionService.class);
        when(claude.estaConfigurada()).thenReturn(true);
        when(google.estaConfigurada()).thenReturn(true);
        GoogleVisionService.VisionResult fallido = new GoogleVisionService.VisionResult();
        fallido.fallo = true;
        when(claude.analizar(any())).thenReturn(fallido, new GoogleVisionService.VisionResult());
        AsistenteCuotaDiaria cuota = cuotaLibre();
        ShoppingAssistantImageSearchHandler handler = new ShoppingAssistantImageSearchHandler(
            mock(ShoppingAssistantTenantGuard.class), vector, new BusquedaFotoVision(claude, google, "claude", false),
            mock(ProductoCatalogQueries.class), cuota, encargos);

        var caido = handler.searchByImage(foto, "hotclick", null);
        assertThat(caido.getStatusCode().value()).isEqualTo(503);
        assertThat(caido.getBody()).containsEntry("analisisFallo", true);
        verify(cuota, times(1)).devolver(AsistenteCuotaDiaria.Reserva.OK);

        var vacio = handler.searchByImage(foto, "hotclick", null);
        assertThat(vacio.getStatusCode().value()).isEqualTo(200);
        assertThat(vacio.getBody()).containsEntry("encontrado", false).containsEntry("analisisDisponible", true)
            .doesNotContainKey("analisisFallo");
        verify(cuota, times(1)).devolver(any());
        verify(google, never()).analizar(anyString());
        verifyNoInteractions(vector);
    }

    @Test
    @DisplayName("Un fallo que el proveedor sí cobró devuelve solo el cupo de la persona; el global y el del negocio se conservan")
    void falloCobradoConservaElCupoGlobal() {
        MockMultipartFile foto = new MockMultipartFile("image", "f.png", "image/png", PNG);
        ClaudeVisionService claude = mock(ClaudeVisionService.class);
        when(claude.estaConfigurada()).thenReturn(true);
        GoogleVisionService.VisionResult cobrado = new GoogleVisionService.VisionResult();
        cobrado.fallo = true;
        cobrado.cobrado = true;
        when(claude.analizar(any())).thenReturn(cobrado);
        AsistenteCuotaDiaria cuota = cuotaLibre();
        ShoppingAssistantImageSearchHandler handler = new ShoppingAssistantImageSearchHandler(
            mock(ShoppingAssistantTenantGuard.class), mock(VectorSearchService.class),
            new BusquedaFotoVision(claude, mock(GoogleVisionService.class), "claude", false),
            mock(ProductoCatalogQueries.class), cuota, encargos);

        var r = handler.searchByImage(foto, "hotclick", null);
        assertThat(r.getStatusCode().value()).isEqualTo(503);
        verify(cuota, times(1)).devolverSoloCliente(AsistenteCuotaDiaria.Reserva.OK);
        verify(cuota, never()).devolver(any());
    }

    private static AsistenteCuotaDiaria cuotaLibre() {
        AsistenteCuotaDiaria c = mock(AsistenteCuotaDiaria.class);
        when(c.reservar(any(), anyBoolean(), any())).thenReturn(AsistenteCuotaDiaria.Reserva.OK);
        return c;
    }

    @Test
    @DisplayName("ALTO-1: sin cuota no se llama a Vision ni a la búsqueda; 200 degradado")
    void sinCuota_noLlamaAVision() throws Exception {
        ShoppingAssistantTenantGuard guard = mock(ShoppingAssistantTenantGuard.class);
        VectorSearchService vector = mock(VectorSearchService.class);
        BusquedaFotoVision vision = mock(BusquedaFotoVision.class);
        AsistenteCuotaDiaria cuota = mock(AsistenteCuotaDiaria.class);
        var acciones = java.util.List.of(new com.hotclick.rag.dto.AccionChat("buscar", "Buscar productos", "/productos"));
        when(cuota.reservar(any(), anyBoolean(), any())).thenReturn(new AsistenteCuotaDiaria.Reserva(
            false, AsistenteCuotaDiaria.Motivo.CLIENTE, "Llegaste al límite", acciones));
        ShoppingAssistantImageSearchHandler handler = new ShoppingAssistantImageSearchHandler(
            guard, vector, vision, mock(ProductoCatalogQueries.class), cuota, encargos);

        var resp = handler.searchByImage(new MockMultipartFile("image", "f.png", "image/png", PNG), "hotclick", null);

        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        assertThat(resp.getBody()).containsEntry("encontrado", false)
            .containsEntry("mensaje", "Llegaste al límite").containsEntry("acciones", acciones);
        verify(cuota).reservar(isNull(), eq(true), isNull());
        verifyNoInteractions(vision, vector);
    }
}

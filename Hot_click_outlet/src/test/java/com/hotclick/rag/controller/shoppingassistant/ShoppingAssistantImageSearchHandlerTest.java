package com.hotclick.rag.controller.shoppingassistant;

import com.hotclick.model.Empresa;
import com.hotclick.rag.dto.ProductoContexto;
import com.hotclick.rag.service.VectorSearchService;
import com.hotclick.service.GoogleVisionService;
import com.hotclick.service.producto.ProductoCatalogQueries;
import com.hotclick.service.shoppingassistant.AsistenteCuotaDiaria;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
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
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("B\u00fasqueda por foto - tienda y categor\u00eda de cada resultado (Figma 27:882)")
class ShoppingAssistantImageSearchHandlerTest {

    private static final byte[] PNG = { (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A };

    @Test
    @DisplayName("Cada producto trae la categor\u00eda del cat\u00e1logo y la tienda solo si es visible")
    @SuppressWarnings("unchecked")
    void incluyeTiendaYCategoria() throws Exception {
        ShoppingAssistantTenantGuard guard = mock(ShoppingAssistantTenantGuard.class);
        VectorSearchService vector = mock(VectorSearchService.class);
        GoogleVisionService vision = mock(GoogleVisionService.class);
        ProductoCatalogQueries queries = mock(ProductoCatalogQueries.class);

        GoogleVisionService.VisionResult resultado = new GoogleVisionService.VisionResult();
        resultado.labelsFisicos.add("Chair");
        when(vision.analizar(anyString())).thenReturn(resultado);
        when(vector.buscarSimilares(nullable(Long.class), anyString(), anyInt(), anyBoolean())).thenReturn(List.of(
            new ProductoContexto(10L, "Silla", "S1", 5000, null, null, 3, null, "Muebles", null, null),
            new ProductoContexto(11L, "Banco", "B1", 4000, null, null, 2, null, "Muebles", null, null)));
        when(queries.tiendasVisibles(anyCollection())).thenReturn(Map.of(10L, "Casa Luna"));

        ShoppingAssistantImageSearchHandler handler = new ShoppingAssistantImageSearchHandler(guard, vector, vision, queries, cuotaLibre());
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
            GoogleVisionService vision = mock(GoogleVisionService.class);
            ProductoCatalogQueries queries = mock(ProductoCatalogQueries.class);
            when(vision.estaConfigurada()).thenReturn(configurada);
            when(vision.analizar(anyString())).thenReturn(new GoogleVisionService.VisionResult());
            when(queries.tiendasVisibles(anyCollection())).thenReturn(Map.of());

            ShoppingAssistantImageSearchHandler handler = new ShoppingAssistantImageSearchHandler(guard, vector, vision, queries, cuotaLibre());
            Map<String, Object> body = handler.searchByImage(new MockMultipartFile("image", "f.png", "image/png", PNG), "hotclick", null).getBody();

            assertThat(body).containsEntry("analisisDisponible", configurada).containsEntry("encontrado", false);
        }
    }

    @Test
    @DisplayName("La etiqueta de Vision entra a la búsqueda aunque no haya entidades web")
    void buscaConEtiquetaCuandoNoHayEntidadesWeb() {
        ShoppingAssistantTenantGuard guard = mock(ShoppingAssistantTenantGuard.class);
        VectorSearchService vector = mock(VectorSearchService.class);
        GoogleVisionService vision = mock(GoogleVisionService.class);
        ProductoCatalogQueries queries = mock(ProductoCatalogQueries.class);

        GoogleVisionService.VisionResult resultado = new GoogleVisionService.VisionResult();
        resultado.etiquetas.add("Sillón verde");
        when(vision.analizar(anyString())).thenReturn(resultado);
        when(vector.buscarSimilares(nullable(Long.class), anyString(), anyInt(), anyBoolean())).thenReturn(List.of());
        when(queries.tiendasVisibles(anyCollection())).thenReturn(Map.of());

        ShoppingAssistantImageSearchHandler handler = new ShoppingAssistantImageSearchHandler(guard, vector, vision, queries, cuotaLibre());
        handler.searchByImage(new MockMultipartFile("image", "f.png", "image/png", PNG), "hotclick", null);

        verify(vector).buscarSimilares(isNull(), eq("Sillón verde"), eq(5), eq(true));
        verify(guard, never()).requireEmpresaActivaForImageSearch(anyString());
    }

    @Test
    @DisplayName("Una tienda concreta sigue exigiendo que esa empresa esté activa")
    void tiendaAjenaExigeEmpresaActiva() {
        ShoppingAssistantTenantGuard guard = mock(ShoppingAssistantTenantGuard.class);
        VectorSearchService vector = mock(VectorSearchService.class);
        GoogleVisionService vision = mock(GoogleVisionService.class);
        ProductoCatalogQueries queries = mock(ProductoCatalogQueries.class);

        Empresa empresa = new Empresa();
        empresa.setId(7L);
        when(guard.requireEmpresaActivaForImageSearch("casa-luna")).thenReturn(empresa);
        GoogleVisionService.VisionResult resultado = new GoogleVisionService.VisionResult();
        resultado.labelsFisicos.add("Chair");
        when(vision.analizar(anyString())).thenReturn(resultado);
        when(vector.buscarSimilares(eq(7L), anyString(), anyInt(), eq(false))).thenReturn(List.of());
        when(queries.tiendasVisibles(anyCollection())).thenReturn(Map.of());

        ShoppingAssistantImageSearchHandler handler = new ShoppingAssistantImageSearchHandler(guard, vector, vision, queries, cuotaLibre());
        handler.searchByImage(new MockMultipartFile("image", "f.png", "image/png", PNG), "casa-luna", null);

        verify(vector).buscarSimilares(eq(7L), eq("Chair"), eq(5), eq(false));
    }

    private static org.springframework.http.ResponseEntity<Map<String, Object>> buscarCon(
            GoogleVisionService.VisionResult resultado, VectorSearchService vector) {
        GoogleVisionService vision = mock(GoogleVisionService.class);
        when(vision.estaConfigurada()).thenReturn(true);
        when(vision.analizar(anyString())).thenReturn(resultado);
        return new ShoppingAssistantImageSearchHandler(mock(ShoppingAssistantTenantGuard.class), vector, vision,
            mock(ProductoCatalogQueries.class), cuotaLibre())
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

        assertThat(buscarCon(parcial, vector).getStatusCode().value()).isEqualTo(200);
        verify(vector).buscarSimilares(isNull(), eq("Chair"), eq(5), eq(true));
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
        GoogleVisionService vision = mock(GoogleVisionService.class);
        AsistenteCuotaDiaria cuota = mock(AsistenteCuotaDiaria.class);
        var acciones = java.util.List.of(new com.hotclick.rag.dto.AccionChat("buscar", "Buscar productos", "/productos"));
        when(cuota.reservar(any(), anyBoolean(), any())).thenReturn(new AsistenteCuotaDiaria.Reserva(
            false, AsistenteCuotaDiaria.Motivo.CLIENTE, "Llegaste al límite", acciones));
        ShoppingAssistantImageSearchHandler handler = new ShoppingAssistantImageSearchHandler(
            guard, vector, vision, mock(ProductoCatalogQueries.class), cuota);

        var resp = handler.searchByImage(new MockMultipartFile("image", "f.png", "image/png", PNG), "hotclick", null);

        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        assertThat(resp.getBody()).containsEntry("encontrado", false)
            .containsEntry("mensaje", "Llegaste al límite").containsEntry("acciones", acciones);
        verify(cuota).reservar(isNull(), eq(true), isNull());
        verifyNoInteractions(vision, vector);
    }
}

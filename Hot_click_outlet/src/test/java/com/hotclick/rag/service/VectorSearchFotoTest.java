package com.hotclick.rag.service;

import com.hotclick.rag.dto.ProductoContexto;
import com.hotclick.rag.service.VectorSearchService.ProductoPuntuado;
import com.hotclick.rag.service.VectorSearchService.ResultadoFoto;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Búsqueda por foto: similitud medida, no por posición")
class VectorSearchFotoTest {

    @Test
    @DisplayName("Ordena por distancia real y deja al final lo que solo coincidió por palabras")
    void ordenaPorSimilitud() {
        ResultadoFoto r = VectorSearchService.combinarFoto(
            List.of(vecino(1, 0.30), vecino(2, 0.10), vecino(3, 0.45)),
            List.of(producto(9), producto(1)), 5);

        assertThat(r.coincidencias()).extracting(p -> p.producto().id()).containsExactly(2L, 1L, 9L);
        assertThat(r.coincidencias()).extracting(ProductoPuntuado::similitud).containsExactly(90, 70, null);
    }

    @Test
    @DisplayName("Un vecino lejano no es coincidencia, pero sirve para sugerir su negocio")
    void lejanoSoloSugiereNegocio() {
        ResultadoFoto r = VectorSearchService.combinarFoto(List.of(vecino(3, 0.45)), List.of(), 5);

        assertThat(r.coincidencias()).isEmpty();
        assertThat(r.cercanos()).extracting(ProductoContexto::id).containsExactly(3L);
    }

    @Test
    @DisplayName("Si coincide por palabras y además se midió, usa la distancia medida")
    void palabraConMedida() {
        ResultadoFoto r = VectorSearchService.combinarFoto(List.of(vecino(3, 0.45)), List.of(producto(3)), 5);

        assertThat(r.coincidencias()).extracting(ProductoPuntuado::similitud).containsExactly(55);
    }

    private static ProductoPuntuado vecino(long id, double distancia) {
        return new ProductoPuntuado(producto(id), distancia);
    }

    private static ProductoContexto producto(long id) {
        return new ProductoContexto(id, "P" + id, "S" + id, 1000, null, null, 1, null, "Hogar", null, null);
    }
}

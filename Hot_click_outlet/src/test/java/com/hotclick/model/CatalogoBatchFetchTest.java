package com.hotclick.model;

import org.hibernate.annotations.BatchSize;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Listado público por categoría: sin una consulta por producto")
class CatalogoBatchFetchTest {

    /** Producto referencia bodega, categoría, marca y empresa: cargarlas en lotes evita una consulta por valor distinto. */
    @ParameterizedTest(name = "{0} se carga en lotes")
    @ValueSource(classes = {Bodega.class, Categoria.class, Marca.class, Empresa.class})
    void lasRelacionesDelProductoSeCarganEnLotes(Class<?> entidad) {
        BatchSize lote = entidad.getAnnotation(BatchSize.class);
        assertThat(lote).isNotNull();
        assertThat(lote.size()).isGreaterThanOrEqualTo(50);
    }
}

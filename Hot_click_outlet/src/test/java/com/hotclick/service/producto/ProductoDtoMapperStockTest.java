package com.hotclick.service.producto;

import com.hotclick.dto.ProductoRequestDTO;
import com.hotclick.model.Producto;
import com.hotclick.repository.MarcaRepository;
import com.hotclick.utils.InputSanitizer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;

/** A3: el stock de un producto existente no se toma del formulario; el alta si lo toma como stock inicial. */
@ExtendWith(MockitoExtension.class)
@DisplayName("A3 - El mapper no pisa el stock de un producto existente")
class ProductoDtoMapperStockTest {

    @Mock MarcaRepository marcaRepository;

    @Test
    @DisplayName("Edicion (producto con id): el stock del DTO se ignora")
    void edicionIgnoraStock() {
        ProductoDtoMapper mapper = new ProductoDtoMapper(new InputSanitizer(), marcaRepository);
        Producto existente = new Producto();
        existente.setId(7L);
        existente.setStockActual(3);
        ProductoRequestDTO dto = new ProductoRequestDTO();
        dto.setStockActual(10);
        dto.setPrecioVenta(5000);

        mapper.mapDtoToProducto(dto, existente);

        assertThat(existente.getStockActual()).isEqualTo(3);
        assertThat(existente.getPrecioVenta()).isEqualTo(5000);
    }

    @Test
    @DisplayName("Alta (producto sin id): el stock del DTO es el stock inicial")
    void altaTomaStockInicial() {
        ProductoDtoMapper mapper = new ProductoDtoMapper(new InputSanitizer(), marcaRepository);
        Producto nuevo = new Producto();
        ProductoRequestDTO dto = new ProductoRequestDTO();
        dto.setStockActual(10);

        mapper.mapDtoToProducto(dto, nuevo);

        assertThat(nuevo.getStockActual()).isEqualTo(10);
    }
}

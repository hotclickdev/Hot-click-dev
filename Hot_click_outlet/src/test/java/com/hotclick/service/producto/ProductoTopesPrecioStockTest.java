package com.hotclick.service.producto;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotclick.dto.ProductoRequestDTO;
import com.hotclick.model.Producto;
import com.hotclick.repository.MarcaRepository;
import com.hotclick.utils.InputSanitizer;
import com.hotclick.utils.LimitesProducto;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

/** N-031: topes de precio y stock, y decimales rechazados en vez de truncados. */
@DisplayName("N-031 - Topes de precio y stock al crear y editar un producto")
class ProductoTopesPrecioStockTest {

    private final ObjectMapper json = new ObjectMapper();
    private final ProductoDtoMapper mapper = new ProductoDtoMapper(new InputSanitizer(), mock(MarcaRepository.class));

    private ProductoRequestDTO leer(String cuerpo) throws Exception {
        return json.readValue(cuerpo, ProductoRequestDTO.class);
    }

    @Test
    @DisplayName("el tope exacto de precio y de stock se acepta")
    void topeExacto() {
        ProductoRequestDTO dto = new ProductoRequestDTO();
        dto.setPrecioCompra(LimitesProducto.PRECIO_MAX);
        dto.setPrecioVenta(LimitesProducto.PRECIO_MAX);
        dto.setStockActual(LimitesProducto.STOCK_MAX);
        Producto p = new Producto();

        mapper.mapDtoToProducto(dto, p);

        assertThat(p.getPrecioVenta()).isEqualTo(50_000_000);
        assertThat(p.getStockActual()).isEqualTo(1_000_000);
    }

    @Test
    @DisplayName("un precio sobre el tope se rechaza con mensaje claro")
    void precioSobreElTope() {
        ProductoRequestDTO dto = new ProductoRequestDTO();
        dto.setPrecioVenta(LimitesProducto.PRECIO_MAX + 1);
        Producto nuevo = new Producto();

        assertThatThrownBy(() -> mapper.mapDtoToProducto(dto, nuevo))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("El precio de venta no puede superar ₡50.000.000");
    }

    @Test
    @DisplayName("el alta con stock sobre el tope se rechaza")
    void stockSobreElTope() {
        ProductoRequestDTO dto = new ProductoRequestDTO();
        dto.setStockActual(LimitesProducto.STOCK_MAX + 1);
        Producto nuevo = new Producto();

        assertThatThrownBy(() -> mapper.mapDtoToProducto(dto, nuevo))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage(LimitesProducto.MSG_STOCK_MAX);
    }

    @Test
    @DisplayName("un producto que ya estaba sobre el tope se puede editar sin cambiar precio ni stock, pero no subirlo")
    void productoAnteriorALaRegla() {
        Producto viejo = new Producto();
        viejo.setId(7L);
        viejo.setPrecioVenta(60_000_000);
        viejo.setStockActual(2_000_000);
        ProductoRequestDTO dto = new ProductoRequestDTO();
        dto.setNombreProducto("PRUEBA QA renombrado");
        dto.setPrecioVenta(60_000_000);
        dto.setStockActual(2_000_000);

        assertThatCode(() -> mapper.mapDtoToProducto(dto, viejo)).doesNotThrowAnyException();
        assertThat(viejo.getNombreProducto()).isEqualTo("PRUEBA QA renombrado");

        dto.setPrecioVenta(60_000_001);
        assertThatThrownBy(() -> mapper.mapDtoToProducto(dto, viejo)).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "{\"precioVenta\":1500.75}", "{\"precioVenta\":\"1500.75\"}", "{\"precioCompra\":0.5}",
        "{\"stockActual\":2.5}", "{\"precioPersonalizadoMin\":10.1}", "{\"precioPersonalizadoMax\":10.1}"
    })
    @DisplayName("un decimal no se trunca: se rechaza")
    void decimalSeRechaza(String cuerpo) throws Exception {
        ProductoRequestDTO dto = leer(cuerpo);
        Producto nuevo = new Producto();

        assertThat(dto.tieneValorConDecimales()).isTrue();
        assertThatThrownBy(() -> mapper.mapDtoToProducto(dto, nuevo))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage(LimitesProducto.MSG_SIN_DECIMALES);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"precioVenta\":1000000000000}", "{\"precioVenta\":1e12}", "{\"precioVenta\":1e999999}"})
    @DisplayName("un número que no cabe en el entero responde con el mensaje del tope")
    void fueraDeRango(String cuerpo) throws Exception {
        ProductoRequestDTO dto = leer(cuerpo);
        Producto nuevo = new Producto();

        assertThatThrownBy(() -> mapper.mapDtoToProducto(dto, nuevo))
            .hasMessageContaining("no puede superar ₡50.000.000");
    }

    @Test
    @DisplayName("siguen entrando enteros, textos numéricos, 1500.0, vacío y null")
    void valoresValidos() throws Exception {
        ProductoRequestDTO dto = leer(
            "{\"precioCompra\":\"1200\",\"precioVenta\":1500.0,\"stockActual\":\"\",\"precioPersonalizadoMin\":null}");

        assertThat(dto.getPrecioCompra()).isEqualTo(1200);
        assertThat(dto.getPrecioVenta()).isEqualTo(1500);
        assertThat(dto.getStockActual()).isNull();
        assertThat(dto.getPrecioPersonalizadoMin()).isNull();
        assertThat(dto.tieneValorConDecimales()).isFalse();
    }
}

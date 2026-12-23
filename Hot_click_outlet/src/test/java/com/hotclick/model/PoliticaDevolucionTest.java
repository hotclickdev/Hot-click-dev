package com.hotclick.model;

import com.hotclick.dto.ProductoRequestDTO;
import com.hotclick.model.PoliticaDevolucion.Motivo;
import com.hotclick.model.PoliticaDevolucion.Regla;
import com.hotclick.repository.MarcaRepository;
import com.hotclick.service.producto.ProductoDtoMapper;
import com.hotclick.utils.InputSanitizer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

@DisplayName("Política de devoluciones: estado del pedido × tipo de producto")
class PoliticaDevolucionTest {

    @ParameterizedTest
    @ValueSource(strings = {"PENDIENTE", "PENDIENTE_COMPROBANTE", "PENDIENTE_APROBACION", "PAGADO", "CONFIRMADO", " pagado "})
    @DisplayName("Antes de preparar se puede con cualquier producto")
    void antesDePreparar(String estado) {
        for (Regla r : Regla.values()) {
            assertThat(PoliticaDevolucion.evaluar(pedido(estado, r)).permitida()).isTrue();
        }
    }

    @ParameterizedTest
    @CsvSource({
        "PREPARANDO,PERMITIDA,", "EN_PREPARACION,PERMITIDA,",
        "PREPARANDO,NO_PERMITIDA,NEGOCIO_NO_PERMITE", "EN_PREPARACION,NO_PERMITIDA,NEGOCIO_NO_PERMITE",
        "PREPARANDO,PERSONALIZADO,PERSONALIZADO_EN_ELABORACION", "EN_PREPARACION,PERSONALIZADO,PERSONALIZADO_EN_ELABORACION"})
    @DisplayName("En preparación manda la regla de cada producto")
    void enPreparacion(String estado, Regla regla, Motivo motivo) {
        var e = PoliticaDevolucion.evaluar(pedido(estado, regla));
        assertThat(e.permitida()).isEqualTo(motivo == null);
        assertThat(e.motivo()).isEqualTo(motivo);
    }

    @ParameterizedTest
    @ValueSource(strings = {"LISTO_RETIRO", "ENVIADO", "ENTREGADO", "COMPLETADO"})
    @DisplayName("Desde el aviso de entrega no se puede con ningún producto")
    void avisadaLaEntrega(String estado) {
        for (Regla r : Regla.values()) {
            assertThat(PoliticaDevolucion.evaluar(pedido(estado, r)).motivo()).isEqualTo(Motivo.EN_ENTREGA);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"CANCELADO", "REEMBOLSO_PENDIENTE", "REVISION_SOBREVENTA", "INVENTADO"})
    @DisplayName("Un estado que la política no conoce no se devuelve")
    void estadoDesconocido(String estado) {
        assertThat(PoliticaDevolucion.evaluar(pedido(estado, Regla.PERMITIDA)).motivo()).isEqualTo(Motivo.ESTADO_NO_ADMITE);
    }

    @Test
    @DisplayName("Pedido mixto: basta un producto que no lo permita; sin líneas tampoco se puede")
    void mixtoYVacio() {
        assertThat(PoliticaDevolucion.evaluar(pedido("PREPARANDO", Regla.PERMITIDA, Regla.NO_PERMITIDA)).permitida()).isFalse();
        assertThat(PoliticaDevolucion.evaluar(pedido("PREPARANDO", Regla.PERMITIDA, Regla.PERSONALIZADO)).permitida()).isFalse();
        assertThat(PoliticaDevolucion.evaluar(pedido("PREPARANDO", Regla.PERMITIDA, Regla.PERMITIDA)).permitida()).isTrue();
        assertThat(PoliticaDevolucion.evaluar(pedido("PREPARANDO")).permitida()).isFalse();
    }

    @Test
    @DisplayName("Pedido anterior a V305 (línea sin regla): usa la del producto; por defecto no permite")
    void lineaSinRegla() {
        Pedido p = pedido("EN_PREPARACION", (Regla) null);
        Producto producto = new Producto();
        p.getItems().get(0).setProducto(producto);
        assertThat(PoliticaDevolucion.evaluar(p).motivo()).isEqualTo(Motivo.NEGOCIO_NO_PERMITE);
        producto.setDevolucionEnPreparacion(true);
        assertThat(PoliticaDevolucion.evaluar(p).permitida()).isTrue();
        producto.setEsPersonalizado(true);
        assertThat(PoliticaDevolucion.evaluar(p).motivo()).isEqualTo(Motivo.PERSONALIZADO_EN_ELABORACION);
    }

    @ParameterizedTest
    @EnumSource(Motivo.class)
    @DisplayName("Cada motivo tiene un texto para el cliente")
    void mensajes(Motivo motivo) {
        assertThat(PoliticaDevolucion.mensaje(motivo)).isNotBlank();
    }

    @Test
    @DisplayName("Formulario: omitido no cambia lo guardado y un personalizado nunca queda con el permiso")
    void formulario() {
        ProductoDtoMapper mapper = new ProductoDtoMapper(mock(InputSanitizer.class), mock(MarcaRepository.class));
        Producto p = new Producto();
        ProductoRequestDTO dto = new ProductoRequestDTO();
        dto.setDevolucionEnPreparacion(true);
        mapper.mapDtoToProducto(dto, p);
        assertThat(p.isDevolucionEnPreparacion()).isTrue();
        mapper.mapDtoToProducto(new ProductoRequestDTO(), p);
        assertThat(p.isDevolucionEnPreparacion()).isTrue();
        dto.setEsPersonalizado(true);
        dto.setModoPrecioPersonalizado("FIJO");
        mapper.mapDtoToProducto(dto, p);
        assertThat(p.isDevolucionEnPreparacion()).isFalse();
    }

    private static Pedido pedido(String estado, Regla... reglas) {
        Pedido p = new Pedido();
        p.setEstadoPedido(estado);
        List<PedidoItem> items = new ArrayList<>();
        for (Regla r : reglas) {
            PedidoItem i = new PedidoItem();
            i.setReglaDevolucion(r);
            items.add(i);
        }
        p.setItems(items);
        return p;
    }
}

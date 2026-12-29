package com.hotclick.service;

import com.hotclick.model.Producto;
import com.hotclick.model.PublicacionFacebook;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.repository.PublicacionFacebookRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Tanda FB con una transacción por producto: un producto con datos que no caben
 * no hace perder el resto. También el recorte de columnas y los datos faltantes.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("PublicacionFacebookService — tanda tolerante a fallos por producto")
class PublicacionFacebookServiceTest {

    @Mock private PublicacionFacebookRepository pubRepo;
    @Mock private ProductoRepository productoRepo;
    @Mock private PlatformTransactionManager transactionManager;

    @InjectMocks private PublicacionFacebookService service;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "publicacionEnabled", true);
        when(pubRepo.findFirstByProducto_IdOrderByFechaCreacionDesc(any())).thenReturn(Optional.empty());
    }

    private static Producto producto(Long id, String titulo) {
        Producto p = new Producto();
        p.setId(id);
        p.setTituloProducto(titulo);
        p.setPrecioVenta(10000);
        p.setCondicion("NUEVO");
        return p;
    }

    private void tandaDeTres(Producto enMedio) {
        List<Producto> tanda = List.of(producto(1L, "Uno"), enMedio, producto(3L, "Tres"));
        when(productoRepo.findActivosSinPublicacion(any())).thenReturn(tanda);
        when(productoRepo.findById(any())).thenAnswer(inv -> Optional.of(tanda.stream()
            .filter(p -> p.getId().equals(inv.getArgument(0)))
            .findFirst().orElseThrow()));
        when(pubRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    /** La publicación guardada de la tanda cuyo título FB coincide con el título del producto. */
    private PublicacionFacebook publicacionGuardada(String titulo) {
        ArgumentCaptor<PublicacionFacebook> captor = ArgumentCaptor.forClass(PublicacionFacebook.class);
        verify(pubRepo, atLeastOnce()).save(captor.capture());
        return captor.getAllValues().stream()
            .filter(v -> titulo.equals(v.getTituloFb()))
            .findFirst().orElseThrow();
    }

    @Test
    @DisplayName("Tanda con un fallo en el producto 2: el 1 y el 3 quedan guardados")
    void tandaConUnFallo_guardaElResto() {
        Producto roto = producto(2L, "SeRompe");
        tandaDeTres(roto);
        List<PublicacionFacebook> guardadas = new ArrayList<>();
        when(pubRepo.save(any())).thenAnswer(inv -> {
            PublicacionFacebook pub = inv.getArgument(0);
            if ("SeRompe".equals(pub.getTituloFb())) throw new IllegalStateException("columna muy larga");
            guardadas.add(pub);
            return pub;
        });

        service.generarParaProductosNuevos();

        assertThat(guardadas).extracting(PublicacionFacebook::getTituloFb)
            .containsExactly("Uno", "Tres");
    }

    @Test
    @DisplayName("Una transacción por producto con propagación REQUIRES_NEW")
    void unaTransaccionPorProducto() {
        tandaDeTres(producto(2L, "Dos"));

        service.generarParaProductosNuevos();

        ArgumentCaptor<TransactionDefinition> definicion = ArgumentCaptor.forClass(TransactionDefinition.class);
        verify(transactionManager, times(3)).getTransaction(definicion.capture());
        assertThat(definicion.getAllValues()).allSatisfy(d ->
            assertThat(d.getPropagationBehavior()).isEqualTo(TransactionDefinition.PROPAGATION_REQUIRES_NEW));
    }

    @Test
    @DisplayName("Generación apagada: no consulta productos ni abre transacciones")
    void generacionApagada_noHaceNada() {
        ReflectionTestUtils.setField(service, "publicacionEnabled", false);

        service.generarParaProductosNuevos();

        verifyNoInteractions(productoRepo, pubRepo, transactionManager);
    }

    @Test
    @DisplayName("Título de 261 puntos de código: recortado a 255 sin partir el emoji")
    void tituloLargo_seRecortaSinPartirEmoji() {
        String titulo = "a".repeat(250) + "😀" + "b".repeat(10);
        tandaDeTres(producto(2L, titulo));

        service.generarParaProductosNuevos();

        ArgumentCaptor<PublicacionFacebook> captor = ArgumentCaptor.forClass(PublicacionFacebook.class);
        verify(pubRepo, times(3)).save(captor.capture());
        String tituloFb = captor.getAllValues().stream()
            .map(PublicacionFacebook::getTituloFb)
            .filter(t -> t.contains("😀"))
            .findFirst().orElseThrow();
        assertThat(tituloFb.codePointCount(0, tituloFb.length())).isEqualTo(255);
        assertThat(tituloFb).contains("😀")
            .endsWith("bbbb") // el corte dejó 4 'b', no las 10
            .doesNotContain("bbbbb");
    }

    @Test
    @DisplayName("Producto sin precio: la línea se omite y no aparece «null»")
    void sinPrecio_omiteLaLinea() {
        Producto sinPrecio = producto(2L, "Sin precio");
        sinPrecio.setPrecioVenta(null);
        tandaDeTres(sinPrecio);

        service.generarParaProductosNuevos();

        PublicacionFacebook guardada = publicacionGuardada("Sin precio");
        assertThat(guardada.getPrecioPublicar()).isNull();
        assertThat(guardada.getTextoFb())
            .doesNotContain("Precio")
            .doesNotContain("null");
    }

    @Test
    @DisplayName("Producto sin stock (stockActual nulo): la línea se omite sin error")
    void sinStock_omiteLaLinea() {
        Producto sinStock = producto(2L, "Sin stock");
        sinStock.setStockActual(null);
        tandaDeTres(sinStock);

        service.generarParaProductosNuevos();

        assertThat(publicacionGuardada("Sin stock").getTextoFb()).doesNotContain("Stock disponible");
    }

    @Test
    @DisplayName("Producto sin categoría: usa «Electrónica» por defecto sin error")
    void sinCategoria_usaDefault() {
        Producto sinCategoria = producto(2L, "Sin categoría");
        sinCategoria.setCategoria(null);
        tandaDeTres(sinCategoria);

        service.generarParaProductosNuevos();

        assertThat(publicacionGuardada("Sin categoría").getCategoriaFb()).isEqualTo("Electrónica");
    }
}

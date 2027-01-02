package com.hotclick.service.customermemory;

import com.hotclick.model.Categoria;
import com.hotclick.model.Marca;
import com.hotclick.repository.CategoriaRepository;
import com.hotclick.repository.MarcaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(MockitoExtension.class)
class CustomerMemoryGustosTest {

    @Mock private CustomerMemoryService memoryService;
    @Mock private CategoriaRepository categoriaRepository;
    @Mock private MarcaRepository marcaRepository;

    private CustomerMemoryAffinityService service;

    @BeforeEach
    void setUp() {
        service = new CustomerMemoryAffinityService(memoryService, categoriaRepository, marcaRepository);
    }

    private Categoria cat(long id, String nombre) {
        Categoria c = new Categoria();
        c.setId(id);
        c.setNombreCategoria(nombre);
        return c;
    }

    private Marca marca(long id, String nombre) {
        Marca m = new Marca();
        m.setId(id);
        m.setNombreMarca(nombre);
        return m;
    }

    @Test
    void carteraNoDebeDarArte() {
        List<Categoria> categorias = List.of(
            cat(1L, "Arte"),
            cat(2L, "Carteras y bolsos")
        );
        assertThat(service.matchCategoriaVisible("cartera", categorias)).isEqualTo(2L);
    }

    @Test
    void tecnologiaSinTildeEncuentraTecnologia() {
        List<Categoria> categorias = List.of(cat(10L, "Tecnología"));
        assertThat(service.matchCategoriaVisible("tecnologia", categorias)).isEqualTo(10L);
        assertThat(service.matchCategoriaVisible("tecnologías", categorias)).isEqualTo(10L);
    }

    @Test
    void igualdadExactaGanaSobreParcial() {
        List<Categoria> categorias = List.of(
            cat(1L, "Ropa deportiva"),
            cat(2L, "Deportes")
        );
        assertThat(service.matchCategoriaVisible("deportes", categorias)).isEqualTo(2L);
        assertThat(service.matchCategoriaVisible("ropa deportiva", categorias)).isEqualTo(1L);
    }

    @Test
    void palabraRepetidaNoCuentaComoIgualdadExacta() {
        assertThat(CustomerMemoryAffinityService.words("ropa ropa")).containsExactly("ropa");
        List<Categoria> categorias = List.of(
            cat(1L, "Ropa deportiva"),
            cat(2L, "Ropa")
        );
        assertThat(service.matchCategoriaVisible("ropa ropa", categorias)).isEqualTo(2L);
    }

    @Test
    void signosSueltosNoSonPalabra() {
        assertThat(CustomerMemoryAffinityService.words("Hogar & Cocina - 2")).containsExactly("hogar", "cocina", "2");
        List<Categoria> categorias = List.of(cat(1L, "Moda & Belleza"), cat(2L, "Hogar"));
        assertThat(service.matchCategoriaVisible("ropa & hogar", categorias)).isEqualTo(2L);
    }

    @Test
    void marcaDeDosLetras() {
        List<Marca> marcas = List.of(
            marca(1L, "H&M"),
            marca(2L, "HP")
        );
        assertThat(service.matchMarcaVisible("hp", marcas)).isEqualTo(2L);
        assertThat(service.matchMarcaVisible("HP", marcas)).isEqualTo(2L);
    }

    @Test
    void marcaExactaGanaSobreContenida() {
        List<Marca> marcas = List.of(
            marca(1L, "Nike"),
            marca(2L, "Nike Sportswear")
        );
        assertThat(service.matchMarcaVisible("Nike", marcas)).isEqualTo(1L);
    }

    @Test
    void palabrasDeEnlaceSeIgnoran() {
        List<Categoria> categorias = List.of(cat(3L, "Ropa para mujer"));
        assertThat(service.matchCategoriaVisible("ropa de mujer", categorias)).isEqualTo(3L);
    }

    @Test
    void masPalabrasCompartidasGanaYElEmpateConservaLaPrimera() {
        List<Categoria> categorias = List.of(
            cat(1L, "Zapatos formales"),
            cat(2L, "Zapatos deportivos hombre"),
            cat(3L, "Zapatos de vestir")
        );
        assertThat(service.matchCategoriaVisible("zapatos deportivos", categorias)).isEqualTo(2L);
        assertThat(service.matchCategoriaVisible("zapatos", categorias)).isEqualTo(1L);
    }

    @Test
    void nulosYVaciosSeSaltan() {
        assertThat(service.matchCategoriaVisible(null, List.of(cat(1L, "Arte")))).isNull();
        assertThat(service.matchCategoriaVisible("  ", List.of(cat(1L, "Arte")))).isNull();
        assertThat(service.matchCategoriaVisible("arte", new ArrayList<Categoria>())).isNull();
        assertThat(service.matchCategoriaVisible("arte", java.util.Arrays.asList(null, cat(1L, "Arte")))).isEqualTo(1L);
    }

    @Test
    void mergeListConservaLosMasRecientes() {
        List<String> base = List.of("g1", "g2", "g3", "g4", "g5", "g6", "g7", "g8", "g9", "g10");
        List<String> merged = CustomerMemoryHelpers.mergeList(base, List.of("g11"), 10);
        assertThat(merged).hasSize(10);
        assertThat(merged).startsWith("g2").endsWith("g11");
        assertThat(merged).doesNotContain("g1");
    }

    @Test
    void mergeListRepetidoPasaAlFinalSinDuplicar() {
        List<String> base = List.of("g1", "g2", "g3");
        List<String> merged = CustomerMemoryHelpers.mergeList(base, List.of("G1"), 10);
        assertThat(merged).containsExactly("g2", "g3", "G1");

        List<String> conTilde = CustomerMemoryHelpers.mergeList(base, List.of("tecnología"), 10);
        List<String> otra = CustomerMemoryHelpers.mergeList(conTilde, List.of("tecnologia"), 10);
        assertThat(otra).containsExactly("g1", "g2", "g3", "tecnologia");
    }

    @Test
    void mergeListToleraNulos() {
        assertThat(CustomerMemoryHelpers.mergeList(null, null, 10)).isEmpty();
        assertThat(CustomerMemoryHelpers.mergeList(null, java.util.Arrays.asList("a", null, " "), 10))
            .containsExactly("a");
    }

}

package com.hotclick.service;

import com.hotclick.controller.storefront.StorefrontInfoMapper;
import com.hotclick.model.Empresa;
import com.hotclick.repository.BodegaRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.SancionPlataformaRepository;
import com.hotclick.service.contacto.ContactoPublicoService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("[NEGOCIO] Estilo de la tienda: lista cerrada de 8 valores más vacío")
class EstiloTiendaTest {

    @Mock EmpresaRepository empresaRepository;
    @Mock SupabaseStorageService supabaseStorageService;
    @Mock TotpSecretEncryptionService encryptionService;
    @Mock ImageModerationService imageModerationService;
    @Mock SancionPlataformaRepository sancionRepo;
    @Mock AuditoriaAdminRegistroService auditoria;

    @InjectMocks EmpresaPerfilService service;

    @ParameterizedTest(name = "«{0}» es un estilo válido")
    @ValueSource(strings = {"panaderia", "cafe", "casero", "moda", "casa", "mano", "tecnologia", "natural"})
    @DisplayName("acepta cada uno de los 8 estilos")
    void aceptaLosOchoEstilos(String estilo) {
        assertThat(EstiloTienda.normalizar(estilo)).isEqualTo(estilo);
        assertThat(EstiloTienda.VALORES).hasSize(8);
    }

    @Test
    @DisplayName("acepta mayúsculas y espacios, y los guarda en minúscula")
    void normalizaMayusculasYEspacios() {
        assertThat(EstiloTienda.normalizar("  Panaderia ")).isEqualTo("panaderia");
    }

    @Test
    @DisplayName("vacío, en blanco o nulo significa «sin estilo propio»")
    void vacioEsSinEstilo() {
        assertThat(EstiloTienda.normalizar("")).isNull();
        assertThat(EstiloTienda.normalizar("   ")).isNull();
        assertThat(EstiloTienda.normalizar(null)).isNull();
    }

    @ParameterizedTest(name = "«{0}» se rechaza")
    @ValueSource(strings = {"neon", "<script>", "panadería", "cafe;drop", "tecno"})
    @DisplayName("cualquier otro valor se rechaza (el controlador responde 400)")
    void rechazaValoresFueraDeLaLista(String estilo) {
        assertThatThrownBy(() -> EstiloTienda.normalizar(estilo))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("estilo de la tienda");
    }

    @Test
    @DisplayName("el vendedor guarda su estilo en los datos del negocio y vuelve en la respuesta")
    void vendedorGuardaSuEstilo() {
        Empresa e = new Empresa();
        e.setId(1L);
        org.mockito.Mockito.lenient().when(empresaRepository.findById(1L)).thenReturn(Optional.of(e));
        org.mockito.Mockito.lenient().when(empresaRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(e));
        when(empresaRepository.save(any(Empresa.class))).thenAnswer(inv -> inv.getArgument(0));

        Map<String, String> body = new LinkedHashMap<>();
        body.put("estiloTienda", "casero");
        Map<String, Object> out = service.update(1L, body);

        assertThat(e.getEstiloTienda()).isEqualTo("casero");
        assertThat(out.get("estiloTienda")).isEqualTo("casero");
    }

    @Test
    @DisplayName("un estilo inválido no se guarda")
    void estiloInvalidoNoSeGuarda() {
        Empresa e = new Empresa();
        e.setId(1L);
        e.setEstiloTienda("moda");
        org.mockito.Mockito.lenient().when(empresaRepository.findById(1L)).thenReturn(Optional.of(e));
        org.mockito.Mockito.lenient().when(empresaRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(e));

        Map<String, String> body = new LinkedHashMap<>();
        body.put("estiloTienda", "neon");

        assertThatThrownBy(() -> service.update(1L, body)).isInstanceOf(IllegalArgumentException.class);
        verify(empresaRepository, never()).save(any(Empresa.class));
    }

    @Test
    @DisplayName("enviar el estilo vacío lo borra y la tienda vuelve a deducirlo de la categoría")
    void estiloVacioLoBorra() {
        Empresa e = new Empresa();
        e.setId(1L);
        e.setEstiloTienda("moda");
        org.mockito.Mockito.lenient().when(empresaRepository.findById(1L)).thenReturn(Optional.of(e));
        org.mockito.Mockito.lenient().when(empresaRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(e));
        when(empresaRepository.save(any(Empresa.class))).thenAnswer(inv -> inv.getArgument(0));

        Map<String, String> body = new LinkedHashMap<>();
        body.put("estiloTienda", "");
        service.update(1L, body);

        assertThat(e.getEstiloTienda()).isNull();
    }

    @Test
    @DisplayName("la respuesta pública de la tienda trae el estilo (vacío si no eligió)")
    void respuestaPublicaTraeElEstilo() {
        EmpresaRepository repo = mock(EmpresaRepository.class);
        when(repo.findNombrePlanEfectivo(anyLong())).thenReturn(Optional.of("EMPRENDEDOR"));
        BodegaRepository bodegaRepo = mock(BodegaRepository.class);
        when(bodegaRepo.findByEmpresaIdAndEstado(anyLong(), any())).thenReturn(List.of());
        StorefrontInfoMapper mapper = new StorefrontInfoMapper(bodegaRepo, new ContactoPublicoService(repo));

        Empresa con = new Empresa();
        con.setId(5L);
        con.setNombreComercial("La Espiga");
        con.setEstiloTienda("panaderia");
        Empresa sin = new Empresa();
        sin.setId(6L);
        sin.setNombreComercial("Sin estilo");

        assertThat(mapper.info(con).get("estiloTienda")).isEqualTo("panaderia");
        assertThat(mapper.info(sin).get("estiloTienda")).isEqualTo("");
    }
}

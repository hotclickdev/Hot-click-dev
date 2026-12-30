package com.hotclick.service.d105;

import com.hotclick.dto.CompraD105Resumen;
import com.hotclick.model.CompraD105;
import com.hotclick.model.Usuario;
import com.hotclick.repository.CompraD105Repository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.service.SupabaseStorageService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("Carga de compra D-105 sin transacción activa durante la subida")
class CompraD105CargaSinTransaccionTest {

    private final CompraXmlD105Parser parser = new CompraXmlD105Parser();
    private final CompraD105Repository repository = mock(CompraD105Repository.class);
    private final UsuarioRepository usuarioRepository = mock(UsuarioRepository.class);
    private final SupabaseStorageService storage = mock(SupabaseStorageService.class);
    private final MultipartFile foto = mock(MultipartFile.class);

    private final CompraD105Service service = new CompraD105Service(
        parser, repository, usuarioRepository, storage);

    private static byte[] xml() throws Exception {
        return Files.readAllBytes(
            Paths.get(CompraXmlD105ParserTest.class.getResource("/hacienda/d105/factura-compra.xml").toURI()));
    }

    @Test
    @DisplayName("cargar no lleva @Transactional para no ocupar la conexión al subir")
    void cargarNoLlevaTransaccion() throws Exception {
        assertThat(CompraD105Service.class
            .getMethod("cargar", byte[].class, MultipartFile.class, Long.class)
            .isAnnotationPresent(Transactional.class)).isFalse();
    }

    @Test
    @DisplayName("duplicado no sube nada")
    void duplicadoNoSubeNada() throws Exception {
        when(repository.existsByClaveNumerica(anyString())).thenReturn(true);

        assertThatThrownBy(() -> service.cargar(xml(), foto, null))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("Este comprobante ya fue cargado");

        verifyNoInteractions(storage);
        verify(repository, never()).save(any(CompraD105.class));
    }

    @Test
    @DisplayName("carga correcta sube foto y xml y luego guarda con usuarioCarga")
    void cargaCorrectaSubeYGuarda() throws Exception {
        byte[] xml = xml();
        String clave = parser.parsear(xml).claveNumerica();
        when(repository.existsByClaveNumerica(clave)).thenReturn(false);
        when(foto.isEmpty()).thenReturn(false);
        when(foto.getOriginalFilename()).thenReturn("foto.png");
        when(storage.subirImagenPrivada(eq(foto), eq("d105/" + clave + "-foto.png")))
            .thenReturn("d105/" + clave + "-foto.png");
        when(storage.subirXmlPrivado(eq(xml), eq("d105/" + clave + ".xml")))
            .thenReturn("d105/" + clave + ".xml");
        Usuario referencia = new Usuario();
        when(usuarioRepository.getReferenceById(7L)).thenReturn(referencia);
        when(repository.save(any(CompraD105.class)))
            .thenAnswer(inv -> inv.getArgument(0, CompraD105.class));

        CompraD105Resumen resumen = service.cargar(xml, foto, 7L);

        InOrder orden = inOrder(storage, repository);
        ArgumentCaptor<CompraD105> captor = ArgumentCaptor.forClass(CompraD105.class);
        orden.verify(storage).subirImagenPrivada(foto, "d105/" + clave + "-foto.png");
        orden.verify(storage).subirXmlPrivado(xml, "d105/" + clave + ".xml");
        orden.verify(repository).save(captor.capture());
        CompraD105 guardada = captor.getValue();
        assertThat(guardada.getUsuarioCarga()).isSameAs(referencia);
        assertThat(guardada.getXmlPath()).isEqualTo("d105/" + clave + ".xml");
        assertThat(guardada.getFotoPath()).isEqualTo("d105/" + clave + "-foto.png");
        assertThat(resumen.claveNumerica()).isEqualTo(clave);
        assertThat(resumen.tieneFoto()).isTrue();
    }

    @Test
    @DisplayName("si la subida de la foto falla no se guarda")
    void falloSubidaFotoNoGuarda() throws Exception {
        when(repository.existsByClaveNumerica(anyString())).thenReturn(false);
        when(foto.isEmpty()).thenReturn(false);
        when(foto.getOriginalFilename()).thenReturn("foto.png");
        when(storage.subirImagenPrivada(any(MultipartFile.class), anyString()))
            .thenThrow(new IOException("bucket no disponible"));

        assertThatThrownBy(() -> service.cargar(xml(), foto, null)).isInstanceOf(IOException.class);

        verify(repository, never()).save(any(CompraD105.class));
    }

    @Test
    @DisplayName("si la subida del xml falla no se guarda")
    void falloSubidaXmlNoGuarda() throws Exception {
        when(repository.existsByClaveNumerica(anyString())).thenReturn(false);
        when(foto.isEmpty()).thenReturn(false);
        when(foto.getOriginalFilename()).thenReturn("foto.png");
        when(storage.subirImagenPrivada(any(MultipartFile.class), anyString()))
            .thenReturn("d105/foto.png");
        when(storage.subirXmlPrivado(any(byte[].class), anyString()))
            .thenThrow(new IllegalStateException("subida fallida"));

        assertThatThrownBy(() -> service.cargar(xml(), foto, null))
            .isInstanceOf(IllegalStateException.class);

        verify(repository, never()).save(any(CompraD105.class));
    }
}

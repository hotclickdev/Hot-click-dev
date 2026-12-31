package com.hotclick.service.catalogo;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Hallazgo 11: PDF con firma real, topes configurables y páginas publicadas solo al confirmar. */
@DisplayName("Hallazgo 11 | límites del import de PDF")
class PdfImportLimitesTest {

    @AfterEach
    void limpiar() {
        SecurityContextHolder.clearContext();
    }

    private static void comoUsuario(String nombre) {
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(nombre, null, List.of()));
    }

    private static MockMultipartFile archivo(String contentType, byte[] bytes) {
        return new MockMultipartFile("archivo", "c.pdf", contentType, bytes);
    }

    @Test
    @DisplayName("Content-Type pdf pero bytes de otra cosa → rechazado")
    void firmaFalsa() {
        CatalogoImportValidator v = new CatalogoImportValidator();
        byte[] html = "<html><script>x</script>".getBytes(StandardCharsets.US_ASCII);
        assertThatThrownBy(() -> v.validarPdf(archivo("application/pdf", html)))
            .hasMessage(CatalogoImportValidator.MSG_NO_ES_PDF);
        byte[] png = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A};
        assertThatThrownBy(() -> v.validarPdf(archivo("application/pdf", png)))
            .hasMessage(CatalogoImportValidator.MSG_NO_ES_PDF);
    }

    @Test
    @DisplayName("firma %PDF- y Content-Type pdf → aceptado; sin Content-Type pdf → rechazado")
    void firmaReal() {
        CatalogoImportValidator v = new CatalogoImportValidator();
        byte[] pdf = "%PDF-1.7\n...".getBytes(StandardCharsets.US_ASCII);
        v.validarPdf(archivo("application/pdf", pdf));
        assertThatThrownBy(() -> v.validarPdf(archivo("text/plain", pdf))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("tope de tamaño configurable")
    void topeTamano() {
        CatalogoImportValidator v = new CatalogoImportValidator();
        v.maxPdfMb = 1;
        byte[] grande = new byte[1024 * 1024 + 1];
        System.arraycopy("%PDF-".getBytes(StandardCharsets.US_ASCII), 0, grande, 0, 5);
        assertThatThrownBy(() -> v.validarPdf(archivo("application/pdf", grande)))
            .hasMessageContaining("1 MB");
    }

    @Test
    @DisplayName("tope de páginas")
    void topePaginas() {
        CatalogoPdfExtractor.verificarPaginas(100, 100);
        assertThatThrownBy(() -> CatalogoPdfExtractor.verificarPaginas(101, 100))
            .hasMessage(String.format(CatalogoPdfExtractor.MSG_DEMASIADAS_PAGINAS, 100));
    }

    @Test
    @DisplayName("la página no se publica al extraer; se publica una sola vez al confirmar, y solo para su dueño")
    void paginaSePublicaAlConfirmar() {
        PaginasPdfPendientes store = new PaginasPdfPendientes(Duration.ofMinutes(60), 10_000, Clock.systemUTC());
        AtomicInteger subidas = new AtomicInteger();
        comoUsuario("vendedor-a");
        String ref = store.guardar(new byte[]{1, 2, 3});
        assertThat(ref).startsWith(PaginasPdfPendientes.PREFIJO);
        assertThat(PaginasPdfPendientes.esReferencia(ref)).isTrue();
        assertThat(subidas.get()).isZero();

        comoUsuario("vendedor-b");
        assertThat(store.publicar(ref, b -> { subidas.incrementAndGet(); return "https://cdn.test/x.jpg"; })).isNull();
        assertThat(subidas.get()).isZero();

        comoUsuario("vendedor-a");
        assertThat(store.publicar(ref, b -> { subidas.incrementAndGet(); return "https://cdn.test/x.jpg"; }))
            .isEqualTo("https://cdn.test/x.jpg");
        // Segundo producto de la misma página: reusa la URL, no sube otra vez.
        assertThat(store.publicar(ref, b -> { subidas.incrementAndGet(); return "otra"; }))
            .isEqualTo("https://cdn.test/x.jpg");
        assertThat(subidas.get()).isEqualTo(1);
    }

    @Test
    @DisplayName("PDF escaneado: a Claude le llega la referencia opaca, no una URL pública; demasiadas páginas → rechazo")
    @SuppressWarnings("unchecked")
    void escaneadoUsaReferencia() throws Exception {
        comoUsuario("vendedor-a");
        byte[] pdf;
        try (org.apache.pdfbox.pdmodel.PDDocument doc = new org.apache.pdfbox.pdmodel.PDDocument()) {
            doc.addPage(new org.apache.pdfbox.pdmodel.PDPage(new org.apache.pdfbox.pdmodel.common.PDRectangle(200, 200)));
            doc.addPage(new org.apache.pdfbox.pdmodel.PDPage(new org.apache.pdfbox.pdmodel.common.PDRectangle(200, 200)));
            var out = new java.io.ByteArrayOutputStream();
            doc.save(out);
            pdf = out.toByteArray();
        }
        CatalogoClaudeClient claude = org.mockito.Mockito.mock(CatalogoClaudeClient.class);
        var producto = new com.hotclick.dto.ProductoExtraidoDto();
        producto.setNombreProducto("Algo");
        org.mockito.Mockito.when(claude.extraerConClaudeVision(org.mockito.ArgumentMatchers.anyList(), org.mockito.ArgumentMatchers.any())).thenReturn(List.of(producto));
        PaginasPdfPendientes store = new PaginasPdfPendientes(Duration.ofMinutes(60), 10_000_000, Clock.systemUTC());

        CatalogoPdfExtractor extractor = new CatalogoPdfExtractor(claude, store, 100, 32, 1);
        assertThat(extractor.extraerDePdf(archivo("application/pdf", pdf), 7L)).hasSize(1);

        var captor = org.mockito.ArgumentCaptor.forClass(List.class);
        org.mockito.Mockito.verify(claude).extraerConClaudeVision(captor.capture(), org.mockito.ArgumentMatchers.any());
        String textos = captor.getValue().toString();
        assertThat(textos).contains(PaginasPdfPendientes.PREFIJO).doesNotContain("https://");
        assertThat(store.cantidad()).isEqualTo(2);

        CatalogoPdfExtractor estricto = new CatalogoPdfExtractor(claude, store, 1, 32, 1);
        assertThatThrownBy(() -> estricto.extraerDePdf(archivo("application/pdf", pdf), 7L))
            .hasMessage(String.format(CatalogoPdfExtractor.MSG_DEMASIADAS_PAGINAS, 1));
    }

    @Test
    @DisplayName("sin sesión no se publica nada")
    void sinSesion() {
        PaginasPdfPendientes store = new PaginasPdfPendientes(Duration.ofMinutes(60), 10_000, Clock.systemUTC());
        String ref = store.guardar(new byte[]{1});
        assertThat(store.publicar(ref, b -> "url")).isNull();
    }

    @Test
    @DisplayName("las páginas vencen y el tope de memoria descarta las más viejas")
    void vencenYTope() {
        Instant[] ahora = {Instant.parse("2026-12-01T00:00:00Z")};
        Clock reloj = new Clock() {
            @Override public ZoneOffset getZone() { return ZoneOffset.UTC; }
            @Override public Clock withZone(java.time.ZoneId z) { return this; }
            @Override public Instant instant() { return ahora[0]; }
        };
        comoUsuario("vendedor-a");
        PaginasPdfPendientes store = new PaginasPdfPendientes(Duration.ofMinutes(10), 10, reloj);
        String vieja = store.guardar(new byte[6]);
        String nueva = store.guardar(new byte[6]);
        assertThat(store.cantidad()).isEqualTo(1);
        assertThat(store.publicar(vieja, b -> "url")).isNull();
        ahora[0] = ahora[0].plus(Duration.ofMinutes(11));
        assertThat(store.publicar(nueva, b -> "url")).isNull();
        assertThat(store.cantidad()).isZero();
    }
}

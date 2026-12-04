package com.hotclick.service.catalogo;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;


@Service
public class CatalogoImportValidator {

    static final String MSG_NO_ES_PDF = "El archivo debe ser un PDF.";
    private static final byte[] FIRMA_PDF = "%PDF-".getBytes(StandardCharsets.US_ASCII);

    /** Tope del PDF de catálogo (no puede pasar el límite multipart de 30 MB). */
    @Value("${hotclick.catalogo.pdf.max-mb:30}")
    long maxPdfMb = 30;

    /** P11-01: https, DNS resuelto y sin destinos internos (ver {@link UrlExternaSegura}). */
    public void validarUrl(String rawUrl) {
        UrlExternaSegura.validar(rawUrl);
    }

    public void validarPdf(MultipartFile archivo) {
        if (archivo == null || archivo.isEmpty()) {
            throw new IllegalArgumentException("Seleccioná un archivo PDF.");
        }
        if (archivo.getSize() > maxPdfMb * 1024 * 1024) {
            throw new IllegalArgumentException("El PDF no puede superar " + maxPdfMb + " MB.");
        }
        String ct = archivo.getContentType();
        if (ct == null || !ct.contains("pdf") || !empiezaComoPdf(archivo)) {
            throw new IllegalArgumentException(MSG_NO_ES_PDF);
        }
    }

    /** Hallazgo 11: el Content-Type lo pone el cliente; se exige la firma real {@code %PDF-} al inicio. */
    static boolean empiezaComoPdf(MultipartFile archivo) {
        try (InputStream in = archivo.getInputStream()) {
            byte[] inicio = in.readNBytes(FIRMA_PDF.length);
            return Arrays.equals(inicio, FIRMA_PDF);
        } catch (IOException e) {
            return false;
        }
    }

    public void validarCsv(MultipartFile archivo) {
        if (archivo == null || archivo.isEmpty()) {
            throw new IllegalArgumentException("Seleccioná un archivo CSV.");
        }
        if (archivo.getSize() > 5 * 1024 * 1024) {
            throw new IllegalArgumentException("El CSV no puede superar 5 MB.");
        }
    }
}

package com.hotclick.integration;

import com.hotclick.model.Empresa;
import com.hotclick.model.Rol;
import com.hotclick.model.Usuario;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.service.ExtraccionService;
import com.hotclick.service.GoogleVisionService;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.time.LocalDateTime;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Las rutas de extracción gastan cupo antes de llamar a la IA. Sin IA ni red: extracción y Vision simulados.
 * El camino con cupo mensual se prueba en CupoIaHerramientasTest (su SQL es de PostgreSQL, no corre en H2).
 */
@DisplayName("Cupo de IA en /api/extraccion")
@TestPropertySource(properties = {"hotclick.ia.extraccion.tope-diario=2", "anthropic.api-key="})
class IaCupoHerramientasHttpTest extends BaseIntegrationTest {

    @Autowired private EmpresaRepository empresaRepository;
    @MockitoBean private ExtraccionService extraccionService;
    @MockitoBean private GoogleVisionService visionService;

    @AfterEach
    void limpiar() {
        usuarioRepository.findAll().stream().filter(u -> u.getEmpresa() != null)
            .forEach(u -> { u.setEmpresa(null); usuarioRepository.save(u); });
        empresaRepository.deleteAll();
    }

    @Test
    void planSinConsultasNoLlegaALaIa() throws Exception {
        String token = duenoDe("ia-cupo-gratis", "FREE");

        mockMvc.perform(multipart("/api/extraccion/detalles-producto").file(foto("imagenes"))
                .header("Authorization", token))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.error").value("LIMIT_REACHED"));
        mockMvc.perform(multipart("/api/extraccion/analizar").file(foto("imagen"))
                .header("Authorization", token))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.error").value("LIMIT_REACHED"));

        verifyNoInteractions(extraccionService);
    }

    @Test
    void vendedorSinNegocioNoGastaIa() throws Exception {
        Rol rol = obtenerOCrearRol(Constants.ROL_EMPRENDEDOR, 5);
        Usuario suelto = crearUsuario("ia-sin-negocio@test.cr", "Sin negocio", rol);

        mockMvc.perform(multipart("/api/extraccion/analizar").file(foto("imagen"))
                .header("Authorization", tokenPara(suelto, Constants.ROL_EMPRENDEDOR)))
            .andExpect(status().isForbidden());

        verifyNoInteractions(extraccionService);
    }

    @Test
    void elTopeDiarioCortaTambienAlAdmin() throws Exception {
        when(extraccionService.extraerDetallesProducto(any(), any(), any()))
            .thenReturn(new ExtraccionService.DetallesProducto());

        for (int i = 0; i < 2; i++) {
            mockMvc.perform(multipart("/api/extraccion/detalles-producto").file(foto("imagenes"))
                    .header("Authorization", adminToken))
                .andExpect(status().isOk());
        }
        mockMvc.perform(multipart("/api/extraccion/detalles-producto").file(foto("imagenes"))
                .header("Authorization", adminToken))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.error").value("LIMIT_REACHED"));

        verify(extraccionService, times(2)).extraerDetallesProducto(any(), any(), any());
    }

    private String duenoDe(String slug, String planSaas) {
        Empresa e = new Empresa();
        e.setNombreEmpresa(slug);
        e.setSlug(slug);
        e.setCorreoEmpresa(slug + "@test.cr");
        e.setEstadoEmpresa("ACTIVO");
        e.setPlanSaas(planSaas);
        e.setFechaRegistro(LocalDateTime.now());
        e = empresaRepository.saveAndFlush(e);
        Rol rol = obtenerOCrearRol(Constants.ROL_EMPRENDEDOR, 5);
        Usuario dueno = crearUsuario(slug + "-dueno@test.cr", "Dueño", rol);
        dueno.setEmpresa(e);
        usuarioRepository.saveAndFlush(dueno);
        return tokenPara(dueno, Constants.ROL_EMPRENDEDOR);
    }

    private static MockMultipartFile foto(String parte) throws Exception {
        var out = new ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new BufferedImage(20, 20, BufferedImage.TYPE_INT_RGB), "jpg", out);
        return new MockMultipartFile(parte, "f.jpg", "image/jpeg", out.toByteArray());
    }
}

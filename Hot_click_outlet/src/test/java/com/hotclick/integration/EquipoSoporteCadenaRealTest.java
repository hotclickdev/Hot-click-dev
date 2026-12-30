package com.hotclick.integration;

import com.hotclick.model.Empresa;
import com.hotclick.model.MiembroEmpresa;
import com.hotclick.model.Usuario;
import com.hotclick.repository.AuditoriaAdminRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.service.TwoFactorService;
import com.hotclick.utils.Constants;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDateTime;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * D216 con la cadena real de seguridad (filtros + reglas + controlador) contra la ruta real
 * {@code POST /api/empresa/equipo/soporte}: tres tokens, tres resultados.
 * Solo el segundo factor se simula (el código TOTP no se puede generar aquí).
 */
@DisplayName("[D216] POST /api/empresa/equipo/soporte — cadena real con tres tokens")
class EquipoSoporteCadenaRealTest extends BaseIntegrationTest {

    private static final String RUTA = "/api/empresa/equipo/soporte";
    private static final String CUERPO = "{\"nombre\":\"Luis Mora\",\"correo\":\"luis-soporte@ejemplo.cr\",\"codigo2fa\":\"123456\"}";

    @MockitoBean private TwoFactorService twoFactorService;
    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private AuditoriaAdminRepository auditoriaAdminRepository;

    private Empresa empresa;
    private String tokenPropietario;
    private String tokenSoporteLectura;

    @BeforeEach
    void setUp() {
        Empresa e = new Empresa();
        e.setNombreEmpresa("Soporte Equipo");
        e.setSlug("soporte-equipo");
        e.setCorreoEmpresa("soporte-equipo@test.cr");
        e.setEstadoEmpresa("ACTIVO");
        e.setFechaRegistro(LocalDateTime.now());
        empresa = empresaRepository.saveAndFlush(e);

        Usuario dueno = crearUsuario("dueno-equipo@hotclick.cr", "Dueno Equipo", obtenerOCrearRol(Constants.ROL_EMPRENDEDOR, 5));
        miembroEmpresaRepository.saveAndFlush(new MiembroEmpresa(dueno, empresa, "PROPIETARIO"));
        tokenPropietario = "Bearer " + jwtUtil.generateToken(dueno.getCorreo(), dueno.getId(), Constants.ROL_EMPRENDEDOR);

        adminUser.setTwoFactorEnabled(true);
        adminUser.setTwoFactorMethods(Constants.METODO_2FA_TOTP);
        usuarioRepository.saveAndFlush(adminUser);
        when(twoFactorService.verifyCodeWithReplayProtection(any(), any())).thenReturn(true);

        tokenSoporteLectura = "Bearer " + jwtUtil.generateImpersonationToken(adminUser.getCorreo(), adminUser.getId(),
            Constants.ROL_EMPRENDEDOR, empresa.getId(), empresa.getSlug(), adminUser.getId(), adminUser.getCorreo());
    }

    @AfterEach
    void tearDown() {
        miembroEmpresaRepository.deleteAll();
        auditoriaAdminRepository.deleteAll();
        empresaRepository.deleteAll();
    }

    @Test
    @DisplayName("propietario normal: 403 (la ruta es solo de soporte)")
    void propietarioNormal() throws Exception {
        invitar(tokenPropietario).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("soporte en solo lectura: 403")
    void soporteLectura() throws Exception {
        invitar(tokenSoporteLectura).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("soporte en escritura con motivo, admin real y 2FA: 200 y queda auditoría de intento y de resultado")
    void soporteEscritura() throws Exception {
        String body = mockMvc.perform(post("/api/impersonacion/" + empresa.getId() + "/escritura")
                .header("Authorization", tokenSoporteLectura).contentType(MediaType.APPLICATION_JSON)
                .content("{\"motivo\":\"Ticket 789: el dueno no puede agregar a su empleado\"}"))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String tokenEscritura = "Bearer " + JsonPath.read(body, "$.data.accessToken");

        invitar(tokenEscritura).andExpect(status().isOk());

        org.assertj.core.api.Assertions.assertThat(auditoriaAdminRepository.findAll())
            .extracting(a -> a.getAccion()).contains("SOPORTE_INVITA_MIEMBRO", "SOPORTE_INVITA_RESULTADO");
    }

    private ResultActions invitar(String token) throws Exception {
        return mockMvc.perform(post(RUTA).header("Authorization", token)
            .contentType(MediaType.APPLICATION_JSON).content(CUERPO));
    }
}

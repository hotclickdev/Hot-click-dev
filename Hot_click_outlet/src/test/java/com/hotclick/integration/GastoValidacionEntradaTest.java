package com.hotclick.integration;

import com.hotclick.dto.GastoRequest;
import com.hotclick.model.Empresa;
import com.hotclick.model.Gasto;
import com.hotclick.model.Rol;
import com.hotclick.model.Usuario;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.GastoRepository;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Entrada de {@code /api/gastos}: el monto es un entero mayor que cero y con tope, el comprobante solo puede ser una
 * dirección https de tamaño acotado, y lo que no cabe en la base se rechaza con 400 y un mensaje genérico (antes
 * un monto con letras o una dirección de 600 caracteres terminaban en 500, y un monto de 0 o negativo se guardaba).
 */
@DisplayName("[SEGURIDAD] Gastos: validación de entrada (monto, comprobante, tamaños) y campos de más")
class GastoValidacionEntradaTest extends BaseIntegrationTest {

    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private GastoRepository   gastoRepository;

    private Empresa empresa;
    private Empresa otraEmpresa;
    private Usuario dueno;
    private String  token;
    private Gasto   existente;

    @BeforeEach
    void setUp() {
        Rol rolEmp = obtenerOCrearRol(Constants.ROL_EMPRENDEDOR, 5);
        empresa = crearEmpresa("Gasto Valida");
        otraEmpresa = crearEmpresa("Gasto Otra");
        dueno = crearUsuario("gasto-valida@test.cr", "Duena", rolEmp);
        dueno.setEmpresa(empresa);
        dueno = usuarioRepository.saveAndFlush(dueno);
        token = "Bearer " + jwtUtil.generateToken(
            dueno.getCorreo(), dueno.getId(), Constants.ROL_EMPRENDEDOR, empresa.getId(), empresa.getSlug());

        Gasto g = new Gasto();
        g.setConcepto("Original");
        g.setMonto(5000);
        g.setNotas("nota original");
        g.setComprobanteUrl("https://archivos.example/original.pdf");
        g.setEmpresa(empresa);
        existente = gastoRepository.saveAndFlush(g);
    }

    @AfterEach
    void tearDown() {
        gastoRepository.deleteAll();
        usuarioRepository.findAll().stream()
            .filter(u -> u.getEmpresa() != null)
            .forEach(u -> { u.setEmpresa(null); usuarioRepository.save(u); });
        empresaRepository.deleteAll();
    }

    // ── Monto ─────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("POST con monto 0, negativo, sin monto, con letras o sobre el tope → 400 y no se guarda nada")
    void crear_montoInvalido_400() throws Exception {
        long antes = gastoRepository.count();
        String[] montos = {
            "\"monto\":0", "\"monto\":-1", "\"monto\":-90000", "\"monto\":" + (GastoRequest.MONTO_MAXIMO + 1),
            "\"monto\":99999999999", "\"monto\":\"abc\"", "\"monto\":{}", "\"monto\":null", "\"otro\":1"};
        for (String monto : montos) {
            MvcResult r = mockMvc.perform(post("/api/gastos").header("Authorization", token)
                    .contentType(MediaType.APPLICATION_JSON).content("{\"concepto\":\"Prueba\"," + monto + "}"))
                .andExpect(status().isBadRequest())
                .andReturn();
            sinDetallesTecnicos(r.getResponse().getContentAsString());
        }
        assertThat(gastoRepository.count()).isEqualTo(antes);
    }

    @Test
    @DisplayName("POST con el monto justo en el tope y con 1 colón → 200")
    void crear_montoEnLosLimites_200() throws Exception {
        for (int monto : new int[] {1, GastoRequest.MONTO_MAXIMO}) {
            mockMvc.perform(post("/api/gastos").header("Authorization", token)
                    .contentType(MediaType.APPLICATION_JSON).content("{\"concepto\":\"Limite\",\"monto\":" + monto + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.monto").value(monto));
        }
    }

    @Test
    @DisplayName("PUT con monto 0, negativo o sobre el tope → 400 y el gasto no cambia")
    void actualizar_montoInvalido_400() throws Exception {
        for (String monto : new String[] {"0", "-5", String.valueOf(GastoRequest.MONTO_MAXIMO + 1), "\"abc\""}) {
            mockMvc.perform(put("/api/gastos/" + existente.getId()).header("Authorization", token)
                    .contentType(MediaType.APPLICATION_JSON).content("{\"monto\":" + monto + "}"))
                .andExpect(status().isBadRequest());
        }
        assertThat(gastoRepository.findById(existente.getId())).get()
            .extracting(Gasto::getMonto).isEqualTo(5000);
    }

    // ── Comprobante ───────────────────────────────────────────────────────────

    @Test
    @DisplayName("POST con comprobante que no es https, sin servidor, con credenciales, con espacios o muy largo → 400")
    void crear_comprobanteInvalido_400() throws Exception {
        long antes = gastoRepository.count();
        String larga = "https://archivos.example/" + "a".repeat(500);
        String[] urls = {
            "http://archivos.example/c.pdf", "javascript:alert(1)", "data:text/html;base64,PHNjcmlwdD4=",
            "ftp://archivos.example/c.pdf", "file:///etc/passwd", "//archivos.example/c.pdf", "archivos.example/c.pdf",
            "https://", "https:///c.pdf", "https://usuario:clave@archivos.example/c.pdf", "https://archivos.example/ c.pdf",
            "https://archivos.example/c.pdf\r\nX: 1", larga};
        for (String url : urls) {
            MvcResult r = mockMvc.perform(post("/api/gastos").header("Authorization", token)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"concepto\":\"Prueba\",\"monto\":1000,\"comprobanteUrl\":\"" + escapar(url) + "\"}"))
                .andExpect(status().isBadRequest())
                .andReturn();
            sinDetallesTecnicos(r.getResponse().getContentAsString());
        }
        assertThat(gastoRepository.count()).isEqualTo(antes);
    }

    @Test
    @DisplayName("PUT con comprobante http:// o javascript: → 400 y el comprobante no cambia")
    void actualizar_comprobanteInvalido_400() throws Exception {
        for (String url : new String[] {"http://archivos.example/c.pdf", "javascript:alert(1)"}) {
            mockMvc.perform(put("/api/gastos/" + existente.getId()).header("Authorization", token)
                    .contentType(MediaType.APPLICATION_JSON).content("{\"comprobanteUrl\":\"" + url + "\"}"))
                .andExpect(status().isBadRequest());
        }
        assertThat(gastoRepository.findById(existente.getId())).get()
            .extracting(Gasto::getComprobanteUrl).isEqualTo("https://archivos.example/original.pdf");
    }

    @Test
    @DisplayName("Comprobante https válido se guarda; un texto vacío lo quita; sin el campo no cambia")
    void comprobanteValido_seGuardaYSeQuita() throws Exception {
        mockMvc.perform(post("/api/gastos").header("Authorization", token).contentType(MediaType.APPLICATION_JSON)
                .content("{\"concepto\":\"Con factura\",\"monto\":2500,\"comprobanteUrl\":\"https://archivos.example/f.pdf?x=1\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.comprobanteUrl").value("https://archivos.example/f.pdf?x=1"));

        mockMvc.perform(put("/api/gastos/" + existente.getId()).header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"concepto\":\"Solo concepto\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.comprobanteUrl").value("https://archivos.example/original.pdf"))
            .andExpect(jsonPath("$.data.notas").value("nota original"));

        mockMvc.perform(put("/api/gastos/" + existente.getId()).header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"comprobanteUrl\":\"\",\"notas\":\"  \"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.comprobanteUrl").doesNotExist())
            .andExpect(jsonPath("$.data.notas").doesNotExist());
        assertThat(gastoRepository.findById(existente.getId())).get()
            .satisfies(g -> {
                assertThat(g.getComprobanteUrl()).isNull();
                assertThat(g.getNotas()).isNull();
            });
    }

    @Test
    @DisplayName("Espacios Unicode en los extremos del comprobante: se guarda lo mismo que valida el validador")
    void comprobanteConEspaciosUnicode_seGuardaRecortado() throws Exception {
        mockMvc.perform(put("/api/gastos/" + existente.getId()).header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"comprobanteUrl\":\"\\u2003https://archivos.example/u.pdf\\u3000\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.comprobanteUrl").value("https://archivos.example/u.pdf"));
        assertThat(gastoRepository.findById(existente.getId())).get()
            .extracting(Gasto::getComprobanteUrl).isEqualTo("https://archivos.example/u.pdf");

        // Solo espacios Unicode es lo mismo que vacío: quita el comprobante.
        mockMvc.perform(put("/api/gastos/" + existente.getId()).header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"comprobanteUrl\":\"\\u2003\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.comprobanteUrl").doesNotExist());
    }

    // ── Tamaños y concepto ────────────────────────────────────────────────────

    @Test
    @DisplayName("Concepto vacío o ausente, o textos más largos que la columna → 400 (antes 500 o error de base)")
    void textosInvalidos_400() throws Exception {
        String[] cuerpos = {
            "{\"monto\":1000}", "{\"concepto\":\"   \",\"monto\":1000}", "{\"concepto\":{},\"monto\":1000}",
            "{\"concepto\":\"" + "c".repeat(201) + "\",\"monto\":1000}",
            "{\"concepto\":\"ok\",\"monto\":1000,\"categoria\":\"" + "k".repeat(51) + "\"}",
            "{\"concepto\":\"ok\",\"monto\":1000,\"notas\":\"" + "n".repeat(2001) + "\"}",
            "{\"concepto\":\"ok\",\"monto\":1000,\"fecha\":\"mañana\"}"};
        long antes = gastoRepository.count();
        for (String cuerpo : cuerpos) {
            MvcResult r = mockMvc.perform(post("/api/gastos").header("Authorization", token)
                    .contentType(MediaType.APPLICATION_JSON).content(cuerpo))
                .andExpect(status().isBadRequest())
                .andReturn();
            sinDetallesTecnicos(r.getResponse().getContentAsString());
        }
        assertThat(gastoRepository.count()).isEqualTo(antes);

        mockMvc.perform(put("/api/gastos/" + existente.getId()).header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"concepto\":\"  \"}"))
            .andExpect(status().isBadRequest());
        assertThat(gastoRepository.findById(existente.getId())).get()
            .extracting(Gasto::getConcepto).isEqualTo("Original");
    }

    @Test
    @DisplayName("Textos en el límite exacto de la columna → 200")
    void textosEnElLimite_200() throws Exception {
        mockMvc.perform(post("/api/gastos").header("Authorization", token).contentType(MediaType.APPLICATION_JSON)
                .content("{\"concepto\":\"" + "c".repeat(200) + "\",\"monto\":1000,\"categoria\":\"" + "k".repeat(50)
                    + "\",\"notas\":\"" + "n".repeat(2000) + "\"}"))
            .andExpect(status().isOk());
    }

    // ── Campos de más ─────────────────────────────────────────────────────────

    @Test
    @DisplayName("Un cuerpo con id, empresa, empresaId o usuario se ignora: el gasto queda en el negocio de la sesión")
    void camposDeMas_seIgnoran() throws Exception {
        String cuerpo = "{\"id\":999999,\"concepto\":\"Intruso\",\"monto\":1000,\"empresaId\":" + otraEmpresa.getId()
            + ",\"empresa\":{\"id\":" + otraEmpresa.getId() + "},\"usuario\":{\"id\":1},\"registradoPor\":\"Otro\"}";
        mockMvc.perform(post("/api/gastos").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content(cuerpo))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.registradoPor").value("Duena Test"));

        Gasto creado = gastoRepository.findAll().stream()
            .filter(g -> "Intruso".equals(g.getConcepto())).findFirst().orElseThrow();
        assertThat(creado.getId()).isNotEqualTo(999999L);
        assertThat(creado.getEmpresa().getId()).isEqualTo(empresa.getId());

        mockMvc.perform(put("/api/gastos/" + existente.getId()).header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"empresaId\":" + otraEmpresa.getId() + ",\"empresa\":{\"id\":" + otraEmpresa.getId()
                    + "},\"id\":1,\"monto\":7000}"))
            .andExpect(status().isOk());
        assertThat(gastoRepository.findById(existente.getId())).get().satisfies(g -> {
            assertThat(g.getEmpresa().getId()).isEqualTo(empresa.getId());
            assertThat(g.getMonto()).isEqualTo(7000);
        });
    }

    // ── Fechas del listado ────────────────────────────────────────────────────

    @Test
    @DisplayName("GET con fecha mal escrita → 400 (antes 500); con fechas válidas filtra")
    void listar_fechaInvalida_400() throws Exception {
        mockMvc.perform(get("/api/gastos").header("Authorization", token).param("desde", "ayer"))
            .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/gastos").header("Authorization", token).param("hasta", "2026-13-45"))
            .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/gastos").header("Authorization", token)
                .param("desde", "").param("hasta", ""))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(1));
        mockMvc.perform(get("/api/gastos").header("Authorization", token)
                .param("desde", "2999-01-01"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(0));
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    /** El mensaje de error no nombra clases, excepciones ni rutas internas. */
    private static void sinDetallesTecnicos(String cuerpo) {
        assertThat(cuerpo).doesNotContain("Exception", "java.", "com.hotclick", "NumberFormat", "ClassCast", "Cannot deserialize");
    }

    private static String escapar(String texto) {
        return texto.replace("\\", "\\\\").replace("\"", "\\\"").replace("\r", "\\r").replace("\n", "\\n");
    }

    private Empresa crearEmpresa(String nombre) {
        Empresa e = new Empresa();
        e.setNombreEmpresa(nombre);
        String slug = nombre.toLowerCase().replace(' ', '-') + "-" + System.nanoTime();
        e.setSlug(slug);
        e.setCorreoEmpresa(slug.substring(0, Math.min(slug.length(), 30)) + "@test.cr");
        e.setEstadoEmpresa("ACTIVO");
        e.setFechaRegistro(LocalDateTime.now());
        return empresaRepository.saveAndFlush(e);
    }
}

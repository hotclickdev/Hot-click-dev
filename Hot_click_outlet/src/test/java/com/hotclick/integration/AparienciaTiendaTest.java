package com.hotclick.integration;

import com.hotclick.controller.storefront.StorefrontInfoMapper;
import com.hotclick.model.Empresa;
import com.hotclick.model.ImagenModerada;
import com.hotclick.model.MiembroEmpresa;
import com.hotclick.model.Rol;
import com.hotclick.model.Usuario;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.ImagenModeradaRepository;
import com.hotclick.service.apariencia.AparienciaTiendaService;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Datos de prueba: PRUEBA QA. El almacenamiento está simulado; el filtro de imágenes corre en modo sombra. */
@TestPropertySource(properties = {"hotclick.tienda.apariencia.enabled=true", "hotclick.moderacion.imagenes.modo=sombra"})
@DisplayName("[ALTO] Apariencia de la tienda: solo el dueño, lista blanca y solo imágenes propias")
class AparienciaTiendaTest extends BaseIntegrationTest {

    private static final String RUTA = "/api/empresa/apariencia";
    private static final String CDN = "https://cdn.prueba.test/";

    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private ImagenModeradaRepository imagenRepository;
    @Autowired private StorefrontInfoMapper infoMapper;

    private Empresa emp;
    private Empresa otra;
    private Rol rolEmp;
    private String tDueno;
    private String tOtro;

    @BeforeEach
    void setUp() {
        rolEmp = obtenerOCrearRol(Constants.ROL_EMPRENDEDOR, 5);
        emp = empresa("prueba-qa-apariencia-a");
        otra = empresa("prueba-qa-apariencia-b");
        tDueno = token("apa-dueno@test.cr", "PROPIETARIO", emp);
        tOtro = token("apb-dueno@test.cr", "PROPIETARIO", otra);
        when(supabaseStorageService.claveDeUrlPublica(anyString())).thenAnswer(i -> {
            String url = i.getArgument(0);
            return url.startsWith(CDN) ? url.substring(CDN.length()).split("\\?")[0] : null;
        });
    }

    @AfterEach
    void tearDown() {
        imagenRepository.deleteAll();
        miembroEmpresaRepository.deleteAll();
        usuarioRepository.findAll().forEach(u -> { u.setEmpresa(null); u.setEmpresaRegistro(null); usuarioRepository.save(u); });
        empresaRepository.deleteAll();
    }

    private Empresa empresa(String slug) {
        Empresa e = new Empresa();
        e.setNombreEmpresa("PRUEBA QA"); e.setNombreComercial("PRUEBA QA"); e.setSlug(slug);
        e.setCorreoEmpresa(slug + "@test.cr"); e.setEstadoEmpresa("ACTIVO"); e.setFechaRegistro(LocalDateTime.now());
        e.setTagline("PRUEBA QA lema");
        return empresaRepository.saveAndFlush(e);
    }

    private String token(String correo, String rolEquipo, Empresa e) {
        Usuario u = crearUsuario(correo, rolEquipo, rolEmp);
        u.setEmpresa(e);
        u = usuarioRepository.saveAndFlush(u);
        miembroEmpresaRepository.saveAndFlush(new MiembroEmpresa(u, e, rolEquipo));
        return "Bearer " + jwtUtil.generateToken(u.getCorreo(), u.getId(), Constants.ROL_EMPRENDEDOR, e.getId(), e.getSlug());
    }

    private String imagen(Empresa e, String origen, String estado) {
        ImagenModerada f = new ImagenModerada();
        String clave = "fondos-tienda/" + e.getId() + "/" + UUID.randomUUID() + ".png";
        f.setUuid(UUID.randomUUID().toString());
        f.setEmpresaId(e.getId());
        f.setOrigen(origen);
        f.setCarpeta("fondos-tienda/" + e.getId());
        f.setExtension("png");
        f.setSha256("0".repeat(64));
        f.setModo("sombra");
        f.setEstado(estado);
        if (ImagenModerada.PENDIENTE_REVISION.equals(estado)) {
            f.setClaveCuarentena("cuarentena/" + f.getUuid() + ".png");
            imagenRepository.saveAndFlush(f);
            return "/api/public/imagenes/" + f.getUuid();
        }
        f.setClavePublica(clave);
        f.setUrlPublica(CDN + clave);
        imagenRepository.saveAndFlush(f);
        return CDN + clave;
    }

    private ResultActions enviar(MockHttpServletRequestBuilder b, String token) throws Exception {
        return mockMvc.perform(token == null ? b : b.header("Authorization", token));
    }

    private ResultActions guardar(String token, String json) throws Exception {
        return enviar(put(RUTA).contentType(MediaType.APPLICATION_JSON).content(json), token);
    }

    private ResultActions subir(String token, String nombre, byte[] bytes) throws Exception {
        return enviar(multipart(RUTA + "/fondo").file(new MockMultipartFile("file", nombre, "image/png", bytes)), token);
    }

    private static byte[] png() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(20, 10, BufferedImage.TYPE_INT_RGB), "png", out);
        return out.toByteArray();
    }

    private Empresa recargar(Empresa e) {
        return empresaRepository.findById(e.getId()).orElseThrow();
    }

    @Test
    @DisplayName("El dueño guarda tema, modo y fondo; los demás campos y el otro negocio no cambian")
    void duenoGuarda() throws Exception {
        String url = imagen(emp, AparienciaTiendaService.ORIGEN_FONDO, ImagenModerada.APROBADA);
        guardar(tDueno, "{\"temaId\":\"cafeteria\",\"fondoModo\":\"mosaico\",\"fondoUrl\":\"" + url + "\",\"tagline\":\"x\",\"empresaId\":\""
            + otra.getId() + "\"}")
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.temaId").value("cafeteria"))
            .andExpect(jsonPath("$.data.fondoUrl").value(url)).andExpect(jsonPath("$.data.fondoModo").value("mosaico"))
            .andExpect(jsonPath("$.data.fondoEnRevision").value(false));
        assertThat(recargar(emp).getTagline()).isEqualTo("PRUEBA QA lema");
        assertThat(recargar(otra).getTemaTienda()).isNull();
        enviar(get(RUTA), tOtro).andExpect(status().isOk()).andExpect(jsonPath("$.data.temaId").isEmpty())
            .andExpect(jsonPath("$.data.fondoModo").value("cubrir"));
    }

    @Test
    @DisplayName("Solo cambian los campos enviados; vacío quita el tema")
    void cambioParcial() throws Exception {
        guardar(tDueno, "{\"temaId\":\"cafeteria\",\"fondoModo\":\"mosaico\"}").andExpect(status().isOk());
        guardar(tDueno, "{\"temaId\":\"\"}").andExpect(status().isOk());
        assertThat(recargar(emp).getTemaTienda()).isNull();
        assertThat(recargar(emp).getFondoTiendaModo()).isEqualTo("mosaico");
    }

    @Test
    @DisplayName("Editor, lector, cajero, admin de equipo, comprador, soporte y anónimo no pueden escribir")
    void otrosRolesNoEscriben() throws Exception {
        String soporte = "Bearer " + jwtUtil.generateImpersonationToken(adminUser.getCorreo(), adminUser.getId(),
            Constants.ROL_EMPRENDEDOR, emp.getId(), emp.getSlug(), adminUser.getId(), adminUser.getCorreo());
        List<String> tokens = List.of(token("apa-admin@test.cr", "ADMIN", emp), token("apa-editor@test.cr", "EDITOR", emp),
            token("apa-lector@test.cr", "LECTOR", emp), token("apa-cajero@test.cr", "CAJERO", emp), userToken, soporte);
        for (String t : tokens) {
            guardar(t, "{\"temaId\":\"cafeteria\"}").andExpect(status().isForbidden());
            subir(t, "a.png", png()).andExpect(status().isForbidden());
            enviar(delete(RUTA + "/fondo"), t).andExpect(status().isForbidden());
        }
        assertThat(guardar(null, "{\"temaId\":\"cafeteria\"}").andReturn().getResponse().getStatus()).isIn(401, 403);
        assertThat(recargar(emp).getTemaTienda()).isNull();
        verify(supabaseStorageService, never()).subirImagen(any(), anyString());
    }

    @Test
    @DisplayName("El equipo sin rol de dueño tampoco lee la apariencia")
    void equipoNoLee() throws Exception {
        enviar(get(RUTA), token("apa-editor2@test.cr", "EDITOR", emp)).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Tema o modo fuera de la lista: 400 y no se guarda nada")
    void listaBlanca() throws Exception {
        guardar(tDueno, "{\"temaId\":\"inventado\"}").andExpect(status().isBadRequest());
        guardar(tDueno, "{\"temaId\":\"cafeteria\",\"fondoModo\":\"cover\"}").andExpect(status().isBadRequest());
        assertThat(recargar(emp).getTemaTienda()).isNull();
    }

    @Test
    @DisplayName("fondoUrl externa, de otro negocio, de otro origen, rechazada o con texto agregado: 400")
    void fondoAjeno() throws Exception {
        String origen = AparienciaTiendaService.ORIGEN_FONDO;
        String propia = imagen(emp, origen, ImagenModerada.APROBADA);
        for (String url : List.of("https://externo.test/a.png", "javascript:alert(1)", CDN + "fondos-tienda/no-existe.png",
                imagen(otra, origen, ImagenModerada.APROBADA), imagen(otra, origen, ImagenModerada.PENDIENTE_REVISION),
                imagen(emp, "PRODUCTO", ImagenModerada.APROBADA), imagen(emp, origen, ImagenModerada.RECHAZADA),
                propia + "?x=1")) {
            guardar(tDueno, "{\"fondoUrl\":\"" + url + "\"}").andExpect(status().isBadRequest());
        }
        assertThat(recargar(emp).getFondoTiendaUrl()).isNull();
    }

    @Test
    @DisplayName("Subir deja la imagen en la carpeta del negocio y en el filtro; se aplica con el PUT y DELETE la quita")
    void subeYQuita() throws Exception {
        String carpeta = "fondos-tienda/" + emp.getId();
        String url = CDN + carpeta + "/nueva.png";
        when(supabaseStorageService.subirImagen(any(), eq(carpeta))).thenReturn(url);
        subir(tDueno, "a.png", png()).andExpect(status().isOk()).andExpect(jsonPath("$.data.fondoUrl").value(url));
        assertThat(imagenRepository.findFirstByClavePublicaOrderByIdDesc(carpeta + "/nueva.png")).get()
            .satisfies(f -> {
                assertThat(f.getOrigen()).isEqualTo(AparienciaTiendaService.ORIGEN_FONDO);
                assertThat(f.getEmpresaId()).isEqualTo(emp.getId());
            });
        assertThat(recargar(emp).getFondoTiendaUrl()).as("subir no cambia la tienda").isNull();
        guardar(tDueno, "{\"temaId\":null,\"fondoUrl\":\"" + url + "\",\"fondoModo\":\"cubrir\"}").andExpect(status().isOk());
        assertThat(recargar(emp).getFondoTiendaUrl()).isEqualTo(url);
        enviar(delete(RUTA + "/fondo"), tDueno).andExpect(status().isOk()).andExpect(jsonPath("$.data.fondoUrl").isEmpty());
        assertThat(recargar(emp).getFondoTiendaUrl()).isNull();
    }

    @Test
    @DisplayName("Un HTML renombrado a .png da 400 y nunca llega al almacenamiento")
    void archivoFalso() throws Exception {
        subir(tDueno, "a.png", "<html><script>1</script></html>".getBytes(StandardCharsets.UTF_8)).andExpect(status().isBadRequest());
        verify(supabaseStorageService, never()).subirImagen(any(), anyString());
    }

    @Test
    @DisplayName("La subida número 11 del día da 429; la cuota de un negocio no afecta a otro")
    void cuota() throws Exception {
        when(supabaseStorageService.subirImagen(any(), anyString())).thenAnswer(i -> CDN + i.getArgument(1) + "/" + UUID.randomUUID() + ".png");
        for (int i = 0; i < 10; i++) subir(tDueno, "a.png", png()).andExpect(status().isOk());
        subir(tDueno, "a.png", png()).andExpect(status().isTooManyRequests());
        subir(tOtro, "a.png", png()).andExpect(status().isOk());
    }

    @Test
    @DisplayName("Público: solo tres campos nuevos; un fondo en revisión no se muestra hasta que lo aprueban")
    void publico() throws Exception {
        String enRevision = imagen(emp, AparienciaTiendaService.ORIGEN_FONDO, ImagenModerada.PENDIENTE_REVISION);
        guardar(tDueno, "{\"temaId\":\"cafeteria\",\"fondoUrl\":\"" + enRevision + "\"}").andExpect(status().isOk())
            .andExpect(jsonPath("$.data.fondoEnRevision").value(true))
            .andExpect(jsonPath("$.data.fondoRechazado").value(false));
        assertThat(publicaDe(emp)).containsOnlyKeys("temaId", "fondoUrl", "fondoModo")
            .containsEntry("temaId", "cafeteria").containsEntry("fondoUrl", null).containsEntry("fondoModo", "cubrir");

        ImagenModerada f = imagenRepository.findByUuid(enRevision.substring("/api/public/imagenes/".length())).orElseThrow();
        f.setEstado(ImagenModerada.APROBADA);
        f.setUrlPublica(CDN + "fondos-tienda/aprobada.png");
        imagenRepository.saveAndFlush(f);
        assertThat(publicaDe(emp)).containsEntry("fondoUrl", CDN + "fondos-tienda/aprobada.png");
    }

    @Test
    @DisplayName("Una imagen RECHAZADA no se muestra al público, ni con URL directa del bucket; el dueño la ve como rechazada")
    void rechazadaNoSeMuestra() throws Exception {
        String url = imagen(emp, AparienciaTiendaService.ORIGEN_FONDO, ImagenModerada.APROBADA);
        guardar(tDueno, "{\"temaId\":\"cafeteria\",\"fondoUrl\":\"" + url + "\"}").andExpect(status().isOk());
        assertThat(publicaDe(emp)).containsEntry("fondoUrl", url);

        ImagenModerada f = imagenRepository.findFirstByClavePublicaOrderByIdDesc(url.substring(CDN.length())).orElseThrow();
        f.setEstado(ImagenModerada.RECHAZADA);
        imagenRepository.saveAndFlush(f);

        assertThat(publicaDe(emp)).containsEntry("fondoUrl", null).containsEntry("temaId", "cafeteria");
        enviar(get(RUTA), tDueno).andExpect(status().isOk()).andExpect(jsonPath("$.data.fondoUrl").value(url))
            .andExpect(jsonPath("$.data.fondoRechazado").value(true)).andExpect(jsonPath("$.data.fondoEnRevision").value(false))
            .andExpect(jsonPath("$.data.temaId").value("cafeteria")).andExpect(jsonPath("$.data.fondoModo").value("cubrir"));
    }

    @Test
    @DisplayName("Subir un fondo de 3000 px guarda una imagen de 2000 px por lado")
    void subidaSeReduce() throws Exception {
        String carpeta = "fondos-tienda/" + emp.getId();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(3000, 1500, BufferedImage.TYPE_INT_RGB), "png", out);
        org.mockito.ArgumentCaptor<org.springframework.web.multipart.MultipartFile> cap =
            org.mockito.ArgumentCaptor.forClass(org.springframework.web.multipart.MultipartFile.class);
        when(supabaseStorageService.subirImagen(any(), eq(carpeta))).thenReturn(CDN + carpeta + "/g.png");
        subir(tDueno, "g.png", out.toByteArray()).andExpect(status().isOk());
        verify(supabaseStorageService).subirImagen(cap.capture(), eq(carpeta));
        BufferedImage guardada = ImageIO.read(new java.io.ByteArrayInputStream(cap.getValue().getBytes()));
        assertThat(guardada.getWidth()).isEqualTo(2000);
        assertThat(guardada.getHeight()).isEqualTo(1000);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> publicaDe(Empresa e) {
        return (Map<String, Object>) infoMapper.info(recargar(e)).get("apariencia");
    }
}

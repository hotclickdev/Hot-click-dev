package com.hotclick.controller;

import com.hotclick.model.Empresa;
import com.hotclick.model.Plugin;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.PluginEventoRepository;
import com.hotclick.repository.PluginRepository;
import com.hotclick.security.TenantContext;
import com.hotclick.service.WebhookDispatcherService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.ResponseEntity;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Guardar una integración con datos incompletos responde 400 con el motivo y no persiste nada. */
@ExtendWith(MockitoExtension.class)
class PluginControllerErroresTest {

    private static final Long EMPRESA = 24L;
    private static final Long OTRO_NEGOCIO = 99L;
    private static final Long PLUGIN_ID = 5L;

    @Mock private PluginRepository pluginRepository;
    @Mock private PluginEventoRepository pluginEventoRepository;
    @Mock private EmpresaRepository empresaRepository;
    @Mock private WebhookDispatcherService dispatcher;
    @InjectMocks private PluginController controller;

    @BeforeEach
    void setUp() {
        TenantContext.set(EMPRESA);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private Plugin pluginDeNegocio(Long empresaId) {
        Empresa empresa = new Empresa();
        empresa.setId(empresaId);
        Plugin p = new Plugin();
        p.setId(PLUGIN_ID);
        p.setEmpresa(empresa);
        p.setNombre("Mi webhook");
        p.setUrl("https://webhook.ejemplo.cr/hook");
        return p;
    }

    private Map<String, Object> cuerpo(Map.Entry<String, Object>... pares) {
        Map<String, Object> b = new HashMap<>();
        for (Map.Entry<String, Object> par : pares) b.put(par.getKey(), par.getValue());
        return b;
    }

    @SuppressWarnings("unchecked")
    private String errorDe(ResponseEntity<?> r) {
        return String.valueOf(((Map<String, Object>) r.getBody()).get("error"));
    }

    @Test
    @DisplayName("actualizar con nombre vacío → 400 con el motivo y no guarda")
    void actualizarNombreVacio() {
        when(pluginRepository.findById(PLUGIN_ID)).thenReturn(Optional.of(pluginDeNegocio(EMPRESA)));

        ResponseEntity<?> r = controller.actualizar(PLUGIN_ID, cuerpo(Map.entry("nombre", "   ")));

        assertThat(r.getStatusCode().value()).isEqualTo(400);
        assertThat(errorDe(r)).isEqualTo("El nombre es requerido");
        verify(pluginRepository, never()).save(any(Plugin.class));
    }

    @Test
    @DisplayName("actualizar con dirección no válida → 400 con el motivo y no guarda")
    void actualizarDireccionInvalida() {
        when(pluginRepository.findById(PLUGIN_ID)).thenReturn(Optional.of(pluginDeNegocio(EMPRESA)));

        ResponseEntity<?> r = controller.actualizar(PLUGIN_ID, cuerpo(Map.entry("url", "ftp://ejemplo.cr/hook")));

        assertThat(r.getStatusCode().value()).isEqualTo(400);
        assertThat(errorDe(r)).isEqualTo("Solo se permiten URLs http/https");
        verify(pluginRepository, never()).save(any(Plugin.class));
    }

    @Test
    @DisplayName("crear sin negocio en la sesión → 400 «Empresa no encontrada» sin consultar la base")
    void crearSinNegocio() {
        TenantContext.clear();

        ResponseEntity<?> r = controller.crear(cuerpo(Map.entry("nombre", "Webhook")));

        assertThat(r.getStatusCode().value()).isEqualTo(400);
        assertThat(errorDe(r)).isEqualTo("Empresa no encontrada");
        verify(empresaRepository, never()).findById(anyLong());
        verify(pluginRepository, never()).save(any(Plugin.class));
    }

    @Test
    @DisplayName("actualizar una integración de otro negocio → 403 antes de validar")
    void actualizarIntegracionAjena() {
        when(pluginRepository.findById(PLUGIN_ID)).thenReturn(Optional.of(pluginDeNegocio(OTRO_NEGOCIO)));

        ResponseEntity<?> r = controller.actualizar(PLUGIN_ID, cuerpo(Map.entry("nombre", "   ")));

        assertThat(r.getStatusCode().value()).isEqualTo(403);
        assertThat(errorDe(r)).isEqualTo("No autorizado");
        verify(pluginRepository, never()).save(any(Plugin.class));
    }

    @Test
    @DisplayName("actualización con datos completos → 200 y se guarda")
    void actualizarCorrecta() {
        Plugin p = pluginDeNegocio(EMPRESA);
        when(pluginRepository.findById(PLUGIN_ID)).thenReturn(Optional.of(p));

        ResponseEntity<?> r = controller.actualizar(PLUGIN_ID, cuerpo(Map.entry("nombre", "Webhook nuevo")));

        assertThat(r.getStatusCode().value()).isEqualTo(200);
        verify(pluginRepository).save(p);
    }
}

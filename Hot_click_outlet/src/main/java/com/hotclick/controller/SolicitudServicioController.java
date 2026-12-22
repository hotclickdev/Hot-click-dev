package com.hotclick.controller;

import com.hotclick.exception.ImagenOcupadaException;
import com.hotclick.exception.RecursoNoEncontradoException;
import com.hotclick.dto.ResponseDTO;
import com.hotclick.model.SolicitudServicio;
import com.hotclick.repository.SolicitudServicioRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.service.solicitud.SolicitudServicioFotos;
import com.hotclick.service.TurnstileFormGuard;
import com.hotclick.service.encargofoto.EncargoFotoAvisoAdmin;
import com.hotclick.service.solicitud.SolicitudServicioEntrada;
import com.hotclick.utils.Constants;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@RestController
@RequestMapping("/api/servicios")
public class SolicitudServicioController {

    private static final Logger log = LoggerFactory.getLogger(SolicitudServicioController.class);

    @Autowired private SolicitudServicioRepository solicitudRepo;
    @Autowired private UsuarioRepository usuarioRepo;
    @Autowired private SolicitudServicioFotos fotos;
    @Autowired private TurnstileFormGuard turnstileFormGuard;
    @Autowired private EncargoFotoAvisoAdmin avisoAdmin;

    /** Subir foto para una solicitud — devuelve una referencia privada (ver SolicitudServicioFotos) */
    /*
     * FULL-01: sin Turnstile a propósito. El formulario sube cada foto al elegirla, en paralelo
     * y antes de que el widget emita su token; el token de Cloudflare es de un solo uso y lo
     * consume el POST final. Con la clave configurada (prod) exigirlo acá rompería las subidas
     * actuales. La protección de este endpoint es el rate-limit por IP y el tope de
     * megapíxeles por header de StorageImageValidator.
     */
    @PostMapping("/fotos")
    public ResponseEntity<ResponseDTO> subirFoto(@RequestParam("file") MultipartFile file) {
        if (file == null || file.isEmpty())
            return ResponseEntity.badRequest().body(ResponseDTO.error("No se recibió ningún archivo"));
        try {
            // Bucket privado + filtro de imágenes; la respuesta es una referencia que sin firma no sirve nada.
            String url = fotos.subir(file);
            return ResponseEntity.ok(ResponseDTO.success("Foto subida", Map.of("url", url)));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(ResponseDTO.error(e.getMessage()));
        } catch (ImagenOcupadaException e) {
            return ResponseEntity.status(503)
                .header("Retry-After", String.valueOf(ImagenOcupadaException.RETRY_AFTER_SEGUNDOS))
                .body(ResponseDTO.error(e.getMessage()));
        } catch (Exception e) {
            log.error("[servicios/fotos] Error al subir: {}", e.getMessage(), e);
            return ResponseEntity.internalServerError().body(ResponseDTO.error("Error al subir foto: " + e.getMessage()));
        }
    }

    /** Crear solicitud — endpoint público (permitAll); el JWT es opcional */
    @PostMapping
    public ResponseEntity<ResponseDTO> crear(
            @RequestBody Map<String, String> body,
            @AuthenticationPrincipal UserDetails userDetails,
            HttpServletRequest httpRequest) {
        if (!turnstileFormGuard.verificado(body.get("turnstileToken"), httpRequest)) {
            return ResponseEntity.badRequest().body(ResponseDTO.error(TurnstileFormGuard.MSG_ANTI_BOT));
        }
        try {
            SolicitudServicioEntrada.Datos datos = SolicitudServicioEntrada.validar(body);
            SolicitudServicio s = new SolicitudServicio();

            if (userDetails != null) {
                usuarioRepo.findByCorreo(userDetails.getUsername()).ifPresent(s::setUsuario);
            }

            s.setDescripcion(datos.descripcion());
            s.setPresupuesto(datos.presupuesto());
            s.setFotosUrls(datos.fotosUrls());
            s.setNombreContacto(datos.nombre());
            s.setTelefonoContacto(datos.telefono());

            if (datos.porFoto()) {
                // Misma bandeja que los encargos (/plataforma/operacion/encargos), con el permiso ya validado.
                s.setOrigen(SolicitudServicio.ORIGEN_FOTO);
                s.setConsentimientoEn(LocalDateTime.now(Constants.ZONA_CR));
            }

            SolicitudServicio guardada = solicitudRepo.save(s);
            if (datos.porFoto()) avisoAdmin.nuevo(guardada.getId());
            return ResponseEntity.ok(ResponseDTO.success("Solicitud enviada con éxito", guardada));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(ResponseDTO.error(e.getMessage()));
        } catch (Exception e) {
            log.error("[servicios] No se pudo crear la solicitud: {}", e.getMessage());
            return ResponseEntity.badRequest().body(ResponseDTO.error("No se pudo enviar la solicitud"));
        }
    }

    /** Mis solicitudes — requiere token JWT */
    @GetMapping("/mis-solicitudes")
    public ResponseEntity<ResponseDTO> misSolicitudes(
            @AuthenticationPrincipal UserDetails userDetails) {
        try {
            var usuario = usuarioRepo.findByCorreo(userDetails.getUsername())
                .orElseThrow(() -> new RecursoNoEncontradoException("Usuario no encontrado"));
            List<SolicitudServicio> lista = solicitudRepo.findByUsuarioIdOrderByFechaCreacionDesc(usuario.getId());
            return ResponseEntity.ok(ResponseDTO.success("Solicitudes obtenidas", conFotosFirmadas(lista, false)));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(ResponseDTO.error("Error: " + e.getMessage()));
        }
    }

    /** Listar todas — admin */
    @GetMapping
    public ResponseEntity<ResponseDTO> listarTodas() {
        List<SolicitudServicio> lista = solicitudRepo.findAllByOrderByFechaCreacionDesc();
        return ResponseEntity.ok(ResponseDTO.success("Solicitudes obtenidas", conFotosFirmadas(lista, true)));
    }

    /**
     * Foto privada de una solicitud. Pública a nivel de ruta, pero solo responde con una firma válida y vigente,
     * que se emite al ADMIN o al dueño de la solicitud al listar.
     */
    @GetMapping("/fotos/{nombre}")
    public ResponseEntity<byte[]> verFoto(@PathVariable String nombre,
                                          @RequestParam(name = "e", required = false) String e,
                                          @RequestParam(name = "s", required = false) String s) {
        try {
            byte[] bytes = fotos.leerFirmada(nombre, e, s);
            return ResponseEntity.ok()
                .cacheControl(org.springframework.http.CacheControl.maxAge(java.time.Duration.ofMinutes(5)).cachePrivate())
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Security-Policy", "default-src 'none'")
                .contentType(org.springframework.http.MediaType.parseMediaType(
                    com.hotclick.service.storage.StorageUrlHelper.contentTypeImagen(nombre)))
                .body(bytes);
        } catch (IllegalArgumentException | RecursoNoEncontradoException ex) {
            return ResponseEntity.notFound().build();
        }
    }

    /** Tope de solicitudes por respuesta (vienen de la más nueva a la más vieja). */
    private static final int MAX_LISTA = 1000;

    /** Copias sin estado JPA (no se tocan las filas) con las referencias de fotos cambiadas por URLs firmadas. */
    private List<SolicitudServicio> conFotosFirmadas(List<SolicitudServicio> lista, boolean admin) {
        return lista.stream().limit(MAX_LISTA).map(o -> {
            SolicitudServicio c = new SolicitudServicio();
            c.setId(o.getId());
            c.setUsuario(o.getUsuario());
            c.setNombreContacto(o.getNombreContacto());
            c.setTelefonoContacto(o.getTelefonoContacto());
            c.setDescripcion(o.getDescripcion());
            c.setPresupuesto(o.getPresupuesto());
            c.setFotosUrls(fotos.firmarFotos(o.getFotosUrls(), admin));
            c.setEstado(o.getEstado());
            c.setNotasAdmin(o.getNotasAdmin());
            c.setFechaCreacion(o.getFechaCreacion());
            return c;
        }).toList();
    }

    /** Cambiar estado — admin */
    @PutMapping("/{id}/estado")
    public ResponseEntity<ResponseDTO> cambiarEstado(
            @PathVariable Long id,
            @RequestBody Map<String, String> body) {
        try {
            SolicitudServicio s = solicitudRepo.findById(id)
                .orElseThrow(() -> new RecursoNoEncontradoException("Solicitud", id));
            String nuevoEstado = body.get("estado");
            if (nuevoEstado == null || nuevoEstado.isBlank())
                return ResponseEntity.badRequest().body(ResponseDTO.error("Estado requerido"));
            s.setEstado(nuevoEstado.toUpperCase(Locale.ROOT));
            if (body.containsKey("notasAdmin")) s.setNotasAdmin(body.get("notasAdmin"));
            solicitudRepo.save(s);
            return ResponseEntity.ok(ResponseDTO.success("Estado actualizado", s));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(ResponseDTO.error("Error: " + e.getMessage()));
        }
    }

    /** Eliminar solicitud y sus fotos — admin. Si la foto no se pudo borrar, la solicitud se queda para reintentar. */
    @DeleteMapping("/{id}")
    public ResponseEntity<ResponseDTO> eliminar(@PathVariable Long id) {
        try {
            SolicitudServicio solicitud = solicitudRepo.findById(id)
                .orElseThrow(() -> new RecursoNoEncontradoException("Solicitud", id));
            if (!fotosBorradas(solicitud)) {
                return ResponseEntity.status(503)
                    .body(ResponseDTO.error("No se pudo borrar la foto. La solicitud sigue guardada: probá de nuevo."));
            }
            solicitudRepo.deleteById(id);
            return ResponseEntity.ok(ResponseDTO.success("Solicitud eliminada", null));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(ResponseDTO.error("Error: " + e.getMessage()));
        }
    }

    private boolean fotosBorradas(SolicitudServicio solicitud) {
        try {
            fotos.eliminarFotos(solicitud.getFotosUrls());
            return true;
        } catch (RuntimeException e) {
            log.warn("[servicios] No se pudo borrar la foto de la solicitud {}: {}", solicitud.getId(), e.getClass().getSimpleName());
            return false;
        }
    }
}

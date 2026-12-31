package com.hotclick.service;

import com.hotclick.dto.*;
import com.hotclick.exception.RecursoNoEncontradoException;
import com.hotclick.model.*;
import com.hotclick.repository.EncargoEventoRepository;
import com.hotclick.repository.EncargoPersonalizadoRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.security.CompanyScope;
import com.hotclick.service.email.EncargoEmailSender;
import com.hotclick.utils.Constants;
import com.hotclick.utils.InputSanitizer;
import com.hotclick.utils.FormatoColones;
import org.hibernate.Hibernate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class EncargoService {

    private static final Logger log = LoggerFactory.getLogger(EncargoService.class);
    private static final int MAX_IMAGENES = 3;

    @Autowired private EncargoPersonalizadoRepository encargoRepo;
    @Autowired private EncargoEventoRepository eventoRepo;
    @Autowired private ProductoRepository productoRepo;
    @Autowired private UsuarioRepository usuarioRepo;
    @Autowired private SupabaseStorageService storageService;
    @Autowired private InputSanitizer sanitizer;
    @Autowired private CompanyScope companyScope;
    @Autowired private EncargoEmailSender emailSender;
    @Autowired private TelegramNotificacionClienteService telegramNotif;
    @Autowired @org.springframework.context.annotation.Lazy private PaymentService paymentService;
    @Autowired(required = false) private org.springframework.transaction.PlatformTransactionManager txManager;

    /** Ruta con la que el panel del vendedor pide una foto de referencia privada. */
    public static final String RUTA_IMAGEN = "/api/encargos/imagenes/";
    private static final String CARPETA_PRIVADA = "Encargos/";
    private static final java.util.regex.Pattern NOMBRE_IMAGEN = java.util.regex.Pattern.compile(
        "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}[.](jpg|jpeg|png|webp)");

    @org.springframework.beans.factory.annotation.Value("${aws.s3.public-url:}")
    private String storagePublicUrl;

    /**
     * Hueco de subida anónima: la foto de referencia de un encargo (endpoint público) ya no va al bucket
     * público. Se guarda en el privado y se devuelve una ruta que solo el vendedor del encargo (o un ADMIN)
     * puede leer, autenticado. Nadie puede usar este endpoint para alojar contenido público.
     */
    public String subirImagen(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("No se recibió ningún archivo");
        }
        try {
            String ext = com.hotclick.service.storage.StorageUrlHelper.obtenerExtension(file.getOriginalFilename());
            String nombre = java.util.UUID.randomUUID() + "." + ext;
            // La re-codificación puede cambiar el formato (WebP → JPG/PNG): se usa la clave real.
            String clave = storageService.subirImagenPrivada(file, CARPETA_PRIVADA + nombre);
            return RUTA_IMAGEN + (clave == null ? nombre : clave.substring(clave.lastIndexOf('/') + 1));
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("Error al subir imagen: " + e.getMessage(), e);
        }
    }

    @Transactional
    public EncargoPersonalizado crear(EncargoCreateRequest req, String correoUsuario) {
        Producto producto = productoRepo.findById(req.getProductoId())
            .orElseThrow(() -> new RecursoNoEncontradoException("Producto", req.getProductoId()));

        validarProductoParaCotizacion(producto);
        validarReferencias(req.getImagenes(), req.getNotas());

        EncargoPersonalizado encargo = new EncargoPersonalizado();
        encargo.setProducto(producto);
        encargo.setEmpresa(producto.getEmpresa());
        encargo.setNombreCliente(sanitizer.cleanWithLimit(req.getNombreCliente(), 120));
        encargo.setEmail(sanitizer.cleanWithLimit(req.getEmail().trim().toLowerCase(Locale.ROOT), 200));
        if (req.getTelefono() != null) {
            encargo.setTelefono(sanitizer.cleanWithLimit(req.getTelefono(), 30));
        }
        if (req.getNotas() != null) {
            encargo.setNotas(sanitizer.cleanWithLimit(req.getNotas(), 2000));
        }
        if (req.getTallaSeleccionada() != null) {
            encargo.setTallaSeleccionada(sanitizer.cleanWithLimit(req.getTallaSeleccionada(), 50));
        }
        aplicarImagenes(encargo, req.getImagenes());
        aplicarPresupuesto(encargo, req);
        encargo.setModoPrecio(producto.getModoPrecioPersonalizado());
        encargo.setEstado(EncargoPersonalizado.ESTADO_PENDIENTE);

        if (correoUsuario != null && !correoUsuario.isBlank()) {
            usuarioRepo.findByCorreo(correoUsuario).ifPresent(encargo::setUsuario);
        }

        EncargoPersonalizado guardado = encargoRepo.save(encargo);
        enriquecer(guardado);
        registrarEvento(guardado, "CREADO", null, EncargoPersonalizado.ESTADO_PENDIENTE, null);
        notificarNuevo(guardado);
        return guardado;
    }

    @Transactional(readOnly = true)
    public EncargoPersonalizado obtenerPorToken(String token) {
        EncargoPersonalizado encargo = encargoRepo.findByTokenPublico(token)
            .orElseThrow(() -> new RecursoNoEncontradoException("Encargo no encontrado"));
        enriquecer(encargo);
        return encargo;
    }

    @Transactional(readOnly = true)
    public List<EncargoPersonalizado> listarDelTenant(String estado) {
        Long empresaId = companyScope.getCurrentEmpresaIdOrOwn();
        if (empresaId == null) {
            throw new IllegalStateException("No se pudo determinar la empresa del usuario");
        }
        List<EncargoPersonalizado> lista = (estado == null || estado.isBlank())
            ? encargoRepo.findByEmpresaIdConProducto(empresaId)
            : encargoRepo.findByEmpresaIdAndEstadoConProducto(empresaId, estado.toUpperCase(Locale.ROOT));
        lista.forEach(this::enriquecer);
        return lista;
    }

    @Transactional
    public EncargoPersonalizado aprobar(Long id, EncargoAprobarRequest req) {
        EncargoPersonalizado encargo = cargarYAutorizar(id);
        if (!EncargoPersonalizado.ESTADO_PENDIENTE.equals(encargo.getEstado())) {
            throw new IllegalStateException("Solo se pueden aprobar encargos pendientes");
        }
        validarPrecioEnRango(encargo, req.getPrecioCotizado());

        encargo.setPrecioCotizado(req.getPrecioCotizado());
        if (req.getMensajeArtista() != null && !req.getMensajeArtista().isBlank()) {
            encargo.setMensajeVendedor(sanitizer.cleanWithLimit(req.getMensajeArtista(), 500));
        }
        encargo.setEstado(EncargoPersonalizado.ESTADO_APROBADO);
        encargo.setFechaVencimiento(
            LocalDateTime.now(Constants.ZONA_CR).plusDays(EncargoPersonalizado.DIAS_VENCIMIENTO_COTIZACION));
        EncargoPersonalizado guardado = encargoRepo.save(encargo);
        enriquecer(guardado);
        registrarEvento(guardado, "APROBADO", EncargoPersonalizado.ESTADO_PENDIENTE,
            EncargoPersonalizado.ESTADO_APROBADO, FormatoColones.colones(req.getPrecioCotizado()));
        emailSender.notificarEncargoAprobado(guardado);
        return guardado;
    }

    @Transactional
    public EncargoPersonalizado rechazar(Long id, EncargoRechazarRequest req) {
        EncargoPersonalizado encargo = cargarYAutorizar(id);
        if (!EncargoPersonalizado.ESTADO_PENDIENTE.equals(encargo.getEstado())) {
            throw new IllegalStateException("Solo se pueden rechazar encargos pendientes");
        }
        encargo.setEstado(EncargoPersonalizado.ESTADO_RECHAZADO);
        encargo.setMotivoRechazo(sanitizer.cleanWithLimit(req.getMotivoRechazo(), 1000));
        EncargoPersonalizado guardado = encargoRepo.save(encargo);
        enriquecer(guardado);
        registrarEvento(guardado, "RECHAZADO", EncargoPersonalizado.ESTADO_PENDIENTE,
            EncargoPersonalizado.ESTADO_RECHAZADO, req.getMotivoRechazo());
        emailSender.notificarEncargoRechazado(guardado);
        return guardado;
    }

    @Transactional
    public PaymentCheckoutResponse checkoutPorToken(String token, EncargoCheckoutRequest req) {
        EncargoPersonalizado encargo = obtenerPorToken(token);
        if (!EncargoPersonalizado.ESTADO_APROBADO.equals(encargo.getEstado())) {
            throw new IllegalStateException("El encargo no está listo para pagar");
        }
        if (encargo.getFechaVencimiento() != null
            && encargo.getFechaVencimiento().isBefore(LocalDateTime.now(Constants.ZONA_CR))) {
            encargo.setEstado(EncargoPersonalizado.ESTADO_VENCIDO);
            encargoRepo.save(encargo);
            throw new IllegalStateException("La cotización venció. Solicitá un nuevo encargo.");
        }
        if (encargo.getPrecioCotizado() == null || encargo.getPrecioCotizado() < 1) {
            throw new IllegalStateException("El encargo no tiene precio cotizado");
        }
        boolean retiro = validarEntrega(req);

        Producto producto = encargo.getProducto();
        Hibernate.initialize(producto.getBodega());

        PaymentCheckoutRequest.ItemDTO item = new PaymentCheckoutRequest.ItemDTO();
        item.setProductoId(producto.getId());
        item.setCantidad(1);
        item.asignarPrecioCotizado(encargo.getPrecioCotizado());
        item.setPersonalizacion(personalizacionDesdeEncargo(encargo));

        PaymentCheckoutRequest checkoutReq = new PaymentCheckoutRequest();
        checkoutReq.setBodegaId(producto.getBodega().getId());
        checkoutReq.setMetodoEnvio(req.getMetodoEnvio());
        checkoutReq.setProvider(req.getProvider() != null ? req.getProvider() : Constants.PROVEEDOR_ONVO);
        checkoutReq.setGuestEmail(encargo.getEmail());
        checkoutReq.setGuestPhone(encargo.getTelefono());
        // El encargo admite 120 caracteres y el pedido 100 (cliente_nombre).
        String nombre = encargo.getNombreCliente();
        checkoutReq.setGuestName(nombre != null && nombre.length() > 100 ? nombre.substring(0, 100) : nombre);
        checkoutReq.setNotas(req.getNotas());
        if (!retiro) {
            // H-80: el destino viaja al checkout normal, que decide GAM / fuera del GAM y cobra el envío
            // con su propia tarifa (OrderPricingService). Con retiro no se manda: igual que antes.
            checkoutReq.setDireccionEntrega(req.getDireccionEntrega());
            checkoutReq.setProvincia(req.getProvincia());
            checkoutReq.setCanton(req.getCanton());
        }
        checkoutReq.setItems(List.of(item));

        PaymentCheckoutResponse response = paymentService.checkout(checkoutReq, null);

        encargo.setEstado(EncargoPersonalizado.ESTADO_PENDIENTE_PAGO);
        // El pedido se asocia en el factory vía personalizacion.encargoToken
        encargoRepo.save(encargo);
        return response;
    }

    /**
     * H-80: valida la entrega antes de tocar el encargo o la pasarela, con las mismas reglas del checkout normal:
     * método de la lista del checkout, dirección obligatoria con envío y provincia/cantón reales.
     * @return true si es retiro en tienda.
     */
    private static boolean validarEntrega(EncargoCheckoutRequest req) {
        com.hotclick.service.payment.CheckoutValidator.assertMetodoEnvioValido(req.getMetodoEnvio());
        boolean retiro = req.getMetodoEnvio() == null || Constants.ENVIO_RETIRO.equals(req.getMetodoEnvio());
        if (retiro) return true;
        PaymentCheckoutRequest destino = new PaymentCheckoutRequest();
        destino.setMetodoEnvio(req.getMetodoEnvio());
        destino.setDireccionEntrega(req.getDireccionEntrega());
        com.hotclick.service.payment.CheckoutValidator.exigirDireccionSiHayEnvio(destino);
        com.hotclick.service.envio.DestinoEnvio.exigir(req.getProvincia(), req.getCanton(), true);
        return false;
    }

    @Transactional
    public void crearEncargosDesdeCheckout(Pedido pedido, List<PaymentCheckoutRequest.ItemDTO> items,
                                           Usuario usuario) {
        if (items == null) return;
        for (PaymentCheckoutRequest.ItemDTO item : items) {
            if (item.getPersonalizacion() == null) continue;
            PaymentCheckoutRequest.PersonalizacionDTO pers = item.getPersonalizacion();

            if (pers.getEncargoToken() != null && !pers.getEncargoToken().isBlank()) {
                encargoRepo.findByTokenPublico(pers.getEncargoToken()).ifPresent(e -> {
                    e.setPedido(pedido);
                    e.setEstado(EncargoPersonalizado.ESTADO_PENDIENTE_PAGO);
                    encargoRepo.save(e);
                });
                continue;
            }

            Producto producto = productoRepo.findById(item.getProductoId()).orElse(null);
            if (producto == null || !Boolean.TRUE.equals(producto.getEsPersonalizado())) continue;

            EncargoPersonalizado encargo = new EncargoPersonalizado();
            encargo.setProducto(producto);
            encargo.setEmpresa(producto.getEmpresa() != null ? producto.getEmpresa() : pedido.getEmpresa());
            encargo.setPedido(pedido);
            encargo.setUsuario(usuario);
            encargo.setNombreCliente(nombreDeUsuario(usuario, pedido));
            encargo.setEmail(emailDeUsuario(usuario, pedido));
            encargo.setTelefono(usuario != null ? usuario.getTelefono() : null);
            encargo.setNotas(pers.getNotas());
            encargo.setTallaSeleccionada(pers.getTallaSeleccionada());
            validarRutasImagen(pers.getImagenes());
            aplicarImagenes(encargo, pers.getImagenes());
            encargo.setModoPrecio(
                producto.getModoPrecioPersonalizado() != null
                    ? producto.getModoPrecioPersonalizado()
                    : EncargoPersonalizado.MODO_FIJO);
            encargo.setPrecioCotizado(producto.getPrecioVenta());
            encargo.setEstado(EncargoPersonalizado.ESTADO_PENDIENTE_PAGO);
            encargoRepo.save(encargo);
        }
    }

    @Transactional
    public void marcarPagadosPorPedido(Long pedidoId) {
        List<EncargoPersonalizado> lista = encargoRepo.findByPedido_Id(pedidoId);
        for (EncargoPersonalizado e : lista) {
            e.setEstado(EncargoPersonalizado.ESTADO_PAGADO);
            e.setEstadoFulfillment(EncargoPersonalizado.FULFILLMENT_EN_PRODUCCION);
            encargoRepo.save(e);
            registrarEvento(e, "PAGADO", EncargoPersonalizado.ESTADO_PENDIENTE_PAGO,
                EncargoPersonalizado.ESTADO_PAGADO, null);
        }
    }

    @Transactional(readOnly = true)
    public EncargoKpisDto kpisDelTenant() {
        Long empresaId = companyScope.getCurrentEmpresaIdOrOwn();
        if (empresaId == null) {
            throw new IllegalStateException("No se pudo determinar la empresa del usuario");
        }
        Map<String, Long> porEstado = new HashMap<>();
        for (String est : List.of(
            EncargoPersonalizado.ESTADO_PENDIENTE,
            EncargoPersonalizado.ESTADO_APROBADO,
            EncargoPersonalizado.ESTADO_PENDIENTE_PAGO,
            EncargoPersonalizado.ESTADO_PAGADO,
            EncargoPersonalizado.ESTADO_RECHAZADO,
            EncargoPersonalizado.ESTADO_VENCIDO)) {
            porEstado.put(est, encargoRepo.countByEmpresaIdAndEstado(empresaId, est));
        }
        Double avg = encargoRepo.promedioPrecioCotizado(empresaId);
        EncargoKpisDto dto = EncargoKpisDto.desdeConteos(porEstado, 0, 0);
        dto.ticketPromedioCotizado = avg != null ? Math.round(avg) : 0L;
        return dto;
    }

    @Transactional
    public EncargoPersonalizado actualizarFulfillment(Long id, EncargoFulfillmentRequest req) {
        EncargoPersonalizado encargo = cargarYAutorizar(id);
        if (!EncargoPersonalizado.ESTADO_PAGADO.equals(encargo.getEstado())) {
            throw new IllegalStateException("Solo encargos pagados tienen fulfillment");
        }
        String anterior = encargo.getEstadoFulfillment();
        encargo.setEstadoFulfillment(req.getEstadoFulfillment());
        EncargoPersonalizado guardado = encargoRepo.save(encargo);
        registrarEvento(guardado, "FULFILLMENT", anterior, req.getEstadoFulfillment(), req.getDetalle());
        enriquecer(guardado);
        return guardado;
    }

    @Transactional(readOnly = true)
    public List<EncargoEvento> eventosDeEncargo(Long id) {
        EncargoPersonalizado encargo = cargarYAutorizar(id);
        return eventoRepo.findByEncargo_IdOrderByFechaEventoDesc(encargo.getId());
    }

    @Transactional
    public int marcarVencidos() {
        List<EncargoPersonalizado> vencidos =
            encargoRepo.findAprobadosVencidos(LocalDateTime.now(Constants.ZONA_CR));
        for (EncargoPersonalizado e : vencidos) {
            String anterior = e.getEstado();
            e.setEstado(EncargoPersonalizado.ESTADO_VENCIDO);
            encargoRepo.save(e);
            enriquecer(e);
            registrarEvento(e, "VENCIDO", anterior, EncargoPersonalizado.ESTADO_VENCIDO, null);
            emailSender.notificarEncargoVencido(e);
        }
        return vencidos.size();
    }

    private void aplicarPresupuesto(EncargoPersonalizado encargo, EncargoCreateRequest req) {
        String tipo = req.getPresupuestoTipo();
        if (tipo == null || tipo.isBlank() || EncargoPersonalizado.PRESUPUESTO_SIN.equals(tipo)) {
            encargo.setPresupuestoTipo(EncargoPersonalizado.PRESUPUESTO_SIN);
            encargo.setPresupuestoMin(null);
            encargo.setPresupuestoMax(null);
            return;
        }
        if (!EncargoPersonalizado.PRESUPUESTO_RANGO.equals(tipo)) {
            throw new IllegalArgumentException("Tipo de presupuesto inválido");
        }
        Integer min = req.getPresupuestoMin();
        Integer max = req.getPresupuestoMax();
        if (min == null || max == null || min < 1 || max < min) {
            throw new IllegalArgumentException("Indicá un rango de presupuesto válido (mínimo y máximo)");
        }
        encargo.setPresupuestoTipo(EncargoPersonalizado.PRESUPUESTO_RANGO);
        encargo.setPresupuestoMin(min);
        encargo.setPresupuestoMax(max);
    }

    private void registrarEvento(EncargoPersonalizado encargo, String tipo,
                                 String estadoAnterior, String estadoNuevo, String detalle) {
        EncargoEvento ev = new EncargoEvento();
        ev.setEncargo(encargo);
        ev.setTipoEvento(tipo);
        ev.setEstadoAnterior(estadoAnterior);
        ev.setEstadoNuevo(estadoNuevo);
        if (detalle != null) {
            ev.setDetalle(sanitizer.cleanWithLimit(detalle, 1000));
        }
        eventoRepo.save(ev);
    }

    private EncargoPersonalizado cargarYAutorizar(Long id) {
        EncargoPersonalizado encargo = encargoRepo.findById(id)
            .orElseThrow(() -> new RecursoNoEncontradoException("Encargo", id));
        Hibernate.initialize(encargo.getProducto());
        Hibernate.initialize(encargo.getEmpresa());
        companyScope.assertCanAccess(encargo.getEmpresa().getId());
        enriquecer(encargo);
        return encargo;
    }

    private void validarProductoParaCotizacion(Producto producto) {
        if (!Boolean.TRUE.equals(producto.getEsPersonalizado())) {
            throw new IllegalArgumentException("Este producto no acepta encargos personalizados");
        }
        String modo = producto.getModoPrecioPersonalizado();
        if (EncargoPersonalizado.MODO_FIJO.equals(modo)) {
            throw new IllegalArgumentException(
                "Este producto tiene precio fijo: agregalo al carrito con tus imágenes");
        }
        if (!EncargoPersonalizado.MODO_RANGO.equals(modo)
            && !EncargoPersonalizado.MODO_COTIZACION.equals(modo)) {
            throw new IllegalArgumentException("Modo de precio personalizado inválido");
        }
        if (producto.getEmpresa() == null) {
            throw new IllegalStateException("El producto no tiene empresa asociada");
        }
    }

    private void validarReferencias(List<String> imagenes, String notas) {
        boolean tieneImagen = imagenes != null && imagenes.stream()
            .anyMatch(u -> u != null && !u.isBlank());
        boolean tieneNotas = notas != null && !notas.isBlank();
        if (!tieneImagen && !tieneNotas) {
            throw new IllegalArgumentException(
                "Subí al menos una imagen de referencia o escribí notas para el artista");
        }
        if (imagenes != null && imagenes.size() > MAX_IMAGENES) {
            throw new IllegalArgumentException("Máximo " + MAX_IMAGENES + " imágenes de referencia");
        }
        validarRutasImagen(imagenes);
    }

    /** Solo fotos subidas por POST /api/public/encargos/imagenes (privadas) o, por transición, las viejas del bucket. */
    void validarRutasImagen(List<String> imagenes) {
        if (imagenes == null) return;
        String legado = storagePublicUrl == null || storagePublicUrl.isBlank() ? null
            : com.hotclick.service.storage.StorageUrlHelper.sinBarraFinal(storagePublicUrl) + "/" + CARPETA_PRIVADA;
        for (String u : imagenes) {
            if (u == null || u.isBlank()) continue;
            String t = u.trim();
            boolean privada = t.startsWith(RUTA_IMAGEN) && NOMBRE_IMAGEN.matcher(t.substring(RUTA_IMAGEN.length())).matches();
            boolean vieja = legado != null && t.startsWith(legado) && !t.contains("..");
            if (!privada && !vieja) {
                throw new IllegalArgumentException("La imagen de referencia no es válida. Subila de nuevo.");
            }
        }
    }

    /**
     * Foto de referencia privada para el panel. Solo el negocio dueño del encargo o un ADMIN (CompanyScope).
     * Un nombre que no está en ningún encargo da 404, igual que uno de otro negocio.
     * La búsqueda y el chequeo de acceso van en una transacción corta de solo lectura; la descarga
     * del archivo queda fuera para no retener una conexión de la base durante ese IO.
     */
    public byte[] leerImagenReferencia(String nombre) {
        if (nombre == null || !NOMBRE_IMAGEN.matcher(nombre).matches()) {
            throw new RecursoNoEncontradoException("No se encontró la imagen");
        }
        EncargoPersonalizado e = enTransaccionSoloLectura(() -> {
            EncargoPersonalizado encargo = encargoRepo.findFirstByImagenUrl1OrImagenUrl2OrImagenUrl3OrderByIdAsc(
                    RUTA_IMAGEN + nombre, RUTA_IMAGEN + nombre, RUTA_IMAGEN + nombre)
                .orElseThrow(() -> new RecursoNoEncontradoException("No se encontró la imagen"));
            try {
                companyScope.assertCanAccess(encargo.getEmpresa() == null ? null : encargo.getEmpresa().getId());
            } catch (RuntimeException ex) {
                throw new RecursoNoEncontradoException("No se encontró la imagen");
            }
            return encargo;
        });
        return storageService.leerPrivado(CARPETA_PRIVADA + nombre);
    }

    /** Transacción corta de solo lectura alrededor de la consulta. Sin gestor (tests unitarios) corre directo. */
    private <T> T enTransaccionSoloLectura(java.util.function.Supplier<T> accion) {
        if (txManager == null) return accion.get();
        org.springframework.transaction.support.TransactionTemplate t =
            new org.springframework.transaction.support.TransactionTemplate(txManager);
        t.setReadOnly(true);
        return t.execute(st -> accion.get());
    }

    private void validarPrecioEnRango(EncargoPersonalizado encargo, Integer precio) {
        Producto p = encargo.getProducto();
        if (!EncargoPersonalizado.MODO_RANGO.equals(encargo.getModoPrecio())) return;
        Integer min = p.getPrecioPersonalizadoMin();
        Integer max = p.getPrecioPersonalizadoMax();
        if (min != null && precio < min) {
            throw new IllegalArgumentException("El precio está por debajo del mínimo (" + FormatoColones.colones(min) + ")");
        }
        if (max != null && precio > max) {
            throw new IllegalArgumentException("El precio está por encima del máximo (" + FormatoColones.colones(max) + ")");
        }
    }

    private void aplicarImagenes(EncargoPersonalizado encargo, List<String> imagenes) {
        if (imagenes == null) return;
        if (imagenes.size() > 0 && imagenes.get(0) != null) {
            encargo.setImagenUrl1(sanitizer.cleanWithLimit(imagenes.get(0), 500));
        }
        if (imagenes.size() > 1 && imagenes.get(1) != null) {
            encargo.setImagenUrl2(sanitizer.cleanWithLimit(imagenes.get(1), 500));
        }
        if (imagenes.size() > 2 && imagenes.get(2) != null) {
            encargo.setImagenUrl3(sanitizer.cleanWithLimit(imagenes.get(2), 500));
        }
    }

    private PaymentCheckoutRequest.PersonalizacionDTO personalizacionDesdeEncargo(EncargoPersonalizado e) {
        PaymentCheckoutRequest.PersonalizacionDTO p = new PaymentCheckoutRequest.PersonalizacionDTO();
        p.setNotas(e.getNotas());
        p.setTallaSeleccionada(e.getTallaSeleccionada());
        p.setEncargoToken(e.getTokenPublico());
        p.setImagenes(List.of(
            nullToEmpty(e.getImagenUrl1()),
            nullToEmpty(e.getImagenUrl2()),
            nullToEmpty(e.getImagenUrl3())
        ).stream().filter(s -> !s.isBlank()).toList());
        return p;
    }

    private String nullToEmpty(String s) { return s != null ? s : ""; }

    private void enriquecer(EncargoPersonalizado e) {
        if (e.getProducto() != null) {
            Hibernate.initialize(e.getProducto());
            e.setProductoNombre(e.getProducto().getNombreProducto());
            e.setProductoId(e.getProducto().getId());
        }
        if (e.getEmpresa() != null) {
            e.setEmpresaId(e.getEmpresa().getId());
        }
        if (e.getPedido() != null) {
            e.setPedidoId(e.getPedido().getId());
        }
    }

    private void notificarNuevo(EncargoPersonalizado encargo) {
        emailSender.notificarEncargoRecibidoCliente(encargo);
        Empresa empresa = encargo.getEmpresa();
        if (empresa != null) {
            emailSender.notificarNuevoEncargoAlArtista(
                empresa.getCorreoEmpresa(),
                empresa.getNombreComercial() != null ? empresa.getNombreComercial() : empresa.getNombreEmpresa(),
                encargo);
            try {
                telegramNotif.notificarSolicitudEnviada(
                    empresa.getId(), "Encargo personalizado", encargo.getProductoNombre());
            } catch (Exception ex) {
                log.warn("Telegram encargo falló: {}", ex.getClass().getSimpleName());
            }
        }
    }

    private String nombreDeUsuario(Usuario usuario, Pedido pedido) {
        if (pedido != null && pedido.getClienteNombre() != null) return pedido.getClienteNombre();
        if (usuario != null && usuario.getNombre() != null) return usuario.getNombre();
        return "Cliente";
    }

    private String emailDeUsuario(Usuario usuario, Pedido pedido) {
        if (usuario != null && usuario.getCorreo() != null) return usuario.getCorreo();
        return "cliente@hotclick.lat";
    }
}

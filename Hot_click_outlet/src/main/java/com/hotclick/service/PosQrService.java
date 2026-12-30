package com.hotclick.service;

import com.hotclick.model.PosQrSesion;
import com.hotclick.service.pos.PosQrSessionService;
import com.hotclick.service.pos.PosQrVentaService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

/**
 * Lógica de negocio para sesiones de pago QR del POS.
 * El cajero crea la sesión, el cliente escanea y paga (SINPE por ONVO).
 */
@Service
public class PosQrService {

    @Autowired private PosQrSessionService sessionService;
    @Autowired private PosQrVentaService   ventaService;
    @Autowired private com.hotclick.service.pos.PosSinpeOnvoService sinpeOnvo;
    @Autowired private com.hotclick.service.pos.PosTarjetaOnvoService tarjetaOnvo;
    @Autowired private com.hotclick.service.pos.PosQrReciboCorreo recibo;

    /**
     * Crea la sesión y arma el payload del cajero en la misma transacción.
     * Con open-in-view=false, leer empresa LAZY después del commit tira
     * LazyInitializationException y el front nunca recibe el token del QR.
     */
    @Transactional
    public Map<String, Object> crearSesion(Long usuarioId, Long empresaId, Long turnoId,
                                   String metodoPago, List<Map<String, Object>> items,
                                   String notas, Long clienteId, Long bodegaId) {
        return crearSesion(usuarioId, empresaId, turnoId, metodoPago, null, items, notas, clienteId, bodegaId);
    }

    /** Igual, con los métodos que la caja deja elegir al cliente ({@code metodosPago}). */
    @Transactional
    @SuppressWarnings("java:S107")
    public Map<String, Object> crearSesion(Long usuarioId, Long empresaId, Long turnoId,
                                   String metodoPago, Object metodosPago, List<Map<String, Object>> items,
                                   String notas, Long clienteId, Long bodegaId) {
        return crearSesion(usuarioId, empresaId, turnoId, metodoPago, metodosPago, items, notas, clienteId, bodegaId, false);
    }

    /** M4: con {@code facturaElectronica} el total del QR incluye el IVA en régimen simplificado. */
    @Transactional
    @SuppressWarnings("java:S107")
    public Map<String, Object> crearSesion(Long usuarioId, Long empresaId, Long turnoId,
                                   String metodoPago, Object metodosPago, List<Map<String, Object>> items,
                                   String notas, Long clienteId, Long bodegaId, boolean facturaElectronica) {
        return crearSesion(usuarioId, empresaId, turnoId, metodoPago, metodosPago, items, notas, clienteId, bodegaId,
            facturaElectronica, null);
    }

    /** Con el receptor de la factura (ya validado) que capturó el cajero. */
    @Transactional
    @SuppressWarnings("java:S107")
    public Map<String, Object> crearSesion(Long usuarioId, Long empresaId, Long turnoId,
                                   String metodoPago, Object metodosPago, List<Map<String, Object>> items,
                                   String notas, Long clienteId, Long bodegaId, boolean facturaElectronica,
                                   com.hotclick.service.pos.ReceptorFactura receptor) {
        PosQrSesion sesion = sessionService.crearSesion(
            usuarioId, empresaId, turnoId, metodoPago, metodosPago, items, notas, clienteId, bodegaId, facturaElectronica, receptor);
        return sessionService.respuestaCajero(sesion);
    }

    public Map<String, Object> respuestaCajero(PosQrSesion sesion) {
        return sessionService.respuestaCajero(sesion);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getInfoPublica(String token) {
        return sessionService.getInfoPublica(token);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getComprobante(String token) {
        Map<String, Object> comprobante = sessionService.getComprobante(token);
        comprobante.put("reciboPorCorreo", recibo.habilitado());
        return comprobante;
    }

    /** Recibo por correo. Sin @Transactional: el envío va fuera de cualquier transacción. */
    public com.hotclick.service.pos.PosQrReciboCorreo.Resultado enviarRecibo(String token, String correo) {
        return recibo.enviar(token, correo);
    }

    /**
     * SINPE Móvil por ONVO. Sin @Transactional a propósito: el id del intent se guarda antes de confirmarlo
     * y tiene que quedar aunque la confirmación falle, para que el barrido lo cancele.
     */
    public Map<String, Object> iniciarSinpeOnvo(String token, String identificacion, Integer tipoIdentificacion, String telefono) {
        return sinpeOnvo.iniciar(token, identificacion, tipoIdentificacion, telefono);
    }

    /** Tarjeta por la página de pago de ONVO. Sin @Transactional: la llamada a ONVO va fuera de cualquier transacción. */
    public Map<String, Object> iniciarTarjetaOnvo(String token) {
        return tarjetaOnvo.iniciar(token);
    }

    @Transactional
    public String verificarEstado(String token) {
        return ventaService.verificarEstado(token);
    }

    @Transactional
    public Map<String, Object> consultarEstado(String token) {
        return ventaService.consultarEstado(token);
    }


    @Transactional
    public void cancelar(String token, Long empresaId) {
        sessionService.cancelar(token, empresaId);
    }
}

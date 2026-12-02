package com.hotclick.service.catalogo;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;

/**
 * Hallazgo 11: proxy de salida del Chrome headless del importador. Chrome no sale a la red directo: cada petición
 * (la página, sus scripts, fetch/XHR, imágenes, WebSockets) pasa por acá con {@code --proxy-server}.
 *
 * <ul>
 *   <li>Solo {@code CONNECT host:443} (https y wss). HTTP plano y otros puertos → 403.</li>
 *   <li>El host se resuelve UNA vez acá; si alguna IP es interna (loopback, privada, link-local con la
 *       metadata 169.254.169.254, CGNAT, ULA…; ver {@link UrlExternaSegura#esInterna}) → 403.</li>
 *   <li>Se conecta a la IP ya validada, no al nombre: sin rebinding DNS entre validar y conectar.</li>
 *   <li>Topes de conexiones simultáneas, de bytes por túnel y de tiempo sin tráfico.</li>
 * </ul>
 * Escucha solo en 127.0.0.1, en un puerto efímero, y vive lo que dura un render.
 */
final class ProxySalidaNavegador implements Closeable {

    private static final Logger log = LoggerFactory.getLogger(ProxySalidaNavegador.class);
    private static final int MAX_ENCABEZADO = 8 * 1024;
    private static final int MAX_CONEXIONES = 48;
    static final long MAX_BYTES_TUNEL = 25L * 1024 * 1024;
    private static final int TIMEOUT_CONECTAR_MS = 8_000;
    private static final int TIMEOUT_INACTIVO_MS = 20_000;
    /** Hilos de plataforma daemon: E/S de sockets bloqueante y pocos a la vez (tope de conexiones). */
    private static final ThreadFactory HILOS = Thread.ofPlatform().daemon().name("proxy-navegador-", 0).factory();

    private final ServerSocket servidor;
    private final Predicate<InetAddress> esInterna;
    private final Set<Socket> abiertos = ConcurrentHashMap.newKeySet();
    private final AtomicInteger activas = new AtomicInteger();
    private final AtomicInteger bloqueadas = new AtomicInteger();
    private volatile boolean cerrado;

    private ProxySalidaNavegador(Predicate<InetAddress> esInterna) throws IOException {
        this.esInterna = esInterna;
        this.servidor = new ServerSocket();
        servidor.bind(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 64);
        HILOS.newThread(this::aceptar).start();
    }

    static ProxySalidaNavegador iniciar() throws IOException {
        return new ProxySalidaNavegador(UrlExternaSegura::esInterna);
    }

    int puerto() {
        return servidor.getLocalPort();
    }

    /** Peticiones rechazadas (destino interno, http plano, puerto no permitido o petición inválida). */
    int bloqueadas() {
        return bloqueadas.get();
    }

    private void aceptar() {
        while (!cerrado) {
            try {
                Socket cliente = servidor.accept();
                if (activas.incrementAndGet() > MAX_CONEXIONES) {
                    activas.decrementAndGet();
                    cerrarSilencioso(cliente);
                    continue;
                }
                abiertos.add(cliente);
                HILOS.newThread(() -> atender(cliente)).start();
            } catch (IOException e) {
                if (!cerrado) log.debug("[proxy-navegador] accept: {}", e.getClass().getSimpleName());
            }
        }
    }

    private void atender(Socket cliente) {
        try (cliente) {
            cliente.setSoTimeout(TIMEOUT_INACTIVO_MS);
            String peticion = leerEncabezado(cliente.getInputStream());
            InetSocketAddress ip = peticion == null ? null : destinoPermitido(peticion);
            if (ip == null) {
                bloqueadas.incrementAndGet();
                responder(cliente, "403 Forbidden");
                return;
            }
            tunel(cliente, ip);
        } catch (IOException e) {
            log.debug("[proxy-navegador] túnel: {}", e.getClass().getSimpleName());
        } finally {
            abiertos.remove(cliente);
            activas.decrementAndGet();
        }
    }

    private void tunel(Socket cliente, InetSocketAddress ip) throws IOException {
        try (Socket destino = new Socket()) {
            abiertos.add(destino);
            try {
                destino.connect(ip, TIMEOUT_CONECTAR_MS);
                destino.setSoTimeout(TIMEOUT_INACTIVO_MS);
                responder(cliente, "200 Connection Established");
                Thread subida = HILOS.newThread(() -> copiar(cliente, destino));
                subida.start();
                copiar(destino, cliente);
                subida.join(TIMEOUT_INACTIVO_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                abiertos.remove(destino);
            }
        }
    }

    /**
     * Valida la primera línea ({@code CONNECT host:443 HTTP/1.1}) y devuelve la IP pública a la que conectar,
     * o null si no se permite. Paquete-privado para tests.
     */
    InetSocketAddress destinoPermitido(String peticion) {
        String primera = peticion.lines().findFirst().orElse("");
        String[] partes = primera.trim().split("\\s+");
        if (partes.length != 3 || !"CONNECT".equals(partes[0])) return null;
        String autoridad = partes[1];
        int dosPuntos = autoridad.lastIndexOf(':');
        if (dosPuntos <= 0 || !"443".equals(autoridad.substring(dosPuntos + 1))) return null;
        String host = autoridad.substring(0, dosPuntos).toLowerCase(Locale.ROOT);
        if (host.startsWith("[") && host.endsWith("]")) host = host.substring(1, host.length() - 1);
        if (host.isBlank()) return null;
        InetAddress[] ips;
        try {
            ips = UrlExternaSegura.RESOLVER.get().resolver(host);
        } catch (UnknownHostException e) {
            return null;
        }
        if (ips == null || ips.length == 0) return null;
        for (InetAddress ip : ips) {
            if (esInterna.test(ip)) {
                log.info("[proxy-navegador] destino interno bloqueado");
                return null;
            }
        }
        return new InetSocketAddress(ips[0], 443);
    }

    /** Lee hasta la línea vacía que cierra el encabezado (CRLF CRLF o LF LF), con tope de tamaño. */
    private static String leerEncabezado(InputStream in) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        while (buf.size() < MAX_ENCABEZADO) {
            int b = in.read();
            if (b < 0) return null;
            buf.write(b);
            if (b == '\n') {
                String texto = buf.toString(StandardCharsets.ISO_8859_1);
                if (texto.endsWith("\r\n\r\n") || texto.endsWith("\n\n")) return texto;
            }
        }
        return null;
    }

    private static void responder(Socket cliente, String estado) throws IOException {
        OutputStream out = cliente.getOutputStream();
        out.write(("HTTP/1.1 " + estado + "\r\nContent-Length: 0\r\n\r\n").getBytes(StandardCharsets.ISO_8859_1));
        out.flush();
    }

    private static void copiar(Socket origen, Socket destino) {
        byte[] buf = new byte[16 * 1024];
        long total = 0;
        try {
            InputStream in = origen.getInputStream();
            OutputStream out = destino.getOutputStream();
            int n;
            while ((n = in.read(buf)) != -1) {
                total += n;
                if (total > MAX_BYTES_TUNEL) break;
                out.write(buf, 0, n);
                out.flush();
            }
        } catch (SocketException e) {
            // el otro lado cerró: normal al terminar el render
        } catch (IOException e) {
            log.debug("[proxy-navegador] copia: {}", e.getClass().getSimpleName());
        } finally {
            cerrarSilencioso(origen);
            cerrarSilencioso(destino);
        }
    }

    private static void cerrarSilencioso(Socket s) {
        try {
            s.close();
        } catch (IOException ignorada) {
            // ya cerrado
        }
    }

    @Override
    public void close() {
        cerrado = true;
        try {
            servidor.close();
        } catch (IOException ignorada) {
            // ya cerrado
        }
        for (Socket s : abiertos) cerrarSilencioso(s);
        abiertos.clear();
    }
}

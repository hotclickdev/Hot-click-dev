"""Servicio interno "fondo blanco" de HotClick: quita el fondo de una foto con rembg.

Solo se alcanza por la red interna de Docker (sin puerto publicado). No baja URLs ni modelos en
tiempo de ejecución: el modelo viene dentro de la imagen y se verifica al arrancar.

  POST /quitar-fondo   cuerpo = bytes de la imagen (JPG, PNG o WebP), cabecera X-Modelo = modelo esperado
                       -> 200 image/png (recorte con transparencia), cabecera X-Modelo
  GET  /salud          -> 200 {"modelo": "..."}, cabecera X-Modelo

Licencias: rembg es MIT, pero cada modelo tiene la suya. El modelo por defecto de rembg (bria-rmbg) NO es
comercial: por eso el modelo se pasa SIEMPRE explícito y solo se aceptan los de MODELOS_PERMITIDOS.
"""

import io
import json
import logging
import os
import sys
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

# u2net: Apache-2.0 (único permitido). isnet-general-use y birefnet-*: entrenados con DIS5K (no comercial);
# se agregan aquí solo con permiso escrito de los autores de DIS.
MODELOS_PERMITIDOS = frozenset({"u2net"})

MAX_BYTES_ENTRADA = 10 * 1024 * 1024
MAX_PIXELES = 40_000_000
LADO_MAX = int(os.environ.get("FONDO_LADO_MAX", "1024"))

log = logging.getLogger("fondo")


def modelo_configurado(valor):
    """Devuelve el modelo normalizado o lanza ValueError si no está permitido (incluido vacío)."""
    m = (valor or "").strip().lower()
    if m not in MODELOS_PERMITIDOS:
        raise ValueError(f"modelo no permitido: {valor!r}")
    return m


def ruta_modelo(modelo, home):
    return os.path.join(home, "models", modelo, f"{modelo}.onnx")


class Ocupado(Exception):
    """Ya hay una foto en proceso (el backend manda una a la vez; esto frena cualquier otro llamador)."""


class Recortador:
    """Envuelve la sesión de rembg. Una sola inferencia a la vez (cola de 1 trabajo)."""

    def __init__(self, modelo, sesion, quitar):
        self.modelo = modelo
        self._sesion = sesion
        self._quitar = quitar
        self._candado = threading.Lock()

    def recortar(self, datos):
        if not self._candado.acquire(blocking=False):
            raise Ocupado()
        try:
            return self._recortar(datos)
        finally:
            self._candado.release()

    def _recortar(self, datos):
        from PIL import Image, ImageOps

        Image.MAX_IMAGE_PIXELS = MAX_PIXELES
        img = Image.open(io.BytesIO(datos))
        if img.format not in ("JPEG", "PNG", "WEBP"):
            raise ValueError("formato no permitido")
        ancho, alto = img.size
        if ancho <= 0 or alto <= 0 or ancho * alto > MAX_PIXELES:
            raise ValueError("demasiados píxeles")
        img = ImageOps.exif_transpose(img)
        img = img.convert("RGBA") if img.mode in ("RGBA", "LA", "P") else img.convert("RGB")
        img.thumbnail((LADO_MAX, LADO_MAX))
        salida = self._quitar(img, session=self._sesion)
        buf = io.BytesIO()
        salida.save(buf, format="PNG")
        return buf.getvalue()


def crear_manejador(recortador):
    class Manejador(BaseHTTPRequestHandler):
        server_version = "hotclick-fondo"
        sys_version = ""

        def log_message(self, fmt, *args):  # sin IPs ni rutas en los logs
            pass

        def _responder(self, codigo, cuerpo=b"", tipo="application/json"):
            self.send_response(codigo)
            self.send_header("Content-Type", tipo)
            self.send_header("Content-Length", str(len(cuerpo)))
            self.send_header("X-Modelo", recortador.modelo)
            self.end_headers()
            if cuerpo:
                self.wfile.write(cuerpo)

        def _error(self, codigo, mensaje):
            self._responder(codigo, json.dumps({"error": mensaje}).encode())

        def do_GET(self):
            if self.path != "/salud":
                self._error(404, "no encontrado")
                return
            self._responder(200, json.dumps({"modelo": recortador.modelo}).encode())

        def do_POST(self):
            if self.path != "/quitar-fondo":
                self._error(404, "no encontrado")
                return
            pedido = (self.headers.get("X-Modelo") or "").strip().lower()
            if pedido != recortador.modelo:
                self._error(409, "modelo distinto al configurado")
                return
            try:
                largo = int(self.headers.get("Content-Length") or "0")
            except ValueError:
                largo = -1
            if largo <= 0 or largo > MAX_BYTES_ENTRADA:
                self._error(413, "tamaño no permitido")
                return
            datos = self.rfile.read(largo)
            try:
                png = recortador.recortar(datos)
            except Ocupado:
                self._error(503, "ocupado")
                return
            except Exception as e:  # imagen inválida, bomba de píxeles, formato raro
                log.warning("imagen rechazada: %s", type(e).__name__)
                self._error(400, "imagen no procesable")
                return
            self._responder(200, png, "image/png")

    return Manejador


def cargar_recortador(modelo, home):
    ruta = ruta_modelo(modelo, home)
    if not os.path.isfile(ruta):
        raise FileNotFoundError(f"falta el modelo horneado en la imagen: {ruta}")
    from rembg import new_session, remove

    # Siempre con el nombre explícito: new_session() sin argumentos usa bria-rmbg (no comercial).
    sesion = new_session(modelo)
    return Recortador(modelo, sesion, remove)


def main():
    logging.basicConfig(level=logging.INFO, format="%(levelname)s %(name)s %(message)s")
    try:
        modelo = modelo_configurado(os.environ.get("FONDO_MODELO"))
        recortador = cargar_recortador(modelo, os.environ.get("REMBG_HOME", "/opt/rembg"))
    except Exception as e:
        log.error("no arranca: %s", e)
        sys.exit(1)
    puerto = int(os.environ.get("FONDO_PUERTO", "7000"))
    servidor = ThreadingHTTPServer(("0.0.0.0", puerto), crear_manejador(recortador))
    servidor.daemon_threads = True
    log.info("fondo-blanco listo, modelo=%s", modelo)
    servidor.serve_forever()


if __name__ == "__main__":
    main()

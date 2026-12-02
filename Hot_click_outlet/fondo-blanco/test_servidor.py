"""Pruebas del servicio interno de fondo blanco. Solo biblioteca estándar (no necesitan rembg ni Pillow).

    python3 -m unittest discover -s Hot_click_outlet/fondo-blanco -p "test_*.py"
"""

import http.client
import os
import tempfile
import threading
import unittest
from http.server import ThreadingHTTPServer

import servidor


class RecortadorFalso(servidor.Recortador):
    def __init__(self, modelo="u2net", espera=None):
        super().__init__(modelo, None, None)
        self.espera = espera

    def _recortar(self, datos):
        if self.espera is not None:
            self.espera.wait(5)
        if datos == b"mala":
            raise ValueError("no es imagen")
        return b"\x89PNG-falso"


class ModeloTest(unittest.TestCase):
    def test_permitidos(self):
        self.assertEqual(servidor.modelo_configurado("u2net"), "u2net")
        self.assertEqual(servidor.modelo_configurado(" U2NET "), "u2net")
        self.assertEqual(servidor.modelo_configurado("isnet-general-use"), "isnet-general-use")

    def test_rechaza_default_de_rembg_y_otros(self):
        for malo in (None, "", "bria-rmbg", "silueta", "u2netp", "birefnet-general", "birefnet-general-lite"):
            with self.assertRaises(ValueError, msg=malo):
                servidor.modelo_configurado(malo)

    def test_sin_modelo_horneado_no_arranca(self):
        with tempfile.TemporaryDirectory() as vacio:
            with self.assertRaises(FileNotFoundError):
                servidor.cargar_recortador("u2net", vacio)

    def test_ruta_del_modelo(self):
        self.assertEqual(servidor.ruta_modelo("u2net", "/opt/rembg"),
                         os.path.join("/opt/rembg", "models", "u2net", "u2net.onnx"))


class HttpTest(unittest.TestCase):
    def setUp(self):
        self.espera = threading.Event()
        self.espera.set()
        self.rec = RecortadorFalso(espera=self.espera)
        self.srv = ThreadingHTTPServer(("127.0.0.1", 0), servidor.crear_manejador(self.rec))
        self.srv.daemon_threads = True
        threading.Thread(target=self.srv.serve_forever, daemon=True).start()

    def tearDown(self):
        self.espera.set()
        self.srv.shutdown()
        self.srv.server_close()

    def pedir(self, metodo, ruta, cuerpo=None, cabeceras=None):
        c = http.client.HTTPConnection("127.0.0.1", self.srv.server_address[1], timeout=5)
        c.request(metodo, ruta, body=cuerpo, headers=cabeceras or {})
        r = c.getresponse()
        datos = r.read()
        c.close()
        return r, datos

    def test_salud_dice_el_modelo(self):
        r, datos = self.pedir("GET", "/salud")
        self.assertEqual(r.status, 200)
        self.assertEqual(r.getheader("X-Modelo"), "u2net")
        self.assertIn(b"u2net", datos)

    def test_quita_fondo_con_el_modelo_correcto(self):
        r, datos = self.pedir("POST", "/quitar-fondo", b"foto", {"X-Modelo": "u2net"})
        self.assertEqual(r.status, 200)
        self.assertEqual(r.getheader("Content-Type"), "image/png")
        self.assertEqual(r.getheader("X-Modelo"), "u2net")
        self.assertEqual(datos, b"\x89PNG-falso")

    def test_rechaza_otro_modelo_o_sin_modelo(self):
        for cab in ({}, {"X-Modelo": "bria-rmbg"}, {"X-Modelo": "isnet-general-use"}):
            r, _ = self.pedir("POST", "/quitar-fondo", b"foto", cab)
            self.assertEqual(r.status, 409, cab)

    def test_rechaza_cuerpo_vacio_o_enorme(self):
        r, _ = self.pedir("POST", "/quitar-fondo", b"", {"X-Modelo": "u2net"})
        self.assertEqual(r.status, 413)
        r, _ = self.pedir("POST", "/quitar-fondo", b"x",
                          {"X-Modelo": "u2net", "Content-Length": str(servidor.MAX_BYTES_ENTRADA + 1)})
        self.assertEqual(r.status, 413)

    def test_imagen_invalida_da_400(self):
        r, _ = self.pedir("POST", "/quitar-fondo", b"mala", {"X-Modelo": "u2net"})
        self.assertEqual(r.status, 400)

    def test_no_hay_otras_rutas(self):
        self.assertEqual(self.pedir("GET", "/api/remove?url=http://169.254.169.254/")[0].status, 404)
        self.assertEqual(self.pedir("POST", "/api/remove", b"x", {"X-Modelo": "u2net"})[0].status, 404)

    def test_una_foto_a_la_vez(self):
        self.espera.clear()
        resultado = {}

        def primera():
            resultado["r"] = self.pedir("POST", "/quitar-fondo", b"foto", {"X-Modelo": "u2net"})[0].status

        t = threading.Thread(target=primera)
        t.start()
        for _ in range(100):
            if self.rec._candado.locked():
                break
            threading.Event().wait(0.02)
        r, _ = self.pedir("POST", "/quitar-fondo", b"foto", {"X-Modelo": "u2net"})
        self.assertEqual(r.status, 503)
        self.espera.set()
        t.join(5)
        self.assertEqual(resultado["r"], 200)


if __name__ == "__main__":
    unittest.main()

"""Autotest del gate de tandas Java y de que las dos listas de Surefire sean complementarias."""
import importlib.util
import os
import tempfile
import unittest

AQUI = os.path.dirname(os.path.abspath(__file__))
_spec = importlib.util.spec_from_file_location("tandas", os.path.join(AQUI, "java-tandas-surefire.py"))
tandas = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(tandas)


def _lineas(nombre):
    with open(os.path.join(AQUI, nombre), encoding="utf-8") as f:
        return [l.strip() for l in f if l.strip() and not l.startswith("#")]


class ListasTest(unittest.TestCase):
    def test_excluye_es_el_complemento_exacto(self):
        self.assertEqual(_lineas("java-tanda-resto-excluye.txt"),
                         _lineas("java-tanda-integracion-incluye.txt") + ["**/*$*"])

    def test_incluye_solo_toca_integration(self):
        for patron in _lineas("java-tanda-integracion-incluye.txt"):
            self.assertTrue(patron.startswith("**/com/hotclick/integration/**/"), patron)


class GateTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.salida = os.path.join(self.tmp.name, "mvn.log")
        self._maven("[\x1b[1;34mINFO\x1b[m] Tests run: 5, Failures: 0, Errors: 0, Skipped: 1\n")

    def _maven(self, texto):
        with open(self.salida, "w", encoding="utf-8") as f:
            f.write("[INFO] Tests run: 99, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 1 s -- in X\n" + texto)

    def _reporte(self, clase, failures=0):
        with open(os.path.join(self.tmp.name, f"TEST-{clase}.xml"), "w", encoding="utf-8") as f:
            f.write(f'<testsuite name="x" tests="2" failures="{failures}" errors="0"/>')

    def _revisar(self, tanda):
        return tandas.revisar(tanda, self.tmp.name, self.salida)

    def test_valido_cuenta_con_el_total_de_maven(self):
        self._reporte("com.hotclick.service.ATest")
        self._reporte("com.hotclick.integration.StockTest")
        conteos, motivos = self._revisar("resto")
        self.assertEqual(motivos, [])
        self.assertEqual(conteos, {"pruebas": 5, "omitidas": 1, "clases": 2})

    def test_sin_reportes_falla(self):
        self.assertTrue(self._revisar("resto")[1])

    def test_sin_total_de_maven_falla(self):
        self._maven("BUILD SUCCESS\n")
        self._reporte("com.hotclick.service.ATest")
        self.assertTrue(self._revisar("resto")[1])

    def test_clase_de_la_otra_tanda_falla(self):
        self._reporte("com.hotclick.integration.AuthTest")
        self.assertTrue(self._revisar("resto")[1])
        self.assertEqual(self._revisar("integracion")[1], [])

    def test_fallos_fallan(self):
        self._reporte("com.hotclick.service.ATest", failures=1)
        self.assertTrue(self._revisar("resto")[1])


if __name__ == "__main__":
    unittest.main()

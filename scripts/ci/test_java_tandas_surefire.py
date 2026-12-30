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
    def test_incluye_son_los_patrones_por_defecto_dentro_de_integration(self):
        base = "**/com/hotclick/integration/**/"
        self.assertEqual(
            sorted(_lineas("java-tanda-integracion-incluye.txt")),
            sorted(base + p for p in ("Test*.java", "*Test.java", "*Tests.java", "*TestCase.java")))

    def test_excluye_es_el_complemento(self):
        self.assertEqual(_lineas("java-tanda-resto-excluye.txt"),
                         ["**/com/hotclick/integration/**", "**/*$*"])


class GateTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)

    def _reporte(self, clase, tests=2, skipped=0, failures=0, errors=0):
        with open(os.path.join(self.tmp.name, f"TEST-{clase}.xml"), "w", encoding="utf-8") as f:
            f.write(f'<testsuite name="x" tests="{tests}" skipped="{skipped}" '
                    f'failures="{failures}" errors="{errors}"/>')

    def test_valido_cuenta(self):
        self._reporte("com.hotclick.service.ATest", tests=3, skipped=1)
        self._reporte("com.hotclick.config.BTest")
        conteos, motivos = tandas.revisar("resto", self.tmp.name)
        self.assertEqual(motivos, [])
        self.assertEqual(conteos, {"pruebas": 5, "omitidas": 1, "clases": 2})

    def test_sin_reportes_falla(self):
        self.assertTrue(tandas.revisar("resto", self.tmp.name)[1])

    def test_clase_de_la_otra_tanda_falla(self):
        self._reporte("com.hotclick.integration.ATest")
        self.assertTrue(tandas.revisar("resto", self.tmp.name)[1])
        self.assertEqual(tandas.revisar("integracion", self.tmp.name)[1], [])

    def test_fallos_y_errores_fallan(self):
        self._reporte("com.hotclick.service.ATest", failures=1)
        self.assertTrue(tandas.revisar("resto", self.tmp.name)[1])


if __name__ == "__main__":
    unittest.main()

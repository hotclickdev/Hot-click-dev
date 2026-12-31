#!/usr/bin/env python3
"""Gate fail-on-skip de OcasionesConcurrenciaPostgresTest (tope de 3, admin vs IA, idempotencia, alta duplicada)
en PostgreSQL real.

Lee el XML de Surefire de OcasionesConcurrenciaPostgresTest. Exige: el XML existe y es MAS NUEVO que la marca de
inicio, tests == numero exacto de @Test de la clase, los casos esperados presentes y skipped == failures == errors == 0.
No imprime URLs ni contrasenas.
"""
import os
import sys
import xml.etree.ElementTree as ET

# un @Test por caso; si se agrega uno a la clase, se agrega aqui
CASOS = (
    "iaTopeDeTresBajoCarrera",
    "iaIdempotenteBajoCarrera",
    "adminFijarBajoCarrera",
    "adminContraIa",
    "listaVaciaDelAdminBloqueaIa",
    "productosDistintosNoSeCruzan",
    "altaDuplicadaBajoCarrera",
    "desactivadaNoOcupaCupo",
)
GATE = "GATE OCASIONES-CONCURRENCIA-PG"


def fallar(motivo: str) -> int:
    print(f"{GATE} FAIL: {motivo}", file=sys.stderr)
    return 1


def main(ruta: str, marca: str) -> int:
    if not os.path.isfile(ruta):
        return fallar("no hay reporte (el test no corrio)")
    if not os.path.isfile(marca):
        return fallar("falta la marca de inicio")
    if os.path.getmtime(ruta) <= os.path.getmtime(marca):
        return fallar("reporte no mas nuevo que la marca de inicio")
    try:
        raiz = ET.parse(ruta).getroot()
    except (OSError, ET.ParseError) as ex:
        return fallar(f"reporte ilegible ({ex.__class__.__name__})")
    suite = raiz if raiz.tag == "testsuite" else raiz.find("testsuite")
    if suite is None:
        return fallar("el XML no trae testsuite")
    try:
        tests = int(suite.attrib.get("tests", "0"))
        skipped = int(suite.attrib.get("skipped", "0"))
        failures = int(suite.attrib.get("failures", "0"))
        errors = int(suite.attrib.get("errors", "0"))
    except ValueError:
        return fallar("conteos ilegibles")
    casos = [c.attrib.get("name", "").split("(")[0] for c in suite.findall("testcase")]
    omitidos = [c.attrib.get("name", "") for c in suite.findall("testcase") if c.find("skipped") is not None]
    print(f"OcasionesConcurrenciaPostgresTest tests={tests} skipped={skipped} failures={failures} "
          f"errors={errors} casos={','.join(casos)}")
    if tests != len(CASOS) or sorted(casos) != sorted(CASOS) or skipped or failures or errors or omitidos:
        return fallar("OcasionesConcurrenciaPostgresTest tiene que ejecutarse (todos los casos) y pasar")
    print(f"{GATE} PASS")
    return 0


if __name__ == "__main__":
    if len(sys.argv) != 3:
        print("uso: ocasiones-concurrencia-pg-surefire.py <TEST-....xml> <marca-de-inicio>", file=sys.stderr)
        sys.exit(2)
    sys.exit(main(sys.argv[1], sys.argv[2]))

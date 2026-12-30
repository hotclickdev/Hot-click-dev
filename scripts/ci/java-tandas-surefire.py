#!/usr/bin/env python3
"""Revisa los reportes de una tanda de pruebas Java y publica sus conteos.

Uso: java-tandas-surefire.py <integracion|resto> <directorio surefire-reports>

Falla si no hay reportes, si alguno es ilegible, si trae clases de la otra tanda, o si hay failures/errors.
Escribe en $GITHUB_OUTPUT: pruebas_<tanda>, omitidas_<tanda>, clases_<tanda>.
"""
import glob
import os
import sys
import xml.etree.ElementTree as ET

PREFIJO_INTEGRACION = "com.hotclick.integration."
TANDAS = ("integracion", "resto")


def tanda_de(clase):
    return "integracion" if clase.startswith(PREFIJO_INTEGRACION) else "resto"


def revisar(tanda, directorio):
    """Devuelve (conteos, motivos de falla)."""
    conteos = {"pruebas": 0, "omitidas": 0, "clases": 0}
    motivos = []
    for ruta in sorted(glob.glob(os.path.join(directorio, "TEST-*.xml"))):
        clase = os.path.basename(ruta)[len("TEST-"):-len(".xml")]
        try:
            suite = ET.parse(ruta).getroot()
            pruebas, omitidas, fallos, errores = (
                int(suite.attrib[k]) for k in ("tests", "skipped", "failures", "errors"))
        except (ET.ParseError, KeyError, ValueError) as ex:
            motivos.append(f"{clase}: reporte ilegible ({ex.__class__.__name__})")
            continue
        if tanda_de(clase) != tanda:
            motivos.append(f"{clase}: pertenece a la otra tanda (correría dos veces)")
        if fallos or errores:
            motivos.append(f"{clase}: failures={fallos} errors={errores}")
        conteos["pruebas"] += pruebas
        conteos["omitidas"] += omitidas
        conteos["clases"] += 1
    if conteos["pruebas"] == 0:
        motivos.append(f"la tanda {tanda} no ejecutó ninguna prueba")
    return conteos, motivos


def main(tanda, directorio):
    if tanda not in TANDAS:
        print(f"tanda desconocida: {tanda}", file=sys.stderr)
        return 2
    conteos, motivos = revisar(tanda, directorio)
    print(f"tanda={tanda} " + " ".join(f"{k}={v}" for k, v in conteos.items()))
    salida = os.environ.get("GITHUB_OUTPUT")
    if salida:
        with open(salida, "a", encoding="utf-8") as f:
            f.writelines(f"{k}_{tanda}={v}\n" for k, v in conteos.items())
    for m in motivos:
        print(f"GATE TANDAS JAVA FAIL: {m}", file=sys.stderr)
    return 1 if motivos else 0


if __name__ == "__main__":
    if len(sys.argv) != 3:
        print("uso: java-tandas-surefire.py <integracion|resto> <surefire-reports>", file=sys.stderr)
        sys.exit(2)
    sys.exit(main(sys.argv[1], sys.argv[2]))

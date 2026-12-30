#!/usr/bin/env python3
"""Revisa los reportes de una tanda de pruebas Java y publica sus conteos.

Uso: java-tandas-surefire.py <integracion|resto> <directorio surefire-reports> <salida-de-maven>

Falla si no hay reportes, si alguno es ilegible, si trae clases de la otra tanda, si hay failures/errors o si
Maven no imprimió su total. Pruebas y omitidas salen de la línea final de Maven (la suma de los XML puede no
coincidir con ella). Escribe en $GITHUB_OUTPUT: pruebas_<tanda>, omitidas_<tanda>, clases_<tanda>.
"""
import fnmatch
import glob
import os
import re
import sys
import xml.etree.ElementTree as ET

AQUI = os.path.dirname(os.path.abspath(__file__))
PREFIJO_INTEGRACION = "com.hotclick.integration."
TANDAS = ("integracion", "resto")
ANSI = re.compile(r"\x1b\[[0-9;]*m")
# Total de la corrida: no lleva "Time elapsed", a diferencia de las líneas por clase.
TOTAL = re.compile(r"^\[\w+\] Tests run: (\d+), Failures: (\d+), Errors: (\d+), Skipped: (\d+)\s*$")


def patrones_integracion():
    """Nombres de archivo (último tramo) de la lista que usa Surefire: una sola fuente de verdad."""
    with open(os.path.join(AQUI, "java-tanda-integracion-incluye.txt"), encoding="utf-8") as f:
        return [l.strip().rsplit("/", 1)[-1] for l in f if l.strip() and not l.startswith("#")]


def tanda_de(clase):
    if clase.startswith(PREFIJO_INTEGRACION):
        archivo = clase.split("$")[0].rsplit(".", 1)[-1] + ".java"
        if any(fnmatch.fnmatchcase(archivo, p) for p in patrones_integracion()):
            return "integracion"
    return "resto"


def total_de_maven(salida):
    """Última línea de total de Maven, o None."""
    total = None
    with open(salida, encoding="utf-8", errors="replace") as f:
        for linea in f:
            m = TOTAL.match(ANSI.sub("", linea))
            if m:
                total = tuple(int(x) for x in m.groups())
    return total


def revisar(tanda, directorio, salida):
    """Devuelve (conteos, motivos de falla)."""
    conteos = {"pruebas": 0, "omitidas": 0, "clases": 0}
    motivos = []
    for ruta in sorted(glob.glob(os.path.join(directorio, "TEST-*.xml"))):
        clase = os.path.basename(ruta)[len("TEST-"):-len(".xml")]
        try:
            suite = ET.parse(ruta).getroot()
            fallos, errores = (int(suite.attrib[k]) for k in ("failures", "errors"))
        except (ET.ParseError, KeyError, ValueError) as ex:
            motivos.append(f"{clase}: reporte ilegible ({ex.__class__.__name__})")
            continue
        if tanda_de(clase) != tanda:
            motivos.append(f"{clase}: pertenece a la otra tanda (correría dos veces)")
        if fallos or errores:
            motivos.append(f"{clase}: failures={fallos} errors={errores}")
        conteos["clases"] += 1
    if not conteos["clases"]:
        motivos.append(f"la tanda {tanda} no dejó reportes")
    total = total_de_maven(salida) if os.path.isfile(salida) else None
    if total is None:
        motivos.append("Maven no imprimió el total de pruebas")
    else:
        conteos["pruebas"], fallos, errores, conteos["omitidas"] = total
        if not conteos["pruebas"] or fallos or errores:
            motivos.append(f"total de Maven: pruebas={conteos['pruebas']} failures={fallos} errors={errores}")
    return conteos, motivos


def main(tanda, directorio, salida):
    if tanda not in TANDAS:
        print(f"tanda desconocida: {tanda}", file=sys.stderr)
        return 2
    conteos, motivos = revisar(tanda, directorio, salida)
    print(f"tanda={tanda} " + " ".join(f"{k}={v}" for k, v in conteos.items()))
    destino = os.environ.get("GITHUB_OUTPUT")
    if destino:
        with open(destino, "a", encoding="utf-8") as f:
            f.writelines(f"{k}_{tanda}={v}\n" for k, v in conteos.items())
    for m in motivos:
        print(f"GATE TANDAS JAVA FAIL: {m}", file=sys.stderr)
    return 1 if motivos else 0


if __name__ == "__main__":
    if len(sys.argv) != 4:
        print("uso: java-tandas-surefire.py <integracion|resto> <surefire-reports> <salida-maven>", file=sys.stderr)
        sys.exit(2)
    sys.exit(main(*sys.argv[1:]))

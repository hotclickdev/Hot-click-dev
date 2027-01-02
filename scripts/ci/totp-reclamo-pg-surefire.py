#!/usr/bin/env python3
"""Gate fail-on-skip de TotpReclamoPostgresTest: XML fresco, los 2 casos exactos, 0 skipped/fallos/errores."""
import os
import sys
import xml.etree.ElementTree as ET

CASOS = ["conCodigosNuevos_losReemplaza", "sinCodigosNuevos_conservaLosDeLaFila"]


def main(ruta: str, marca: str) -> int:
    try:
        if os.path.getmtime(ruta) <= os.path.getmtime(marca):
            raise ValueError("reporte viejo")
        suite = ET.parse(ruta).getroot()
        casos = sorted(c.attrib.get("name", "").split("(")[0] for c in suite.findall("testcase"))
        malos = [k for k in ("skipped", "failures", "errors") if int(suite.attrib.get(k, "0"))]
        if casos != CASOS or malos:
            raise ValueError(f"casos={casos} con={malos}")
    except (OSError, ET.ParseError, ValueError) as ex:
        print(f"GATE TOTP-PG FAIL: {ex.__class__.__name__}: {ex}", file=sys.stderr)
        return 1
    print("GATE TOTP-PG PASS")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1], sys.argv[2]))

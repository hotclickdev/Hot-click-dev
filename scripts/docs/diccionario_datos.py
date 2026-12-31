#!/usr/bin/env python3
"""Genera el diccionario de datos (Markdown) desde las entidades JPA.

Uso: python scripts/docs/diccionario_datos.py [--salida diccionario.md]
Lee el código, no la base: las tablas sin entidad no aparecen.
"""
import argparse
import pathlib
import re
import sys

MODELOS = pathlib.Path(__file__).resolve().parents[2] / "Hot_click_outlet/src/main/java/com/hotclick/model"
CAMPO = re.compile(r"^\s*(?:private|protected|public)?\s*(?:final\s+)?([\w.]+(?:<[^=;()]*>)?(?:\[\])?)\s+(\w+)\s*(?:=.*)?;")
SIN_COLUMNA = ("@Transient", "@OneToMany", "@ManyToMany", "@Formula")


def _atributo(anotaciones, anotacion, nombre):
    bloque = re.search(anotacion + r"\((.*?)\)(?=\s*(?:@|$))", anotaciones, re.S)
    if not bloque:
        return None
    valor = re.search(r"\b" + nombre + r'\s*=\s*("([^"]*)"|[\w.]+)', bloque.group(1))
    if not valor:
        return None
    return valor.group(2) if valor.group(2) is not None else valor.group(1)


def leer_entidad(fuente, bases=None):
    """Devuelve (tabla, clase, columnas) o None si el archivo no es una entidad.

    `bases` son las columnas de cada @MappedSuperclass, por nombre de clase.
    """
    if not re.search(r"^@Entity\b", fuente, re.M):
        return None
    clase = re.search(r"\bclass\s+(\w+)", fuente).group(1)
    tabla = re.search(r'@Table\s*\(\s*name\s*=\s*"([^"]+)"', fuente)
    columnas = _columnas(fuente)
    padre = re.search(r"\bclass\s+\w+\s+extends\s+(\w+)", fuente)
    if padre:
        propias = {c[0] for c in columnas}
        columnas += [c for c in (bases or {}).get(padre.group(1), []) if c[0] not in propias]
    return (tabla.group(1) if tabla else clase, clase, columnas)


def leer_bases(fuentes):
    """Columnas de cada @MappedSuperclass: {clase: columnas}."""
    return {re.search(r"\bclass\s+(\w+)", f).group(1): _columnas(f)
            for f in fuentes if re.search(r"^@MappedSuperclass\b", f, re.M)}


def _columnas(fuente):
    columnas, anotaciones, nota, parentesis, nivel = [], [], [], 0, 0
    for linea in fuente.split("\n"):
        texto = linea.strip()
        if nivel == 1 and parentesis == 0 and texto.startswith(("/*", "*", "//")):
            limpio = re.sub(r"^(/\*\*?|\*/|\*|//)|\*/$", "", texto).strip()
            if limpio:
                nota.append(limpio)
            continue
        codigo = re.sub(r'\s//[^"]*$', "", texto)
        if nivel == 1 and (parentesis > 0 or codigo.startswith("@")):
            resto = codigo
            if parentesis == 0:
                # Anotación y campo en la misma línea: @Id private Long id;
                partes = re.match(r"^((?:@[\w.]+(?:\((?:[^()]|\([^()]*\))*\))?\s*)+)(.*)$", codigo)
                # Un resto que empieza con "(" es una anotación partida en varias líneas.
                if partes and partes.group(2).startswith("("):
                    partes = None
                resto = partes.group(2) if partes else ""
                anotaciones.append(partes.group(1) if partes else codigo)
            else:
                anotaciones.append(codigo)
                resto = ""
            sin_cadenas = re.sub(r'"[^"]*"', '""', codigo)
            parentesis += sin_cadenas.count("(") - sin_cadenas.count(")")
            if not resto:
                continue
            codigo = resto
        campo = CAMPO.match(codigo) if nivel == 1 else None
        if campo and not re.search(r"\bstatic\b", codigo):
            marcas = " ".join(anotaciones)
            if not any(m in marcas for m in SIN_COLUMNA):
                columnas.append(_columna(campo.group(1), campo.group(2), marcas, " ".join(nota)))
        sin_cadenas = re.sub(r'"[^"]*"', '""', codigo)
        nivel += sin_cadenas.count("{") - sin_cadenas.count("}")
        if texto:
            anotaciones, nota = [], []
    return columnas


def _columna(tipo, campo, marcas, nota):
    relacion = "@ManyToOne" in marcas or "@OneToOne" in marcas
    anotacion = "@JoinColumn" if relacion else "@Column"
    reglas = []
    if re.search(r"@Id\b", marcas):
        reglas.append("clave primaria")
    if _atributo(marcas, anotacion, "nullable") == "false":
        reglas.append("obligatorio")
    if _atributo(marcas, anotacion, "unique") == "true":
        reglas.append("único")
    largo = _atributo(marcas, anotacion, "length")
    if largo:
        reglas.append(f"largo {largo}")
    if relacion:
        reglas.append(f"apunta a {tipo}")
    return (_atributo(marcas, anotacion, "name") or campo, tipo, ", ".join(reglas), nota)


def generar(entidades):
    salida = ["# Diccionario de datos", "",
              "Generado desde las entidades JPA. No editar a mano.", ""]
    for tabla, clase, columnas in sorted(entidades):
        salida += [f"## {tabla}", "", f"Entidad `{clase}`.", "",
                   "| Columna | Tipo | Reglas | Nota |", "|---|---|---|---|"]
        for nombre, tipo, reglas, nota in columnas:
            nota = nota.replace("|", "\\|")
            salida.append(f"| {nombre} | `{tipo}` | {reglas} | {nota} |")
        salida.append("")
    return "\n".join(salida)


def main():
    opciones = argparse.ArgumentParser()
    opciones.add_argument("--salida")
    args = opciones.parse_args()
    fuentes = [f.read_text(encoding="utf-8") for f in MODELOS.rglob("*.java")]
    bases = leer_bases(fuentes)
    entidades = [e for f in fuentes if (e := leer_entidad(f, bases))]
    texto = generar(entidades)
    if args.salida:
        pathlib.Path(args.salida).write_text(texto, encoding="utf-8")
    else:
        sys.stdout.reconfigure(encoding="utf-8")
        print(texto)
    print(f"{len(entidades)} tablas, {sum(len(e[2]) for e in entidades)} columnas", file=sys.stderr)


if __name__ == "__main__":
    main()

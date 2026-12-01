import { useCallback } from 'react'
import { useTranslation } from 'react-i18next'

/** Traductor mínimo (compatible con `t` de i18next) para poder probar sin React. */
type Traductor = (clave: string, opciones: { defaultValue: string }) => string

/**
 * Clave estable de una categoría a partir de su nombre en español: minúsculas, sin tildes y con
 * guiones (mismo criterio que el slug de V151). "Comidas y Bebidas" → "comidas-y-bebidas".
 */
export function claveCategoria(nombre: string): string {
  return nombre
    .normalize('NFD')
    .replace(/[̀-ͯ]/g, '')
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, '-')
    .replace(/^-+|-+$/g, '')
}

/**
 * Nombre visible de una categoría en el idioma activo. Las categorías de plataforma tienen su
 * traducción en `categoriasPlataforma.*` de los locales; las que crea un negocio (sin traducción)
 * se muestran tal cual. En español siempre se respeta el nombre original.
 */
export function nombreCategoriaLocal(
  nombre: string | null | undefined,
  t: Traductor,
  idioma: string | undefined,
): string {
  const base = (nombre ?? '').trim()
  if (!base || !idioma || idioma.startsWith('es')) return base
  const clave = claveCategoria(base)
  if (!clave) return base
  return t(`categoriasPlataforma.${clave}`, { defaultValue: base })
}

/** Hook: función que traduce el nombre de una categoría al idioma activo. */
export function useNombreCategoria(): (nombre: string | null | undefined) => string {
  const { t, i18n } = useTranslation()
  const idioma = i18n.resolvedLanguage ?? i18n.language
  return useCallback(
    (nombre: string | null | undefined) => nombreCategoriaLocal(nombre, (clave, op) => t(clave, op), idioma),
    [t, idioma],
  )
}

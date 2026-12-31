/** Texto del Asesor: respuesta corta, ritmo de escritura y consulta a soporte. Lógica pura, sin React. */

export const MAX_PREGUNTA = 2000
export const MAX_RESUMEN = 2000
export const OCULTO = '[dato oculto]'
const LARGO_CORTO = 280

const negritasCerradas = (s: string) => (s.match(/\*\*/g) ?? []).length % 2 === 0

/** Parte una respuesta larga en lo que se ve primero y lo que queda detrás de «Ver más». */
export function partirRespuesta(texto: string): { corto: string; hayMas: boolean } {
  if (texto.length <= LARGO_CORTO + 80) return { corto: texto, hayMas: false }
  const cortes = [...texto.slice(0, LARGO_CORTO).matchAll(/\n+|[.!?]\s/g)]
    .map((m) => m.index + (m[0].startsWith('\n') ? 0 : 1))
    .filter((i) => i >= 60 && negritasCerradas(texto.slice(0, i)))
  const corte = cortes.at(-1)
  if (corte) return { corto: texto.slice(0, corte).trimEnd(), hayMas: true }
  const espacio = texto.lastIndexOf(' ', LARGO_CORTO)
  const hasta = texto.slice(0, espacio > 0 ? espacio : LARGO_CORTO)
  return { corto: `${negritasCerradas(hasta) ? hasta : hasta.replace(/\*\*(?!.*\*\*)/s, '')}…`, hayMas: true }
}

/** Hasta dónde mostrar en el próximo paso: avanza por palabras enteras y se apura si falta mucho. */
export function siguienteCorte(texto: string, desde: number): number {
  const minimo = desde + Math.max(6, Math.ceil((texto.length - desde) / 30))
  if (minimo >= texto.length) return texto.length
  const espacio = texto.indexOf(' ', minimo)
  return espacio === -1 ? texto.length : espacio
}

const PIDE_SOPORTE = [
  /\b(hablar|comunicarme|contactar|escribir(le)?)\b.{0,20}\b(persona|humano|soporte|agente)\b/,
  /^\W*(soporte|humano|una persona|support|human|suporte|atendente)\W*$/,
  /\b(talk|speak) to (a |an )?(person|human|support|agent)\b/,
  /\bfalar com (uma |um |o )?(pessoa|humano|suporte|atendente)\b/,
]

/** La persona pide que la atienda alguien: se ofrece soporte sin gastar una consulta. */
export function pideSoporte(texto: string): boolean {
  const limpio = texto.toLowerCase().normalize('NFD').replace(/[\u0300-\u036f]/g, '')
  return PIDE_SOPORTE.some((r) => r.test(limpio))
}

const ES_FECHA = /^(\d{4}-\d{1,2}-\d{1,2}|\d{1,2}[/.-]\d{1,2}[/.-]\d{2,4})$/

/** Oculta claves, correos, tarjetas, teléfonos y cédulas. El servidor lo repite: esto evita que salgan del navegador. */
export function enmascarar(texto: string): string {
  return texto
    .replace(/\bbearer\s+[\w.~+/=-]{8,}/gi, OCULTO)
    .replace(/(contrase[nñ]a|\b(?:clave|password|pin|token|api[_ -]?key|secret|cvv|cvc))\s*(?:es|:|=)\s*\S{1,200}/gi, OCULTO)
    .replace(/[\w.%+-]{1,64}@[a-z0-9.-]{1,255}\.[a-z]{2,}/gi, OCULTO)
    .replace(/(?<![\dA-Za-z\-₡¢$])\+?\d[\d ().-]{5,}\d(?![\dA-Za-z])/g, (n) => (
      ES_FECHA.test(n) || n.replace(/\D/g, '').length < 7 ? n : OCULTO
    ))
    .replace(/\b[\w-]{32,}\b/g, (s) => (/\d/.test(s) && /[a-z]/i.test(s) ? OCULTO : s))
}

export type DatosCaso = { resumen: string; negocio: string; plan: string; pantalla: string; version?: string }

/**
 * Título y descripción exactos del ticket: es lo mismo que se muestra en la vista previa. Va en español porque lo lee
 * el equipo de soporte. Sin historial ni cifras consultadas.
 */
export function armarCaso({ resumen, negocio, plan, pantalla, version }: DatosCaso): { titulo: string; descripcion: string } {
  const limpio = enmascarar(resumen.trim())
  const primeraLinea = limpio.split('\n')[0]
  const titulo = primeraLinea.length > 90 ? `${primeraLinea.slice(0, 89)}…` : primeraLinea
  const contexto = [
    'Origen: Asesor', `Negocio: ${negocio}`, 'Rol: Dueño', `Plan: ${plan}`, `Pantalla: ${pantalla}`,
    version ? `Versión: ${version}` : '',
  ].filter(Boolean).join(' · ')
  return { titulo: `[ASESOR] ${titulo}`, descripcion: `${contexto}\n\n${limpio}` }
}

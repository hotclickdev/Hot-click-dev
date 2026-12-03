/**
 * Enlaces que el chat de IA puede mostrar como tocables. Solo dos clases:
 * - https://hotclick.lat (o un subdominio) con cualquier ruta: pago directo, fichas, etc.;
 * - https://wa.me/<dígitos>: el WhatsApp de atención de la tienda.
 * El backend ya filtra la respuesta (FiltroSalidaIa); esto es una segunda barrera en la pantalla:
 * cualquier otro texto, aunque parezca un enlace, queda como texto plano.
 */
export type TrozoTexto = { tipo: 'texto'; texto: string } | { tipo: 'enlace'; texto: string; href: string; externo: boolean }

const CANDIDATO = /https:\/\/[^\s<>"'`()[\]]+/g
const PUNTUACION_FINAL = '.,;:!?¡¿*_~'

function sinPuntuacionFinal(url: string): string {
  let fin = url.length
  while (fin > 0 && PUNTUACION_FINAL.includes(url[fin - 1])) fin--
  return url.slice(0, fin)
}
const WA_ME = /^https:\/\/wa\.me\/\d{8,15}$/

export function enlacePermitido(url: string): { href: string; externo: boolean } | null {
  if (WA_ME.test(url)) return { href: url, externo: true }
  let u: URL
  try {
    u = new URL(url)
  } catch {
    return null
  }
  if (u.protocol !== 'https:' || u.username || u.password || u.port) return null
  const host = u.hostname.toLowerCase()
  if (host !== 'hotclick.lat' && !host.endsWith('.hotclick.lat')) return null
  return { href: u.href, externo: false }
}

export function partirEnlaces(texto: string): TrozoTexto[] {
  const trozos: TrozoTexto[] = []
  let desde = 0
  for (const m of texto.matchAll(CANDIDATO)) {
    const inicio = m.index ?? 0
    const crudo = m[0]
    const sinPunto = sinPuntuacionFinal(crudo)
    const ok = enlacePermitido(sinPunto)
    if (!ok) continue
    if (inicio > desde) trozos.push({ tipo: 'texto', texto: texto.slice(desde, inicio) })
    trozos.push({ tipo: 'enlace', texto: sinPunto, href: ok.href, externo: ok.externo })
    desde = inicio + sinPunto.length
  }
  if (desde < texto.length) trozos.push({ tipo: 'texto', texto: texto.slice(desde) })
  return trozos
}

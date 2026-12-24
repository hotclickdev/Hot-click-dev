import type { OcasionPublica } from '@/services/ocasionesService'

/** Círculo como trazo, para que cada ícono sea solo una lista de `path`. */
function circulo(cx: number, cy: number, r: number): string {
  return `M${cx - r} ${cy}a${r} ${r} 0 1 0 ${2 * r} 0a${r} ${r} 0 1 0 ${-2 * r} 0`
}

const CORAZON = 'M19 14c1.49-1.46 3-3.21 3-5.5A5.5 5.5 0 0 0 16.5 3c-1.76 0-3 .5-4.5 2-1.5-1.5-2.74-2-4.5-2A5.5 5.5 0 0 0 2 8.5c0 2.3 1.5 4.05 3 5.5l7 7Z'

/**
 * Las 12 ocasiones aprobadas por el dueño (23 dic 2026), en orden, con el trazo de su ícono de lucide (licencia ISC).
 * Van copiados porque `lucide-react` no es dependencia del proyecto.
 */
export const OCASIONES = [
  { slug: 'regalar', trazos: ['M4 8h16a1 1 0 0 1 1 1v2a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V9a1 1 0 0 1 1-1z', 'M12 8v13', 'M19 12v7a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2v-7', 'M7.5 8a2.5 2.5 0 0 1 0-5A4.8 8 0 0 1 12 8a4.8 8 0 0 1 4.5-5 2.5 2.5 0 0 1 0 5'] },
  { slug: 'celebrar', trazos: ['M5.8 11.3 2 22l10.7-3.79', 'M4 3h.01', 'M22 8h.01', 'M15 2h.01', 'M22 20h.01', 'm22 2-2.24.75a2.9 2.9 0 0 0-1.96 3.12c.1.86-.57 1.63-1.45 1.63h-.38c-.86 0-1.6.6-1.76 1.44L14 10', 'm22 13-.82-.33c-.86-.34-1.82.2-1.98 1.11c-.11.7-.72 1.22-1.43 1.22H17', 'm11 2 .33.82c.34.86-.2 1.82-1.11 1.98C9.52 4.9 9 5.52 9 6.23V7', 'M11 13c1.93 1.93 2.83 4.17 2 5-.83.83-3.07-.07-5-2-1.93-1.93-2.83-4.17-2-5 .83-.83 3.07.07 5 2Z'] },
  { slug: 'antojo', trazos: ['M12 2a10 10 0 1 0 10 10 4 4 0 0 1-5-5 4 4 0 0 1-5-5', 'M8.5 8.5v.01', 'M16 15.5v.01', 'M12 12v.01', 'M11 17v.01', 'M7 14v.01'] },
  { slug: 'para-mama', trazos: [CORAZON] },
  { slug: 'para-papa', trazos: [circulo(6, 15, 4), circulo(18, 15, 4), 'M14 15a2 2 0 0 0-2-2 2 2 0 0 0-2 2', 'M2.5 13 5 7c.7-1.3 1.4-2 3-2', 'M21.5 13 19 7c-.7-1.3-1.5-2-3-2'] },
  { slug: 'con-amor', trazos: [CORAZON, 'M12 5 9.04 7.96a2.17 2.17 0 0 0 0 3.08c.82.82 2.13.85 3 .07l2.07-1.9a2.82 2.82 0 0 1 3.79 0l2.96 2.66', 'm18 15-2-2', 'm15 18-2-2'] },
  { slug: 'aventura', trazos: [circulo(12, 12, 10), 'm16.24 7.76-1.804 5.411a2 2 0 0 1-1.265 1.265L7.76 16.24l1.804-5.411a2 2 0 0 1 1.265-1.265z'] },
  { slug: 'cuidarme', trazos: ['M9.937 15.5A2 2 0 0 0 8.5 14.063l-6.135-1.582a.5.5 0 0 1 0-.962L8.5 9.936A2 2 0 0 0 9.937 8.5l1.582-6.135a.5.5 0 0 1 .963 0L14.063 8.5A2 2 0 0 0 15.5 9.937l6.135 1.581a.5.5 0 0 1 0 .964L15.5 14.063a2 2 0 0 0-1.437 1.437l-1.582 6.135a.5.5 0 0 1-.963 0z', 'M20 3v4', 'M22 5h-4', 'M4 17v2', 'M5 18H3'] },
  { slug: 'fiesta-en-casa', trazos: ['M9 18V5l12-2v13', circulo(6, 18, 3), circulo(18, 16, 3)] },
  { slug: 'hogar-nuevo', trazos: ['M15 21v-8a1 1 0 0 0-1-1h-4a1 1 0 0 0-1 1v8', 'M3 10a2 2 0 0 1 .709-1.528l7-5.999a2 2 0 0 1 2.582 0l7 5.999A2 2 0 0 1 21 10v9a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z'] },
  { slug: 'mascotas', trazos: [circulo(11, 4, 2), circulo(18, 8, 2), circulo(20, 16, 2), 'M9 10a5 5 0 0 1 5 5v3.5a3.5 3.5 0 0 1-6.84 1.045Q6.52 17.48 4.46 16.84A3.5 3.5 0 0 1 5.5 10Z'] },
  { slug: 'para-hoy', trazos: ['M4 14a1 1 0 0 1-.78-1.63l9.9-10.2a.5.5 0 0 1 .86.46l-1.92 6.02A1 1 0 0 0 13 10h7a1 1 0 0 1 .78 1.63l-9.9 10.2a.5.5 0 0 1-.86-.46l1.92-6.02A1 1 0 0 0 11 14z'] },
] as const satisfies readonly { slug: string; trazos: readonly string[] }[]

export type SlugOcasion = typeof OCASIONES[number]['slug']
export type OcasionInicio = { slug: SlugOcasion; trazos: readonly string[] }

/** Las ocasiones que manda el servidor, en el orden aprobado. Una fuera de la lista aprobada no se muestra. */
export function ocasionesVisibles(delServidor: OcasionPublica[]): OcasionInicio[] {
  const slugs = new Set(delServidor.map((o) => o.slug))
  return OCASIONES.filter((o) => slugs.has(o.slug))
}

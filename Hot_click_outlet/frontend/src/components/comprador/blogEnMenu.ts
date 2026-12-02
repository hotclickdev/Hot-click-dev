/**
 * Blog en el menú: sale mientras no haya artículos publicados (decisión del dueño, 2026-12-01).
 * /blog sigue existiendo con noindex (#701). Con el primer artículo publicado el enlace vuelve solo.
 */

/** Artículos publicados que hacen falta para mostrar el blog en el menú. */
export const MINIMO_ARTICULOS_BLOG_EN_MENU = 1

export function mostrarBlogEnMenu(articulosPublicados: number): boolean {
  return articulosPublicados >= MINIMO_ARTICULOS_BLOG_EN_MENU
}

export type EnlaceFooter = { clave: string; to: string }

const ENLACES_FOOTER: EnlaceFooter[] = [
  { clave: 'sobre', to: '/nosotros' },
  { clave: 'envios', to: '/envios' },
  { clave: 'devoluciones', to: '/devoluciones' },
  { clave: 'contacto', to: '/contacto' },
  { clave: 'terminos', to: '/terminos' },
  { clave: 'privacidad', to: '/privacidad' },
  { clave: 'cookies', to: '/cookies' },
]

const ENLACE_BLOG: EnlaceFooter = { clave: 'blog', to: '/blog' }

/** Enlaces del pie. El blog va después de «Contacto» y solo si hay artículos publicados. */
export function enlacesFooter(articulosPublicados: number): EnlaceFooter[] {
  if (!mostrarBlogEnMenu(articulosPublicados)) return ENLACES_FOOTER
  const despuesDe = ENLACES_FOOTER.findIndex((e) => e.clave === 'contacto') + 1
  return [...ENLACES_FOOTER.slice(0, despuesDe), ENLACE_BLOG, ...ENLACES_FOOTER.slice(despuesDe)]
}

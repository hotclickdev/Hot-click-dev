/** URL canónica del sitio (JSON-LD y Helmet). */
export const SITE_URL = 'https://hotclick.lat'

/** Fecha de última actualización del contenido de envíos. */
export const LAST_UPDATED = '21 de junio de 2026'

/** Datos estructurados de la página de envíos. No alterar el contenido. */
export const shippingJsonLd = {
  '@context': 'https://schema.org',
  '@type': 'WebPage',
  name: 'Logística HotClick — Envíos a todo Costa Rica',
  description: 'Información completa sobre envíos a todo Costa Rica: tiempos de entrega, couriers, costos y zonas de cobertura.',
  url: `${SITE_URL}/envios`,
  inLanguage: 'es-CR',
  isPartOf: { '@type': 'WebSite', name: 'HotClick', url: SITE_URL },
}

// Las preguntas frecuentes de /envios viven en i18n (`comprador.envios.*P` / `*R`), en es, en y pt.

/// <reference types="vite/client" />
/// <reference types="vite-plugin-pwa/client" />

interface ImportMetaEnv {
  readonly VITE_API_PROXY?: string
  readonly VITE_API_PROXY_INSECURE?: string
  readonly VITE_POSTHOG_HOST?: string
  readonly VITE_POSTHOG_PROJECT_TOKEN?: string
  readonly VITE_CLERK_PUBLISHABLE_KEY?: string
  readonly VITE_GA4_ID?: string
  readonly VITE_CLARITY_ID?: string
  readonly VITE_GOOGLE_SITE_VERIFICATION?: string
  readonly VITE_BING_SITE_VERIFICATION?: string
  readonly VITE_SOPORTE_TELEFONO?: string
  readonly VITE_FF_CONTENIDO?: string
  /** Navegación nueva del comprador: solo el valor exacto 'true' la enciende. */
  readonly VITE_FF_NAVEGACION_V2?: string
  /** Descarga de datos del titular («Descargar mis datos»): solo el valor exacto 'true' la enciende. */
  readonly VITE_FF_ARCO_DATOS?: string
  /** «Comprá por ocasión» en el inicio: solo el valor exacto 'true' la enciende (hace falta el endpoint #945). */
  readonly VITE_FF_OCASIONES?: string
  /** Ficha de producto y perfil de tienda nuevos: solo el valor exacto 'true' la enciende. */
  readonly VITE_FF_FICHA_V2?: string
  /** Compra rápida del comprador («Comprar ahora», checkout en una pantalla, «Volver a comprar»): solo 'true' la enciende. */
  readonly VITE_FF_COMPRA_RAPIDA?: string
  /** Copiloto de IA de negocios (Consultas con Hot): solo el valor exacto 'true' lo enciende. */
  readonly VITE_FF_COPILOTO_NEGOCIO?: string
  /** «Encontrar» (buscador fijo, atajos, Tiendas, marca y listado único): solo el valor exacto 'true' lo enciende. */
  readonly VITE_FF_ENCONTRAR_V3?: string
  /** Etiquetas de producto con código de barras (panel del negocio): solo el valor exacto 'true' las enciende. */
  readonly VITE_FF_ETIQUETAS?: string
  /** Paquetes de inventario en la consola de plataforma: solo el valor exacto 'true' los enciende. */
  readonly VITE_FF_PAQUETES_INVENTARIO?: string
  /** Importar productos desde CSV/Excel en el panel del vendedor: solo el valor exacto 'true' lo enciende. */
  readonly VITE_FF_IMPORTAR_PRODUCTOS?: string
  /** Temas de la tienda pública y pantalla «Apariencia de tu tienda»: solo el valor exacto 'true' los enciende. */
  readonly VITE_FF_TEMAS_TIENDA?: string
  /** Solo en desarrollo: apariencia guardada en este navegador, sin backend. */
  readonly VITE_APARIENCIA_SIMULADA?: string
}

interface Window {
  dataLayer?: unknown[]
  gtag?: (...args: unknown[]) => void
}

interface ImportMeta {
  readonly env: ImportMetaEnv
}

/** Mismo `es.json` como módulo aparte (ver `i18n/textosEsResto.ts`). */
declare module '*.json?resto'

import { defineConfig, searchForWorkspaceRoot } from 'vite'
import react from '@vitejs/plugin-react'
import tailwindcss from '@tailwindcss/vite'
import fs from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'
import { VitePWA } from 'vite-plugin-pwa'
import { listaPrecarga, type ChunkPrecarga } from './precargaRutas'
import { NAVIGATE_FALLBACK_DENYLIST } from './src/config/pwaNavigateFallback'

const directorioFrontend = path.dirname(fileURLToPath(import.meta.url))

/** HTTPS solo si hay cert y clave locales. Sin variables, el server sigue en HTTP. No apaga la verificación TLS del proxy. */
function httpsDevLocal(): { key: Buffer; cert: Buffer } | undefined {
  const keyPath = process.env.VITE_DEV_HTTPS_KEY?.trim() ?? ''
  const certPath = process.env.VITE_DEV_HTTPS_CERT?.trim() ?? ''
  if (keyPath === '' && certPath === '') return undefined
  if (keyPath === '' || certPath === '') {
    throw new Error('HTTPS local de QA: definí VITE_DEV_HTTPS_KEY y VITE_DEV_HTTPS_CERT juntos, o ninguno.')
  }
  if (!fs.existsSync(keyPath) || !fs.existsSync(certPath)) {
    throw new Error('HTTPS local de QA: no está el certificado o la clave. No se arranca en HTTP para no disfrazar un TLS a medias.')
  }
  return { key: fs.readFileSync(keyPath), cert: fs.readFileSync(certPath) }
}

function escapeHtmlAttr(value: string) {
  return value.replaceAll('&', '&amp;').replaceAll('"', '&quot;').replaceAll('<', '&lt;')
}

/** Metas GSC/Bing (si hay token de build) y link al feed Merchant para crawlers. */
function injectSiteVerification() {
  return {
    name: 'site-verification-meta',
    transformIndexHtml(html: string) {
      const google = process.env.VITE_GOOGLE_SITE_VERIFICATION?.trim() ?? ''
      const bing = process.env.VITE_BING_SITE_VERIFICATION?.trim() ?? ''
      const tags = [
        google ? `    <meta name="google-site-verification" content="${escapeHtmlAttr(google)}" />` : '',
        bing ? `    <meta name="msvalidate.01" content="${escapeHtmlAttr(bing)}" />` : '',
        '    <link rel="alternate" type="application/rss+xml" title="Google Merchant Center" href="https://hotclick.lat/api/public/feed/shopping.xml" />',
      ].filter(Boolean).join('\n')
      return html.replace('    <!-- HC_SEO_BLOCK_END -->', `${tags}\n    <!-- HC_SEO_BLOCK_END -->`)
    },
  }
}

/** Deja en el index.html qué archivos pide cada ruta de entrada; `/js/arranque.js` los precarga (LCP, N-014). */
function precargaDeRutas() {
  return {
    name: 'precarga-de-rutas',
    transformIndexHtml: {
      order: 'post' as const,
      handler(html: string, ctx: { bundle?: Record<string, { type: string }> }) {
        if (!ctx.bundle) return html
        const chunks = Object.values(ctx.bundle).filter((c) => c.type === 'chunk') as unknown as ChunkPrecarga[]
        const datos = JSON.stringify(listaPrecarga(chunks, html))
        return html.replace('<script async src="/js/arranque.js">', `<script type="application/json" id="hc-precarga">${datos}</script>\n    $&`)
      },
    },
  }
}

/**
 * Aviso de desnudez (nsfwjs): nsfwjs importa `@tensorflow/tfjs` completo y `buffer` (para modelos en base64).
 * Solo para los imports que salen de nsfwjs, se cambian por `tfjsMinimo.ts` (core + layers + WebGL) y un `Buffer`
 * vacío. Todo eso vive en el worker, un chunk aparte que no entra al arranque ni al precache.
 */
function aliasNsfwjs() {
  const dir = path.resolve(directorioFrontend, 'src/utils/avisoDesnudez')
  return {
    name: 'alias-nsfwjs',
    enforce: 'pre' as const,
    resolveId(id: string, importer?: string) {
      if (!importer || !/[\\/]nsfwjs[\\/]/.test(importer)) return null
      if (id === '@tensorflow/tfjs') return path.join(dir, 'tfjsMinimo.ts')
      if (id === 'buffer') return path.join(dir, 'bufferVacio.ts')
      return null
    },
  }
}

/**
 * `es.json?resto` (ver `src/i18n/textosEsResto.ts`) como módulo propio: Vite 8 no convierte un JSON con query,
 * ni al compilar ni en el servidor de desarrollo. Un export por grupo, así cada archivo compilado lleva solo los textos que nombra.
 */
export function textosEsResto() {
  const id = '\0textos-es-resto'
  const archivo = path.resolve(directorioFrontend, 'src/i18n/locales/es.json')
  return {
    name: 'textos-es-resto',
    enforce: 'pre' as const,
    resolveId(origen: string) {
      return origen.endsWith('locales/es.json?resto') ? id : null
    },
    load(this: { addWatchFile: (ruta: string) => void }, modulo: string) {
      if (modulo !== id) return null
      this.addWatchFile(archivo)
      const grupos = Object.entries(JSON.parse(fs.readFileSync(archivo, 'utf8')) as Record<string, unknown>)
      return grupos.map(([grupo, textos]) => `export const ${grupo} = ${JSON.stringify(textos)}`).join('\n')
    },
  }
}

type InfoModulo = (id: string) => { importedIds: readonly string[] } | null

const normalizar = (id: string) => id.replaceAll('\\', '/')

/** Archivos de `src/` que `raiz` importa de forma estática, directa o indirecta (sin contar la propia raíz). */
function importadosPor(raiz: string, info: InfoModulo): Set<string> {
  const vistos = new Set<string>()
  const cola = [...(info(raiz)?.importedIds ?? [])]
  while (cola.length > 0) {
    const id = cola.pop()!
    if (vistos.has(id) || !normalizar(id).includes('/frontend/src/')) continue
    vistos.add(id)
    cola.push(...(info(id)?.importedIds ?? []))
  }
  return vistos
}

/**
 * Junta en un archivo lo que siempre baja junto: `arranque` (lo que importa `main.tsx`) y `marco` (lo que suma `MainLayout`,
 * el marco de las páginas del comprador). Sin esto el inicio pedía ~70 archivos, la mayoría de 1 KB.
 */
function agruparArranque() {
  const ruta = (r: string) => path.resolve(directorioFrontend, 'src', r)
  let grupos: { arranque: Set<string>; marco: Set<string> } | null = null
  return (id: string, info: InfoModulo): string | undefined => {
    const [main, layout] = [ruta('main.tsx'), ruta('layouts/MainLayout.tsx')].map((x) => (info(x) ? x : normalizar(x)))
    grupos ??= { arranque: importadosPor(main, info), marco: importadosPor(layout, info).add(layout) }
    if (grupos.arranque.has(id)) return 'arranque'
    return grupos.marco.has(id) ? 'marco' : undefined
  }
}

const grupoArranque = agruparArranque()

/**
 * Reglas de runtimeCaching del Service Worker. Se declaran fuera para poder
 * probarlas (`swRuntimeCaching.test.ts`): las rutas privadas de productos
 * (admin, POS, fondo blanco, kardex) van en NetworkOnly antes de `api-productos`,
 * y `api-catalog` solo cachea el catálogo público (`/publicas`).
 */
type ReglaCache = {
  urlPattern: ({ url }: { url: URL }) => boolean
  handler: 'NetworkOnly' | 'NetworkFirst' | 'StaleWhileRevalidate' | 'CacheFirst'
  method?: 'POST'
  options?: {
    cacheName?: string
    networkTimeoutSeconds?: number
    expiration?: { maxAgeSeconds: number; maxEntries: number }
    cacheableResponse?: { statuses: number[] }
  }
}

export const reglasRuntimeCaching: ReglaCache[] = [
  // /api/inventario → NetworkOnly: lookup de barcode y stock deben ser en vivo.
  // Cachear aquí mostraría cantidades o matches obsoletos en captura offline.
  {
    urlPattern: ({ url }) => url.pathname.startsWith('/api/inventario'),
    handler: 'NetworkOnly',
  },
  // Rutas privadas de productos: siempre en vivo. Van antes de api-productos
  // para que no queden en el cache obsoleto (admin, POS, fondo blanco, kardex).
  {
    urlPattern: ({ url }) =>
      url.pathname.startsWith('/api/productos/admin') ||
      url.pathname.startsWith('/api/productos/pos') ||
      url.pathname.startsWith('/api/productos/fondo-blanco') ||
      /^\/api\/productos\/\d+\/kardex/.test(url.pathname),
    handler: 'NetworkOnly',
  },
  // Catálogo público: NetworkFirst con cache corto. startsWith('/api/productos')
  // no matchea /api/inventario (regla NetworkOnly arriba).
  {
    urlPattern: ({ url }) => url.pathname.startsWith('/api/productos'),
    handler: 'NetworkFirst',
    options: {
      cacheName: 'api-productos',
      networkTimeoutSeconds: 5,
      expiration: { maxAgeSeconds: 30 * 60, maxEntries: 50 },
      cacheableResponse: { statuses: [0, 200] },
    },
  },
  // Solo el catálogo público (`publicas`) entra en cache; `/api/marcas` y
  // `/api/categorias` autenticados no matchean ninguna regla (quedan en vivo).
  {
    urlPattern: ({ url }) =>
      url.pathname.startsWith('/api/marcas/publicas') ||
      url.pathname.startsWith('/api/categorias/publicas'),
    handler: 'StaleWhileRevalidate',
    options: {
      cacheName: 'api-catalog',
      expiration: { maxAgeSeconds: 60 * 60, maxEntries: 20 },
      cacheableResponse: { statuses: [0, 200] },
    },
  },
  {
    urlPattern: ({ url }) => url.hostname.includes('supabase.co'),
    handler: 'CacheFirst',
    options: {
      cacheName: 'supabase-images',
      expiration: { maxAgeSeconds: 7 * 24 * 60 * 60, maxEntries: 200 },
      cacheableResponse: { statuses: [0, 200] },
    },
  },
  {
    urlPattern: ({ url }) => url.pathname.startsWith('/api/img'),
    handler: 'CacheFirst',
    options: {
      cacheName: 'hc-img-proxy',
      expiration: { maxAgeSeconds: 7 * 24 * 60 * 60, maxEntries: 300 },
      cacheableResponse: { statuses: [0, 200] },
    },
  },
  {
    urlPattern: ({ url }) => url.pathname.startsWith('/api/admin/ai'),
    handler: 'NetworkOnly',
    method: 'POST',
  },
]

export default defineConfig({
  worker: {
    format: 'es',
    plugins: () => [aliasNsfwjs()],
    rollupOptions: {
      output: {
        // Prefijo fijo: el precache del service worker lo excluye (son ~1 MB que solo usa quien sube fotos).
        entryFileNames: 'assets/aviso-desnudez-[name]-[hash].js',
        chunkFileNames: 'assets/aviso-desnudez-[name]-[hash].js',
      },
    },
  },
  plugins: [
    aliasNsfwjs(),
    textosEsResto(),
    injectSiteVerification(),
    precargaDeRutas(),
    react(),
    tailwindcss(),
    VitePWA({
      registerType: 'prompt',
      injectRegister: null,
      manifest: {
        name: 'HotClick',
        short_name: 'HotClick',
        description: 'Marketplace costarricense — comprá y vendé en un solo lugar',
        start_url: '/',
        scope: '/',
        display: 'standalone',
        orientation: 'any',
        background_color: '#F8F9FB',
        theme_color: '#E73B33',
        lang: 'es-CR',
        // any: app-icon. maskable: asset con safe-zone (~20%) para Android.
        icons: [
          { src: '/favicon-192.png', sizes: '192x192', type: 'image/png', purpose: 'any' },
          { src: '/brand/app-icon.png', sizes: '512x512', type: 'image/png', purpose: 'any' },
          { src: '/apple-touch-icon.png', sizes: '180x180', type: 'image/png', purpose: 'any' },
          {
            src: '/brand/app-icon-maskable-512.png',
            sizes: '512x512',
            type: 'image/png',
            purpose: 'maskable',
          },
        ],
        // Cada url debe ser una ruta viva (la prueba `pwaAtajos.test.ts` lo comprueba). Los atajos viejos de inventario
        // (`/admin/inventario/*`) cayeron con el panel `/admin` antiguo. `/admin/*` se reparte por rol; sin sesión pide login.
        shortcuts: [
          {
            name: 'Abrir caja',
            short_name: 'Caja',
            url: '/caja',
            icons: [{ src: '/favicon-192.png', sizes: '192x192', type: 'image/png' }],
          },
          {
            name: 'Pedidos',
            short_name: 'Pedidos',
            url: '/admin/pedidos',
            icons: [{ src: '/favicon-192.png', sizes: '192x192', type: 'image/png' }],
          },
        ],
      },
      workbox: {
        // false: el usuario confirma update (banner). Evita reload mid-wizard.
        skipWaiting: false,
        clientsClaim: true,
        globPatterns: ['**/*.{js,css,html,png}', '*.svg'],
        // email/: íconos de los correos, no son de la app. Si un precache falla, el SW no se instala (QA-PROD-2).
        // assets/aviso-desnudez-* y assets/modelos/: TensorFlow.js y el modelo nsfwjs se bajan solo al elegir una foto.
        // para-negocios/: landing estática servida por Spring (LandingParaNegociosController), no es de la app.
        globIgnores: ['**/node_modules/**', 'brand/**', 'admin/**', 'email/**', 'assets/aviso-desnudez-*', 'assets/modelos/**', 'para-negocios/**'],
        // Sin esto, el SW respondería /para-negocios con el index.html de la SPA.
        navigateFallbackDenylist: NAVIGATE_FALLBACK_DENYLIST,
        runtimeCaching: reglasRuntimeCaching,
      },
      devOptions: {
        enabled: false,
      },
    }),
  ],
  resolve: {
    alias: {
      '@': path.resolve(directorioFrontend, './src'),
    },
    extensions: ['.mjs', '.mts', '.ts', '.tsx', '.jsx', '.js', '.json'],
  },
  server: {
    port: 3000,
    https: httpsDevLocal(),
    // `src/config/tiemposEnvio.ts` importa la config compartida con el backend (D13).
    fs: { allow: [searchForWorkspaceRoot(directorioFrontend), path.resolve(directorioFrontend, '../src/main/resources/config')] },
    proxy: {
      '/api': {
        target: process.env.VITE_API_PROXY || 'http://localhost:8080',
        changeOrigin: true,
        secure: process.env.VITE_API_PROXY_INSECURE !== '1',
        timeout: 120_000,
        proxyTimeout: 120_000,
      },
    },
  },
  build: {
    outDir: '../src/main/resources/static',
    emptyOutDir: true,
    cssMinify: true,
    reportCompressedSize: false,
    rollupOptions: {
      output: {
        manualChunks(id, { getModuleInfo }) {
          // framer-motion sin chunk fijo: el arranque solo usa `MotionConfig`; el motor de animación baja con quien lo usa.
          if (id.includes('node_modules/react-dom') || id.includes('node_modules/react/') || id.includes('node_modules/react-router-dom') || id.includes('node_modules/react-router/')) return 'vendor-react'
          if (id.includes('node_modules/@tanstack')) return 'vendor-query'
          if (id.includes('node_modules/zustand') || id.includes('node_modules/react-i18next') || id.includes('node_modules/i18next') || id.includes('node_modules/axios')) return 'vendor-misc'
          return grupoArranque(id, getModuleInfo)
        },
      },
    },
  },
})

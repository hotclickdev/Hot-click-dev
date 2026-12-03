import i18n, { type BackendModule, type ResourceKey } from 'i18next'
import { initReactI18next } from 'react-i18next'
import es from './locales/es.json'
import { variablesTiemposEnvio } from '@/config/tiemposEnvio'

/**
 * QA 30-nov, M4: solo el español va en el JS inicial (cada idioma pesa ~210 KB sin comprimir).
 * Inglés y portugués se bajan en su propio chunk la primera vez que se eligen; `changeLanguage` espera la carga.
 */
const CARGADORES: Record<string, () => Promise<{ default: ResourceKey }>> = {
  en: () => import('./locales/en.json'),
  pt: () => import('./locales/pt.json'),
}

export const backendIdiomasDiferidos: BackendModule = {
  type: 'backend',
  init() {},
  read(lng, _ns, callback) {
    const cargar = CARGADORES[lng]
    if (!cargar) {
      callback(null, {})
      return
    }
    cargar().then((m) => callback(null, m.default), (e: unknown) => callback(e instanceof Error ? e : new Error(String(e)), null))
  },
}

type UiPersistido = { state?: { language?: string } }

let savedUi: UiPersistido
try {
  savedUi = JSON.parse(localStorage.getItem('hotclick-ui') || '{}') as UiPersistido
} catch {
  savedUi = {}
}
export const IDIOMAS_SOPORTADOS = ['es', 'en', 'pt'] as const
const guardado = savedUi?.state?.language
// Un idioma guardado que no soportamos (o vacío) arranca en español, nunca en otro idioma.
const initialLang = guardado && (IDIOMAS_SOPORTADOS as readonly string[]).includes(guardado) ? guardado : 'es'

void i18n
  .use(backendIdiomasDiferidos)
  .use(initReactI18next)
  .init({
    resources: { es: { translation: es } },
    // es viene en el bundle; en/pt los pide al backend diferido.
    partialBundledLanguages: true,
    lng: initialLang,
    supportedLngs: [...IDIOMAS_SOPORTADOS],
    // Clave que falte en en/pt → español (nunca portugués ni la clave cruda).
    fallbackLng: 'es',
    // D13: los tiempos de envío salen de `config/tiemposEnvio.ts` (una sola fuente).
    interpolation: { escapeValue: false, defaultVariables: variablesTiemposEnvio() },
  })

export default i18n

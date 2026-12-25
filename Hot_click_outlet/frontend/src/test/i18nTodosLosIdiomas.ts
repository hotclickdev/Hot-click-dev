/**
 * Setup de vitest: en la app, en, pt y parte del español se bajan diferidos (QA 30-nov, M4). Los tests leen textos en/pt de forma
 * síncrona (`i18n.t(..., { lng: 'en' })`, `getResource('pt', …)`), así que acá se cargan los tres desde el inicio.
 */
import i18n from '@/i18n'
import es from '@/i18n/locales/es.json'
import en from '@/i18n/locales/en.json'
import pt from '@/i18n/locales/pt.json'

i18n.addResourceBundle('es', 'translation', es, true, false)
i18n.addResourceBundle('en', 'translation', en, true, false)
i18n.addResourceBundle('pt', 'translation', pt, true, false)

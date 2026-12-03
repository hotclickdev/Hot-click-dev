/**
 * Diálogo del aviso de desnudez. Se baja solo cuando una foto da 'dudosa' (import dinámico desde `confirmarFoto`)
 * y se monta en su propia raíz, así sirve también desde servicios sin UI (marcas, cola de captura).
 * Los textos van aparte por idioma, como en/pt desde #709: no suman nada al JS inicial.
 */
import { createRoot } from 'react-dom/client'
// La instancia global de i18next (la que inicia `@/i18n`). Importar `@/i18n` acá partiría el chunk inicial.
import i18n from 'i18next'
import { ConfirmModal } from '@/components/ui/ConfirmModal'
import type { ContextoAviso } from './confirmarFoto'

type Textos = Record<string, string>

const TEXTOS: Record<string, () => Promise<{ default: Textos }>> = {
  es: () => import('./textos/es.json'),
  en: () => import('./textos/en.json'),
  pt: () => import('./textos/pt.json'),
}

async function cargarTextos(): Promise<void> {
  const idioma = (i18n.resolvedLanguage ?? i18n.language ?? 'es').split('-')[0] ?? 'es'
  // Español siempre (es el fallback de i18n); el idioma actual si es otro.
  const idiomas = idioma !== 'es' && TEXTOS[idioma] ? ['es', idioma] : ['es']
  await Promise.all(idiomas.map(async (lng) => {
    if (i18n.getResource(lng, 'translation', 'avisoFoto.titulo')) return
    const { default: textos } = await TEXTOS[lng]()
    i18n.addResourceBundle(lng, 'translation', { avisoFoto: textos }, true, false)
  }))
}

/** true: "Subir igual". false: "Elegir otra" / "No subir la foto", cerrar o Escape. */
export async function mostrarAvisoFoto(contexto: ContextoAviso = {}): Promise<boolean> {
  await cargarTextos()
  // Claves en textos/{es,en,pt}.json (no en i18n/locales): su paridad la cubre avisoDesnudez.test.ts.
  const texto = (clave: string) => i18n.t(`avisoFoto.${clave}`)
  const contenedor = document.createElement('div')
  document.body.appendChild(contenedor)
  const raiz = createRoot(contenedor)

  return new Promise<boolean>((resolve) => {
    let resuelto = false
    const decidir = (subir: boolean) => {
      if (resuelto) return
      resuelto = true
      raiz.unmount()
      contenedor.remove()
      resolve(subir)
    }
    raiz.render(
      <ConfirmModal
        open
        variante="clasica"
        title={texto('titulo')}
        message={(
          <>
            <span className="block">{texto('mensaje')}</span>
            <span className="mt-2 block text-xs">{texto('privacidad')}</span>
          </>
        )}
        confirmLabel={texto('subirIgual')}
        cancelLabel={texto(contexto.sinReemplazo ? 'noSubir' : 'elegirOtra')}
        onConfirm={() => decidir(true)}
        onClose={() => decidir(false)}
      />,
    )
  })
}

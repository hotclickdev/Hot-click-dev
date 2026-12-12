import { useTranslation } from 'react-i18next'
import FormularioBusqueda from './FormularioBusqueda'
import type { FormularioBusquedaProps } from './FormularioBusqueda'

const D = 'serviciosPage.digitalizacion'

/** Claves de lo que incluye el servicio (`serviciosPage.digitalizacion.incluye1…7`). */
const INCLUSIONES = ['incluye1', 'incluye2', 'incluye3', 'incluye4', 'incluye5', 'incluye6', 'incluye7'] as const

const BENEFICIOS = ['local', 'codigo', 'listo'] as const

/**
 * Solicitud de digitalización y etiquetado de inventario. Figma solo dibuja la opción en el inicio (`28:1429`):
 * el contenido y el formulario se conservan con el estilo del formulario de `28:1486`.
 */
export default function VistaDigitalizacion(props: FormularioBusquedaProps) {
  const { t } = useTranslation()
  return (
    <div className="flex flex-col leading-[normal]">
      <section className="flex flex-col gap-4 bg-hc-n-0 px-4 py-5 lg:mt-6 lg:rounded-[16px]">
        <p className="text-[15px] font-medium leading-[22px] text-hc-n-900">
          {t(`${D}.intro`)}
        </p>
        <ul className="grid grid-cols-1 gap-2 sm:grid-cols-3">
          {BENEFICIOS.map((b) => (
            <li key={b} className="flex flex-col gap-0.5 rounded-[12px] border border-hc-n-200 p-3">
              <span className="text-[13px] font-semibold text-hc-n-900">{t(`${D}.${b}Titulo`)}</span>
              <span className="text-[12px] leading-4 text-hc-n-600">{t(`${D}.${b}Texto`)}</span>
            </li>
          ))}
        </ul>
        <details className="rounded-[12px] border border-hc-n-200 px-3 py-2">
          <summary className="flex min-h-[40px] cursor-pointer items-center text-[13px] font-semibold text-hc-blue-600">{t(`${D}.incluyeTitulo`)}</summary>
          <ul className="flex flex-col gap-[6px] pb-2 pt-1">
            {INCLUSIONES.map((item) => (
              <li key={item} className="flex gap-2 text-[13px] leading-[18px] text-hc-n-600">
                <span aria-hidden="true" className="shrink-0 font-bold text-hc-blue-600">·</span>
                {t(`${D}.${item}`)}
              </li>
            ))}
          </ul>
          <p className="pb-2 text-[12px] leading-[17px] text-hc-n-600">
            {t(`${D}.codigosNota`)}
          </p>
        </details>
        <p className="text-[13px] text-hc-n-600">{t(`${D}.completa`)}</p>
      </section>

      <FormularioBusqueda
        {...props}
        etiquetaEnviar={t(`${D}.enviar`)}
        descLabel={t(`${D}.descLabel`)}
        descPh={t(`${D}.descPh`)}
        fotosLabel={t(`${D}.fotosLabel`)}
        ocultarPresupuesto
        nota={null}
      />
    </div>
  )
}

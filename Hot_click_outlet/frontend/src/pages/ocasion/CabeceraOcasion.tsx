import { useTranslation } from 'react-i18next'

/**
 * Portada de la ocasión: círculo con la inicial (el ícono final se define aparte), título, frase y cantidades.
 * Las cantidades solo salen cuando ya cargaron, para no mostrar «0» falsos.
 */
export default function CabeceraOcasion({ nombre, productos, negocios }: {
  nombre: string
  productos: number | null
  negocios: number | null
}) {
  const { t } = useTranslation()
  return (
    <header className="flex items-center gap-4 rounded-[16px] border border-hc-n-200 bg-hc-n-0 p-4 lg:gap-6 lg:p-8">
      <span aria-hidden="true" className="flex size-14 shrink-0 items-center justify-center rounded-full bg-hc-blue-50 font-display text-[24px] font-bold leading-none text-hc-blue-600 lg:size-20 lg:text-[32px]">
        {nombre.trim().charAt(0).toUpperCase()}
      </span>
      <div className="flex min-w-0 flex-col gap-2">
        <h1 className="font-display text-[24px] font-bold leading-tight text-hc-n-900 [overflow-wrap:anywhere] lg:text-[34px]">{nombre}</h1>
        <p className="max-w-[52ch] text-[14px] leading-[21px] text-hc-n-600 lg:text-[16px] lg:leading-6">{t('ocasionPagina.frase')}</p>
        {(productos !== null || negocios !== null) && (
          <ul className="flex flex-wrap gap-2 pt-1 text-[13px] font-semibold leading-[normal] text-hc-n-900">
            {negocios !== null && <li className="rounded-full border border-hc-n-200 px-3 py-[6px]">{t('ocasionPagina.negocios', { count: negocios })}</li>}
            {productos !== null && <li className="rounded-full border border-hc-n-200 px-3 py-[6px]">{t('ocasionPagina.productos', { count: productos })}</li>}
          </ul>
        )}
      </div>
    </header>
  )
}

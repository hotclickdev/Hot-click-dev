import { useTranslation } from 'react-i18next'
import AtajosEncontrar from './AtajosEncontrar'

/**
 * Cabecera corta del inicio con «Encontrar»: una línea de título y los atajos. El buscador, la cámara y el asistente
 * ya están fijos en el encabezado; con esto las pestañas Tiendas / Productos / Explorar caben en la primera pantalla.
 */
export default function CabeceraEncontrar() {
  const { t } = useTranslation()
  return (
    <section aria-labelledby="encontrar-titulo" className="flex flex-col gap-3 bg-hc-n-0 px-4 pb-3 pt-4 lg:flex-row lg:items-center lg:justify-between lg:gap-8 lg:px-8 lg:py-5 xl:px-[max(120px,calc((100%_-_1200px)/2))]">
      <h2 id="encontrar-titulo" className="font-display text-[20px] font-bold leading-[26px] tracking-normal text-hc-n-900 lg:text-[26px] lg:leading-[32px]">
        {t('encontrarV3.inicio.titulo')}
      </h2>
      <AtajosEncontrar />
    </section>
  )
}

import { useEffect, useMemo, useRef } from 'react'
import { useLocation } from 'react-router-dom'
import { useQuery } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import TextoConCifra from '@/components/ui/CifraAnimada'
import Spinner from '@/components/ui/Spinner'
import type { Producto } from '@/types/producto'
import { useDatosInicio } from '../compra/useDatosInicio'
import { ANCLA_TIENDAS } from '../inicio/destinosInicio'
import { useCatalogoInicio } from '../inicio/useCatalogoInicio'
import { TOPE_TIENDAS, useNegociosPublicos } from '../inicio/useNegociosPublicos'
import BuscadorTiendas from './BuscadorTiendas'
import MapaProvincias from './MapaProvincias'
import TarjetaColeccion from './TarjetaColeccion'
import { armarColecciones } from './coleccionesHelpers'
import { provinciasService } from './provinciasHelpers'

const VIGENCIA_MS = 60_000

function BloqueColecciones({ catalogo, destacados, cargando }: Readonly<{ catalogo: Producto[]; destacados: Producto[]; cargando: boolean }>) {
  const { t } = useTranslation()
  const colecciones = useMemo(() => armarColecciones(catalogo, destacados), [catalogo, destacados])
  if (cargando) return <div className="flex justify-center py-16"><Spinner variante="figma" /></div>
  if (colecciones.length === 0) return null
  return (
    <section aria-labelledby="marcas-colecciones" className="flex flex-col gap-3">
      <div className="flex flex-col gap-[2px]">
        <h3 id="marcas-colecciones" className="font-display text-[18px] font-bold leading-[23px] text-hc-n-900 lg:text-[20px]">{t('marcasV2.coleccionesTitulo')}</h3>
        <p className="text-[12px] leading-[16px] text-hc-n-600">{t('marcasV2.coleccionesNota')}</p>
      </div>
      <ul className="grid grid-cols-2 gap-3 lg:grid-cols-4 lg:gap-4">
        {colecciones.map((c, i) => (
          <li key={c.clave} className={`hc-reveal ${i % 2 === 0 ? 'hc-reveal-izq' : 'hc-reveal-der'} min-w-0`}><TarjetaColeccion coleccion={c} /></li>
        ))}
      </ul>
    </section>
  )
}

/**
 * «Tiendas»: buscador por nombre, Colecciones, mapa y provincias. Estaba en la pestaña Marcas; con el reorden del inicio
 * (23 dic 2026) vive en Explorar y se llega con `/?vista=explorar#tiendas`.
 */
export default function BloqueTiendas() {
  const { t } = useTranslation()
  const { hash } = useLocation()
  const ref = useRef<HTMLElement>(null)
  const { destacadosQuery } = useDatosInicio()
  const catalogoQuery = useCatalogoInicio()
  const tiendasQuery = useNegociosPublicos()
  const provinciasQuery = useQuery({
    queryKey: ['marcas', 'provincias'],
    queryFn: ({ signal }) => provinciasService.listar(signal),
    staleTime: VIGENCIA_MS,
  })
  const totalTiendas = tiendasQuery.data?.length ?? 0

  // El router no baja al ancla. Se repite al llegar los datos, porque lo que carga arriba corre el bloque.
  const cargando = catalogoQuery.isPending || provinciasQuery.isPending
  const huboScroll = useRef(false)
  useEffect(() => {
    // Si la persona ya se desplazó (o volvió con «Atrás»), no se le repite el salto.
    const marcar = () => { huboScroll.current = true }
    const eventos = ['wheel', 'touchmove', 'keydown'] as const
    for (const e of eventos) globalThis.addEventListener(e, marcar, { passive: true })
    return () => { for (const e of eventos) globalThis.removeEventListener(e, marcar) }
  }, [])
  useEffect(() => {
    if (hash === `#${ANCLA_TIENDAS}` && !huboScroll.current) ref.current?.scrollIntoView({ behavior: 'instant', block: 'start' })
  }, [hash, cargando])

  return (
    <section ref={ref} id={ANCLA_TIENDAS} aria-labelledby="tiendas-titulo" className="flex scroll-mt-[140px] flex-col gap-6 lg:gap-8">
      <div className="flex flex-col gap-3 lg:flex-row lg:items-end lg:justify-between lg:gap-8">
        <div className="flex flex-col gap-1">
          <h2 id="tiendas-titulo" className="font-display text-[18px] font-bold leading-[23px] text-hc-n-900 lg:text-[22px] lg:leading-[28px]">{t('marcasV2.titulo')}</h2>
          {/* Reserva la línea (18 px) para que el subtítulo no empuje el contenido al llegar (CLS, F5-001). */}
          <p className="min-h-[18px] text-[13px] leading-[18px] text-hc-n-600">
            {totalTiendas > 0 && (
              <TextoConCifra valor={totalTiendas} texto={totalTiendas >= TOPE_TIENDAS ? t('marcasV2.subtituloMas', { count: totalTiendas }) : t('marcasV2.subtitulo', { count: totalTiendas })} />
            )}
          </p>
        </div>
        <BuscadorTiendas className="w-full lg:w-[300px]" />
      </div>
      <BloqueColecciones catalogo={catalogoQuery.data ?? []} destacados={destacadosQuery.data ?? []} cargando={catalogoQuery.isPending} />
      <MapaProvincias provincias={provinciasQuery.data ?? []} catalogo={catalogoQuery.data ?? []} />
    </section>
  )
}

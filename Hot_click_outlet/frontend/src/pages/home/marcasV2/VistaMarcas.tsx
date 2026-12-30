import { useMemo } from 'react'
import TextoConCifra from '@/components/ui/CifraAnimada'
import { useQuery } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import { productService } from '@/services/productService'
import { negocioService } from '@/services/negocioService'
import Spinner from '@/components/ui/Spinner'
import type { Producto } from '@/types/producto'
import HomeSeo from '@/pages/home/HomeSeo'
import BuscadorTiendas from './BuscadorTiendas'
import TarjetaColeccion from './TarjetaColeccion'
import { armarColecciones } from './coleccionesHelpers'
import { NumeroBloque } from './NumeroBloque'
import BloqueAsistente from './BloqueAsistente'
import MapaProvincias from './MapaProvincias'
import { provinciasService } from './provinciasHelpers'

const MARGEN = 'px-4 lg:px-8 xl:px-[max(120px,calc((100%_-_1200px)/2))]'
const VIGENCIA_MS = 60_000
/** Tope del catálogo público por página (`MAX_PAGE_SIZE_PUBLIC`). */
const TAMANO_CATALOGO = 50
/** Tope del directorio público (`DirectorioNegociosService.LIMITE_MAXIMO`). */
export const TOPE_TIENDAS = 200

function listaDePagina(data: unknown): Producto[] {
  if (Array.isArray(data)) return data as Producto[]
  if (data && typeof data === 'object' && 'content' in data) return (data as { content: Producto[] }).content ?? []
  return []
}

function BloqueColecciones({ catalogo, destacados, cargando }: Readonly<{ catalogo: Producto[]; destacados: Producto[]; cargando: boolean }>) {
  const { t } = useTranslation()
  const colecciones = useMemo(() => armarColecciones(catalogo, destacados), [catalogo, destacados])
  if (cargando) return <div className="flex justify-center py-16"><Spinner variante="figma" /></div>
  if (colecciones.length === 0) return null
  return (
    <section aria-labelledby="marcas-colecciones" className="flex flex-col gap-3">
      <div className="flex flex-col gap-[2px]">
        <h2 id="marcas-colecciones" className="flex items-center gap-2 font-display text-[18px] font-bold leading-[23px] text-hc-n-900 lg:text-[20px]">
          <NumeroBloque n={1} />
          {t('marcasV2.coleccionesTitulo')}
        </h2>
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
 * Pestaña Marcas del Mixto 4: «Tiendas» con buscador por nombre y, debajo, los bloques en el orden del prototipo:
 * 1 Colecciones, 2 asistente, 3 mapa con Top 5, 4 provincias plegables (y de ahí la página de cada provincia).
 */
export default function VistaMarcas() {
  const { t } = useTranslation()
  const catalogoQuery = useQuery({
    queryKey: ['marcas', 'catalogo', TAMANO_CATALOGO],
    queryFn: () => productService.getAll(0, TAMANO_CATALOGO).then((r) => listaDePagina(r.data)),
    staleTime: VIGENCIA_MS,
  })
  const destacadosQuery = useQuery({
    queryKey: ['home', 'destacados'],
    queryFn: () => productService.getDestacados().then((r) => r.data),
    staleTime: VIGENCIA_MS,
  })
  const tiendasQuery = useQuery({
    queryKey: ['marcas', 'tiendas', TOPE_TIENDAS],
    queryFn: () => negocioService.buscar({ limite: TOPE_TIENDAS }).then((r) => (Array.isArray(r.data) ? r.data.length : 0)),
    staleTime: VIGENCIA_MS,
  })
  const provinciasQuery = useQuery({
    queryKey: ['marcas', 'provincias'],
    queryFn: ({ signal }) => provinciasService.listar(signal),
    staleTime: VIGENCIA_MS,
  })
  const totalTiendas = tiendasQuery.data ?? 0
  const destacados = destacadosQuery.data ?? []

  return (
    <div className={`flex flex-col gap-6 bg-hc-n-50 py-5 lg:gap-8 lg:py-8 ${MARGEN}`}>
      <HomeSeo destacados={destacados} />
      <div className="flex flex-col gap-3 lg:flex-row lg:items-end lg:justify-between lg:gap-8">
        <div className="flex flex-col gap-1">
          <h1 id="home-titulo" className="font-display text-[24px] font-bold leading-[30px] text-hc-n-900 lg:text-[30px] lg:leading-[36px]">{t('marcasV2.titulo')}</h1>
          {/* Reserva la línea (18 px) para que el subtítulo no empuje el contenido al llegar (CLS, F5-001). */}
          <p className="min-h-[18px] text-[13px] leading-[18px] text-hc-n-600">
            {totalTiendas > 0 && (
              <TextoConCifra valor={totalTiendas} texto={totalTiendas >= TOPE_TIENDAS ? t('marcasV2.subtituloMas', { count: totalTiendas }) : t('marcasV2.subtitulo', { count: totalTiendas })} />
            )}
          </p>
        </div>
        <BuscadorTiendas className="w-full lg:w-[300px]" />
      </div>
      <BloqueColecciones catalogo={catalogoQuery.data ?? []} destacados={destacados} cargando={catalogoQuery.isPending} />
      <BloqueAsistente />
      <MapaProvincias provincias={provinciasQuery.data ?? []} catalogo={catalogoQuery.data ?? []} />
    </div>
  )
}

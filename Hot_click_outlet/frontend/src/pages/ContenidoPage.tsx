import { useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { Helmet } from 'react-helmet-async'
import { useQuery } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import MainLayout from '@/layouts/MainLayout'
import Spinner from '@/components/ui/Spinner'
import EstadoVacio from '@/components/comprador/estados/EstadoVacio'
import { usePublicarMigas } from '@/components/comprador/header/migasContexto'
import { useAgregarConHoja } from '@/components/comprador/useAgregarConHoja'
import { useToast } from '@/components/ui/Toast'
import { contenidoPublicoService, type ContenidoPublico, type ProductoContenido } from '@/services/contenidoPublicoService'
import { IcoBandeja } from '@/pages/perfil/cuenta/iconosCuenta'
import { productService } from '@/services/productService'
import { formatPrice } from '@/utils/format'
import TarjetaContenido from '@/pages/home/navegacionV2/TarjetaContenido'
import AvatarTienda from '@/pages/home/navegacionV2/AvatarTienda'
import ReproductorContenido from '@/pages/contenido/ReproductorContenido'
import ContenidoSeo from '@/pages/contenido/ContenidoSeo'
import { compartirEnlace, guardados, productoMinimo, seguidas, urlMedioSegura } from '@/pages/contenido/contenidoHelpers'

const VIGENCIA_MS = 5 * 60_000
const BOTON_SECUNDARIO = 'flex min-h-[44px] items-center justify-center rounded-full border border-hc-n-200 bg-hc-n-0 px-4 py-2 text-[13px] font-semibold leading-[normal] text-hc-n-900'

function EncabezadoTienda({ c }: { c: ContenidoPublico }) {
  const { t } = useTranslation()
  const [sigue, setSigue] = useState(() => seguidas.esta(c.tienda.slug))
  const logo = urlMedioSegura(c.tienda.logoUrl)
  return (
    <div className="flex items-center gap-3">
      <AvatarTienda nombre={c.tienda.nombre} logoUrl={logo} />
      <div className="flex min-w-0 flex-1 flex-col">
        <Link to={`/tienda/${encodeURIComponent(c.tienda.slug)}`} className="truncate text-[14px] font-semibold leading-[normal] text-hc-n-900">{c.tienda.nombre}</Link>
        <span className="truncate text-[12px] leading-[normal] text-hc-n-600">{t(`navegacionV2.contenido.tipos.${c.tipo}`)}{c.tienda.categoriaNegocio ? ` · ${c.tienda.categoriaNegocio}` : ''}</span>
      </div>
      <button
        type="button"
        aria-pressed={sigue}
        aria-label={t(sigue ? 'navegacionV2.contenido.dejarDeSeguirAria' : 'navegacionV2.contenido.seguirAria', { tienda: c.tienda.nombre })}
        onClick={() => setSigue(seguidas.alternar(c.tienda.slug))}
        className={sigue ? BOTON_SECUNDARIO : 'min-h-[44px] rounded-full bg-hc-primary-boton px-4 py-2 text-[13px] font-semibold leading-[normal] text-hc-n-0 hover:bg-hc-primary-boton-hover active:bg-hc-primary-boton-press'}
      >
        {t(sigue ? 'navegacionV2.contenido.siguiendo' : 'navegacionV2.contenido.seguir')}
      </button>
    </div>
  )
}

function ProductosDelContenido({ c }: { c: ContenidoPublico }) {
  const { t } = useTranslation()
  const toast = useToast()
  const agregarConHoja = useAgregarConHoja()
  const [agregando, setAgregando] = useState<number | null>(null)

  const agregar = async (p: ProductoContenido) => {
    setAgregando(p.id)
    try {
      // Con la ficha completa, el carrito trae stock, paquete de la tienda e impuestos; si no llega, va con lo que trae el contenido.
      const ficha = await productService.getById(p.id).then((r) => r.data).catch(() => null)
      agregarConHoja(ficha ?? productoMinimo(p, c.tienda.nombre, c.tienda.slug))
    } finally {
      setAgregando(null)
    }
  }

  if (c.productos.length === 0) return null
  return (
    <section aria-labelledby="ct-productos" className="flex flex-col gap-3">
      <h2 id="ct-productos" className="font-display text-[18px] font-bold leading-[23px] text-hc-n-900">{t('navegacionV2.contenido.productos')}</h2>
      <ul className="flex flex-col divide-y divide-hc-n-200 rounded-[14px] border border-hc-n-200 bg-hc-n-0">
        {c.productos.slice(0, 3).map((p) => {
          const foto = urlMedioSegura(p.imagenUrl)
          return (
            <li key={p.id} className="flex items-center gap-3 p-3">
              {foto && (
                <Link to={`/productos/${p.id}`} tabIndex={-1} aria-hidden="true" className="size-14 shrink-0 overflow-hidden rounded-[10px] bg-hc-n-100">
                  <img src={foto} alt="" loading="lazy" decoding="async" className="size-full object-cover" />
                </Link>
              )}
              <div className="flex min-w-0 flex-1 flex-col">
                <Link to={`/productos/${p.id}`} className="truncate text-[14px] font-medium leading-[normal] text-hc-n-900">{p.nombre}</Link>
                <span className="truncate text-[12px] leading-[normal] text-hc-n-600">{c.tienda.nombre}</span>
                <span className="font-display text-[15px] font-bold leading-[normal] text-hc-n-900">
                  {formatPrice(p.precio)}<span className="pl-1 font-sans text-[12px] font-normal text-hc-n-600">{t('navegacionV2.contenido.ivaIncluido')}</span>
                </span>
              </div>
              <button
                type="button"
                disabled={agregando === p.id}
                onClick={() => { void agregar(p).then(() => toast({ message: t('navegacionV2.contenido.agregado', { producto: p.nombre, interpolation: { escapeValue: false } }), type: 'success', seCierraSolo: true })) }}
                aria-label={t('navegacionV2.contenido.agregarAria', { producto: p.nombre, interpolation: { escapeValue: false } })}
                className="flex size-11 shrink-0 items-center justify-center rounded-[10px] bg-hc-primary-boton text-[20px] font-semibold leading-none text-hc-n-0 hover:bg-hc-primary-boton-hover active:bg-hc-primary-boton-press disabled:bg-hc-primary-boton-inactivo"
              >
                <span aria-hidden="true">+</span>
              </button>
            </li>
          )
        })}
      </ul>
    </section>
  )
}

function MasContenidos({ actual }: { actual: ContenidoPublico }) {
  const { t } = useTranslation()
  const q = useQuery({
    queryKey: ['contenido-publico', 'mas', actual.id],
    queryFn: () => contenidoPublicoService.listar({ grupo: actual.tienda.categoriaNegocio ?? undefined, size: 7 }),
    staleTime: VIGENCIA_MS,
    retry: false,
  })
  const otros = (q.data?.items ?? []).filter((x) => x.id !== actual.id).slice(0, 6)
  if (otros.length === 0) return null
  return (
    <section aria-labelledby="ct-mas" className="flex flex-col gap-3">
      <h2 id="ct-mas" className="font-display text-[18px] font-bold leading-[23px] text-hc-n-900">{t('navegacionV2.contenido.mas')}</h2>
      <ul className="flex gap-3 overflow-x-auto pb-1 [scrollbar-width:none]">
        {otros.map((x) => <li key={x.id} className="flex"><TarjetaContenido contenido={x} /></li>)}
      </ul>
    </section>
  )
}

function Cuerpo({ c }: { c: ContenidoPublico }) {
  const { t } = useTranslation()
  const toast = useToast()
  const [guardado, setGuardado] = useState(() => guardados.esta(c.id))
  usePublicarMigas({ actual: c.titulo })

  const compartir = async () => {
    const r = await compartirEnlace({ titulo: c.titulo, url: `${globalThis.location.origin}/contenido/${c.id}` })
    if (r === 'copiado') toast({ message: t('navegacionV2.contenido.enlaceCopiado'), type: 'success' })
    else if (r === 'error') toast({ message: t('navegacionV2.contenido.enlaceNoCopiado'), type: 'error' })
  }

  return (
    <article className="mx-auto flex w-full max-w-[720px] flex-col gap-5 px-4 py-4 lg:py-8">
      <ContenidoSeo contenido={c} />
      <ReproductorContenido contenido={c} />
      <header className="flex flex-col gap-3">
        <h1 className="font-display text-[22px] font-bold leading-[28px] text-hc-n-900 [overflow-wrap:anywhere] lg:text-[28px] lg:leading-[34px]">{c.titulo}</h1>
        <EncabezadoTienda c={c} />
        {c.intro && <p className="whitespace-pre-line text-[15px] leading-[23px] text-hc-n-900 [overflow-wrap:anywhere]">{c.intro}</p>}
        <div className="flex flex-wrap gap-2">
          <button type="button" aria-pressed={guardado} onClick={() => setGuardado(guardados.alternar(c.id))} className={BOTON_SECUNDARIO}>
            {t(guardado ? 'navegacionV2.contenido.guardado' : 'navegacionV2.contenido.guardar')}
          </button>
          <button type="button" onClick={() => { void compartir() }} className={BOTON_SECUNDARIO}>{t('navegacionV2.contenido.compartir')}</button>
        </div>
      </header>

      {c.pasos.length > 0 && (
        <section aria-labelledby="ct-pasos" className="flex flex-col gap-3">
          <h2 id="ct-pasos" className="font-display text-[18px] font-bold leading-[23px] text-hc-n-900">{t('navegacionV2.contenido.pasos')}</h2>
          <ol className="flex flex-col gap-3">
            {c.pasos.map((paso, i) => (
              <li key={`${i}-${paso.slice(0, 20)}`} className="flex gap-3">
                <span aria-hidden="true" className="flex size-7 shrink-0 items-center justify-center rounded-full bg-hc-n-100 font-display text-[13px] font-bold text-hc-n-900">{i + 1}</span>
                <p className="min-w-0 flex-1 pt-[3px] text-[15px] leading-[23px] text-hc-n-900 [overflow-wrap:anywhere]">{paso}</p>
              </li>
            ))}
          </ol>
        </section>
      )}

      <ProductosDelContenido c={c} />
      <MasContenidos actual={c} />
    </article>
  )
}

/** Página de un contenido de tienda (`/contenido/:id`): el medio, la tienda, los pasos, guardar y compartir, 3 productos y más contenidos. */
export default function ContenidoPage() {
  const { id } = useParams<{ id: string }>()
  const { t } = useTranslation()
  const q = useQuery({
    queryKey: ['contenido-publico', 'detalle', id],
    queryFn: () => contenidoPublicoService.obtener(id ?? ''),
    enabled: Boolean(id),
    // Cada lectura suma una vista: no se vuelve a pedir al enfocar la ventana.
    staleTime: VIGENCIA_MS,
    refetchOnWindowFocus: false,
    retry: false,
    retryOnMount: false,
  })
  const atras = '/?vista=explorar'
  const titulo = t('navegacionV2.contenido.titulo')

  if (q.isPending) {
    return (
      <MainLayout variante="interna" titulo={titulo} atras={atras}>
        <div className="flex justify-center py-32"><Spinner variante="figma" /></div>
      </MainLayout>
    )
  }
  if (!q.data) {
    if (q.isError) {
      return (
        <MainLayout variante="interna" titulo={titulo} atras={atras}>
          <Helmet><meta name="robots" content="noindex, follow" /></Helmet>
          <div className="bg-hc-n-0 max-lg:min-h-[calc(100dvh-123px)]">
            <EstadoVacio
              nivel="h1"
              tono="azul"
              espaciado="cuenta"
              icono={<IcoBandeja size={28} />}
              titulo={t('common.error')}
              accion={{ texto: t('common.retry'), onClick: () => { if (!q.isFetching) void q.refetch() } }}
            />
          </div>
        </MainLayout>
      )
    }
    return (
      <MainLayout variante="interna" titulo={titulo} atras={atras}>
        <Helmet><meta name="robots" content="noindex, follow" /></Helmet>
        <div className="bg-hc-n-0 max-lg:min-h-[calc(100dvh-123px)]">
          <EstadoVacio
            nivel="h1"
            tono="azul"
            espaciado="cuenta"
            icono={<IcoBandeja size={28} />}
            titulo={t('navegacionV2.contenido.noEncontrado')}
            texto={t('navegacionV2.contenido.noEncontradoNota')}
            accion={{ texto: t('navegacionV2.contenido.irAExplorar'), to: atras }}
          />
        </div>
      </MainLayout>
    )
  }
  return (
    <MainLayout variante="interna" titulo={titulo} atras={atras}>
      <Cuerpo c={q.data} />
    </MainLayout>
  )
}

import { useId, useMemo, useRef, useState, type ReactNode } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import { useToast } from '@/components/ui/Toast'
import { mensajeErrorEmpresa, unwrapEmpresa } from '@/pages/admin/mi-empresa/miEmpresaHelpers'
import { empresaService } from '@/services/empresaService'
import { productService } from '@/services/productService'
import {
  APARIENCIA_VACIA, TIPOS_FONDO, aparienciaTiendaService, errorArchivoFondo, fondoEnRevision, type AparienciaTienda, type FondoModo,
} from '@/services/aparienciaTienda'
import useAuthStore from '@/store/authStore'
import { confirmarAntesDeSubir } from '@/utils/avisoDesnudez/confirmarFoto'
import { formatPrice } from '@/utils/format'
import { textoPrecioProducto } from '@/utils/precioProducto'
import type { Producto } from '@/types/producto'
import type { EmpresaTiendaPublica } from '@/types/tienda'
import MiniaturaTema, { type NegocioMuestra, type ProductoMuestra } from './MiniaturaTema'
import PlantillasTienda from './PlantillasTienda'
import { TEMAS_PERFIL } from './temas'
import VistaPreviaTienda from './VistaPreviaTienda'

const PRODUCTOS_MUESTRA = 3
/** Productos reales que se piden para la vista previa; si hay menos de `PRODUCTOS_VISTA_MIN` se completa con ejemplos. */
const PRODUCTOS_VISTA = 6
const PRODUCTOS_VISTA_MIN = 4
const BOTON_SECUNDARIO = 'min-h-11 rounded-[12px] border border-hc-border bg-hc-surface px-4 text-sm font-semibold text-hc-text disabled:opacity-40'

type DatosMuestra = Omit<NegocioMuestra, 'productos'> & {
  productos: ProductoMuestra[]
  /** Los mismos productos, completos, para la vista previa de la tienda. */
  catalogo: Producto[]
  descripcion?: string
  zonaEnvio?: string | null
}

/** Datos reales del negocio para las miniaturas. Si el catálogo falla, quedan los productos de ejemplo. */
async function cargarMuestra(): Promise<DatosMuestra> {
  const [perfil, catalogo] = await Promise.allSettled([empresaService.getPerfil(), productService.adminGetAll(0, PRODUCTOS_VISTA)])
  const empresa = perfil.status === 'fulfilled' ? unwrapEmpresa(perfil.value.data) : null
  const data = catalogo.status === 'fulfilled' ? catalogo.value.data : []
  const lista = Array.isArray(data) ? data : data.content
  return {
    nombre: empresa?.nombreComercial || empresa?.nombreEmpresa || '',
    tagline: empresa?.tagline,
    logoUrl: empresa?.logoUrl,
    portadaUrl: empresa?.ogImagenUrl,
    categoria: empresa?.categoriaNegocio,
    descripcion: empresa?.descripcion,
    zonaEnvio: empresa?.zonaEnvio,
    catalogo: lista.slice(0, PRODUCTOS_VISTA),
    productos: lista.slice(0, PRODUCTOS_MUESTRA).map((p) => ({
      id: String(p.id), nombre: p.nombre ?? '', precio: textoPrecioProducto(p), imagenUrl: p.imagenUrl,
    })),
  }
}

/** Panel del negocio: «Apariencia de tu tienda» (VITE_FF_TEMAS_TIENDA). Nada cambia en la tienda hasta tocar Guardar. */
export default function AparienciaTiendaPage() {
  const { t } = useTranslation()
  const empresaId = useAuthStore((s) => s.empresaId)
  const claveApariencia = ['apariencia-tienda', empresaId]
  const guardada = useQuery({ queryKey: claveApariencia, queryFn: aparienciaTiendaService.obtener, refetchOnWindowFocus: false })
  const muestra = useQuery({ queryKey: ['apariencia-tienda', 'muestra', empresaId], queryFn: cargarMuestra, refetchOnWindowFocus: false })

  return (
    <main className="px-5 pb-32 pt-8 md:px-12 md:pt-12">
      <div className="md:max-w-[1120px] xl:max-w-[1360px]">
        <h1 className="font-display text-[22px] font-bold text-hc-text md:text-[28px]">{t('aparienciaTienda.titulo')}</h1>
        <p className="mt-0.5 text-sm text-hc-muted">{t('aparienciaTienda.subtitulo')}</p>
        {(guardada.isLoading || muestra.isLoading) && <p role="status" className="mt-6 text-sm text-hc-muted">{t('aparienciaTienda.cargando')}</p>}
        {guardada.isError && (
          <div role="alert" className="mt-6 flex flex-wrap items-center gap-3 text-sm text-hc-text">
            <span>{t('aparienciaTienda.errorCargar')}</span>
            <button type="button" className={BOTON_SECUNDARIO} onClick={() => void guardada.refetch()}>{t('aparienciaTienda.reintentar')}</button>
          </div>
        )}
        {guardada.data && !muestra.isLoading && (
          <Editor key={String(empresaId)} inicial={guardada.data} muestra={muestra.data ?? null} claveCache={claveApariencia} />
        )}
      </div>
    </main>
  )
}

function Editor({ inicial, muestra, claveCache }: { inicial: AparienciaTienda; muestra: DatosMuestra | null; claveCache: unknown[] }) {
  const { t } = useTranslation()
  const toast = useToast()
  const cache = useQueryClient()
  const [guardada, setGuardada] = useState(inicial)
  const [elegida, setElegida] = useState(inicial)
  const negocio = useNegocioMuestra(muestra)
  const { empresaVista, productosVista } = useDatosVista(muestra, negocio.nombre)
  const hayCambios = JSON.stringify(guardada) !== JSON.stringify(elegida)

  const guardar = useMutation({
    mutationFn: aparienciaTiendaService.guardar,
    onSuccess: (nueva) => {
      cache.setQueryData(claveCache, nueva)
      setGuardada(nueva)
      setElegida(nueva)
      toast({ message: t('aparienciaTienda.guardado'), type: 'success' })
    },
    onError: (err: unknown) => toast({ message: mensajeErrorEmpresa(err, t('aparienciaTienda.errorGuardar')), type: 'error' }),
  })

  // Cambiar o quitar la imagen deja atrás el aviso de «rechazada», que era de la anterior.
  const cambiarElegida = (parte: Partial<AparienciaTienda>) =>
    setElegida((prev) => ({ ...prev, ...parte, ...(parte.fondoUrl === undefined ? {} : { fondoRechazado: undefined }) }))

  const elegirTema = (temaId: string | null) => setElegida((prev) => ({ ...prev, temaId }))

  const alAplicarPlantilla = (siguiente: AparienciaTienda) => setElegida((prev) => ({ ...siguiente, fondoRechazado: prev.fondoRechazado }))

  return (
    <>
      <div className="mt-6 grid gap-6 xl:grid-cols-[minmax(0,1fr)_520px] xl:items-start">
        <div className="flex min-w-0 flex-col gap-6 xl:col-start-1 xl:row-start-1">
          <PlantillasTienda apariencia={elegida} categoria={muestra?.categoria} onAplicar={alAplicarPlantilla} />
          <FondoTienda apariencia={elegida} onCambiar={cambiarElegida} />
        </div>

        <div className="min-w-0 xl:sticky xl:top-4 xl:col-start-2 xl:row-span-2 xl:row-start-1">
          <VistaPreviaTienda apariencia={elegida} empresa={empresaVista} nombre={negocio.nombre} productos={productosVista} />
        </div>

        <div className="min-w-0 xl:col-start-1 xl:row-start-2">
          <h2 className="font-display text-[17px] font-bold text-hc-text">{t('aparienciaTienda.elegiTema')}</h2>
          <p className="mt-0.5 text-sm text-hc-muted">{t('aparienciaTienda.cantidadTemas', { total: TEMAS_PERFIL.length })}</p>
          <ul className="mt-4 grid grid-cols-2 gap-3 md:grid-cols-3 md:gap-5" data-testid="galeria-temas">
            <Opcion nombre={t('aparienciaTienda.sinTema')} detalle={t('aparienciaTienda.sinTemaDetalle')} activa={elegida.temaId === null} onElegir={() => elegirTema(null)}>
              <div className="flex aspect-[390/640] items-center justify-center bg-hc-surface-2 p-4 text-center text-sm text-hc-muted">{t('aparienciaTienda.sinTemaVista')}</div>
            </Opcion>
            {TEMAS_PERFIL.map((tema) => (
              <Opcion
                key={tema.id}
                nombre={t(`aparienciaTienda.temas.${tema.id}.nombre`)}
                detalle={t(`aparienciaTienda.temas.${tema.id}.para`)}
                activa={elegida.temaId === tema.id}
                onElegir={() => elegirTema(tema.id)}
              >
                <MiniaturaTema tema={tema} apariencia={elegida} negocio={negocio} />
              </Opcion>
            ))}
          </ul>
        </div>
      </div>

      <div className="sticky bottom-20 z-20 mt-6 flex items-center justify-end gap-3 rounded-[14px] border border-hc-border bg-hc-surface p-3 md:bottom-4">
        <p role="status" className="min-w-0 flex-1 text-sm text-hc-muted">{t(hayCambios ? 'aparienciaTienda.sinGuardar' : 'aparienciaTienda.alDia')}</p>
        <button
          type="button"
          disabled={!hayCambios || guardar.isPending}
          onClick={() => guardar.mutate(elegida)}
          className="min-h-12 rounded-[12px] bg-hc-primary-boton px-6 text-[15px] font-semibold text-white disabled:opacity-40"
        >
          {t(guardar.isPending ? 'aparienciaTienda.guardando' : 'aparienciaTienda.guardar')}
        </button>
      </div>
    </>
  )
}

function useNegocioMuestra(muestra: DatosMuestra | null): NegocioMuestra {
  const { t } = useTranslation()
  return useMemo(() => {
    const productos = [...(muestra?.productos ?? [])]
    for (let n = productos.length; n < PRODUCTOS_MUESTRA; n++) {
      productos.push({ id: `ejemplo-${n}`, nombre: t('aparienciaTienda.productoEjemplo', { numero: n + 1 }), precio: formatPrice(5000 * (n + 1)) })
    }
    return { ...muestra, nombre: muestra?.nombre || t('aparienciaTienda.negocioEjemplo'), productos }
  }, [muestra, t])
}

/** Datos del negocio con la forma de la tienda pública, para la vista previa. Faltan productos: se completan con ejemplos. */
function useDatosVista(muestra: DatosMuestra | null, nombre: string): { empresaVista: EmpresaTiendaPublica; productosVista: Producto[] } {
  const { t } = useTranslation()
  return useMemo(() => {
    const productosVista = [...(muestra?.catalogo ?? [])]
    for (let n = productosVista.length; n < PRODUCTOS_VISTA_MIN; n++) {
      const precio = 5000 * (n + 1)
      productosVista.push({ id: -(n + 1), nombre: t('aparienciaTienda.productoEjemplo', { numero: n + 1 }), precio, precioVenta: precio, stock: 10 } as Producto)
    }
    const empresaVista: EmpresaTiendaPublica = {
      nombreComercial: nombre,
      tagline: muestra?.tagline,
      logoUrl: muestra?.logoUrl,
      ogImagenUrl: muestra?.portadaUrl,
      categoriaNegocio: muestra?.categoria,
      descripcion: muestra?.descripcion,
      zonaEnvio: muestra?.zonaEnvio,
    }
    return { empresaVista, productosVista }
  }, [muestra, nombre, t])
}

function Opcion({ nombre, detalle, activa, onElegir, children }: { nombre: string; detalle: string; activa: boolean; onElegir: () => void; children: ReactNode }) {
  const { t } = useTranslation()
  return (
    <li className={`relative overflow-hidden rounded-[14px] border bg-hc-surface ${activa ? 'border-hc-accent ring-2 ring-hc-accent' : 'border-hc-border'}`}>
      {children}
      <div className="border-t border-hc-border p-3">
        <p className="text-sm font-semibold text-hc-text">{nombre}</p>
        <p className="text-xs text-hc-muted">{detalle}</p>
        {activa && <p className="mt-1 text-xs font-semibold text-hc-accent">{t('aparienciaTienda.elegido')}</p>}
      </div>
      <button type="button" aria-pressed={activa} aria-label={`${nombre}. ${detalle}`} onClick={onElegir} className="absolute inset-0 rounded-[14px]" />
    </li>
  )
}

function FondoTienda({ apariencia, onCambiar }: { apariencia: AparienciaTienda; onCambiar: (parte: Partial<AparienciaTienda>) => void }) {
  const { t } = useTranslation()
  const toast = useToast()
  const idTitulo = useId()
  const entrada = useRef<HTMLInputElement>(null)
  const [subiendo, setSubiendo] = useState(false)
  const sinTema = apariencia.temaId === null

  async function elegirArchivo(file: File | undefined) {
    if (!file) return
    const error = errorArchivoFondo(file)
    if (error) {
      toast({ message: t(`aparienciaTienda.fondo.error.${error}`), type: 'error' })
      return
    }
    setSubiendo(true)
    try {
      if (!(await confirmarAntesDeSubir(file))) return
      onCambiar({ fondoUrl: await aparienciaTiendaService.subirFondo(file) })
    } catch (err: unknown) {
      toast({ message: mensajeErrorEmpresa(err, t('aparienciaTienda.fondo.error.subir')), type: 'error' })
    } finally {
      setSubiendo(false)
    }
  }

  return (
    <section aria-labelledby={idTitulo} className="rounded-[14px] border border-hc-border bg-hc-surface p-4">
      <h2 id={idTitulo} className="font-display text-[17px] font-bold text-hc-text">{t('aparienciaTienda.fondo.titulo')}</h2>
      <p className="mt-0.5 text-sm text-hc-muted">{t(sinTema ? 'aparienciaTienda.fondo.necesitaTema' : 'aparienciaTienda.fondo.ayuda')}</p>
      <input
        ref={entrada}
        type="file"
        accept={TIPOS_FONDO.join(',')}
        className="hidden"
        aria-label={t('aparienciaTienda.fondo.subir')}
        onChange={(e) => {
          void elegirArchivo(e.target.files?.[0])
          e.target.value = ''
        }}
      />
      <div className="mt-3 flex flex-wrap items-center gap-2">
        <button type="button" disabled={sinTema || subiendo} onClick={() => entrada.current?.click()} className={BOTON_SECUNDARIO}>
          {t(etiquetaSubir(subiendo, apariencia.fondoUrl))}
        </button>
        {apariencia.fondoUrl && (
          <>
            <button type="button" disabled={subiendo} onClick={() => onCambiar({ fondoUrl: APARIENCIA_VACIA.fondoUrl, fondoModo: APARIENCIA_VACIA.fondoModo })} className={BOTON_SECUNDARIO}>
              {t('aparienciaTienda.fondo.quitar')}
            </button>
            <ModoFondo modo={apariencia.fondoModo} onCambiar={(fondoModo) => onCambiar({ fondoModo })} />
          </>
        )}
      </div>
      {apariencia.fondoRechazado ? (
        <p role="alert" className="mt-3 text-sm text-hc-text">{t('aparienciaTienda.fondo.rechazada')}</p>
      ) : (
        fondoEnRevision(apariencia.fondoUrl) && <p role="status" className="mt-3 text-sm text-hc-text">{t('aparienciaTienda.fondo.enRevision')}</p>
      )}
    </section>
  )
}

function etiquetaSubir(subiendo: boolean, fondoUrl: string | null): string {
  if (subiendo) return 'aparienciaTienda.fondo.subiendo'
  return fondoUrl ? 'aparienciaTienda.fondo.cambiar' : 'aparienciaTienda.fondo.subir'
}

function ModoFondo({ modo, onCambiar }: { modo: FondoModo; onCambiar: (modo: FondoModo) => void }) {
  const { t } = useTranslation()
  return (
    <div role="group" aria-label={t('aparienciaTienda.fondo.modo')} className="flex rounded-[12px] bg-hc-surface-2 p-1">
      {(['cubrir', 'mosaico'] as const).map((m) => (
        <button
          key={m}
          type="button"
          aria-pressed={modo === m}
          onClick={() => onCambiar(m)}
          className={`min-h-11 rounded-[10px] px-4 text-sm font-semibold ${modo === m ? 'bg-hc-surface text-hc-accent' : 'text-hc-muted'}`}
        >
          {t(`aparienciaTienda.fondo.modos.${m}`)}
        </button>
      ))}
    </div>
  )
}

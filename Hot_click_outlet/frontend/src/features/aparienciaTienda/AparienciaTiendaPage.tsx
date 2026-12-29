import { useEffect, useMemo, useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import { Link, useLocation } from 'react-router-dom'
import { useToast } from '@/components/ui/Toast'
import { fichaV2Activa } from '@/config/featureFlags'
import { mensajeErrorEmpresa, unwrapEmpresa } from '@/pages/admin/mi-empresa/miEmpresaHelpers'
import SelectorEstiloTienda from '@/pages/tienda/SelectorEstiloTienda'
import { esEstiloTienda } from '@/pages/tienda/tiendaTheme'
import { empresaService } from '@/services/empresaService'
import { productService } from '@/services/productService'
import { aparienciaTiendaService, errorArchivoFondo, type AparienciaTienda } from '@/services/aparienciaTienda'
import useAuthStore from '@/store/authStore'
import { confirmarAntesDeSubir } from '@/utils/avisoDesnudez/confirmarFoto'
import type { Producto } from '@/types/producto'
import type { EmpresaTiendaPublica } from '@/types/tienda'
import { COLORES_POR_DEFECTO, coloresValidos, esHexValido, normalizarHex, CLAVES_COLOR, type ColoresMarca } from './colores'
import SeccionColores from './SeccionColores'
import SeccionFondo from './SeccionFondo'
import SeccionIdentidad from './SeccionIdentidad'
import VistaPreviaTienda from './VistaPreviaTienda'

/** Productos reales que se piden para la vista previa; si hay menos de `PRODUCTOS_VISTA_MIN` se completa con ejemplos. */
const PRODUCTOS_VISTA = 6
const PRODUCTOS_VISTA_MIN = 4

/** Lo que se edita de la identidad de la tienda: todo se guarda con `PUT /empresa/perfil`. */
type Perfil = { nombre: string; colores: ColoresMarca; estilo: string }

type Negocio = {
  perfil: Perfil
  logoUrl: string | null
  /** Datos del negocio que la vista previa necesita y esta pantalla no edita. */
  resto: Pick<EmpresaTiendaPublica, 'tagline' | 'ogImagenUrl' | 'categoriaNegocio' | 'descripcion' | 'zonaEnvio'>
  catalogo: Producto[]
}

function colorGuardado(valor: string | undefined, porDefecto: string): string {
  return normalizarHex(valor ?? '') ?? porDefecto
}

/** Datos reales del negocio. Si el catálogo falla, la vista previa usa productos de ejemplo. */
async function cargarNegocio(): Promise<Negocio> {
  const [perfil, catalogo] = await Promise.allSettled([empresaService.getPerfil(), productService.adminGetAll(0, PRODUCTOS_VISTA)])
  const e = perfil.status === 'fulfilled' ? unwrapEmpresa(perfil.value.data) : null
  const data = catalogo.status === 'fulfilled' ? catalogo.value.data : []
  const lista = Array.isArray(data) ? data : data.content
  const acento = (e as { colorAcento?: string } | null)?.colorAcento
  return {
    perfil: {
      nombre: e?.nombreComercial || e?.nombreEmpresa || '',
      colores: {
        colorPrimario: colorGuardado(e?.colorPrimario, COLORES_POR_DEFECTO.colorPrimario),
        colorSecundario: colorGuardado(e?.colorSecundario, COLORES_POR_DEFECTO.colorSecundario),
        colorAcento: colorGuardado(acento, COLORES_POR_DEFECTO.colorAcento),
      },
      estilo: esEstiloTienda(e?.estiloTienda) ? e.estiloTienda : '',
    },
    logoUrl: e?.logoUrl ?? null,
    resto: { tagline: e?.tagline, ogImagenUrl: e?.ogImagenUrl, categoriaNegocio: e?.categoriaNegocio, descripcion: e?.descripcion, zonaEnvio: e?.zonaEnvio },
    catalogo: lista.slice(0, PRODUCTOS_VISTA),
  }
}

/**
 * «Apariencia de tu tienda» (VITE_FF_TEMAS_TIENDA). Nada cambia en la tienda hasta tocar Guardar.
 * `incrustada`: vive como pestaña de la pantalla «Tienda»; sin título propio ni nombre (el nombre está en «Datos del negocio»).
 */
export default function AparienciaTiendaPage({ incrustada = false }: Readonly<{ incrustada?: boolean }>) {
  const { t } = useTranslation()
  const empresaId = useAuthStore((s) => s.empresaId)
  const empresaSlug = useAuthStore((s) => s.empresaSlug)
  const { pathname } = useLocation()
  // Panel donde vive esta pantalla (/pyme, /emprendedor, /negocio-plus): de ahí sale el acceso a la pantalla «Tienda».
  const rutaTiendaPanel = `${pathname.replace(/\/apariencia\/?$/, '')}/tienda`
  const claveApariencia = ['apariencia-tienda', empresaId]
  const guardada = useQuery({ queryKey: claveApariencia, queryFn: aparienciaTiendaService.obtener, refetchOnWindowFocus: false })
  const negocio = useQuery({ queryKey: ['apariencia-tienda', 'negocio', empresaId], queryFn: cargarNegocio, refetchOnWindowFocus: false })

  const Envoltorio = incrustada ? 'div' : 'main'
  return (
    <Envoltorio className={incrustada ? 'pb-24' : 'px-5 pb-32 pt-8 md:px-12 md:pt-12'}>
      <div className={incrustada ? undefined : 'md:max-w-[1120px] xl:max-w-[1360px]'}>
        {!incrustada && (
          <>
            <h1 className="font-display text-[22px] font-bold text-hc-text md:text-[28px]">{t('aparienciaTienda.titulo')}</h1>
            <p className="mt-0.5 text-sm text-hc-muted">{t('aparienciaTienda.subtitulo')}</p>
          </>
        )}
        {!incrustada && (
          <div className="mt-3 flex flex-wrap gap-2">
            <Link to={rutaTiendaPanel} className="min-h-11 rounded-[12px] border border-hc-border bg-hc-surface px-4 text-sm font-semibold text-hc-text inline-flex items-center">{t('aparienciaTienda.editarDatosTienda')}</Link>
            {empresaSlug && (
              <a href={`/tienda/${encodeURIComponent(empresaSlug)}`} target="_blank" rel="noopener noreferrer" className="min-h-11 rounded-[12px] border border-hc-border bg-hc-surface px-4 text-sm font-semibold text-hc-text inline-flex items-center">
                {t('aparienciaTienda.verTiendaPublica')}
              </a>
            )}
          </div>
        )}
        {(guardada.isLoading || negocio.isLoading) && <p role="status" className="mt-6 text-sm text-hc-muted">{t('aparienciaTienda.cargando')}</p>}
        {(guardada.isError || negocio.isError) && (
          <div role="alert" className="mt-6 flex flex-wrap items-center gap-3 text-sm text-hc-text">
            <span>{t('aparienciaTienda.errorCargar')}</span>
            <button
              type="button"
              className="min-h-11 rounded-[12px] border border-hc-border bg-hc-surface px-4 text-sm font-semibold text-hc-text"
              onClick={() => { void guardada.refetch(); void negocio.refetch() }}
            >
              {t('aparienciaTienda.reintentar')}
            </button>
          </div>
        )}
        {guardada.data && negocio.data && (
          <Editor key={String(empresaId)} fondoInicial={guardada.data} negocio={negocio.data} claveCache={claveApariencia} sinNombre={incrustada} />
        )}
      </div>
    </Envoltorio>
  )
}

function Editor({ fondoInicial, negocio, claveCache, sinNombre }: { fondoInicial: AparienciaTienda; negocio: Negocio; claveCache: unknown[]; sinNombre: boolean }) {
  const { t } = useTranslation()
  const toast = useToast()
  const cache = useQueryClient()
  const conPatron = fichaV2Activa()
  const impersonando = useAuthStore((s) => s.impersonando)

  const [perfilGuardado, setPerfilGuardado] = useState(negocio.perfil)
  const [perfil, setPerfil] = useState(negocio.perfil)
  const [fondoGuardado, setFondoGuardado] = useState(fondoInicial)
  const [fondo, setFondo] = useState(fondoInicial)
  const [logoGuardado, setLogoGuardado] = useState(negocio.logoUrl)
  const [logoElegido, setLogoElegido] = useState<{ archivo: File; vista: string } | null>(null)
  useLiberarLogo(logoElegido?.vista ?? null)

  const coloresOk = CLAVES_COLOR.every((k) => esHexValido(perfil.colores[k]))
  const nombreOk = sinNombre || perfil.nombre.trim() !== ''
  const hayCambios = JSON.stringify(perfil) !== JSON.stringify(perfilGuardado)
    || fondo.fondoUrl !== fondoGuardado.fondoUrl || fondo.fondoModo !== fondoGuardado.fondoModo || logoElegido !== null
  const puedeGuardar = hayCambios && coloresOk && nombreOk && !impersonando

  const guardar = useMutation({
    mutationFn: async () => {
      if (impersonando) return { perfil, logoUrl: logoGuardado, fondo: fondoGuardado }
      const cambioPerfil = JSON.stringify(perfil) !== JSON.stringify(perfilGuardado)
      let logoUrl = logoGuardado
      if (logoElegido) {
        const datos = new FormData()
        datos.append('file', logoElegido.archivo)
        const { data } = await empresaService.uploadLogo(datos)
        logoUrl = urlSubida(data) ?? logoGuardado
      }
      const colores = coloresValidos(perfil.colores, perfilGuardado.colores)
      if (cambioPerfil) {
        await empresaService.updatePerfil({
          ...(sinNombre ? {} : { nombreComercial: perfil.nombre.trim() }),
          ...colores,
          ...(conPatron ? { estiloTienda: perfil.estilo } : {}),
        })
      }
      const fondoNuevo = fondo.fondoUrl !== fondoGuardado.fondoUrl || fondo.fondoModo !== fondoGuardado.fondoModo
        ? await aparienciaTiendaService.guardar(fondo)
        : fondoGuardado
      return { perfil: { ...perfil, nombre: perfil.nombre.trim(), colores }, logoUrl, fondo: fondoNuevo }
    },
    onSuccess: (nuevo) => {
      setPerfil(nuevo.perfil)
      setPerfilGuardado(nuevo.perfil)
      setLogoGuardado(nuevo.logoUrl)
      setLogoElegido(null)
      setFondoGuardado(nuevo.fondo)
      setFondo(nuevo.fondo)
      cache.setQueryData(claveCache, nuevo.fondo)
      void cache.invalidateQueries({ queryKey: ['apariencia-tienda', 'negocio'] })
      toast({ message: t('aparienciaTienda.guardado'), type: 'success' })
    },
    onError: (err: unknown) => toast({ message: mensajeErrorEmpresa(err, t('aparienciaTienda.errorGuardar')), type: 'error' }),
  })

  async function elegirLogo(file: File | undefined) {
    if (!file || impersonando) return
    const error = errorArchivoFondo(file)
    if (error) {
      toast({ message: t(`aparienciaTienda.identidad.error.${error}`), type: 'error' })
      return
    }
    try {
      // La URL temporal se crea fuera del actualizador de estado (que React puede ejecutar dos veces); `useLiberarLogo` la libera.
      if (await confirmarAntesDeSubir(file)) setLogoElegido({ archivo: file, vista: URL.createObjectURL(file) })
    } catch (err: unknown) {
      toast({ message: mensajeErrorEmpresa(err, t('aparienciaTienda.identidad.error.logo')), type: 'error' })
    }
  }

  const cambiarFondo = (parte: Partial<AparienciaTienda>) =>
    setFondo((prev) => ({ ...prev, ...parte, ...(parte.fondoUrl === undefined ? {} : { fondoRechazado: undefined }) }))

  // El nombre se edita en «Datos del negocio»: aquí siempre se muestra el que trae el negocio (se actualiza tras guardar allá).
  const nombreVista = sinNombre ? negocio.perfil.nombre : perfil.nombre
  const perfilVista = useMemo(() => ({ ...perfil, nombre: nombreVista }), [perfil, nombreVista])
  const guardadoVista = useMemo(() => ({ ...perfilGuardado, nombre: sinNombre ? negocio.perfil.nombre : perfilGuardado.nombre }), [perfilGuardado, sinNombre, negocio.perfil.nombre])
  const empresaVista = useEmpresaVista(negocio, perfilVista, guardadoVista, logoElegido?.vista ?? logoGuardado)
  const productosVista = useProductosVista(negocio.catalogo)
  const estado = !nombreOk ? 'nombreRequerido' : !coloresOk ? 'coloresInvalidos' : hayCambios ? 'sinGuardar' : 'alDia'

  return (
    <>
      <div className="mt-6 grid gap-6 xl:grid-cols-[minmax(0,1fr)_520px] xl:items-start">
        <div className="flex min-w-0 flex-col gap-6">
          <SeccionIdentidad
            sinNombre={sinNombre}
            nombre={perfil.nombre}
            onNombre={(nombre) => setPerfil((p) => ({ ...p, nombre }))}
            logoUrl={logoElegido?.vista ?? logoGuardado}
            logoNuevo={logoElegido !== null}
            soloLectura={impersonando}
            onLogo={(file) => void elegirLogo(file)}
          />
          <SeccionColores colores={perfil.colores} soloLectura={impersonando} onCambiar={(colores) => setPerfil((p) => ({ ...p, colores }))} />
          {conPatron && (
            <section className="rounded-[14px] border border-hc-border bg-hc-surface p-4">
              <SelectorEstiloTienda
                valor={perfil.estilo}
                onCambiar={(estilo) => setPerfil((p) => ({ ...p, estilo }))}
                nombreNegocio={nombreVista}
                categoria={negocio.resto.categoriaNegocio ?? ''}
                titulo={t('aparienciaTienda.patron.titulo')}
                ayuda={t('aparienciaTienda.patron.ayuda')}
                conVistaPrevia={false}
                soloLectura={impersonando}
              />
            </section>
          )}
          <SeccionFondo apariencia={fondo} soloLectura={impersonando} onCambiar={cambiarFondo} />
        </div>

        <div className="min-w-0 xl:sticky xl:top-4">
          <VistaPreviaTienda apariencia={fondo} empresa={empresaVista} productos={productosVista} />
        </div>
      </div>

      <div className="sticky bottom-20 z-20 mt-6 flex items-center justify-end gap-3 rounded-[14px] border border-hc-border bg-hc-surface p-3 md:bottom-4">
        <p role="status" className="min-w-0 flex-1 text-sm text-hc-muted">
          {t(impersonando ? 'aparienciaTienda.soloPropietario' : `aparienciaTienda.estado.${estado}`)}
        </p>
        <button
          type="button"
          disabled={!puedeGuardar || guardar.isPending}
          onClick={() => guardar.mutate()}
          className="min-h-12 rounded-[12px] bg-hc-primary-boton px-6 text-[15px] font-semibold text-white disabled:opacity-40"
        >
          {t(guardar.isPending ? 'aparienciaTienda.guardando' : 'aparienciaTienda.guardar')}
        </button>
      </div>
    </>
  )
}

/** La subida de logo responde con la URL suelta o dentro de `ResponseDTO`. */
function urlSubida(data: unknown): string | null {
  if (typeof data === 'string') return data
  const o = data !== null && typeof data === 'object' ? data as { data?: unknown; url?: unknown } : null
  if (typeof o?.data === 'string') return o.data
  return typeof o?.url === 'string' ? o.url : null
}

/** Libera la dirección temporal (`blob:`) del logo elegido cuando se cambia por otro, tras guardar o al salir de la pantalla. */
function useLiberarLogo(vista: string | null) {
  useEffect(() => {
    if (!vista) return
    return () => URL.revokeObjectURL(vista)
  }, [vista])
}

/** Negocio con la forma de la tienda pública y el borrador encima. Un hex a medias no pisa el color guardado. */
function useEmpresaVista(negocio: Negocio, perfil: Perfil, guardado: Perfil, logoUrl: string | null): EmpresaTiendaPublica {
  const { t } = useTranslation()
  return useMemo(() => ({
    ...negocio.resto,
    nombreComercial: perfil.nombre.trim() || guardado.nombre || t('aparienciaTienda.negocioEjemplo'),
    logoUrl,
    estiloTienda: perfil.estilo,
    ...coloresValidos(perfil.colores, guardado.colores),
  }), [negocio.resto, perfil, guardado, logoUrl, t])
}

/** Productos del negocio para la vista previa; faltan: se completan con ejemplos. */
function useProductosVista(catalogo: Producto[]): Producto[] {
  const { t } = useTranslation()
  return useMemo(() => {
    const lista = [...catalogo]
    for (let n = lista.length; n < PRODUCTOS_VISTA_MIN; n++) {
      const precio = 5000 * (n + 1)
      lista.push({ id: -(n + 1), nombre: t('aparienciaTienda.productoEjemplo', { numero: n + 1 }), precio, precioVenta: precio, stock: 10 } as Producto)
    }
    return lista
  }, [catalogo, t])
}

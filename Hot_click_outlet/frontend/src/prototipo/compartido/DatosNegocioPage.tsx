import { useEffect, useState } from 'react'
import { Link, useLocation, useNavigate } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { useToast } from '@/components/ui/Toast'
import { empresaService } from '@/services/empresaService'
import { adminService } from '@/services/orderService'
import useAuthStore from '@/store/authStore'
import type { Id } from '@/types/api'
import { digitosTelefonoCR, formatTelefonoCR } from '@/utils/telefono'
import { unwrapEmpresa } from '@/pages/admin/mi-empresa/miEmpresaHelpers'
import { guardarExtrasLocal, limpiarExtrasLocal } from '@/prototipo/emprendedor/data/negocioExtras'
import { RegistroFiscalNegocioSeccion } from './RegistroFiscalNegocioSeccion'
import PublicarTiendaSeccion from './PublicarTiendaSeccion'
import FormularioPorPasos from './FormularioPorPasos'
import type { PasoFormulario } from './formularioPorPasosHelpers'
import { Campo, Chip, EncabezadoPagina } from './ui'
import SelectorEstiloTienda from '@/pages/tienda/SelectorEstiloTienda'
import { esEstiloTienda } from '@/pages/tienda/tiendaTheme'
import { fichaV2Activa } from '@/config/featureFlags'
import {
  CATEGORIAS_NEGOCIO,
  PLACEHOLDER_BANNER,
  PLACEHOLDER_LOGO,
  FORM_NEGOCIO_INICIAL,
  type FormNegocio,
  bodyPerfilDesdeForm,
  extrasDesdeForm,
  formConExtrasOffline,
  formDesdeEmpresa,
  errorWhatsappNegocio,
} from './datosNegocioHelpers'

const PASOS: readonly PasoFormulario[] = [
  { id: 'identidad', titulo: 'Identidad del negocio' },
  { id: 'contacto', titulo: 'Contacto' },
  { id: 'publico', titulo: 'Cómo te ven los compradores' },
]
/** Dentro de «Tienda» el nombre de la persona (antes pestaña «Perfil») es una sección más de este formulario. */
const PASO_RESPONSABLE: PasoFormulario = { id: 'responsable', titulo: 'Tú (responsable)' }

export type ImagenesNegocio = { logo: boolean; portada: boolean }
const IMAGENES_INICIALES: ImagenesNegocio = { logo: false, portada: false }
const PREFIJOS_PANEL = ['/emprendedor', '/pyme', '/negocio-plus'] as const

/** Presencia real de logo y portada según el perfil del negocio. */
export function imagenesDesdePerfil(empresa: { logoUrl?: string | null; ogImagenUrl?: string | null } | null | undefined): ImagenesNegocio {
  return {
    logo: Boolean(empresa?.logoUrl?.trim()),
    portada: Boolean(empresa?.ogImagenUrl?.trim()),
  }
}

function panelDe(ruta: string): string | null {
  const limpia = ruta.split(/[?#]/)[0] ?? ''
  return PREFIJOS_PANEL.find((p) => limpia === p || limpia.startsWith(`${p}/`)) ?? null
}

/** Ruta de la pantalla «Tienda» (donde vive VitrinaEditable) según el panel actual. */
export function rutaTiendaPanel(volverA: string | undefined, pathname: string): string {
  const prefijo = panelDe(volverA ?? '') ?? panelDe(pathname)
  const base = prefijo
    ?? (pathname || volverA || '').split(/[?#]/)[0]?.replace(/\/(apariencia|tienda|datos-negocio)\/?$/, '').replace(/\/+$/, '')
    ?? ''
  return `${base}/tienda`
}

type Props = Readonly<{
  volverA: string
  rutaExito?: string
  /** Solo wizard (sin main/encabezado); para shell Emprendedor. */
  soloFormulario?: boolean
  /** Dentro de la pantalla «Tienda»: al guardar se avisa en vez de navegar. */
  onGuardado?: () => void
  /** El estilo y el logo se editan en la pestaña Apariencia: no se repiten aquí. */
  sinApariencia?: boolean
  /** Añade la sección «Tú (responsable)» con el nombre completo de la persona; se guarda junto con el resto. */
  conPersona?: boolean
}>

/**
 * Datos públicos del negocio (Figma 136:408) — wizard con persistencia en API.
 */
export function DatosNegocioPage({
  volverA,
  rutaExito,
  soloFormulario = false,
  onGuardado,
  sinApariencia = false,
  conPersona = false,
}: Props) {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const { pathname } = useLocation()
  const toast = useToast()
  const [paso, setPaso] = useState(0)
  const [form, setForm] = useState<FormNegocio>(FORM_NEGOCIO_INICIAL)
  const [descRaw, setDescRaw] = useState('')
  const [estilo, setEstilo] = useState('')
  const [imagenes, setImagenes] = useState<ImagenesNegocio>(IMAGENES_INICIALES)
  const userId = useAuthStore((s) => s.userId)
  const userName = useAuthStore((s) => s.userName)
  const setUserName = useAuthStore((s) => s.setUserName)
  const [nombrePersona, setNombrePersona] = useState(userName ?? '')
  const pasos = conPersona ? [...PASOS, PASO_RESPONSABLE] : PASOS
  const v2 = fichaV2Activa()
  const [cargando, setCargando] = useState(true)
  const [guardando, setGuardando] = useState(false)
  const idPaso = pasos[paso]?.id
  const destino = rutaExito ?? volverA
  const rutaTienda = rutaTiendaPanel(volverA, pathname)

  useEffect(() => {
    void cargarPerfil(setForm, setDescRaw, setCargando, toast, setEstilo, setImagenes)
  }, [toast])

  function setCampo(campo: keyof FormNegocio) {
    return (valor: string) => setForm((prev) => ({ ...prev, [campo]: valor }))
  }

  function validar(i: number): string | null {
    const id = pasos[i]?.id
    if (id === 'responsable' && !nombrePersona.trim()) return 'El nombre es requerido'
    if (id === 'identidad' && !form.nombre.trim()) return 'El nombre del negocio es requerido'
    if (id === 'contacto') return errorWhatsappNegocio(form.whatsapp)
    return null
  }

  async function guardar() {
    setGuardando(true)
    try {
      const body = bodyPerfilDesdeForm(form, descRaw)
      await empresaService.updatePerfil(v2 && !sinApariencia ? { ...body, estiloTienda: estilo } : body)
      if (conPersona && userId && nombrePersona.trim() !== (userName ?? '')) {
        await adminService.updateUsuario(userId as Id, { nombre: nombrePersona.trim() })
        setUserName(nombrePersona.trim())
      }
      limpiarExtrasLocal()
      toast({ message: 'Datos del negocio guardados', type: 'success' })
      if (onGuardado) onGuardado()
      else navigate(destino)
    } catch {
      guardarExtrasLocal(extrasDesdeForm(form))
      toast({
        message: 'No se pudieron guardar los datos. Quedaron en este dispositivo para reintentar.',
        type: 'error',
      })
    } finally {
      setGuardando(false)
    }
  }

  const wizard = (
    <>
      <PublicarTiendaSeccion />
      <p className="mb-4 text-sm text-hc-muted">
        Esta información es la que ven los compradores en tu perfil público. Mantenela actualizada.
      </p>
      {cargando ? <p className="text-sm text-hc-muted">Cargando datos…</p> : null}
      {!cargando ? (
        <FormularioPorPasos
          pasos={pasos}
          pasoActual={paso}
          onPasoChange={setPaso}
          validarPaso={validar}
          onFinalizar={guardar}
          etiquetaFinal="Guardar datos"
          enviando={guardando}
        >
          {idPaso === 'identidad' ? (
            <>
              <Campo etiqueta="Nombre del negocio" value={form.nombre} onChange={setCampo('nombre')} placeholder="Ej: Panadería La Esquina" />
              <p className="mb-2 text-xs font-medium text-hc-muted">{t('admin.vendedor.negocio.categoriaPrincipal')}</p>
              <div className="mb-4 flex flex-wrap gap-2">
                {CATEGORIAS_NEGOCIO.map((item) => (
                  <Chip
                    key={item}
                    activo={form.categoria === item}
                    onClick={() => setCampo('categoria')(item)}
                  >
                    {item}
                  </Chip>
                ))}
              </div>
              {v2 && !sinApariencia ? (
                <SelectorEstiloTienda valor={estilo} onCambiar={setEstilo} nombreNegocio={form.nombre} categoria={form.categoria} />
              ) : null}
              {!sinApariencia ? <Archivo etiqueta="Logo del negocio" subido={imagenes.logo} textoFalta={PLACEHOLDER_LOGO} textoSubido="Ya subiste tu logo" rutaTienda={rutaTienda} /> : null}
              {!sinApariencia ? <Archivo etiqueta="Banner de portada" subido={imagenes.portada} textoFalta={PLACEHOLDER_BANNER} textoSubido="Ya subiste tu banner" rutaTienda={rutaTienda} /> : null}
            </>
          ) : null}
          {idPaso === 'contacto' ? (
            <>
              <Campo
                etiqueta="WhatsApp de contacto"
                value={formatTelefonoCR(form.whatsapp)}
                onChange={(v) => setCampo('whatsapp')(digitosTelefonoCR(v))}
                type="tel"
                inputMode="tel"
                placeholder="Ej: 0000-0001"
                errorMensaje={errorWhatsappNegocio(form.whatsapp)}
              />
              <Campo
                etiqueta="Instagram (opcional)"
                value={form.instagram}
                onChange={setCampo('instagram')}
                placeholder="Ej: @tunegocio"
              />
            </>
          ) : null}
          {idPaso === 'publico' ? (
            <>
              <Campo
                etiqueta="Descripción corta"
                value={form.descripcion}
                onChange={setCampo('descripcion')}
                placeholder="Ej: Panadería artesanal con productos frescos"
              />
              <Campo etiqueta="Zona de envío" value={form.zona} onChange={setCampo('zona')} placeholder="Ej: GAM y envíos a todo el país" />
            </>
          ) : null}
          {idPaso === 'responsable' ? (
            <>
              <p className="mb-3 text-sm text-hc-muted">Es el nombre que ven tu equipo y tus compradores.</p>
              <Campo etiqueta="Nombre completo" value={nombrePersona} onChange={setNombrePersona} />
            </>
          ) : null}
        </FormularioPorPasos>
      ) : null}
      <RegistroFiscalNegocioSeccion />
    </>
  )

  if (soloFormulario) return wizard

  return (
    <main className="px-5 pb-8 pt-[60px] md:max-w-[760px] md:px-12 md:py-12 md:pt-12">
      <EncabezadoPagina titulo="Datos de tu Negocio" volverA={volverA} />
      {wizard}
    </main>
  )
}

/** Estado real del logo o banner con enlace accionable a la vitrina editable. */
export function Archivo({
  etiqueta,
  subido,
  textoFalta,
  textoSubido,
  rutaTienda,
}: {
  etiqueta: string
  subido: boolean
  textoFalta: string
  textoSubido: string
  rutaTienda: string
}) {
  return (
    <div className="mb-4">
      <p className="mb-2 text-xs font-medium text-hc-muted">{etiqueta}</p>
      <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl bg-hc-surface-2 px-3.5 py-3 text-sm">
        <span className={subido ? 'text-hc-text' : 'text-hc-muted'}>{subido ? textoSubido : textoFalta}</span>
        <Link
          to={rutaTienda}
          className="inline-flex min-h-11 items-center rounded-full border border-hc-border bg-hc-surface px-4 text-sm font-semibold text-hc-text"
        >
          {subido ? 'Cambiar en Tienda' : 'Subir en Tienda'}
        </Link>
      </div>
    </div>
  )
}

export async function cargarPerfil(
  setForm: (f: FormNegocio) => void,
  setDescRaw: (v: string) => void,
  setCargando: (v: boolean) => void,
  toast: ReturnType<typeof useToast>,
  setEstilo: (v: string) => void,
  setImagenes: (v: ImagenesNegocio) => void,
) {
  try {
    const { data } = await empresaService.getPerfil()
    const empresa = unwrapEmpresa(data)
    if (!empresa?.id) {
      setForm(FORM_NEGOCIO_INICIAL)
      setImagenes(IMAGENES_INICIALES)
      return
    }
    setDescRaw(empresa.descripcion ?? '')
    setEstilo(esEstiloTienda(empresa.estiloTienda) ? empresa.estiloTienda : '')
    setForm(formDesdeEmpresa(empresa))
    setImagenes(imagenesDesdePerfil(empresa))
  } catch {
    setForm(formConExtrasOffline())
    setImagenes(IMAGENES_INICIALES)
    toast({ message: 'No se pudo cargar el perfil del negocio', type: 'error' })
  } finally {
    setCargando(false)
  }
}

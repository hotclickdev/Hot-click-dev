import { useRef, useState, type FormEvent, type ReactNode } from 'react'
import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import TurnstileCampo from '@/components/security/TurnstileCampo'
import { useTurnstileForm } from '@/hooks/useTurnstileForm'
import { encargoFotoService } from '@/services/encargoFotoService'
import { servicioService } from '@/services/servicioService'
import { mensajeErrorApi } from '@/utils/mensajeErrorApi'
import { DESCRIPCION_MAX, cantidadDe, erroresEncargo, presupuestoDe, type CampoEncargo, type EncargosFoto, type FormEncargo } from './encargoFoto'
import { SolicitudFotoError, telefonoSolicitudFoto, urlDeFotoSubida } from './solicitudDesdeFoto'

const CAMPO = 'w-full rounded-[12px] border border-hc-n-200 bg-hc-n-0 px-[14px] py-3 text-[14px] leading-5 text-hc-n-900 outline-none placeholder:text-hc-n-500 focus:border-hc-blue-600 focus:shadow-[0_0_0_3px_var(--hc-blue-100)] aria-invalid:border-hc-danger'
const ETIQUETA = 'text-[13px] font-semibold text-hc-n-900'
const AYUDA = 'text-[12px] leading-[17px] text-hc-n-600'
const ENVIAR = 'flex min-h-12 w-full items-center justify-center rounded-[12px] bg-hc-primary-boton px-4 text-[14px] font-semibold text-hc-n-0 transition-colors hover:bg-hc-primary-boton-hover active:bg-hc-primary-boton-press focus-visible:outline-none focus-visible:shadow-[0_0_0_3px_var(--hc-blue-100)] disabled:opacity-60'

type Props = {
  encargos: EncargosFoto
  archivo: File | null
  etiquetas: string[]
  tieneSesion: boolean
  onEnviado: () => void
}

export default function EncargoFotoFormulario({ encargos, archivo, etiquetas, tieneSesion, onEnviado }: Props) {
  const { t } = useTranslation()
  const propuesta = etiquetas.length > 0 ? t('encargoFoto.propuesta', { detalle: etiquetas.join(', ') }) : ''
  /** null = la persona todavía no tocó el texto: sigue a las etiquetas que deje puestas. */
  const [descripcion, setDescripcion] = useState<string | null>(null)
  const [resto, setResto] = useState<Omit<FormEncargo, 'descripcion'>>({ cantidad: '', presupuesto: '', correo: '', telefono: '', aceptaPrivacidad: false })
  const [adjuntar, setAdjuntar] = useState(false)
  const [avisar, setAvisar] = useState<string[]>([])
  const [errores, setErrores] = useState<CampoEncargo[]>([])
  const [error, setError] = useState('')
  const [enviando, setEnviando] = useState(false)
  const enviandoRef = useRef(false)
  /** Referencia ya subida: si el envío falla, reintentar no vuelve a subir la foto. */
  const fotoSubidaRef = useRef<string | null>(null)
  const { turnstileRef, turnstileToken, setTurnstileToken, resetTurnstile, turnstileSiteKey, turnstileBloqueaSubmit } = useTurnstileForm()

  const form: FormEncargo = { ...resto, descripcion: descripcion ?? propuesta }

  const cambiar = (campo: Exclude<CampoEncargo, 'descripcion' | 'aceptaPrivacidad'>) => (valor: string) => {
    setResto((r) => ({ ...r, [campo]: valor }))
    setErrores((e) => e.filter((x) => x !== campo))
  }

  const alternar = (slug: string) =>
    setAvisar((a) => (a.includes(slug) ? a.filter((x) => x !== slug) : [...a, slug].slice(0, encargos.maxNegocios)))

  const subirFoto = async (): Promise<string | null> => {
    if (!adjuntar || !archivo) return null
    if (!fotoSubidaRef.current) {
      const fd = new FormData()
      fd.append('file', archivo)
      const subida = await servicioService.subirFoto(fd)
      fotoSubidaRef.current = urlDeFotoSubida(subida.data)
      if (!fotoSubidaRef.current) throw new SolicitudFotoError()
    }
    return fotoSubidaRef.current
  }

  const enviar = async (e: FormEvent) => {
    e.preventDefault()
    if (enviandoRef.current) return
    const problemas = erroresEncargo(form, tieneSesion)
    setErrores(problemas)
    setError('')
    if (problemas.length > 0) {
      document.getElementById(idCampo(problemas[0]))?.focus()
      return
    }
    enviandoRef.current = true
    setEnviando(true)
    try {
      const foto = await subirFoto()
      await encargoFotoService.crear({
        descripcion: form.descripcion.trim(),
        cantidad: cantidadDe(form.cantidad),
        presupuesto: presupuestoDe(form.presupuesto),
        correo: tieneSesion ? null : form.correo.trim() || null,
        telefono: tieneSesion ? null : telefonoSolicitudFoto(form.telefono),
        foto,
        aceptaFoto: foto != null,
        aceptaPrivacidad: form.aceptaPrivacidad,
        autorizaAvisar: avisar.length > 0,
        negocios: avisar,
        ...(turnstileToken ? { turnstileToken } : {}),
      })
      onEnviado()
    } catch (err: unknown) {
      const generico = t('encargoFoto.error')
      setError(err instanceof SolicitudFotoError ? generico : mensajeErrorApi(err, generico))
      resetTurnstile()
      setEnviando(false)
      enviandoRef.current = false
    }
  }

  const mensaje = (campo: CampoEncargo) => (errores.includes(campo) ? t(`encargoFoto.errores.${campo}`) : null)

  return (
    <form className="flex flex-col gap-4" onSubmit={(e) => { void enviar(e) }} noValidate aria-label={t('encargoFoto.abrir')}>
      <Grupo campo="descripcion" etiqueta={t('encargoFoto.descripcion')} ayuda={t(propuesta ? 'encargoFoto.descripcionAyuda' : 'encargoFoto.descripcionAyudaVacia')} error={mensaje('descripcion')}>
        {(aria) => (
          <textarea
            {...aria}
            rows={3}
            maxLength={DESCRIPCION_MAX}
            value={form.descripcion}
            onChange={(e) => { setDescripcion(e.target.value); setErrores((x) => x.filter((c) => c !== 'descripcion')) }}
            className={CAMPO}
          />
        )}
      </Grupo>

      <div className="grid gap-4 sm:grid-cols-2">
        <Grupo campo="cantidad" etiqueta={t('encargoFoto.cantidad')} error={mensaje('cantidad')}>
          {(aria) => <input {...aria} inputMode="numeric" autoComplete="off" value={form.cantidad} onChange={(e) => cambiar('cantidad')(e.target.value)} className={CAMPO} />}
        </Grupo>
        <Grupo campo="presupuesto" etiqueta={t('encargoFoto.presupuesto')} error={mensaje('presupuesto')}>
          {(aria) => <input {...aria} inputMode="numeric" autoComplete="off" placeholder="₡" value={form.presupuesto} onChange={(e) => cambiar('presupuesto')(e.target.value)} className={CAMPO} />}
        </Grupo>
      </div>

      {tieneSesion ? (
        <p className={AYUDA}>{t('encargoFoto.contactoCuenta')}</p>
      ) : (
        <fieldset className="m-0 flex min-w-0 flex-col gap-3 border-0 p-0">
          <legend className={`${ETIQUETA} mb-1 p-0`}>{t('encargoFoto.contacto')}</legend>
          <p className={AYUDA}>{t('encargoFoto.contactoAyuda')}</p>
          <div className="grid gap-4 sm:grid-cols-2">
            <Grupo campo="correo" etiqueta={t('encargoFoto.correo')} error={mensaje('correo')}>
              {(aria) => <input {...aria} type="email" autoComplete="email" maxLength={150} value={form.correo} onChange={(e) => cambiar('correo')(e.target.value)} className={CAMPO} />}
            </Grupo>
            <Grupo campo="telefono" etiqueta={t('encargoFoto.telefono')} error={mensaje('telefono')}>
              {(aria) => <input {...aria} type="tel" autoComplete="tel" maxLength={30} value={form.telefono} onChange={(e) => cambiar('telefono')(e.target.value)} className={CAMPO} />}
            </Grupo>
          </div>
        </fieldset>
      )}

      {encargos.avisarNegocios && encargos.negocios.length > 0 && (
        <fieldset className="m-0 flex min-w-0 flex-col gap-1 border-0 p-0">
          <legend className={`${ETIQUETA} mb-1 p-0`}>{t('encargoFoto.avisarTitulo', { max: encargos.maxNegocios })}</legend>
          <p className={AYUDA}>{t('encargoFoto.avisarAyuda')}</p>
          {encargos.negocios.map((n) => (
            <Casilla
              key={n.slug}
              id={`encargo-avisar-${n.slug}`}
              marcada={avisar.includes(n.slug)}
              deshabilitada={!avisar.includes(n.slug) && avisar.length >= encargos.maxNegocios}
              onCambio={() => alternar(n.slug)}
            >
              {n.nombre}
            </Casilla>
          ))}
        </fieldset>
      )}

      <div className="flex flex-col gap-1">
        {archivo && (
          <Casilla id="encargo-adjuntar" marcada={adjuntar} onCambio={() => setAdjuntar((a) => !a)}>{t('encargoFoto.adjuntar')}</Casilla>
        )}
        <Casilla
          id={idCampo('aceptaPrivacidad')}
          marcada={resto.aceptaPrivacidad}
          error={mensaje('aceptaPrivacidad')}
          onCambio={() => { setResto((r) => ({ ...r, aceptaPrivacidad: !r.aceptaPrivacidad })); setErrores((x) => x.filter((c) => c !== 'aceptaPrivacidad')) }}
        >
          {t('encargoFoto.privacidad')}
        </Casilla>
        <p className={AYUDA}>
          {t('encargoFoto.privacidadDetalle')}{' '}
          <Link to="/privacidad" target="_blank" rel="noopener" className="font-semibold text-hc-blue-600 underline">{t('encargoFoto.privacidadEnlace')}</Link>
        </p>
      </div>

      {error && <p role="alert" className="rounded-[12px] bg-hc-danger-bg px-3 py-[10px] text-[13px] text-hc-danger">{error}</p>}
      {turnstileBloqueaSubmit && <p className={AYUDA}>{t('search.photoRequestChecking')}</p>}
      <TurnstileCampo siteKey={turnstileSiteKey} turnstileRef={turnstileRef} setTurnstileToken={setTurnstileToken} />
      <button type="submit" className={ENVIAR} disabled={enviando || turnstileBloqueaSubmit}>
        {t(enviando ? 'encargoFoto.enviando' : 'encargoFoto.enviar')}
      </button>
    </form>
  )
}

function idCampo(campo: CampoEncargo): string {
  return `encargo-${campo}`
}

type Aria = { id: string; 'aria-invalid': boolean; 'aria-describedby': string | undefined }

function Grupo({ campo, etiqueta, ayuda, error, children }: {
  campo: CampoEncargo
  etiqueta: string
  ayuda?: string
  error: string | null
  children: (aria: Aria) => ReactNode
}) {
  const id = idCampo(campo)
  const describe = [ayuda && `${id}-ayuda`, error && `${id}-error`].filter(Boolean).join(' ')
  return (
    <div className="flex min-w-0 flex-col gap-[6px]">
      <label htmlFor={id} className={ETIQUETA}>{etiqueta}</label>
      {children({ id, 'aria-invalid': error != null, 'aria-describedby': describe || undefined })}
      {ayuda && <p id={`${id}-ayuda`} className={AYUDA}>{ayuda}</p>}
      {error && <p id={`${id}-error`} className="text-[12px] leading-[17px] text-hc-danger">{error}</p>}
    </div>
  )
}

function Casilla({ id, marcada, deshabilitada = false, error = null, onCambio, children }: {
  id: string
  marcada: boolean
  deshabilitada?: boolean
  error?: string | null
  onCambio: () => void
  children: ReactNode
}) {
  return (
    <div>
      <label htmlFor={id} className={`flex min-h-11 items-center gap-3 py-1 text-[13px] leading-[18px] text-hc-n-900 ${deshabilitada ? 'opacity-60' : 'cursor-pointer'}`}>
        <input
          id={id}
          type="checkbox"
          checked={marcada}
          disabled={deshabilitada}
          onChange={onCambio}
          aria-invalid={error != null}
          aria-describedby={error ? `${id}-error` : undefined}
          className="size-5 shrink-0 accent-hc-blue-600"
        />
        <span className="min-w-0">{children}</span>
      </label>
      {error && <p id={`${id}-error`} className="text-[12px] leading-[17px] text-hc-danger">{error}</p>}
    </div>
  )
}

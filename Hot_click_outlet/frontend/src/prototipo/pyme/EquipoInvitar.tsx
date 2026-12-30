import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Boton, Campo } from '../compartido/ui'
import FormularioPorPasos from '../compartido/FormularioPorPasos'
import TarjetaOpcion from '../compartido/motion/TarjetaOpcion'
import PantallaExitoWizard from '../compartido/motion/PantallaExitoWizard'
import { equipoService } from '@/services/equipoService'
import { useToast } from '@/components/ui/Toast'
import {
  FORMULARIO_EQUIPO_VACIO,
  ROLES_ASIGNABLES,
  mensajeErrorEquipo,
  useTextoRolEquipo,
  type FormularioEquipo,
} from '@/pages/admin/equipo/equipoHelpers'
import { PASOS_INVITAR_EQUIPO, validarPasoInvitarEquipo } from './equipoPasos'
import { useFocoAlMontar } from './useFocoAlMontar'

type Props = Readonly<{
  onCerrar: () => void
  /** La invitación ya se guardó: la lista de pendientes debe volver a pedirse. */
  onInvitado: () => void
}>

const CLASE_TARJETA = 'mt-6 rounded-xl border border-hc-border bg-hc-surface p-4 md:max-w-lg'

/** Asistente «Invitar miembro»: persona, contacto, rol y confirmación. */
export default function EquipoInvitar({ onCerrar, onInvitado }: Props) {
  const { t } = useTranslation()
  const toast = useToast()
  const ref = useFocoAlMontar<HTMLElement>()
  const [paso, setPaso] = useState(0)
  const [form, setForm] = useState<FormularioEquipo>(FORMULARIO_EQUIPO_VACIO)
  const [guardando, setGuardando] = useState(false)
  const [enviada, setEnviada] = useState(false)
  const [errorEnvio, setErrorEnvio] = useState<string | null>(null)

  function setCampo<K extends keyof FormularioEquipo>(clave: K, valor: FormularioEquipo[K]) {
    setErrorEnvio(null)
    setForm((prev) => ({ ...prev, [clave]: valor }))
  }

  function cambiarPaso(siguiente: number) {
    setErrorEnvio(null)
    setPaso(siguiente)
  }

  function validar(indice: number): string | null {
    const clave = validarPasoInvitarEquipo(indice, form)
    return clave ? t(clave) : null
  }

  async function enviar() {
    setGuardando(true)
    setErrorEnvio(null)
    try {
      await equipoService.invitar({
        nombre: form.nombre.trim(),
        correo: form.correo.trim(),
        ...(form.telefono.trim() && { telefono: form.telefono.trim() }),
        rolEnEmpresa: form.rolEnEmpresa,
      })
      setEnviada(true)
      onInvitado()
    } catch (err: unknown) {
      const mensaje = mensajeErrorEquipo(err, t('equipoPanel.invitarError'))
      setErrorEnvio(mensaje)
      toast({ message: mensaje, type: 'error' })
    } finally {
      setGuardando(false)
    }
  }

  if (enviada) {
    return (
      <div className={CLASE_TARJETA} role="status">
        <PantallaExitoWizard
          titulo={t('equipoPanel.enviadaTitulo')}
          mensaje={t('equipoPanel.enviadaMensaje', { nombre: form.nombre.trim() })}
          accion={<Boton onClick={onCerrar}>{t('equipoPanel.volverLista')}</Boton>}
        />
      </div>
    )
  }

  return (
    <section ref={ref} tabIndex={-1} aria-label={t('equipoPanel.formTitulo')} className={CLASE_TARJETA}>
      <p className="mb-4 text-sm font-semibold">{t('equipoPanel.formTitulo')}</p>
      <FormularioPorPasos
        pasos={PASOS_INVITAR_EQUIPO.map((id) => ({ id, titulo: t(`equipoPanel.pasos.${id}`) }))}
        pasoActual={paso}
        onPasoChange={cambiarPaso}
        validarPaso={validar}
        onFinalizar={enviar}
        etiquetaFinal={t('equipoPanel.enviar')}
        enviando={guardando}
      >
        <CamposPaso id={PASOS_INVITAR_EQUIPO[paso]} form={form} setCampo={setCampo} />
      </FormularioPorPasos>
      {errorEnvio ? (
        <p role="alert" className="mt-3 text-sm text-hc-danger">
          {errorEnvio}
        </p>
      ) : null}
      <button
        type="button"
        className="mt-3 min-h-11 w-full text-sm font-semibold text-hc-muted transition-opacity hover:opacity-80"
        onClick={onCerrar}
        disabled={guardando}
      >
        {t('equipoPanel.cancelar')}
      </button>
    </section>
  )
}

type CamposProps = Readonly<{
  id: (typeof PASOS_INVITAR_EQUIPO)[number] | undefined
  form: FormularioEquipo
  setCampo: <K extends keyof FormularioEquipo>(clave: K, valor: FormularioEquipo[K]) => void
}>

function CamposPaso({ id, form, setCampo }: CamposProps) {
  const { t } = useTranslation()
  const textoRol = useTextoRolEquipo()
  if (id === 'persona') {
    return (
      <Campo
        etiqueta={t('equipoPanel.nombre')}
        value={form.nombre}
        onChange={(v) => setCampo('nombre', v)}
        placeholder={t('equipoPanel.nombreEjemplo')}
        autoComplete="name"
      />
    )
  }
  if (id === 'contacto') {
    return (
      <>
        <Campo
          etiqueta={t('equipoPanel.correo')}
          type="email"
          value={form.correo}
          onChange={(v) => setCampo('correo', v)}
          placeholder={t('equipoPanel.correoEjemplo')}
          autoComplete="email"
        />
        <Campo
          etiqueta={t('equipoPanel.telefono')}
          type="tel"
          value={form.telefono}
          onChange={(v) => setCampo('telefono', v)}
          placeholder="0000-0001"
          inputMode="tel"
          autoComplete="tel"
        />
      </>
    )
  }
  if (id === 'rol') {
    return (
      <div className="flex flex-col gap-2" role="radiogroup" aria-label={t('equipoPanel.rolGrupo')}>
        {ROLES_ASIGNABLES.map((rol) => {
          const texto = textoRol(rol)
          const seleccionado = form.rolEnEmpresa === rol
          return (
            <TarjetaOpcion
              key={rol}
              titulo={texto.label}
              ayuda={texto.desc}
              seleccionado={seleccionado}
              atenuar={!seleccionado}
              checkLayoutId="equipo-rol-check"
              onSelect={() => setCampo('rolEnEmpresa', rol)}
            />
          )
        })}
      </div>
    )
  }
  return (
    <div className="rounded-xl border border-hc-border bg-hc-surface-2 p-4 text-sm">
      <p className="font-semibold text-hc-text">{form.nombre.trim()}</p>
      <p className="mt-1 break-words text-hc-muted">{form.correo.trim()}</p>
      {form.telefono.trim() ? <p className="mt-1 text-hc-muted">{form.telefono.trim()}</p> : null}
      <p className="mt-3 text-xs font-medium text-hc-text">{textoRol(form.rolEnEmpresa).label}</p>
      <p className="mt-2 text-xs text-hc-muted">{t('equipoPanel.confirmarAyuda')}</p>
    </div>
  )
}

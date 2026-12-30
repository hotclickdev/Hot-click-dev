import { useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router-dom'
import { Boton } from '../compartido/ui'
import { useSellerRuta } from '../compartido/SellerPlanContext'
import EntradaPagina from '../compartido/motion/EntradaPagina'
import EstadoVacioConversacional from '../compartido/motion/EstadoVacioConversacional'
import { ListaStagger, ItemListaStagger } from '../compartido/motion/ListaStagger'
import ListadoFeedback from '../compartido/ListadoFeedback'
import { equipoService } from '@/services/equipoService'
import useAuthStore from '@/store/authStore'
import useTenantStore from '@/store/tenantStore'
import { useToast } from '@/components/ui/Toast'
import {
  mensajeErrorEquipo,
  useTextoRolEquipo,
  type InvitacionPendiente,
  type MiembroEquipo,
} from '@/pages/admin/equipo/equipoHelpers'
import ConfirmacionEquipo from './ConfirmacionEquipo'
import EquipoCompaneros from './EquipoCompaneros'
import EquipoInvitaciones from './EquipoInvitaciones'
import VisibilidadInventarioEquipo from './VisibilidadInventarioEquipo'
import EquipoInvitar from './EquipoInvitar'
import EquipoInvitarSoporte from './EquipoInvitarSoporte'
import {
  cupoEquipo,
  equipoSinEmpleados,
  esMiembroVisibleEnLista,
  esVistaDeCompaneros,
  miembrosQueOcupanCupo,
  nombreVisibleMiembro,
  puedeCambiarRolMiembro,
  puedeQuitarMiembro,
  rolesParaCambiar,
  type CupoEquipo,
} from './equipoConfirmacionHelpers'

/** Tope de personas del plan; null mientras no se conozca (el valor por defecto del store no es del plan real). */
function useMaxUsuariosPlan(): number | null {
  return useTenantStore((s) => (s.loaded && !s.loadError ? s.maxUsuarios : null))
}

/**
 * Mi Equipo (Figma 305:339 / 352:9116) con API `/empresa/equipo`. La misma pantalla en los tres planes: Emprendedor
 * (`/emprendedor/opciones/equipo`), PyME y Negocio Plus. Solo la ve el Dueño (capacidad `equipo`).
 */
export default function EquipoPage() {
  const { t } = useTranslation()
  const ruta = useSellerRuta()
  const toast = useToast()
  const tituloRef = useRef<HTMLHeadingElement | null>(null)
  const maxUsuarios = useMaxUsuariosPlan()
  const impersonando = useAuthStore((s) => s.impersonando)
  const [miembros, setMiembros] = useState<MiembroEquipo[]>([])
  const [invitaciones, setInvitaciones] = useState<InvitacionPendiente[]>([])
  const [cargando, setCargando] = useState(true)
  const [error, setError] = useState(false)
  const [errorPendientes, setErrorPendientes] = useState(false)
  const [recarga, setRecarga] = useState(0)
  const [mostrarForm, setMostrarForm] = useState(false)
  const [porQuitar, setPorQuitar] = useState<MiembroEquipo | null>(null)
  const [quitando, setQuitando] = useState(false)

  useEffect(() => {
    let vivo = true
    void cargarDatosEquipo(impersonando).then((datos) => {
      if (!vivo) return
      setError(datos.error)
      if (datos.miembros) setMiembros(datos.miembros)
      setErrorPendientes(datos.errorPendientes)
      setInvitaciones(datos.invitaciones)
      setCargando(false)
    })
    return () => { vivo = false }
  }, [recarga, impersonando])

  const recargar = () => setRecarga((n) => n + 1)

  function reintentar() {
    setCargando(true)
    recargar()
  }

  function cerrarConfirmacion() {
    setPorQuitar(null)
    tituloRef.current?.focus()
  }

  async function confirmarQuitar(miembro: MiembroEquipo) {
    setQuitando(true)
    try {
      await equipoService.eliminar(miembro.id)
      setMiembros((prev) => prev.filter((m) => m.id !== miembro.id))
      cerrarConfirmacion()
      toast({ message: t('equipoPanel.quitado'), type: 'success' })
    } catch (err: unknown) {
      toast({ message: mensajeErrorEquipo(err, t('equipoPanel.quitarError')), type: 'error' })
    } finally {
      setQuitando(false)
    }
  }

  const visibles = miembros.filter(esMiembroVisibleEnLista)
  const listo = !cargando && !error
  const cupo = listo ? cupoEquipo(miembrosQueOcupanCupo(miembros), invitaciones.length, maxUsuarios) : null

  if (listo && esVistaDeCompaneros(miembros)) return <EquipoCompaneros companeros={miembros} />

  return (
    <main className="px-5 pb-10 pt-8 md:px-12 md:py-12" data-mm="seller-equipo">
      <EntradaPagina>
        <div className="flex flex-col gap-3 md:flex-row md:items-start md:justify-between">
          <div>
            <Link
              to={ruta('opciones')}
              className="mb-2 inline-flex min-h-11 items-center text-sm font-medium text-hc-primary-text md:hidden"
            >
              ← {t('equipoPanel.volver')}
            </Link>
            <h1 ref={tituloRef} tabIndex={-1} className="font-display text-[22px] font-bold md:text-[28px]">
              {t('equipoPanel.titulo')}
            </h1>
            <p className="mt-1 text-xs text-hc-muted md:text-sm">{t('equipoPanel.subtitulo')}</p>
          </div>
          {!porQuitar && !mostrarForm && !impersonando ? (
            <div>
              <Boton disabled={cupo?.lleno} onClick={() => setMostrarForm(true)}>{t('equipoPanel.invitar')}</Boton>
            </div>
          ) : null}
        </div>

        {porQuitar ? (
          <div className="mt-6">
            <ConfirmacionQuitar
              miembro={porQuitar}
              guardando={quitando}
              onConfirmar={() => void confirmarQuitar(porQuitar)}
              onCancelar={cerrarConfirmacion}
            />
          </div>
        ) : (
          <>
            {cupo ? <AvisoCupo cupo={cupo} rutaPlan={ruta('plan')} /> : null}
            {/* Soporte invita solo por su propia vía (código 2FA y aviso al dueño); fuera de soporte no pinta nada. */}
            <EquipoInvitarSoporte />
            {mostrarForm ? (
              <EquipoInvitar
                onCerrar={() => {
                  setMostrarForm(false)
                  tituloRef.current?.focus()
                }}
                onInvitado={recargar}
              />
            ) : null}
            <ListadoFeedback
              cargando={cargando}
              error={error ? t('equipoPanel.errorCarga') : null}
              cantidad={visibles.length}
              skeletonLabel={t('equipoPanel.cargando')}
              empty={null}
            >
              <ListaStagger className="mt-6 flex flex-col gap-3">
                {visibles.map((item) => (
                  <ItemListaStagger key={String(item.id)}>
                    <FilaMiembro
                      miembro={item}
                      onPedirQuitar={() => {
                        setMostrarForm(false)
                        setPorQuitar(item)
                      }}
                      onRolCambiado={(rol) => {
                        setMiembros((prev) => prev.map((m) => (m.id === item.id ? { ...m, rolEnEmpresa: rol } : m)))
                      }}
                    />
                  </ItemListaStagger>
                ))}
              </ListaStagger>
            </ListadoFeedback>
            {!cargando && (error || errorPendientes) ? (
              <FalloCarga soloPendientes={!error} onReintentar={reintentar} />
            ) : null}
            {listo && !errorPendientes && !mostrarForm && equipoSinEmpleados(visibles, invitaciones.length) ? (
              <EstadoVacioConversacional titulo={t('equipoPanel.vacioTitulo')} mensaje={t('equipoPanel.vacioMensaje')} />
            ) : null}
            {listo ? <EquipoInvitaciones invitaciones={invitaciones} onCambio={recargar} /> : null}
            {listo ? <VisibilidadInventarioEquipo /> : null}
          </>
        )}
      </EntradaPagina>
    </main>
  )
}

/**
 * Por separado: si fallan las pendientes, los miembros se muestran igual (y se avisa).
 * En modo soporte no se piden invitaciones pendientes.
 */
export async function cargarDatosEquipo(impersonando: boolean) {
  const consultas: Promise<{ data: unknown }>[] = [equipoService.getAll()]
  if (!impersonando) consultas.push(equipoService.invitacionesPendientes())
  const [equipo, pendientes] = await Promise.allSettled(consultas)
  return {
    error: equipo.status === 'rejected',
    miembros: equipo.status === 'fulfilled' ? listaDe<MiembroEquipo>(equipo.value.data) : null,
    errorPendientes: !impersonando && pendientes?.status === 'rejected',
    invitaciones: !impersonando && pendientes?.status === 'fulfilled'
      ? listaDe<InvitacionPendiente>(pendientes.value.data)
      : [],
  }
}

function listaDe<T>(data: unknown): T[] {
  if (Array.isArray(data)) return data as T[]
  const interna = (data as { data?: unknown } | null)?.data
  return Array.isArray(interna) ? interna as T[] : []
}

function AvisoCupo({ cupo, rutaPlan }: Readonly<{ cupo: CupoEquipo; rutaPlan: string }>) {
  const { t } = useTranslation()
  if (!cupo.lleno) {
    return (
      <p className="mt-4 text-xs text-hc-muted md:text-[13px]">
        {t('equipoPanel.cupo', { usados: cupo.usados, max: cupo.max })}
      </p>
    )
  }
  return (
    <div
      role="status"
      className="mt-4 flex flex-wrap items-center gap-x-3 rounded-xl border border-hc-border bg-hc-surface-2 px-4 py-2 md:max-w-[760px]"
    >
      <p className="min-w-0 flex-1 basis-60 py-1 text-[13px] text-hc-text">
        {t('equipoPanel.cupoLleno', { max: cupo.max })}
      </p>
      <Link to={rutaPlan} className="inline-flex min-h-11 items-center text-sm font-semibold text-hc-primary-text">
        {t('equipoPanel.verPlanes')}
      </Link>
    </div>
  )
}

function FalloCarga({ soloPendientes, onReintentar }: Readonly<{ soloPendientes: boolean; onReintentar: () => void }>) {
  const { t } = useTranslation()
  return (
    <div className="mt-4 flex flex-col items-start">
      {soloPendientes ? <p role="alert" className="text-sm text-hc-danger">{t('equipoPanel.errorPendientes')}</p> : null}
      <button type="button" onClick={onReintentar} className="min-h-11 text-sm font-semibold text-hc-primary-text">
        {t('equipoPanel.reintentar')}
      </button>
    </div>
  )
}

type ConfirmacionQuitarProps = Readonly<{
  miembro: MiembroEquipo
  guardando: boolean
  onConfirmar: () => void
  onCancelar: () => void
}>

function ConfirmacionQuitar({ miembro, guardando, onConfirmar, onCancelar }: ConfirmacionQuitarProps) {
  const { t } = useTranslation()
  const textoRol = useTextoRolEquipo()
  return (
    <ConfirmacionEquipo
      nombre={nombreVisibleMiembro(miembro)}
      detalle={textoRol(miembro.rolEnEmpresa).label}
      pregunta={t('equipoPanel.quitarPregunta')}
      confirmar={t(guardando ? 'equipoPanel.quitando' : 'equipoPanel.quitarConfirmar')}
      cancelar={t('equipoPanel.cancelar')}
      guardando={guardando}
      onConfirmar={onConfirmar}
      onCancelar={onCancelar}
    />
  )
}

type FilaMiembroProps = Readonly<{
  miembro: MiembroEquipo
  onPedirQuitar: () => void
  onRolCambiado: (rol: string) => void
}>

function FilaMiembro({ miembro, onPedirQuitar, onRolCambiado }: FilaMiembroProps) {
  const { t } = useTranslation()
  const textoRol = useTextoRolEquipo()
  const [editandoRol, setEditandoRol] = useState(false)
  const nombre = nombreVisibleMiembro(miembro)
  const activo = miembro.estado === 1

  return (
    <article className="flex flex-wrap items-center gap-3 rounded-[10px] border border-hc-border bg-hc-surface p-3.5 md:px-4 md:py-3">
      <span
        aria-hidden
        className="flex size-11 shrink-0 items-center justify-center rounded-full bg-[var(--hc-surface-2)] text-sm font-bold text-hc-muted md:size-12 md:text-base"
      >
        {nombre.slice(0, 1).toUpperCase()}
      </span>
      <div className="min-w-0 flex-1 basis-40">
        <p className="truncate text-sm font-semibold md:text-[15px]">{nombre}</p>
        {miembro.correo && miembro.correo !== nombre ? (
          <p className="truncate text-xs text-hc-muted md:text-[13px]">{miembro.correo}</p>
        ) : null}
        <p className="text-xs text-hc-muted md:text-[13px]">{textoRol(miembro.rolEnEmpresa).label}</p>
      </div>
      <span
        className="shrink-0 rounded-md px-2.5 py-1 text-xs font-semibold"
        style={{
          background: activo ? 'var(--hc-success-bg)' : 'var(--hc-surface-2)',
          color: activo ? 'var(--hc-success-text)' : 'var(--hc-muted)',
        }}
      >
        {t(activo ? 'equipoPanel.estadoActivo' : 'equipoPanel.estadoPendiente')}
      </span>
      {puedeCambiarRolMiembro(miembro) && !editandoRol ? (
        <button
          type="button"
          onClick={() => setEditandoRol(true)}
          aria-label={t('equipoPanel.cambiarRolDe', { nombre })}
          className="min-h-11 shrink-0 px-2 text-xs font-semibold text-hc-primary-text"
        >
          {t('equipoPanel.cambiarRol')}
        </button>
      ) : null}
      {puedeQuitarMiembro(miembro) ? (
        <button
          type="button"
          onClick={onPedirQuitar}
          aria-label={t('equipoPanel.quitarA', { nombre })}
          className="min-h-11 shrink-0 px-2 text-xs font-semibold text-hc-danger"
        >
          {t('equipoPanel.quitar')}
        </button>
      ) : null}
      {editandoRol ? (
        <EditorRol
          miembro={miembro}
          nombre={nombre}
          onCerrar={() => setEditandoRol(false)}
          onRolCambiado={onRolCambiado}
        />
      ) : null}
    </article>
  )
}

type EditorRolProps = Readonly<{
  miembro: MiembroEquipo
  nombre: string
  onCerrar: () => void
  onRolCambiado: (rol: string) => void
}>

export function EditorRol({ miembro, nombre, onCerrar, onRolCambiado }: EditorRolProps) {
  const { t } = useTranslation()
  const toast = useToast()
  const textoRol = useTextoRolEquipo()
  const [rol, setRol] = useState(miembro.rolEnEmpresa ?? 'EDITOR')
  const [guardando, setGuardando] = useState(false)

  async function guardar() {
    if (rol === miembro.rolEnEmpresa) {
      onCerrar()
      return
    }
    setGuardando(true)
    try {
      await equipoService.cambiarRol(miembro.id, rol)
      onRolCambiado(rol)
      onCerrar()
      toast({ message: t('equipoPanel.rolActualizado'), type: 'success' })
    } catch (err: unknown) {
      toast({ message: mensajeErrorEquipo(err, t('equipoPanel.rolError')), type: 'error' })
      setGuardando(false)
    }
  }

  return (
    <div className="flex w-full flex-wrap items-center gap-2 border-t border-hc-border pt-3">
      <div className="flex min-w-0 flex-1 flex-col gap-1">
        <select
          value={rol}
          onChange={(e) => setRol(e.target.value)}
          disabled={guardando}
          aria-label={t('equipoPanel.rolDe', { nombre })}
          className="min-h-11 w-full min-w-0 rounded-[10px] border border-hc-border bg-hc-surface px-3 text-sm text-hc-text"
        >
          {rolesParaCambiar(miembro.rolEnEmpresa).map((r) => (
            <option key={r} value={r}>{textoRol(r).label}</option>
          ))}
        </select>
        <p className="text-xs text-hc-muted">{textoRol(rol).desc}</p>
      </div>
      <button
        type="button"
        onClick={() => void guardar()}
        disabled={guardando}
        className="min-h-11 rounded-[10px] bg-hc-primary-boton px-4 text-sm font-semibold text-white disabled:bg-hc-primary-boton-inactivo"
      >
        {t('equipoPanel.guardar')}
      </button>
      <button
        type="button"
        onClick={onCerrar}
        disabled={guardando}
        className="min-h-11 px-3 text-sm font-semibold text-hc-muted"
      >
        {t('equipoPanel.cancelar')}
      </button>
    </div>
  )
}

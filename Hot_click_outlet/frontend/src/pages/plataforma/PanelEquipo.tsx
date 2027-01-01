import { useCallback, useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { adminService } from '@/services/orderService'
import { mensajeErrorEquipo, useTextoRolEquipo } from '@/pages/admin/equipo/equipoHelpers'
import {
  MOTIVO_MAX, MOTIVO_MIN, ROLES_EQUIPO, ROL_DUENO, aplicarCambio, claveConfirmacion, invitacionCompleta, miembrosDe,
  motivoValido, type CambioEquipo, type Miembro,
} from './equipoNegocio'
import { Aviso, BOTON_AZUL, BOTON_PRIMARIO, BOTON_SECUNDARIO, CAMPO, Carga, Chip, TARJETA, TITULO } from './piezas'

const ETIQUETA = 'block text-[13px] font-semibold text-hc-n-600'

/** Equipo de un negocio desde la consola: indicar el dueño, cambiar roles, quitar e invitar. Todo cambio pide motivo. */
export function PanelEquipo({ id }: { id: string }) {
  const { t } = useTranslation()
  const [miembros, setMiembros] = useState<Miembro[]>([])
  const [estado, setEstado] = useState<'carga' | 'listo' | 'error'>('carga')
  const [cambio, setCambio] = useState<CambioEquipo | null>(null)
  const [aviso, setAviso] = useState('')

  const cargar = useCallback(() => adminService.getEmpresaTab(id, 'equipo')
    .then((r) => { setMiembros(miembrosDe(r.data)); setEstado('listo') })
    .catch((err: unknown) => { console.error(err); setEstado('error') }), [id])

  useEffect(() => { void cargar() }, [cargar])

  function pedir(nuevo: CambioEquipo) {
    setAviso('')
    setCambio(nuevo)
  }

  function alGuardar(hecho: CambioEquipo) {
    setCambio(null)
    setAviso(t(hecho.tipo === 'invitar' ? 'equipoConsola.invitado' : 'equipoConsola.guardado'))
    void cargar()
  }

  if (estado === 'carga') return <Carga />
  if (estado === 'error') return <Aviso>{t('equipoConsola.errorCarga')}</Aviso>
  const sinDueno = !miembros.some((m) => m.rol === ROL_DUENO)
  return (
    <div className="grid gap-3">
      {sinDueno && <Aviso tono="aviso">{t('equipoConsola.sinDueno')}</Aviso>}
      {aviso && <p role="status" className="text-sm font-semibold text-hc-n-900">{aviso}</p>}
      {cambio && <Confirmar key={JSON.stringify(cambio)} id={id} cambio={cambio} onCancelar={() => setCambio(null)} onListo={() => alGuardar(cambio)} />}
      <section className={TARJETA}>
        <h2 className={TITULO}>{t('equipoConsola.titulo')}</h2>
        <p className="mt-1 text-sm text-hc-n-600">{t('equipoConsola.detalle')}</p>
        <ul className="mt-3 divide-y divide-hc-n-200">
          {miembros.map((m) => <FilaMiembro key={m.id} miembro={m} onPedir={pedir} />)}
        </ul>
      </section>
      <Invitar onPedir={pedir} />
    </div>
  )
}

export function FilaMiembro({ miembro, onPedir }: { miembro: Miembro; onPedir: (c: CambioEquipo) => void }) {
  const { t } = useTranslation()
  const textoRol = useTextoRolEquipo()
  const nombre = miembro.nombre || miembro.correo
  const esDueno = miembro.rol === ROL_DUENO
  const rolConocido = (ROLES_EQUIPO as readonly string[]).includes(miembro.rol)
  return (
    <li className="flex flex-col gap-2 py-3 md:flex-row md:items-center md:justify-between">
      <div className="min-w-0">
        <p className="truncate text-sm font-semibold text-hc-n-900">{nombre}</p>
        <p className="truncate text-[13px] text-hc-n-600">{miembro.correo}</p>
      </div>
      {esDueno ? <Chip tono="azul">{textoRol(ROL_DUENO).label}</Chip> : (
        <div className="flex flex-wrap items-center gap-2">
          <select
            aria-label={t('equipoConsola.rolDe', { nombre })}
            className={`${CAMPO} md:w-auto`}
            value={miembro.rol}
            onChange={(e) => onPedir({ tipo: 'rol', miembro, rol: e.target.value })}
          >
            {!rolConocido && <option value={miembro.rol}>{textoRol(miembro.rol).label}</option>}
            {ROLES_EQUIPO.map((r) => <option key={r} value={r}>{textoRol(r).label}</option>)}
          </select>
          <button type="button" className={BOTON_AZUL} onClick={() => onPedir({ tipo: 'dueno', miembro })}>{t('equipoConsola.hacerDueno')}</button>
          <button type="button" className={BOTON_SECUNDARIO} onClick={() => onPedir({ tipo: 'quitar', miembro })}>{t('equipoConsola.quitar')}</button>
        </div>
      )}
    </li>
  )
}

function Invitar({ onPedir }: { onPedir: (c: CambioEquipo) => void }) {
  const { t } = useTranslation()
  const textoRol = useTextoRolEquipo()
  const [nombre, setNombre] = useState('')
  const [correo, setCorreo] = useState('')
  const [rol, setRol] = useState<string>('EDITOR')
  return (
    <form className={TARJETA} onSubmit={(e) => { e.preventDefault(); onPedir({ tipo: 'invitar', nombre, correo, rol }) }}>
      <h2 className={TITULO}>{t('equipoConsola.invitarTitulo')}</h2>
      <p className="mt-1 text-sm text-hc-n-600">{t('equipoConsola.invitarDetalle')}</p>
      <div className="mt-3 grid gap-3 md:grid-cols-3">
        <label className={ETIQUETA}>
          {t('equipoConsola.nombre')}
          <input value={nombre} maxLength={150} onChange={(e) => setNombre(e.target.value)} className={`mt-1 ${CAMPO}`} />
        </label>
        <label className={ETIQUETA}>
          {t('equipoConsola.correo')}
          <input type="email" value={correo} maxLength={150} onChange={(e) => setCorreo(e.target.value)} className={`mt-1 ${CAMPO}`} />
        </label>
        <label className={ETIQUETA}>
          {t('equipoConsola.rol')}
          <select value={rol} onChange={(e) => setRol(e.target.value)} className={`mt-1 ${CAMPO}`}>
            {[...ROLES_EQUIPO, ROL_DUENO].map((r) => <option key={r} value={r}>{textoRol(r).label}</option>)}
          </select>
        </label>
      </div>
      <button type="submit" className={`${BOTON_SECUNDARIO} mt-3`} disabled={!invitacionCompleta(nombre, correo)}>{t('equipoConsola.invitar')}</button>
    </form>
  )
}

function Confirmar({ id, cambio, onCancelar, onListo }: {
  id: string; cambio: CambioEquipo; onCancelar: () => void; onListo: () => void
}) {
  const { t } = useTranslation()
  const textoRol = useTextoRolEquipo()
  const [motivo, setMotivo] = useState('')
  const [error, setError] = useState('')
  const [ocupado, setOcupado] = useState(false)
  const nombre = cambio.tipo === 'invitar' ? cambio.nombre.trim() : cambio.miembro.nombre || cambio.miembro.correo
  const rol = cambio.tipo === 'rol' || cambio.tipo === 'invitar' ? textoRol(cambio.rol).label : ''

  async function guardar() {
    setOcupado(true)
    setError('')
    try {
      await aplicarCambio(id, cambio, motivo)
      onListo()
    } catch (err) {
      console.error(err)
      setError(mensajeErrorEquipo(err, t('equipoConsola.errorGuardar')))
      setOcupado(false)
    }
  }

  return (
    <section className={`${TARJETA} border-hc-blue-600`} aria-labelledby="equipo-confirmar">
      <h2 id="equipo-confirmar" className={TITULO}>{t('equipoConsola.confirmarTitulo')}</h2>
      <p className="mt-1 text-sm text-hc-n-900">{t(claveConfirmacion(cambio), { nombre, rol })}</p>
      <label className={`mt-3 ${ETIQUETA}`}>
        {t('equipoConsola.motivo', { min: MOTIVO_MIN })}
        <textarea autoFocus value={motivo} maxLength={MOTIVO_MAX} onChange={(e) => setMotivo(e.target.value)} className={`mt-1 min-h-20 py-2 ${CAMPO}`} />
      </label>
      {error && <p role="alert" className="mt-2 text-sm font-semibold text-hc-primary-text">{error}</p>}
      <div className="mt-3 flex flex-wrap gap-2">
        <button type="button" className={BOTON_PRIMARIO} disabled={ocupado || !motivoValido(motivo)} onClick={() => void guardar()}>{t('equipoConsola.confirmarBoton')}</button>
        <button type="button" className={BOTON_SECUNDARIO} disabled={ocupado} onClick={onCancelar}>{t('equipoConsola.cancelar')}</button>
      </div>
    </section>
  )
}

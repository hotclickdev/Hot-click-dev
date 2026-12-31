import { useEffect, useId, useMemo, useRef, useState, type ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import {
  TIPOS_IDENTIFICACION_POS,
  consultableEnHacienda,
  formatearIdentificacionPos,
  normalizarIdentificacionPos,
  validarComprobantePos,
  type DatosComprobantePos,
  type ModoComprobantePos,
  type TipoIdentificacionPos,
} from './datosClientePos'
import {
  ControladorConsultaCedula,
  consultarCedulaHacienda,
  type ConsultarCedulaFn,
  type EstadoConsultaCedula,
  type ResultadoCedulaPos,
} from './consultaCedulaPos'

const MODOS: readonly ModoComprobantePos[] = ['sin', 'datos', 'factura']

type Props = {
  valor: DatosComprobantePos
  onChange: (siguiente: DatosComprobantePos) => void
  /** Solo para pruebas y galerías: la consulta real va siempre por el backend. */
  consultar?: ConsultarCedulaFn
}

const estiloInput = {
  backgroundColor: 'var(--hc-surface-2)',
  border: '1px solid var(--hc-border)',
  color: 'var(--hc-text)',
} as const

/** Datos del cliente en la caja: consumidor final por defecto, datos opcionales o factura electrónica. */
export default function ComprobantePos({ valor, onChange, consultar = consultarCedulaHacienda }: Readonly<Props>) {
  const { t } = useTranslation()
  const grupo = useId()
  const cambiarModo = (modo: ModoComprobantePos) => onChange({ ...valor, modo, confirmado: false })

  return (
    <fieldset className="space-y-3 rounded-2xl border border-hc-border bg-hc-surface p-3">
      <legend className="px-1 text-xs font-semibold text-hc-muted">{t('pos.comprobante.legend')}</legend>
      <div className="grid gap-2">
        {MODOS.map((modo) => {
          const activo = valor.modo === modo
          return (
            <label
              key={modo}
              className="flex min-h-11 cursor-pointer flex-col gap-0.5 rounded-xl border p-2.5 has-[:focus-visible]:outline has-[:focus-visible]:outline-2 has-[:focus-visible]:outline-offset-2"
              style={{
                borderColor: activo ? 'var(--hc-primary)' : 'var(--hc-border)',
                backgroundColor: activo ? 'var(--hc-surface-2)' : 'transparent',
              }}
            >
              <span className="flex items-center gap-2 text-[13px] font-semibold text-hc-text">
                <input
                  type="radio"
                  name={`${grupo}-modo`}
                  checked={activo}
                  onChange={() => cambiarModo(modo)}
                  className="size-4 shrink-0 accent-hc-blue-600"
                  data-testid={`comprobante-modo-${modo}`}
                />
                {t(`pos.comprobante.modos.${modo}`)}
              </span>
              <span className="pl-6 text-[11px] leading-[15px] text-hc-muted">{t(`pos.comprobante.modos.${modo}Ayuda`)}</span>
            </label>
          )
        })}
      </div>
      {valor.modo === 'datos' && <DatosOpcionales valor={valor} onChange={onChange} />}
      {valor.modo === 'factura' && <DatosFactura valor={valor} onChange={onChange} consultar={consultar} />}
    </fieldset>
  )
}

function Campo({ id, etiqueta, opcional, error, ayuda, children }: Readonly<{
  id: string
  etiqueta: string
  opcional?: boolean
  error?: string
  ayuda?: string
  children: (aria: { id: string; 'aria-invalid': boolean; 'aria-describedby': string | undefined }) => ReactNode
}>) {
  const { t } = useTranslation()
  const idError = `${id}-error`
  const idAyuda = `${id}-ayuda`
  const describe = [error ? idError : null, ayuda ? idAyuda : null].filter(Boolean).join(' ') || undefined
  return (
    <div className="space-y-1">
      <label htmlFor={id} className="text-xs font-semibold text-hc-muted">
        {etiqueta}
        {opcional && <span className="ml-1 font-normal">({t('pos.comprobante.opcional')})</span>}
      </label>
      {children({ id, 'aria-invalid': Boolean(error), 'aria-describedby': describe })}
      {ayuda && <p id={idAyuda} className="text-[11px] text-hc-muted">{ayuda}</p>}
      {error && <p id={idError} role="alert" className="text-xs text-hc-danger">{error}</p>}
    </div>
  )
}

function DatosOpcionales({ valor, onChange }: Readonly<Pick<Props, 'valor' | 'onChange'>>) {
  const { t } = useTranslation()
  const base = useId()
  const [tocado, setTocado] = useState({ nombre: false, telefono: false, correo: false })
  const errores = validarComprobantePos(valor)
  const msg = (campo: 'nombre' | 'telefono' | 'correo') => {
    const e = errores[campo]
    return tocado[campo] && e ? t(`pos.comprobante.errores.${e}`) : undefined
  }
  const alSalir = (campo: keyof typeof tocado) => () => setTocado((p) => ({ ...p, [campo]: true }))
  return (
    <div className="grid gap-3 sm:grid-cols-2">
      <Campo id={`${base}-nombre`} etiqueta={t('pos.comprobante.datos.nombre')} opcional error={msg('nombre')}>
        {(a) => (
          <input {...a} value={valor.nombre} maxLength={100} autoComplete="off" onBlur={alSalir('nombre')}
            onChange={(e) => onChange({ ...valor, nombre: e.target.value })}
            className="w-full rounded-lg px-3 py-2 text-sm outline-none focus-visible:ring-2" style={estiloInput} />
        )}
      </Campo>
      <Campo id={`${base}-telefono`} etiqueta={t('pos.comprobante.datos.telefono')} opcional error={msg('telefono')}>
        {(a) => (
          <input {...a} value={valor.telefono} maxLength={20} inputMode="tel" autoComplete="off" onBlur={alSalir('telefono')}
            onChange={(e) => onChange({ ...valor, telefono: e.target.value })}
            className="w-full rounded-lg px-3 py-2 text-sm outline-none focus-visible:ring-2" style={estiloInput} />
        )}
      </Campo>
      <div className="sm:col-span-2">
        <Campo id={`${base}-correo`} etiqueta={t('pos.comprobante.datos.correo')} opcional error={msg('correo')}
          ayuda={t('pos.comprobante.datos.guardaCliente')}>
          {(a) => (
            <input {...a} type="email" value={valor.correo} maxLength={120} autoComplete="off" onBlur={alSalir('correo')}
              onChange={(e) => onChange({ ...valor, correo: e.target.value })}
              className="w-full rounded-lg px-3 py-2 text-sm outline-none focus-visible:ring-2" style={estiloInput} />
          )}
        </Campo>
      </div>
    </div>
  )
}

function useConsultaCedula(consultar: ConsultarCedulaFn, alEncontrar: (r: Extract<ResultadoCedulaPos, { estado: 'encontrado' }>) => void) {
  const [estado, setEstado] = useState<EstadoConsultaCedula>('idle')
  const [resultado, setResultado] = useState<ResultadoCedulaPos | null>(null)
  const controlador = useMemo(() => new ControladorConsultaCedula(consultar, (e, r) => {
    setEstado(e)
    setResultado(r)
  }), [consultar])
  useEffect(() => { controlador.alEncontrarUsar(alEncontrar) }, [controlador, alEncontrar])
  useEffect(() => () => controlador.cancelar(), [controlador])
  return { estado, resultado, controlador }
}

function DatosFactura({ valor, onChange, consultar }: Readonly<Required<Pick<Props, 'consultar'>> & Pick<Props, 'valor' | 'onChange'>>) {
  const { t } = useTranslation()
  const base = useId()
  const [tocado, setTocado] = useState({ numeroId: false, razonSocial: false, correoFactura: false })
  const valorRef = useRef(valor)
  useEffect(() => { valorRef.current = valor })
  const { estado, resultado, controlador } = useConsultaCedula(consultar, (r) => {
    // Rellena nombre y tipo; el cajero puede corregirlos después.
    onChange({ ...valorRef.current, razonSocial: r.nombre, tipoId: r.tipo, confirmado: false })
  })
  const errores = validarComprobantePos(valor)
  const msg = (campo: 'numeroId' | 'razonSocial' | 'correoFactura') => {
    const e = errores[campo]
    return tocado[campo] && e ? t(`pos.comprobante.errores.${e}`) : undefined
  }
  const marcar = (campo: keyof typeof tocado) => () => setTocado((p) => ({ ...p, [campo]: true }))
  const cambiar = (parcial: Partial<DatosComprobantePos>) => onChange({ ...valor, ...parcial, confirmado: false })

  const cambiarNumero = (crudo: string, tipo: TipoIdentificacionPos) => {
    const numero = normalizarIdentificacionPos(tipo, crudo)
    // La ref se adelanta para que un resultado recordado (síncrono) no pise lo que se acaba de escribir.
    valorRef.current = { ...valor, numeroId: numero, tipoId: tipo, confirmado: false }
    onChange(valorRef.current)
    controlador.cambio(tipo, numero)
  }
  const consultable = consultableEnHacienda(valor.tipoId, valor.numeroId)
  const listo = Object.keys(errores).length === 0 || (Object.keys(errores).length === 1 && errores.confirmado)

  return (
    <div className="space-y-3">
      <div className="grid gap-3 sm:grid-cols-2">
        <Campo id={`${base}-tipo`} etiqueta={t('pos.comprobante.factura.tipoId')}>
          {(a) => (
            <select {...a} value={valor.tipoId}
              onChange={(e) => cambiarNumero(valor.numeroId, e.target.value as TipoIdentificacionPos)}
              className="w-full rounded-lg px-3 py-2 text-sm outline-none focus-visible:ring-2" style={estiloInput}>
              {TIPOS_IDENTIFICACION_POS.map((tipo) => (
                <option key={tipo} value={tipo}>{t(`pos.comprobante.tipos.${tipo}`)}</option>
              ))}
            </select>
          )}
        </Campo>
        <Campo id={`${base}-numero`} etiqueta={t('pos.comprobante.factura.numeroId')} error={msg('numeroId')}
          ayuda={t(`pos.comprobante.formato.${valor.tipoId}`)}>
          {(a) => (
            <input {...a} value={valor.numeroId} inputMode={valor.tipoId === 'extranjero' ? 'text' : 'numeric'}
              autoComplete="off" maxLength={valor.tipoId === 'extranjero' ? 20 : 12} onBlur={marcar('numeroId')}
              onChange={(e) => cambiarNumero(e.target.value, valor.tipoId)}
              className="w-full rounded-lg px-3 py-2 text-sm tabular-nums outline-none focus-visible:ring-2" style={estiloInput} />
          )}
        </Campo>
      </div>
      <EstadoConsulta estado={estado} resultado={resultado}
        puedeReintentar={consultable && (estado === 'no_disponible' || estado === 'no_encontrado')}
        onReintentar={() => controlador.reintentar(valor.tipoId, valor.numeroId)} />
      <Campo id={`${base}-razon`} etiqueta={t('pos.comprobante.factura.razonSocial')} error={msg('razonSocial')}>
        {(a) => (
          <input {...a} value={valor.razonSocial} maxLength={100} autoComplete="off" onBlur={marcar('razonSocial')}
            onChange={(e) => cambiar({ razonSocial: e.target.value })}
            className="w-full rounded-lg px-3 py-2 text-sm outline-none focus-visible:ring-2" style={estiloInput} />
        )}
      </Campo>
      <Campo id={`${base}-correo`} etiqueta={t('pos.comprobante.factura.correo')} error={msg('correoFactura')}>
        {(a) => (
          <input {...a} type="email" value={valor.correoFactura} maxLength={120} autoComplete="off" onBlur={marcar('correoFactura')}
            onChange={(e) => cambiar({ correoFactura: e.target.value })}
            className="w-full rounded-lg px-3 py-2 text-sm outline-none focus-visible:ring-2" style={estiloInput} />
        )}
      </Campo>
      <p className="text-[11px] leading-[15px] text-hc-muted">{t('pos.comprobante.factura.iva')}</p>
      <p className="text-[11px] leading-[15px] text-hc-muted">{t('pos.comprobante.factura.privacidad')}</p>
      {listo ? <ResumenFactura valor={valor} onChange={onChange} /> : null}
    </div>
  )
}

function EstadoConsulta({ estado, resultado, puedeReintentar, onReintentar }: Readonly<{
  estado: EstadoConsultaCedula
  resultado: ResultadoCedulaPos | null
  puedeReintentar: boolean
  onReintentar: () => void
}>) {
  const { t } = useTranslation()
  if (estado === 'idle') return null
  let texto: string
  if (estado === 'consultando') texto = t('pos.comprobante.consulta.consultando')
  else if (estado === 'encontrado' && resultado?.estado === 'encontrado') {
    texto = t('pos.comprobante.consulta.encontrado', {
      nombre: resultado.nombre,
      persona: t(resultado.persona === 'juridica' ? 'pos.comprobante.consulta.personaJuridica' : 'pos.comprobante.consulta.personaFisica'),
    })
  } else if (estado === 'no_encontrado') texto = t('pos.comprobante.consulta.noEncontrado')
  else texto = t('pos.comprobante.consulta.noDisponible')
  return (
    <div className="flex flex-wrap items-center gap-2 text-xs" role="status" aria-live="polite">
      <span className={estado === 'encontrado' ? 'font-semibold text-hc-success-text' : 'text-hc-muted'}>{texto}</span>
      {puedeReintentar && (
        <button type="button" onClick={onReintentar} className="min-h-11 px-2 font-semibold underline underline-offset-2 text-hc-link">
          {t('pos.comprobante.consulta.reintentar')}
        </button>
      )}
    </div>
  )
}

function ResumenFactura({ valor, onChange }: Readonly<Pick<Props, 'valor' | 'onChange'>>) {
  const { t } = useTranslation()
  const id = useId()
  return (
    <section aria-labelledby={`${id}-t`} className="space-y-2 rounded-xl border border-hc-border bg-hc-surface-2 p-3">
      <h2 id={`${id}-t`} className="text-xs font-bold text-hc-text">{t('pos.comprobante.resumen.titulo')}</h2>
      <dl className="grid grid-cols-[auto_1fr] gap-x-3 gap-y-1 text-xs">
        <dt className="text-hc-muted">{t('pos.comprobante.resumen.identificacion')}</dt>
        <dd className="font-medium tabular-nums text-hc-text">
          {t(`pos.comprobante.tipos.${valor.tipoId}`)} · {formatearIdentificacionPos(valor.tipoId, valor.numeroId)}
        </dd>
        <dt className="text-hc-muted">{t('pos.comprobante.resumen.nombre')}</dt>
        <dd className="break-words font-medium text-hc-text">{valor.razonSocial.trim()}</dd>
        <dt className="text-hc-muted">{t('pos.comprobante.resumen.correo')}</dt>
        <dd className="break-all font-medium text-hc-text">{valor.correoFactura.trim()}</dd>
      </dl>
      <label className="flex min-h-11 cursor-pointer items-center gap-2 text-[13px] font-semibold text-hc-text">
        <input type="checkbox" checked={valor.confirmado} onChange={(e) => onChange({ ...valor, confirmado: e.target.checked })}
          className="size-4 shrink-0 accent-hc-blue-600" data-testid="comprobante-confirmar" />
        {t('pos.comprobante.resumen.confirmar')}
      </label>
    </section>
  )
}

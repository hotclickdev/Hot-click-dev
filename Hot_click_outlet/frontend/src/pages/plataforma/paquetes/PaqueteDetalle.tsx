import { useEffect, useRef, useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { inventarioPaqueteService, type PaqueteLinea } from '@/services/inventarioPaqueteService'
import type { Id } from '@/types/api'
import { formatPrice } from '@/utils/format'
import { Aviso, BOTON_PRIMARIO, BOTON_SECUNDARIO, CAMPO, Carga, Metrica, PanelLateral, Resumen } from '../piezas'
import { ChipEstadoPaquete } from './ChipEstadoPaquete'
import {
  LINEA_VACIA, accionesPermitidas, cuerpoLinea, destinoPaquete, formDeLinea, lineasEnConflicto, stockCalculado,
  validarLinea, valorVentaCalculado, type FormLinea,
} from './paquetesLogica'
import { mensajeDeError } from './mensajeError'

/** `original` es la línea que se edita; null cuando es una línea nueva. */
type Edicion = { original: PaqueteLinea | null; form: FormLinea }

const CLAVE_LISTA = ['plataforma', 'paquetes-inventario'] as const

/** Detalle del paquete: stock calculado, líneas editables mientras esté abierto y cerrar/reabrir. */
export default function PaqueteDetalle({ id, onCerrar }: { id: Id; onCerrar: () => void }) {
  const { t } = useTranslation()
  const cliente = useQueryClient()
  const clave = ['plataforma', 'paquetes-inventario', id] as const
  const [error, setError] = useState('')
  const [editando, setEditando] = useState<Edicion | null>(null)

  const consulta = useQuery({ queryKey: clave, queryFn: async () => (await inventarioPaqueteService.obtener(id)).data })
  const paquete = consulta.data
  const permitido = accionesPermitidas(paquete?.estado)
  const lineas = paquete?.lineas ?? []

  async function refrescar() {
    await Promise.all([cliente.invalidateQueries({ queryKey: clave }), cliente.invalidateQueries({ queryKey: CLAVE_LISTA, exact: true })])
  }
  const alFallar = (err: unknown) => setError(mensajeDeError(err, t('paquetesInventario.detalle.errorAccion')))

  const cambiarEstado = useMutation({
    mutationFn: (accion: 'cerrar' | 'reabrir') => (accion === 'cerrar' ? inventarioPaqueteService.cerrar(id) : inventarioPaqueteService.reabrir(id)),
    onSuccess: async () => { setError(''); setEditando(null); await refrescar() },
    onError: alFallar,
  })
  const guardarLinea = useMutation({
    mutationFn: (e: Edicion) => (e.original == null
      ? inventarioPaqueteService.agregarLinea(id, cuerpoLinea(e.form))
      : inventarioPaqueteService.actualizarLinea(id, e.original.id, cuerpoLinea(e.form, e.original))),
    onSuccess: async () => { setError(''); setEditando(null); await refrescar() },
    onError: alFallar,
  })
  const borrarLinea = useMutation({
    mutationFn: (lineaId: Id) => inventarioPaqueteService.eliminarLinea(id, lineaId),
    onSuccess: async () => { setError(''); await refrescar() },
    onError: alFallar,
  })

  function enviar(evento: FormEvent) {
    evento.preventDefault()
    if (!editando) return
    const invalido = validarLinea(editando.form)
    if (invalido) {
      setError(t(`paquetesInventario.linea.errores.${invalido}`))
      return
    }
    setError('')
    guardarLinea.mutate(editando)
  }

  const titulo = paquete ? t('paquetesInventario.detalle.titulo', { codigo: paquete.codigo }) : t('paquetesInventario.detalle.tituloCargando')
  const ocupado = cambiarEstado.isPending || guardarLinea.isPending || borrarLinea.isPending

  return (
    <PanelLateral titulo={titulo} detalle={paquete ? destinoPaquete(paquete) || t('paquetesInventario.lista.sinDestino') : undefined} onCerrar={onCerrar}>
      {consulta.isLoading && <Carga />}
      {consulta.isError && <Aviso tono="aviso">{t('paquetesInventario.detalle.error')}</Aviso>}
      {paquete && (
        <>
          <div className="flex flex-wrap items-center gap-2">
            <ChipEstadoPaquete estado={paquete.estado} />
            {permitido.cerrar && (
              <button type="button" className={BOTON_SECUNDARIO} disabled={ocupado} onClick={() => cambiarEstado.mutate('cerrar')}>
                {t('paquetesInventario.detalle.cerrar')}
              </button>
            )}
            {permitido.reabrir && (
              <button type="button" className={BOTON_SECUNDARIO} disabled={ocupado} onClick={() => cambiarEstado.mutate('reabrir')}>
                {t('paquetesInventario.detalle.reabrir')}
              </button>
            )}
          </div>
          <p className="text-xs text-hc-n-600">
            {permitido.editar ? t('paquetesInventario.detalle.ayudaAbierto')
              : permitido.reabrir ? t('paquetesInventario.detalle.ayudaCerrado') : t('paquetesInventario.detalle.ayudaAsignado')}
          </p>
          {paquete.notas && <p className="whitespace-pre-line rounded-[12px] bg-hc-n-50 p-3 text-sm text-hc-n-900">{paquete.notas}</p>}
          <Resumen etiqueta={t('paquetesInventario.detalle.resumen')}>
            <Metrica etiqueta={t('paquetesInventario.detalle.stockTotal')} valor={String(stockCalculado(lineas))} nota={t('paquetesInventario.detalle.stockNota')} />
            <Metrica etiqueta={t('paquetesInventario.detalle.lineas')} valor={String(lineas.length)}
              nota={lineasEnConflicto(lineas) > 0 ? t('paquetesInventario.detalle.conflictos', { count: lineasEnConflicto(lineas) }) : undefined} tono="baja" />
            <Metrica etiqueta={t('paquetesInventario.detalle.valorVenta')} valor={formatPrice(valorVentaCalculado(lineas))} />
          </Resumen>
          {error && <p role="alert" className="text-sm font-semibold text-hc-primary-text">{error}</p>}
          {permitido.editar && !editando && (
            <button type="button" className={BOTON_PRIMARIO} onClick={() => setEditando({ original: null, form: LINEA_VACIA })}>
              {t('paquetesInventario.linea.agregar')}
            </button>
          )}
          {editando && (
            <FormularioLinea
              estado={editando}
              guardando={guardarLinea.isPending}
              onCambio={(form) => setEditando({ ...editando, form })}
              onEnviar={enviar}
              onCancelar={() => { setEditando(null); setError('') }}
            />
          )}
          {lineas.length === 0
            ? <Aviso>{t('paquetesInventario.detalle.sinLineas')}</Aviso>
            : (
              <ul className="grid gap-2" aria-label={t('paquetesInventario.detalle.listaLineas')}>
                {lineas.map((l) => (
                  <FilaLinea key={l.id} linea={l} editable={permitido.editar && !editando} ocupado={ocupado}
                    onEditar={() => { setError(''); setEditando({ original: l, form: formDeLinea(l) }) }}
                    onBorrar={() => borrarLinea.mutate(l.id)} />
                ))}
              </ul>
            )}
        </>
      )}
    </PanelLateral>
  )
}

function FilaLinea({ linea, editable, ocupado, onEditar, onBorrar }: {
  linea: PaqueteLinea; editable: boolean; ocupado: boolean; onEditar: () => void; onBorrar: () => void
}) {
  const { t } = useTranslation()
  const [confirmando, setConfirmando] = useState(false)
  const cancelar = useRef<HTMLButtonElement>(null)
  useEffect(() => { if (confirmando) cancelar.current?.focus() }, [confirmando])
  const pregunta = t('paquetesInventario.linea.confirmarQuitar', { nombre: linea.nombre })
  return (
    <li className="grid gap-1 rounded-[12px] border border-hc-n-200 bg-hc-surface p-3">
      <div className="flex items-start justify-between gap-2">
        <p className="min-w-0 break-words font-semibold text-hc-n-900">{linea.nombre}</p>
        <p className="whitespace-nowrap font-display text-lg font-extrabold tabular-nums text-hc-n-900">
          {linea.stock}<span className="ml-1 text-xs font-semibold text-hc-n-600">{t('paquetesInventario.linea.unidades')}</span>
        </p>
      </div>
      <p className="text-xs text-hc-n-600">
        {[linea.barcode && `${t('paquetesInventario.linea.barcode')} ${linea.barcode}`, linea.sku && `SKU ${linea.sku}`].filter(Boolean).join(' · ')}
      </p>
      <p className="text-sm text-hc-n-600">
        {t('paquetesInventario.linea.compra')} {formatPrice(linea.precioCompra)} · {t('paquetesInventario.linea.venta')} {formatPrice(linea.precioVenta)}
        {(linea.estado ?? '').toUpperCase() === 'CONFLICTO' && <strong className="ml-2 text-hc-primary-text">{t('paquetesInventario.linea.conflicto')}</strong>}
      </p>
      {linea.notasConflicto && <p className="text-xs text-hc-n-600">{linea.notasConflicto}</p>}
      {editable && confirmando && (
        <div role="group" aria-label={pregunta} className="mt-1 grid gap-2">
          <p className="break-words text-sm font-semibold text-hc-n-900">{pregunta}</p>
          <div className="flex flex-wrap gap-2">
            <button type="button" className={BOTON_PRIMARIO} disabled={ocupado} onClick={onBorrar}>{t('paquetesInventario.linea.siQuitar')}</button>
            <button ref={cancelar} type="button" className={BOTON_SECUNDARIO} disabled={ocupado} onClick={() => setConfirmando(false)}>{t('paquetesInventario.crear.cancelar')}</button>
          </div>
        </div>
      )}
      {editable && !confirmando && (
        <div className="mt-1 flex gap-2">
          <button type="button" className={BOTON_SECUNDARIO} disabled={ocupado} onClick={onEditar} aria-label={t('paquetesInventario.linea.editarDe', { nombre: linea.nombre })}>{t('paquetesInventario.linea.editar')}</button>
          <button type="button" className={BOTON_SECUNDARIO} disabled={ocupado} onClick={() => setConfirmando(true)} aria-label={t('paquetesInventario.linea.quitarDe', { nombre: linea.nombre })}>{t('paquetesInventario.linea.quitar')}</button>
        </div>
      )}
    </li>
  )
}

function FormularioLinea({ estado, guardando, onCambio, onEnviar, onCancelar }: {
  estado: Edicion
  guardando: boolean
  onCambio: (f: FormLinea) => void
  onEnviar: (e: FormEvent) => void
  onCancelar: () => void
}) {
  const { t } = useTranslation()
  const f = estado.form
  const formulario = useRef<HTMLFormElement>(null)
  // El formulario abre arriba de la lista: el foco en el primer campo lo trae a la vista aunque la línea esté abajo.
  useEffect(() => { formulario.current?.querySelector('input')?.focus() }, [])
  const campo = (clave: keyof FormLinea, etiqueta: string, numerico = false) => (
    <label className="grid gap-1 text-sm font-semibold text-hc-n-900">
      {etiqueta}
      <input className={CAMPO} value={f[clave]} inputMode={numerico ? 'numeric' : undefined} autoComplete="off"
        maxLength={clave === 'nombre' ? 200 : numerico ? 9 : 50} onChange={(e) => onCambio({ ...f, [clave]: e.target.value })} />
    </label>
  )
  return (
    <form ref={formulario} className="grid gap-3 rounded-[14px] border border-hc-blue-100 bg-hc-blue-50 p-3" onSubmit={onEnviar} noValidate
      aria-label={estado.original == null ? t('paquetesInventario.linea.agregar') : t('paquetesInventario.linea.editarDe', { nombre: estado.original.nombre })}>
      {campo('nombre', t('paquetesInventario.linea.nombre'))}
      <div className="grid gap-3 sm:grid-cols-2">
        {campo('barcode', t('paquetesInventario.linea.barcode'))}
        {campo('sku', 'SKU')}
        {campo('precioCompra', t('paquetesInventario.linea.compra'), true)}
        {campo('precioVenta', t('paquetesInventario.linea.venta'), true)}
        {campo('stock', t('paquetesInventario.linea.stock'), true)}
      </div>
      <div className="flex flex-wrap gap-2">
        <button type="submit" className={BOTON_PRIMARIO} disabled={guardando}>{guardando ? t('paquetesInventario.crear.guardando') : t('paquetesInventario.linea.guardar')}</button>
        <button type="button" className={BOTON_SECUNDARIO} onClick={onCancelar}>{t('paquetesInventario.crear.cancelar')}</button>
      </div>
    </form>
  )
}

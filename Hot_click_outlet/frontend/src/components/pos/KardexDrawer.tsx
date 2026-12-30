import { useId, useRef, useState, useEffect } from 'react'
import { useTranslation } from 'react-i18next'
import { KARDEX_POR_PAGINA, productService } from '@/services/productService'
import { useFocusTrap } from '@/hooks/useFocusTrap'
import CloseIcon from '@/components/ui/CloseIcon'
import { diferenciaUnidades, nombreTipo, sumarMovimientos } from './kardexMovimientos'
import type { Id } from '@/types/api'
import type { Producto } from '@/types/producto'

const fmtDate = (d: string | number | Date | null | undefined) => d ? new Date(d).toLocaleString('es-CR', { dateStyle: 'short', timeStyle: 'short' }) : '—'

const TIPO_COLORS: Record<string, { bg: string; text: string }> = {
  VENTA:              { bg: 'rgba(239,68,68,0.12)',   text: '#f87171' },
  VENTA_POS:          { bg: 'rgba(239,68,68,0.12)',   text: '#f87171' },
  COMPRA:             { bg: 'rgba(52,211,153,0.12)',  text: '#34d399' },
  AJUSTE_ENTRADA:     { bg: 'rgba(52,211,153,0.12)',  text: '#34d399' },
  AJUSTE_SALIDA:      { bg: 'rgba(239,68,68,0.12)',   text: '#f87171' },
  RESERVA:            { bg: 'rgba(251,191,36,0.12)',  text: '#fbbf24' },
  LIBERACION_RESERVA: { bg: 'rgba(251,191,36,0.12)',  text: '#fbbf24' },
  DEVOLUCION:         { bg: 'rgba(151,183,243,0.12)', text: 'var(--hc-blue-300)' },
  TRANSFERENCIA:      { bg: 'rgba(96,165,250,0.12)',  text: '#6490EA' },
}

function TipoBadge({ tipo }: { tipo?: string }) {
  const { bg, text } = TIPO_COLORS[tipo ?? ''] ?? { bg: 'var(--hc-surface-2)', text: 'var(--hc-muted)' }
  return (
    <span className="px-2 py-0.5 rounded-full text-[10px] font-semibold whitespace-nowrap"
      style={{ backgroundColor: bg, color: text }}>
      {nombreTipo(tipo)}
    </span>
  )
}

type MovimientoKardex = {
  id?: Id
  tipo?: string
  tipoMovimiento?: string
  stockActualAntes?: number
  stockActualDespues?: number
  referencia?: string
  operadorCorreo?: string
  fechaMovimiento?: string
}

export default function KardexDrawer({ producto, onClose }: {
  producto: Producto | null | undefined
  onClose: () => void
}) {
  const [movimientos, setMovimientos] = useState<MovimientoKardex[]>([])
  const [loading, setLoading]         = useState(true)
  const [error, setError]             = useState(false)
  const [intento, setIntento]         = useState(0)
  const [hayMas, setHayMas]           = useState(false)
  const [cargandoMas, setCargandoMas] = useState(false)
  const [errorMas, setErrorMas]       = useState(false)
  const paginaRef = useRef(0)
  // Cambia con cada carga inicial: descarta respuestas de «Ver más» de otro producto.
  const cargaRef  = useRef(0)
  const { t } = useTranslation()
  const tituloId = useId()
  const panelRef = useRef<HTMLDialogElement>(null)

  useEffect(() => {
    if (!producto?.id) return undefined
    let activo = true
    setLoading(true)
    setError(false)
    setMovimientos([])
    setHayMas(false)
    setCargandoMas(false)
    setErrorMas(false)
    paginaRef.current = 0
    cargaRef.current += 1
    productService.kardex(producto.id)
      .then((lista) => {
        if (!activo) return
        setMovimientos(lista as MovimientoKardex[])
        setHayMas(lista.length >= KARDEX_POR_PAGINA)
      })
      .catch(() => { if (activo) setError(true) })
      .finally(() => { if (activo) setLoading(false) })
    return () => { activo = false }
  }, [producto?.id, intento])

  const verMas = () => {
    if (!producto?.id || cargandoMas) return
    const carga = cargaRef.current
    const pagina = paginaRef.current + 1
    setCargandoMas(true)
    setErrorMas(false)
    productService.kardex(producto.id, pagina)
      .then((lista) => {
        if (carga !== cargaRef.current) return
        paginaRef.current = pagina
        setMovimientos((actuales) => sumarMovimientos(actuales, lista as MovimientoKardex[]))
        setHayMas(lista.length >= KARDEX_POR_PAGINA)
      })
      .catch(() => { if (carga === cargaRef.current) setErrorMas(true) })
      .finally(() => { if (carga === cargaRef.current) setCargandoMas(false) })
  }

  useFocusTrap(panelRef, !!producto)

  useEffect(() => {
    if (!producto) return undefined
    const onKey = (e: KeyboardEvent) => { if (e.key === 'Escape') onClose() }
    document.addEventListener('keydown', onKey)
    return () => document.removeEventListener('keydown', onKey)
  }, [producto, onClose])

  useEffect(() => {
    if (!producto) return undefined
    const previo = document.body.style.overflow
    document.body.style.overflow = 'hidden'
    return () => { document.body.style.overflow = previo }
  }, [producto])

  if (!producto) return null

  return (
    <div className="fixed inset-0 z-50 flex justify-end" style={{ backgroundColor: 'rgba(0,0,0,0.5)' }}
      role="presentation"
      onClick={e => { if (e.target === e.currentTarget) onClose() }}>
      <dialog ref={panelRef} tabIndex={-1} open
        className="static m-0 w-full max-w-2xl h-full max-h-none overflow-y-auto flex flex-col border-0 p-0"
        aria-modal="true" aria-labelledby={tituloId}
        style={{ backgroundColor: 'var(--hc-surface)', boxShadow: '-4px 0 32px rgba(0,0,0,0.4)' }}>

        {/* Header */}
        <div className="flex items-start justify-between p-5 border-b sticky top-0 z-10"
          style={{ borderColor: 'var(--hc-border)', backgroundColor: 'var(--hc-surface)' }}>
          <div>
            <h2 id={tituloId} className="font-bold text-base" style={{ color: 'var(--hc-text)' }}>
              Kardex — {producto.nombre ?? producto.nombreProducto}
            </h2>
            <div className="flex items-center gap-3 mt-1">
              {producto.sku && (
                <span className="text-xs" style={{ color: 'var(--hc-muted)' }}>SKU: {producto.sku}</span>
              )}
              {producto.barcode && (
                <span className="text-xs" style={{ color: 'var(--hc-muted)' }}>Barcode: {producto.barcode}</span>
              )}
              <span className="text-xs font-medium" style={{ color: 'var(--hc-accent)' }}>
                Stock actual: {producto.stockActual ?? producto.stock ?? '—'}
              </span>
            </div>
          </div>
          <button type="button" onClick={onClose} aria-label="Cerrar"
            className="w-11 h-11 flex items-center justify-center rounded-lg hover:opacity-70"
            style={{ backgroundColor: 'var(--hc-surface-2)', color: 'var(--hc-muted)' }}>
            <CloseIcon />
          </button>
        </div>

        {/* Contenido */}
        <div className="flex-1 p-4">
          {(() => {
            if (loading) {
              return (
                <output className="flex justify-center py-16">
                  <div className="w-8 h-8 border-2 rounded-full animate-spin"
                    style={{ borderColor: 'var(--hc-accent)', borderTopColor: 'transparent' }}/>
                  <span className="sr-only">{t('pos.kardex.cargando')}</span>
                </output>
              )
            }
            if (error) {
              return (
                <div className="text-center py-16" role="alert">
                  <p className="text-sm" style={{ color: 'var(--hc-text)' }}>{t('pos.kardex.errorCargar')}</p>
                  <button type="button" onClick={() => setIntento(n => n + 1)}
                    className="mt-4 min-h-[44px] px-5 rounded-lg text-sm font-semibold hover:opacity-80"
                    style={{ backgroundColor: 'var(--hc-surface-2)', color: 'var(--hc-text)', border: '1px solid var(--hc-border)' }}>
                    {t('pos.kardex.reintentar')}
                  </button>
                </div>
              )
            }
            if (movimientos.length === 0) {
              return (
                <div className="text-center py-16" style={{ color: 'var(--hc-muted)' }}>
                  <p className="text-sm">Sin movimientos de stock registrados</p>
                </div>
              )
            }
            return (
            <div className="space-y-2">
              {movimientos.map((m, i) => {
                const dif = diferenciaUnidades(m.stockActualAntes, m.stockActualDespues)
                let colorDif = '#f87171'
                if (dif === '—') colorDif = 'var(--hc-muted)'
                else if (dif.startsWith('+')) colorDif = '#34d399'
                return (
                <div key={m.id ?? i} className="rounded-xl p-3 flex items-center gap-3"
                  style={{ backgroundColor: 'var(--hc-bg)', border: '1px solid var(--hc-border)' }}>
                  {/* Tipo */}
                  <div className="shrink-0">
                    <TipoBadge tipo={m.tipo ?? m.tipoMovimiento} />
                  </div>

                  {/* Stock antes → después */}
                  <div className="flex items-center gap-1.5 shrink-0">
                    <span className="text-xs font-mono" style={{ color: 'var(--hc-muted)' }}>
                      {m.stockActualAntes}
                    </span>
                    <svg width="12" height="12" fill="none" stroke="currentColor" strokeWidth={2}
                      viewBox="0 0 24 24" style={{ color: 'var(--hc-muted)' }}>
                      <path d="M5 12h14M12 5l7 7-7 7"/>
                    </svg>
                    <span className="text-xs font-mono font-semibold" style={{ color: 'var(--hc-text)' }}>
                      {m.stockActualDespues}
                    </span>
                    <span className="text-xs ml-1" style={{ color: colorDif }}>
                      ({dif})
                    </span>
                  </div>

                  {/* Referencia y operador */}
                  <div className="flex-1 min-w-0">
                    {m.referencia && (
                      <p className="text-xs truncate" style={{ color: 'var(--hc-muted)' }}>{m.referencia}</p>
                    )}
                    {m.operadorCorreo && (
                      <p className="text-[10px] truncate" style={{ color: 'var(--hc-muted)' }}>
                        {m.operadorCorreo}
                      </p>
                    )}
                  </div>

                  {/* Fecha */}
                  <span className="text-[10px] shrink-0" style={{ color: 'var(--hc-muted)' }}>
                    {fmtDate(m.fechaMovimiento)}
                  </span>
                </div>
                )
              })}
              {hayMas && (
                <div className="text-center pt-2">
                  {errorMas && (
                    <p className="text-sm mb-2" role="alert" style={{ color: 'var(--hc-text)' }}>{t('pos.kardex.errorCargar')}</p>
                  )}
                  <button type="button" onClick={verMas} disabled={cargandoMas}
                    className="min-h-[44px] px-5 rounded-lg text-sm font-semibold hover:opacity-80 disabled:opacity-50"
                    style={{ backgroundColor: 'var(--hc-surface-2)', color: 'var(--hc-text)', border: '1px solid var(--hc-border)' }}>
                    {t(cargandoMas ? 'pos.kardex.cargando' : 'pos.kardex.verMas')}
                  </button>
                </div>
              )}
            </div>
            )
          })()}
        </div>
      </dialog>
    </div>
  )
}

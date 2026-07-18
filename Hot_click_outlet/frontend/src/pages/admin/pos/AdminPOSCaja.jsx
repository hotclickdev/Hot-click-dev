import { useState, useEffect } from 'react'
import { Link } from 'react-router-dom'
import { posService } from '@/services/posService'
import { useToast } from '@/components/ui/Toast'
import ConteoEfectivo from '@/components/pos/ConteoEfectivo'

import { formatNumber as fmt } from '@/utils/format'

function StatBox({ label, value, color }) {
  return (
    <div className="rounded-xl p-4" style={{ backgroundColor: 'var(--hc-surface)', border: '1px solid var(--hc-border)' }}>
      <p className="text-xs" style={{ color: 'var(--hc-text-secondary)' }}>{label}</p>
      <p className="text-xl font-bold mt-1" style={{ color: color ?? 'var(--hc-text)' }}>₡{fmt(value)}</p>
    </div>
  )
}

export default function AdminPOSCaja() {
  const { showToast } = useToast()
  const [turno, setTurno]     = useState(null)
  const [loading, setLoading] = useState(true)
  const [saving, setSaving]   = useState(false)
  const [montoDeclarado, setMontoDeclarado] = useState(0)
  const [notas, setNotas]     = useState('')
  const [cerrado, setCerrado] = useState(null)

  useEffect(() => {
    posService.getCajaActiva()
      .then(res => setTurno(res?.data ?? null))
      .catch(() => setTurno(null))
      .finally(() => setLoading(false))
  }, [])

  const handleCerrar = async () => {
    if (!turno) { showToast('No hay turno activo', 'error'); return }
    setSaving(true)
    try {
      const res = await posService.cerrarCaja(turno.id, { montoDeclarado, notas })
      setCerrado(res.data ?? res)
      setTurno(null)
      showToast('Turno cerrado correctamente', 'success')
    } catch (err) {
      showToast(err?.response?.data?.message ?? 'Error al cerrar turno', 'error')
    } finally { setSaving(false) }
  }

  if (loading) {
    return (
      <div className="flex items-center justify-center h-64">
        <div className="w-8 h-8 border-2 rounded-full animate-spin"
          style={{ borderColor: 'var(--hc-link)', borderTopColor: 'transparent' }}/>
      </div>
    )
  }

  /* ── Sin turno activo y ya cerrado ── */
  if (!turno && cerrado) {
    const diff = cerrado.diferencia ?? 0
    return (
      <div className="max-w-lg mx-auto px-4 py-8 space-y-6">
        <div className="rounded-3xl p-6 text-center space-y-4"
          style={{ backgroundColor: 'var(--hc-surface)', border: '1px solid var(--hc-border)' }}>
          <div className="w-16 h-16 rounded-2xl mx-auto flex items-center justify-center"
            style={{ backgroundColor: 'var(--hc-success-bg)', border: '1px solid rgba(23,138,80,0.3)' }}>
            <span aria-hidden="true" style={{
              width: 20, height: 10, borderLeft: '3px solid var(--hc-success)', borderBottom: '3px solid var(--hc-success)',
              transform: 'rotate(-45deg) translate(1px,-2px)',
            }} />
          </div>
          <div>
            <p className="text-xs font-bold uppercase tracking-widest" style={{ color: 'var(--hc-success)' }}>Turno cerrado</p>
            <p className="text-3xl font-black mt-1 tabular-nums" style={{ color: 'var(--hc-text)', fontFamily: 'var(--hc-font-display)' }}>
              ₡{fmt(cerrado.montoDeclarado ?? 0)}
            </p>
            <p className="text-sm mt-1" style={{ color: 'var(--hc-text-secondary)' }}>efectivo contado</p>
          </div>
          <div className="rounded-xl p-3 inline-block"
            style={{
              backgroundColor: diff === 0 ? 'var(--hc-success-bg)' : diff > 0 ? 'var(--hc-warning-bg)' : 'var(--hc-danger-bg)',
              border: `1px solid ${diff === 0 ? 'rgba(23,138,80,0.25)' : diff > 0 ? 'rgba(154,103,0,0.25)' : 'rgba(208,42,35,0.25)'}`,
            }}>
            <p className="text-xs" style={{ color: 'var(--hc-text-secondary)' }}>Diferencia</p>
            <p className="text-lg font-black tabular-nums"
              style={{ color: diff === 0 ? 'var(--hc-success)' : diff > 0 ? 'var(--hc-warning)' : 'var(--hc-danger)' }}>
              {diff >= 0 ? '+' : ''}₡{fmt(diff)}
              <span className="text-xs font-medium ml-1">
                {diff > 0 ? '(sobrante)' : diff < 0 ? '(faltante)' : '(exacto)'}
              </span>
            </p>
          </div>
        </div>
        <Link to="/admin/pos"
          className="block w-full py-4 rounded-2xl font-black text-center text-base"
          style={{ background: 'var(--hc-primary)', color: '#fff' }}>
          ← Volver al POS
        </Link>
      </div>
    )
  }

  /* ── Sin turno activo (nunca abrió) ── */
  if (!turno) {
    return (
      <div className="max-w-lg mx-auto px-4 py-8 space-y-6 text-center">
        <div className="rounded-2xl p-8"
          style={{ backgroundColor: 'var(--hc-surface)', border: '1px solid var(--hc-border)' }}>
          <p className="font-bold" style={{ color: 'var(--hc-text)' }}>No hay turno activo</p>
          <p className="text-sm mt-2" style={{ color: 'var(--hc-text-secondary)' }}>
            Abrí el turno desde el POS antes de hacer el cuadre
          </p>
        </div>
        <Link to="/admin/pos"
          className="block w-full py-4 rounded-2xl font-black text-center text-base"
          style={{ background: 'var(--hc-primary)', color: '#fff' }}>
          Ir al POS → abrir turno
        </Link>
      </div>
    )
  }

  /* ── Turno activo — cuadre de cierre ── */
  const esperado = (turno.montoInicial ?? 0) + (turno.totalEfectivo ?? 0)
  const diff = montoDeclarado > 0 ? montoDeclarado - esperado : null

  return (
    <div className="max-w-xl mx-auto px-3 sm:px-6 py-5 space-y-5">
      {/* Header */}
      <div className="flex items-center justify-between gap-3 flex-wrap">
        <div>
          <Link to="/admin/pos" className="text-xs font-semibold" style={{ color: 'var(--hc-text-secondary)' }}>← Volver al POS</Link>
          <h1 className="text-xl font-bold mt-1" style={{ color: 'var(--hc-text)', fontFamily: 'var(--hc-font-display)' }}>Cuadre de caja</h1>
          <p className="text-xs mt-0.5" style={{ color: 'var(--hc-text-secondary)' }}>
            Paso 3 de 3 — Cerrá el turno y contá el efectivo final
          </p>
        </div>
        <span className="px-2.5 py-1 rounded-full text-xs font-medium"
          style={{ backgroundColor: 'var(--hc-success-bg)', color: 'var(--hc-success)' }}>
          Turno activo
        </span>
      </div>

      {/* KPIs del turno */}
      <div className="grid grid-cols-2 gap-3">
        <StatBox label="Efectivo cobrado"  value={turno.totalEfectivo}      color="#178A50"/>
        <StatBox label="SINPE"             value={turno.totalSinpe}          color="#1747A8"/>
        <StatBox label="Tarjeta"           value={turno.totalTarjeta}        color="#1747A8"/>
        <StatBox label="Transferencia"     value={turno.totalTransferencia}  color="#9A6700"/>
      </div>

      <div className="rounded-xl px-4 py-3 flex justify-between items-center"
        style={{ backgroundColor: 'rgba(23,71,168,0.08)', border: '1px solid rgba(23,71,168,0.2)' }}>
        <div>
          <p className="text-xs" style={{ color: 'var(--hc-text-secondary)' }}>Ventas del turno</p>
          <p className="text-2xl font-black" style={{ color: 'var(--hc-link)' }}>{turno.numTransacciones ?? 0}</p>
        </div>
        <div className="text-right">
          <p className="text-xs" style={{ color: 'var(--hc-text-secondary)' }}>Efectivo inicial</p>
          <p className="text-lg font-bold" style={{ color: 'var(--hc-text)' }}>₡{fmt(turno.montoInicial)}</p>
        </div>
      </div>

      {/* Conteo final */}
      <div className="rounded-2xl p-5 space-y-5"
        style={{ backgroundColor: 'var(--hc-surface)', border: '1px solid var(--hc-border)' }}>
        <div>
          <p className="font-semibold mb-1" style={{ color: 'var(--hc-text)' }}>Contá el efectivo físico actual</p>
          <p className="text-xs" style={{ color: 'var(--hc-text-secondary)' }}>
            Incluye el inicial + lo cobrado en efectivo durante el turno
          </p>
        </div>

        <ConteoEfectivo label="Total contado en caja" onTotal={setMontoDeclarado} />

        {/* Diferencia */}
        {diff !== null && (
          <div className="rounded-xl p-3"
            style={{
              backgroundColor: diff === 0 ? 'var(--hc-success-bg)' : diff > 0 ? 'var(--hc-warning-bg)' : 'var(--hc-danger-bg)',
              border: `1px solid ${diff === 0 ? 'rgba(23,138,80,0.25)' : diff > 0 ? 'rgba(154,103,0,0.25)' : 'rgba(208,42,35,0.25)'}`,
            }}>
            <p className="text-xs" style={{ color: 'var(--hc-text-secondary)' }}>Diferencia (contado − esperado)</p>
            <p className="font-black text-lg tabular-nums mt-0.5"
              style={{ color: diff === 0 ? 'var(--hc-success)' : diff > 0 ? 'var(--hc-warning)' : 'var(--hc-danger)' }}>
              {diff >= 0 ? '+' : ''}₡{fmt(diff)}
              <span className="text-xs font-medium ml-1.5">
                {diff > 0 ? 'sobrante' : diff < 0 ? 'faltante' : 'cuadre exacto'}
              </span>
            </p>
          </div>
        )}

        {/* Notas */}
        <div>
          <label className="text-xs font-medium" style={{ color: 'var(--hc-text-secondary)' }}>Notas del turno (opcional)</label>
          <textarea value={notas} onChange={e => setNotas(e.target.value)} rows={2}
            placeholder="Observaciones…"
            className="w-full mt-1.5 px-4 py-2.5 rounded-xl text-sm outline-none resize-none"
            style={{ backgroundColor: 'var(--hc-bg)', border: '1px solid var(--hc-border)', color: 'var(--hc-text)' }}/>
        </div>

        <button onClick={handleCerrar} disabled={saving || montoDeclarado === 0}
          className="w-full py-3.5 rounded-xl font-bold text-sm transition-opacity hover:brightness-110 disabled:opacity-40"
          style={{ backgroundColor: 'var(--hc-primary)', color: '#fff' }}>
          {saving ? 'Cerrando…' : montoDeclarado === 0 ? 'Contá el efectivo primero' : 'Cerrar turno'}
        </button>
      </div>
    </div>
  )
}

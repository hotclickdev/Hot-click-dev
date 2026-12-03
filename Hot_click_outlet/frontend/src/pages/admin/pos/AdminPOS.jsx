import { useState, useEffect, useCallback, useRef } from 'react'
import { Link } from 'react-router-dom'
import QRCode from 'react-qr-code'
import POSProductSearch from '@/components/pos/POSProductSearch'
import ConteoEfectivo, { descomponer } from '@/components/pos/ConteoEfectivo'
import { posService } from '@/services/posService'
import { crmService } from '@/services/crmService'
import { useToast } from '@/components/ui/Toast'
import useAuthStore from '@/store/authStore'
import usePosStore from '@/store/posStore'

import { formatNumber } from '@/utils/format'
const fmt = n => formatNumber(Math.round(n ?? 0))

/* ── Métodos de pago ───────────────────────────────── */
const METODOS = [
  { id: 'EFECTIVO',      label: 'Efectivo',      color: '#178A50', desc: 'Pago en mano' },
  { id: 'SINPE',         label: 'SINPE Móvil',   color: '#1747A8', desc: 'SINPE Móvil' },
  { id: 'TARJETA',       label: 'Tarjeta',       color: '#1747A8', desc: 'Crédito / Débito' },
  { id: 'TRANSFERENCIA', label: 'Transferencia', color: '#9A6700', desc: 'Bancaria' },
]

function sugerirMontos(total) {
  const bases = [1000, 2000, 5000, 10000, 20000, 50000]
  const out = []
  for (const b of bases) {
    const s = Math.ceil(total / b) * b
    if (s >= total && !out.includes(s) && out.length < 4) out.push(s)
  }
  return out
}

/* ── Header ────────────────────────────────────────── */
function POSHeader({ userName, turno, step, onCerrarTurno, mostrarVolverSistema }) {
  const labels = { apertura: 'Paso 1 — Abrir turno', venta: 'Paso 2 — Pedido', cobro: 'Paso 3 — Cobrar', qr: 'Esperando pago', recibo: 'Venta lista' }
  return (
    <div className="flex items-center gap-2 sm:gap-3 px-3 sm:px-4 py-2.5 shrink-0"
      style={{ backgroundColor: '#1a1a1a' }}>
      <div className="flex items-center gap-2 mr-1">
        <div className="w-7 h-7 rounded-lg flex items-center justify-center text-xs font-black shrink-0"
          style={{ background: 'var(--hc-primary)', color: '#fff' }}>HC</div>
        <span className="text-sm font-bold tracking-wider hidden sm:block" style={{ color: '#fff' }}>POS</span>
      </div>

      {mostrarVolverSistema && (
        <Link to="/admin"
          className="px-2.5 py-1.5 rounded-lg text-xs font-semibold transition-all hover:brightness-125"
          style={{ backgroundColor: 'rgba(255,255,255,0.08)', color: 'rgba(255,255,255,0.6)', border: '1px solid rgba(255,255,255,0.12)' }}>
          ← Sistema
        </Link>
      )}

      {labels[step] && (
        <span className="text-xs px-2.5 py-1 rounded-full font-medium"
          style={{ backgroundColor: 'rgba(122,163,255,0.16)', color: '#7aa3ff', border: '1px solid rgba(122,163,255,0.28)' }}>
          {labels[step]}
        </span>
      )}

      {turno && (
        <div className="hidden sm:flex items-center gap-1.5 px-2.5 py-1 rounded-lg"
          style={{ backgroundColor: 'rgba(52,211,153,0.12)', border: '1px solid rgba(52,211,153,0.22)' }}>
          <span className="w-1.5 h-1.5 rounded-full bg-green-400 animate-pulse" />
          <span className="text-xs font-bold" style={{ color: '#34d399' }}>TURNO ACTIVO</span>
        </div>
      )}

      <div className="flex-1" />

      {turno && (
        <button onClick={onCerrarTurno}
          className="px-2.5 py-1.5 rounded-lg text-xs font-semibold transition-all hover:brightness-125"
          style={{ backgroundColor: 'rgba(239,68,68,0.16)', color: '#f87171', border: '1px solid rgba(239,68,68,0.28)' }}>
          Cerrar turno
        </button>
      )}

      <Link to="/admin/pos/caja"
        className="px-2.5 py-1.5 rounded-lg text-xs font-semibold transition-all hover:brightness-125"
        style={{ backgroundColor: 'rgba(255,255,255,0.08)', color: 'rgba(255,255,255,0.6)', border: '1px solid rgba(255,255,255,0.12)' }}>
        Cuadre
      </Link>
      <Link to="/admin/pos/historial"
        className="hidden sm:block px-2.5 py-1.5 rounded-lg text-xs font-semibold transition-all hover:brightness-125"
        style={{ backgroundColor: 'rgba(255,255,255,0.08)', color: 'rgba(255,255,255,0.6)', border: '1px solid rgba(255,255,255,0.12)' }}>
        Historial
      </Link>

      <div className="flex items-center gap-2 pl-2 border-l" style={{ borderColor: 'rgba(255,255,255,0.12)' }}>
        <div className="w-7 h-7 rounded-full flex items-center justify-center text-xs font-bold shrink-0"
          style={{ background: 'linear-gradient(135deg,#667eea,#764ba2)', color: '#fff' }}>
          {userName?.[0]?.toUpperCase() ?? 'C'}
        </div>
        <span className="text-xs hidden lg:block" style={{ color: 'rgba(255,255,255,0.6)' }}>{userName}</span>
      </div>
    </div>
  )
}

/* ── PASO 1: Apertura ──────────────────────────────── */
function StepApertura({ onAbrir, loading }) {
  const [monto, setMonto] = useState(0)

  return (
    <div className="flex-1 overflow-y-auto flex items-start justify-center p-4 sm:p-8">
      <div className="w-full max-w-lg space-y-6 pt-2">
        <div className="text-center space-y-2">
          <div className="inline-flex items-center gap-2 px-4 py-2 rounded-full text-xs font-bold"
            style={{ backgroundColor: 'var(--hc-success-bg)', border: '1px solid rgba(23,138,80,0.25)', color: 'var(--hc-success)' }}>
            <span className="w-5 h-5 rounded-full flex items-center justify-center text-xs font-black"
              style={{ backgroundColor: 'rgba(23,138,80,0.18)' }}>1</span>
            <span>Paso 1 de 3</span>
          </div>
          <h1 className="text-2xl sm:text-3xl font-black" style={{ color: 'var(--hc-text)', fontFamily: 'var(--hc-font-display)' }}>Abrí el turno</h1>
          <p className="text-sm" style={{ color: 'var(--hc-text-secondary)' }}>
            Contá el efectivo inicial de la caja antes de empezar a vender
          </p>
        </div>

        <div className="rounded-2xl p-5"
          style={{ backgroundColor: 'var(--hc-surface)', border: '1px solid var(--hc-border)' }}>
          <ConteoEfectivo label="Efectivo en caja al inicio" onTotal={setMonto} />
        </div>

        <button
          onClick={() => onAbrir(monto)}
          disabled={loading}
          className="w-full py-4 rounded-2xl font-black text-base transition-all hover:brightness-110 disabled:opacity-40"
          style={{ background: 'var(--hc-primary)', color: '#fff', boxShadow: '0 8px 24px rgba(231,59,51,0.35)' }}>
          {loading ? 'Abriendo turno…' : `Abrir turno${monto > 0 ? ` — ₡${fmt(monto)}` : ''}`}
        </button>

        <p className="text-center text-xs" style={{ color: 'var(--hc-text-disabled)' }}>
          El monto inicial queda registrado en el cuadre de caja
        </p>
      </div>
    </div>
  )
}

/* ── Item del carrito ──────────────────────────────── */
function CartItem({ item, onSetCantidad, onSetPrecio, onRemove }) {
  return (
    <div className="rounded-xl p-3 flex gap-3 group"
      style={{ backgroundColor: 'var(--hc-surface)', border: '1px solid var(--hc-border)' }}>
      <div className="w-11 h-11 rounded-xl overflow-hidden shrink-0 flex items-center justify-center"
        style={{ background: 'repeating-linear-gradient(45deg,#f3ede4,#f3ede4 6px,#e9e1d4 6px,#e9e1d4 12px)' }}>
        {item.imagen && <img src={item.imagen} alt="" className="w-full h-full object-cover" />}
      </div>

      <div className="flex-1 min-w-0 space-y-1.5">
        <div className="flex items-start justify-between gap-1">
          <p className="text-xs font-semibold line-clamp-2 leading-tight" style={{ color: 'var(--hc-text)' }}>
            {item.nombre}
          </p>
          <button onClick={() => onRemove(item.id)}
            className="w-5 h-5 rounded-lg flex items-center justify-center text-xs shrink-0 opacity-0 group-hover:opacity-100 transition-opacity"
            style={{ backgroundColor: 'var(--hc-danger-bg)', color: 'var(--hc-danger)' }}>✕</button>
        </div>

        <div className="flex items-center gap-2">
          <div className="flex items-center gap-1">
            <button onClick={() => onSetCantidad(item.id, item.cantidad - 1)} disabled={item.cantidad <= 1}
              className="w-6 h-6 rounded-md font-bold text-sm flex items-center justify-center disabled:opacity-30"
              style={{ backgroundColor: 'var(--hc-bg)', color: 'var(--hc-text)' }}>−</button>
            <input type="number" min={1} value={item.cantidad}
              onChange={e => onSetCantidad(item.id, e.target.value)}
              className="w-10 text-center text-xs font-bold rounded-md outline-none"
              style={{ backgroundColor: 'var(--hc-bg)', border: '1px solid var(--hc-border)', color: 'var(--hc-text)', padding: '3px 0' }}/>
            <button onClick={() => onSetCantidad(item.id, item.cantidad + 1)} disabled={item.cantidad >= item.stockActual}
              className="w-6 h-6 rounded-md font-bold text-sm flex items-center justify-center disabled:opacity-30"
              style={{ backgroundColor: 'var(--hc-bg)', color: 'var(--hc-text)' }}>+</button>
          </div>

          <div className="flex-1 relative">
            <span className="absolute left-2 top-1/2 -translate-y-1/2 text-[10px]" style={{ color: 'var(--hc-link)' }}>₡</span>
            <input type="text" value={fmt(item.precio)}
              onChange={e => onSetPrecio(item.id, e.target.value)}
              className="w-full pl-5 pr-2 text-xs font-bold text-right rounded-md outline-none"
              style={{
                backgroundColor: item.precio !== item.precioOriginal ? 'var(--hc-warning-bg)' : 'rgba(23,71,168,0.06)',
                border: `1px solid ${item.precio !== item.precioOriginal ? 'rgba(154,103,0,0.3)' : 'rgba(23,71,168,0.2)'}`,
                color: item.precio !== item.precioOriginal ? 'var(--hc-warning)' : 'var(--hc-link)',
                padding: '4px 8px 4px 18px',
              }}/>
          </div>
        </div>

        <div className="text-right">
          <span className="text-xs font-bold tabular-nums" style={{ color: 'var(--hc-text-secondary)' }}>
            = ₡{fmt(item.precio * item.cantidad)}
          </span>
        </div>
      </div>
    </div>
  )
}

/* ── Selector / alta rápida de cliente ─────────────── */
function ClienteSelector({ cliente, onChange }) {
  const { showToast } = useToast()
  const [open, setOpen]     = useState(false)
  const [tab, setTab]       = useState('buscar') // 'buscar' | 'nuevo'
  const [query, setQuery]   = useState('')
  const [results, setResults] = useState([])
  const [loading, setLoading] = useState(false)
  const [nombre, setNombre]   = useState('')
  const [telefono, setTelefono] = useState('')
  const [creando, setCreando] = useState(false)
  const ref = useRef(null)

  useEffect(() => {
    if (!open) return
    const handler = (e) => { if (ref.current && !ref.current.contains(e.target)) setOpen(false) }
    document.addEventListener('mousedown', handler)
    return () => document.removeEventListener('mousedown', handler)
  }, [open])

  useEffect(() => {
    if (!query || query.trim().length < 2) { setResults([]); return }
    setLoading(true)
    const t = setTimeout(() => {
      crmService.buscarClientes(query.trim())
        .then(setResults)
        .catch(() => setResults([]))
        .finally(() => setLoading(false))
    }, 250)
    return () => clearTimeout(t)
  }, [query])

  const seleccionar = (c) => {
    onChange({ id: c.id, nombre: c.nombre || c.correo || 'Cliente' })
    setOpen(false); setQuery(''); setResults([])
  }

  const crear = async () => {
    if (!nombre.trim()) return
    setCreando(true)
    try {
      const nuevo = await crmService.crearCliente({ nombre: nombre.trim(), telefono: telefono.trim() })
      seleccionar(nuevo)
      setNombre(''); setTelefono('')
      showToast('Cliente registrado', 'success')
    } catch (err) {
      showToast(err?.response?.data?.message ?? 'Error al registrar cliente', 'error')
    } finally {
      setCreando(false)
    }
  }

  return (
    <div className="relative" ref={ref}>
      <button onClick={() => setOpen(o => !o)}
        className="w-full flex items-center justify-between gap-2 px-3 py-2 rounded-xl text-sm transition-colors"
        style={{
          backgroundColor: cliente ? 'rgba(23,71,168,0.08)' : 'var(--hc-bg)',
          border: `1px solid ${cliente ? 'rgba(23,71,168,0.3)' : 'var(--hc-border)'}`,
          color: cliente ? 'var(--hc-link)' : 'var(--hc-text-secondary)',
        }}>
        <span className="flex items-center gap-1.5 truncate">
          <svg className="w-3.5 h-3.5 shrink-0" fill="none" stroke="currentColor" viewBox="0 0 24 24" strokeWidth={2}>
            <path strokeLinecap="round" strokeLinejoin="round" d="M16 7a4 4 0 11-8 0 4 4 0 018 0zM12 14a7 7 0 00-7 7h14a7 7 0 00-7-7z"/>
          </svg>
          <span className="truncate font-medium">{cliente ? cliente.nombre : 'Cliente: Mostrador'}</span>
        </span>
        {cliente && (
          <span onClick={(e) => { e.stopPropagation(); onChange(null) }}
            className="text-xs shrink-0 opacity-60 hover:opacity-100">✕</span>
        )}
      </button>

      {open && (
        <div className="absolute z-20 left-0 right-0 mt-1.5 rounded-xl overflow-hidden shadow-xl"
          style={{ backgroundColor: 'var(--hc-surface)', border: '1px solid var(--hc-border)' }}>
          <div className="flex border-b" style={{ borderColor: 'var(--hc-border)' }}>
            {[{ id: 'buscar', label: 'Buscar' }, { id: 'nuevo', label: '+ Nuevo' }].map(t => (
              <button key={t.id} onClick={() => setTab(t.id)}
                className="flex-1 py-2 text-xs font-semibold transition-colors"
                style={{ color: tab === t.id ? 'var(--hc-link)' : 'var(--hc-text-secondary)' }}>
                {t.label}
              </button>
            ))}
          </div>

          {tab === 'buscar' ? (
            <div className="p-2">
              <input autoFocus value={query} onChange={e => setQuery(e.target.value)}
                placeholder="Nombre, correo o teléfono…"
                className="w-full px-3 py-2 rounded-lg text-sm outline-none"
                style={{ backgroundColor: 'var(--hc-bg)', border: '1px solid var(--hc-border)', color: 'var(--hc-text)' }} />
              <div className="max-h-40 overflow-y-auto mt-1.5">
                {loading && <p className="text-xs text-center py-2" style={{ color: 'var(--hc-text-secondary)' }}>Buscando…</p>}
                {!loading && query.trim().length >= 2 && results.length === 0 && (
                  <p className="text-xs text-center py-2" style={{ color: 'var(--hc-text-secondary)' }}>Sin resultados</p>
                )}
                {results.map(c => (
                  <button key={c.id} onClick={() => seleccionar(c)}
                    className="w-full text-left px-2 py-1.5 rounded-lg text-xs hover:bg-black/5 transition-colors">
                    <span className="font-medium" style={{ color: 'var(--hc-text)' }}>{c.nombre} {c.apellidoPaterno}</span>
                    <span className="ml-1.5" style={{ color: 'var(--hc-text-secondary)' }}>{c.telefono}</span>
                  </button>
                ))}
              </div>
            </div>
          ) : (
            <div className="p-2 space-y-1.5">
              <input value={nombre} onChange={e => setNombre(e.target.value)} placeholder="Nombre del cliente"
                className="w-full px-3 py-2 rounded-lg text-sm outline-none"
                style={{ backgroundColor: 'var(--hc-bg)', border: '1px solid var(--hc-border)', color: 'var(--hc-text)' }} />
              <input value={telefono} onChange={e => setTelefono(e.target.value)} placeholder="Teléfono (opcional)"
                className="w-full px-3 py-2 rounded-lg text-sm outline-none"
                style={{ backgroundColor: 'var(--hc-bg)', border: '1px solid var(--hc-border)', color: 'var(--hc-text)' }} />
              <button onClick={crear} disabled={!nombre.trim() || creando}
                className="w-full py-2 rounded-lg text-xs font-semibold disabled:opacity-40 transition-opacity"
                style={{ backgroundColor: 'var(--hc-link)', color: '#fff' }}>
                {creando ? 'Guardando…' : 'Registrar y usar'}
              </button>
            </div>
          )}
        </div>
      )}
    </div>
  )
}

/* ── PASO 2: Venta ─────────────────────────────────── */
function StepVenta({ cartItems, onAdd, onSetCantidad, onSetPrecio, onRemove, descuento, onSetDescuento, subtotal, total, onNueva, onCobrar, cliente, onSetCliente }) {
  const numItems = cartItems.reduce((s, i) => s + i.cantidad, 0)

  return (
    <div className="flex-1 flex flex-col overflow-y-auto">
      {/* Venta actual */}
      <aside className="w-full shrink-0" style={{ backgroundColor: 'var(--hc-surface)', borderBottom: '1px solid var(--hc-border)' }}>
        <div className="px-4 sm:px-6 py-4 space-y-3.5">
          <div className="flex items-center justify-between">
            <div className="flex items-center gap-2">
              <span className="text-sm font-bold" style={{ color: 'var(--hc-text)' }}>Venta actual</span>
              {numItems > 0 && (
                <span className="text-xs px-2 py-0.5 rounded-full font-bold"
                  style={{ backgroundColor: 'rgba(23,71,168,0.12)', color: 'var(--hc-link)' }}>{numItems}</span>
              )}
            </div>
            {cartItems.length > 0 && (
              <button onClick={onNueva}
                className="text-xs px-2.5 py-1 rounded-lg"
                style={{ backgroundColor: 'var(--hc-danger-bg)', color: 'var(--hc-danger)', border: '1px solid rgba(208,42,35,0.2)' }}>
                Vaciar
              </button>
            )}
          </div>

          {cartItems.length === 0 ? (
            <p className="text-xs font-semibold text-center py-4" style={{ color: 'var(--hc-text-secondary)' }}>
              Buscá un producto abajo y tocalo para agregarlo
            </p>
          ) : (
            <div className="space-y-2 max-h-64 overflow-y-auto">
              {cartItems.map(item => (
                <CartItem key={item.id} item={item}
                  onSetCantidad={onSetCantidad} onSetPrecio={onSetPrecio} onRemove={onRemove} />
              ))}
            </div>
          )}

          <ClienteSelector cliente={cliente} onChange={onSetCliente} />

          <div className="flex items-center gap-3">
            <span className="text-xs shrink-0" style={{ color: 'var(--hc-text-secondary)' }}>Descuento ₡</span>
            <input type="number" min={0} value={descuento || ''} placeholder="0"
              onChange={e => onSetDescuento(Math.max(0, Number.parseInt(e.target.value || '0')))}
              className="flex-1 text-right px-3 py-2 rounded-xl text-sm font-bold outline-none"
              style={{
                backgroundColor: descuento > 0 ? 'var(--hc-danger-bg)' : 'var(--hc-bg)',
                border: `1px solid ${descuento > 0 ? 'rgba(208,42,35,0.3)' : 'var(--hc-border)'}`,
                color: descuento > 0 ? 'var(--hc-danger)' : 'var(--hc-text-secondary)',
              }}/>
          </div>

          {descuento > 0 && (
            <div className="space-y-0.5">
              <div className="flex justify-between text-xs">
                <span style={{ color: 'var(--hc-text-secondary)' }}>Subtotal</span>
                <span style={{ color: 'var(--hc-text-secondary)' }}>₡{fmt(subtotal)}</span>
              </div>
              <div className="flex justify-between text-xs">
                <span style={{ color: 'var(--hc-danger)' }}>Descuento</span>
                <span style={{ color: 'var(--hc-danger)' }}>-₡{fmt(descuento)}</span>
              </div>
            </div>
          )}

          <div className="rounded-xl px-4 py-3 flex items-center justify-between"
            style={{
              background: cartItems.length > 0 ? 'rgba(23,71,168,0.08)' : 'var(--hc-bg)',
              border: `1px solid ${cartItems.length > 0 ? 'rgba(23,71,168,0.25)' : 'var(--hc-border)'}`,
            }}>
            <span className="text-xs font-bold tracking-widest" style={{ color: 'var(--hc-text-secondary)' }}>TOTAL</span>
            <span className="text-2xl font-black tabular-nums"
              style={{ color: cartItems.length > 0 ? 'var(--hc-text)' : 'var(--hc-text-disabled)', letterSpacing: '-0.5px', fontFamily: 'var(--hc-font-display)' }}>
              ₡{fmt(total)}
            </span>
          </div>

          <button onClick={onCobrar} disabled={cartItems.length === 0}
            className="w-full py-4 rounded-2xl font-black text-base transition-all disabled:opacity-30 disabled:cursor-not-allowed"
            style={{
              background: cartItems.length > 0 ? 'var(--hc-primary)' : 'var(--hc-bg)',
              color: '#fff',
              boxShadow: cartItems.length > 0 ? '0 6px 24px rgba(231,59,51,0.3)' : 'none',
              letterSpacing: '0.05em',
            }}>
            {cartItems.length === 0 ? 'Agregá productos primero' : `COBRAR  ·  ₡${fmt(total)}  →`}
          </button>
        </div>
      </aside>

      {/* Zona de productos */}
      <section className="flex-1 px-4 sm:px-6 py-4">
        <p className="text-xs mb-2" style={{ color: 'var(--hc-text-secondary)' }}>
          Buscá por nombre, SKU o escaneá el código de barras
        </p>
        <POSProductSearch onAdd={onAdd} />
      </section>
    </div>
  )
}

/* ── PASO 3: Cobro ─────────────────────────────────── */
function StepCobro({ total, cartItems, descuento, onBack, onConfirmar, loading }) {
  const [metodo, setMetodo] = useState('EFECTIVO')
  const [recibido, setRecibido] = useState('')
  const inputRef = useRef(null)

  useEffect(() => { setTimeout(() => inputRef.current?.focus(), 100) }, [metodo])

  const recibidoNum = Number.parseInt(String(recibido).replace(/\D/g, '') || '0')
  const vuelto = metodo === 'EFECTIVO' && recibidoNum > total ? recibidoNum - total : 0
  const faltante = metodo === 'EFECTIVO' && recibidoNum > 0 && recibidoNum < total
  const puedeConfirmar = metodo !== 'EFECTIVO' || (recibidoNum >= total && recibidoNum > 0)
  const montosSugeridos = sugerirMontos(total)
  const billetesSugeridos = descomponer(vuelto)

  return (
    <div className="flex-1 overflow-y-auto">
      <div className="max-w-lg mx-auto px-4 py-5 space-y-5">
        {/* Volver */}
        <div className="flex items-center gap-3">
          <button onClick={onBack}
            className="px-3 py-2 rounded-xl text-sm font-semibold transition-all hover:brightness-95"
            style={{ backgroundColor: 'var(--hc-bg)', color: 'var(--hc-text-secondary)', border: '1px solid var(--hc-border)' }}>
            ← Volver al pedido
          </button>
        </div>

        {/* Resumen del pedido */}
        <div className="rounded-2xl p-4 space-y-2"
          style={{ backgroundColor: 'var(--hc-surface)', border: '1px solid var(--hc-border)' }}>
          <p className="text-xs font-semibold uppercase tracking-wider mb-3" style={{ color: 'var(--hc-text-disabled)' }}>
            Resumen del pedido
          </p>
          {cartItems.map((item, i) => (
            <div key={i} className="flex justify-between text-sm">
              <span style={{ color: 'var(--hc-text-secondary)' }}>
                {item.nombre} <span style={{ color: 'var(--hc-text-disabled)' }}>×{item.cantidad}</span>
              </span>
              <span className="font-semibold tabular-nums" style={{ color: 'var(--hc-text)' }}>₡{fmt(item.precio * item.cantidad)}</span>
            </div>
          ))}
          {descuento > 0 && (
            <div className="flex justify-between text-sm border-t pt-2" style={{ borderColor: 'var(--hc-border)' }}>
              <span style={{ color: 'var(--hc-danger)' }}>Descuento</span>
              <span style={{ color: 'var(--hc-danger)' }}>-₡{fmt(descuento)}</span>
            </div>
          )}
          <div className="flex justify-between font-black text-lg border-t pt-2"
            style={{ borderColor: 'var(--hc-border-strong)' }}>
            <span style={{ color: 'var(--hc-text)' }}>Total a cobrar</span>
            <span style={{ color: 'var(--hc-link)', fontFamily: 'var(--hc-font-display)' }}>₡{fmt(total)}</span>
          </div>
        </div>

        {/* Método de pago */}
        <div className="space-y-3">
          <p className="text-sm font-semibold" style={{ color: 'var(--hc-text)' }}>¿Cómo paga el cliente?</p>
          <div className="grid grid-cols-2 gap-2">
            {METODOS.map(m => (
              <button key={m.id} onClick={() => setMetodo(m.id)}
                className="flex items-center gap-3 px-4 py-4 rounded-2xl text-left transition-all"
                style={{
                  backgroundColor: metodo === m.id ? `${m.color}18` : 'var(--hc-bg)',
                  border: `2px solid ${metodo === m.id ? m.color : 'var(--hc-border)'}`,
                  transform: metodo === m.id ? 'scale(1.02)' : 'scale(1)',
                }}>
                <div>
                  <p className="text-sm font-bold" style={{ color: metodo === m.id ? m.color : 'var(--hc-text)' }}>
                    {m.label}
                  </p>
                  <p className="text-[10px]" style={{ color: 'var(--hc-text-disabled)' }}>{m.desc}</p>
                </div>
              </button>
            ))}
          </div>
        </div>

        {/* Efectivo: calculadora de vuelto */}
        {metodo === 'EFECTIVO' && (
          <div className="rounded-2xl p-4 space-y-3"
            style={{ backgroundColor: 'var(--hc-surface)', border: '1px solid var(--hc-border)' }}>
            <p className="text-xs font-semibold" style={{ color: 'var(--hc-text-secondary)' }}>Monto recibido</p>

            <div className="flex flex-wrap gap-2">
              {montosSugeridos.map(m => (
                <button key={m} onClick={() => setRecibido(String(m))}
                  className="px-3 py-2 rounded-xl text-sm font-bold transition-all hover:scale-105"
                  style={{
                    backgroundColor: recibidoNum === m ? 'rgba(23,71,168,0.18)' : 'rgba(23,71,168,0.08)',
                    border: `1px solid ${recibidoNum === m ? 'var(--hc-link)' : 'rgba(23,71,168,0.2)'}`,
                    color: 'var(--hc-link)',
                  }}>
                  ₡{fmt(m)}
                </button>
              ))}
            </div>

            <div className="relative">
              <span className="absolute left-4 top-1/2 -translate-y-1/2 text-sm font-bold" style={{ color: 'var(--hc-text-disabled)' }}>₡</span>
              <input
                ref={inputRef}
                type="number" min={0} value={recibido} placeholder="0"
                onChange={e => setRecibido(e.target.value)}
                className="w-full pl-9 pr-4 py-4 rounded-xl text-2xl font-black outline-none tabular-nums"
                style={{
                  backgroundColor: 'var(--hc-bg)',
                  border: `2px solid ${puedeConfirmar && recibidoNum > 0 ? 'rgba(23,138,80,0.4)' : faltante ? 'rgba(208,42,35,0.4)' : 'var(--hc-border)'}`,
                  color: 'var(--hc-text)',
                }}/>
            </div>

            {recibidoNum > 0 && (
              <div className="rounded-xl p-3"
                style={{
                  backgroundColor: vuelto >= 0 && !faltante ? 'var(--hc-success-bg)' : 'var(--hc-danger-bg)',
                  border: `1px solid ${vuelto > 0 || (!faltante && recibidoNum === total) ? 'rgba(23,138,80,0.25)' : 'rgba(208,42,35,0.25)'}`,
                }}>
                <div className="flex items-center justify-between mb-2">
                  <span className="text-xs font-semibold uppercase" style={{ color: 'var(--hc-text-secondary)' }}>
                    {faltante ? 'Faltante' : 'Vuelto'}
                  </span>
                  <span className="text-2xl font-black tabular-nums"
                    style={{ color: faltante ? 'var(--hc-danger)' : 'var(--hc-success)' }}>
                    ₡{fmt(Math.abs(recibidoNum - total))}
                  </span>
                </div>
                {vuelto > 0 && billetesSugeridos.length > 0 && (
                  <div className="flex flex-wrap gap-1.5">
                    {billetesSugeridos.map((b, i) => (
                      <span key={i} className="px-2 py-1 rounded-lg text-xs font-bold"
                        style={{ backgroundColor: b.bg, color: b.color }}>
                        {b.q}× {b.label}
                      </span>
                    ))}
                  </div>
                )}
              </div>
            )}
          </div>
        )}

        {/* SINPE / Tarjeta */}
        {(metodo === 'SINPE' || metodo === 'TARJETA') && (
          <div className="rounded-2xl p-4 text-center space-y-1"
            style={{ backgroundColor: 'rgba(23,71,168,0.06)', border: '1px solid rgba(23,71,168,0.2)' }}>
            <p className="font-semibold text-sm" style={{ color: 'var(--hc-link)' }}>
              {metodo === 'SINPE' ? 'Se genera un QR de SINPE Móvil' : 'Se genera un QR para pago con tarjeta'}
            </p>
            <p className="text-xs" style={{ color: 'var(--hc-text-disabled)' }}>
              El cliente escanea el QR con su celular y paga en línea
            </p>
          </div>
        )}

        {metodo === 'TRANSFERENCIA' && (
          <div className="rounded-2xl p-4 text-center space-y-1"
            style={{ backgroundColor: 'var(--hc-warning-bg)', border: '1px solid rgba(154,103,0,0.25)' }}>
            <p className="font-semibold text-sm" style={{ color: 'var(--hc-warning)' }}>Revisá el comprobante antes de confirmar</p>
            <p className="text-xs" style={{ color: 'var(--hc-text-disabled)' }}>
              Verificá que la transferencia ya llegó a la cuenta
            </p>
          </div>
        )}

        {/* Confirmar */}
        <button
          onClick={() => onConfirmar({ metodoPago: metodo, montoRecibido: metodo === 'EFECTIVO' ? recibidoNum : null })}
          disabled={!puedeConfirmar || loading}
          className="w-full py-4 rounded-2xl font-black text-base transition-all disabled:opacity-30 disabled:cursor-not-allowed"
          style={{
            background: puedeConfirmar ? 'var(--hc-primary)' : 'var(--hc-bg)',
            color: '#fff',
            boxShadow: puedeConfirmar ? '0 8px 24px rgba(231,59,51,0.3)' : 'none',
          }}>
          {loading
            ? 'Procesando…'
            : (metodo === 'SINPE' || metodo === 'TARJETA')
              ? 'Generar QR de pago'
              : 'Confirmar cobro'}
        </button>
      </div>
    </div>
  )
}

/* ── QR ────────────────────────────────────────────── */
function StepQR({ qrData, onConfirmSinpe, onCancelar, loadingConfirm }) {
  const { token, metodoPago, total, sinpeNumero } = qrData
  const qrUrl = `${globalThis.location.origin}/pos/pago/${token}`
  const pollRef = useRef(null)
  const [paid, setPaid] = useState(false)

  useEffect(() => {
    if (metodoPago !== 'TARJETA') return
    pollRef.current = setInterval(async () => {
      try {
        const res = await posService.estadoQrSesion(token)
        if (res?.estado === 'PAGADO') { clearInterval(pollRef.current); setPaid(true) }
        else if (res?.estado === 'EXPIRADO' || res?.estado === 'CANCELADO') clearInterval(pollRef.current)
      } catch { /* transient poll failure — retries on next tick */ }
    }, 3000)
    return () => clearInterval(pollRef.current)
  }, [token, metodoPago])

  useEffect(() => { if (paid) onConfirmSinpe(null, true) }, [paid]) // eslint-disable-line react-hooks/exhaustive-deps

  return (
    <div className="flex-1 flex items-center justify-center p-4 overflow-y-auto">
      <div className="w-full max-w-sm space-y-5">
        <div className="text-center">
          <p className="text-xs font-bold uppercase tracking-widest mb-2" style={{ color: 'var(--hc-link)' }}>
            {metodoPago === 'SINPE' ? 'Pago SINPE Móvil' : 'Pago con tarjeta'}
          </p>
          <p className="text-4xl font-black tabular-nums" style={{ color: 'var(--hc-text)', letterSpacing: '-1px', fontFamily: 'var(--hc-font-display)' }}>
            ₡{fmt(total)}
          </p>
        </div>

        <div className="flex justify-center">
          <div className="p-4 rounded-2xl bg-white shadow-2xl">
            <QRCode value={qrUrl} size={200} />
          </div>
        </div>

        {metodoPago === 'SINPE' && (
          <div className="rounded-2xl p-4 space-y-2"
            style={{ backgroundColor: 'rgba(23,71,168,0.06)', border: '1px solid rgba(23,71,168,0.2)' }}>
            {[
              ['SINPE Móvil a:', sinpeNumero],
              ['Referencia:', (token ?? '').substring(0, 8).toUpperCase()],
              ['Monto exacto:', `₡${fmt(total)}`],
            ].map(([k, v]) => (
              <div key={k} className="flex justify-between text-sm">
                <span style={{ color: 'var(--hc-text-secondary)' }}>{k}</span>
                <span className="font-bold font-mono" style={{ color: k.includes('Monto') ? 'var(--hc-success)' : 'var(--hc-link)' }}>{v}</span>
              </div>
            ))}
          </div>
        )}

        {metodoPago === 'TARJETA' && !paid && (
          <p className="text-center text-xs animate-pulse" style={{ color: 'var(--hc-link)' }}>
            Esperando confirmación de pago…
          </p>
        )}

        <div className="grid grid-cols-2 gap-3">
          <button onClick={onCancelar}
            className="py-3 rounded-2xl text-sm font-semibold"
            style={{ backgroundColor: 'var(--hc-danger-bg)', border: '1px solid rgba(208,42,35,0.25)', color: 'var(--hc-danger)' }}>
            Cancelar
          </button>
          {metodoPago === 'SINPE' ? (
            <button onClick={() => onConfirmSinpe(token, false)} disabled={loadingConfirm}
              className="py-3 rounded-2xl text-sm font-black disabled:opacity-40"
              style={{ background: 'var(--hc-primary)', color: '#fff' }}>
              {loadingConfirm ? 'Confirmando…' : 'SINPE recibido'}
            </button>
          ) : (
            <div className="py-3 rounded-2xl text-xs text-center"
              style={{ backgroundColor: 'var(--hc-bg)', color: 'var(--hc-text-disabled)' }}>
              Auto-detecta el pago
            </div>
          )}
        </div>
      </div>
    </div>
  )
}

/* ── PASO 4: Recibo ────────────────────────────────── */
function StepRecibo({ venta, userName, onNueva }) {
  const fecha = venta?.fechaPedido
    ? new Date(venta.fechaPedido).toLocaleString('es-CR')
    : new Date().toLocaleString('es-CR')

  function imprimir() {
    const s = document.createElement('style')
    s.id = '__pos-print'
    s.textContent = `@media print { body > * { display:none!important } #pos-ticket { display:block!important; width:80mm; background:#fff!important; color:#000!important } }`
    document.head.appendChild(s)
    globalThis.print()
    setTimeout(() => document.getElementById('__pos-print')?.remove(), 800)
  }

  function whatsapp() {
    const items = (venta?.items ?? [])
      .map(i => `• ${i.producto?.nombreProducto ?? i.nombre ?? 'Producto'} ×${i.cantidad} = ₡${fmt(i.subtotalItem)}`)
      .join('\n')
    globalThis.open(`https://wa.me/?text=${encodeURIComponent(`*Recibo HotClick*\nTicket: ${venta?.numeroPedido ?? '—'}\n\n${items}\n\n*Total: ₡${fmt(venta?.totalPedido)}*\n¡Gracias!`)}`, '_blank')
  }

  return (
    <div className="flex-1 flex items-center justify-center p-4 overflow-y-auto">
      <div className="w-full max-w-sm space-y-4">
        <div id="pos-ticket" className="rounded-3xl p-6 shadow-2xl"
          style={{ backgroundColor: 'var(--hc-surface)', border: '1px solid var(--hc-border)' }}>

          <div className="text-center mb-5">
            <div className="w-16 h-16 rounded-2xl mx-auto mb-3 flex items-center justify-center"
              style={{ backgroundColor: 'var(--hc-success-bg)', border: '1px solid rgba(23,138,80,0.3)' }}>
              <span aria-hidden="true" style={{
                width: 20, height: 10, borderLeft: '3px solid var(--hc-success)', borderBottom: '3px solid var(--hc-success)',
                transform: 'rotate(-45deg) translate(1px,-2px)',
              }} />
            </div>
            <p className="text-xs font-bold uppercase tracking-widest" style={{ color: 'var(--hc-success)' }}>Venta registrada</p>
            <p className="text-3xl font-black mt-1 tabular-nums" style={{ color: 'var(--hc-text)', letterSpacing: '-1px', fontFamily: 'var(--hc-font-display)' }}>
              ₡{fmt(venta?.totalPedido)}
            </p>
          </div>

          <div className="space-y-1 text-xs mb-4" style={{ color: 'var(--hc-text-secondary)' }}>
            <div className="flex justify-between"><span>Ticket</span><span className="font-mono">{venta?.numeroPedido ?? '—'}</span></div>
            <div className="flex justify-between"><span>Fecha</span><span>{fecha}</span></div>
            <div className="flex justify-between"><span>Cajero</span><span>{userName}</span></div>
            <div className="flex justify-between"><span>Método</span><span>{venta?.metodoPago}</span></div>
          </div>

          <div className="border-t pt-3 mb-3 space-y-1" style={{ borderColor: 'var(--hc-border)' }}>
            {(venta?.items ?? []).map((item, i) => (
              <div key={i} className="flex justify-between text-xs">
                <span style={{ color: 'var(--hc-text-secondary)' }}>
                  {item.producto?.nombreProducto ?? item.nombre ?? 'Producto'} ×{item.cantidad}
                </span>
                <span className="font-semibold tabular-nums" style={{ color: 'var(--hc-text)' }}>₡{fmt(item.subtotalItem)}</span>
              </div>
            ))}
          </div>

          <p className="text-center text-xs mt-4" style={{ color: 'var(--hc-text-disabled)' }}>
            ¡Gracias por su compra! · HotClick CR
          </p>
        </div>

        <div className="grid grid-cols-3 gap-2">
          <button onClick={imprimir}
            className="py-3 rounded-2xl text-xs font-semibold transition-all hover:brightness-95"
            style={{ backgroundColor: 'var(--hc-surface)', border: '1px solid var(--hc-border)', color: 'var(--hc-text)' }}>
            Imprimir
          </button>
          <button onClick={whatsapp}
            className="py-3 rounded-2xl text-xs font-semibold transition-all hover:brightness-95"
            style={{ backgroundColor: 'rgba(37,150,90,0.12)', color: '#178A50' }}>
            WhatsApp
          </button>
          <button onClick={onNueva}
            className="py-3 rounded-2xl text-xs font-semibold transition-all hover:brightness-110"
            style={{ background: 'var(--hc-primary)', color: '#fff' }}>
            + Nueva
          </button>
        </div>
      </div>
    </div>
  )
}

/* ── COMPONENTE PRINCIPAL ──────────────────────────── */
export default function AdminPOS() {
  const { showToast } = useToast()
  const userName = useAuthStore(s => s.userName)
  const userRole = useAuthStore(s => s.userRole)
  const { bodegaId } = usePosStore()

  const [step, setStep]   = useState('loading')
  const [turno, setTurno] = useState(null)
  const [saving, setSaving] = useState(false)

  const [cartItems, setCartItems]   = useState([])
  const [descuento, setDescuento]   = useState(0)
  const [cliente, setCliente]       = useState(null) // { id, nombre } | null = mostrador
  const [receipt, setReceipt]       = useState(null)
  const [qrData, setQrData]         = useState(null)
  const [loadingVenta, setLoadingVenta]     = useState(false)
  const [loadingConfirm, setLoadingConfirm] = useState(false)
  const [showCierre, setShowCierre]         = useState(false)
  const [montoFinalCierre, setMontoFinalCierre] = useState(0)

  useEffect(() => {
    const init = async () => {
      try {
        // posService ya hace .then(r => r.data), así que res ES el turno directamente
        const t = await posService.getCajaActiva()
        setTurno(t ?? null)
        setStep(t ? 'venta' : 'apertura')
      } catch {
        // 404 = no hay turno activo; otros errores muestran apertura igual
        setStep('apertura')
      }
    }
    init()
  }, []) // eslint-disable-line react-hooks/exhaustive-deps

  const agregarProducto = useCallback((producto) => {
    setCartItems(prev => {
      const id = producto.id ?? producto.idProducto
      const ex = prev.find(i => i.id === id)
      if (ex) return prev.map(i => i.id === id ? { ...i, cantidad: i.cantidad + 1 } : i)
      return [...prev, {
        id,
        nombre:        producto.nombreProducto ?? producto.nombre,
        imagen:        producto.imagenPrincipalUrl ?? null,
        precio:        producto.precioEfectivo ?? producto.precioVenta,
        precioOriginal: producto.precioEfectivo ?? producto.precioVenta,
        stockActual:   producto.stockActual ?? 0,
        cantidad:      1,
      }]
    })
  }, [])

  const setCantidad = (id, val) => {
    const n = Math.max(1, Number.parseInt(val) || 1)
    setCartItems(prev => prev.map(i => i.id === id ? { ...i, cantidad: n } : i))
  }

  const setPrecio = (id, val) => {
    const n = Number.parseInt(String(val).replace(/\D/g, ''))
    if (!Number.isNaN(n)) setCartItems(prev => prev.map(i => i.id === id ? { ...i, precio: n } : i))
  }

  const quitarItem = (id) => setCartItems(prev => prev.filter(i => i.id !== id))

  const nuevaVenta = () => {
    setCartItems([])
    setDescuento(0)
    setCliente(null)
    setReceipt(null)
    setQrData(null)
    setStep('venta')
  }

  const subtotal = cartItems.reduce((s, i) => s + i.precio * i.cantidad, 0)
  const total    = Math.max(0, subtotal - descuento)

  const handleAbrir = async (montoInicial) => {
    setSaving(true)
    try {
      // posService ya hace .then(r => r.data)
      const turnoData = await posService.abrirCaja({ montoInicial })
      setTurno(turnoData)
      setStep('venta')
      showToast('Turno abierto — ¡a vender!', 'success')
    } catch (err) {
      const msg = err?.response?.data?.message ?? ''
      // Si ya existe un turno abierto, obtenerlo en vez de bloquearse
      if (msg.toLowerCase().includes('turno') || msg.toLowerCase().includes('caja') || err?.response?.status === 409) {
        try {
          const t = await posService.getCajaActiva()
          if (t) { setTurno(t); setStep('venta'); showToast('Turno existente recuperado', 'info'); return }
        } catch { /* ignore */ }
      }
      showToast(msg || 'Error al abrir turno', 'error')
    } finally {
      setSaving(false)
    }
  }

  const handleCerrarTurno = async () => {
    if (!turno?.id) return
    setSaving(true)
    try {
      await posService.cerrarCaja(turno.id, { montoDeclarado: montoFinalCierre })
      setTurno(null)
      setShowCierre(false)
      setMontoFinalCierre(0)
      setCartItems([])
      setDescuento(0)
      setStep('apertura')
      showToast('Turno cerrado correctamente', 'success')
    } catch (err) {
      showToast(err?.response?.data?.message ?? 'Error al cerrar turno', 'error')
    } finally {
      setSaving(false)
    }
  }

  const handleConfirmarPago = async (payload) => {
    if (payload.metodoPago === 'SINPE' || payload.metodoPago === 'TARJETA') {
      setLoadingVenta(true)
      try {
        const data = await posService.crearQrSesion({
          metodoPago: payload.metodoPago,
          bodegaId,
          clienteId: cliente?.id ?? null,
          items: cartItems.map(i => ({ productoId: i.id, cantidad: i.cantidad, precioUnitario: i.precio, nombre: i.nombre })),
        })
        setQrData({
          token:       data.token,
          metodoPago:  data.metodoPago,
          total:       data.total ?? total,
          sinpeNumero: data.sinpeNumero ?? '8666-7888',
        })
        setStep('qr')
      } catch (err) {
        showToast(err?.response?.data?.message ?? 'Error al generar QR', 'error')
      } finally {
        setLoadingVenta(false)
      }
      return
    }

    setLoadingVenta(true)
    try {
      const ventaData = await posService.crearVenta({
        ...payload,
        descuentoGlobal: descuento,
        bodegaId,
        clienteId: cliente?.id ?? null,
        items: cartItems.map(i => ({ productoId: i.id, cantidad: i.cantidad, precioUnitario: i.precio })),
      })
      setReceipt(ventaData)
      setCartItems([])
      setDescuento(0)
      setCliente(null)
      setStep('recibo')
      showToast('Venta registrada', 'success')
    } catch (err) {
      showToast(err?.response?.data?.message ?? 'Error al procesar la venta', 'error')
    } finally {
      setLoadingVenta(false)
    }
  }

  const handleQrConfirmSinpe = async (token, autoConfirmed) => {
    const receiptBase = {
      totalPedido:  qrData?.total,
      metodoPago:   autoConfirmed ? qrData?.metodoPago : 'SINPE',
      numeroPedido: '—',
      items: cartItems.map(i => ({
        producto: { nombreProducto: i.nombre },
        cantidad: i.cantidad,
        subtotalItem: i.precio * i.cantidad,
      })),
    }

    if (autoConfirmed) {
      setReceipt(receiptBase)
      setQrData(null)
      setCartItems([])
      setDescuento(0)
      setStep('recibo')
      showToast('Pago con tarjeta confirmado', 'success')
      return
    }

    setLoadingConfirm(true)
    try {
      await posService.confirmarSinpeQr(token, {})
      setReceipt(receiptBase)
      setQrData(null)
      setCartItems([])
      setDescuento(0)
      setStep('recibo')
      showToast('SINPE confirmado', 'success')
    } catch (err) {
      showToast(err?.response?.data?.message ?? 'Error al confirmar SINPE', 'error')
    } finally {
      setLoadingConfirm(false)
    }
  }

  const handleQrCancelar = async () => {
    if (qrData?.token) {
      try { await posService.cancelarQrSesion(qrData.token) } catch { /* best-effort cleanup */ }
    }
    setQrData(null)
    setStep('cobro')
  }

  if (step === 'loading') {
    return (
      <div className="flex items-center justify-center h-screen hc-sistema-theme" style={{ backgroundColor: 'var(--hc-bg)' }}>
        <div className="w-8 h-8 border-2 rounded-full animate-spin"
          style={{ borderColor: 'var(--hc-link)', borderTopColor: 'transparent' }}/>
      </div>
    )
  }

  return (
    <div className="flex flex-col h-screen overflow-hidden"
      style={{ backgroundColor: 'var(--hc-bg)', fontFamily: 'var(--hc-font-text)' }}>
      <POSHeader userName={userName} turno={turno} step={step} onCerrarTurno={() => setShowCierre(true)}
        mostrarVolverSistema={userRole !== 'CAJERO'} />

      {/* Modal cerrar turno */}
      {showCierre && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4" style={{ backgroundColor: 'rgba(26,26,26,0.6)' }}>
          <div className="w-full max-w-md rounded-2xl p-6 space-y-5" style={{ backgroundColor: 'var(--hc-surface)', border: '1px solid var(--hc-border)' }}>
            <div>
              <h2 className="text-xl font-black mb-1" style={{ color: 'var(--hc-text)', fontFamily: 'var(--hc-font-display)' }}>Cerrar turno</h2>
              <p className="text-xs" style={{ color: 'var(--hc-text-secondary)' }}>Contá el efectivo final de la caja antes de cerrar</p>
            </div>
            <ConteoEfectivo label="Efectivo en caja al cierre" onTotal={setMontoFinalCierre} />
            <div className="grid grid-cols-2 gap-3">
              <button onClick={() => setShowCierre(false)}
                className="py-3 rounded-xl text-sm font-semibold"
                style={{ backgroundColor: 'var(--hc-bg)', color: 'var(--hc-text-secondary)', border: '1px solid var(--hc-border)' }}>
                Cancelar
              </button>
              <button onClick={handleCerrarTurno} disabled={saving}
                className="py-3 rounded-xl text-sm font-black disabled:opacity-40 transition-all"
                style={{ background: 'var(--hc-primary)', color: '#fff' }}>
                {saving ? 'Cerrando…' : 'Cerrar turno'}
              </button>
            </div>
          </div>
        </div>
      )}

      {step === 'apertura' && <StepApertura onAbrir={handleAbrir} loading={saving} />}

      {step === 'venta' && (
        <StepVenta
          cartItems={cartItems}
          onAdd={agregarProducto}
          onSetCantidad={setCantidad}
          onSetPrecio={setPrecio}
          onRemove={quitarItem}
          descuento={descuento}
          onSetDescuento={setDescuento}
          subtotal={subtotal}
          total={total}
          onNueva={nuevaVenta}
          onCobrar={() => setStep('cobro')}
          cliente={cliente}
          onSetCliente={setCliente}
        />
      )}

      {step === 'cobro' && (
        <StepCobro
          total={total}
          cartItems={cartItems}
          descuento={descuento}
          onBack={() => setStep('venta')}
          onConfirmar={handleConfirmarPago}
          loading={loadingVenta}
        />
      )}

      {step === 'qr' && qrData && (
        <StepQR
          qrData={qrData}
          onConfirmSinpe={handleQrConfirmSinpe}
          onCancelar={handleQrCancelar}
          loadingConfirm={loadingConfirm}
        />
      )}

      {step === 'recibo' && receipt && (
        <StepRecibo venta={receipt} userName={userName} onNueva={nuevaVenta} />
      )}
    </div>
  )
}

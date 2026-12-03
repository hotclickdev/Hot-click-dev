import { useState } from 'react'
import { formatNumber as fmt } from '@/utils/format'

export const DENOM = [
  { v: 50000, label: '₡50.000', color: '#c0392b', bg: 'rgba(192,57,43,0.15)' },
  { v: 20000, label: '₡20.000', color: '#27ae60', bg: 'rgba(39,174,96,0.15)'  },
  { v: 10000, label: '₡10.000', color: '#e67e22', bg: 'rgba(230,126,34,0.15)' },
  { v:  5000, label: '₡5.000',  color: '#2980b9', bg: 'rgba(41,128,185,0.15)' },
  { v:  2000, label: '₡2.000',  color: '#8e44ad', bg: 'rgba(142,68,173,0.15)' },
  { v:  1000, label: '₡1.000',  color: '#795548', bg: 'rgba(121,85,72,0.15)'  },
  { v:   500, label: '₡500',    color: '#9e9e9e', bg: 'rgba(158,158,158,0.15)'},
  { v:   100, label: '₡100',    color: '#ffc107', bg: 'rgba(255,193,7,0.15)'  },
  { v:    50, label: '₡50',     color: '#ffc107', bg: 'rgba(255,193,7,0.12)'  },
]

export function descomponer(monto) {
  const r = []; let rest = Math.round(monto)
  for (const d of DENOM) {
    if (rest >= d.v) { const q = Math.floor(rest / d.v); r.push({ ...d, q }); rest -= q * d.v }
  }
  return r
}

export default function ConteoEfectivo({ label, onTotal }) {
  const [qtys, setQtys] = useState(() => Object.fromEntries(DENOM.map(d => [d.v, ''])))

  const setQty = (v, val) => {
    const next = { ...qtys, [v]: val }
    setQtys(next)
    onTotal(DENOM.reduce((s, d) => s + (Number.parseInt(next[d.v]) || 0) * d.v, 0))
  }

  const total = DENOM.reduce((s, d) => s + (Number.parseInt(qtys[d.v]) || 0) * d.v, 0)

  return (
    <div>
      <div className="flex items-center justify-between mb-3">
        <p className="text-sm font-semibold" style={{ color: 'var(--hc-text)' }}>{label}</p>
        <span className="text-xl font-black" style={{ color: 'var(--hc-link)' }}>₡{fmt(total)}</span>
      </div>
      <div className="rounded-2xl overflow-hidden border" style={{ borderColor: 'var(--hc-border)', backgroundColor: 'var(--hc-bg)' }}>
        {DENOM.map(d => {
          const qty = qtys[d.v]
          const sub = (Number.parseInt(qty) || 0) * d.v
          return (
            <div key={d.v} className="flex items-center gap-2 sm:gap-3 px-3 py-2 border-b last:border-0"
              style={{ borderColor: 'var(--hc-border)' }}>
              <span className="w-20 shrink-0 text-center py-1 rounded-lg text-xs font-bold"
                style={{ backgroundColor: d.bg, color: d.color, border: `1px solid ${d.color}40` }}>
                {d.label}
              </span>
              <div className="flex items-center gap-1 shrink-0">
                <button onClick={() => setQty(d.v, Math.max(0, (Number.parseInt(qty) || 0) - 1))}
                  className="w-7 h-7 rounded-lg font-bold text-base flex items-center justify-center transition-colors hover:bg-black/5"
                  style={{ color: 'var(--hc-text-secondary)' }}>−</button>
                <input
                  type="number" min={0} value={qty}
                  onChange={e => setQty(d.v, Math.max(0, Number.parseInt(e.target.value) || 0))}
                  className="w-14 text-center text-sm font-bold rounded-lg outline-none py-1.5"
                  style={{ backgroundColor: 'var(--hc-surface)', border: '1px solid var(--hc-border)', color: 'var(--hc-text)' }}
                />
                <button onClick={() => setQty(d.v, (Number.parseInt(qty) || 0) + 1)}
                  className="w-7 h-7 rounded-lg font-bold text-base flex items-center justify-center transition-colors hover:bg-black/5"
                  style={{ color: 'var(--hc-text-secondary)' }}>+</button>
              </div>
              <span className="ml-auto text-xs font-semibold tabular-nums" style={{ color: sub > 0 ? 'var(--hc-text)' : 'var(--hc-text-disabled)' }}>
                {sub > 0 ? `₡${fmt(sub)}` : '—'}
              </span>
            </div>
          )
        })}
      </div>
    </div>
  )
}

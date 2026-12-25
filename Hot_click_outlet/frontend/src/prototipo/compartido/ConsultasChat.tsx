import { useState } from 'react'
import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { HotClickMark } from '@/components/ui/BrandLogo'
import CopilotFixedChips from '@/pages/admin/copilot/CopilotFixedChips'
import { useCopilotChat } from '@/pages/admin/copilot/useCopilotChat'
import EntradaPagina from './motion/EntradaPagina'

export const MAX_CONSULTA = 2000

/** Consultas con Hot con el copiloto real (solo con `VITE_FF_COPILOTO_NEGOCIO=true`). */
export default function ConsultasChat({ volverA }: { volverA: string }) {
  const { t } = useTranslation()
  const { mensajes, streamText, input, setInput, enviando, uso, chipsFijos, enviar, enviarTexto, onKeyDown, bottomRef, textareaRef } = useCopilotChat()
  const [verSug, setVerSug] = useState(true)
  const p = 'admin.vendedor.consultas.'
  const deshabilitado = Boolean(enviando || (uso && !uso.habilitado))
  const sugerenciasVisibles = verSug && mensajes.length === 0 && !streamText
  const vacio = !input.trim()

  return (
    <EntradaPagina className="flex h-dvh flex-col">
      <main className="flex min-h-0 flex-1 flex-col">
        <header className="flex items-center gap-3 border-b border-hc-border px-5 pb-3 pt-6">
          <Link to={volverA} className="flex size-11 items-center justify-center text-xl font-bold" aria-label={t(`${p}volver`)}>←</Link>
          <div className="flex size-9 items-center justify-center rounded-full bg-hc-surface"><HotClickMark className="" size={24} /></div>
          <div>
            <h1 className="text-[15px] font-semibold">{t(`${p}asistente`)}</h1>
            <p className="text-[11px] text-hc-muted">{t(`${p}sub`)}</p>
          </div>
        </header>
        <div className="min-h-0 flex-1 space-y-3 overflow-y-auto px-5 py-4" role="log" aria-live="polite" aria-label={t(`${p}respuesta`)}>
          {mensajes.length === 0 && !streamText && <Burbuja lado="assistant">{t(`${p}saludo`)}</Burbuja>}
          {mensajes.map((m, i) => <Burbuja key={i} lado={m.rol === 'user' ? 'user' : 'assistant'}>{m.contenido}</Burbuja>)}
          {streamText && <Burbuja lado="assistant">{streamText}</Burbuja>}
          <div ref={bottomRef} />
        </div>
        <div className="space-y-2 border-t border-hc-border px-5 py-3">
          {mensajes.length === 0 && (
            <button type="button" className="text-xs font-semibold text-hc-muted underline" onClick={() => setVerSug((v) => !v)} aria-expanded={verSug}>
              {t(verSug ? `${p}ocultarSug` : `${p}mostrarSug`)}
            </button>
          )}
          {sugerenciasVisibles && <CopilotFixedChips chips={chipsFijos} onPick={enviarTexto} disabled={deshabilitado} pills />}
          <form onSubmit={enviar} className="flex items-end gap-2">
            <textarea
              ref={textareaRef}
              value={input}
              onChange={(e) => setInput(e.target.value)}
              onKeyDown={onKeyDown}
              maxLength={MAX_CONSULTA}
              rows={1}
              disabled={deshabilitado}
              aria-label={t(`${p}placeholder`)}
              placeholder={t(`${p}placeholder`)}
              className="max-h-32 min-h-11 flex-1 resize-none rounded-xl bg-hc-surface-2 px-3.5 py-3 text-sm disabled:opacity-50"
            />
            <button type="submit" disabled={deshabilitado || vacio} aria-label={t(`${p}enviar`)}
              className="flex size-11 items-center justify-center rounded-full bg-hc-primary-boton text-white hover:bg-hc-primary-boton-hover active:bg-hc-primary-boton-press disabled:opacity-40">
              {enviando ? '…' : '→'}
            </button>
          </form>
          <p className="flex justify-between text-[11px] text-hc-muted">
            <span>{t(`${p}aviso`)}</span>
            <span aria-hidden="true">{t(`${p}contador`, { n: input.length, max: MAX_CONSULTA })}</span>
          </p>
        </div>
      </main>
    </EntradaPagina>
  )
}

function Burbuja({ lado, children }: { lado: 'assistant' | 'user'; children: string }) {
  const clase = lado === 'user' ? 'ml-auto bg-hc-primary-boton text-white' : 'bg-hc-surface-2 text-hc-text'
  return <p className={`max-w-[85%] whitespace-pre-wrap rounded-2xl px-3.5 py-3 text-sm ${clase}`}>{children}</p>
}

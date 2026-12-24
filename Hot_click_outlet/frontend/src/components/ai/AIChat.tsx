/**
 * AIChat — primitivo compartido de conversación HotClick AI.
 */
import { useAiChat } from './aiChat/useAiChat'
import './aiChat/aiChatHelpers'
import { AIChatMessageList, AIChatInputBar, AIChatChips } from './aiChat/AIChatViews'
import { BarraEscribirHoja, ChipsHoja, MensajesHoja } from './aiChat/AIChatHoja'
import { useTranslation } from 'react-i18next'
import type { Ref } from 'react'
import type { Producto } from '@/types/producto'
import { SOPORTE_WA } from '@/config/soporteTelefono'

export type AIChatProps = {
  empresaSlug?: string
  context?: string
  productoId?: string | number | null
  sessionKey?: string
  chips?: string[]
  placeholder?: string
  /** Texto que se escribe en la caja al abrir. Nunca se envía solo: lo manda la persona. */
  borrador?: string | null
  accentColor?: string | null
  maxHistoryHeight?: number
  inputRef?: Ref<HTMLInputElement | HTMLTextAreaElement | null> | null
  onProductAdd?: ((producto: Producto) => void) | null
  whatsappNumber?: string
  showHumanButton?: boolean
  proactiveTrigger?: boolean
  exitIntentEnabled?: boolean
  fullHeight?: boolean
  /** `hoja`: asistente global de Figma `8:231` (burbuja azul, productos en fila, barra gris). Por defecto el estilo clásico. */
  variante?: 'clasica' | 'hoja'
}

export default function AIChat({
  empresaSlug = 'hotclick',
  context = 'GENERAL',
  productoId = null,
  sessionKey = 'hotclick',
  chips = [],
  placeholder = '¿En qué te puedo ayudar?',
  borrador = null,
  accentColor = null,
  maxHistoryHeight = 320,
  inputRef: externalInputRef = null,
  onProductAdd = null,
  whatsappNumber = SOPORTE_WA,
  showHumanButton = true,
  proactiveTrigger = false,
  exitIntentEnabled = false,
  fullHeight = false,
  variante = 'clasica',
}: AIChatProps) {
  const { t } = useTranslation()
  const chat = useAiChat({
    empresaSlug,
    context,
    productoId,
    sessionKey,
    chips,
    borrador,
    accentColor,
    inputRef: externalInputRef,
    onProductAdd,
    proactiveTrigger,
    exitIntentEnabled,
  })

  const messageListProps = {
    mensajes: chat.mensajes,
    accent: chat.accent,
    copiedIdx: chat.copiedIdx,
    copyMessage: chat.copyMessage,
    enviar: chat.enviar,
    setMensajes: chat.setMensajes,
    removeMsg: chat.removeMsg,
    handleAdd: chat.handleAdd,
    isCarritoContext: chat.isCarritoContext,
    hasProductsInLastMsg: chat.hasProductsInLastMsg,
  }

  const afterHoursBanner = chat.afterHours && chat.mensajes.length === 0 && (
    <div className="flex items-start gap-2 px-3 py-2 rounded-xl text-xs"
      style={{ background: 'rgba(245,158,11,0.08)', color: '#B45309', border: '1px solid rgba(245,158,11,0.2)' }}>
      <svg className="w-4 h-4 shrink-0 mt-0.5" fill="none" stroke="currentColor" strokeWidth={2} viewBox="0 0 24 24">
        <path strokeLinecap="round" strokeLinejoin="round" d="M12 6v6l4 2m6-2a10 10 0 11-20 0 10 10 0 0120 0z" />
      </svg>
      <span>{t('chat.horarioAtencion')}</span>
    </div>
  )

  const greetingEl = chat.greetingText && chat.mensajes.length === 0 && (
    <p className="text-xs px-1" style={{ color: 'var(--hc-text-muted, #6B7280)' }}>
      {chat.greetingText}
    </p>
  )

  const messageList = <AIChatMessageList {...messageListProps} />

  const sessionSearchChips = chat.sessionSearches.length > 0 && chat.mensajes.length === 0 && (
    <div className="space-y-1">
      <p className="text-[10px] font-medium px-1" style={{ color: '#9CA3AF' }}>{t('chat.busquedasRecientes')}</p>
      <div className="flex flex-wrap gap-1.5">
        {chat.sessionSearches.slice(0, 3).map(s => (
          <button type="button"
            key={s}
            onClick={() => chat.enviar(s)}
            className="flex items-center gap-1 text-[11px] px-2.5 py-1 rounded-full transition-all hover:opacity-80 active:scale-95"
            style={{ background: '#F3F4F6', color: '#4B5563', border: '1px solid #E5E7EB' }}
          >
            <svg className="w-3 h-3" fill="none" stroke="currentColor" strokeWidth={2} viewBox="0 0 24 24">
              <path strokeLinecap="round" strokeLinejoin="round" d="M12 8v4l3 3m6-3a9 9 0 11-18 0 9 9 0 0118 0z" />
            </svg>
            {s.length > 30 ? s.slice(0, 30) + '…' : s}
          </button>
        ))}
      </div>
    </div>
  )

  const initialChipsEl = chat.showChips && (
    <AIChatChips chips={chat.activeChips} enviar={chat.enviar} accent={chat.accent} />
  )

  const alternativasEl = chat.showAlternativas && (
    <button type="button"
      onClick={() => chat.enviar(chat.queryAlternativas)}
      className="self-start text-[11px] px-3 py-1.5 rounded-full transition-all hover:opacity-80 active:scale-95 flex items-center gap-1.5"
      style={{
        background: `color-mix(in srgb, ${chat.accent} 8%, transparent)`,
        color: chat.accent,
        border: `1px solid color-mix(in srgb, ${chat.accent} 20%, transparent)`,
      }}
    >
      <svg className="w-3 h-3 shrink-0" fill="none" stroke="currentColor" strokeWidth={2} viewBox="0 0 24 24">
        <path strokeLinecap="round" strokeLinejoin="round" d="M4 6h16M4 12h8m-8 6h16" />
      </svg>
      Ver productos similares
    </button>
  )

  const inputBar = (
    <AIChatInputBar
      inputRef={chat.inputRef}
      input={chat.input}
      setInput={chat.setInput}
      onKeyDown={chat.onKeyDown}
      enviar={chat.enviar}
      cargando={chat.cargando}
      placeholder={placeholder}
      accent={chat.accent}
      showHumanButton={showHumanButton && !!whatsappNumber}
      whatsappNumber={whatsappNumber}
    />
  )

  if (fullHeight && variante === 'hoja') {
    return (
      <div className="flex h-full flex-col bg-hc-n-0">
        <div ref={chat.historyRef} className="flex min-h-0 flex-1 flex-col gap-3 overflow-y-auto px-4 pb-3 pt-1">
          {afterHoursBanner}
          {greetingEl}
          <MensajesHoja
            mensajes={chat.mensajes}
            enviar={chat.enviar}
            setMensajes={chat.setMensajes}
            removeMsg={chat.removeMsg}
            handleAdd={chat.handleAdd}
          />
          {chat.mensajes.length === 0 && <div className="flex-1" />}
          {chat.showChips && <ChipsHoja chips={chat.activeChips} enviar={chat.enviar} />}
        </div>
        <div className="shrink-0 border-t border-hc-n-200 px-4 pb-6 pt-[10px]">
          <BarraEscribirHoja
            inputRef={chat.inputRef}
            input={chat.input}
            setInput={chat.setInput}
            onKeyDown={chat.onKeyDown}
            enviar={chat.enviar}
            cargando={chat.cargando}
            placeholder={chat.mensajes.length > 0 ? t('chat.placeholderOtra') : placeholder}
            showHumanButton={showHumanButton && !!whatsappNumber}
            whatsappNumber={whatsappNumber}
          />
        </div>
      </div>
    )
  }

  if (fullHeight) {
    return (
      <div className="h-full flex flex-col" style={{ background: 'var(--hc-n-0)' }}>
        <div
          ref={chat.historyRef}
          className="flex-1 overflow-y-auto min-h-0 flex flex-col gap-3 px-4 pt-4 pb-2"
          style={{ scrollbarWidth: 'thin', scrollbarColor: 'var(--hc-n-200) transparent' }}
        >
          {afterHoursBanner}
          {greetingEl}
          {messageList}
          {sessionSearchChips}
          {chat.mensajes.length === 0 && <div className="flex-1" />}
          {initialChipsEl}
        </div>

        <div
          className="shrink-0 px-4 pt-2 pb-4 flex flex-col gap-2"
          style={{ borderTop: '1px solid var(--hc-n-200)' }}
        >
          {alternativasEl}
          {inputBar}
        </div>
      </div>
    )
  }

  return (
    <div className="flex flex-col gap-3">
      {afterHoursBanner}
      {greetingEl}

      {chat.mensajes.length > 0 && (
        <div
          ref={chat.historyRef}
          className="space-y-4 overflow-y-auto"
          style={{
            maxHeight: maxHistoryHeight,
            scrollbarWidth: 'thin',
            scrollbarColor: 'var(--hc-n-200) transparent',
          }}
        >
          {messageList}
        </div>
      )}

      {sessionSearchChips}
      {initialChipsEl}
      {alternativasEl}
      {inputBar}
    </div>
  )
}

import { useEffect, type Dispatch, type MutableRefObject, type RefObject, type SetStateAction } from 'react'
import useChatStore from '@/store/chatStore'
import { persistMensajes, persistSessionSearches } from './aiChatStorage'
import type { AiChatMensaje } from './aiChatHelpers'

/** `maxLength` de la caja del chat: el atributo no recorta lo que se escribe por código. */
const LARGO_MAXIMO_MENSAJE = 500
/** El modal enfoca su primer botón al abrir; la caja toma el foco después. */
const ESPERA_FOCO_MS = 120

function esSessionKeyDeTienda(sessionKey: string) {
  return sessionKey === 'hotclick'
    || sessionKey === 'tienda-home'
    || sessionKey === 'tienda-catalogo'
}

type UseAiChatEffectsArgs = {
  mensajes: AiChatMensaje[]
  storageKey: string
  sessionKey: string
  searchKey: string
  sessionSearches: string[]
  historyRef: RefObject<HTMLDivElement | null>
  borrador: string | null
  setInput: Dispatch<SetStateAction<string>>
  inputRef: RefObject<HTMLInputElement | HTMLTextAreaElement | null>
  proactiveTrigger: boolean
  proactiveSent: boolean
  setProactiveSent: Dispatch<SetStateAction<boolean>>
  userName: string | null
  setMensajes: Dispatch<SetStateAction<AiChatMensaje[]>>
  cargRef: MutableRefObject<boolean>
  exitIntentEnabled: boolean
  exitShown: boolean
  setExitShown: Dispatch<SetStateAction<boolean>>
}

/**
 * Efectos de scroll, persistencia, borrador, proactivo y exit-intent.
 */
export function useAiChatEffects({
  mensajes, storageKey, sessionKey, searchKey, sessionSearches,
  historyRef, borrador, setInput, inputRef,
  proactiveTrigger, proactiveSent, setProactiveSent, userName, setMensajes, cargRef,
  exitIntentEnabled, exitShown, setExitShown,
}: UseAiChatEffectsArgs) {
  useEffect(() => {
    if (historyRef.current) {
      historyRef.current.scrollTop = historyRef.current.scrollHeight
    }
  }, [mensajes])

  useEffect(() => {
    persistMensajes(storageKey, mensajes)
  }, [mensajes, storageKey])

  useEffect(() => {
    if (!esSessionKeyDeTienda(sessionKey)) return
    if (mensajes.length > 0) {
      useChatStore.getState().touchActivity()
    }
    if (sessionKey === 'hotclick') {
      useChatStore.getState().setMensajes(mensajes)
    }
  }, [mensajes, sessionKey])

  useEffect(() => {
    persistSessionSearches(searchKey, sessionSearches)
  }, [sessionSearches, searchKey])

  useEffect(() => {
    if (!borrador) return
    setInput(borrador.slice(0, LARGO_MAXIMO_MENSAJE))
    // Sin limpieza: `ChatModal` borra el borrador enseguida y cancelaría el foco. Si el chat ya se cerró, el ref está vacío.
    setTimeout(() => inputRef.current?.focus(), ESPERA_FOCO_MS)
  }, [borrador, setInput, inputRef])

  useEffect(() => {
    if (!proactiveTrigger || proactiveSent || mensajes.length > 0) return
    const timer = setTimeout(() => {
      if (cargRef.current || proactiveSent) return
      setProactiveSent(true)
      const msg = userName
        ? `Hola ${userName.split(' ')[0]}, ¿encontraste lo que buscás? Puedo ayudarte.`
        : '¿Podés ayudarte a encontrar algo? Tenemos ofertas disponibles hoy.'
      setMensajes(prev => [...prev, { rol: 'assistant', texto: msg, productos: [], opts: [
        '¿Qué hay en oferta?', '¿Cuánto cuesta el envío?',
      ]}])
    }, 3 * 60 * 1000)
    return () => clearTimeout(timer)
  }, [proactiveTrigger, proactiveSent, mensajes.length, userName])

  useEffect(() => {
    if (!exitIntentEnabled || exitShown) return
    function handleMouseLeave(e: MouseEvent) {
      if (e.clientY > 10) return
      setExitShown(true)
      if (mensajes.length > 0 || cargRef.current) return
      setMensajes(prev => [...prev, { rol: 'assistant', texto:
        '¡Espera! ¿Encontraste lo que buscabas? Puedo ayudarte a encontrar exactamente lo que necesitás antes de irte.',
        productos: [], opts: ['¿Tenés algo en oferta?', '¿Cuánto cuesta el envío?'],
      }])
    }
    document.addEventListener('mouseleave', handleMouseLeave)
    return () => document.removeEventListener('mouseleave', handleMouseLeave)
  }, [exitIntentEnabled, exitShown, mensajes.length])
}

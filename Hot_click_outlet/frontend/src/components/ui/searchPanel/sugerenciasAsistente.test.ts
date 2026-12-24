import { readFileSync } from 'node:fs'
import { describe, expect, it } from 'vitest'
import i18n from '@/i18n'
import useChatStore from '@/store/chatStore'
import { sugerenciasAsistente } from './sugerenciasAsistente'

const leer = (ruta: string) => readFileSync(new URL(ruta, import.meta.url), 'utf8')

describe('sugerencias del asistente en el buscador', () => {
  it('con texto: lo escrito y dos ideas; vacío: las consultas de ejemplo', () => {
    expect(sugerenciasAsistente(' taza ', i18n.t)).toEqual(['taza', 'taza para regalar', 'taza con buen precio'])
    expect(sugerenciasAsistente('', i18n.t)).toHaveLength(3)
    expect(i18n.t('search.askAssistantWith', { texto: 'taza' })).toBe('Preguntale al asistente: taza')
  })

  it('elegir una abre el chat con el texto pendiente, sin crear ningún mensaje', () => {
    useChatStore.getState().open('taza para regalar')
    const { isOpen, pendingMessage, mensajes } = useChatStore.getState()
    expect({ isOpen, pendingMessage, mensajes }).toEqual({ isOpen: true, pendingMessage: 'taza para regalar', mensajes: [] })
    useChatStore.getState().close()
  })

  it('el texto pendiente solo llena la caja: ningún efecto del chat envía', () => {
    const efectos = leer('../../ai/aiChat/useAiChatEffects.ts')
    expect(efectos).toContain('setInput(borrador')
    expect(efectos).not.toMatch(/enviar\w*\(|streamChat/)
    expect(leer('../../ai/ChatModal.tsx')).toContain('borrador={pendingMessage}')
  })
})

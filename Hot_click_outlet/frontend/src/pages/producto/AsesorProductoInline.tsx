import { useId, useRef, useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import IconoFigma from '@/components/comprador/IconoFigma'
import { ICONOS_COMPRADOR } from '@/components/comprador/iconosComprador'
import useChatStore from '@/store/chatStore'
import type { Producto } from '@/types/producto'
import { consultarAsesorProducto, ESTADO_ASESOR_INICIAL, type EstadoAsesor } from './asesorProducto'

type Props = {
  product: Producto
  /** Tienda a la que pertenece la ficha; sin ella se usa el asistente del marketplace. */
  empresaSlug?: string | null
}

/**
 * Asesor de la ficha, dentro de la misma página (reemplaza a `PreguntaProducto`): la respuesta aparece debajo,
 * sin abrir el chat ni ventanas. Usa `POST /api/public/chat` con `productoId`. El texto se muestra plano.
 * «Hablar con la tienda» reutiliza el chat que ya existe.
 */
export default function AsesorProductoInline({ product, empresaSlug }: Props) {
  const { t } = useTranslation()
  const abrirChat = useChatStore((s) => s.open)
  const [estado, setEstado] = useState<EstadoAsesor>(ESTADO_ASESOR_INICIAL)
  const [escrito, setEscrito] = useState('')
  const enCurso = useRef(false)
  const idTitulo = useId()
  const nombre = product.titulo || product.nombre
  const ocupado = estado.fase === 'buscando' || estado.fase === 'respondiendo'
  const productoId = product.id

  const preguntar = async (pregunta: string) => {
    const limpia = pregunta.trim()
    if (!limpia || enCurso.current || productoId == null) return
    enCurso.current = true
    setEscrito('')
    try {
      await consultarAsesorProducto({
        empresaSlug: empresaSlug || product.empresaSlug || 'hotclick',
        productoId,
        pregunta: limpia,
        alCambiar: setEstado,
      })
    } finally {
      enCurso.current = false
    }
  }

  const enviar = (e: FormEvent) => {
    e.preventDefault()
    void preguntar(escrito)
  }

  const sugeridas = [t('productoV2.asesorChipMedidas'), t('productoV2.asesorChipUso'), t('productoV2.asesorChipEntrega')]

  return (
    <section aria-labelledby={idTitulo} className="px-4 pb-4 pt-2 lg:p-0">
      <div className="flex flex-col gap-3 rounded-2xl border border-hc-n-200 bg-hc-n-0 p-[14px] leading-[normal] lg:p-4">
        <div className="flex items-center gap-2">
          <IconoFigma src={ICONOS_COMPRADOR.asistente} size={18} className="text-hc-n-900" />
          <h2 id={idTitulo} className="font-display text-[15px] font-bold text-hc-n-900">{t('productoV2.asesorTitulo')}</h2>
        </div>
        <p className="text-[12px] leading-4 text-hc-n-600">{t('productoV2.asesorAyuda')}</p>

        <div className="flex flex-wrap items-center gap-2">
          {sugeridas.map((pregunta) => (
            <button
              key={pregunta}
              type="button"
              disabled={ocupado}
              onClick={() => void preguntar(pregunta)}
              className="min-h-11 lg:min-h-9 rounded-full border border-hc-n-200 bg-hc-n-0 px-[14px] py-2 text-[13px] font-medium text-hc-n-900 disabled:opacity-60"
            >
              {pregunta}
            </button>
          ))}
        </div>

        <form onSubmit={enviar} className="flex items-center gap-2">
          <input
            type="text"
            value={escrito}
            onChange={(e) => setEscrito(e.target.value)}
            maxLength={300}
            placeholder={t('productoV2.asesorPlaceholder')}
            aria-label={t('productoV2.asesorPlaceholder')}
            className="min-h-11 min-w-0 flex-1 rounded-[12px] border border-hc-n-200 bg-hc-n-0 px-3 text-sm text-hc-n-900"
          />
          <button
            type="submit"
            disabled={ocupado || !escrito.trim()}
            className="min-h-11 shrink-0 rounded-[12px] bg-hc-primary-boton px-4 text-[13px] font-semibold text-hc-n-0 hover:bg-hc-primary-boton-hover active:bg-hc-primary-boton-press disabled:bg-hc-primary-boton-inactivo"
          >
            {t('productoV2.asesorEnviar')}
          </button>
        </form>

        <div aria-live="polite" className="flex flex-col gap-2">
          {estado.fase !== 'inactivo' && (
            <p className="text-[12px] text-hc-n-600">{t('productoV2.asesorTuPregunta', { pregunta: estado.pregunta })}</p>
          )}
          {estado.fase === 'buscando' && (
            <p role="status" className="text-[14px] text-hc-n-600">{t('productoV2.asesorBuscando')}</p>
          )}
          {(estado.fase === 'respondiendo' || estado.fase === 'respondido') && (
            <div className="rounded-[12px] bg-hc-n-50 px-3 py-[10px]">
              <p className="text-[12px] font-semibold text-hc-n-600">{t('productoV2.asesorRespuesta')}</p>
              <p className="whitespace-pre-line text-[14px] leading-[21px] text-hc-n-900 wrap-anywhere">{estado.texto}</p>
            </div>
          )}
          {estado.fase === 'error' && (
            <div role="alert" className="flex flex-wrap items-center gap-3 rounded-[12px] bg-hc-n-50 px-3 py-[10px]">
              <p className="text-[14px] text-hc-danger">{t('productoV2.asesorError')}</p>
              <button
                type="button"
                onClick={() => void preguntar(estado.pregunta)}
                className="text-[13px] font-semibold text-hc-n-900 underline"
              >
                {t('productoV2.asesorReintentar')}
              </button>
            </div>
          )}
        </div>

        <button
          type="button"
          onClick={() => abrirChat(t('productoV2.asesorMensajeTienda', { nombre }))}
          className="min-h-11 w-fit text-[13px] font-semibold text-hc-n-900 underline"
        >
          {t('productoV2.asesorHablarTienda')}
        </button>
      </div>
    </section>
  )
}

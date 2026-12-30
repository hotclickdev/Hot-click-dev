import { useEffect, useId, useRef, useState, type FormEvent } from 'react'
import type { TFunction } from 'i18next'
import { productService } from '@/services/productService'
import useAuthStore from '@/store/authStore'
import IconoFigma from '@/components/comprador/IconoFigma'
import { ICONOS_COMPRADOR } from '@/components/comprador/iconosComprador'
import type { Producto } from '@/types/producto'
import { avisoYaEnviado, enviandoEnEsteProducto, mensajeFalloEnvio, validarCorreo } from './avisoReposicion'

type FormularioAvisoReposicionProps = {
  product: Producto
  t: TFunction
}

/**
 * "Avisame cuando vuelva" — ficha de producto agotado (Figma 03 · Producto y
 * tiendas, frame 44:1917 "Ficha agotada", nodo 44:1946). Guarda el interés del
 * cliente en el backend. La etiqueta "NUEVO · por programar" del Figma es una nota de
 * diseño (el envío automático al reponer stock aún no existe) y no se muestra al usuario.
 */
export default function FormularioAvisoReposicion({ product, t }: FormularioAvisoReposicionProps) {
  const userEmail = useAuthStore((s) => s.userEmail)
  const [correo, setCorreo] = useState(userEmail || '')
  const [enviandoPara, setEnviandoPara] = useState<number | null>(null)
  const [enviadoPara, setEnviadoPara] = useState<number | null>(null)
  const [correoEnviado, setCorreoEnviado] = useState('')
  const [error, setError] = useState<string | null>(null)
  const idError = useId()
  const refInput = useRef<HTMLInputElement>(null)
  const refProductoActual = useRef<number | null>(product.id ?? null)

  useEffect(() => {
    refProductoActual.current = product.id ?? null
    setError(null)
  }, [product.id])

  const enviado = avisoYaEnviado(product.id, enviadoPara)
  const enviando = enviandoEnEsteProducto(product.id, enviandoPara)

  async function handleSubmit(e: FormEvent) {
    e.preventDefault()
    if (enviando || avisoYaEnviado(product.id, enviadoPara) || product.id == null) return
    const pid = product.id
    const { limpio, valido } = validarCorreo(correo)
    if (!valido) {
      setError(t('product.restockInvalidEmail'))
      refInput.current?.focus()
      return
    }
    setError(null)
    setEnviandoPara(pid)
    try {
      await productService.avisarReposicion(pid, limpio)
      if (refProductoActual.current === pid) {
        setEnviadoPara(pid)
        setCorreoEnviado(limpio)
      }
    } catch (err: unknown) {
      if (refProductoActual.current === pid) {
        setError(mensajeFalloEnvio(err, t('product.restockError')))
      }
    } finally {
      // Solo suelta su propio envío: otro producto puede tener el suyo en curso.
      setEnviandoPara((previo) => (previo === pid ? null : previo))
    }
  }

  return (
    <div className="flex w-full flex-col gap-[10px] rounded-[14px] bg-hc-blue-50 p-[14px] leading-[normal]">
      <div className="flex w-full items-center gap-2">
        <IconoFigma src={ICONOS_COMPRADOR.avisoCampana} size={18} className="text-hc-blue-600" />
        <h3 className="min-w-0 flex-1 font-sans text-[14px] font-semibold tracking-normal text-hc-blue-600">
          {t('product.restockTitle')}
        </h3>
      </div>

      {enviado ? (
        <p role="status" className="text-[14px] text-hc-n-900">
          {t('product.restockSaved', { correo: correoEnviado })}
        </p>
      ) : (
        <form
          onSubmit={handleSubmit}
          className="flex w-full flex-wrap items-center gap-2 rounded-[10px] border border-hc-n-200 bg-hc-n-0 py-[6px] pl-3 pr-[6px] focus-within:border-hc-blue-600"
        >
          <input
            ref={refInput}
            type="email"
            value={correo}
            onChange={(e) => {
              setCorreo(e.target.value)
              if (error != null) setError(null)
            }}
            placeholder={t('product.restockPlaceholder')}
            aria-label={t('product.restockEmailLabel')}
            aria-invalid={error != null}
            aria-describedby={error != null ? idError : undefined}
            autoComplete="email"
            inputMode="email"
            maxLength={254}
            className="min-w-[120px] flex-1 bg-transparent text-[16px] text-hc-n-900 placeholder:text-hc-n-500 focus:outline-none sm:text-[14px]"
            disabled={enviando}
          />
          <button
            type="submit"
            disabled={enviando}
            className="shrink-0 whitespace-nowrap rounded-[8px] bg-hc-blue-600 px-[14px] py-[9px] text-[13px] font-semibold leading-[26px] text-hc-n-0 disabled:opacity-60 min-h-[44px]"
          >
            {enviando ? t('product.restockSending') : t('product.restockCta')}
          </button>
        </form>
      )}
      {error && (
        <p role="alert" id={idError} className="text-[12px] text-hc-danger">
          {error}
        </p>
      )}
      {!enviado && (
        <p className="w-full text-[12px] leading-4 text-hc-n-600">
          {t('product.restockWhatsapp')}
        </p>
      )}
    </div>
  )
}

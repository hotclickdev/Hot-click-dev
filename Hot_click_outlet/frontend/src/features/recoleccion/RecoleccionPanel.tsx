import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useQueryClient } from '@tanstack/react-query'
import { useToast } from '@/components/ui/Toast'
import { usePuede } from '@/utils/capacidades'
import { recoleccionService } from '@/services/recoleccionService'
import RecoleccionFormulario from './RecoleccionFormulario'
import RecoleccionLista from './RecoleccionLista'
import FormularioDePedido from './FormularioDePedido'
import { useRecolecciones } from './useRecolecciones'
import type { RecoleccionCreatePayload } from './recoleccionTipos'

type Props = Readonly<{
  /** Número del pedido desde el que se pide («HotClick lo lleva»): trae cliente, teléfono y dirección ya llenos. */
  idPedido?: string | null
}>

export default function RecoleccionPanel({ idPedido }: Props) {
  const { t } = useTranslation()
  const toast = useToast()
  const qc = useQueryClient()
  const { data: solicitudes = [], isLoading } = useRecolecciones()
  // El lector del equipo llega con rol EMPRENDEDOR: lo que dice si puede escribir son sus capacidades
  // (el backend igual responde 403).
  const soloLectura = !usePuede('editar')
  const [enviando, setEnviando] = useState(false)
  const [cancelandoId, setCancelandoId] = useState<number | null>(null)

  async function enviar(payload: RecoleccionCreatePayload) {
    setEnviando(true)
    try {
      await recoleccionService.crear(payload)
      toast({ message: t('entregas.hotclick.enviada'), type: 'success' })
      await qc.invalidateQueries({ queryKey: ['recolecciones'] })
    } catch (err: unknown) {
      const msg = (err as { response?: { data?: { message?: string } } })?.response?.data?.message
      toast({ message: msg || 'No se pudo enviar la solicitud', type: 'error' })
    } finally {
      setEnviando(false)
    }
  }

  async function cancelar(id: number) {
    setCancelandoId(id)
    try {
      await recoleccionService.cancelar(id)
      toast({ message: 'Solicitud cancelada', type: 'success' })
      await qc.invalidateQueries({ queryKey: ['recolecciones'] })
    } catch (err: unknown) {
      const msg = (err as { response?: { data?: { message?: string } } })?.response?.data?.message
      toast({ message: msg || 'No se pudo cancelar', type: 'error' })
    } finally {
      setCancelandoId(null)
    }
  }

  return (
    <div className="flex flex-col gap-8">
      {soloLectura ? null : (
      <section>
        <h2 className="mb-1 text-base font-bold">Nueva solicitud</h2>
        <p className="mb-4 text-xs text-hc-muted">{t('entregas.hotclick.nuevaAyuda')}</p>
        {idPedido ? (
          <FormularioDePedido idPedido={idPedido} enviando={enviando} onEnviar={enviar} />
        ) : (
          <RecoleccionFormulario enviando={enviando} onEnviar={enviar} />
        )}
      </section>
      )}
      <section>
        <h2 className="mb-3 text-base font-bold">Tus solicitudes</h2>
        {isLoading ? (
          <p className="text-sm text-hc-muted">Cargando…</p>
        ) : (
          <RecoleccionLista solicitudes={solicitudes} onCancelar={soloLectura ? undefined : cancelar} cancelandoId={cancelandoId} />
        )}
      </section>
    </div>
  )
}

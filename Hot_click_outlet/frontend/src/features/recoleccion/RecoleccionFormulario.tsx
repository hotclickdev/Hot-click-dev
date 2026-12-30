import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Campo } from '@/prototipo/compartido/ui'
import FormularioPorPasos from '@/prototipo/compartido/FormularioPorPasos'
import PickupRecoleccion from './PickupRecoleccion'
import UbicacionEntregaMapa from './UbicacionEntregaMapa'
import { direccionEntregaObligatoria, direccionEntregaParaEnviar } from './ubicacionEntrega'
import type { PuntoMapa } from '@/utils/mapaGoogle'
import { ZONA_GAM } from './zonaLogistica'
import { PASOS_RECOLECCION, validarPasoRecoleccion } from './recoleccionPasos'
import type { RecoleccionCreatePayload } from './recoleccionTipos'

type Props = Readonly<{
  enviando: boolean
  onEnviar: (payload: RecoleccionCreatePayload) => Promise<void>
  /** Datos de un pedido para no escribirlos otra vez (cliente, teléfono, dirección y nota con el número). */
  inicial?: Partial<RecoleccionCreatePayload>
}>

const VACIO: RecoleccionCreatePayload = {
  zona: ZONA_GAM,
  direccionRecoleccion: '',
  contactoRecoleccion: '',
  telefonoRecoleccion: '',
  direccionEntrega: '',
  contactoEntrega: '',
  telefonoEntrega: '',
  notas: '',
}

export default function RecoleccionFormulario({ enviando, onEnviar, inicial }: Props) {
  const { t } = useTranslation()
  const [paso, setPaso] = useState(0)
  const [form, setForm] = useState<RecoleccionCreatePayload>({ ...VACIO, ...inicial })
  const [puntoEntrega, setPuntoEntrega] = useState<PuntoMapa | null>(null)
  const idPaso = PASOS_RECOLECCION[paso]?.id

  function setCampo<K extends keyof RecoleccionCreatePayload>(clave: K, valor: RecoleccionCreatePayload[K]) {
    setForm((prev) => ({ ...prev, [clave]: valor }))
  }

  async function enviar() {
    await onEnviar({
      ...form,
      direccionEntrega: direccionEntregaParaEnviar(puntoEntrega, form.direccionEntrega),
      notas: form.notas?.trim() || undefined,
    })
    setForm(VACIO)
    setPuntoEntrega(null)
    setPaso(0)
  }

  return (
    <FormularioPorPasos
      pasos={PASOS_RECOLECCION}
      pasoActual={paso}
      onPasoChange={setPaso}
      validarPaso={(i) => validarPasoRecoleccion(i, form, puntoEntrega)}
      onFinalizar={enviar}
      etiquetaFinal={t('entregas.hotclick.pedirPrecio')}
      enviando={enviando}
    >
      {idPaso === 'pickup' ? <PickupRecoleccion form={form} onChange={setForm} /> : null}
      {idPaso === 'entrega' ? (
        <>
          <p role="note" className="rounded-xl border border-hc-border bg-hc-surface-2 px-3 py-3 text-sm text-hc-muted">
            {t('entregas.hotclick.soloGam')}
          </p>
          <UbicacionEntregaMapa punto={puntoEntrega} onPunto={setPuntoEntrega} />
          <Campo
            etiqueta={direccionEntregaObligatoria(puntoEntrega) ? 'Dirección de entrega' : t('admin.recoleccion.referenciasLlegar')}
            value={form.direccionEntrega}
            onChange={(v) => setCampo('direccionEntrega', v)}
            placeholder={direccionEntregaObligatoria(puntoEntrega) ? t('admin.recoleccion.direccionClientePlaceholder') : t('admin.recoleccion.referenciasPlaceholder')}
          />
          <Campo
            etiqueta="Nombre del cliente"
            value={form.contactoEntrega}
            onChange={(v) => setCampo('contactoEntrega', v)}
          />
          <Campo
            etiqueta="Teléfono del cliente"
            value={form.telefonoEntrega}
            onChange={(v) => setCampo('telefonoEntrega', v)}
            type="tel"
          />
        </>
      ) : null}
      {idPaso === 'notas' ? (
        <label className="block">
          <span className="mb-2 block text-xs font-medium text-hc-muted">Notas (opcional)</span>
          <textarea
            value={form.notas}
            onChange={(e) => setCampo('notas', e.target.value)}
            rows={3}
            className="w-full rounded-xl bg-hc-surface-2 px-3.5 py-3 text-sm text-hc-text"
          />
        </label>
      ) : null}
    </FormularioPorPasos>
  )
}

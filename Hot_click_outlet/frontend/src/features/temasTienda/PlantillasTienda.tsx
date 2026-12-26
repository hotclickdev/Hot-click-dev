import { useId, useMemo, useState } from 'react'
import { useTranslation } from 'react-i18next'
import type { AparienciaTienda } from '@/services/aparienciaTienda'
import {
  PLANTILLAS, TIPOS_PLANTILLA, aplicarPlantilla, plantillaActiva, plantillasRecomendadas, type PlantillaTienda,
} from './plantillas'
import { temaPorId } from './temas'

type Filtro = 'recomendadas' | 'todas' | (typeof TIPOS_PLANTILLA)[number]

type Props = {
  /** Borrador actual. */
  apariencia: AparienciaTienda
  /** Categoría del negocio: con ella se sugieren plantillas; sin ella no hay sección «Recomendadas». */
  categoria?: string | null
  onAplicar: (siguiente: AparienciaTienda) => void
}

/** Plantillas por tipo de negocio. Aplicar una solo rellena el borrador: guardar sigue siendo explícito. */
export default function PlantillasTienda({ apariencia, categoria, onAplicar }: Props) {
  const { t } = useTranslation()
  const idTitulo = useId()
  const recomendadas = useMemo(() => plantillasRecomendadas(categoria), [categoria])
  const filtros: Filtro[] = [...(recomendadas.length > 0 ? ['recomendadas' as const] : []), 'todas', ...TIPOS_PLANTILLA]
  const [filtro, setFiltro] = useState<Filtro>(recomendadas.length > 0 ? 'recomendadas' : 'todas')
  const [ultima, setUltima] = useState<string | null>(null)
  const activa = plantillaActiva(apariencia, ultima)
  const visibles = filtro === 'recomendadas' ? recomendadas : filtro === 'todas' ? PLANTILLAS : PLANTILLAS.filter((p) => p.tipo === filtro)

  const etiqueta = (f: Filtro) => (f === 'recomendadas' || f === 'todas' ? t(`aparienciaTienda.plantillas.${f}`) : t(`aparienciaTienda.plantillas.tipos.${f}`))

  return (
    <section aria-labelledby={idTitulo} className="rounded-[14px] border border-hc-border bg-hc-surface p-4">
      <h2 id={idTitulo} className="font-display text-[17px] font-bold text-hc-text">{t('aparienciaTienda.plantillas.titulo')}</h2>
      <p className="mt-0.5 text-sm text-hc-muted">{t('aparienciaTienda.plantillas.ayuda')}</p>
      <div role="group" aria-label={t('aparienciaTienda.plantillas.filtro')} className="mt-3 flex flex-wrap gap-2">
        {filtros.map((f) => (
          <button
            key={f}
            type="button"
            aria-pressed={filtro === f}
            onClick={() => setFiltro(f)}
            className={`min-h-11 rounded-full border px-4 text-sm font-semibold ${filtro === f ? 'border-hc-accent bg-hc-accent/10 text-hc-accent' : 'border-hc-border text-hc-muted'}`}
          >
            {etiqueta(f)}
          </button>
        ))}
      </div>
      <ul className="mt-4 grid grid-cols-1 gap-3 sm:grid-cols-2 2xl:grid-cols-3" data-testid="lista-plantillas">
        {visibles.map((p) => (
          <Tarjeta key={p.id} plantilla={p} activa={activa === p.id}
            onElegir={() => {
              setUltima(p.id)
              onAplicar(aplicarPlantilla(apariencia, p))
            }} />
        ))}
      </ul>
    </section>
  )
}

function Tarjeta({ plantilla, activa, onElegir }: { plantilla: PlantillaTienda; activa: boolean; onElegir: () => void }) {
  const { t } = useTranslation()
  const tema = temaPorId(plantilla.temaId)
  const nombre = t(`aparienciaTienda.plantillas.items.${plantilla.id}.nombre`)
  const descripcion = t(`aparienciaTienda.plantillas.items.${plantilla.id}.descripcion`)
  if (!tema) return null
  return (
    <li className={`relative flex flex-col gap-1 rounded-[12px] border bg-hc-surface p-3 ${activa ? 'border-hc-accent ring-2 ring-hc-accent' : 'border-hc-border'}`}>
      <div className="flex items-center gap-2" aria-hidden="true">
        {[tema.claro.bg, tema.claro.portada, tema.claro.acento].map((color) => (
          <span key={color} className="size-5 rounded-full border border-hc-border" style={{ backgroundColor: color }} />
        ))}
      </div>
      <p className="text-sm font-semibold text-hc-text">{nombre}</p>
      <p className="text-xs text-hc-muted">{descripcion}</p>
      <p className="text-xs text-hc-muted">
        {t('aparienciaTienda.plantillas.fondoRecomendado', { modo: t(`aparienciaTienda.plantillas.modos.${plantilla.fondoModo}`) })}
      </p>
      {activa && <p className="text-xs font-semibold text-hc-accent">{t('aparienciaTienda.plantillas.aplicada')}</p>}
      <button
        type="button"
        aria-pressed={activa}
        aria-label={t('aparienciaTienda.plantillas.aplicar', { nombre, descripcion })}
        onClick={onElegir}
        className="absolute inset-0 rounded-[12px]"
      />
    </li>
  )
}

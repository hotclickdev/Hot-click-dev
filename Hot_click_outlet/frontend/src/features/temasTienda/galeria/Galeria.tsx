import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import type { AparienciaTienda } from '@/services/aparienciaTienda'
import { formatPrice } from '@/utils/format'
import MiniaturaTema from '../MiniaturaTema'
import PerfilConTema from '../PerfilConTema'
import PlantillasTienda from '../PlantillasTienda'
import VistaPreviaTienda from '../VistaPreviaTienda'
import { TEMAS_PERFIL, temaPorId, type TemaPerfil } from '../temas'
import { MUESTRAS, fondoPrueba, productosPrueba } from './datosPrueba'

/**
 * Galería local (`/galeria-temas.html`, solo en `pnpm dev`).
 * `?editor=<id>` arma el editor de datos de prueba (plantillas + vista previa en vivo), con la categoría del tema de muestra.
 * `?tema=<id>` muestra el perfil completo; sin tema, todas las miniaturas. `&oscuro=1` y `&fondo=cubrir|mosaico` combinan.
 * El fondo de prueba necesita `VITE_APARIENCIA_SIMULADA=true`.
 */
const consulta = new URLSearchParams(location.search)

const modo = consulta.get('fondo')
const APARIENCIA: AparienciaTienda = { temaId: null, fondoUrl: modo ? fondoPrueba() : null, fondoModo: modo === 'mosaico' ? 'mosaico' : 'cubrir' }

function Perfil({ tema }: { tema: TemaPerfil }) {
  const { t } = useTranslation()
  const { nombre, categoria } = MUESTRAS[tema.id]
  const productos = productosPrueba(tema.id, 6)
  return (
    <div className="hc-tenant-theme">
      <PerfilConTema
        tema={tema}
        apariencia={{ ...APARIENCIA, temaId: tema.id }}
        empresa={{ nombreComercial: nombre, tagline: 'PRUEBA QA: así se ve tu frase corta', categoriaNegocio: categoria, zonaEnvio: 'todo el país' }}
        slug="prueba-qa"
        nombre={nombre}
        sobreNosotros="PRUEBA QA. Somos un negocio familiar que atiende pedidos en línea y entrega en todo el país."
        tituloCatalogo={t('tienda.productosTotal', { total: productos.length })}
        productos={productos}
        agregados={{ 2: true }}
        onAgregar={() => {}}
      />
    </div>
  )
}

/** Plantillas y vista previa con un borrador local: se ve cómo reacciona la vista a cada plantilla, sin servidor. */
function Editor({ semilla }: { semilla: TemaPerfil }) {
  const { nombre, categoria, productos } = MUESTRAS[semilla.id]
  const [borrador, setBorrador] = useState<AparienciaTienda>({ ...APARIENCIA, temaId: semilla.id })
  return (
    <main className="mx-auto grid max-w-[1360px] gap-6 p-4 xl:grid-cols-[minmax(0,1fr)_520px] xl:items-start">
      <PlantillasTienda apariencia={borrador} categoria={categoria} onAplicar={setBorrador} />
      <VistaPreviaTienda
        apariencia={borrador}
        empresa={{ nombreComercial: nombre, tagline: 'PRUEBA QA: así se ve tu frase corta', categoriaNegocio: categoria, zonaEnvio: 'todo el país', descripcion: 'PRUEBA QA. Negocio familiar con entregas en todo el país.' }}
        nombre={nombre}
        productos={productosPrueba(semilla.id, Math.max(4, productos.length))}
      />
    </main>
  )
}

export default function Galeria() {
  const { t } = useTranslation()
  const editor = temaPorId(consulta.get('editor'))
  if (editor) return <Editor semilla={editor} />
  const elegido = temaPorId(consulta.get('tema'))
  if (elegido) return <Perfil tema={elegido} />
  return (
    <main className="grid grid-cols-2 gap-4 p-4 md:grid-cols-4 md:p-8">
      {TEMAS_PERFIL.map((tema) => (
        <a key={tema.id} href={`?tema=${tema.id}`} className="block overflow-hidden rounded-[14px] border border-hc-border bg-hc-surface">
          <MiniaturaTema
            tema={tema}
            apariencia={APARIENCIA}
            negocio={{
              nombre: MUESTRAS[tema.id].nombre,
              tagline: 'PRUEBA QA',
              categoria: MUESTRAS[tema.id].categoria,
              productos: productosPrueba(tema.id, 3).map((p) => ({ id: String(p.id), nombre: p.nombre, precio: formatPrice(p.precio), imagenUrl: p.imagenUrl })),
            }}
          />
          <p className="px-3 pt-3 text-sm font-semibold text-hc-text">{t(`aparienciaTienda.temas.${tema.id}.nombre`)}</p>
          <p className="px-3 pb-3 text-xs text-hc-muted">{t(`aparienciaTienda.temas.${tema.id}.para`)}</p>
        </a>
      ))}
    </main>
  )
}

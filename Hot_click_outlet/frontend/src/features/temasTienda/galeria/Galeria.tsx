import { useTranslation } from 'react-i18next'
import type { AparienciaTienda } from '@/services/aparienciaTienda'
import { formatPrice } from '@/utils/format'
import MiniaturaTema from '../MiniaturaTema'
import PerfilConTema from '../PerfilConTema'
import { TEMAS_PERFIL, temaPorId, type TemaPerfil } from '../temas'
import { MUESTRAS, fondoPrueba, productosPrueba } from './datosPrueba'

/**
 * Galería local (`/galeria-temas.html`, solo en `pnpm dev`).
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

export default function Galeria() {
  const { t } = useTranslation()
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

import { useTranslation } from 'react-i18next'
import FilaOpcion from '../ui/FilaOpcion'
import { RUTA_EMPRENDEDOR } from '../constants'
import useAuthStore from '@/store/authStore'
import MmGuiaToggle from '@/prototipo/compartido/MmGuiaToggle'
import EntradaPagina from '@/prototipo/compartido/motion/EntradaPagina'
import { ListaStagger, ItemListaStagger } from '@/prototipo/compartido/motion/ListaStagger'
import { useCerrarSesion } from '@/hooks/useCerrarSesion'
import { usePuedeRutaEmprendedor } from '../capacidadEmprendedor'
import { etiquetasActivo, temasTiendaActivo } from '@/config/featureFlags'
import { filasOpcionesEmprendedor } from '../opcionesFilasEmprendedor'

/**
 * Paso 7 Opciones (Figma 20:2).
 */
export default function OpcionesPage() {
  const { t } = useTranslation()
  const puedeRuta = usePuedeRutaEmprendedor()
  const cerrarSesionCompleta = useCerrarSesion()
  const userName = useAuthStore((s) => s.userName) ?? 'Tu cuenta'

  function cerrarSesion() {
    cerrarSesionCompleta()
  }

  return (
    <main className="flex flex-col gap-[22px] px-5 pt-8 md:max-w-[760px] md:px-16 md:py-12">
      <EntradaPagina className="flex flex-col gap-[22px]">
        <header>
          <h1 className="font-display text-[22px] font-bold text-hc-text md:text-[28px]">{t('admin.vendedor.opciones.titulo')}</h1>
          <p className="text-xs text-hc-muted">{t('admin.vendedor.opciones.subtitulo')}</p>
        </header>
        <div className="flex items-center gap-3 rounded-[14px] bg-hc-surface-2 p-3.5">
          <div className="flex size-11 items-center justify-center rounded-full bg-hc-primary-boton text-base font-bold text-white">
            {userName.slice(0, 1).toUpperCase()}
          </div>
          <div>
            <p className="text-sm font-medium">{userName}</p>
            <p className="text-[11px] text-hc-muted">Plan · Emprendedor</p>
          </div>
        </div>
        <MmGuiaToggle />
        <ListaStagger className="mt-2">
          {filasOpcionesEmprendedor({ etiquetas: etiquetasActivo(), apariencia: temasTiendaActivo() })
            .filter((item) => puedeRuta(item.to)).map((item) => (
            <ItemListaStagger key={item.to} className={item.soloMovil ? 'md:hidden' : undefined}>
              <FilaOpcion
                to={`${RUTA_EMPRENDEDOR}${item.to}`}
                etiqueta={item.clave ? t(item.clave) : item.etiqueta}
                dataMm={item.dataMm}
              />
            </ItemListaStagger>
          ))}
          <ItemListaStagger>
            <FilaOpcion etiqueta="Cerrar sesión" peligro onClick={cerrarSesion} />
          </ItemListaStagger>
        </ListaStagger>
      </EntradaPagina>
    </main>
  )
}

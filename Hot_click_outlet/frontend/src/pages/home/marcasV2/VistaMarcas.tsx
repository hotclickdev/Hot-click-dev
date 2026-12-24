import TarjetaInstalarApp from '@/components/comprador/instalar/TarjetaInstalarApp'
import HomeSeo from '@/pages/home/HomeSeo'
import FranjaConfianza from '../compra/FranjaConfianza'
import SeguiDondeLoDejaste from '../compra/SeguiDondeLoDejaste'
import { useDatosInicio } from '../compra/useDatosInicio'
import CategoriasInicio from '../inicio/CategoriasInicio'
import NegociosInicio from '../inicio/NegociosInicio'
import PresupuestoYOfertas from '../inicio/PresupuestoYOfertas'
import SeccionOcasiones from '../inicio/SeccionOcasiones'
import { MARGEN } from '../inicio/margen'
import BloqueAsistente from './BloqueAsistente'

/**
 * Pestaña Marcas, la entrada del sitio. Orden aprobado por el dueño (23 dic 2026): negocios, categorías, ocasiones,
 * presupuesto con ofertas, «Seguí donde lo dejaste», asistente y confianza. Cada sección lleva como máximo una fila de
 * productos. Colecciones, el buscador de tiendas y el mapa están en Explorar (`BloqueTiendas`).
 */
export default function VistaMarcas() {
  const { destacadosQuery } = useDatosInicio()
  return (
    <div className="bg-hc-n-50">
      <HomeSeo destacados={destacadosQuery.data ?? []} />
      <div className={`flex flex-col gap-7 py-5 lg:gap-10 lg:py-8 ${MARGEN}`}>
        <NegociosInicio />
        <CategoriasInicio />
        <SeccionOcasiones />
        <PresupuestoYOfertas />
        <SeguiDondeLoDejaste enColumna />
        <BloqueAsistente />
      </div>
      <FranjaConfianza />
      <TarjetaInstalarApp />
    </div>
  )
}

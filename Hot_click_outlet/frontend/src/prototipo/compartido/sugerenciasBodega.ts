import { unwrapEmpresa } from '@/pages/admin/mi-empresa/miEmpresaHelpers'
import { empresaService } from '@/services/empresaService'
import { cargarBodegasVendedor } from './bodegasVendedorApi'
import { telefonoSugeridoBodega, type SugerenciasBodega } from './nuevaBodegaHelpers'

async function telefonoDelNegocio(): Promise<string> {
  const { data } = await empresaService.getPerfil()
  const empresa = unwrapEmpresa(data)
  return telefonoSugeridoBodega(empresa?.numeroWhatsapp ?? empresa?.telefonoEmpresa)
}

/** Datos que ya conocemos del negocio para no volver a pedirlos. Si algo falla, el campo queda vacío. */
export async function cargarSugerenciasBodega(): Promise<SugerenciasBodega> {
  const [telefono, bodegas] = await Promise.allSettled([telefonoDelNegocio(), cargarBodegasVendedor()])
  return {
    telefono: telefono.status === 'fulfilled' ? telefono.value : '',
    esPrimera: bodegas.status === 'fulfilled' && bodegas.value.length === 0,
    nombres: bodegas.status === 'fulfilled' ? bodegas.value.map((b) => b.nombre) : [],
  }
}

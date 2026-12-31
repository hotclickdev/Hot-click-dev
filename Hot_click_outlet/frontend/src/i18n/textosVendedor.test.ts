import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { describe, expect, it } from 'vitest'
import i18n from '@/i18n'

/** H-85 parte 2: textos del vendedor / panel de negocio que estaban escritos fijos en español. */
describe('textos del vendedor en en/pt', () => {
  const casos: Array<[string, string, string]> = [
    ['admin.avisos.pendienteTitulo', 'Your business is pending approval', 'Seu negócio está pendente de aprovação'],
    ['admin.escaner.titulo', 'Scan with camera', 'Escanear com a câmera'],
    ['admin.crm.comprasVacio', 'No purchases yet.', 'Ainda não há compras.'],
    ['admin.encargos.queHacer', 'What do you want to do?', 'O que você quer fazer?'],
    ['admin.recoleccion.marcarBodega', 'Select the pickup warehouse', 'Selecione o depósito da coleta'],
    ['pos.venta.sinProductosCategoria', 'No products in this category', 'Nenhum produto nesta categoria'],
    ['register.negocio.hacerDespues', 'Do this later', 'Fazer isso depois'],
    ['register.invitacion.titulo', 'Team invitation', 'Convite para a equipe'],
    ['admin.vendedor.reportes.masVendidos', 'Best sellers', 'Mais vendidos'],
    ['admin.vendedor.barra.menu', 'Main menu', 'Menu principal'],
    ['admin.vendedor.bodegas.titulo', 'My warehouses', 'Meus depósitos'],
    ['admin.vendedor.bodegas.marcarMapa', 'Mark on the map', 'Marcar no mapa'],
  ]

  it.each(casos)('%s existe en en y pt', (clave, en, pt) => {
    expect(i18n.exists(clave, { lng: 'en' })).toBe(true)
    expect(i18n.exists(clave, { lng: 'pt' })).toBe(true)
    expect(i18n.t(clave, { lng: 'en' })).toBe(en)
    expect(i18n.t(clave, { lng: 'pt' })).toBe(pt)
  })

  const fuentes: Array<[string, string]> = [
    ['features/crm/CrmCompras.tsx', 'Todavía no hay compras.'],
    ['features/recoleccion/PickupRecoleccion.tsx', 'Marcá la bodega de la recolección'],
    ['components/inventario/BarcodeCameraScan.tsx', 'Escanear con cámara'],
    ['features/encargos/EncargoRespuestaPasos.tsx', '¿Qué querés hacer?'],
    ['app/VendedorAvisos.tsx', 'Tu negocio está pendiente de aprobación'],
    ['components/pos/productSearch/ProductGrid.tsx', 'Sin productos en esta categoría'],
    ['prototipo/compartido/SellerBottomNav.tsx', 'Menú Principal\''],
    ['prototipo/compartido/BodegasPage.tsx', 'Dónde guardás tu inventario'],
    ['prototipo/compartido/BodegasListaVista.tsx', '+ Nueva bodega'],
    ['prototipo/compartido/PinBodegaLista.tsx', 'Marcar en el mapa\''],
  ]

  it.each(fuentes)('%s ya no tiene el texto fijo en español', (archivo, texto) => {
    const codigo = readFileSync(resolve(__dirname, '..', archivo), 'utf8')
    expect(codigo).not.toContain(texto)
  })
})

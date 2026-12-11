import { describe, expect, it } from 'vitest'
import { mapApiPlanToUi, mostrarTrialEmprendedor, textoTrialEmprendedor } from './planesPageHelpers'

// Valores de V298 tal como los publica GET /api/billing/planes.
const EMPRENDEDOR = { id: 1, nombre: 'EMPRENDEDOR', precioMensual: 0, comisionPorcentaje: 9, maxProductos: 5, maxBodegas: 1, maxUsuarios: 1, maxCajas: 1, maxCreditosAi: 0, tieneCrm: false, tieneCompras: false }
const PYME = { id: 2, nombre: 'PYME', precioMensual: 12900, comisionPorcentaje: 7.5, maxProductos: 15, maxBodegas: 1, maxUsuarios: 2, maxCajas: 2, maxCreditosAi: 10, tieneCrm: false, tieneCompras: true }
const PLUS = { id: 3, nombre: 'NEGOCIO_PLUS', precioMensual: 28900, comisionPorcentaje: 6, maxProductos: -1, maxBodegas: -1, maxUsuarios: -1, maxCajas: -1, maxCreditosAi: -1, tieneCrm: true, tieneCompras: true }

describe('Tu Plan muestra equipo, cajas POS, créditos de IA y CRM (P1-4, P1-6)', () => {
  it('Emprendedor: una sola persona, 1 caja, sin IA, sin CRM y sin compras', () => {
    const emp = mapApiPlanToUi(EMPRENDEDOR)
    expect(emp.beneficios).toEqual(expect.arrayContaining([
      'Hasta 5 productos publicados', 'Solo vos (1 persona, sin equipo)', '1 caja POS', '1 bodega', 'Reportes básicos',
    ]))
    expect(emp.noIncluye).toEqual(['Sin Hot IA', 'Sin órdenes de compra', 'Sin CRM'])
    expect(emp.beneficios.join(' ')).not.toMatch(/varios usuarios|Equipo de hasta|CRM de clientes/)
  })

  it('PyME: equipo de 2 personas (no «varios usuarios»), 2 cajas, 10 créditos de IA y compras', () => {
    const pyme = mapApiPlanToUi(PYME)
    expect(pyme.beneficios).toEqual(expect.arrayContaining([
      'Hasta 15 productos publicados', 'Equipo de hasta 2 personas', '2 cajas POS', '1 bodega',
      'Hot IA: 10 créditos al mes (1 crédito = 1 pregunta)', 'Órdenes de compra a proveedores', 'Reportes avanzados',
    ]))
    expect(pyme.noIncluye).toEqual(['Sin CRM'])
    expect(pyme.beneficios.join(' ')).not.toMatch(/varios usuarios/)
  })

  it('Negocio Plus: todo sin tope y con CRM', () => {
    const plus = mapApiPlanToUi(PLUS)
    expect(plus.beneficios).toEqual(expect.arrayContaining([
      'Productos ilimitados', 'Equipo sin límite de personas', 'Cajas POS sin límite', 'Bodegas sin límite',
      'Hot IA sin límite', 'CRM de clientes', 'Órdenes de compra a proveedores',
    ]))
    expect(plus.noIncluye).toEqual([])
  })

  it('si el API no manda un dato (plan viejo en caché), no inventa la línea', () => {
    const sinDatos = mapApiPlanToUi({ id: 9, nombre: 'PYME', precioMensual: 12900 })
    expect(sinDatos.beneficios.join(' ')).not.toMatch(/persona|caja|Hot IA|CRM|compra/)
    expect(sinDatos.noIncluye).toEqual([])
  })

  it('un crédito de IA se dice en singular y 0 cajas se marca como no incluido', () => {
    const raro = mapApiPlanToUi({ id: 9, nombre: 'PYME', precioMensual: 0, maxCreditosAi: 1, maxCajas: 0 })
    expect(raro.beneficios).toContain('Hot IA: 1 crédito al mes (1 crédito = 1 pregunta)')
    expect(raro.noIncluye).toContain('Sin caja POS')
  })
})

describe('Trial de Emprendedor en Tu Plan (P1-4)', () => {
  const cupo = { limite: 70, cuposGratisDisponibles: 12, periodoGratis: '2 meses', diasGratisConCupo: 60, diasGratisSinCupo: 30 }

  it('con cupos dice «2 meses gratis para los primeros 70»', () => {
    expect(textoTrialEmprendedor(cupo)).toBe('2 meses gratis para los primeros 70')
  })

  it('sin periodoGratis usa los días del servidor', () => {
    expect(textoTrialEmprendedor({ ...cupo, periodoGratis: null })).toBe('2 meses gratis para los primeros 70')
    expect(textoTrialEmprendedor({ ...cupo, periodoGratis: null, diasGratisConCupo: 45 })).toBe('45 días gratis para los primeros 70')
  })

  it('con los cupos agotados anuncia solo el primer mes y lo aclara', () => {
    expect(textoTrialEmprendedor({ ...cupo, cuposGratisDisponibles: 0 }))
      .toBe('Primer mes gratis. Los 70 cupos de 2 meses gratis ya se ocuparon.')
  })

  it('sin datos del servidor no escribe nada', () => {
    expect(textoTrialEmprendedor(null)).toBeNull()
    expect(textoTrialEmprendedor({ ...cupo, limite: 0 })).toBeNull()
    expect(textoTrialEmprendedor({ ...cupo, periodoGratis: null, diasGratisConCupo: undefined })).toBeNull()
  })

  it('solo se anuncia a un Emprendedor en trial o esperando cupo', () => {
    expect(mostrarTrialEmprendedor('EMPRENDEDOR', 'PENDIENTE_CUPO')).toBe(true)
    expect(mostrarTrialEmprendedor('EMPRENDEDOR', 'TRIAL')).toBe(true)
    expect(mostrarTrialEmprendedor('EMPRENDEDOR', 'ACTIVO')).toBe(false)
    expect(mostrarTrialEmprendedor('PYME', 'TRIAL')).toBe(false)
    expect(mostrarTrialEmprendedor('EMPRENDEDOR', undefined)).toBe(false)
  })
})

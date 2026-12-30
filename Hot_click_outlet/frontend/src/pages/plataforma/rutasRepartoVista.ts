/**
 * Lógica pura de Rutas de reparto: qué «vacíos» mostrar según cada carga, si se puede
 * crear una ruta (hay que saber qué pedidos ya van en una) y el intento de copiar el enlace.
 */
export type Cargas = { pedidos: boolean; rutas: boolean }

export type Vacios = { sinPedidos: boolean; sinRutas: boolean }

/** Cada «vacío» solo si su carga terminó bien: una carga caída no significa que no haya nada. */
export function sonVacios(cargas: Cargas, hayPedidos: boolean, hayRutas: boolean): Vacios {
  return {
    sinPedidos: cargas.pedidos && !hayPedidos,
    sinRutas: cargas.rutas && !hayRutas,
  }
}

/** Mientras falten las rutas no se sabe qué pedidos ya van en una: no se puede crear. */
export function sePuedeCrear(cargas: Cargas): boolean {
  return cargas.rutas
}

export type ResultadoCopiar = 'ok' | 'fallo'

/** Copia el enlace; sin portapapeles o con rechazo queda «fallo» para pedir seleccionarlo a mano. */
export function intentarCopiar(url: string, portapapeles?: Clipboard): Promise<ResultadoCopiar> {
  if (!portapapeles) return Promise.resolve('fallo')
  return portapapeles.writeText(url)
    .then((): ResultadoCopiar => 'ok')
    .catch((): ResultadoCopiar => 'fallo')
}

/** Texto de la confirmación para revocar: usa el nombre del repartidor y lo que verá al abrir el enlace. */
export function confirmacionRevocar(nombre: string, t: (clave: string) => string) {
  return {
    titulo: t('rutasRepartoAdmin.revocar'),
    texto: `${nombre} — ${t('repartidorRuta.invalido')}`,
    cta: t('rutasRepartoAdmin.revocar'),
  }
}

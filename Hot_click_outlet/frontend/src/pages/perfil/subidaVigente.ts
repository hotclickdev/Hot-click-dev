export type SubidaVigente = {
  iniciar: () => number
  invalidar: () => void
  esVigente: (turno: number) => boolean
}

export function crearSubidaVigente(): SubidaVigente {
  let turno = 0
  return {
    iniciar: () => {
      turno += 1
      return turno
    },
    invalidar: () => {
      turno += 1
    },
    esVigente: (t: number) => t === turno,
  }
}

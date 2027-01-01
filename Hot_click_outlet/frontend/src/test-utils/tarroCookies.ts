/** `document` mínimo para pruebas en entorno node: guarda valor y atributos de cada cookie escrita. */
export function tarroCookies() {
  const jar = new Map<string, string>()
  const attrs = new Map<string, string>()
  return {
    jar,
    attrs,
    get cookie() { return [...jar].map(([k, v]) => `${k}=${v}`).join('; ') },
    set cookie(linea: string) {
      const [par, ...resto] = linea.split(';')
      const i = par.indexOf('=')
      const nombre = par.slice(0, i).trim()
      if (resto.some((a) => /^\s*(?:max-age=0\s*$|expires=Thu, 01 Jan 1970)/i.test(a))) jar.delete(nombre)
      else jar.set(nombre, par.slice(i + 1))
      attrs.set(nombre, resto.map((a) => a.trim().toLowerCase()).join('; '))
    },
  }
}

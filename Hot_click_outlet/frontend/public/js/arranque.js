/* Precarga los archivos de la página de entrada junto con el JS inicial (LCP, N-014). La lista la anota el build en
   #hc-precarga (ver precargaRutas.ts). Archivo externo para cumplir la CSP (script-src sin unsafe-inline). */
(function () {
  function clave(ruta) {
    if (ruta === '/') return 'inicio'
    if (/^\/productos\/[^/]+\/?$/.test(ruta)) return 'producto'
    if (/^\/tienda\/[^/]+\/producto\//.test(ruta)) return 'tiendaProducto'
    if (/^\/tienda\/[^/]+\/?$/.test(ruta)) return 'tienda'
    return null
  }
  try {
    var datos = document.getElementById('hc-precarga')
    var ruta = clave(location.pathname)
    if (!datos || !ruta) return
    var lista = JSON.parse(datos.textContent)
    lista.r[ruta].forEach(function (i) {
      var enlace = document.createElement('link')
      enlace.rel = 'modulepreload'
      enlace.crossOrigin = ''
      enlace.href = lista.a[i]
      document.head.appendChild(enlace)
    })
  } catch { /* Sin precarga la página carga igual, solo más despacio. */ }
})()

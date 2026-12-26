import type { Producto } from '@/types/producto'

/** Negocios inventados para la galería local. Todo es dato de prueba. */
type Muestra = { nombre: string; categoria: string; productos: ReadonlyArray<readonly [dibujo: string, nombre: string, precio: number]> }

export const MUESTRAS: Record<string, Muestra> = {
  cafeteria: { nombre: 'Café La Loma', categoria: 'Cafetería', productos: [['☕', 'Café tostado medio 340 g', 5200], ['🫘', 'Grano entero de altura', 6100], ['🍪', 'Galletas de avena', 2400]] },
  panaderia: { nombre: 'Pan de Abuela', categoria: 'Panadería', productos: [['🥖', 'Baguette de masa madre', 1800], ['🥐', 'Croissant de mantequilla', 1200], ['🍰', 'Queque de zanahoria', 9500]] },
  pasarela: { nombre: 'Atelier Norte', categoria: 'Ropa', productos: [['👗', 'Vestido midi de lino', 38000], ['🧥', 'Abrigo recto', 54000], ['👠', 'Tacón de cuero', 42000]] },
  calle: { nombre: 'Bloque 27', categoria: 'Ropa urbana', productos: [['👟', 'Tenis altos edición 27', 45000], ['🧢', 'Gorra bordada', 9500], ['👕', 'Camiseta oversize', 12500]] },
  circuito: { nombre: 'NodoTec', categoria: 'Tecnología', productos: [['🎧', 'Audífonos inalámbricos', 24900], ['⌨️', 'Teclado mecánico 75 %', 41000], ['🔋', 'Batería portátil 20 000 mAh', 15900]] },
  cancha: { nombre: 'Club Remate', categoria: 'Deportes', productos: [['⚽', 'Balón número 5', 14500], ['🏐', 'Balón de voleibol', 13200], ['🥊', 'Guantes de entrenamiento', 28000]] },
  telar: { nombre: 'Manos de Barro', categoria: 'Artesanía', productos: [['🏺', 'Vasija pintada a mano', 18500], ['🧺', 'Canasta tejida', 12000], ['🧣', 'Chal de telar', 21000]] },
  tocador: { nombre: 'Rosa Polvo', categoria: 'Belleza', productos: [['💄', 'Labial mate', 6900], ['🧴', 'Crema hidratante', 9800], ['💅', 'Esmalte de larga duración', 3500]] },
  patitas: { nombre: 'Huella Feliz', categoria: 'Mascotas', productos: [['🦴', 'Hueso masticable', 2900], ['🐟', 'Snack de pescado para gato', 3400], ['🎾', 'Pelota resistente', 4200]] },
  joyero: { nombre: 'Aurelia', categoria: 'Joyería', productos: [['💍', 'Anillo solitario', 185000], ['⌚', 'Reloj clásico', 142000], ['📿', 'Collar de cuentas', 38000]] },
  combo: { nombre: 'Doble Queso', categoria: 'Comida rápida', productos: [['🍔', 'Hamburguesa doble', 4500], ['🍟', 'Papas grandes', 1900], ['🌭', 'Perro caliente', 2200]] },
  estante: { nombre: 'La Página Doblada', categoria: 'Librería', productos: [['📕', 'Novela de aventuras', 9900], ['📗', 'Cuentos para leer juntos', 7500], ['📘', 'Atlas ilustrado', 16500]] },
  taller: { nombre: 'Ferretería El Tornillo', categoria: 'Ferretería', productos: [['🔧', 'Llave ajustable de 10 pulgadas', 8900], ['🔨', 'Martillo de uña', 7200], ['🪛', 'Juego de destornilladores', 11500]] },
  invernadero: { nombre: 'Flor de Mayo', categoria: 'Floristería', productos: [['💐', 'Ramo de temporada', 16000], ['🌵', 'Cactus en maceta', 4500], ['🌻', 'Girasoles, media docena', 9800]] },
  juguetes: { nombre: 'Trompo y Yoyo', categoria: 'Juguetería', productos: [['🧸', 'Oso de peluche', 12900], ['🪁', 'Cometa de colores', 6500], ['🧩', 'Rompecabezas de 100 piezas', 7900]] },
  soda: { nombre: 'Soda Doña Tere', categoria: 'Restaurante', productos: [['🍛', 'Casado con pollo', 3900], ['🍲', 'Olla de carne', 4800], ['🥤', 'Fresco natural', 1200]] },
  heladeria: { nombre: 'Copo Rosa', categoria: 'Heladería', productos: [['🍦', 'Cono de vainilla', 1500], ['🍨', 'Copa de tres sabores', 3200], ['🍭', 'Paleta de fresa', 900]] },
  cava: { nombre: 'Barrica 12', categoria: 'Vinos y licores', productos: [['🍷', 'Tinto reserva', 14500], ['🍺', 'Cerveza artesanal, seis unidades', 9900], ['🥃', 'Ron añejo', 21000]] },
  feria: { nombre: 'Finca Verde', categoria: 'Productos del campo', productos: [['🥑', 'Aguacate, 1 kg', 2800], ['🍅', 'Tomate, 1 kg', 1400], ['🥕', 'Zanahoria, 1 kg', 900]] },
  sala: { nombre: 'Casa Clara', categoria: 'Muebles', productos: [['🛋️', 'Sofá de dos plazas', 285000], ['🪑', 'Silla de comedor', 46000], ['🪴', 'Maceta de piso', 18500]] },
  nube: { nombre: 'Pasitos', categoria: 'Bebés', productos: [['🍼', 'Biberón anticólicos', 7900], ['🧦', 'Medias suaves, tres pares', 4500], ['🐘', 'Elefante de apego', 9900]] },
  vinilo: { nombre: 'Lado B', categoria: 'Música', productos: [['🎸', 'Guitarra acústica', 98000], ['💿', 'Disco de colección', 17500], ['🥁', 'Tambor de mano', 34000]] },
  galeria: { nombre: 'Sala Blanca', categoria: 'Arte', productos: [['🖼️', 'Paisaje, impresión numerada', 45000], ['🎨', 'Abstracto en acrílico', 120000], ['📷', 'Fotografía en gran formato', 68000]] },
  motor: { nombre: 'Repuestos Pistón', categoria: 'Repuestos', productos: [['🛞', 'Llanta aro 15', 42000], ['🔩', 'Juego de pernos', 5600], ['🏍️', 'Funda para moto', 13900]] },
  cuaderno: { nombre: 'Tinta y Papel', categoria: 'Papelería', productos: [['📓', 'Cuaderno rayado', 2300], ['✏️', 'Lápices, doce unidades', 3100], ['📐', 'Juego de geometría', 2700]] },
  sendero: { nombre: 'Ruta Alta', categoria: 'Turismo', productos: [['🏕️', 'Noche de campamento', 32000], ['🥾', 'Caminata guiada', 18000], ['🎒', 'Mochila de 40 litros', 39000]] },
  fiesta: { nombre: 'Piñata Club', categoria: 'Eventos', productos: [['🎁', 'Caja de regalo sorpresa', 11500], ['🎈', 'Globos, veinte unidades', 4800], ['🎂', 'Decoración de mesa', 8900]] },
  calma: { nombre: 'Botica Serena', categoria: 'Bienestar', productos: [['🌿', 'Infusión relajante', 3900], ['🧼', 'Jabón de avena', 2500], ['🕯️', 'Vela de lavanda', 6800]] },
}

/** «Foto» de producto dibujada: un emoji sobre un fondo liso. */
function foto(dibujo: string, tono: number): string {
  const svg = `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 400 400"><rect width="400" height="400" fill="hsl(${tono} 38% 84%)"/><ellipse cx="200" cy="318" rx="110" ry="16" fill="hsl(${tono} 30% 68%)"/><text x="200" y="285" font-size="190" text-anchor="middle">${dibujo}</text></svg>`
  return `data:image/svg+xml,${encodeURIComponent(svg)}`
}

export function productosPrueba(id: string, cantidad: number): Producto[] {
  const { productos } = MUESTRAS[id]
  return Array.from({ length: cantidad }, (_, i) => {
    const [dibujo, nombre, precio] = productos[i % productos.length]
    return { id: i + 1, nombre, precio, precioVenta: precio, stock: 10, imagenUrl: foto(dibujo, (i * 67 + id.length * 40) % 360) } as Producto
  })
}

/** Foto inventada, con zonas muy claras y muy oscuras, para probar el velo del fondo. */
export function fondoPrueba(): string {
  const lienzo = document.createElement('canvas')
  lienzo.width = 900
  lienzo.height = 900
  const c = lienzo.getContext('2d')
  if (!c) return ''
  const cielo = c.createLinearGradient(0, 0, 0, 900)
  cielo.addColorStop(0, '#ffffff')
  cielo.addColorStop(0.5, '#ff8a3d')
  cielo.addColorStop(1, '#000000')
  c.fillStyle = cielo
  c.fillRect(0, 0, 900, 900)
  ;['#0b3d2e', '#ffffff', '#0a0a0a', '#ffd21f', '#1747a8'].forEach((color, i) => {
    c.fillStyle = color
    c.beginPath()
    c.arc(120 + i * 170, 300 + (i % 2) * 320, 110, 0, Math.PI * 2)
    c.fill()
  })
  return lienzo.toDataURL('image/png')
}

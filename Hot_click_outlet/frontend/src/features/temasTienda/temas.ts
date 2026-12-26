import type { ClavePatron } from './patrones'

/** Forma del encabezado de la tienda. Cada una es una composición distinta en `temasTienda.css`. */
export type EstiloPortada =
  | 'sello' | 'toldo' | 'editorial' | 'cartel' | 'terminal' | 'diagonal' | 'banda' | 'arco' | 'flotante' | 'pantalla'
  | 'promo' | 'lateral' | 'placa' | 'centrado' | 'carta' | 'ondas' | 'minimalista' | 'disco' | 'cuaderno'

export type EstiloTarjeta =
  | 'clasica' | 'polaroid' | 'desnuda' | 'bloque' | 'ficha' | 'etiqueta' | 'arco' | 'circular' | 'lomo' | 'fila' | 'carta' | 'marco'

export type EstiloRejilla = 'regular' | 'amplia' | 'compacta' | 'destacada' | 'escalonada' | 'lista'

export type Fuente = 'sora' | 'public' | 'mono'

export type Paleta = {
  /** Fondo de la página. */
  bg: string
  /** Fondo de tarjetas, buscador y chips. */
  sup: string
  borde: string
  texto: string
  sub: string
  /** Chips activos, etiquetas de precio y botón agregar. */
  acento: string
  /** Color del encabezado; su texto se calcula para que siempre se lea. */
  portada: string
}

export type TemaPerfil = {
  id: string
  portada: EstiloPortada
  tarjeta: EstiloTarjeta
  rejilla: EstiloRejilla
  patron: ClavePatron
  /** Si la textura también va, muy suave, detrás del catálogo. */
  patronEnPagina: boolean
  titulo: { fuente: Fuente; peso: number; mayusculas: boolean; espaciado: string; cursiva?: boolean }
  texto: Fuente
  radio: string
  sombra: string
  claro: Paleta
  oscuro: Paleta
}

const p = (bg: string, sup: string, borde: string, texto: string, sub: string, acento: string, portada: string): Paleta =>
  ({ bg, sup, borde, texto, sub, acento, portada })

const SIN_SOMBRA = 'none'
const SUAVE = '0 6px 20px rgba(0,0,0,.10)'

/** Temas de perfil. El backend guarda solo el `id`; un id desconocido se trata como «sin tema». */
export const TEMAS_PERFIL: readonly TemaPerfil[] = [
  {
    id: 'cafeteria', portada: 'sello', tarjeta: 'clasica', rejilla: 'regular', patron: 'granos', patronEnPagina: true,
    titulo: { fuente: 'sora', peso: 700, mayusculas: false, espaciado: '-.01em' }, texto: 'public', radio: '16px', sombra: SIN_SOMBRA,
    claro: p('#F4EADD', '#FFFAF3', '#DCC7AE', '#2E1C10', '#6A4E3A', '#8A4B1F', '#3B2417'),
    oscuro: p('#19110C', '#261A13', '#463326', '#F6E9DB', '#CBB39E', '#D9A066', '#3B2417'),
  },
  {
    id: 'panaderia', portada: 'toldo', tarjeta: 'polaroid', rejilla: 'regular', patron: 'toldo', patronEnPagina: false,
    titulo: { fuente: 'sora', peso: 800, mayusculas: false, espaciado: '-.02em' }, texto: 'public', radio: '10px', sombra: SUAVE,
    claro: p('#FFF6E6', '#FFFFFF', '#EED6AE', '#40250F', '#765334', '#B4470F', '#F2B84B'),
    oscuro: p('#1F160C', '#2C2013', '#4F3A20', '#FFF0D9', '#D8BC95', '#F2B84B', '#7A3F10'),
  },
  {
    id: 'pasarela', portada: 'editorial', tarjeta: 'desnuda', rejilla: 'amplia', patron: 'hilo', patronEnPagina: false,
    titulo: { fuente: 'sora', peso: 600, mayusculas: true, espaciado: '.06em' }, texto: 'public', radio: '0px', sombra: SIN_SOMBRA,
    claro: p('#FFFFFF', '#FFFFFF', '#111111', '#111111', '#555555', '#111111', '#FFFFFF'),
    oscuro: p('#0B0B0B', '#0B0B0B', '#EDEDED', '#F5F5F5', '#B0B0B0', '#F5F5F5', '#0B0B0B'),
  },
  {
    id: 'calle', portada: 'cartel', tarjeta: 'bloque', rejilla: 'destacada', patron: 'ladrillo', patronEnPagina: true,
    titulo: { fuente: 'sora', peso: 800, mayusculas: true, espaciado: '-.05em' }, texto: 'mono', radio: '0px', sombra: '6px 6px 0 var(--tt-texto)',
    claro: p('#E9E6DF', '#FFFFFF', '#141414', '#141414', '#4A4A46', '#C2F03A', '#C2F03A'),
    oscuro: p('#121212', '#1E1E1E', '#F2F2F2', '#F2F2F2', '#BDBDB8', '#C2F03A', '#C2F03A'),
  },
  {
    id: 'circuito', portada: 'terminal', tarjeta: 'ficha', rejilla: 'compacta', patron: 'circuito', patronEnPagina: true,
    titulo: { fuente: 'mono', peso: 500, mayusculas: false, espaciado: '-.03em' }, texto: 'mono', radio: '6px', sombra: SIN_SOMBRA,
    claro: p('#EAF1F6', '#FFFFFF', '#B5C8D6', '#0B1F2E', '#46606F', '#006B8F', '#0A1A26'),
    oscuro: p('#060D14', '#0D1923', '#1F3A4C', '#DDF3FF', '#93B2C4', '#2BD4F5', '#0A1A26'),
  },
  {
    id: 'cancha', portada: 'diagonal', tarjeta: 'etiqueta', rejilla: 'regular', patron: 'velocidad', patronEnPagina: false,
    titulo: { fuente: 'sora', peso: 800, mayusculas: true, espaciado: '-.03em', cursiva: true }, texto: 'public', radio: '4px', sombra: SIN_SOMBRA,
    claro: p('#F2F4F7', '#FFFFFF', '#CDD4DE', '#0C1524', '#4B5870', '#D43900', '#0F2F8C'),
    oscuro: p('#0A0F1A', '#141C2C', '#2B3852', '#F1F5FF', '#A9B6CF', '#FF7A3D', '#0F2F8C'),
  },
  {
    id: 'telar', portada: 'banda', tarjeta: 'polaroid', rejilla: 'escalonada', patron: 'telar', patronEnPagina: false,
    titulo: { fuente: 'public', peso: 700, mayusculas: false, espaciado: '0' }, texto: 'public', radio: '2px', sombra: '0 3px 0 var(--tt-borde)',
    claro: p('#F1E7D6', '#FBF6EC', '#C9AF87', '#33210F', '#69503A', '#9B2C1F', '#9B2C1F'),
    oscuro: p('#1B130D', '#291E15', '#5B442D', '#F7EAD6', '#CFB797', '#F0907F', '#7D2318'),
  },
  {
    id: 'tocador', portada: 'arco', tarjeta: 'arco', rejilla: 'regular', patron: 'arcos', patronEnPagina: false,
    titulo: { fuente: 'public', peso: 400, mayusculas: false, espaciado: '-.02em', cursiva: true }, texto: 'public', radio: '20px', sombra: SIN_SOMBRA,
    claro: p('#FCF1F0', '#FFFFFF', '#EFD3D1', '#40202A', '#7A4F5A', '#A83A5B', '#F3CFCB'),
    oscuro: p('#1D1216', '#2A1B21', '#4C323B', '#FBE9EC', '#D6B3BC', '#F29AB2', '#5A2A3A'),
  },
  {
    id: 'patitas', portada: 'flotante', tarjeta: 'circular', rejilla: 'regular', patron: 'huellas', patronEnPagina: true,
    titulo: { fuente: 'sora', peso: 800, mayusculas: false, espaciado: '-.02em' }, texto: 'public', radio: '28px', sombra: SUAVE,
    claro: p('#E6F5F1', '#FFFFFF', '#BFE0D8', '#0F332D', '#3F645D', '#0B7566', '#FFC94D'),
    oscuro: p('#0B1D1A', '#142B27', '#28504A', '#E3F7F2', '#A3C9C1', '#FFC94D', '#0E5A4F'),
  },
  {
    id: 'joyero', portada: 'pantalla', tarjeta: 'desnuda', rejilla: 'escalonada', patron: 'facetas', patronEnPagina: false,
    titulo: { fuente: 'public', peso: 400, mayusculas: true, espaciado: '.28em' }, texto: 'public', radio: '0px', sombra: SIN_SOMBRA,
    claro: p('#F5F3EE', '#FFFFFF', '#D9D1BF', '#1C1A16', '#5F594C', '#7A5C16', '#10231D'),
    oscuro: p('#0B1512', '#11201B', '#2C443B', '#F3EFE3', '#BDB69F', '#D8B75E', '#10231D'),
  },
  {
    id: 'combo', portada: 'promo', tarjeta: 'etiqueta', rejilla: 'compacta', patron: 'rayos', patronEnPagina: false,
    titulo: { fuente: 'sora', peso: 800, mayusculas: true, espaciado: '-.04em' }, texto: 'public', radio: '18px', sombra: '0 5px 0 var(--tt-borde)',
    claro: p('#FFF3D1', '#FFFFFF', '#F0C44C', '#3A0D05', '#74402F', '#C81E12', '#C81E12'),
    oscuro: p('#210A06', '#31120C', '#6A2A1C', '#FFEFD0', '#E3B9A2', '#FFC72C', '#B01A10'),
  },
  {
    id: 'estante', portada: 'lateral', tarjeta: 'lomo', rejilla: 'compacta', patron: 'lomos', patronEnPagina: false,
    titulo: { fuente: 'public', peso: 600, mayusculas: false, espaciado: '-.01em' }, texto: 'public', radio: '3px', sombra: '3px 4px 8px rgba(0,0,0,.18)',
    claro: p('#F3EFE6', '#FFFDF8', '#D3C8B2', '#22261F', '#5B5C4E', '#2F5D46', '#24473A'),
    oscuro: p('#141713', '#1F241E', '#3C4438', '#F0EDE0', '#BDBCA8', '#8CC9A5', '#24473A'),
  },
  {
    id: 'taller', portada: 'placa', tarjeta: 'fila', rejilla: 'lista', patron: 'placa', patronEnPagina: false,
    titulo: { fuente: 'sora', peso: 800, mayusculas: true, espaciado: '0' }, texto: 'mono', radio: '4px', sombra: SIN_SOMBRA,
    claro: p('#E4E6E8', '#FFFFFF', '#A9B0B7', '#1B1F23', '#4B535B', '#8A4B00', '#FFB800'),
    oscuro: p('#15181B', '#20252A', '#434C55', '#F0F2F4', '#B4BDC6', '#FFB800', '#FFB800'),
  },
  {
    id: 'invernadero', portada: 'centrado', tarjeta: 'arco', rejilla: 'amplia', patron: 'petalos', patronEnPagina: true,
    titulo: { fuente: 'public', peso: 500, mayusculas: false, espaciado: '-.03em' }, texto: 'public', radio: '24px', sombra: SIN_SOMBRA,
    claro: p('#F0F5EA', '#FFFFFF', '#CBDCBB', '#1E3320', '#4C6549', '#A33672', '#DCE9CC'),
    oscuro: p('#101A11', '#1A281B', '#34492F', '#EAF5E2', '#B3CBA9', '#F29CCB', '#27422A'),
  },
  {
    id: 'juguetes', portada: 'flotante', tarjeta: 'bloque', rejilla: 'regular', patron: 'bloques', patronEnPagina: false,
    titulo: { fuente: 'sora', peso: 800, mayusculas: false, espaciado: '-.04em' }, texto: 'public', radio: '22px', sombra: '0 7px 0 var(--tt-borde)',
    claro: p('#EAF4FF', '#FFFFFF', '#1A2B6B', '#14204F', '#46517E', '#D42A6B', '#FFD21F'),
    oscuro: p('#0E1433', '#1A2250', '#6E83E8', '#F0F3FF', '#B7C1F0', '#FFD21F', '#3B2FB5'),
  },
  {
    id: 'soda', portada: 'carta', tarjeta: 'carta', rejilla: 'lista', patron: 'mantel', patronEnPagina: false,
    titulo: { fuente: 'public', peso: 700, mayusculas: false, espaciado: '-.02em', cursiva: true }, texto: 'public', radio: '6px', sombra: SIN_SOMBRA,
    claro: p('#FFFDF7', '#FFFFFF', '#DAD3C2', '#22301F', '#5A6353', '#B3261E', '#B3261E'),
    oscuro: p('#161B14', '#20271D', '#3F4A3A', '#F4F1E4', '#BFC4B2', '#FF9A8F', '#8E1D17'),
  },
  {
    id: 'heladeria', portada: 'ondas', tarjeta: 'circular', rejilla: 'compacta', patron: 'chispas', patronEnPagina: true,
    titulo: { fuente: 'sora', peso: 800, mayusculas: false, espaciado: '-.03em' }, texto: 'public', radio: '32px', sombra: SIN_SOMBRA,
    claro: p('#FFF3F8', '#FFFFFF', '#F7CBDD', '#4A1733', '#81506A', '#B81F68', '#FFA8CB'),
    oscuro: p('#210F19', '#321927', '#5C3049', '#FFE8F2', '#E0B3C8', '#7FE3CF', '#8C2559'),
  },
  {
    id: 'cava', portada: 'sello', tarjeta: 'ficha', rejilla: 'amplia', patron: 'barriles', patronEnPagina: false,
    titulo: { fuente: 'sora', peso: 700, mayusculas: true, espaciado: '.14em' }, texto: 'public', radio: '2px', sombra: SIN_SOMBRA,
    claro: p('#F2EBE4', '#FFFFFF', '#CDB9A9', '#2B1216', '#69494B', '#7B1E32', '#4A0F1E'),
    oscuro: p('#150A0C', '#221215', '#4C2A30', '#F6E8E2', '#CBAFA9', '#E3A857', '#4A0F1E'),
  },
  {
    id: 'feria', portada: 'toldo', tarjeta: 'etiqueta', rejilla: 'destacada', patron: 'hojas', patronEnPagina: true,
    titulo: { fuente: 'sora', peso: 800, mayusculas: false, espaciado: '-.03em' }, texto: 'public', radio: '12px', sombra: SIN_SOMBRA,
    claro: p('#F6F9E8', '#FFFFFF', '#CFDD9F', '#1F2E0C', '#536331', '#3C6B12', '#4C8A1A'),
    oscuro: p('#121A08', '#1D2810', '#3C5020', '#F1F8DD', '#BACB96', '#B5DE5C', '#3A6A14'),
  },
  {
    id: 'sala', portada: 'lateral', tarjeta: 'desnuda', rejilla: 'destacada', patron: 'terrazo', patronEnPagina: false,
    titulo: { fuente: 'sora', peso: 600, mayusculas: false, espaciado: '-.04em' }, texto: 'public', radio: '8px', sombra: SIN_SOMBRA,
    claro: p('#F4F1EC', '#FFFFFF', '#DAD2C6', '#2B2925', '#645F56', '#9A4A2A', '#D9C7B0'),
    oscuro: p('#191816', '#252320', '#45413A', '#F3EFE8', '#BFB8AB', '#E79B77', '#5A4A3A'),
  },
  {
    id: 'nube', portada: 'ondas', tarjeta: 'clasica', rejilla: 'amplia', patron: 'nubes', patronEnPagina: false,
    titulo: { fuente: 'public', peso: 600, mayusculas: false, espaciado: '-.02em' }, texto: 'public', radio: '30px', sombra: '0 10px 30px rgba(70,90,160,.12)',
    claro: p('#F5F7FF', '#FFFFFF', '#D8DFF6', '#2A3157', '#5A6288', '#5148B8', '#CFDBFF'),
    oscuro: p('#12152A', '#1C203B', '#363D66', '#EDF0FF', '#B4BCE2', '#B9B0FF', '#343C78'),
  },
  {
    id: 'vinilo', portada: 'disco', tarjeta: 'bloque', rejilla: 'compacta', patron: 'surcos', patronEnPagina: false,
    titulo: { fuente: 'sora', peso: 800, mayusculas: false, espaciado: '-.06em' }, texto: 'mono', radio: '8px', sombra: SIN_SOMBRA,
    claro: p('#F6E9D2', '#FFF8EA', '#2A1B3D', '#2A1B3D', '#5F4E73', '#B8380E', '#F07A2B'),
    oscuro: p('#140C20', '#211633', '#8F6FC0', '#F8ECD8', '#C6B2DE', '#FF9A4D', '#4B2A78'),
  },
  {
    id: 'galeria', portada: 'minimalista', tarjeta: 'marco', rejilla: 'amplia', patron: 'marcos', patronEnPagina: false,
    titulo: { fuente: 'public', peso: 400, mayusculas: false, espaciado: '-.03em' }, texto: 'public', radio: '0px', sombra: '0 14px 30px rgba(0,0,0,.14)',
    claro: p('#F7F7F5', '#FFFFFF', '#D8D8D3', '#1A1A1A', '#5E5E5A', '#1F3FBF', '#F7F7F5'),
    oscuro: p('#161616', '#212121', '#444444', '#F4F4F2', '#B5B5B0', '#9DB2FF', '#161616'),
  },
  {
    id: 'motor', portada: 'diagonal', tarjeta: 'fila', rejilla: 'amplia', patron: 'tablero', patronEnPagina: false,
    titulo: { fuente: 'mono', peso: 500, mayusculas: true, espaciado: '.04em' }, texto: 'mono', radio: '2px', sombra: SIN_SOMBRA,
    claro: p('#ECECEC', '#FFFFFF', '#B9B9B9', '#161616', '#515151', '#B3001B', '#1A1A1A'),
    oscuro: p('#0C0C0C', '#191919', '#3A3A3A', '#F3F3F3', '#B0B0B0', '#FF6B7A', '#8C0015'),
  },
  {
    id: 'cuaderno', portada: 'cuaderno', tarjeta: 'polaroid', rejilla: 'compacta', patron: 'renglones', patronEnPagina: true,
    titulo: { fuente: 'mono', peso: 500, mayusculas: false, espaciado: '-.05em' }, texto: 'public', radio: '4px', sombra: '0 3px 10px rgba(0,0,0,.14)',
    claro: p('#FBFCFF', '#FFFFFF', '#BFD0EC', '#1B2A4A', '#52617F', '#1D56C9', '#FFF3A6'),
    oscuro: p('#10172A', '#1A2340', '#35466F', '#EAF0FF', '#AFBCDC', '#FFE36B', '#26345C'),
  },
  {
    id: 'sendero', portada: 'pantalla', tarjeta: 'clasica', rejilla: 'destacada', patron: 'topografico', patronEnPagina: true,
    titulo: { fuente: 'sora', peso: 700, mayusculas: true, espaciado: '.02em' }, texto: 'public', radio: '10px', sombra: SIN_SOMBRA,
    claro: p('#EEF0E6', '#FFFFFF', '#C6CCB3', '#20281A', '#545D47', '#A2460F', '#2F4A2C'),
    oscuro: p('#12170F', '#1D2418', '#3D4933', '#EFF3E4', '#B8C2A6', '#F5A05B', '#2F4A2C'),
  },
  {
    id: 'fiesta', portada: 'promo', tarjeta: 'bloque', rejilla: 'escalonada', patron: 'confeti', patronEnPagina: true,
    titulo: { fuente: 'sora', peso: 800, mayusculas: false, espaciado: '-.05em' }, texto: 'public', radio: '20px', sombra: '5px 5px 0 var(--tt-acento)',
    claro: p('#FBF0FF', '#FFFFFF', '#5B1E8C', '#32104E', '#6B4A84', '#0A7A6C', '#6D22A8'),
    oscuro: p('#1A0B28', '#2A143F', '#A66BD8', '#F9ECFF', '#D0B0E4', '#4FE0C8', '#6D22A8'),
  },
  {
    id: 'calma', portada: 'centrado', tarjeta: 'clasica', rejilla: 'lista', patron: 'ondas', patronEnPagina: false,
    titulo: { fuente: 'public', peso: 600, mayusculas: false, espaciado: '0' }, texto: 'public', radio: '14px', sombra: SIN_SOMBRA,
    claro: p('#F1F8F9', '#FFFFFF', '#C6DEE1', '#12333A', '#456269', '#0B6B78', '#0B6B78'),
    oscuro: p('#0B1719', '#142528', '#2B474C', '#E4F5F7', '#A4C4C9', '#6FD3E0', '#0B4F59'),
  },
]

export type TemaId = string

export function temaPorId(id: unknown): TemaPerfil | null {
  return typeof id === 'string' ? TEMAS_PERFIL.find((t) => t.id === id) ?? null : null
}

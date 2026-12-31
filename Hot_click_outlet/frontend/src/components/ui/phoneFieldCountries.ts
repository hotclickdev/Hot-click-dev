import { defaultCountries, parseCountry } from 'react-international-phone'

const ORDERED_ISO2 = [
  'us','ca',  // +1
  'ru',       // +7
  'eg',       // +20
  'za',       // +27
  'gr',       // +30
  'nl',       // +31
  'be',       // +32
  'fr',       // +33
  'es',       // +34
  'hu',       // +36
  'it',       // +39
  'ro',       // +40
  'ch',       // +41
  'at',       // +43
  'gb',       // +44
  'dk',       // +45
  'se',       // +46
  'no',       // +47
  'pl',       // +48
  'de',       // +49
  'pe',       // +51
  'mx',       // +52
  'cu',       // +53
  'ar',       // +54
  'br',       // +55
  'cl',       // +56
  'co',       // +57
  've',       // +58
  'my',       // +60
  'au',       // +61
  'id',       // +62
  'ph',       // +63
  'nz',       // +64
  'sg',       // +65
  'th',       // +66
  'jp',       // +81
  'kr',       // +82
  'vn',       // +84
  'cn',       // +86
  'tr',       // +90
  'in',       // +91
  'pk',       // +92
  'af',       // +93
  'lk',       // +94
  'mm',       // +95
  'ir',       // +98
  'ma',       // +212
  'dz',       // +213
  'tn',       // +216
  'ly',       // +218
  'gm',       // +220
  'sn',       // +221
  'ml',       // +223
  'ci',       // +225
  'ne',       // +227
  'bj',       // +229
  'mu',       // +230
  'lr',       // +231
  'sl',       // +232
  'gh',       // +233
  'ng',       // +234
  'cf',       // +236
  'cm',       // +237
  'cv',       // +238
  'st',       // +239
  'gq',       // +240
  'ga',       // +241
  'cg',       // +242
  'cd',       // +243
  'ao',       // +244
  'et',       // +251
  'ke',       // +254
  'tz',       // +255
  'ug',       // +256
  'zm',       // +260
  'zw',       // +263
  'pt',       // +351
  'lu',       // +352
  'ie',       // +353
  'is',       // +354
  'al',       // +355
  'mt',       // +356
  'cy',       // +357
  'fi',       // +358
  'bg',       // +359
  'ee',       // +372
  'md',       // +373
  'am',       // +374
  'by',       // +375
  'ad',       // +376
  'mc',       // +377
  'ua',       // +380
  'hr',       // +385
  'si',       // +386
  'ba',       // +387
  'cz',       // +420
  'sk',       // +421
  'gt',       // +502
  'sv',       // +503
  'hn',       // +504
  'ni',       // +505
  'cr',       // +506
  'pa',       // +507
  'ht',       // +509
  'bo',       // +591
  'gy',       // +592
  'ec',       // +593
  'gf',       // +594
  'py',       // +595
  'sr',       // +597
  'uy',       // +598
]

const iso2Map = Object.fromEntries(defaultCountries.map(c => [parseCountry(c).iso2, c]))

export const PHONE_FIELD_COUNTRIES = ORDERED_ISO2.map(iso2 => iso2Map[iso2]).filter(Boolean)

/** GIF transparente de 1×1: la CSP admite `data:` y no hace pedido de red. */
export const BANDERA_VACIA = 'data:image/gif;base64,R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7'

/**
 * Barrido prod 13-dic: las banderas van ocultas, pero la librería igual pedía ~110 SVG por campo a
 * cdnjs (twemoji), que la CSP bloquea → cientos de errores en consola en /registro.
 * Con una imagen propia por país no sale ningún pedido externo.
 */
export const PHONE_FIELD_FLAGS = PHONE_FIELD_COUNTRIES.map(c => ({ iso2: parseCountry(c).iso2, src: BANDERA_VACIA }))

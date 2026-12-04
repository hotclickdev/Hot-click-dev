-- V298 (4-dic-2026): bajar los limites de los planes EMPRENDEDOR y PYME (decision del dueno).
-- Solo UPDATE de limites y funciones; no toca precio ni comision. Idempotente: repetirla deja los mismos valores.
-- Los limites solo frenan crear cosas nuevas: lo que un negocio ya tenga por encima del limite se conserva.
-- NEGOCIO_PLUS no cambia.

UPDATE hot_click_plan_tb
   SET max_productos   = 5,
       max_usuarios    = 1,
       max_bodegas     = 1,
       max_cajas       = 1,
       tiene_reportes  = false,
       tiene_compras   = false,
       tiene_crm       = false,
       max_creditos_ai = 0
 WHERE nombre = 'EMPRENDEDOR';

UPDATE hot_click_plan_tb
   SET max_productos   = 15,
       max_usuarios    = 2,
       max_bodegas     = 1,
       max_cajas       = 1,
       tiene_reportes  = true,
       tiene_compras   = true,
       tiene_crm       = false,
       max_creditos_ai = 10
 WHERE nombre = 'PYME';

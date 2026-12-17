-- V286 (decision del dueno, opcion A): plan EMPRENDEDOR sube de 9 % a 10 % y el extra para negocios no verificados
-- baja de 14 a 13 puntos. Resultado: sin verificar = 10 + 13 = 23 % (igual que hoy), verificado = 10 %.
-- PYME (7,5 %) y NEGOCIO_PLUS (6 %) no cambian. Aditiva e idempotente: solo UPDATE de la tasa vigente, sin DDL ni DROP.
-- Los pedidos ya liquidados no se recalculan (la comision cobrada vive en el wallet/ledger) y las marcas de retencion
-- ya guardadas (hot_click_pedido_retencion_onvo_tb.fee_pct) conservan su fee. ComisionOnvoSyncService reenvia el % nuevo.
UPDATE hot_click_plan_tb
   SET comision_porcentaje = 10.00
 WHERE nombre = 'EMPRENDEDOR'
   AND comision_porcentaje <> 10.00;

UPDATE hot_click_plan_tb
   SET descripcion = REPLACE(descripcion, '9% por venta', '10% por venta')
 WHERE nombre = 'EMPRENDEDOR'
   AND descripcion LIKE '%9% por venta%';

UPDATE hot_click_config_fiscal_tb
   SET extra_no_inscrito_pct = 13.00
 WHERE extra_no_inscrito_pct = 14.00;

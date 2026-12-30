-- V300: mensualidad opcional del plan EMPRENDEDOR (pedido del dueno 2026-12-20). Aditiva e idempotente, sin DROP.
-- Todo nace APAGADO: con suscripcion_emprendedor_enabled = FALSE nada cambia en dinero ni en pantallas.
-- Config (fila unica id=1 de hot_click_config_fiscal_tb): interruptor, monto esperado (CRC), meses de gracia en dias,
-- dias gratis una sola vez al empezar el cobro, y un segundo interruptor para exigir el pago (REQUIERE_MEMBRESIA).
ALTER TABLE hot_click_config_fiscal_tb ADD COLUMN IF NOT EXISTS suscripcion_emprendedor_enabled BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE hot_click_config_fiscal_tb ADD COLUMN IF NOT EXISTS suscripcion_emprendedor_monto_crc INTEGER NOT NULL DEFAULT 5000;
ALTER TABLE hot_click_config_fiscal_tb ADD COLUMN IF NOT EXISTS suscripcion_emprendedor_dias_gracia INTEGER NOT NULL DEFAULT 30;
ALTER TABLE hot_click_config_fiscal_tb ADD COLUMN IF NOT EXISTS suscripcion_emprendedor_dias_gratis INTEGER NOT NULL DEFAULT 10;
ALTER TABLE hot_click_config_fiscal_tb ADD COLUMN IF NOT EXISTS suscripcion_emprendedor_exigir_pago BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE hot_click_config_fiscal_tb ADD COLUMN IF NOT EXISTS suscripcion_emprendedor_aviso_previo_dias INTEGER NOT NULL DEFAULT 30;
ALTER TABLE hot_click_config_fiscal_tb ADD COLUMN IF NOT EXISTS suscripcion_emprendedor_encendido_desde DATE;

-- Por negocio: fecha en que empezo a cobrarse (una sola vez) y ultimo dia gratis (una sola vez).
ALTER TABLE hot_click_empresa_tb ADD COLUMN IF NOT EXISTS suscripcion_emprendedor_cobro_desde DATE;
ALTER TABLE hot_click_empresa_tb ADD COLUMN IF NOT EXISTS suscripcion_emprendedor_gratis_hasta DATE;

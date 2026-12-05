-- V273 (4-dic-2026): plan que el negocio eligio al registrarse (registro-empresa?plan=pyme).
--
-- Aditiva e idempotente. El registro solo guardaba el plan en la URL del navegador: si el negocio quedaba
-- pendiente de aprobacion, el plan elegido se perdia y la cuenta quedaba en Emprendedor.
--   * hot_click_empresa_tb.plan_solicitado: EMPRENDEDOR | PYME | NEGOCIO_PLUS (NULL = no eligio).
ALTER TABLE hot_click_empresa_tb ADD COLUMN IF NOT EXISTS plan_solicitado VARCHAR(20);

-- V271 (4-dic-2026): estilo visual elegido por el negocio para su tienda pública (opcional).
-- Aditiva e idempotente. Vacío = se deduce de categoria_negocio. Lo usa el frontend (perfil con personalidad).
ALTER TABLE hot_click_empresa_tb ADD COLUMN IF NOT EXISTS estilo_tienda VARCHAR(30);

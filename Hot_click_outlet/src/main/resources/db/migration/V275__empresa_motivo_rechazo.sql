-- V275 (12-dic-2026): H-103, el negocio rechazado ve el motivo en su panel.
--
-- Aditiva e idempotente. Motivo y fecha del ultimo rechazo de la solicitud del negocio. NULL = nunca rechazado.
ALTER TABLE hot_click_empresa_tb ADD COLUMN IF NOT EXISTS motivo_rechazo VARCHAR(500);
ALTER TABLE hot_click_empresa_tb ADD COLUMN IF NOT EXISTS fecha_rechazo TIMESTAMP;

-- V304: fecha en que se cerró una solicitud de servicio, para contar los 90 días de conservación de los encargos por
-- foto. Las que ya estaban cerradas empiezan a contar hoy: nada se borra antes de tiempo. Solo aditiva e idempotente.
ALTER TABLE hot_click_solicitud_servicio_tb ADD COLUMN IF NOT EXISTS resuelto_en TIMESTAMP;
UPDATE hot_click_solicitud_servicio_tb SET resuelto_en = NOW()
 WHERE resuelto_en IS NULL AND estado IN ('ENCONTRADO', 'NO_ENCONTRADO', 'CANCELADO');

-- V303: encargos que nacen de la búsqueda por foto. Amplía la solicitud existente (misma tabla que ya usa
-- /buscar/foto) y registra qué negocios autorizó avisar el comprador. Solo aditiva e idempotente.
ALTER TABLE hot_click_solicitud_servicio_tb ADD COLUMN IF NOT EXISTS origen VARCHAR(20);
ALTER TABLE hot_click_solicitud_servicio_tb ADD COLUMN IF NOT EXISTS correo_contacto VARCHAR(150);
ALTER TABLE hot_click_solicitud_servicio_tb ADD COLUMN IF NOT EXISTS cantidad INTEGER;
ALTER TABLE hot_click_solicitud_servicio_tb ADD COLUMN IF NOT EXISTS nota_interna TEXT;
ALTER TABLE hot_click_solicitud_servicio_tb ADD COLUMN IF NOT EXISTS respondido_en TIMESTAMP;
ALTER TABLE hot_click_solicitud_servicio_tb ADD COLUMN IF NOT EXISTS consentimiento_en TIMESTAMP;
ALTER TABLE hot_click_solicitud_servicio_tb ADD COLUMN IF NOT EXISTS autoriza_avisar BOOLEAN;

-- Las solicitudes que ya entraron desde la foto aparecen en la misma bandeja.
UPDATE hot_click_solicitud_servicio_tb SET origen = 'FOTO'
 WHERE origen IS NULL AND descripcion LIKE '[Búsqueda por foto]%';

CREATE INDEX IF NOT EXISTS ix_solicitud_servicio_origen
    ON hot_click_solicitud_servicio_tb (origen, fecha_creacion DESC);

CREATE TABLE IF NOT EXISTS hot_click_encargo_foto_aviso_tb (
    id_aviso        BIGSERIAL   PRIMARY KEY,
    fk_id_solicitud BIGINT      NOT NULL REFERENCES hot_click_solicitud_servicio_tb (id_solicitud_servicio) ON DELETE CASCADE,
    fk_id_empresa   BIGINT      NOT NULL,
    estado          VARCHAR(12) NOT NULL DEFAULT 'AUTORIZADO',
    creado_en       TIMESTAMP   NOT NULL DEFAULT NOW(),
    enviado_en      TIMESTAMP,
    CONSTRAINT uq_encargo_foto_aviso UNIQUE (fk_id_solicitud, fk_id_empresa)
);

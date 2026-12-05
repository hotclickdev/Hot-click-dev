-- V272 (4-dic-2026): registro de lo que cada negocio sube al espacio de contenido (fotos y videos).
--
-- Aditiva e idempotente. Es la fuente de verdad del estado de una subida (APROBADA | EN_REVISION | RECHAZADA):
-- el estado ya no se deduce de en qué bucket está el archivo. Sirve también para el cupo de videos del plan
-- (no cuenta lo rechazado ni lo borrado) y para limpiar subidas huérfanas (sin contenido que las use).
--   * clave: video = contenido/videos/{empresa}/{uuid}.{ext}; foto = su URL de imagen.
--   * sha256: huella del archivo (video) para auditoría; null en fotos.

CREATE TABLE IF NOT EXISTS hot_click_contenido_subida_tb (
    id          BIGSERIAL PRIMARY KEY,
    empresa_id  BIGINT       NOT NULL REFERENCES hot_click_empresa_tb(id_empresa),
    clave       VARCHAR(500) NOT NULL,
    tipo        VARCHAR(10)  NOT NULL,
    veredicto   VARCHAR(20)  NOT NULL,
    sha256      VARCHAR(64),
    creado_en   TIMESTAMP    NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_contenido_subida_clave UNIQUE (clave)
);

CREATE INDEX IF NOT EXISTS idx_contenido_subida_empresa ON hot_click_contenido_subida_tb (empresa_id, tipo, veredicto);
CREATE INDEX IF NOT EXISTS idx_contenido_subida_creado ON hot_click_contenido_subida_tb (tipo, creado_en);

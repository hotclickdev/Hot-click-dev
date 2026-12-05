-- V270 (4-dic-2026): espacio de contenido de las tiendas (detrás de cámaras, consejos, ideas, historias).
--
-- Aditiva e idempotente. No toca tablas existentes ni datos. Todo el módulo queda detrás de
-- hotclick.contenido.enabled (HOTCLICK_CONTENIDO, apagado por defecto): con el interruptor apagado esta
-- tabla simplemente no se usa.
--   * tipo:    DETRAS | CONSEJO | USO | HISTORIA
--   * estado:  BORRADOR | EN_REVISION | PUBLICADO | RECHAZADO
--   * imagenes / pasos / producto_ids: listas JSON (jsonb). Las fotos pasan por el filtro de imágenes (origen CONTENIDO).
--   * video_url: enlace (YouTube, Instagram, TikTok). video_clave: archivo subido (bucket contenido/videos/{empresa}/...).
--   * video_en_revision: el archivo espera la aprobación de un admin (vive en el bucket privado hasta entonces).

CREATE TABLE IF NOT EXISTS hot_click_contenido_tb (
    id                 BIGSERIAL PRIMARY KEY,
    empresa_id         BIGINT       NOT NULL REFERENCES hot_click_empresa_tb(id_empresa),
    tipo               VARCHAR(20)  NOT NULL,
    titulo             VARCHAR(80)  NOT NULL,
    intro              VARCHAR(600),
    pasos              JSONB        NOT NULL DEFAULT '[]'::jsonb,
    imagenes           JSONB        NOT NULL DEFAULT '[]'::jsonb,
    video_url          VARCHAR(500),
    video_clave        VARCHAR(300),
    video_en_revision  BOOLEAN      NOT NULL DEFAULT FALSE,
    poster_url         VARCHAR(500),
    producto_ids       JSONB        NOT NULL DEFAULT '[]'::jsonb,
    estado             VARCHAR(20)  NOT NULL DEFAULT 'BORRADOR',
    motivo             VARCHAR(300),
    vistas             BIGINT       NOT NULL DEFAULT 0,
    publicado_en       TIMESTAMP,
    creado_en          TIMESTAMP    NOT NULL DEFAULT NOW(),
    actualizado_en     TIMESTAMP    NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_contenido_empresa_estado ON hot_click_contenido_tb (empresa_id, estado);
CREATE INDEX IF NOT EXISTS idx_contenido_estado_publicado ON hot_click_contenido_tb (estado, publicado_en);

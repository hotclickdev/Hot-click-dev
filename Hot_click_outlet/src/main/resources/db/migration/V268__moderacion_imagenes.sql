-- V268 (1-dic-2026): filtro de imágenes (moderación automática con revisión del admin).
--
-- Aditiva e idempotente. No toca tablas existentes ni datos.
--   * hot_click_imagen_tb: una fila por imagen analizada (subida nueva o foto vieja re-moderada).
--     En modo sombra la imagen ya es pública y la fila solo registra el veredicto.
--     En modo activo una imagen en duda queda en el bucket privado (clave_cuarentena) hasta que un ADMIN la apruebe.
--   * hot_click_imagen_moderacion_evento_tb: bitácora de solo escritura (quién o qué decidió, proveedor, puntajes).
-- Nunca se guardan los bytes de la imagen en la base ni en los logs.

CREATE TABLE IF NOT EXISTS hot_click_imagen_tb (
    id_imagen         BIGSERIAL PRIMARY KEY,
    uuid              VARCHAR(36)  NOT NULL UNIQUE,
    fk_id_empresa     BIGINT,
    fk_id_usuario     BIGINT,
    origen            VARCHAR(30)  NOT NULL,
    carpeta           VARCHAR(120),
    extension         VARCHAR(10),
    clave_cuarentena  VARCHAR(300),
    clave_publica     VARCHAR(300),
    url_publica       VARCHAR(500),
    sha256            VARCHAR(64)  NOT NULL,
    estado            VARCHAR(20)  NOT NULL DEFAULT 'PENDIENTE_ANALISIS',
    modo              VARCHAR(10)  NOT NULL,
    motivo            VARCHAR(200),
    puntajes          TEXT,
    version_politica  VARCHAR(20),
    creado_en         TIMESTAMP    NOT NULL DEFAULT now(),
    analizado_en      TIMESTAMP,
    revisado_por      BIGINT,
    revisado_en       TIMESTAMP,
    CONSTRAINT ck_imagen_estado CHECK (estado IN
        ('PENDIENTE_ANALISIS', 'APROBADA', 'PENDIENTE_REVISION', 'RECHAZADA'))
);

CREATE INDEX IF NOT EXISTS ix_imagen_estado ON hot_click_imagen_tb (estado, creado_en);
CREATE INDEX IF NOT EXISTS ix_imagen_sha ON hot_click_imagen_tb (sha256);
CREATE INDEX IF NOT EXISTS ix_imagen_clave_publica ON hot_click_imagen_tb (clave_publica);

CREATE TABLE IF NOT EXISTS hot_click_imagen_moderacion_evento_tb (
    id_evento     BIGSERIAL PRIMARY KEY,
    fk_id_imagen  BIGINT       NOT NULL REFERENCES hot_click_imagen_tb (id_imagen) ON DELETE CASCADE,
    actor         VARCHAR(40)  NOT NULL,
    accion        VARCHAR(30)  NOT NULL,
    detalle       VARCHAR(300),
    puntajes      TEXT,
    latencia_ms   INTEGER,
    creado_en     TIMESTAMP    NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS ix_imagen_evento_imagen ON hot_click_imagen_moderacion_evento_tb (fk_id_imagen);

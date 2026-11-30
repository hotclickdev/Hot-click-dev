-- V267 (29-nov-2026): recrear hot_click_producto_embedding_tb y su indice HNSW si faltan.
--
-- Motivo: en la base viva V62 y V64 figuran como aplicadas, pero ese Postgres no tenia pgvector y la tabla
-- de embeddings y su indice HNSW no existen (solo quedo la secuencia huerfana
-- hot_click_producto_embedding_tb_id_embedding_seq). Ninguna migracion posterior la recrea.
--
-- Definicion: la MISMA que dejan V62 + V64 (columna embedding vector(512) al final, modelo_version por
-- defecto 'voyage-3-lite', UNIQUE (fk_id_producto), FKs con ON DELETE CASCADE, HNSW cosine m=16
-- ef_construction=64 y los dos indices btree de soporte).
--
-- Idempotente y aditiva:
--   * Si la tabla ya existe (bases donde V62/V64 corrieron bien), el bloque de creacion no hace nada y los
--     CREATE INDEX IF NOT EXISTS tampoco: no-op total.
--   * Si la secuencia huerfana existe, se reusa (id_embedding toma su nextval y la secuencia pasa a ser de
--     la columna). Si no existe, se crea.
--   * No borra ni modifica datos.
--
-- Requisito: el servidor Postgres debe tener disponible la extension pgvector (imagen pgvector/pgvector:pg18
-- o equivalente). Si no la tiene, la migracion falla al principio con un mensaje claro y, como Flyway la
-- corre en una sola transaccion, no deja nada a medias.

-- 1. Guardia: pgvector disponible (falla claro, antes de cualquier cambio).
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_extension WHERE extname = 'vector')
       AND NOT EXISTS (SELECT 1 FROM pg_available_extensions WHERE name = 'vector') THEN
        RAISE EXCEPTION 'V267: este Postgres no tiene la extension pgvector (vector). Hace falta para hot_click_producto_embedding_tb.'
            USING ERRCODE = 'feature_not_supported',
                  HINT = 'Usar una imagen de Postgres con pgvector (p. ej. pgvector/pgvector:pg18) y volver a arrancar.';
    END IF;
END
$$;

-- 2. Extension (no-op si ya esta instalada).
CREATE EXTENSION IF NOT EXISTS vector;

-- 3. Tabla, solo si falta. Reusa la secuencia huerfana si existe.
DO $$
BEGIN
    IF to_regclass('hot_click_producto_embedding_tb') IS NULL THEN
        CREATE SEQUENCE IF NOT EXISTS hot_click_producto_embedding_tb_id_embedding_seq;

        CREATE TABLE hot_click_producto_embedding_tb (
            id_embedding     BIGINT       NOT NULL
                                 DEFAULT nextval('hot_click_producto_embedding_tb_id_embedding_seq'::regclass)
                                 PRIMARY KEY,
            fk_id_producto   BIGINT       NOT NULL
                                 REFERENCES hot_click_producto_tb(id_producto)
                                 ON DELETE CASCADE,
            fk_id_empresa    BIGINT       NOT NULL
                                 REFERENCES hot_click_empresa_tb(id_empresa)
                                 ON DELETE CASCADE,
            texto_indexado   TEXT         NOT NULL,
            modelo_version   VARCHAR(50)  NOT NULL DEFAULT 'voyage-3-lite',
            creado_en        TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
            actualizado_en   TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
            embedding        vector(512)  NOT NULL,
            CONSTRAINT uq_embedding_producto UNIQUE (fk_id_producto)
        );

        ALTER SEQUENCE hot_click_producto_embedding_tb_id_embedding_seq
            OWNED BY hot_click_producto_embedding_tb.id_embedding;
    END IF;
END
$$;

-- 4. Indices (iguales a V62/V64; no-op si ya existen).
CREATE INDEX IF NOT EXISTS idx_producto_emb_hnsw
    ON hot_click_producto_embedding_tb
    USING hnsw (embedding vector_cosine_ops)
    WITH (m = 16, ef_construction = 64);

CREATE INDEX IF NOT EXISTS idx_producto_emb_empresa
    ON hot_click_producto_embedding_tb (fk_id_empresa);

CREATE INDEX IF NOT EXISTS idx_producto_emb_stale
    ON hot_click_producto_embedding_tb (fk_id_empresa, actualizado_en);

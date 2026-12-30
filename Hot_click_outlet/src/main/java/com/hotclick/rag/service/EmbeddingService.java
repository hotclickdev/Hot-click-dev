package com.hotclick.rag.service;

/**
 * Contract for generating dense vector embeddings from plain text.
 *
 * Implementations are responsible for retry logic and error propagation.
 * Callers (batch indexer, event listener) must catch RuntimeException and handle
 * failures gracefully — a single product failing must never abort the whole batch.
 */
public interface EmbeddingService {

    /**
     * Generates a dense embedding vector for the given text.
     *
     * @param texto Plain text to embed. Should be pre-built by
     *              {@code EmbeddingIndexerService.construirTextoIndexado()}.
     * @return float[] of length 768 (Gemini text-embedding-004 dimensions).
     * @throws RuntimeException if the underlying API call fails after exhausting retries.
     */
    float[] generarEmbedding(String texto);

    /**
     * Generates a dense embedding vector for a search query (what someone is looking for).
     *
     * Providers like Voyage distinguish "query" from "document" inputs; both
     * vector spaces are comparable, so results can be matched against vectors
     * produced by {@link #generarEmbedding(String)} without re-indexing.
     *
     * @param consulta Plain search text as typed by the user.
     * @return float[] vector comparable with indexed document vectors.
     * @throws RuntimeException if the underlying API call fails after exhausting retries.
     */
    float[] generarEmbeddingConsulta(String consulta);
}

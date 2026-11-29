package si.eracuni.eroute.ingestion;

import si.eracuni.eroute.document.DocumentRecord;

/** duplicate = the same tenant already submitted these exact bytes (or this Idempotency-Key); nothing new was created. */
public record IngestionResult(DocumentRecord document, boolean duplicate) {}

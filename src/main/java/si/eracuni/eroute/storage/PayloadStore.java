package si.eracuni.eroute.storage;

/** Payload storage seam. Prototype: local filesystem. Target: S3-compatible object storage, tenant-prefixed keys. */
public interface PayloadStore {
  String put(String tenantId, String documentId, byte[] payload);

  byte[] get(String ref);

  void delete(String ref);
}

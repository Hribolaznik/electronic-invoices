package si.eracuni.eroute.storage;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.stereotype.Component;
import si.eracuni.eroute.common.EroutProperties;

@Component
public class FileSystemPayloadStore implements PayloadStore {
  private final Path root;

  public FileSystemPayloadStore(EroutProperties props) {
    this.root = props.storage().payloadDir().toAbsolutePath().normalize();
  }

  @Override
  public String put(String tenantId, String documentId, byte[] payload) {
    String ref = safe(tenantId) + "/" + safe(documentId) + ".xml";
    Path target = resolve(ref);
    try {
      Files.createDirectories(target.getParent());
      Files.write(target, payload);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return ref;
  }

  @Override
  public byte[] get(String ref) {
    try {
      return Files.readAllBytes(resolve(ref));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  @Override
  public void delete(String ref) {
    try {
      Files.deleteIfExists(resolve(ref));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private Path resolve(String ref) {
    Path p = root.resolve(ref).normalize();
    if (!p.startsWith(root)) {
      throw new IllegalArgumentException("Bad payload ref");
    }
    return p;
  }

  private static String safe(String s) {
    if (!s.matches("[A-Za-z0-9_-]+")) {
      throw new IllegalArgumentException("Bad path segment");
    }
    return s;
  }
}

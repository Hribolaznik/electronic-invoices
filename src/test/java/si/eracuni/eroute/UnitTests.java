package si.eracuni.eroute;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HashSet;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import si.eracuni.eroute.common.TaxNumbers;
import si.eracuni.eroute.common.UuidV7;
import si.eracuni.eroute.document.DocumentStatus;
import si.eracuni.eroute.document.DocumentRepository;

class UnitTests {
  @Test
  void uuidV7IsVersion7VariantRfcAndTimeOrdered() throws Exception {
    UUID a = UuidV7.generate();
    Thread.sleep(2);
    UUID b = UuidV7.generate();
    assertThat(a.version()).isEqualTo(7);
    assertThat(a.variant()).isEqualTo(2);
    assertThat(a.toString().compareTo(b.toString())).isNegative();
    var seen = new HashSet<UUID>();
    for (int i = 0; i < 10_000; i++) {
      assertThat(seen.add(UuidV7.generate())).isTrue();
    }
  }

  @Test
  void slovenianTaxNumberChecksum() {
    assertThat(TaxNumbers.normalize("SI 1234 5679")).isEqualTo("12345679");
    assertThat(TaxNumbers.hasValidChecksum("12345679")).isTrue();
    assertThat(TaxNumbers.hasValidChecksum("12345678")).isFalse();
    assertThat(TaxNumbers.hasValidChecksum("31415920")).isTrue();
    assertThat(TaxNumbers.normalize("DE123456789")).isEqualTo("DE123456789");
  }

  @Test
  void stateMachineRejectsIllegalTransitions() {
    assertThat(DocumentStatus.RECEIVED.canMoveTo(DocumentStatus.VALIDATED)).isTrue();
    assertThat(DocumentStatus.INVALID.canMoveTo(DocumentStatus.VALIDATED)).isFalse();
    assertThat(DocumentStatus.DELIVERED.canMoveTo(DocumentStatus.SENT)).isFalse();
    assertThat(DocumentStatus.APPROVED.isFinal()).isTrue();
    DocumentRepository repo = new DocumentRepository(null);
    assertThatThrownBy(() -> repo.transition("x", DocumentStatus.APPROVED, DocumentStatus.SENT, ""))
        .isInstanceOf(IllegalStateException.class);
  }
}

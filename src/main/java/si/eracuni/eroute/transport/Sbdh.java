package si.eracuni.eroute.transport;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import si.eracuni.eroute.document.DocumentRecord;

/** Peppol Envelope (SBDH) around a UBL invoice, as an AS4 sender puts on the wire. */
public final class Sbdh {
  private Sbdh() {}

  public static byte[] wrap(String senderParticipant, String receiverParticipant, DocumentRecord doc, byte[] ubl) {
    String body = new String(ubl, StandardCharsets.UTF_8).replaceFirst("^\\s*<\\?xml[^>]*\\?>", "");
    boolean credit = "CREDIT_NOTE".equals(doc.documentType());
    String docType = credit
        ? "urn:oasis:names:specification:ubl:schema:xsd:CreditNote-2::CreditNote##urn:cen.eu:en16931:2017#compliant#urn:fdc:peppol.eu:2017:poacc:billing:3.0::2.1"
        : "urn:oasis:names:specification:ubl:schema:xsd:Invoice-2::Invoice##urn:cen.eu:en16931:2017#compliant#urn:fdc:peppol.eu:2017:poacc:billing:3.0::2.1";
    String xml = """
        <?xml version="1.0" encoding="UTF-8"?>
        <StandardBusinessDocument xmlns="http://www.unece.org/cefact/namespaces/StandardBusinessDocumentHeader">
          <StandardBusinessDocumentHeader>
            <HeaderVersion>1.0</HeaderVersion>
            <Sender><Identifier Authority="iso6523-actorid-upis">%s</Identifier></Sender>
            <Receiver><Identifier Authority="iso6523-actorid-upis">%s</Identifier></Receiver>
            <DocumentIdentification>
              <Standard>%s</Standard>
              <TypeVersion>2.1</TypeVersion>
              <InstanceIdentifier>%s</InstanceIdentifier>
              <Type>%s</Type>
              <CreationDateAndTime>%s</CreationDateAndTime>
            </DocumentIdentification>
            <BusinessScope>
              <Scope><Type>DOCUMENTID</Type><InstanceIdentifier>%s</InstanceIdentifier><Identifier>busdox-docid-qns</Identifier></Scope>
              <Scope><Type>PROCESSID</Type><InstanceIdentifier>urn:fdc:peppol.eu:2017:poacc:billing:01:1.0</InstanceIdentifier><Identifier>cenbii-procid-ubl</Identifier></Scope>
              <Scope><Type>COUNTRY_C1</Type><InstanceIdentifier>SI</InstanceIdentifier></Scope>
            </BusinessScope>
          </StandardBusinessDocumentHeader>
        %s
        </StandardBusinessDocument>
        """.formatted(senderParticipant, receiverParticipant,
        credit ? "urn:oasis:names:specification:ubl:schema:xsd:CreditNote-2"
            : "urn:oasis:names:specification:ubl:schema:xsd:Invoice-2",
        doc.id(), credit ? "CreditNote" : "Invoice",
        OffsetDateTime.now(ZoneOffset.UTC).withNano(0), docType, body);
    return xml.getBytes(StandardCharsets.UTF_8);
  }
}

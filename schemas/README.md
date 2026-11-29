Put the official GZS e-SLOG 2.0 XSD here (download from gzs.si, e-SLOG 2.0 package) and point
`eroute.validation.eslog-xsd` at the invoice schema, for example:

    java -jar target/eroute-prototype-0.1.0-SNAPSHOT.jar --eroute.validation.eslog-xsd=schemas/eSLOG20_INVOIC_v200.xsd

The .xsd files are git-ignored because the schema is GZS's to distribute.

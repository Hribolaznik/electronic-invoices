package si.eracuni.eroute.registration;

public record RegistrationRequest(
    String companyName,
    String registrationNumber,
    String taxNumber,
    Boolean vatRegistered,
    String street,
    String postalCode,
    String city,
    String contactName,
    String contactEmail,
    String contactPhone,
    Boolean receiveEinvoices,
    String receivingFormat,
    Boolean acceptTerms) {}

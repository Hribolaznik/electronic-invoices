-- Company self-registration (portal onboarding). In production the company is verified against the AJPES
-- business register and the contact by e-mail before the account is activated.
CREATE TABLE company_registration (
  id                   VARCHAR(36)  PRIMARY KEY,
  tenant_id            VARCHAR(64)  NOT NULL REFERENCES tenant(id),
  company_name         VARCHAR(255) NOT NULL,
  registration_number  VARCHAR(10)  NOT NULL,
  tax_number           VARCHAR(8)   NOT NULL UNIQUE,
  vat_registered       BOOLEAN      NOT NULL,
  street               VARCHAR(255) NOT NULL,
  postal_code          VARCHAR(8)   NOT NULL,
  city                 VARCHAR(128) NOT NULL,
  contact_name         VARCHAR(255) NOT NULL,
  contact_email        VARCHAR(255) NOT NULL,
  contact_phone        VARCHAR(64),
  receive_einvoices    BOOLEAN      NOT NULL,
  receiving_format     VARCHAR(32),
  terms_version        VARCHAR(32)  NOT NULL,
  terms_accepted_at    TIMESTAMP WITH TIME ZONE NOT NULL,
  verification_status  VARCHAR(32)  NOT NULL,
  created_at           TIMESTAMP WITH TIME ZONE NOT NULL
);
-- The demo tenant's tax number is reserved so it cannot be registered twice.
INSERT INTO company_registration (id, tenant_id, company_name, registration_number, tax_number, vat_registered,
  street, postal_code, city, contact_name, contact_email, contact_phone, receive_einvoices, receiving_format,
  terms_version, terms_accepted_at, verification_status, created_at)
VALUES ('00000000-0000-7000-8000-000000000001', 'demo', 'Demo Izdajatelj d.o.o.', '1234567000', '12345679', TRUE,
  'Dunajska cesta 1', '1000', 'Ljubljana', 'Demo', 'demo@example.invalid', NULL, FALSE, NULL,
  '2026-11', CURRENT_TIMESTAMP, 'VERIFIED', CURRENT_TIMESTAMP);

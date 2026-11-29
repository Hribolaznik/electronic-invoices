-- Demo data. Tax numbers are fictitious but carry valid mod-11 check digits.
-- API key for the demo tenant is "demo-key-123" (stored as SHA-256).
INSERT INTO tenant (id, name, tax_number, api_key_hash, active)
VALUES ('demo', 'Demo Izdajatelj d.o.o.', '12345679',
        'a52782e3a2d4dd2f95f640b9abfb3b2a6b8e722c65f55be830f6e5f619f7f873', TRUE);

INSERT INTO recipient_directory (source, tax_number, name, provider, receiving_format, peppol_participant) VALUES
  ('UJP_REGISTER', '55512348', 'Kupec UJP d.o.o.',        'Drugi ponudnik e-poti d.o.o.', 'ESLOG_2_0', NULL),
  ('UJP_REGISTER', '99900017', 'Zavrnitelj d.o.o.',       'Drugi ponudnik e-poti d.o.o.', 'ESLOG_2_0', NULL),
  ('PEPPOL_SMP',   '77788893', 'Peppol Kupec d.o.o.',     NULL,                           'UBL_2_1',   '9949:SI77788893'),
  ('LOCAL',        '44433328', 'Lokalni Prejemnik d.o.o.', 'this platform',               'ESLOG_2_0', NULL);

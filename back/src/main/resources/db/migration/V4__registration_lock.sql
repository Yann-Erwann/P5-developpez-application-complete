CREATE TABLE mdd_registration_lock (
    id TINYINT NOT NULL PRIMARY KEY,
    CONSTRAINT ck_mdd_registration_lock CHECK (id = 1)
) ENGINE=InnoDB;

INSERT INTO mdd_registration_lock (id) VALUES (1);

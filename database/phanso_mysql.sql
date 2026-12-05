CREATE DATABASE IF NOT EXISTS ltm_detai11 CHARACTER SET utf8mb4;
USE ltm_detai11;

CREATE TABLE IF NOT EXISTS request_batches (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    batch_code VARCHAR(64) NOT NULL UNIQUE,
    client_endpoint VARCHAR(128) NOT NULL,
    total_count INT NOT NULL,
    prime_count INT NOT NULL DEFAULT 0,
    des_mode VARCHAR(16) NOT NULL,
    cipher_hex_preview TEXT NOT NULL,
    status VARCHAR(32) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS fractions (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    batch_id BIGINT NOT NULL,
    seq_no INT NOT NULL,
    tu_so INT NOT NULL,
    mau_so INT NOT NULL,
    prime_denominator TINYINT(1) NOT NULL,
    CONSTRAINT fk_fractions_batch FOREIGN KEY (batch_id) REFERENCES request_batches(id) ON DELETE CASCADE,
    UNIQUE KEY uk_fractions_batch_seq (batch_id, seq_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

DELETE FROM fractions;
DELETE FROM request_batches;

INSERT INTO request_batches (id, batch_code, client_endpoint, total_count, prime_count, des_mode, cipher_hex_preview, status, created_at) VALUES (1, 'DEMO-ECB-01', '127.0.0.1:53107', 12, 2, 'ECB', '14 00 56 FE 48 FC 62 B9 D0 A1 D0 05 15 09 77 09 CF 13 F6 D3 AF BB D7 B7 05 3F EC 13 2E 5F B5 D8 ... (total 88 bytes)', 'DECRYPTED_OK', '2026-12-02 14:14:44');
INSERT INTO request_batches (id, batch_code, client_endpoint, total_count, prime_count, des_mode, cipher_hex_preview, status, created_at) VALUES (2, 'DEMO-CBC-02', '127.0.0.1:53107', 20, 7, 'CBC', '6A 9A F1 B2 FE 05 E9 9A F8 12 07 91 A8 BA 61 7A BC 25 2D F8 E5 52 6A 29 8B 1F F3 07 8B 79 D2 B2 ... (total 136 bytes)', 'DECRYPTED_OK', '2026-12-02 14:14:44');
INSERT INTO request_batches (id, batch_code, client_endpoint, total_count, prime_count, des_mode, cipher_hex_preview, status, created_at) VALUES (3, 'DEMO-ECB-03', '127.0.0.1:53107', 25, 5, 'ECB', '14 00 56 FE 48 FC 62 B9 7A F5 2B DF 7D 6D 8E 6D EB 42 A2 FF 16 7B 5E 15 23 E0 C3 54 94 6E 9B EC ... (total 168 bytes)', 'DECRYPTED_OK', '2026-12-02 14:14:45');

INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (1, 1, 1, -27, 88, 0);
INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (2, 1, 2, 23, 99, 0);
INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (3, 1, 3, 80, 67, 1);
INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (4, 1, 4, -74, 4, 0);
INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (5, 1, 5, 72, 12, 0);
INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (6, 1, 6, -45, 65, 0);
INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (7, 1, 7, -80, 87, 0);
INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (8, 1, 8, -78, 70, 0);
INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (9, 1, 9, -45, 9, 0);
INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (10, 1, 10, 71, 24, 0);
INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (11, 1, 11, -6, 2, 1);
INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (12, 1, 12, 61, 8, 0);
INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (13, 2, 1, 55, 2, 1);
INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (14, 2, 2, 10, 46, 0);
INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (15, 2, 3, 66, 39, 0);
INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (16, 2, 4, -85, 37, 1);
INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (17, 2, 5, -28, 83, 1);
INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (18, 2, 6, 17, 46, 0);
INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (19, 2, 7, -12, 43, 1);
INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (20, 2, 8, 80, 99, 0);
INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (21, 2, 9, 0, 51, 0);
INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (22, 2, 10, 6, 56, 0);
INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (23, 2, 11, 90, 91, 0);
INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (24, 2, 12, -82, 15, 0);
INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (25, 2, 13, 59, 18, 0);
INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (26, 2, 14, -71, 98, 0);
INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (27, 2, 15, -29, 37, 1);
INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (28, 2, 16, 39, 53, 1);
INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (29, 2, 17, -24, 20, 0);
INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (30, 2, 18, -42, 98, 0);
INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (31, 2, 19, -69, 89, 1);
INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (32, 2, 20, 67, 44, 0);
INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (33, 3, 1, -98, 8, 0);
INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (34, 3, 2, -4, 45, 0);
INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (35, 3, 3, -85, 29, 1);
INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (36, 3, 4, -27, 85, 0);
INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (37, 3, 5, -58, 18, 0);
INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (38, 3, 6, -67, 32, 0);
INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (39, 3, 7, -30, 83, 1);
INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (40, 3, 8, 18, 64, 0);
INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (41, 3, 9, 92, 66, 0);
INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (42, 3, 10, 57, 30, 0);
INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (43, 3, 11, 0, 36, 0);
INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (44, 3, 12, -48, 55, 0);
INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (45, 3, 13, -46, 17, 1);
INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (46, 3, 14, 17, 32, 0);
INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (47, 3, 15, -37, 35, 0);
INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (48, 3, 16, 48, 33, 0);
INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (49, 3, 17, 38, 69, 0);
INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (50, 3, 18, -38, 50, 0);
INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (51, 3, 19, 2, 54, 0);
INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (52, 3, 20, -67, 85, 0);
INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (53, 3, 21, 93, 8, 0);
INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (54, 3, 22, -94, 97, 1);
INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (55, 3, 23, 7, 64, 0);
INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (56, 3, 24, 11, 19, 1);
INSERT INTO fractions (id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (57, 3, 25, 59, 98, 0);

package ptit.ltm.detai11;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import ptit.ltm.detai11.client.UdpFractionClient;
import ptit.ltm.detai11.core.DesCrypto;
import ptit.ltm.detai11.core.PhanSo;
import ptit.ltm.detai11.core.UdpProtocol;
import ptit.ltm.detai11.db.DatabaseManager;
import ptit.ltm.detai11.server.UdpFractionServer;
import ptit.ltm.detai11.server.WebMonitorServer;

/**
 * Automated verification suite across all 4 public seams of De Tai 11.
 */
public final class DeTai11TestSuite {

    private static int passedCount = 0;
    private static int skippedCount = 0;
    private static int failedCount = 0;

    public static void main(String[] args) {
        System.out.println("=== DE TAI 11 TEST SUITE ===");

        runSeam("Seam 1: PhanSo & UdpProtocol", DeTai11TestSuite::testSeam1DomainAndProtocol);
        runSeam("Seam 2: DesCrypto ECB/CBC & phanso.dat", DeTai11TestSuite::testSeam2DesCrypto);
        runSeam("Seam 3: DatabaseManager SQLite & SQL Export", DeTai11TestSuite::testSeam3Database);
        runSeam("Seam 4: Real Localhost UDP Server & Client E2E", DeTai11TestSuite::testSeam4UdpEndToEnd);
        runSeam("Seam 5: WebMonitorServer HTTP & Path Traversal Guard", DeTai11TestSuite::testWebMonitorHttp);
        runSeam("Seam 6: Live MySQL 9.7 + UDP/DES Roundtrip", DeTai11TestSuite::testSeam6LiveMysqlUdpRoundtrip);

        System.out.println("SUMMARY: passed=" + passedCount + ", skipped=" + skippedCount + ", failed=" + failedCount);
        if (failedCount > 0) {
            System.exit(1);
        }
    }

    private static void runSeam(String name, ThrowingRunnable body) {
        try {
            body.run();
            if (!name.startsWith("Seam 6") || !seam6Skipped) {
                passedCount++;
                System.out.println("[PASS] " + name);
            }
        } catch (Throwable ex) {
            failedCount++;
            System.err.println("[FAIL] " + name + " -> " + ex.getClass().getSimpleName() + ": " + ex.getMessage());
            ex.printStackTrace(System.err);
        }
    }

    private static boolean seam6Skipped = false;

    private static void testSeam1DomainAndProtocol() {
        // isPrime edge cases: 1, 2, 3, 4, 9, 11, 97, 99
        assertFalse(PhanSo.isPrime(1), "1 is not prime");
        assertTrue(PhanSo.isPrime(2), "2 is prime");
        assertTrue(PhanSo.isPrime(3), "3 is prime");
        assertFalse(PhanSo.isPrime(4), "4 is not prime");
        assertFalse(PhanSo.isPrime(9), "9 is not prime");
        assertTrue(PhanSo.isPrime(11), "11 is prime");
        assertTrue(PhanSo.isPrime(97), "97 is prime");
        assertFalse(PhanSo.isPrime(99), "99 is not prime");

        // Denominator validation and no GCD simplification
        assertThrows(IllegalArgumentException.class, () -> new PhanSo(1, 0), "mauSo=0 must throw");
        assertThrows(IllegalArgumentException.class, () -> new PhanSo(1, -5), "mauSo<0 must throw");
        PhanSo unsimplified = new PhanSo(4, 8);
        assertEquals("4/8", unsimplified.toWire(), "Fraction must preserve raw form without GCD simplification");
        assertEquals(unsimplified, PhanSo.fromWire("4/8"), "fromWire roundtrip");

        assertThrows(IllegalArgumentException.class, () -> PhanSo.generateRandom(0), "count=0 must throw");
        assertThrows(IllegalArgumentException.class, () -> PhanSo.generateRandom(2001), "count=2001 must throw");

        List<PhanSo> sample = List.of(
                new PhanSo(3, 4),
                new PhanSo(-5, 2),
                new PhanSo(6, 9),
                new PhanSo(12, 11),
                new PhanSo(7, 1));
        List<PhanSo> primes = PhanSo.filterPrimeDenominators(sample);
        assertEquals(List.of(new PhanSo(-5, 2), new PhanSo(12, 11)), primes, "filterPrimeDenominators");

        // UdpProtocol PING / PONG / ACK / ERROR / SUBMIT(500) / RESULT(empty)
        byte[] ping = UdpProtocol.buildPing(1700000000L);
        UdpProtocol.ParsedPacket parsedPing = UdpProtocol.parse(ping, ping.length);
        assertEquals(UdpProtocol.CMD_PING, parsedPing.command(), "PING cmd");

        byte[] pong = UdpProtocol.buildPong("ServerReady");
        UdpProtocol.ParsedPacket parsedPong = UdpProtocol.parse(pong, pong.length);
        assertEquals(UdpProtocol.CMD_PONG, parsedPong.command(), "PONG cmd");
        assertEquals("ServerReady", parsedPong.message(), "PONG msg");

        List<PhanSo> batch500 = PhanSo.generateRandom(500);
        byte[] submit500 = UdpProtocol.buildSubmit("B500", batch500);
        UdpProtocol.ParsedPacket parsed500 = UdpProtocol.parse(submit500, submit500.length);
        assertEquals(UdpProtocol.CMD_SUBMIT, parsed500.command(), "SUBMIT cmd");
        assertEquals("B500", parsed500.batchId(), "SUBMIT batchId");
        assertEquals(500, parsed500.count(), "SUBMIT count");
        assertEquals(batch500, parsed500.fractions(), "SUBMIT 500 fractions roundtrip");

        byte[] emptyResult = UdpProtocol.buildResult("B0", 3, List.of());
        UdpProtocol.ParsedPacket parsedEmptyResult = UdpProtocol.parse(emptyResult, emptyResult.length);
        assertEquals(UdpProtocol.CMD_RESULT, parsedEmptyResult.command(), "RESULT empty cmd");
        assertEquals(3, parsedEmptyResult.count(), "RESULT totalCount");
        assertEquals(List.of(), parsedEmptyResult.fractions(), "RESULT empty prime list");
    }

    private static void testSeam2DesCrypto() throws Exception {
        Path tempDir = Files.createTempDirectory("detai11_seam2_");
        try {
            List<PhanSo> fractions = List.of(
                    new PhanSo(2, 3),
                    new PhanSo(-4, 8),
                    new PhanSo(15, 97),
                    new PhanSo(9, 1));

            Path ecbFile = tempDir.resolve("phanso_ecb.dat");
            DesCrypto.EncryptedPayload ecbPayload = DesCrypto.encryptToFile(
                    fractions, ecbFile, "PTIT2026", DesCrypto.Mode.ECB, "12345678");
            assertTrue(!ecbPayload.toHexPreview(16).isBlank(), "Hex preview must not be empty");
            List<PhanSo> ecbDecoded = DesCrypto.decryptFromFile(ecbFile, "PTIT2026", DesCrypto.Mode.ECB, "12345678");
            assertEquals(fractions, ecbDecoded, "ECB file roundtrip");

            Path cbcFile = tempDir.resolve("phanso_cbc.dat");
            DesCrypto.encryptToFile(fractions, cbcFile, "PTIT2026", DesCrypto.Mode.CBC, "87654321");
            List<PhanSo> cbcDecoded = DesCrypto.decryptFromFile(cbcFile, "PTIT2026", DesCrypto.Mode.CBC, "87654321");
            assertEquals(fractions, cbcDecoded, "CBC file roundtrip");

            assertThrows(GeneralSecurityException.class,
                    () -> DesCrypto.decryptFromFile(cbcFile, "WRONGKEY", DesCrypto.Mode.CBC, "87654321"),
                    "Wrong key must throw GeneralSecurityException");
            assertThrows(GeneralSecurityException.class,
                    () -> DesCrypto.decryptFromFile(cbcFile, "PTIT2026", DesCrypto.Mode.ECB, "87654321"),
                    "Mode mismatch must throw GeneralSecurityException");
            assertThrows(IllegalArgumentException.class,
                    () -> DesCrypto.encryptToFile(fractions, ecbFile, "SHORT", DesCrypto.Mode.ECB, "12345678"),
                    "Bad key length must throw IllegalArgumentException");
            assertThrows(IllegalArgumentException.class,
                    () -> DesCrypto.encryptToFile(fractions, cbcFile, "PTIT2026", DesCrypto.Mode.CBC, "BAD"),
                    "Bad IV length in CBC must throw IllegalArgumentException");
        } finally {
            deleteRecursively(tempDir);
        }
    }

    private static void testSeam3Database() throws Exception {
        Path tempDir = Files.createTempDirectory("detai11_seam3_");
        try {
            Path dbPath = tempDir.resolve("test_phanso.db");
            DatabaseManager db = new DatabaseManager(DatabaseManager.DbConfig.defaultSqlite(dbPath));
            db.initSchema();
            db.testConnection();

            List<DatabaseManager.FractionItem> items = List.of(
                    new DatabaseManager.FractionItem(1, 3, 2, true),
                    new DatabaseManager.FractionItem(2, -7, 4, false),
                    new DatabaseManager.FractionItem(3, 5, 11, true));
            long rowId = db.saveIncomingBatch("BATCH_T1", "127.0.0.1:50001", items, "ECB", "AA BB CC");
            assertTrue(rowId > 0, "Inserted batch id > 0");
            db.updateDecryptionOutcome("BATCH_T1", 2, "DECRYPTED_OK");

            List<DatabaseManager.BatchRecord> batches = db.listRecentBatches(10);
            assertEquals(1, batches.size(), "Batch count");
            assertEquals("BATCH_T1", batches.get(0).batchCode(), "Batch code");
            assertEquals(2, batches.get(0).primeCount(), "Prime count");
            assertEquals("DECRYPTED_OK", batches.get(0).status(), "Batch status");

            List<DatabaseManager.FractionItem> loaded = db.listFractionsByBatch("BATCH_T1");
            assertEquals(items, loaded, "Loaded fractions match");

            Path sqliteSql = tempDir.resolve("sqlite.sql");
            Path mysqlSql = tempDir.resolve("mysql.sql");
            db.exportSqlScripts(sqliteSql, mysqlSql);
            assertTrue(Files.size(sqliteSql) > 50, "SQLite SQL exported");
            assertTrue(Files.size(mysqlSql) > 50, "MySQL SQL exported");
            assertTrue(Files.readString(mysqlSql).contains("BATCH_T1"), "MySQL export contains batch data");
        } finally {
            deleteRecursively(tempDir);
        }
    }

    private static void testSeam4UdpEndToEnd() throws Exception {
        Path tempDir = Files.createTempDirectory("detai11_seam4_");
        UdpFractionServer server = null;
        UdpFractionClient client = new UdpFractionClient();
        try {
            // 1. Malformed IPv4 must fail immediately (< 150 ms) with UnknownHostException (0 DNS hang).
            long tBad1Start = System.nanoTime();
            assertThrows(UnknownHostException.class, () -> client.ping("127.0.0.999", 9888, 2000),
                    "Malformed IPv4 127.0.0.999 must throw UnknownHostException");
            long tBad1Ms = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - tBad1Start);
            assertTrue(tBad1Ms < 150, "127.0.0.999 must fail fast (<150ms), took " + tBad1Ms + "ms");

            long tBad2Start = System.nanoTime();
            assertThrows(UnknownHostException.class, () -> client.ping("192.168.1", 9888, 2000),
                    "Incomplete IPv4 192.168.1 must throw UnknownHostException");
            long tBad2Ms = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - tBad2Start);
            assertTrue(tBad2Ms < 150, "192.168.1 must fail fast (<150ms), took " + tBad2Ms + "ms");

            assertThrows(IllegalArgumentException.class, () -> client.ping("127.0.0.1", 0, 500),
                    "Port 0 must throw IllegalArgumentException");
            assertThrows(IllegalArgumentException.class, () -> client.ping("127.0.0.1", 70000, 500),
                    "Port 70000 must throw IllegalArgumentException");

            // 2. Closed port ping must time out cleanly with SocketTimeoutException.
            int unusedPort;
            try (var s = new java.net.DatagramSocket(0)) {
                unusedPort = s.getLocalPort();
            }
            long tClosedStart = System.nanoTime();
            assertThrows(SocketTimeoutException.class, () -> client.ping("127.0.0.1", unusedPort, 300),
                    "Ping to closed port must time out with SocketTimeoutException");
            long tClosedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - tClosedStart);
            System.out.println("[TIMING] Seam4 T4_badIp1=" + tBad1Ms + "ms, T4_badIp2=" + tBad2Ms
                    + "ms, T2_closedPort(300ms)=" + tClosedMs + "ms");

            // 2. Start server on ephemeral port with SQLite + phanso.dat in tempDir.
            Path dbPath = tempDir.resolve("e2e.db");
            Path datPath = tempDir.resolve("phanso.dat");
            DatabaseManager db = new DatabaseManager(DatabaseManager.DbConfig.defaultSqlite(dbPath));
            db.initSchema();

            server = new UdpFractionServer(0, db, datPath);
            server.setEncryptionParams("PTIT2026", DesCrypto.Mode.ECB, "12345678");
            server.setDecryptionParams("PTIT2026", DesCrypto.Mode.ECB, "12345678");
            server.setAutoDecryptOnReceive(true);
            server.start();

            int port = server.getPort();
            String pongInfo = client.ping("127.0.0.1", port, 2000);
            assertTrue(pongInfo != null && !pongInfo.isBlank(), "Open port ping must return PONG info");

            BlockingQueue<UdpProtocol.ParsedPacket> packets = new LinkedBlockingQueue<>();
            BlockingQueue<Exception> errors = new LinkedBlockingQueue<>();
            client.startListening(packets::add, errors::add);

            // 3. Auto-decrypt returns ACK then exact prime-denominator fractions.
            List<PhanSo> batch1 = List.of(
                    new PhanSo(1, 2),
                    new PhanSo(4, 8),
                    new PhanSo(-3, 5),
                    new PhanSo(7, 9));
            String b1Id = client.sendFractions(batch1);
            UdpProtocol.ParsedPacket p1 = packets.poll(3, TimeUnit.SECONDS);
            UdpProtocol.ParsedPacket p2 = packets.poll(3, TimeUnit.SECONDS);
            assertTrue(p1 != null && p2 != null, "Expected ACK and RESULT for auto-decrypt batch");
            assertEquals(UdpProtocol.CMD_ACK, p1.command(), "First packet is ACK");
            assertEquals(b1Id, p1.batchId(), "ACK batchId");
            assertEquals(UdpProtocol.CMD_RESULT, p2.command(), "Second packet is RESULT");
            assertEquals(List.of(new PhanSo(1, 2), new PhanSo(-3, 5)), p2.fractions(), "Exact prime fractions");
            assertTrue(Files.exists(datPath), "phanso.dat exists on disk");

            // 4. Manual 2-step decrypt holds until decryptDatAndSendToClient; wrong key sends ERROR, right key sends RESULT.
            server.setAutoDecryptOnReceive(false);
            server.setEncryptionParams("PTIT2026", DesCrypto.Mode.CBC, "87654321");
            List<PhanSo> batch2 = List.of(new PhanSo(5, 11), new PhanSo(6, 4), new PhanSo(-1, 3));
            String b2Id = client.sendFractions(batch2);

            UdpProtocol.ParsedPacket ack2 = packets.poll(3, TimeUnit.SECONDS);
            assertTrue(ack2 != null && UdpProtocol.CMD_ACK.equals(ack2.command()), "Expected ACK for manual batch");
            assertTrue(packets.poll(300, TimeUnit.MILLISECONDS) == null,
                    "Manual mode must hold until UI triggers decryptDatAndSendToClient");

            // Wrong key attempt
            UdpFractionServer srvRef = server;
            assertThrows(GeneralSecurityException.class,
                    () -> srvRef.decryptDatAndSendToClient("WRONGKEY", DesCrypto.Mode.CBC, "87654321"),
                    "Wrong key decryption must throw GeneralSecurityException");
            UdpProtocol.ParsedPacket errPkt = packets.poll(3, TimeUnit.SECONDS);
            assertTrue(errPkt != null && UdpProtocol.CMD_ERROR.equals(errPkt.command()),
                    "Wrong key must send ERROR packet to client");
            assertEquals(b2Id, errPkt.batchId(), "ERROR batchId");

            // Right key attempt
            server.decryptDatAndSendToClient("PTIT2026", DesCrypto.Mode.CBC, "87654321");
            UdpProtocol.ParsedPacket res2 = packets.poll(3, TimeUnit.SECONDS);
            assertTrue(res2 != null && UdpProtocol.CMD_RESULT.equals(res2.command()),
                    "Right key must send RESULT packet to client");
            assertEquals(List.of(new PhanSo(5, 11), new PhanSo(-1, 3)), res2.fractions(), "Batch 2 prime fractions");
            assertTrue(errors.isEmpty(), "Client listener must have zero unexpected errors");
        } finally {
            client.disconnect();
            if (server != null) {
                server.stop();
            }
            deleteRecursively(tempDir);
        }
    }

    private static void testWebMonitorHttp() throws Exception {
        Path tempDir = Files.createTempDirectory("detai11_web_");
        WebMonitorServer monitor = null;
        try {
            Path dbPath = tempDir.resolve("web.db");
            Path datPath = tempDir.resolve("phanso.dat");
            Path slidesDir = tempDir.resolve("slides");
            Files.createDirectories(slidesDir);
            Files.writeString(slidesDir.resolve("index.html"), "<html><body>Slides OK</body></html>");

            DatabaseManager db = new DatabaseManager(DatabaseManager.DbConfig.defaultSqlite(dbPath));
            db.initSchema();
            List<PhanSo> sample = List.of(new PhanSo(3, 5), new PhanSo(4, 9));
            DesCrypto.EncryptedPayload payload = DesCrypto.encryptToFile(
                    sample, datPath, "PTIT2026", DesCrypto.Mode.ECB, "12345678");
            db.saveIncomingBatch("WEB_B1", "127.0.0.1:51000",
                    List.of(
                            new DatabaseManager.FractionItem(1, 3, 5, true),
                            new DatabaseManager.FractionItem(2, 4, 9, false)),
                    "ECB", payload.toHexPreview(16));
            db.updateDecryptionOutcome("WEB_B1", 1, "DECRYPTED_OK");

            monitor = new WebMonitorServer(0, db, datPath, slidesDir);
            monitor.start();
            String base = "http://127.0.0.1:" + monitor.getPort();
            HttpClient http = HttpClient.newHttpClient();

            HttpResponse<String> rootRes = http.send(
                    HttpRequest.newBuilder(URI.create(base + "/")).GET().build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(200, rootRes.statusCode(), "GET / status");
            assertTrue(rootRes.body().contains("Live UDP"), "GET / dashboard title");

            HttpResponse<String> stateRes = http.send(
                    HttpRequest.newBuilder(URI.create(base + "/api/state")).GET().build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(200, stateRes.statusCode(), "GET /api/state status");
            assertTrue(stateRes.body().contains("WEB_B1"), "/api/state contains batch");
            assertTrue(stateRes.body().contains("\"exists\":true"), "/api/state sees phanso.dat");

            HttpResponse<String> slideRes = http.send(
                    HttpRequest.newBuilder(URI.create(base + "/slides/")).GET().build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(200, slideRes.statusCode(), "GET /slides/ status");
            assertTrue(slideRes.body().contains("Slides OK"), "GET /slides/ content");

            HttpResponse<String> traversalRes = http.send(
                    HttpRequest.newBuilder(URI.create(base + "/slides/../web.db")).GET().build(),
                    HttpResponse.BodyHandlers.ofString());
            assertTrue(traversalRes.statusCode() == 403 || traversalRes.statusCode() == 404,
                    "Path traversal must be blocked (403/404), got " + traversalRes.statusCode());
        } finally {
            if (monitor != null) {
                monitor.stop();
            }
            deleteRecursively(tempDir);
        }
    }

    private static void testSeam6LiveMysqlUdpRoundtrip() throws Exception {
        seam6Skipped = false;
        try (Socket probe = new Socket()) {
            probe.connect(new InetSocketAddress("127.0.0.1", 3306), 400);
        } catch (IOException unreachable) {
            seam6Skipped = true;
            skippedCount++;
            System.out.println("[SKIP] Seam 6: MySQL localhost:3306 chưa bật trên máy hiện tại (SQLite & kịch bản phanso_mysql.sql đã kiểm tra ở Seam 3).");
            return;
        }

        Path tempDir = Files.createTempDirectory("detai11_seam6_");
        Path datPath = tempDir.resolve("phanso_mysql_test.dat");
        String testBatchId = "TEST-MYSQL-" + System.currentTimeMillis();
        String jdbcUrl = "jdbc:mysql://localhost:3306/ltm_detai11?useUnicode=true&characterEncoding=UTF-8&allowPublicKeyRetrieval=true&useSSL=false";

        DatabaseManager db = new DatabaseManager(
                DatabaseManager.DbConfig.mysql("localhost", 3306, "ltm_detai11", "ptit", "123456"));
        try {
            db.testConnection();
            db.initSchema();
        } catch (Exception unavailable) {
            seam6Skipped = true;
            skippedCount++;
            System.out.println("[SKIP] Seam 6: MySQL localhost:3306 chưa bật hoặc chưa cấp quyền 'ptit'@'localhost' trên máy hiện tại (SQLite & kịch bản phanso_mysql.sql đã kiểm tra ở Seam 3).");
            deleteRecursively(tempDir);
            return;
        }

        UdpFractionServer server = new UdpFractionServer(0, db, datPath);
        UdpFractionClient client = new UdpFractionClient();
        try {
            server.setEncryptionParams("PTIT2026", DesCrypto.Mode.CBC, "12345678");
            server.setDecryptionParams("PTIT2026", DesCrypto.Mode.CBC, "12345678");
            server.setAutoDecryptOnReceive(true);
            server.start();

            String pong = client.ping("127.0.0.1", server.getPort(), 2000);
            assertTrue(pong.contains("MYSQL"), "PONG reports MYSQL engine: " + pong);

            BlockingQueue<UdpProtocol.ParsedPacket> packets = new LinkedBlockingQueue<>();
            client.startListening(packets::add, err -> {
                throw new RuntimeException("Client listener error", err);
            });

            List<PhanSo> input = List.of(
                    new PhanSo(3, 2),
                    new PhanSo(-5, 4),
                    new PhanSo(7, 11),
                    new PhanSo(8, 9),
                    new PhanSo(1, 97));
            List<PhanSo> expectedPrimes = List.of(new PhanSo(3, 2), new PhanSo(7, 11), new PhanSo(1, 97));

            client.sendFractions(testBatchId, input);
            UdpProtocol.ParsedPacket ack = packets.poll(3, TimeUnit.SECONDS);
            UdpProtocol.ParsedPacket res = packets.poll(3, TimeUnit.SECONDS);
            assertTrue(ack != null && UdpProtocol.CMD_ACK.equals(ack.command()), "Expected ACK for MySQL batch");
            assertTrue(res != null && UdpProtocol.CMD_RESULT.equals(res.command()), "Expected RESULT for MySQL batch");
            assertEquals(expectedPrimes, res.fractions(), "RESULT prime fractions match");

            DatabaseManager.BatchRecord savedBatch = db.listRecentBatches(10).stream()
                    .filter(b -> testBatchId.equals(b.batchCode()))
                    .findFirst()
                    .orElseThrow(() -> new AssertionError("Test batch not found in live MySQL: " + testBatchId));
            assertEquals("DECRYPTED_OK", savedBatch.status(), "MySQL batch status");
            assertEquals(3, savedBatch.primeCount(), "MySQL prime count");
            assertEquals(5, savedBatch.totalCount(), "MySQL total count");

            List<DatabaseManager.FractionItem> storedFractions = db.listFractionsByBatch(testBatchId);
            assertEquals(5, storedFractions.size(), "MySQL stored fractions size");
        } finally {
            client.disconnect();
            server.stop();
            try (Connection conn = DriverManager.getConnection(jdbcUrl, "ptit", "123456")) {
                try (PreparedStatement ps = conn.prepareStatement("DELETE FROM request_batches WHERE batch_code = ?")) {
                    ps.setString(1, testBatchId);
                    ps.executeUpdate();
                }
                try (Statement st = conn.createStatement();
                        ResultSet rsB = st.executeQuery("SELECT COUNT(*) FROM request_batches")) {
                    rsB.next();
                    assertEquals(3, rsB.getInt(1), "Pristine MySQL request_batches count must remain 3");
                }
                try (Statement st = conn.createStatement();
                        ResultSet rsF = st.executeQuery("SELECT COUNT(*) FROM fractions")) {
                    rsF.next();
                    assertEquals(57, rsF.getInt(1), "Pristine MySQL fractions count must remain 57");
                }
            }
            deleteRecursively(tempDir);
        }
    }

    @FunctionalInterface
    interface ThrowingRunnable {
        void run() throws Exception;
    }

    static void assertTrue(boolean cond, String msg) {
        if (!cond) {
            throw new AssertionError(msg);
        }
    }

    static void assertFalse(boolean cond, String msg) {
        if (cond) {
            throw new AssertionError(msg);
        }
    }

    static void assertEquals(Object expected, Object actual, String msg) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError(msg + " (expected=" + expected + ", actual=" + actual + ")");
        }
    }

    static void assertThrows(Class<? extends Throwable> expected, ThrowingRunnable action, String msg) {
        try {
            action.run();
        } catch (Throwable ex) {
            if (expected.isInstance(ex)) {
                return;
            }
            throw new AssertionError(msg + " (expected " + expected.getSimpleName() + ", got " + ex.getClass().getSimpleName() + ")", ex);
        }
        throw new AssertionError(msg + " (no exception thrown)");
    }

    static void deleteRecursively(Path dir) {
        try (var walk = Files.walk(dir)) {
            walk.sorted((a, b) -> b.compareTo(a)).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (Exception ignored) {
                }
            });
        } catch (Exception ignored) {
        }
    }
}

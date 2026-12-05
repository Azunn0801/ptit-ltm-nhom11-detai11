package ptit.ltm.detai11;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import ptit.ltm.detai11.client.ClientFrame;
import ptit.ltm.detai11.client.UdpFractionClient;
import ptit.ltm.detai11.core.DesCrypto;
import ptit.ltm.detai11.core.PhanSo;
import ptit.ltm.detai11.core.UdpProtocol;
import ptit.ltm.detai11.db.DatabaseManager;
import ptit.ltm.detai11.server.ServerFrame;
import ptit.ltm.detai11.server.UdpFractionServer;

/**
 * Executes 3 real localhost UDP + DES + SQLite batches, exports SQL scripts,
 * and captures crisp 1100x700 PNG screenshots of ServerFrame and ClientFrame.
 */
public final class DemoCaptureRunner {

    private static final int CAPTURE_WIDTH = 1100;
    private static final int CAPTURE_HEIGHT = 700;

    private DemoCaptureRunner() {
    }

    public static void main(String[] args) throws Exception {
        Path dbPath = Path.of("data", "phanso.db");
        Path datPath = Path.of("phanso.dat");
        Path slidesPath = Path.of("slides");
        Path sqliteSqlOut = Path.of("database", "phanso_sqlite.sql");
        Path mysqlSqlOut = Path.of("database", "phanso_mysql.sql");
        Path diagramsDir = Path.of("docs", "diagrams");
        Files.createDirectories(diagramsDir);
        Files.deleteIfExists(dbPath);
        Files.deleteIfExists(datPath);

        DatabaseManager db = new DatabaseManager(DatabaseManager.DbConfig.defaultSqlite(dbPath));
        db.initSchema();

        List<String> serverLogs = new ArrayList<>();
        UdpFractionServer server = new UdpFractionServer(0, db, datPath);
        server.setListener(new UdpFractionServer.ServerListener() {
            @Override
            public void onLog(String message) {
                synchronized (serverLogs) {
                    serverLogs.add(message);
                }
            }
        });

        UdpFractionClient client = new UdpFractionClient();
        try {
            server.start();
            int udpPort = server.getPort();
            String pongInfo = client.ping("127.0.0.1", udpPort, 2000);
            int clientLocalPort = client.getLocalPort();

            BlockingQueue<UdpProtocol.ParsedPacket> queue = new LinkedBlockingQueue<>();
            client.startListening(queue::add, err -> {
                throw new RuntimeException("Client listener error", err);
            });

            // Batch 1: n=12, DES/ECB, auto-decrypt
            server.setEncryptionParams("PTIT2026", DesCrypto.Mode.ECB, "12345678");
            server.setDecryptionParams("PTIT2026", DesCrypto.Mode.ECB, "12345678");
            server.setAutoDecryptOnReceive(true);
            List<PhanSo> b1Sent = PhanSo.generateRandom(12);
            String b1Id = "DEMO-ECB-01";
            client.sendFractions(b1Id, b1Sent);
            awaitPacket(queue, UdpProtocol.CMD_ACK, b1Id);
            UdpProtocol.ParsedPacket b1Res = awaitPacket(queue, UdpProtocol.CMD_RESULT, b1Id);
            System.out.println("[DEMO] Batch 1 (" + b1Id + "): " + b1Res.fractions().size() + "/" + b1Sent.size() + " primes");

            // Batch 2: n=20, DES/CBC, manual mode (wrong key -> capture -> right key)
            server.setAutoDecryptOnReceive(false);
            server.setEncryptionParams("PTIT2026", DesCrypto.Mode.CBC, "87654321");
            List<PhanSo> b2Sent = PhanSo.generateRandom(20);
            String b2Id = "DEMO-CBC-02";
            client.sendFractions(b2Id, b2Sent);
            awaitPacket(queue, UdpProtocol.CMD_ACK, b2Id);

            String wrongKeyReason = "";
            try {
                server.decryptDatAndSendToClient("SAIKHOA1", DesCrypto.Mode.CBC, "87654321");
                throw new AssertionError("Expected GeneralSecurityException for wrong key SAIKHOA1");
            } catch (GeneralSecurityException expected) {
                wrongKeyReason = expected.getMessage();
            }
            UdpProtocol.ParsedPacket b2Err = awaitPacket(queue, UdpProtocol.CMD_ERROR, b2Id);
            System.out.println("[DEMO] Batch 2 wrong-key ERROR captured: " + b2Err.message());

            DesCrypto.EncryptedPayload b2Payload = DesCrypto.readEncryptedFile(datPath);
            captureServerFrame(
                    dbPath, datPath, slidesPath,
                    udpPort, 8091,
                    "PTIT2026", DesCrypto.Mode.CBC, "87654321", "SAIKHOA1", false,
                    b2Payload.toHexPreview(64),
                    List.of(), List.of(),
                    "Lỗi giải mã lô " + b2Id + ": " + wrongKeyReason,
                    snapshotLogs(serverLogs),
                    diagramsDir.resolve("swing_wrong_key_real.png"));

            // Now decrypt Batch 2 with the correct key
            server.decryptDatAndSendToClient("PTIT2026", DesCrypto.Mode.CBC, "87654321");
            UdpProtocol.ParsedPacket b2Res = awaitPacket(queue, UdpProtocol.CMD_RESULT, b2Id);
            System.out.println("[DEMO] Batch 2 (" + b2Id + ") right-key: " + b2Res.fractions().size() + "/" + b2Sent.size() + " primes");

            // Batch 3: n=25, DES/ECB, auto-decrypt (leaves phanso.dat with Batch 3 ciphertext)
            server.setAutoDecryptOnReceive(true);
            server.setEncryptionParams("PTIT2026", DesCrypto.Mode.ECB, "12345678");
            server.setDecryptionParams("PTIT2026", DesCrypto.Mode.ECB, "12345678");
            List<PhanSo> b3Sent = PhanSo.generateRandom(25);
            String b3Id = "DEMO-ECB-03";
            client.sendFractions(b3Id, b3Sent);
            awaitPacket(queue, UdpProtocol.CMD_ACK, b3Id);
            UdpProtocol.ParsedPacket b3Res = awaitPacket(queue, UdpProtocol.CMD_RESULT, b3Id);
            System.out.println("[DEMO] Batch 3 (" + b3Id + "): " + b3Res.fractions().size() + "/" + b3Sent.size() + " primes");

            // Export SQL scripts from real DB
            db.exportSqlScripts(sqliteSqlOut, mysqlSqlOut);
            System.out.println("[DEMO] Exported SQL scripts to " + sqliteSqlOut + " & " + mysqlSqlOut);

            DesCrypto.EncryptedPayload b3Payload = DesCrypto.readEncryptedFile(datPath);
            captureServerFrame(
                    dbPath, datPath, slidesPath,
                    udpPort, 8091,
                    "PTIT2026", DesCrypto.Mode.ECB, "12345678", "PTIT2026", true,
                    b3Payload.toHexPreview(64),
                    b3Sent, b3Res.fractions(),
                    "",
                    snapshotLogs(serverLogs),
                    diagramsDir.resolve("swing_server_real.png"));

            captureClientFrame(
                    "127.0.0.1", udpPort, clientLocalPort,
                    b3Id, b3Sent, b3Res.fractions(),
                    "Nhận RESULT lô " + b3Id + ": " + b3Res.fractions().size() + "/" + b3Sent.size()
                            + " phân số có mẫu nguyên tố (" + pongInfo + ").",
                    diagramsDir.resolve("swing_client_real.png"));

            System.out.println("[DEMO] Captured PNGs in " + diagramsDir);
        } finally {
            client.disconnect();
            server.stop();
        }
        System.exit(0);
    }

    private static UdpProtocol.ParsedPacket awaitPacket(
            BlockingQueue<UdpProtocol.ParsedPacket> queue, String expectedCmd, String expectedBatchId)
            throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) {
            UdpProtocol.ParsedPacket pkt = queue.poll(200, TimeUnit.MILLISECONDS);
            if (pkt != null && expectedCmd.equals(pkt.command()) && expectedBatchId.equals(pkt.batchId())) {
                return pkt;
            }
        }
        throw new IllegalStateException("Timeout waiting for " + expectedCmd + " of batch " + expectedBatchId);
    }

    private static List<String> snapshotLogs(List<String> serverLogs) {
        synchronized (serverLogs) {
            return List.copyOf(serverLogs);
        }
    }

    private static void captureServerFrame(
            Path dbPath,
            Path datPath,
            Path slidesPath,
            int udpPort,
            int webPort,
            String encKey,
            DesCrypto.Mode mode,
            String iv,
            String decKey,
            boolean autoDecrypt,
            String hexPreview,
            List<PhanSo> decoded,
            List<PhanSo> primes,
            String errorMsg,
            List<String> logs,
            Path outPng) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            try {
                UIManager.setLookAndFeel(UIManager.getCrossPlatformLookAndFeelClassName());
            } catch (Exception ignored) {
            }
            ServerFrame frame = new ServerFrame(dbPath, datPath, slidesPath);
            frame.setShowModalDialogs(false);
            frame.loadRealSnapshot(
                    udpPort, webPort, encKey, mode, iv, decKey, autoDecrypt,
                    hexPreview, decoded, primes, errorMsg, logs);
            renderFrameToPng(frame, outPng);
            frame.dispose();
        });
    }

    private static void captureClientFrame(
            String host,
            int port,
            int localPort,
            String batchId,
            List<PhanSo> sent,
            List<PhanSo> primes,
            String statusText,
            Path outPng) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            try {
                UIManager.setLookAndFeel(UIManager.getCrossPlatformLookAndFeelClassName());
            } catch (Exception ignored) {
            }
            ClientFrame frame = new ClientFrame();
            frame.setShowModalDialogs(false);
            frame.loadSessionSnapshot(host, port, localPort, batchId, sent, primes, statusText);
            renderFrameToPng(frame, outPng);
            frame.dispose();
        });
    }

    private static void renderFrameToPng(JFrame frame, Path outPng) {
        try {
            frame.setSize(CAPTURE_WIDTH, CAPTURE_HEIGHT);
            frame.addNotify();
            frame.validate();
            frame.getRootPane().setBounds(0, 0, CAPTURE_WIDTH, CAPTURE_HEIGHT);
            layoutTree(frame.getRootPane());

            BufferedImage img = new BufferedImage(CAPTURE_WIDTH, CAPTURE_HEIGHT, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g2 = img.createGraphics();
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            javax.swing.RepaintManager rm = javax.swing.RepaintManager.currentManager(frame.getRootPane());
            boolean wasDb = rm.isDoubleBufferingEnabled();
            rm.setDoubleBufferingEnabled(false);
            try {
                frame.getRootPane().paint(g2);
            } finally {
                rm.setDoubleBufferingEnabled(wasDb);
            }
            g2.dispose();
            ImageIO.write(img, "PNG", outPng.toFile());
        } catch (Exception ex) {
            throw new RuntimeException("Failed to capture PNG: " + outPng, ex);
        }
    }

    private static void layoutTree(java.awt.Component c) {
        c.doLayout();
        if (c instanceof java.awt.Container container) {
            for (java.awt.Component child : container.getComponents()) {
                layoutTree(child);
            }
        }
    }
}

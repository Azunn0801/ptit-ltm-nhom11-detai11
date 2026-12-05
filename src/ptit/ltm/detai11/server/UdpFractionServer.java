package ptit.ltm.detai11.server;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import ptit.ltm.detai11.core.DesCrypto;
import ptit.ltm.detai11.core.PhanSo;
import ptit.ltm.detai11.core.UdpProtocol;
import ptit.ltm.detai11.db.DatabaseManager;

/**
 * UDP server handling PING/PONG handshake, SUBMIT persistence, DES phanso.dat encryption,
 * and automatic or manual 2-step decryption with prime-denominator filtering.
 */
public final class UdpFractionServer implements AutoCloseable {

    public static final int DEFAULT_PORT = 9888;

    public interface ServerListener {
        default void onLog(String message) {}

        default void onBatchReceived(
                String batchId,
                String clientEndpoint,
                List<PhanSo> received,
                DesCrypto.EncryptedPayload payload) {}

        default void onDecrypted(String batchId, List<PhanSo> decoded, List<PhanSo> primes) {}

        default void onDecryptError(String batchId, String reason) {}
    }

    public record DecryptionOutcome(String batchId, List<PhanSo> decoded, List<PhanSo> primes) {}

    private int port;
    private volatile DatabaseManager dbManager;
    private final Path datFilePath;
    private final Object cryptoLock = new Object();
    private final Object sendLock = new Object();

    private volatile ServerListener listener = new ServerListener() {};
    private volatile boolean running;
    private DatagramSocket socket;
    private Thread workerThread;

    private volatile String encryptionKey = "PTIT2026";
    private volatile DesCrypto.Mode encryptionMode = DesCrypto.Mode.ECB;
    private volatile String encryptionIv = "12345678";

    private volatile String decryptionKey = "PTIT2026";
    private volatile DesCrypto.Mode decryptionMode = DesCrypto.Mode.ECB;
    private volatile String decryptionIv = "12345678";
    private volatile boolean autoDecryptOnReceive = true;

    private volatile InetSocketAddress latestClientAddress;
    private volatile String latestBatchId = "";

    public UdpFractionServer(int port, DatabaseManager dbManager, Path datFilePath) {
        if (port < 0 || port > 65535) {
            throw new IllegalArgumentException("Cổng UDP không hợp lệ: " + port);
        }
        this.port = port;
        this.dbManager = Objects.requireNonNull(dbManager, "dbManager không được null.");
        this.datFilePath = Objects.requireNonNull(datFilePath, "datFilePath không được null.");
    }

    public void setListener(ServerListener listener) {
        this.listener = listener == null ? new ServerListener() {} : listener;
    }

    public void setDbManager(DatabaseManager dbManager) {
        this.dbManager = Objects.requireNonNull(dbManager, "dbManager không được null.");
    }

    public DatabaseManager getDbManager() {
        return dbManager;
    }

    public Path getDatFilePath() {
        return datFilePath;
    }

    public void setPort(int port) {
        if (running) {
            throw new IllegalStateException("Không thể đổi cổng khi UDP Server đang chạy.");
        }
        if (port < 0 || port > 65535) {
            throw new IllegalArgumentException("Cổng UDP không hợp lệ: " + port);
        }
        this.port = port;
    }

    public int getPort() {
        DatagramSocket s = socket;
        return (s != null && !s.isClosed()) ? s.getLocalPort() : port;
    }

    public boolean isRunning() {
        return running;
    }

    public void setEncryptionParams(String key, DesCrypto.Mode mode, String iv) {
        this.encryptionKey = key == null ? "" : key;
        this.encryptionMode = Objects.requireNonNull(mode, "mode không được null.");
        this.encryptionIv = iv == null ? "" : iv;
    }

    public void setDecryptionParams(String key, DesCrypto.Mode mode, String iv) {
        this.decryptionKey = key == null ? "" : key;
        this.decryptionMode = Objects.requireNonNull(mode, "mode không được null.");
        this.decryptionIv = iv == null ? "" : iv;
    }

    public void setAutoDecryptOnReceive(boolean autoDecrypt) {
        this.autoDecryptOnReceive = autoDecrypt;
    }

    public boolean isAutoDecryptOnReceive() {
        return autoDecryptOnReceive;
    }

    public String getLatestBatchId() {
        return latestBatchId;
    }

    public InetSocketAddress getLatestClientAddress() {
        return latestClientAddress;
    }

    public synchronized void start() throws IOException {
        if (running) {
            return;
        }
        DatagramSocket bound = new DatagramSocket(port);
        this.socket = bound;
        this.running = true;
        Thread t = new Thread(this::receiveLoop, "udp-fraction-server-" + bound.getLocalPort());
        t.setDaemon(true);
        this.workerThread = t;
        t.start();
        log("UDP Server lắng nghe trên 0.0.0.0:" + bound.getLocalPort());
    }

    public synchronized void stop() {
        running = false;
        DatagramSocket s = socket;
        socket = null;
        if (s != null && !s.isClosed()) {
            s.close();
        }
        Thread t = workerThread;
        workerThread = null;
        if (t != null && t != Thread.currentThread()) {
            t.interrupt();
        }
        log("UDP Server đã dừng.");
    }

    @Override
    public void close() {
        stop();
    }

    public DecryptionOutcome decryptDatAndSendToClient(
            String decryptKey, DesCrypto.Mode decryptMode, String decryptIv) throws Exception {
        return decryptDatAndSendToClient(latestBatchId, latestClientAddress, decryptKey, decryptMode, decryptIv);
    }

    public DecryptionOutcome decryptDatAndSendToClient(
            String batchId,
            InetSocketAddress target,
            String decryptKey,
            DesCrypto.Mode decryptMode,
            String decryptIv) throws Exception {
        String effectiveBatchId = (batchId == null || batchId.isBlank()) ? "MANUAL" : batchId.trim();
        synchronized (cryptoLock) {
            try {
                if (!Files.exists(datFilePath)) {
                    throw new IOException("Không tìm thấy tệp bản mã: " + datFilePath);
                }
                List<PhanSo> decoded = DesCrypto.decryptFromFile(datFilePath, decryptKey, decryptMode, decryptIv);
                List<PhanSo> primes = PhanSo.filterPrimeDenominators(decoded);

                if (batchId != null && !batchId.isBlank()) {
                    dbManager.updateDecryptionOutcome(effectiveBatchId, primes.size(), "DECRYPTED_OK");
                }
                if (target != null) {
                    byte[] resultPacket = UdpProtocol.buildResult(effectiveBatchId, decoded.size(), primes);
                    sendPacket(resultPacket, target);
                }
                log("Giải mã thành công lô " + effectiveBatchId + ": " + primes.size() + "/" + decoded.size()
                        + " phân số mẫu nguyên tố.");
                listener.onDecrypted(effectiveBatchId, decoded, primes);
                return new DecryptionOutcome(effectiveBatchId, decoded, primes);
            } catch (Exception ex) {
                String reason = ex.getMessage() == null || ex.getMessage().isBlank()
                        ? ex.getClass().getSimpleName()
                        : ex.getMessage();
                if (batchId != null && !batchId.isBlank()) {
                    try {
                        dbManager.updateDecryptionOutcome(effectiveBatchId, 0, "DECRYPT_ERROR");
                    } catch (Exception dbEx) {
                        log("Cảnh báo cập nhật trạng thái DECRYPT_ERROR vào DB thất bại: " + dbEx.getMessage());
                    }
                }
                if (target != null) {
                    try {
                        sendPacket(UdpProtocol.buildError(effectiveBatchId, reason), target);
                    } catch (IOException sendEx) {
                        log("Không thể gửi gói ERROR tới Client: " + sendEx.getMessage());
                    }
                }
                log("Lỗi giải mã lô " + effectiveBatchId + ": " + reason);
                listener.onDecryptError(effectiveBatchId, reason);
                throw ex;
            }
        }
    }

    private void receiveLoop() {
        byte[] buffer = new byte[UdpProtocol.MAX_DATAGRAM_BYTES];
        while (running) {
            DatagramSocket s = socket;
            if (s == null || s.isClosed()) {
                break;
            }
            try {
                DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                s.receive(packet);
                InetSocketAddress sender = new InetSocketAddress(packet.getAddress(), packet.getPort());
                handleDatagram(packet.getData(), packet.getLength(), sender);
            } catch (SocketException ex) {
                if (running) {
                    log("Lỗi socket UDP Server: " + ex.getMessage());
                }
                break;
            } catch (Exception ex) {
                log("Lỗi xử lý gói tin UDP: " + ex.getMessage());
            }
        }
    }

    private void handleDatagram(byte[] data, int length, InetSocketAddress sender) {
        UdpProtocol.ParsedPacket parsed;
        try {
            parsed = UdpProtocol.parse(data, length);
        } catch (Exception ex) {
            log("Gói tin không hợp lệ từ " + sender + ": " + ex.getMessage());
            try {
                sendPacket(UdpProtocol.buildError("", ex.getMessage()), sender);
            } catch (IOException ignored) {
            }
            return;
        }

        switch (parsed.command()) {
            case UdpProtocol.CMD_PING -> handlePing(sender);
            case UdpProtocol.CMD_SUBMIT -> handleSubmit(parsed, sender);
            default -> log("Bỏ qua lệnh không mong đợi trên Server: " + parsed.command());
        }
    }

    private void handlePing(InetSocketAddress sender) {
        String info = "PTIT-DeTai11-UDP|port=" + getPort() + "|db=" + dbManager.getConfig().engine().name();
        try {
            sendPacket(UdpProtocol.buildPong(info), sender);
            log("PING <- " + formatEndpoint(sender) + " -> PONG");
        } catch (IOException ex) {
            log("Gửi PONG thất bại tới " + formatEndpoint(sender) + ": " + ex.getMessage());
        }
    }

    private void handleSubmit(UdpProtocol.ParsedPacket parsed, InetSocketAddress sender) {
        String batchId = parsed.batchId();
        List<PhanSo> fractions = parsed.fractions();
        String endpoint = formatEndpoint(sender);
        latestClientAddress = sender;
        latestBatchId = batchId;

        DesCrypto.EncryptedPayload payload;
        synchronized (cryptoLock) {
            try {
                payload = DesCrypto.encryptToFile(fractions, datFilePath, encryptionKey, encryptionMode, encryptionIv);
                List<DatabaseManager.FractionItem> items = new ArrayList<>(fractions.size());
                for (int i = 0; i < fractions.size(); i++) {
                    PhanSo ps = fractions.get(i);
                    items.add(new DatabaseManager.FractionItem(i + 1, ps.tuSo(), ps.mauSo(), ps.hasPrimeDenominator()));
                }
                dbManager.saveIncomingBatch(
                        batchId,
                        endpoint,
                        items,
                        encryptionMode.name(),
                        payload.toHexPreview(32));
                dbManager.updateDecryptionOutcome(batchId, 0, "ENCRYPTED_PENDING");

                sendPacket(UdpProtocol.buildAck(batchId, "Saved & encrypted phanso.dat"), sender);
                log("Nhận SUBMIT lô " + batchId + " (" + fractions.size() + " phân số) từ " + endpoint
                        + " -> đã ghi " + datFilePath.getFileName() + " [" + encryptionMode + "]");
                listener.onBatchReceived(batchId, endpoint, fractions, payload);
            } catch (Exception ex) {
                String reason = "Lỗi lưu/mã hóa lô " + batchId + ": " + ex.getMessage();
                log(reason);
                try {
                    sendPacket(UdpProtocol.buildError(batchId, reason), sender);
                } catch (IOException ignored) {
                }
                listener.onDecryptError(batchId, reason);
                return;
            }
        }

        if (autoDecryptOnReceive) {
            try {
                decryptDatAndSendToClient(batchId, sender, decryptionKey, decryptionMode, decryptionIv);
            } catch (Exception ignored) {
                // Already logged, recorded in DB as DECRYPT_ERROR, sent ERROR packet, and notified UI listener.
            }
        }
    }

    private void sendPacket(byte[] payload, InetSocketAddress target) throws IOException {
        DatagramSocket s = socket;
        if (s == null || s.isClosed()) {
            throw new IOException("UDP Server socket chưa mở.");
        }
        DatagramPacket packet = new DatagramPacket(payload, payload.length, target.getAddress(), target.getPort());
        synchronized (sendLock) {
            s.send(packet);
        }
    }

    private void log(String msg) {
        listener.onLog(msg);
    }

    private static String formatEndpoint(InetSocketAddress addr) {
        return addr.getAddress().getHostAddress() + ":" + addr.getPort();
    }

    /**
     * Lists active non-loopback IPv4 addresses on this machine, with 127.0.0.1 appended.
     */
    public static List<String> listLocalIpv4Addresses() {
        List<String> addresses = new ArrayList<>();
        try {
            for (NetworkInterface nif : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!nif.isUp() || nif.isLoopback() || nif.isVirtual()) {
                    continue;
                }
                for (InetAddress addr : Collections.list(nif.getInetAddresses())) {
                    if (addr instanceof Inet4Address ipv4 && !ipv4.isLoopbackAddress()) {
                        String host = ipv4.getHostAddress();
                        if (!addresses.contains(host)) {
                            addresses.add(host);
                        }
                    }
                }
            }
        } catch (SocketException ignored) {
        }
        if (!addresses.contains("127.0.0.1")) {
            addresses.add("127.0.0.1");
        }
        return List.copyOf(addresses);
    }
}

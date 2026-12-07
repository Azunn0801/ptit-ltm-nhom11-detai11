package ptit.ltm.detai11.client;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import ptit.ltm.detai11.core.PhanSo;
import ptit.ltm.detai11.core.UdpProtocol;

/**
 * UDP client holding a single bound DatagramSocket across PING/PONG handshake,
 * SUBMIT transmission, and asynchronous RESULT/ERROR listening.
 */
public final class UdpFractionClient implements AutoCloseable {

    private static final AtomicInteger BATCH_SEQ = new AtomicInteger(1);
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HHmmss");

    private final Object sendLock = new Object();
    private DatagramSocket socket;
    private InetSocketAddress remoteAddress;
    private Thread listenerThread;
    private volatile boolean listening;

    public String ping(String host, int port, int timeoutMs) throws IOException {
        if (host == null || host.isBlank()) {
            throw new IllegalArgumentException("Địa chỉ máy chủ không được để trống.");
        }
        if (port < 1 || port > 65535) {
            throw new IllegalArgumentException("Cổng máy chủ phải trong khoảng [1, 65535].");
        }
        if (timeoutMs <= 0) {
            throw new IllegalArgumentException("Timeout phải lớn hơn 0 ms.");
        }

        disconnect();

        long startNanos = System.nanoTime();
        InetAddress resolved = resolveHostWithTimeout(host, timeoutMs);
        long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);
        int receiveTimeoutMs = (int) Math.max(Math.min(timeoutMs, 500L), timeoutMs - elapsedMs);

        InetSocketAddress target = new InetSocketAddress(resolved, port);
        DatagramSocket newSocket = new DatagramSocket();
        try {
            newSocket.setSoTimeout(receiveTimeoutMs);
            byte[] pingBytes = UdpProtocol.buildPing(System.currentTimeMillis());
            DatagramPacket out = new DatagramPacket(pingBytes, pingBytes.length, target.getAddress(), target.getPort());
            newSocket.send(out);

            byte[] buf = new byte[UdpProtocol.MAX_DATAGRAM_BYTES];
            DatagramPacket in = new DatagramPacket(buf, buf.length);
            newSocket.receive(in);

            UdpProtocol.ParsedPacket parsed = UdpProtocol.parse(in.getData(), in.getLength());
            if (!UdpProtocol.CMD_PONG.equals(parsed.command())) {
                throw new IOException("Phản hồi không phải PONG từ Server: " + parsed.command());
            }

            newSocket.setSoTimeout(0);
            synchronized (this) {
                this.socket = newSocket;
                this.remoteAddress = target;
            }
            return parsed.message();
        } catch (IOException ex) {
            newSocket.close();
            throw ex;
        } catch (RuntimeException ex) {
            newSocket.close();
            throw new IOException("Gói tin phản hồi từ Server không hợp lệ: " + ex.getMessage(), ex);
        }
    }

    private static InetAddress resolveHostWithTimeout(String rawHost, int timeoutMs) throws IOException {
        String trimmed = rawHost.trim();
        if (trimmed.matches("[0-9.]+")) {
            String[] parts = trimmed.split("\\.", -1);
            if (parts.length != 4) {
                throw new UnknownHostException("Địa chỉ IPv4 không hợp lệ: " + trimmed);
            }
            byte[] octets = new byte[4];
            for (int i = 0; i < 4; i++) {
                if (parts[i].isEmpty() || parts[i].length() > 3) {
                    throw new UnknownHostException("Địa chỉ IPv4 không hợp lệ: " + trimmed);
                }
                int val;
                try {
                    val = Integer.parseInt(parts[i]);
                } catch (NumberFormatException ex) {
                    throw new UnknownHostException("Địa chỉ IPv4 không hợp lệ: " + trimmed);
                }
                if (val < 0 || val > 255) {
                    throw new UnknownHostException("Địa chỉ IPv4 không hợp lệ: " + trimmed);
                }
                octets[i] = (byte) val;
            }
            return InetAddress.getByAddress(trimmed, octets);
        }

        FutureTask<InetAddress> task = new FutureTask<>(() -> InetAddress.getByName(trimmed));
        Thread resolver = new Thread(task, "udp-dns-resolve");
        resolver.setDaemon(true);
        resolver.start();
        try {
            return task.get(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (TimeoutException ex) {
            task.cancel(true);
            throw new SocketTimeoutException("Quá thời gian phân giải tên miền (" + timeoutMs + " ms): " + trimmed);
        } catch (InterruptedException ex) {
            task.cancel(true);
            Thread.currentThread().interrupt();
            throw new IOException("Bị ngắt khi phân giải tên miền: " + trimmed, ex);
        } catch (ExecutionException ex) {
            Throwable cause = ex.getCause();
            if (cause instanceof IOException ioEx) {
                throw ioEx;
            }
            throw new UnknownHostException("Không phân giải được tên miền: " + trimmed);
        }
    }

    public synchronized void startListening(
            Consumer<UdpProtocol.ParsedPacket> onPacket, Consumer<Exception> onError) {
        Objects.requireNonNull(onPacket, "onPacket không được null.");
        DatagramSocket s = this.socket;
        if (s == null || s.isClosed()) {
            throw new IllegalStateException("Chưa kết nối tới UDP Server (cần ping thành công trước).");
        }
        stopListenerOnly();

        try {
            s.setSoTimeout(0);
        } catch (SocketException ex) {
            if (onError != null) {
                onError.accept(ex);
            }
            return;
        }

        this.listening = true;
        Thread t = new Thread(() -> receiveLoop(s, onPacket, onError), "udp-fraction-client");
        t.setDaemon(true);
        this.listenerThread = t;
        t.start();
    }

    public String sendFractions(List<PhanSo> fractions) throws IOException {
        String batchId = "L" + LocalTime.now().format(TIME_FMT) + "-" + String.format("%03d", BATCH_SEQ.getAndIncrement());
        sendFractions(batchId, fractions);
        return batchId;
    }

    public void sendFractions(String batchId, List<PhanSo> fractions) throws IOException {
        DatagramSocket s = this.socket;
        InetSocketAddress target = this.remoteAddress;
        if (s == null || s.isClosed() || target == null) {
            throw new IllegalStateException("Chưa kết nối tới UDP Server.");
        }
        byte[] payload = UdpProtocol.buildSubmit(batchId, fractions);
        DatagramPacket packet = new DatagramPacket(payload, payload.length, target.getAddress(), target.getPort());
        synchronized (sendLock) {
            s.send(packet);
        }
    }

    public synchronized boolean isConnected() {
        return socket != null && !socket.isClosed() && remoteAddress != null;
    }

    public synchronized int getLocalPort() {
        return (socket != null && !socket.isClosed()) ? socket.getLocalPort() : -1;
    }

    public synchronized InetSocketAddress getRemoteAddress() {
        return remoteAddress;
    }

    public synchronized void disconnect() {
        listening = false;
        remoteAddress = null;
        DatagramSocket s = socket;
        socket = null;
        if (s != null && !s.isClosed()) {
            s.close();
        }
        stopListenerOnly();
    }

    @Override
    public void close() {
        disconnect();
    }

    private void stopListenerOnly() {
        listening = false;
        Thread t = listenerThread;
        listenerThread = null;
        if (t != null && t != Thread.currentThread()) {
            t.interrupt();
        }
    }

    private void receiveLoop(
            DatagramSocket s, Consumer<UdpProtocol.ParsedPacket> onPacket, Consumer<Exception> onError) {
        byte[] buffer = new byte[UdpProtocol.MAX_DATAGRAM_BYTES];
        while (listening && !s.isClosed()) {
            try {
                DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                s.receive(packet);
                UdpProtocol.ParsedPacket parsed = UdpProtocol.parse(packet.getData(), packet.getLength());
                onPacket.accept(parsed);
            } catch (SocketException ex) {
                if (listening && onError != null) {
                    onError.accept(ex);
                }
                break;
            } catch (Exception ex) {
                if (listening && onError != null) {
                    onError.accept(ex);
                }
            }
        }
    }
}

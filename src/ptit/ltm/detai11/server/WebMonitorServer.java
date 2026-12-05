package ptit.ltm.detai11.server;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.StringJoiner;
import java.util.concurrent.Executors;
import ptit.ltm.detai11.core.DesCrypto;
import ptit.ltm.detai11.db.DatabaseManager;

/**
 * Embedded HTTP monitor server exposing live DB state, phanso.dat hex telemetry,
 * and static slide deck hosting with path-traversal protection.
 */
public final class WebMonitorServer implements AutoCloseable {

    public static final int DEFAULT_PORT = 8091;

    private int port;
    private volatile DatabaseManager dbManager;
    private final Path datFilePath;
    private final Path slidesRoot;
    private HttpServer server;

    public WebMonitorServer(int port, DatabaseManager dbManager, Path datFilePath, Path slidesRoot) {
        if (port < 0 || port > 65535) {
            throw new IllegalArgumentException("Cổng Web Monitor không hợp lệ: " + port);
        }
        this.port = port;
        this.dbManager = Objects.requireNonNull(dbManager, "dbManager không được null.");
        this.datFilePath = Objects.requireNonNull(datFilePath, "datFilePath không được null.");
        this.slidesRoot = Objects.requireNonNull(slidesRoot, "slidesRoot không được null.");
    }

    public void setDbManager(DatabaseManager dbManager) {
        this.dbManager = Objects.requireNonNull(dbManager, "dbManager không được null.");
    }

    public void setPort(int port) {
        if (server != null) {
            throw new IllegalStateException("Không thể đổi cổng khi Web Monitor đang chạy.");
        }
        if (port < 0 || port > 65535) {
            throw new IllegalArgumentException("Cổng Web Monitor không hợp lệ: " + port);
        }
        this.port = port;
    }

    public int getPort() {
        return server != null ? server.getAddress().getPort() : port;
    }

    public boolean isRunning() {
        return server != null;
    }

    public synchronized void start() throws IOException {
        if (server != null) {
            return;
        }
        HttpServer http = HttpServer.create(new InetSocketAddress(port), 0);
        http.createContext("/", this::handleRoot);
        http.createContext("/api/state", this::handleApiState);
        http.createContext("/slides", this::handleSlides);
        http.setExecutor(Executors.newCachedThreadPool(r -> {
            Thread t = new Thread(r, "web-monitor-worker");
            t.setDaemon(true);
            return t;
        }));
        http.start();
        this.server = http;
    }

    public synchronized void stop() {
        if (server != null) {
            server.stop(0);
            server = null;
        }
    }

    @Override
    public void close() {
        stop();
    }

    public static void main(String[] args) throws Exception {
        int port = DEFAULT_PORT;
        Path dbPath = Path.of("data", "phanso.db");
        Path datPath = Path.of("phanso.dat");
        Path slidesPath = Path.of("slides");

        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--port" -> {
                    if (i + 1 < args.length) {
                        port = Integer.parseInt(args[++i]);
                    }
                }
                case "--db" -> {
                    if (i + 1 < args.length) {
                        dbPath = Path.of(args[++i]);
                    }
                }
                case "--dat" -> {
                    if (i + 1 < args.length) {
                        datPath = Path.of(args[++i]);
                    }
                }
                case "--slides" -> {
                    if (i + 1 < args.length) {
                        slidesPath = Path.of(args[++i]);
                    }
                }
                case "--headless-monitor" -> {
                    // Explicit headless flag recognized; keeps process alive.
                }
                default -> {
                }
            }
        }

        DatabaseManager db = new DatabaseManager(DatabaseManager.DbConfig.defaultSqlite(dbPath));
        db.initSchema();
        WebMonitorServer monitor = new WebMonitorServer(port, db, datPath, slidesPath);
        monitor.start();
        System.out.println("WebMonitorServer running at http://127.0.0.1:" + monitor.getPort() + "/");
        Thread.currentThread().join();
    }

    private void handleRoot(HttpExchange exchange) throws IOException {
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendText(exchange, 405, "text/plain; charset=utf-8", "Method Not Allowed");
            return;
        }
        String path = exchange.getRequestURI().getPath();
        if (!"/".equals(path) && !"/index.html".equals(path)) {
            sendText(exchange, 404, "text/plain; charset=utf-8", "Not Found");
            return;
        }
        sendText(exchange, 200, "text/html; charset=utf-8", DASHBOARD_HTML);
    }

    private void handleApiState(HttpExchange exchange) throws IOException {
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendText(exchange, 405, "application/json; charset=utf-8", "{\"error\":\"Method Not Allowed\"}");
            return;
        }
        String requestedBatch = extractQueryParam(exchange.getRequestURI().getRawQuery(), "batch");
        String json = buildStateJson(requestedBatch);
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        sendText(exchange, 200, "application/json; charset=utf-8", json);
    }

    private void handleSlides(HttpExchange exchange) throws IOException {
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendText(exchange, 405, "text/plain; charset=utf-8", "Method Not Allowed");
            return;
        }
        String rawPath = exchange.getRequestURI().getRawPath();
        if (rawPath == null) {
            sendText(exchange, 400, "text/plain; charset=utf-8", "Bad Request");
            return;
        }
        if ("/slides".equals(rawPath)) {
            exchange.getResponseHeaders().set("Location", "/slides/");
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
            return;
        }

        String decoded = URLDecoder.decode(rawPath, StandardCharsets.UTF_8);
        String rel = decoded.startsWith("/slides/") ? decoded.substring("/slides/".length()) : "";
        if (rel.contains("..") || rel.contains("\\") || rel.startsWith("/")) {
            sendText(exchange, 403, "text/plain; charset=utf-8", "Forbidden");
            return;
        }
        if (rel.isEmpty() || rel.endsWith("/")) {
            rel = rel + "index.html";
        }

        Path rootAbs = slidesRoot.toAbsolutePath().normalize();
        Path target = rootAbs.resolve(rel).normalize();
        if (!target.startsWith(rootAbs)) {
            sendText(exchange, 403, "text/plain; charset=utf-8", "Forbidden");
            return;
        }
        if (!Files.exists(target) || Files.isDirectory(target)) {
            sendText(exchange, 404, "text/plain; charset=utf-8", "Not Found");
            return;
        }

        byte[] content = Files.readAllBytes(target);
        exchange.getResponseHeaders().set("Content-Type", detectMimeType(target.getFileName().toString()));
        exchange.sendResponseHeaders(200, content.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(content);
        }
    }

    private String buildStateJson(String requestedBatch) {
        StringBuilder sb = new StringBuilder(4096);
        sb.append('{');
        sb.append("\"timestamp\":").append(System.currentTimeMillis()).append(',');

        DatabaseManager db = this.dbManager;
        sb.append("\"dbEngine\":").append(jsonString(db.getConfig().engine().name())).append(',');
        sb.append("\"datFile\":");
        appendDatJson(sb);
        sb.append(',');

        List<DatabaseManager.BatchRecord> batches = List.of();
        String dbError = "";
        try {
            batches = db.listRecentBatches(30);
        } catch (Exception ex) {
            dbError = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
        }
        sb.append("\"dbError\":").append(jsonString(dbError)).append(',');

        String selectedBatch = "";
        if (requestedBatch != null && !requestedBatch.isBlank()) {
            selectedBatch = requestedBatch.trim();
        } else if (!batches.isEmpty()) {
            selectedBatch = batches.get(0).batchCode();
        }

        sb.append("\"selectedBatch\":").append(jsonString(selectedBatch)).append(',');
        sb.append("\"batches\":[");
        for (int i = 0; i < batches.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            DatabaseManager.BatchRecord b = batches.get(i);
            sb.append('{')
                    .append("\"id\":").append(b.id()).append(',')
                    .append("\"batchCode\":").append(jsonString(b.batchCode())).append(',')
                    .append("\"clientEndpoint\":").append(jsonString(b.clientEndpoint())).append(',')
                    .append("\"totalCount\":").append(b.totalCount()).append(',')
                    .append("\"primeCount\":").append(b.primeCount()).append(',')
                    .append("\"desMode\":").append(jsonString(b.desMode())).append(',')
                    .append("\"cipherHexPreview\":").append(jsonString(b.cipherHexPreview())).append(',')
                    .append("\"status\":").append(jsonString(b.status())).append(',')
                    .append("\"createdAt\":").append(jsonString(b.createdAt()))
                    .append('}');
        }
        sb.append("],");

        List<DatabaseManager.FractionItem> fractions = List.of();
        if (!selectedBatch.isEmpty()) {
            try {
                fractions = db.listFractionsByBatch(selectedBatch);
            } catch (Exception ignored) {
            }
        }
        sb.append("\"fractions\":[");
        for (int i = 0; i < fractions.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            DatabaseManager.FractionItem f = fractions.get(i);
            sb.append('{')
                    .append("\"seqNo\":").append(f.seqNo()).append(',')
                    .append("\"tuSo\":").append(f.tuSo()).append(',')
                    .append("\"mauSo\":").append(f.mauSo()).append(',')
                    .append("\"primeDenominator\":").append(f.primeDenominator())
                    .append('}');
        }
        sb.append("]}");
        return sb.toString();
    }

    private void appendDatJson(StringBuilder sb) {
        boolean exists = Files.exists(datFilePath);
        long sizeBytes = 0;
        String mode = "";
        String ivHex = "";
        int cipherSizeBytes = 0;
        String hexPreview = "";
        String hexDump = "";
        String error = "";

        if (exists) {
            try {
                byte[] raw = Files.readAllBytes(datFilePath);
                sizeBytes = raw.length;
                hexDump = formatHexDump(raw, 256);
                DesCrypto.EncryptedPayload payload = DesCrypto.readEncryptedFile(datFilePath);
                mode = payload.mode().name();
                ivHex = bytesToHex(payload.iv());
                cipherSizeBytes = payload.ciphertext().length;
                hexPreview = payload.toHexPreview(32);
            } catch (Exception ex) {
                error = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
            }
        }

        sb.append('{')
                .append("\"exists\":").append(exists).append(',')
                .append("\"path\":").append(jsonString(datFilePath.toString())).append(',')
                .append("\"sizeBytes\":").append(sizeBytes).append(',')
                .append("\"mode\":").append(jsonString(mode)).append(',')
                .append("\"ivHex\":").append(jsonString(ivHex)).append(',')
                .append("\"cipherSizeBytes\":").append(cipherSizeBytes).append(',')
                .append("\"hexPreview\":").append(jsonString(hexPreview)).append(',')
                .append("\"hexDump\":").append(jsonString(hexDump)).append(',')
                .append("\"error\":").append(jsonString(error))
                .append('}');
    }

    private static String formatHexDump(byte[] bytes, int maxBytes) {
        if (bytes.length == 0) {
            return "";
        }
        int limit = Math.min(bytes.length, maxBytes);
        StringBuilder out = new StringBuilder();
        for (int offset = 0; offset < limit; offset += 16) {
            if (offset > 0) {
                out.append('\n');
            }
            out.append(String.format("%04X: ", offset));
            StringBuilder ascii = new StringBuilder();
            for (int i = 0; i < 16; i++) {
                if (offset + i < limit) {
                    int b = bytes[offset + i] & 0xFF;
                    out.append(String.format("%02X ", b));
                    ascii.append((b >= 32 && b < 127) ? (char) b : '.');
                } else {
                    out.append("   ");
                }
            }
            out.append(" | ").append(ascii);
        }
        if (bytes.length > limit) {
            out.append("\n... (+").append(bytes.length - limit).append(" bytes)");
        }
        return out.toString();
    }

    private static String bytesToHex(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            return "";
        }
        StringJoiner joiner = new StringJoiner(" ");
        for (byte b : bytes) {
            joiner.add(String.format("%02X", b));
        }
        return joiner.toString();
    }

    private static String extractQueryParam(String rawQuery, String key) {
        if (rawQuery == null || rawQuery.isBlank()) {
            return "";
        }
        for (String pair : rawQuery.split("&")) {
            int eq = pair.indexOf('=');
            if (eq > 0 && pair.substring(0, eq).equals(key)) {
                return URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8);
            }
        }
        return "";
    }

    private static String detectMimeType(String filename) {
        String lower = filename.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".html") || lower.endsWith(".htm")) {
            return "text/html; charset=utf-8";
        }
        if (lower.endsWith(".css")) {
            return "text/css; charset=utf-8";
        }
        if (lower.endsWith(".js")) {
            return "application/javascript; charset=utf-8";
        }
        if (lower.endsWith(".png")) {
            return "image/png";
        }
        if (lower.endsWith(".svg")) {
            return "image/svg+xml";
        }
        if (lower.endsWith(".json")) {
            return "application/json; charset=utf-8";
        }
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) {
            return "image/jpeg";
        }
        return "application/octet-stream";
    }

    private static void sendText(HttpExchange exchange, int status, String contentType, String body)
            throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    private static String jsonString(String value) {
        if (value == null) {
            return "\"\"";
        }
        StringBuilder sb = new StringBuilder(value.length() + 8);
        sb.append('"');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        sb.append('"');
        return sb.toString();
    }

    private static final String DASHBOARD_HTML = """
            <!DOCTYPE html>
            <html lang="vi">
            <head>
              <meta charset="UTF-8">
              <meta name="viewport" content="width=device-width, initial-scale=1.0">
              <title>De Tai 11 - UDP &amp; DES Monitor</title>
              <style>
                :root {
                  --color-paper-0: oklch(0.985 0.005 240);
                  --color-paper-1: oklch(0.995 0.002 240);
                  --color-paper-2: oklch(0.960 0.008 240);
                  --color-rule: oklch(0.885 0.012 240 / 0.9);
                  --color-ink: oklch(0.180 0.020 250);
                  --color-ink-muted: oklch(0.450 0.020 250);
                  --color-accent: oklch(0.520 0.190 255);
                  --color-success: oklch(0.560 0.160 145);
                  --color-warning: oklch(0.660 0.160 75);
                  --color-danger: oklch(0.540 0.210 25);
                  --font-sans: "Segoe UI", system-ui, -apple-system, sans-serif;
                  --font-mono: "Consolas", "JetBrains Mono", ui-monospace, monospace;
                }
                [data-theme="dark"] {
                  --color-paper-0: oklch(0.140 0.015 250);
                  --color-paper-1: oklch(0.175 0.018 250);
                  --color-paper-2: oklch(0.120 0.012 250);
                  --color-rule: oklch(0.285 0.018 250 / 0.85);
                  --color-ink: oklch(0.950 0.005 240);
                  --color-ink-muted: oklch(0.690 0.015 240);
                  --color-accent: oklch(0.700 0.175 255);
                  --color-success: oklch(0.720 0.175 145);
                  --color-warning: oklch(0.780 0.170 75);
                  --color-danger: oklch(0.680 0.210 25);
                }
                * { box-sizing: border-box; }
                ::selection { background: var(--color-accent); color: oklch(0.99 0 0); }
                body {
                  margin: 0;
                  background: var(--color-paper-0);
                  color: var(--color-ink);
                  font-family: var(--font-sans);
                  font-size: 14px;
                  line-height: 1.5;
                }
                .tabular-nums {
                  font-variant-numeric: tabular-nums;
                  font-feature-settings: "tnum" 1, "cv05" 1;
                }
                .mono { font-family: var(--font-mono); }
                .shell {
                  max-width: 1400px;
                  margin: 0 auto;
                  padding: 20px 24px 36px;
                }
                .topbar {
                  display: flex;
                  align-items: center;
                  justify-content: space-between;
                  gap: 16px;
                  padding-bottom: 16px;
                  border-bottom: 1px solid var(--color-rule);
                }
                .brand {
                  display: flex;
                  align-items: center;
                  gap: 12px;
                }
                .brand-mark {
                  width: 34px;
                  height: 34px;
                  display: grid;
                  place-items: center;
                  border: 1px solid var(--color-rule);
                  background: var(--color-paper-1);
                  color: var(--color-accent);
                  border-radius: 6px;
                }
                .brand h1 {
                  margin: 0;
                  font-size: 18px;
                  font-weight: 600;
                  letter-spacing: -0.01em;
                }
                .brand p {
                  margin: 2px 0 0;
                  color: var(--color-ink-muted);
                  font-size: 12.5px;
                }
                .actions {
                  display: flex;
                  align-items: center;
                  gap: 10px;
                  flex-wrap: wrap;
                }
                .pill {
                  display: inline-flex;
                  align-items: center;
                  gap: 7px;
                  padding: 6px 11px;
                  border: 1px solid var(--color-rule);
                  background: var(--color-paper-1);
                  border-radius: 6px;
                  font-size: 12.5px;
                  color: var(--color-ink);
                  text-decoration: none;
                  cursor: pointer;
                }
                .pill:hover { border-color: var(--color-accent); }
                .pill:focus-visible { outline: 2px solid var(--color-accent); outline-offset: 2px; }
                .dot {
                  width: 8px;
                  height: 8px;
                  border-radius: 50%;
                  background: var(--color-success);
                }
                .telemetry-strip {
                  display: grid;
                  grid-template-columns: repeat(5, minmax(0, 1fr));
                  gap: 0;
                  margin-top: 18px;
                  border: 1px solid var(--color-rule);
                  background: var(--color-paper-1);
                  border-radius: 8px;
                  overflow: hidden;
                }
                .metric {
                  padding: 14px 16px;
                  border-right: 1px solid var(--color-rule);
                }
                .metric:last-child { border-right: none; }
                .metric-label {
                  display: flex;
                  align-items: center;
                  gap: 6px;
                  color: var(--color-ink-muted);
                  font-size: 12px;
                }
                .metric-value {
                  margin-top: 6px;
                  font-size: 20px;
                  font-weight: 600;
                  font-family: var(--font-mono);
                  color: var(--color-ink);
                  overflow: hidden;
                  text-overflow: ellipsis;
                  white-space: nowrap;
                }
                .grid-main {
                  display: grid;
                  grid-template-columns: minmax(0, 1.35fr) minmax(0, 1fr);
                  gap: 18px;
                  margin-top: 18px;
                }
                .panel {
                  border: 1px solid var(--color-rule);
                  background: var(--color-paper-1);
                  border-radius: 8px;
                  overflow: hidden;
                }
                .panel-head {
                  display: flex;
                  align-items: center;
                  justify-content: space-between;
                  gap: 12px;
                  padding: 12px 16px;
                  background: var(--color-paper-2);
                  border-bottom: 1px solid var(--color-rule);
                }
                .panel-title {
                  display: flex;
                  align-items: center;
                  gap: 8px;
                  font-weight: 600;
                  font-size: 13.5px;
                }
                .panel-meta {
                  font-size: 12px;
                  color: var(--color-ink-muted);
                }
                .table-wrap {
                  overflow-x: auto;
                  max-height: 360px;
                  overflow-y: auto;
                }
                table {
                  width: 100%;
                  border-collapse: collapse;
                  font-size: 12.5px;
                }
                th, td {
                  padding: 8px 12px;
                  text-align: left;
                  border-bottom: 1px solid var(--color-rule);
                  white-space: nowrap;
                }
                th {
                  position: sticky;
                  top: 0;
                  background: var(--color-paper-2);
                  color: var(--color-ink-muted);
                  font-weight: 600;
                }
                tr.clickable { cursor: pointer; }
                tr.clickable:hover { background: var(--color-paper-2); }
                tr.selected { background: color-mix(in oklch, var(--color-accent) 12%, transparent); }
                .status-tag {
                  display: inline-block;
                  padding: 2px 7px;
                  border-radius: 4px;
                  font-size: 11.5px;
                  font-family: var(--font-mono);
                  border: 1px solid var(--color-rule);
                }
                .st-ok { color: var(--color-success); border-color: color-mix(in oklch, var(--color-success) 45%, transparent); }
                .st-err { color: var(--color-danger); border-color: color-mix(in oklch, var(--color-danger) 45%, transparent); }
                .st-wait { color: var(--color-warning); border-color: color-mix(in oklch, var(--color-warning) 45%, transparent); }
                .hex-box {
                  margin: 0;
                  padding: 14px 16px;
                  background: var(--color-paper-2);
                  font-family: var(--font-mono);
                  font-size: 12px;
                  line-height: 1.55;
                  overflow-x: auto;
                  max-height: 250px;
                  overflow-y: auto;
                  border-bottom: 1px solid var(--color-rule);
                }
                .dat-meta {
                  display: grid;
                  grid-template-columns: repeat(3, minmax(0, 1fr));
                  gap: 12px;
                  padding: 12px 16px;
                  font-size: 12.5px;
                }
                .dat-meta span { color: var(--color-ink-muted); display: block; font-size: 11.5px; }
                .dat-meta strong { font-family: var(--font-mono); font-weight: 600; }
                .empty {
                  padding: 28px 16px;
                  text-align: center;
                  color: var(--color-ink-muted);
                  font-size: 13px;
                }
                @media (max-width: 1020px) {
                  .telemetry-strip { grid-template-columns: repeat(2, minmax(0, 1fr)); }
                  .grid-main { grid-template-columns: 1fr; }
                }
              </style>
            </head>
            <body>
              <div class="shell">
                <header class="topbar">
                  <div class="brand">
                    <div class="brand-mark" aria-hidden="true">
                      <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
                        <rect x="2" y="2" width="20" height="8" rx="2"/><rect x="2" y="14" width="20" height="8" rx="2"/>
                        <line x1="6" y1="6" x2="6.01" y2="6"/><line x1="6" y1="18" x2="6.01" y2="18"/>
                      </svg>
                    </div>
                    <div>
                      <h1>Đề Tài 11 - Live UDP &amp; DES Monitor</h1>
                      <p>Theo dõi thời gian thực phiên truyền UDP, tệp nhị phân <span class="mono">phanso.dat</span> và CSDL phân số mẫu nguyên tố</p>
                    </div>
                  </div>
                  <div class="actions">
                    <span class="pill tabular-nums" id="poll-status">
                      <span class="dot"></span>
                      <span>Live 2s</span>
                    </span>
                    <a class="pill" href="/slides/">
                      <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="4" width="18" height="14" rx="2"/><line x1="8" y1="21" x2="16" y2="21"/><line x1="12" y1="18" x2="12" y2="21"/></svg>
                      <span>Slides Bao Cao</span>
                    </a>
                    <button class="pill" id="theme-toggle" type="button">
                      <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="4"/><path d="M12 2v2m0 16v2M4.93 4.93l1.41 1.41m11.32 11.32l1.41 1.41M2 12h2m16 0h2M4.93 19.07l1.41-1.41m11.32-11.32l1.41-1.41"/></svg>
                      <span id="theme-label">Dark Slate</span>
                    </button>
                  </div>
                </header>

                <section class="telemetry-strip">
                  <div class="metric">
                    <div class="metric-label">DB Engine</div>
                    <div class="metric-value" id="m-db">--</div>
                  </div>
                  <div class="metric">
                    <div class="metric-label">Tổng Số Lô</div>
                    <div class="metric-value tabular-nums" id="m-batches">0</div>
                  </div>
                  <div class="metric">
                    <div class="metric-label">Lô Đang Chọn</div>
                    <div class="metric-value tabular-nums" id="m-selected">--</div>
                  </div>
                  <div class="metric">
                    <div class="metric-label">Mẫu Nguyên Tố</div>
                    <div class="metric-value tabular-nums" id="m-primes">0 / 0</div>
                  </div>
                  <div class="metric">
                    <div class="metric-label">phanso.dat</div>
                    <div class="metric-value tabular-nums" id="m-dat">0 B</div>
                  </div>
                </section>

                <div class="grid-main">
                  <section class="panel">
                    <div class="panel-head">
                      <div class="panel-title">
                        <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round"><ellipse cx="12" cy="5" rx="9" ry="3"/><path d="M3 5v14c0 1.66 4 3 9 3s9-1.34 9-3V5"/><path d="M3 12c0 1.66 4 3 9 3s9-1.34 9-3"/></svg>
                        <span>Lịch Sử Lô Phân Số (Chọn để xem chi tiết)</span>
                      </div>
                      <span class="panel-meta tabular-nums" id="batch-meta">0 lô</span>
                    </div>
                    <div class="table-wrap">
                      <table>
                        <thead>
                          <tr>
                            <th>Mã lô</th>
                            <th>Client</th>
                            <th>Tổng</th>
                            <th>Mẫu NT</th>
                            <th>DES</th>
                            <th>Trạng thái</th>
                            <th>Thời gian</th>
                          </tr>
                        </thead>
                        <tbody id="batches-body"></tbody>
                      </table>
                    </div>
                  </section>

                  <section class="panel">
                    <div class="panel-head">
                      <div class="panel-title">
                        <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="11" width="18" height="11" rx="2"/><path d="M7 11V7a5 5 0 0 1 10 0v4"/></svg>
                        <span>Tệp Bản Mã phanso.dat</span>
                      </div>
                      <span class="panel-meta mono tabular-nums" id="dat-path">phanso.dat</span>
                    </div>
                    <pre class="hex-box tabular-nums" id="dat-hex">Chưa có dữ liệu phanso.dat</pre>
                    <div class="dat-meta">
                      <div><span>Chế độ DES</span><strong id="dat-mode">--</strong></div>
                      <div><span>Kích thước bản mã</span><strong class="tabular-nums" id="dat-cipher-len">0 B</strong></div>
                      <div><span>IV (CBC)</span><strong class="tabular-nums" id="dat-iv">--</strong></div>
                    </div>
                  </section>
                </div>

                <section class="panel" style="margin-top: 18px;">
                  <div class="panel-head">
                    <div class="panel-title">
                      <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round"><polyline points="22 12 18 12 15 21 9 3 6 12 2 12"/></svg>
                      <span>Phân Số Có Mẫu Nguyên Tố - Lô <span class="mono" id="prime-batch-title">--</span></span>
                    </div>
                    <label class="pill" style="padding: 4px 10px;">
                      <input type="checkbox" id="only-primes" checked>
                      <span>Chỉ hiện mẫu nguyên tố</span>
                    </label>
                  </div>
                  <div class="table-wrap">
                    <table>
                      <thead>
                        <tr>
                          <th>STT</th>
                          <th>Tử số</th>
                          <th>Mẫu số</th>
                          <th>Phân số</th>
                          <th>Mẫu nguyên tố</th>
                        </tr>
                      </thead>
                      <tbody id="fractions-body"></tbody>
                    </table>
                  </div>
                </section>
              </div>

              <script>
                let activeBatch = '';
                let lastState = null;

                function applyTheme(theme) {
                  document.documentElement.setAttribute('data-theme', theme);
                  document.getElementById('theme-label').textContent = theme === 'dark' ? 'Daylight' : 'Dark Slate';
                  localStorage.setItem('detai11_theme', theme);
                }

                const savedTheme = localStorage.getItem('detai11_theme') || 'light';
                applyTheme(savedTheme);

                document.getElementById('theme-toggle').addEventListener('click', () => {
                  const curr = document.documentElement.getAttribute('data-theme');
                  applyTheme(curr === 'dark' ? 'light' : 'dark');
                });

                document.getElementById('only-primes').addEventListener('change', () => {
                  if (lastState) renderFractions(lastState);
                });

                function esc(s) {
                  return String(s ?? '').replace(/[&<>"']/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
                }

                function statusClass(status) {
                  if (status === 'DECRYPTED_OK') return 'st-ok';
                  if (status === 'DECRYPT_ERROR') return 'st-err';
                  return 'st-wait';
                }

                function renderFractions(data) {
                  const onlyPrimes = document.getElementById('only-primes').checked;
                  const rows = (data.fractions || []).filter(f => !onlyPrimes || f.primeDenominator);
                  const body = document.getElementById('fractions-body');
                  if (!rows.length) {
                    body.innerHTML = '<tr><td colspan="5" class="empty">Chua co phan so phu hop trong lo nay.</td></tr>';
                    return;
                  }
                  body.innerHTML = rows.map(f => `
                    <tr>
                      <td class="mono tabular-nums">${f.seqNo}</td>
                      <td class="mono tabular-nums">${f.tuSo}</td>
                      <td class="mono tabular-nums">${f.mauSo}</td>
                      <td class="mono tabular-nums"><strong>${f.tuSo}/${f.mauSo}</strong></td>
                      <td>${f.primeDenominator ? '<span class="status-tag st-ok">NGUYEN TO</span>' : '<span class="status-tag">HOP SO / 1</span>'}</td>
                    </tr>
                  `).join('');
                }

                function render(data) {
                  lastState = data;
                  const batches = data.batches || [];
                  const selected = data.selectedBatch || (batches[0]?.batchCode || '');
                  const selectedRow = batches.find(b => b.batchCode === selected);

                  document.getElementById('m-db').textContent = data.dbEngine || '--';
                  document.getElementById('m-batches').textContent = String(batches.length);
                  document.getElementById('m-selected').textContent = selected || '--';
                  document.getElementById('m-primes').textContent = selectedRow
                    ? `${selectedRow.primeCount} / ${selectedRow.totalCount}`
                    : '0 / 0';
                  document.getElementById('m-dat').textContent = data.datFile?.exists
                    ? `${data.datFile.sizeBytes} B (${data.datFile.mode || 'RAW'})`
                    : '0 B';
                  document.getElementById('batch-meta').textContent = `${batches.length} lo`;
                  document.getElementById('prime-batch-title').textContent = selected || '--';

                  const bBody = document.getElementById('batches-body');
                  if (!batches.length) {
                    bBody.innerHTML = '<tr><td colspan="7" class="empty">Chua co lo phan so nao duoc gui len Server.</td></tr>';
                  } else {
                    bBody.innerHTML = batches.map(b => `
                      <tr class="clickable ${b.batchCode === selected ? 'selected' : ''}" data-batch="${esc(b.batchCode)}">
                        <td class="mono tabular-nums"><strong>${esc(b.batchCode)}</strong></td>
                        <td class="mono tabular-nums">${esc(b.clientEndpoint)}</td>
                        <td class="mono tabular-nums">${b.totalCount}</td>
                        <td class="mono tabular-nums">${b.primeCount}</td>
                        <td class="mono">${esc(b.desMode)}</td>
                        <td><span class="status-tag ${statusClass(b.status)}">${esc(b.status)}</span></td>
                        <td class="mono tabular-nums">${esc(b.createdAt)}</td>
                      </tr>
                    `).join('');
                    bBody.querySelectorAll('tr[data-batch]').forEach(tr => {
                      tr.addEventListener('click', () => {
                        activeBatch = tr.getAttribute('data-batch');
                        poll();
                      });
                    });
                  }

                  const dat = data.datFile || {};
                  document.getElementById('dat-path').textContent = dat.path || 'phanso.dat';
                  document.getElementById('dat-hex').textContent = dat.exists
                    ? (dat.hexDump || dat.error || 'Tep rong')
                    : 'Chua co tep phanso.dat tren dia';
                  document.getElementById('dat-mode').textContent = dat.mode || '--';
                  document.getElementById('dat-cipher-len').textContent = `${dat.cipherSizeBytes || 0} B`;
                  document.getElementById('dat-iv').textContent = dat.ivHex || 'None (ECB)';

                  renderFractions(data);
                }

                async function poll() {
                  try {
                    const q = activeBatch ? `?batch=${encodeURIComponent(activeBatch)}` : '';
                    const res = await fetch('/api/state' + q, { cache: 'no-store' });
                    if (!res.ok) throw new Error('HTTP ' + res.status);
                    const data = await res.json();
                    render(data);
                    const t = new Date().toLocaleTimeString('vi-VN', { hour12: false });
                    document.getElementById('poll-status').innerHTML = `<span class="dot"></span><span>Live ${t}</span>`;
                  } catch (err) {
                    document.getElementById('poll-status').innerHTML = `<span class="dot" style="background:var(--color-danger)"></span><span>Offline</span>`;
                  }
                }

                poll();
                setInterval(poll, 2000);
              </script>
            </body>
            </html>
            """;
}

package ptit.ltm.detai11.core;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.StringJoiner;

/**
 * Line/pipe-delimited UTF-8 UDP datagram codec for fraction batch handshake and processing.
 */
public final class UdpProtocol {

    public static final int MAX_DATAGRAM_BYTES = 65507;
    public static final String CMD_PING = "PING";
    public static final String CMD_PONG = "PONG";
    public static final String CMD_SUBMIT = "SUBMIT";
    public static final String CMD_ACK = "ACK";
    public static final String CMD_RESULT = "RESULT";
    public static final String CMD_ERROR = "ERROR";

    private static final String SEP = "|";

    public record ParsedPacket(String command, String batchId, int count, List<PhanSo> fractions, String message) {
        public ParsedPacket {
            command = Objects.requireNonNull(command, "Command không được null.");
            batchId = batchId == null ? "" : batchId;
            fractions = fractions == null ? List.of() : List.copyOf(fractions);
            message = message == null ? "" : message;
        }
    }

    private UdpProtocol() {
    }

    public static String encodeList(List<PhanSo> fractions) {
        if (fractions == null || fractions.isEmpty()) {
            return "";
        }
        StringJoiner joiner = new StringJoiner(",");
        for (PhanSo ps : fractions) {
            Objects.requireNonNull(ps, "Phần tử PhanSo không được null.");
            joiner.add(ps.toWire());
        }
        return joiner.toString();
    }

    public static List<PhanSo> decodeList(String encoded) {
        if (encoded == null || encoded.isBlank()) {
            return List.of();
        }
        String[] tokens = encoded.trim().split(",", -1);
        List<PhanSo> result = new ArrayList<>(tokens.length);
        for (String token : tokens) {
            result.add(PhanSo.fromWire(token));
        }
        return List.copyOf(result);
    }

    public static byte[] buildPing(long timestamp) {
        return toDatagramBytes(CMD_PING + SEP + timestamp);
    }

    public static byte[] buildPong(String info) {
        return toDatagramBytes(CMD_PONG + SEP + sanitizeText(info));
    }

    public static byte[] buildSubmit(String batchId, List<PhanSo> fractions) {
        String id = requireBatchId(batchId);
        List<PhanSo> items = Objects.requireNonNull(fractions, "Danh sách phân số không được null.");
        return toDatagramBytes(CMD_SUBMIT + SEP + id + SEP + items.size() + SEP + encodeList(items));
    }

    public static byte[] buildAck(String batchId, String info) {
        return toDatagramBytes(CMD_ACK + SEP + requireBatchId(batchId) + SEP + sanitizeText(info));
    }

    public static byte[] buildResult(String batchId, int totalCount, List<PhanSo> primeFractions) {
        String id = requireBatchId(batchId);
        if (totalCount < 0) {
            throw new IllegalArgumentException("Tổng số phân số không được âm: " + totalCount);
        }
        List<PhanSo> primes = primeFractions == null ? List.of() : primeFractions;
        return toDatagramBytes(
                CMD_RESULT + SEP + id + SEP + totalCount + SEP + primes.size() + SEP + encodeList(primes));
    }

    public static byte[] buildError(String batchId, String reason) {
        String id = batchId == null ? "" : sanitizeBatchId(batchId);
        return toDatagramBytes(CMD_ERROR + SEP + id + SEP + sanitizeText(reason));
    }

    public static ParsedPacket parse(byte[] data, int length) {
        if (data == null || length <= 0 || length > data.length || length > MAX_DATAGRAM_BYTES) {
            throw new IllegalArgumentException("Độ dài gói tin UDP không hợp lệ: " + length);
        }
        String raw = new String(data, 0, length, StandardCharsets.UTF_8);
        int firstSep = raw.indexOf('|');
        if (firstSep <= 0) {
            throw new IllegalArgumentException("Gói tin UDP thiếu lệnh hoặc dấu phân cách: " + raw);
        }
        String cmd = raw.substring(0, firstSep);
        return switch (cmd) {
            case CMD_PING -> parsePing(raw);
            case CMD_PONG -> parsePong(raw);
            case CMD_SUBMIT -> parseSubmit(raw);
            case CMD_ACK -> parseAck(raw);
            case CMD_RESULT -> parseResult(raw);
            case CMD_ERROR -> parseError(raw);
            default -> throw new IllegalArgumentException("Lệnh UDP không được hỗ trợ: " + cmd);
        };
    }

    private static ParsedPacket parsePing(String raw) {
        String[] parts = raw.split("\\|", 2);
        if (parts.length != 2) {
            throw new IllegalArgumentException("Gói PING không hợp lệ.");
        }
        try {
            Long.parseLong(parts[1].trim());
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Timestamp PING không hợp lệ: " + parts[1], ex);
        }
        return new ParsedPacket(CMD_PING, "", 0, List.of(), parts[1].trim());
    }

    private static ParsedPacket parsePong(String raw) {
        String[] parts = raw.split("\\|", 2);
        if (parts.length != 2) {
            throw new IllegalArgumentException("Gói PONG không hợp lệ.");
        }
        return new ParsedPacket(CMD_PONG, "", 0, List.of(), parts[1]);
    }

    private static ParsedPacket parseSubmit(String raw) {
        String[] parts = raw.split("\\|", 4);
        if (parts.length != 4) {
            throw new IllegalArgumentException("Gói SUBMIT phải có đủ 4 trường.");
        }
        String batchId = requireBatchId(parts[1]);
        int count = parseNonNegativeInt(parts[2], "count");
        List<PhanSo> fractions = decodeList(parts[3]);
        if (fractions.size() != count) {
            throw new IllegalArgumentException(
                    "Số lượng phân số SUBMIT không khớp: khai báo " + count + ", thực tế " + fractions.size());
        }
        return new ParsedPacket(CMD_SUBMIT, batchId, count, fractions, "");
    }

    private static ParsedPacket parseAck(String raw) {
        String[] parts = raw.split("\\|", 3);
        if (parts.length != 3) {
            throw new IllegalArgumentException("Gói ACK phải có đủ 3 trường.");
        }
        return new ParsedPacket(CMD_ACK, requireBatchId(parts[1]), 0, List.of(), parts[2]);
    }

    private static ParsedPacket parseResult(String raw) {
        // Limit=5 preserves trailing empty field when primeFractions is empty.
        String[] parts = raw.split("\\|", 5);
        if (parts.length != 5) {
            throw new IllegalArgumentException("Gói RESULT phải có đủ 5 trường.");
        }
        String batchId = requireBatchId(parts[1]);
        int totalCount = parseNonNegativeInt(parts[2], "totalCount");
        int primeCount = parseNonNegativeInt(parts[3], "primeCount");
        List<PhanSo> primes = decodeList(parts[4]);
        if (primes.size() != primeCount) {
            throw new IllegalArgumentException(
                    "Số lượng phân số nguyên tố RESULT không khớp: khai báo " + primeCount + ", thực tế " + primes.size());
        }
        return new ParsedPacket(CMD_RESULT, batchId, totalCount, primes, "");
    }

    private static ParsedPacket parseError(String raw) {
        String[] parts = raw.split("\\|", 3);
        if (parts.length != 3) {
            throw new IllegalArgumentException("Gói ERROR phải có đủ 3 trường.");
        }
        return new ParsedPacket(CMD_ERROR, parts[1], 0, List.of(), parts[2]);
    }

    private static int parseNonNegativeInt(String raw, String field) {
        try {
            int value = Integer.parseInt(raw.trim());
            if (value < 0) {
                throw new IllegalArgumentException("Trường " + field + " không được âm: " + value);
            }
            return value;
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Trường " + field + " không phải số nguyên hợp lệ: " + raw, ex);
        }
    }

    private static String requireBatchId(String batchId) {
        if (batchId == null || batchId.isBlank() || batchId.contains(SEP)) {
            throw new IllegalArgumentException("Mã lô (batchId) không hợp lệ: " + batchId);
        }
        return batchId.trim();
    }

    private static String sanitizeBatchId(String batchId) {
        return batchId.replace(SEP, "_").replace("\r", "").replace("\n", "").trim();
    }

    private static String sanitizeText(String text) {
        return text == null ? "" : text.replace("\r", " ").replace("\n", " ");
    }

    private static byte[] toDatagramBytes(String payload) {
        byte[] bytes = payload.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_DATAGRAM_BYTES) {
            throw new IllegalArgumentException(
                    "Kích thước gói tin vượt giới hạn UDP (" + bytes.length + " > " + MAX_DATAGRAM_BYTES + " bytes).");
        }
        return bytes;
    }
}

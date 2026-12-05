package ptit.ltm.detai11.core;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.StringJoiner;
import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * DES/ECB and DES/CBC encryption/decryption for fraction batches and phanso.dat binary storage.
 */
public final class DesCrypto {

    public enum Mode {
        ECB(0, "DES/ECB/PKCS5Padding"),
        CBC(1, "DES/CBC/PKCS5Padding");

        private final int code;
        private final String transformation;

        Mode(int code, String transformation) {
            this.code = code;
            this.transformation = transformation;
        }

        private static Mode fromCode(int code) throws IOException {
            return switch (code) {
                case 0 -> ECB;
                case 1 -> CBC;
                default -> throw new IOException("Mã chế độ DES không hợp lệ trong tệp: " + code);
            };
        }
    }

    public record EncryptedPayload(Mode mode, byte[] iv, byte[] ciphertext) {
        public EncryptedPayload {
            Objects.requireNonNull(mode, "Chế độ DES không được null.");
            iv = iv == null ? new byte[0] : iv.clone();
            ciphertext = ciphertext == null ? new byte[0] : ciphertext.clone();
        }

        public String toHexPreview(int maxBytes) {
            if (ciphertext.length == 0) {
                return "";
            }
            int limit = Math.max(0, Math.min(maxBytes, ciphertext.length));
            StringJoiner joiner = new StringJoiner(" ");
            for (int i = 0; i < limit; i++) {
                joiner.add(String.format("%02X", ciphertext[i]));
            }
            if (ciphertext.length > limit) {
                return joiner + " ... (total " + ciphertext.length + " bytes)";
            }
            return joiner.toString();
        }
    }

    private static final byte[] FILE_MAGIC = "PS11".getBytes(StandardCharsets.US_ASCII);
    private static final String PLAINTEXT_PREFIX = "PS11_DATA:";
    private static final String WRONG_KEY_MSG = "Sai khóa giải mã DES hoặc dữ liệu phanso.dat không hợp lệ.";
    private static final int MAX_CIPHER_BYTES = 16 * 1024 * 1024;

    private DesCrypto() {
    }

    public static EncryptedPayload encryptFractions(
            List<PhanSo> fractions, String key8, Mode mode, String iv8) throws GeneralSecurityException {
        Objects.requireNonNull(fractions, "Danh sách phân số không được null.");
        Objects.requireNonNull(mode, "Chế độ DES không được null.");

        byte[] keyBytes = validateKey(key8);
        byte[] ivBytes = validateIvIfCbc(mode, iv8);
        byte[] plaintext = (PLAINTEXT_PREFIX + UdpProtocol.encodeList(fractions)).getBytes(StandardCharsets.UTF_8);

        Cipher cipher = initCipher(Cipher.ENCRYPT_MODE, mode, keyBytes, ivBytes);
        byte[] ciphertext = cipher.doFinal(plaintext);
        return new EncryptedPayload(mode, ivBytes, ciphertext);
    }

    public static List<PhanSo> decryptFractions(
            EncryptedPayload payload, String key8, Mode expectedMode, String iv8) throws GeneralSecurityException {
        if (payload == null) {
            throw new GeneralSecurityException(WRONG_KEY_MSG);
        }
        Objects.requireNonNull(expectedMode, "Chế độ DES mong đợi không được null.");

        byte[] keyBytes = validateKey(key8);
        byte[] ivBytes = validateIvIfCbc(expectedMode, iv8);
        if (payload.mode() != expectedMode) {
            throw new GeneralSecurityException(
                    "Chế độ DES không khớp: chọn " + expectedMode + " nhưng dữ liệu là " + payload.mode() + ".");
        }

        try {
            Cipher cipher = initCipher(Cipher.DECRYPT_MODE, expectedMode, keyBytes, ivBytes);
            byte[] plainBytes = cipher.doFinal(payload.ciphertext());
            String plainText = new String(plainBytes, StandardCharsets.UTF_8);
            // Sentinel prefix catches wrong keys even when PKCS5 padding bytes happen to align.
            if (!plainText.startsWith(PLAINTEXT_PREFIX)) {
                throw new GeneralSecurityException(WRONG_KEY_MSG);
            }
            return UdpProtocol.decodeList(plainText.substring(PLAINTEXT_PREFIX.length()));
        } catch (GeneralSecurityException ex) {
            throw new GeneralSecurityException(WRONG_KEY_MSG, ex);
        } catch (IllegalArgumentException ex) {
            throw new GeneralSecurityException(WRONG_KEY_MSG, ex);
        }
    }

    public static EncryptedPayload encryptToFile(
            List<PhanSo> fractions, Path file, String key8, Mode mode, String iv8) throws Exception {
        Objects.requireNonNull(file, "Đường dẫn tệp đầu ra không được null.");
        EncryptedPayload payload = encryptFractions(fractions, key8, mode, iv8);

        Path parent = file.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }

        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(file)))) {
            out.write(FILE_MAGIC);
            out.writeByte(payload.mode().code);
            out.writeByte(payload.iv().length);
            out.write(payload.iv());
            out.writeInt(payload.ciphertext().length);
            out.write(payload.ciphertext());
        }
        return payload;
    }

    public static EncryptedPayload readEncryptedFile(Path file) throws Exception {
        Objects.requireNonNull(file, "Đường dẫn tệp đầu vào không được null.");
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(file)))) {
            byte[] magic = in.readNBytes(FILE_MAGIC.length);
            if (!Arrays.equals(magic, FILE_MAGIC)) {
                throw new IOException("Định dạng tệp phanso.dat không hợp lệ (sai header PS11).");
            }
            Mode mode = Mode.fromCode(in.readUnsignedByte());
            int ivLen = in.readUnsignedByte();
            int expectedIvLen = mode == Mode.CBC ? 8 : 0;
            if (ivLen != expectedIvLen) {
                throw new IOException("Độ dài IV không khớp với chế độ " + mode + ": " + ivLen);
            }
            byte[] iv = in.readNBytes(ivLen);
            if (iv.length != ivLen) {
                throw new IOException("Tệp phanso.dat bị cắt ngắn ở phần IV.");
            }
            int cipherLen = in.readInt();
            if (cipherLen <= 0 || cipherLen > MAX_CIPHER_BYTES) {
                throw new IOException("Độ dài bản mã không hợp lệ: " + cipherLen);
            }
            byte[] ciphertext = in.readNBytes(cipherLen);
            if (ciphertext.length != cipherLen || in.read() != -1) {
                throw new IOException("Tệp phanso.dat bị hỏng hoặc dư dữ liệu.");
            }
            return new EncryptedPayload(mode, iv, ciphertext);
        }
    }

    public static List<PhanSo> decryptFromFile(Path file, String key8, Mode mode, String iv8) throws Exception {
        EncryptedPayload payload = readEncryptedFile(file);
        return decryptFractions(payload, key8, mode, iv8);
    }

    private static Cipher initCipher(int opMode, Mode mode, byte[] keyBytes, byte[] ivBytes)
            throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance(mode.transformation);
        SecretKeySpec keySpec = new SecretKeySpec(keyBytes, "DES");
        if (mode == Mode.CBC) {
            cipher.init(opMode, keySpec, new IvParameterSpec(ivBytes));
        } else {
            cipher.init(opMode, keySpec);
        }
        return cipher;
    }

    private static byte[] validateKey(String key8) {
        if (key8 == null || key8.getBytes(StandardCharsets.UTF_8).length != 8) {
            throw new IllegalArgumentException("Khóa DES phải đúng 8 ký tự (8 byte).");
        }
        return key8.getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] validateIvIfCbc(Mode mode, String iv8) {
        if (mode != Mode.CBC) {
            return new byte[0];
        }
        if (iv8 == null || iv8.getBytes(StandardCharsets.UTF_8).length != 8) {
            throw new IllegalArgumentException("IV cho chế độ DES/CBC phải đúng 8 ký tự.");
        }
        return iv8.getBytes(StandardCharsets.UTF_8);
    }
}

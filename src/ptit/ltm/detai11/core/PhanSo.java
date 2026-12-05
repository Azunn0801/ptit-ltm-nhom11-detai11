package ptit.ltm.detai11.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Raw fraction domain model without GCD simplification; denominator must be positive.
 */
public record PhanSo(int tuSo, int mauSo) {

    public PhanSo {
        if (mauSo <= 0) {
            throw new IllegalArgumentException("Mẫu số phải lớn hơn 0, nhận được: " + mauSo);
        }
    }

    /**
     * Returns true iff n >= 2 and n has no integer divisor in [2, floor(sqrt(n))].
     */
    public static boolean isPrime(int n) {
        if (n < 2) {
            return false;
        }
        if (n == 2) {
            return true;
        }
        if (n % 2 == 0) {
            return false;
        }
        int limit = (int) Math.sqrt(n);
        for (int d = 3; d <= limit; d += 2) {
            if (n % d == 0) {
                return false;
            }
        }
        return true;
    }

    public boolean hasPrimeDenominator() {
        return isPrime(mauSo);
    }

    public String toWire() {
        return tuSo + "/" + mauSo;
    }

    @Override
    public String toString() {
        return toWire();
    }

    public static PhanSo fromWire(String token) {
        if (token == null || token.isBlank()) {
            throw new IllegalArgumentException("Chuỗi phân số không được rỗng.");
        }
        String[] parts = token.trim().split("/", -1);
        if (parts.length != 2) {
            throw new IllegalArgumentException("Định dạng phân số không hợp lệ (cần tu/mau): " + token);
        }
        try {
            int tu = Integer.parseInt(parts[0].trim());
            int mau = Integer.parseInt(parts[1].trim());
            return new PhanSo(tu, mau);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Tử số hoặc mẫu số không phải số nguyên hợp lệ: " + token, ex);
        }
    }

    public static List<PhanSo> generateRandom(int count) {
        if (count < 1 || count > 2000) {
            throw new IllegalArgumentException("Số lượng phân số phải trong khoảng [1, 2000], nhận được: " + count);
        }
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        List<PhanSo> list = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            int tu = rng.nextInt(-99, 100);
            int mau = rng.nextInt(1, 100);
            // Keep raw fractions unsimplified per domain spec.
            list.add(new PhanSo(tu, mau));
        }
        return List.copyOf(list);
    }

    public static List<PhanSo> filterPrimeDenominators(List<PhanSo> list) {
        Objects.requireNonNull(list, "Danh sách phân số không được null.");
        return list.stream()
                .filter(Objects::nonNull)
                .filter(PhanSo::hasPrimeDenominator)
                .toList();
    }
}

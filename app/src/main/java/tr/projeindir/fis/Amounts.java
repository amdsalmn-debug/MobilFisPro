package tr.projeindir.fis;

import java.math.BigDecimal;
import java.math.RoundingMode;

final class Amounts {
    static BigDecimal decimal(String text, BigDecimal max, int scale, boolean positive) {
        String normalized = text.trim().replace(',', '.');
        if (!normalized.matches("[0-9]{1,10}(\\.[0-9]{1," + scale + "})?")) {
            throw new IllegalArgumentException("Geçerli bir sayı girin.");
        }
        BigDecimal value = new BigDecimal(normalized);
        if (value.compareTo(max) > 0 || positive && value.signum() == 0) {
            throw new IllegalArgumentException("Sayı izin verilen aralığın dışında.");
        }
        return value;
    }

    static BigDecimal net(BigDecimal unit, BigDecimal quantity) {
        return unit.multiply(quantity).setScale(2, RoundingMode.HALF_UP);
    }

    static BigDecimal vat(BigDecimal net, BigDecimal percent) {
        return net.multiply(percent).movePointLeft(2).setScale(2, RoundingMode.HALF_UP);
    }
}

package tr.projeindir.fis;

import org.junit.Test;
import java.math.BigDecimal;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

public class AmountsTest {
    @Test public void acceptsTurkishDecimalSeparator() {
        assertEquals(new BigDecimal("12.50"), Amounts.decimal("12,50", new BigDecimal("100"), 2, false));
    }

    @Test public void roundsNetAndVatIndependently() {
        BigDecimal net = Amounts.net(new BigDecimal("0.05"), new BigDecimal("0.500"));
        assertEquals(new BigDecimal("0.03"), net);
        assertEquals(new BigDecimal("0.01"), Amounts.vat(net, new BigDecimal("20")));
    }

    @Test public void rejectsZeroQuantityAndExcessPrecision() {
        assertThrows(IllegalArgumentException.class, () -> Amounts.decimal("0", BigDecimal.TEN, 3, true));
        assertThrows(IllegalArgumentException.class, () -> Amounts.decimal("1,234", BigDecimal.TEN, 2, false));
    }

    @Test public void rejectsOutOfRangeAndScientificNotation() {
        assertThrows(IllegalArgumentException.class, () -> Amounts.decimal("101", new BigDecimal("100"), 2, false));
        assertThrows(IllegalArgumentException.class, () -> Amounts.decimal("1e2", new BigDecimal("100"), 2, false));
    }
}

package tr.projeindir.fis;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

public class ReceiptTextTest {
    private static final String CONTENT = "BİLGİ FİŞİ\nMali değeri yoktur\n\n"
            + "Örnek ambalaj\nAdres satırı\nVergi dairesi: Şişli\nVKN: 0000000000\n"
            + "04.11.2026 11:47:00 +0300\nİşlem no:\n50a60438-fc6c-4189-808d-0af670fac232\n\n"
            + "Muh. poşet\n2 × 500 TL\nKDV %20 · 1200,00 TL\n"
            + "İkinci ürün\nikinci satır\n0,5 × 100,00 TL\nKDV %10 · 55,00 TL\n"
            + "\nAra toplam: 1050,00 TL\nKDV: 205,00 TL\nTOPLAM: 1255,00 TL";

    @Test public void readsServerReceiptAndFormatsAmounts() {
        ReceiptText receipt = ReceiptText.parse(CONTENT);
        assertNotNull(receipt);
        assertEquals("ÖRNEK AMBALAJ", receipt.company[0]);
        assertEquals("04/11/2026", receipt.date);
        assertEquals("11:47", receipt.time);
        assertEquals(2, receipt.items.size());
        assertEquals("MUH. POŞET", receipt.items.get(0).name);
        assertEquals("%20", receipt.items.get(0).rate);
        assertEquals("*1.200,00", receipt.items.get(0).total);
        assertEquals("İKİNCİ ÜRÜN\nİKİNCİ SATIR", receipt.items.get(1).name);
        assertEquals("*1.255,00", receipt.total);
    }

    @Test public void readsOptionalPaymentAndAuthenticatedCashier() {
        ReceiptText receipt = ReceiptText.parse(CONTENT + "\nÖdeme: NAKİT\nKasiyer: operator");
        assertNotNull(receipt);
        assertEquals("NAKİT", receipt.payment);
        assertEquals("operator", receipt.cashier);
    }

    @Test public void preservesManuallyEnteredReferences() {
        ReceiptText receipt = ReceiptText.parse(CONTENT + "\nEKÜ (manuel): 0001\nZ (manuel): 1854");
        assertNotNull(receipt);
        assertEquals("0001", receipt.manualEku);
        assertEquals("1854", receipt.manualZ);
    }

    @Test public void acceptsWindowsNewlinesAndPreservesFallback() {
        assertNotNull(ReceiptText.parse(CONTENT.replace("\n", "\r\n")));
        assertNull(ReceiptText.parse("Mobil Fiş Pro\nBağlantı testi\nTürkçe: ÇĞİÖŞÜ"));
        assertNull(ReceiptText.parse(CONTENT.replace("TOPLAM:", "Sonuç:")));
    }
}

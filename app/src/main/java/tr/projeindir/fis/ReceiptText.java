package tr.projeindir.fis;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class ReceiptText {
    private static final Locale TURKISH = new Locale("tr", "TR");
    private static final String DECIMAL = "[0-9]+(?:,[0-9]+)?";
    private static final Pattern HEADER = Pattern.compile(
            "\\ABİLGİ FİŞİ\\nMali değeri yoktur\\n\\n(.+?)\\n"
            + "([0-9]{2})\\.([0-9]{2})\\.([0-9]{4}) ([0-9]{2}:[0-9]{2}):[0-9]{2} [+-][0-9]{4}"
            + "\\nİşlem no:\\n([0-9a-fA-F-]{36})\\n\\n", Pattern.DOTALL);
    private static final Pattern ITEM = Pattern.compile("(.+?)\\n(" + DECIMAL + ") × (" + DECIMAL
            + ") TL\\nKDV %(" + DECIMAL + ") · (" + DECIMAL + ") TL\\n", Pattern.DOTALL);
    private static final Pattern TOTALS = Pattern.compile("\\nAra toplam: (" + DECIMAL + ") TL\\nKDV: ("
            + DECIMAL + ") TL\\nTOPLAM: (" + DECIMAL + ") TL(?:\\nÖdeme: (NAKİT|KART))?(?:\\nKasiyer: ([^\\n]+))?(?:\\nEKÜ \\(manuel\\): ([0-9]{1,12}))?(?:\\nZ \\(manuel\\): ([0-9]{1,12}))?\\z");

    static final class Item {
        final String name, quantity, unitPrice, rate, total;
        Item(Matcher match) {
            name = upper(match.group(1));
            quantity = match.group(2);
            unitPrice = money(match.group(3));
            rate = "%" + match.group(4);
            total = money(match.group(5));
        }
    }

    final String[] company;
    final String date, time, reference, subtotal, vat, total, payment, cashier, manualEku, manualZ;
    final List<Item> items;

    private ReceiptText(Matcher header, Matcher totals, List<Item> items) {
        company = upper(header.group(1)).split("\\n");
        date = header.group(2) + "/" + header.group(3) + "/" + header.group(4);
        time = header.group(5);
        reference = header.group(6);
        subtotal = money(totals.group(1));
        vat = money(totals.group(2));
        total = money(totals.group(3));
        payment = totals.group(4);
        cashier = totals.group(5);
        manualEku = totals.group(6);
        manualZ = totals.group(7);
        this.items = items;
    }

    static ReceiptText parse(String content) {
        String normalized = content.replace("\r\n", "\n").replace('\r', '\n');
        Matcher header = HEADER.matcher(normalized);
        Matcher totals = TOTALS.matcher(normalized);
        if (!header.find() || !totals.find() || header.end() >= totals.start()) return null;
        Matcher item = ITEM.matcher(normalized).region(header.end(), totals.start());
        ArrayList<Item> items = new ArrayList<>();
        int position = header.end();
        while (item.find()) {
            if (item.start() != position) return null;
            items.add(new Item(item));
            position = item.end();
        }
        return items.isEmpty() || position != totals.start() ? null : new ReceiptText(header, totals, items);
    }

    private static String upper(String value) {
        return value.toUpperCase(TURKISH);
    }

    private static String money(String value) {
        NumberFormat format = NumberFormat.getNumberInstance(TURKISH);
        format.setMinimumFractionDigits(2);
        format.setMaximumFractionDigits(2);
        return "*" + format.format(new BigDecimal(value.replace(',', '.')));
    }
}

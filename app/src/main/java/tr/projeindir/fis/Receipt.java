package tr.projeindir.fis;

import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;
import java.util.UUID;
import org.json.JSONObject;

final class Receipt {
    static final Locale TURKISH = new Locale("tr", "TR");
    final String id = UUID.randomUUID().toString();
    final String date = new SimpleDateFormat("dd.MM.yyyy HH:mm:ss Z", TURKISH).format(new Date());
    final JSONObject company;
    String payment = "";
    String manualEku = "";
    String manualZ = "";
    final ArrayList<Line> lines = new ArrayList<>();

    Receipt(JSONObject company) {
        this.company = company;
    }

    static final class Line {
        final String name;
        final BigDecimal price, qty, rate;

        Line(String name, String price, String qty, String rate) {
            this.name = name.trim();
            if (this.name.isEmpty()) throw new IllegalArgumentException("Ürün adını girin.");
            this.price = Amounts.decimal(price, new BigDecimal("9999999.99"), 2, false);
            this.qty = Amounts.decimal(qty, new BigDecimal("999999.999"), 3, true);
            this.rate = Amounts.decimal(rate, new BigDecimal("100"), 2, false);
        }
    }

    String content(String operator) {
        StringBuilder out = new StringBuilder("BİLGİ FİŞİ\nMali değeri yoktur\n\n");
        out.append(company.optString("name")).append('\n');
        for (String key : new String[]{"address", "tax_office", "tax_number"}) {
            String value = company.optString(key);
            if (!value.isEmpty()) out.append(key.equals("tax_number") ? "VKN: " :
                    key.equals("tax_office") ? "Vergi dairesi: " : "").append(value).append('\n');
        }
        out.append(date).append("\nİşlem no:\n").append(id).append("\n\n");
        BigDecimal subtotal = BigDecimal.ZERO;
        BigDecimal taxes = BigDecimal.ZERO;
        for (Line line : lines) {
            BigDecimal net = Amounts.net(line.price, line.qty);
            BigDecimal vat = Amounts.vat(net, line.rate);
            subtotal = subtotal.add(net);
            taxes = taxes.add(vat);
            out.append(line.name).append('\n').append(format(line.qty)).append(" × ")
                    .append(format(line.price)).append(" TL\nKDV %").append(format(line.rate))
                    .append(" · ").append(format(net.add(vat))).append(" TL\n");
        }
        out.append("\nAra toplam: ").append(format(subtotal)).append(" TL\nKDV: ")
                .append(format(taxes)).append(" TL\nTOPLAM: ")
                .append(format(subtotal.add(taxes))).append(" TL");
        if ("cash".equals(payment) || "card".equals(payment)) {
            out.append("\nÖdeme: ").append("cash".equals(payment) ? "NAKİT" : "KART");
        }
        if (!operator.isEmpty()) out.append("\nKasiyer: ").append(operator);
        if (!manualEku.isEmpty()) out.append("\nEKÜ (manuel): ").append(manualEku);
        if (!manualZ.isEmpty()) out.append("\nZ (manuel): ").append(manualZ);
        return out.toString();
    }

    static String format(BigDecimal value) {
        return value.toPlainString().replace('.', ',');
    }
}

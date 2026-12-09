package tr.projeindir.fis;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import java.util.ArrayList;

final class ThermalReceipt {
    private static final int MARGIN = 20;
    private final int width;
    private final ArrayList<Section> sections = new ArrayList<>();
    private final Paint divider = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int y = 24;

    private static final class Section {
        final StaticLayout text;
        final int x, y;
        final int height;
        Section(StaticLayout text, int x, int y, int height) {
            this.text = text;
            this.x = x;
            this.y = y;
            this.height = height;
        }
    }

    ThermalReceipt(String content, int width) {
        this.width = width;
        divider.setColor(Color.BLACK);
        divider.setStrokeWidth(2);
        ReceiptText receipt = ReceiptText.parse(content);
        if (receipt == null) {
            line(content, 20, false, Layout.Alignment.ALIGN_NORMAL);
            y += 16;
            return;
        }

        for (int i = 0; i < receipt.company.length; i++) {
            line(receipt.company[i], i == 0 ? 23 : 19, i == 0, Layout.Alignment.ALIGN_CENTER);
        }
        y += 20;
        columns(receipt.date, "FİŞ NO: " + receipt.reference.substring(0, 8).toUpperCase(java.util.Locale.ROOT), 19, false);
        line("SAAT: " + receipt.time, 19, false, Layout.Alignment.ALIGN_NORMAL);
        y += 19;
        for (ReceiptText.Item item : receipt.items) {
            TextPaint base = paint(19, false);
            int amountWidth = (int) Math.ceil(base.measureText(item.total)) + 8;
            int rateWidth = (int) Math.ceil(base.measureText(item.rate)) + 10;
            int nameWidth = width - 2 * MARGIN - amountWidth - rateWidth;
            if (nameWidth < 75) {
                line(item.name, 19, false, Layout.Alignment.ALIGN_NORMAL);
                columns(item.rate, item.total, 19, false);
            } else {
                int left = put(item.name, MARGIN, nameWidth, 19, false, Layout.Alignment.ALIGN_NORMAL);
                int center = put(item.rate, MARGIN + nameWidth, rateWidth, 19, false, Layout.Alignment.ALIGN_OPPOSITE);
                int right = put(item.total, width - MARGIN - amountWidth, amountWidth, 19, false, Layout.Alignment.ALIGN_OPPOSITE);
                y += Math.max(left, Math.max(center, right));
            }
            line(item.quantity + " × " + item.unitPrice.substring(1), 16, false, Layout.Alignment.ALIGN_NORMAL);
            y += 7;
        }
        rule();
        columns("ARA TOPLAM", receipt.subtotal, 17, false);
        columns("KDV", receipt.vat, 28, true);
        columns("TOPLAM", receipt.total, 28, true);
        rule();
        if (receipt.payment != null) columns(receipt.payment, receipt.total, 19, false);
        if (receipt.cashier != null) line("KASİYER: " + receipt.cashier, 18, false, Layout.Alignment.ALIGN_NORMAL);
        if (receipt.payment != null || receipt.cashier != null) y += 8;
        y += 9;
        columns("EKÜ NO: " + (receipt.manualEku == null ? "—" : receipt.manualEku),
                "Z NO: " + (receipt.manualZ == null ? "—" : receipt.manualZ), 18, false);
        if (receipt.manualEku != null || receipt.manualZ != null) {
            line("MANUEL REFERANS", 15, false, Layout.Alignment.ALIGN_CENTER);
        }
        y += 12;
        line("UYGULAMA KAYDI", 15, true, Layout.Alignment.ALIGN_CENTER);
        y += 19;
    }

    int height() { return y; }

    void draw(Canvas canvas) { draw(canvas, 0, y); }

    void draw(Canvas canvas, int top, int bottom) {
        for (Section section : sections) {
            if (section.y + section.height < top) continue;
            if (section.y >= bottom) break;
            if (section.text == null) {
                for (int x = MARGIN; x < width - MARGIN; x += 15) {
                    canvas.drawLine(x, section.y, Math.min(x + 8, width - MARGIN), section.y, divider);
                }
            } else {
                canvas.save();
                canvas.translate(section.x, section.y);
                section.text.draw(canvas);
                canvas.restore();
            }
        }
    }

    private void rule() {
        y += 7;
        sections.add(new Section(null, MARGIN, y, 2));
        y += 11;
    }

    private void line(String value, int size, boolean bold, Layout.Alignment alignment) {
        y += put(value, MARGIN, width - 2 * MARGIN, size, bold, alignment);
    }

    private void columns(String label, String amount, int size, boolean bold) {
        int available = width - 2 * MARGIN;
        TextPaint text = paint(size, bold);
        int amountWidth = (int) Math.ceil(text.measureText(amount)) + 3;
        while (size > 16 && text.measureText(label) + amountWidth + 10 > available) {
            text = paint(--size, bold);
            amountWidth = (int) Math.ceil(text.measureText(amount)) + 3;
        }
        if (amountWidth + (int) Math.ceil(text.measureText(label)) + 10 > available) {
            line(label, size, bold, Layout.Alignment.ALIGN_NORMAL);
            line(amount, size, bold, Layout.Alignment.ALIGN_OPPOSITE);
            return;
        }
        int left = put(label, MARGIN, available - amountWidth - 10, size, bold, Layout.Alignment.ALIGN_NORMAL);
        int right = put(amount, width - MARGIN - amountWidth, amountWidth, size, bold, Layout.Alignment.ALIGN_OPPOSITE);
        y += Math.max(left, right);
    }

    private int put(String value, int x, int cells, int size, boolean bold, Layout.Alignment alignment) {
        StaticLayout text = new StaticLayout(value, paint(size, bold), cells, alignment, 1f, 1f, false);
        sections.add(new Section(text, x, y, text.getHeight()));
        return text.getHeight();
    }

    private static TextPaint paint(int size, boolean bold) {
        TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(Color.BLACK);
        paint.setTextSize(size);
        paint.setTypeface(Typeface.create("monospace", bold ? Typeface.BOLD : Typeface.NORMAL));
        return paint;
    }
}

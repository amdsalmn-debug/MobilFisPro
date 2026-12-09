package tr.projeindir.fis;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import java.io.ByteArrayOutputStream;

final class Raster {
    static byte[] encode(String text, int width) {
        ThermalReceipt layout = new ThermalReceipt(text, width);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        output.write(27);
        output.write(64);
        for (int top = 0; top < layout.height(); top += 128) {
            int height = Math.min(128, layout.height() - top);
            Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            canvas.drawColor(Color.WHITE);
            canvas.translate(0, -top);
            layout.draw(canvas, top, top + height);
            int stride = width / 8;
            byte[] header = {29, 118, 48, 0, (byte) stride, (byte) (stride >> 8), (byte) height, 0};
            output.write(header, 0, header.length);
            int[] row = new int[width];
            for (int y = 0; y < height; y++) {
                bitmap.getPixels(row, 0, width, 0, y, width, 1);
                for (int x = 0; x < width; x += 8) {
                    int dots = 0;
                    for (int bit = 0; bit < 8; bit++) {
                        if (Color.red(row[x + bit]) < 160) dots |= 128 >> bit;
                    }
                    output.write(dots);
                }
            }
            bitmap.recycle();
        }
        output.write(10);
        output.write(10);
        output.write(10);
        return output.toByteArray();
    }
}

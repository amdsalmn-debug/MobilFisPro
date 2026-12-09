package tr.projeindir.fis;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONObject;

final class Api {
    static JSONObject call(JSONObject request) throws Exception {
        HttpsURLConnection connection = (HttpsURLConnection)
                new URL("https://projeindir.com.tr/fs/api.php").openConnection();
        try {
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(10000);
            connection.setReadTimeout(15000);
            connection.setRequestMethod("POST");
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            byte[] body = request.toString().getBytes(StandardCharsets.UTF_8);
            connection.setFixedLengthStreamingMode(body.length);
            try (OutputStream stream = connection.getOutputStream()) {
                stream.write(body);
            }
            int status = connection.getResponseCode();
            try (InputStream stream = status == 200 ? connection.getInputStream() : connection.getErrorStream()) {
                if (stream == null) throw new IOException("Sunucu yanıtı: HTTP " + status);
                ByteArrayOutputStream result = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                int count;
                while ((count = stream.read(buffer)) != -1) {
                    if (result.size() + count > 16 * 1024 * 1024) throw new IOException("Sunucu yanıtı çok büyük.");
                    result.write(buffer, 0, count);
                }
                JSONObject json;
                try {
                    json = new JSONObject(result.toString("UTF-8"));
                } catch (org.json.JSONException invalid) {
                    throw new IOException("Sunucu geçerli JSON döndürmedi (HTTP " + status + ").");
                }
                if (status != 200 || json.has("error")) {
                    throw new IOException(json.optString("error", "Sunucu yanıtı: HTTP " + status));
                }
                return json;
            }
        } finally {
            connection.disconnect();
        }
    }
}

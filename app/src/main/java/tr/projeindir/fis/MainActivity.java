package tr.projeindir.fis;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanResult;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONObject;

public final class MainActivity extends Activity {
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor();
    private static final int INK = 0xff182e38;
    private static final int ACCENT = 0xff096552;
    private static final int BACKGROUND = 0xfff2f7f5;
    private final Handler handler = new Handler();
    private LinearLayout root;
    private Runnable back;
    private Runnable pendingPermission;
    private boolean busy;
    private String token;
    private ScanCallback scanning;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(BACKGROUND);
        getWindow().setNavigationBarColor(INK);
        if (Build.VERSION.SDK_INT >= 23) {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        } else {
            getWindow().setStatusBarColor(INK);
        }
        login();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void page(String title, Runnable previous, boolean scroll) {
        back = previous;
        LinearLayout frame = new LinearLayout(this) {
            @Override protected void onMeasure(int widthSpec, int heightSpec) {
                if (getChildCount() != 0) {
                    int available = View.MeasureSpec.getSize(widthSpec) - getPaddingLeft() - getPaddingRight();
                    getChildAt(0).getLayoutParams().width = Math.max(0, Math.min(dp(760), available));
                }
                super.onMeasure(widthSpec, heightSpec);
            }
        };
        frame.setGravity(Gravity.CENTER_HORIZONTAL);
        frame.setBackgroundColor(BACKGROUND);
        if (Build.VERSION.SDK_INT >= 35 && getApplicationInfo().targetSdkVersion >= 35) {
            frame.setOnApplyWindowInsetsListener((view, insets) -> {
                android.graphics.Insets safe = insets.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                view.setPadding(safe.left, safe.top, safe.right, safe.bottom);
                return insets;
            });
        }
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(18), dp(20), dp(24));
        if (scroll) {
            ScrollView view = new ScrollView(this);
            view.setFillViewport(true);
            view.addView(root);
            frame.addView(view, new LinearLayout.LayoutParams(-1, -1));
        } else {
            frame.addView(root, new LinearLayout.LayoutParams(-1, -1));
        }
        setContentView(frame);
        frame.requestApplyInsets();
        if (previous != null) button("‹ Geri", previous);
        TextView heading = label(title);
        heading.setTextSize(29);
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        heading.setPadding(0, dp(8), 0, dp(14));
    }

    @Override public void onBackPressed() {
        if (busy) return;
        if (back == null) super.onBackPressed();
        else back.run();
    }

    private TextView label(String value) {
        TextView text = new TextView(this);
        text.setText(value);
        text.setTextColor(INK);
        text.setTextSize(16);
        text.setPadding(0, dp(5), 0, dp(5));
        root.addView(text);
        return text;
    }

    private EditText field(String hint, String value, int type, int limit) {
        label(hint);
        EditText field = new EditText(this);
        field.setHint(hint);
        field.setInputType(type);
        if (type == (InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL)) {
            field.setKeyListener(android.text.method.DigitsKeyListener.getInstance("0123456789,."));
            field.setRawInputType(type);
        }
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(limit)});
        field.setText(value);
        root.addView(field, new LinearLayout.LayoutParams(-1, -2));
        return field;
    }

    private EditText field(String hint, String value, int limit) {
        return field(hint, value, InputType.TYPE_CLASS_TEXT, limit);
    }

    private void button(String title, Runnable action) {
        Button button = new Button(this);
        button.setAllCaps(false);
        button.setText(title);
        button.setTextColor(Color.WHITE);
        button.setBackgroundTintList(android.content.res.ColorStateList.valueOf(ACCENT));
        button.setMinimumHeight(dp(48));
        root.addView(button, new LinearLayout.LayoutParams(-1, -2));
        button.setOnClickListener(v -> {
            if (!busy) action.run();
        });
    }

    private void message(String title, String body) {
        if (!isFinishing() && !isDestroyed()) new AlertDialog.Builder(this)
                .setTitle(title).setMessage(body).setPositiveButton("Tamam", null).show();
    }

    private interface Job<T> { T run() throws Exception; }
    private interface Result<T> { void show(T result) throws Exception; }

    private <T> void work(String title, Job<T> job, Result<T> result) {
        if (busy) return;
        busy = true;
        AlertDialog progress = new AlertDialog.Builder(this).setMessage(title)
                .setCancelable(false).create();
        progress.show();
        WORK.execute(() -> {
            try {
                T value = job.run();
                runOnUiThread(() -> {
                    busy = false;
                    if (isFinishing() || isDestroyed()) return;
                    progress.dismiss();
                    try { result.show(value); }
                    catch (Exception e) { error(e); }
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    busy = false;
                    if (isFinishing() || isDestroyed()) return;
                    progress.dismiss();
                    error(e);
                });
            }
        });
    }

    private void error(Exception e) {
        String detail = e.getLocalizedMessage();
        message("İşlem tamamlanamadı", detail == null ? "Bağlantıyı kontrol edin." : detail);
    }

    private static JSONObject json(Object... pairs) {
        JSONObject value = new JSONObject();
        try {
            for (int i = 0; i < pairs.length; i += 2) value.put((String) pairs[i], pairs[i + 1]);
        } catch (org.json.JSONException e) { throw new IllegalArgumentException(e); }
        return value;
    }

    private JSONObject request(String action, Object... fields) {
        JSONObject value = json(fields);
        try { value.put("action", action).put("token", token); }
        catch (org.json.JSONException e) { throw new IllegalArgumentException(e); }
        return value;
    }

    private void call(JSONObject value, Result<JSONObject> result) {
        work("Sunucuya bağlanılıyor…", () -> Api.call(value), result);
    }

    private static String text(EditText view) { return view.getText().toString().trim(); }

    private void login() {
        token = null;
        page("Mobil Fiş Pro", null, true);
        label("Şirketlerinizi yönetin ve bilgi fişi hazırlayın.");
        EditText user = field("Kullanıcı adı", "", 100);
        EditText password = field("Şifre", "", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD, 256);
        button("Giriş yap", () -> {
            if (text(user).isEmpty() || password.length() == 0) {
                message("Bilgileri girin", "Kullanıcı adı ve şifre zorunludur.");
                return;
            }
            call(json("action", "login", "username", text(user), "password", password.getText().toString()), response -> {
                String session = response.getString("token");
                if (session.trim().isEmpty()) throw new IllegalStateException("Sunucu oturum anahtarı göndermedi.");
                token = session;
                password.setText("");
                menu();
            });
        });
    }

    private void menu() {
        page("Ana menü", null, true);
        button("Bilgi fişi oluştur", () -> companies(true));
        button("Şirketler", () -> companies(false));
        button("Fiş geçmişi ve baskı kuyruğu", this::history);
        button("Yazıcı ayarları", this::printers);
        button("Oturumu kapat", this::login);
    }

    private void companies(boolean select) {
        work("Şirketler yükleniyor…", () -> {
            JSONArray results = Api.call(request("companies")).getJSONArray("companies");
            ArrayList<Company> companies = new ArrayList<>();
            for (int i = 0; i < results.length(); i++) companies.add(new Company(results.getJSONObject(i)));
            java.text.Collator collator = java.text.Collator.getInstance(Receipt.TURKISH);
            java.util.Collections.sort(companies, (left, right) -> collator.compare(left.name, right.name));
            return companies;
        }, list -> showCompanies(list, select));
    }

    private static String searchKey(String value) {
        return java.text.Normalizer.normalize(value.toLowerCase(Receipt.TURKISH), java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "").replace('ı', 'i');
    }

    private static final class Company {
        final JSONObject data;
        final String name, key;
        Company(JSONObject data) {
            this.data = data;
            name = data.optString("name");
            key = searchKey(name + " " + data.optString("tax_number") + " "
                    + data.optString("tax_office") + " " + data.optString("address"));
        }
    }

    private void showCompanies(ArrayList<Company> companies, boolean select) {
        page(select ? "Fiş için şirket seçin" : "Şirketler", this::menu, false);
        button("Şirket ekle", () -> editCompany(null, select));
        button("Listeyi yenile", () -> companies(select));
        EditText query = field("Firma adı, VKN, vergi dairesi veya adres", "", 150);
        TextView count = label("");
        ListView list = new ListView(this);
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        ArrayList<Company> filtered = new ArrayList<>();
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, new ArrayList<>());
        list.setAdapter(adapter);
        Runnable filter = () -> {
            String key = searchKey(text(query));
            ArrayList<String> names = new ArrayList<>();
            filtered.clear();
            for (Company company : companies) {
                if (company.key.contains(key)) {
                    filtered.add(company);
                    names.add(company.name);
                }
            }
            adapter.setNotifyOnChange(false);
            adapter.clear();
            adapter.addAll(names);
            adapter.notifyDataSetChanged();
            count.setText(names.isEmpty() ? "Eşleşen şirket yok." : names.size() + " şirket");
        };
        filter.run();
        query.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { filter.run(); }
            @Override public void afterTextChanged(Editable s) { }
        });
        list.setOnItemClickListener((parent, view, position, id) -> {
            if (busy) return;
            JSONObject company = filtered.get(position).data;
            if (select) draft(new Receipt(company), () -> showCompanies(companies, true));
            else editCompany(company, false);
        });
    }

    private void editCompany(JSONObject existing, boolean select) {
        JSONObject company = existing == null ? new JSONObject() : existing;
        page(existing == null ? "Yeni şirket" : "Şirket bilgileri", () -> companies(select), true);
        EditText name = field("Firma adı", company.optString("name"), 180);
        EditText address = field("Adres", company.optString("address"), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE, 500);
        EditText office = field("Vergi dairesi", company.optString("tax_office"), 120);
        EditText number = field("VKN", company.optString("tax_number"), InputType.TYPE_CLASS_NUMBER, 10);
        String id = existing == null ? UUID.randomUUID().toString() : company.optString("id");
        button("Kaydet", () -> {
            if (text(name).isEmpty() || !text(number).matches("[0-9]{10}")) {
                message("Firma bilgilerini kontrol edin", "Firma adı ve 10 haneli VKN zorunludur.");
                return;
            }
            call(request("company_save", "company", json("id", id, "create", existing == null, "name", text(name), "address", text(address),
                    "tax_office", text(office), "tax_number", text(number))), saved -> {
                saved.getJSONObject("company");
                companies(select);
            });
        });
        if (existing != null) button("Şirketi sil", () -> new AlertDialog.Builder(this)
                .setTitle("Şirket silinsin mi?").setMessage(company.optString("name"))
                .setNegativeButton("Vazgeç", null).setPositiveButton("Sil", (d, w) ->
                        call(request("company_delete", "id", id), response -> {
                            if (!response.getBoolean("deleted")) throw new IllegalStateException("Şirket silinemedi.");
                            companies(select);
                        })).show());
    }

    private void draft(Receipt receipt, Runnable previous) {
        page("Bilgi fişi", () -> {
            if (receipt.lines.isEmpty()) previous.run();
            else new AlertDialog.Builder(this).setTitle("Taslak kapatılsın mı?")
                    .setMessage("Bu fişin ürünleri henüz kaydedilmedi.").setNegativeButton("Devam et", null)
                    .setPositiveButton("Taslağı kapat", (d, w) -> previous.run()).show();
        }, true);
        label(receipt.company.optString("name"));
        label(receipt.date);
        button("Ürün ekle", () -> line(receipt, -1, previous));
        for (int i = 0; i < receipt.lines.size(); i++) {
            int index = i;
            Receipt.Line item = receipt.lines.get(i);
            button(item.name + " · " + Receipt.format(item.qty) + " × " + Receipt.format(item.price) + " TL",
                    () -> line(receipt, index, previous));
        }
        if (receipt.lines.isEmpty()) label("Önizleme için en az bir ürün ekleyin.");
        else button("Fişi önizle", () -> preview(receipt, previous));
    }

    private void line(Receipt receipt, int index, Runnable previous) {
        if (index < 0 && receipt.lines.size() >= 100) {
            message("Ürün sınırı", "Bir fişe en fazla 100 satır eklenebilir.");
            return;
        }
        page(index < 0 ? "Ürün ekle" : "Ürünü düzenle", () -> draft(receipt, previous), true);
        Receipt.Line item = index < 0 ? null : receipt.lines.get(index);
        EditText name = field("Ürün adı", item == null ? "" : item.name, 100);
        int decimal = InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL;
        EditText price = field("KDV hariç birim fiyat (TL)", item == null ? "" : item.price.toPlainString(), decimal, 14);
        EditText qty = field("Miktar", item == null ? "1" : item.qty.toPlainString(), decimal, 14);
        EditText vat = field("KDV oranı (%)", item == null ? "" : item.rate.toPlainString(), decimal, 6);
        button("Ürünü kaydet", () -> {
            try {
                Receipt.Line replacement = new Receipt.Line(text(name), text(price), text(qty), text(vat));
                if (index < 0) receipt.lines.add(replacement);
                else receipt.lines.set(index, replacement);
                draft(receipt, previous);
            } catch (IllegalArgumentException invalid) { message("Ürün bilgilerini kontrol edin", invalid.getMessage()); }
        });
        if (index >= 0) button("Ürünü kaldır", () -> {
            receipt.lines.remove(index);
            draft(receipt, previous);
        });
    }

    private void preview(Receipt receipt, Runnable previous) {
        page("Fiş önizleme", () -> draft(receipt, previous), true);
        String content = receipt.content();
        label(content).setTextIsSelectable(true);
        button("Baskı kuyruğuna ekle", () -> {
            JSONArray items = new JSONArray();
            for (Receipt.Line item : receipt.lines) items.put(json("name", item.name,
                    "price", item.price.toPlainString(), "quantity", item.qty.toPlainString(), "vat", item.rate.toPlainString()));
            call(request("receipt_queue", "id", receipt.id, "company_id", receipt.company.optString("id"),
                    "items", items), response -> showJob(response.getJSONObject("job")));
        });
    }

    private void history() {
        historyPage(0);
    }

    private void historyPage(int offset) {
        call(request("receipt_history", "offset", offset), response -> {
            JSONArray jobs = response.getJSONArray("jobs");
            page("Fiş geçmişi ve baskı kuyruğu", this::menu, true);
            button("Yenile", () -> historyPage(offset));
            if (jobs.length() == 0) label("Bu sayfada fiş yok.");
            for (int i = 0; i < jobs.length(); i++) {
                JSONObject job = jobs.getJSONObject(i);
                button(job.optString("company") + " · " + job.optString("created_at") + "\n"
                        + status(job.optString("status")), () ->
                        call(request("receipt_get", "id", job.optString("id")), result -> showJob(result.getJSONObject("job"))));
            }
            if (offset > 0) button("Önceki sayfa", () -> historyPage(Math.max(0, offset - 30)));
            if (response.getBoolean("has_more")) button("Sonraki sayfa", () -> historyPage(offset + 30));
        });
    }

    private static String status(String state) {
        switch (state) {
            case "queued": return "Baskı bekliyor";
            case "sent": return "Yazıcıya gönderildi";
            case "claimed":
            case "unknown": return "Sonuç belirsiz · yeniden baskı kilitli";
            default: return "Durum bilinmiyor";
        }
    }

    private void showJob(JSONObject job) {
        page("Bilgi fişi", this::history, true);
        label(status(job.optString("status")));
        label(job.optString("content")).setTextIsSelectable(true);
        if ("queued".equals(job.optString("status"))) {
            button("Seçili yazıcıya gönder", () -> print(job.optString("id"), job.optString("content"), false));
        }
        button("Ana menü", this::menu);
    }

    private android.content.SharedPreferences settings() { return getSharedPreferences("printer", MODE_PRIVATE); }

    private void printers() {
        page("Yazıcı ayarları", this::menu, true);
        label(settings().getString("name", "Yazıcı seçilmedi"));
        int width = settings().getInt("width", 384);
        label(width == 384 ? "58 mm · 384 nokta" : "80 mm · 576 nokta");
        button("Kağıt genişliğini seç", () -> new AlertDialog.Builder(this).setTitle("Kağıt genişliği")
                .setSingleChoiceItems(new String[]{"58 mm", "80 mm"}, width == 384 ? 0 : 1, (dialog, which) -> {
                    settings().edit().putInt("width", which == 0 ? 384 : 576).apply();
                    dialog.dismiss();
                    printers();
                }).setNegativeButton("Vazgeç", null).show());
        button("Eşleştirilmiş Classic SPP yazıcılar", () -> permission(false, this::classic));
        button("Yakındaki BLE yazıcıları tara", () -> permission(true, this::scan));
        button("Bağlantıyı kontrol et", () -> permission(false, this::checkPrinter));
        button("Test baskısı", () -> print(UUID.randomUUID().toString(),
                "Mobil Fiş Pro\nBağlantı testi\nTürkçe: ÇĞİÖŞÜ çğıöşü", true));
    }

    private BluetoothAdapter bluetooth() {
        BluetoothManager manager = (BluetoothManager) getSystemService(BLUETOOTH_SERVICE);
        BluetoothAdapter adapter = manager == null ? null : manager.getAdapter();
        if (adapter == null) throw new IllegalStateException("Cihaz Bluetooth desteklemiyor.");
        if (!adapter.isEnabled()) throw new IllegalStateException("Bluetooth'u ayarlardan açın.");
        return adapter;
    }

    private void permission(boolean scan, Runnable action) {
        ArrayList<String> permissions = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 31) {
            permissions.add(Manifest.permission.BLUETOOTH_CONNECT);
            if (scan) permissions.add(Manifest.permission.BLUETOOTH_SCAN);
        } else if (Build.VERSION.SDK_INT >= 23 && scan) {
            permissions.add(Manifest.permission.ACCESS_FINE_LOCATION);
        }
        ArrayList<String> missing = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 23) for (String permission : permissions) {
            if (checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) missing.add(permission);
        }
        if (missing.isEmpty()) {
            try { action.run(); } catch (RuntimeException e) { error(e); }
        } else {
            pendingPermission = () -> {
                try { action.run(); } catch (RuntimeException e) { error(e); }
            };
            requestPermissions(missing.toArray(new String[0]), 7);
        }
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if (code != 7 || pendingPermission == null) return;
        Runnable action = pendingPermission;
        pendingPermission = null;
        if (results.length == 0) return;
        for (int result : results) if (result != PackageManager.PERMISSION_GRANTED) {
            message("Bluetooth izni gerekli", "Yazıcı işlemi için istenen izni verin.");
            return;
        }
        action.run();
    }

    private void classic() {
        ArrayList<BluetoothDevice> devices = new ArrayList<>(bluetooth().getBondedDevices());
        if (devices.isEmpty()) {
            message("Eşleştirilmiş yazıcı yok", "Yazıcıyı Android Bluetooth ayarlarından eşleştirin.");
            return;
        }
        select(devices, false);
    }

    private void scan() {
        android.bluetooth.le.BluetoothLeScanner scanner = bluetooth().getBluetoothLeScanner();
        if (scanner == null) throw new IllegalStateException("BLE tarama kullanılamıyor.");
        LinkedHashMap<String, BluetoothDevice> devices = new LinkedHashMap<>();
        AlertDialog progress = new AlertDialog.Builder(this).setTitle("BLE yazıcılar aranıyor")
                .setMessage("Yazıcının açık ve yakında olduğunu kontrol edin.")
                .setNegativeButton("Vazgeç", null).create();
        ScanCallback callback = new ScanCallback() {
            @Override public void onScanResult(int type, ScanResult result) {
                runOnUiThread(() -> {
                    if (scanning == this) devices.put(result.getDevice().getAddress(), result.getDevice());
                });
            }
            @Override public void onScanFailed(int code) {
                runOnUiThread(() -> {
                    if (scanning != this) return;
                    progress.dismiss();
                    message("BLE taraması başarısız", "Android tarama hatası: " + code);
                });
            }
        };
        scanning = callback;
        progress.setOnDismissListener(d -> {
            if (scanning == callback) {
                scanning = null;
                try { scanner.stopScan(callback); } catch (RuntimeException ignored) { }
            }
        });
        progress.show();
        try { scanner.startScan(callback); }
        catch (RuntimeException e) { progress.dismiss(); throw e; }
        handler.postDelayed(() -> {
            if (scanning != callback || isDestroyed() || isFinishing()) return;
            progress.dismiss();
            if (devices.isEmpty()) message("BLE cihazı bulunamadı", "Yazıcıyı açıp yeniden tarayın.");
            else select(new ArrayList<>(devices.values()), true);
        }, 7000);
    }

    private void select(ArrayList<BluetoothDevice> devices, boolean ble) {
        String[] labels = new String[devices.size()];
        for (int i = 0; i < devices.size(); i++) {
            BluetoothDevice device = devices.get(i);
            labels[i] = (device.getName() == null ? "Adsız cihaz" : device.getName()) + " · " + device.getAddress();
        }
        new AlertDialog.Builder(this).setTitle(ble ? "BLE yazıcısını seçin" : "Classic SPP yazıcısını seçin")
                .setItems(labels, (d, index) -> settings().edit().putString("name", labels[index])
                        .putString("address", devices.get(index).getAddress()).putBoolean("ble", ble).apply())
                .setOnDismissListener(d -> printers()).show();
    }

    private BluetoothDevice selected() {
        String address = settings().getString("address", "");
        if (address.isEmpty()) throw new IllegalStateException("Önce Yazıcı ayarları bölümünden yazıcı seçin.");
        return bluetooth().getRemoteDevice(address);
    }

    private void checkPrinter() {
        BluetoothDevice device = selected();
        boolean ble = settings().getBoolean("ble", false);
        work("Yazıcı bağlantısı kontrol ediliyor…", () -> {
            try (Printer printer = Printer.connect(getApplicationContext(), device, ble)) { return true; }
        }, ignored -> message("Yazıcı bağlı", "Bluetooth bağlantısı başarıyla kuruldu."));
    }

    private void print(String id, String content, boolean test) {
        permission(false, () -> {
            BluetoothDevice device = selected();
            boolean ble = settings().getBoolean("ble", false);
            int width = settings().getInt("width", 384);
            JSONObject claim = request("print_claim", "id", id, "test", test, "printer", device.getAddress(),
                    "width", width);
            String session = token;
            work("Baskı için sunucu onayı alınıyor…", () -> {
                byte[] bytes = Raster.encode(content, width);
                try (Printer printer = Printer.connect(getApplicationContext(), device, ble)) {
                    JSONObject authorization = Api.call(claim);
                    String grant = authorization.getString("grant");
                    if (!authorization.getBoolean("authorized") || grant.isEmpty()
                            || !id.equals(authorization.getString("id"))) {
                        throw new IllegalStateException("Sunucu bu baskıya izin vermedi.");
                    }
                    try {
                        printer.write(bytes);
                    } catch (Exception failed) {
                        try { Api.call(json("action", "print_finish", "token", session, "id", id,
                                "grant", grant, "status", "unknown")); } catch (Exception ignored) { }
                        throw new IllegalStateException("Aktarım kesildi. Kağıdı kontrol edin ve fişi tekrar göndermeyin.", failed);
                    }
                    try {
                        return Api.call(json("action", "print_finish", "token", session, "id", id,
                                "grant", grant, "status", "sent"));
                    } catch (Exception failed) {
                        throw new IllegalStateException("Veri yazıcıya gönderildi ancak sunucu kaydı doğrulanamadı. Kağıdı kontrol edin.", failed);
                    }
                }
            }, response -> {
                if (!"sent".equals(response.getString("status"))) throw new IllegalStateException("Baskı durumu doğrulanamadı.");
                if (!test) history();
                else message("Test baskısı gönderildi", "Fiziksel çıktıyı yazıcıdan kontrol edin.");
            });
        });
    }
}

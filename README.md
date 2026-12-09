# Mobil Fiş Pro

Java ile geliştirilen telefon ve tablet uygulaması, Android 5–16 (API 21–36) için bilgi fişi hazırlar. İnternet ve sunucu oturumu gerekir. Fiş üzerinde mali değer taşımadığı belirtilir. Uygulama mali cihaz kimliği üretmez ve mali cihaz entegrasyonu içermez.

## Derleme

JDK 17, Gradle 8.11.1 ve Android SDK 36 ile:

```sh
gradle :app:testDebugUnitTest :app:assembleDebug
```

GitHub Actions aynı komutla testleri ve derlemeyi çalıştırır. Başarılı çalışmanın `MobilFisPro-debug` artifact'i debug APK içerir.

## Mevcut API ve canlı doğrulama

Uygulama HTTPS üzerinden `https://projeindir.com.tr/fs/api.php` adresine JSON POST gönderir. Mevcut sözleşme korunur:

| İşlem | İstek alanları | Başarılı yanıt |
| --- | --- | --- |
| `login` | `username`, `password` | `token` |
| `companies` | `token` | `companies` dizisi |

Canlı sunucu GET isteğini 405, yetkisiz şirket isteğini 401 ile reddetti. Yetkili test hesabı ile giriş ve boş şirket listesi doğrulandı. Şirket alanlarının mevcut canlı şeması, listede kayıt bulunmadığından ayrıca doğrulanmalıdır. Fiş geçmişi ve baskı yetkisi için gönderilen salt okunur denemeler `Bilinmeyen işlem` yanıtı verdi. Depo, üretimdeki `api.php` kaynaklarını içermiyor.

## PHP uzantısının kurulumu

`server/mobile.php` ve `server/schema.sql` PHP 8.1+ (64 bit), `pdo_sqlite`, `mbstring` ve SQLite 3.24+ gerektirir. Şema dosyasını bir defa çalıştırın. SQLite dosyasını web kökü dışında tutun ve PHP servis kullanıcısı için yazılabilir yapın. Veritabanını ve API kaynaklarını yedekleyin.

Mevcut şirketleri üretim geçişinden önce `companies` tablosuna taşıyın. Her satırın `owner` değeri, doğrulanmış mevcut token'ın bağlı olduğu değişmez kullanıcı kimliğiyle eşleşmeli. Her şirket için UUID v4 oluşturun ve mevcut uygulamaların ihtiyaç duyduğu ID eşlemesini saklayın. Üretim API'sine bu bölümü, mevcut JSON ayrıştırma ve token doğrulamasından sonra, işlemler dağıtılmadan önce ekleyin. Aşağıdaki değişkenler mevcut sunucunun doğrulanmış yetkilendirme katmanına bağlanır.

```php
require_once '/srv/mobilfis/mobile.php';

$actions = [
    'companies', 'company_save', 'company_delete', 'receipt_queue',
    'receipt_history', 'receipt_get', 'print_claim', 'print_finish',
];
if (in_array($request['action'] ?? '', $actions, true)) {
    header('Content-Type: application/json; charset=utf-8');
    header('Cache-Control: no-store');
    try {
        $db = new PDO('sqlite:/srv/mobilfis/mobile.sqlite');
        $api = new MobileApi($db, $authenticatedUserId, $serverAcl);
        echo json_encode($api->handle($request), JSON_UNESCAPED_UNICODE | JSON_THROW_ON_ERROR);
    } catch (DomainException $e) {
        http_response_code($e->getCode());
        echo json_encode(['error' => $e->getMessage()], JSON_UNESCAPED_UNICODE);
    } catch (Throwable $e) {
        error_log(get_class($e) . ': ' . $e->getMessage());
        http_response_code(500);
        echo '{"error":"Sunucu işlemi tamamlayamadı."}';
    }
    exit;
}
```

`$serverAcl`, mevcut hesabın sunucuda belirlenen `companies_read`, `companies_write`, `receipts_read`, `receipts_write` ve `print` izinlerini boolean olarak temin eder. Tanımsız izinler reddedilir. İzinleri veya kullanıcı kimliğini istemci JSON'undan almayın. Test ve normal baskı aynı `print` yetkisine tabidir. Mevcut oturum açma, token doğrulama ve 401 davranışı sunucuda çalışmaya devam eder. Eski şirket listesinin başka tüketicileri varsa geçişten önce alanları ve kimlik eşlemelerini doğrulayın.

Her genişletilmiş istek mevcut `token` alanını taşır:

| İşlem | Ek istek alanları | Başarılı yanıt |
| --- | --- | --- |
| `company_save` | `company` içinde `id` (UUID v4), boolean `create`, `name`, `address`, `tax_office`, 10 haneli `tax_number` | `company` |
| `company_delete` | `id` | `deleted` |
| `receipt_queue` | UUID v4 `id`, `company_id`, en fazla 100 `items`, isteğe bağlı `payment` (`cash` veya `card`), isteğe bağlı `manual_eku` ve `manual_z` (en fazla 12 rakam) | `job` |
| `receipt_history` | `offset` | `jobs`, `has_more` |
| `receipt_get` | `id` | `job` |
| `print_claim` | `id`, boolean `test`, MAC `printer`, 384 veya 576 `width` | `authorized`, `id`, tek kullanımlık `grant` |
| `print_finish` | `id`, `grant`, `status` (`sent` veya `unknown`) | `status` |

Ürün satırı `name` ve ondalık noktalı metin olarak `price`, `quantity`, `vat` taşır. Sunucu hesapları ve fiş içeriğini şirket kaydından üretir, tarihini İstanbul saatine göre ekler. Ödeme seçimi bilgi fişinde görüntülenir. Kasiyer doğrulanmış hesaptan alınır. Manuel EKÜ ve Z referansları fişte manuel olarak işaretlenir. Mali cihaz sayaç değerleri yetkili cihaz entegrasyonu gerektirir.

Aynı fiş kimliğiyle aynı kuyruğa alma isteği güvenle yinelenebilir. Sunucu yalnızca bir isteğin `queued` durumunu `claimed` yapmasına izin verir. Aktarım başlamadan önce HTTPS onayı zorunludur. Ağ, uygulama veya yazıcı kesintisinde `claimed` ve `unknown` kayıtları otomatik yeniden basılmaz. `sent` kaydı aktarımı ifade eder. Termal kağıt çıktısı yazıcı üzerinde kontrol edilir. Yetkili mali cihaz entegrasyonu eklenirse cihazdan alınan bilgiler sunucu tarafından doğrulanmalı ve saklanmalıdır.

## Cihaz üzerinde doğrulama

- Android 5 ve 16 telefonlarda, ayrıca bir tablette giriş, liste araması, şirket CRUD, sayısal giriş, önizleme, döndürme, klavye ve sistem çubuklarını kontrol edin.
- 10.000 şirketle Türkçe ad ve VKN filtresini, kaydırmayı ve daha eski Android cihazlardaki yanıt süresini ölçün.
- 58 mm ve 80 mm cihazlarda Türkçe karakterleri, satır kaydırmayı, SPP eşleştirmesini ve BLE izinlerini doğrulayın. BLE, yazılabilir FFE0/FFE1, FF00/FF02, ISSC veya Nordic UART profilleriyle sınırlıdır. Android 6–11'de BLE taraması konum izni ve bazı cihazlarda konum servisinin açık olmasını ister.
- Uçak modunda baskıyı, yetkisi kaldırılan hesapla test baskısını, aynı fişi iki telefondan göndermeyi ve aktarım sırasında yazıcının kapanmasını deneyin. Beklenen sonuç çevrimdışı veya yetkisiz baskının engellenmesi ve belirsiz fişin yeniden basılmamasıdır.

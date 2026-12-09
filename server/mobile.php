<?php
declare(strict_types=1);

/**
 * Call from api.php after verifying the existing token. Keep login and token
 * verification in api.php. See README.md for migration and ACL wiring.
 */
final class MobileApi
{
    private $db;
    private $owner;
    private $acl;

    public function __construct(PDO $db, string $owner, array $acl)
    {
        if ($owner === '') {
            throw new InvalidArgumentException('Stable authenticated user ID is required');
        }
        $this->db = $db;
        $this->owner = $owner;
        $this->acl = $acl;
        $db->setAttribute(PDO::ATTR_ERRMODE, PDO::ERRMODE_EXCEPTION);
        $db->exec('PRAGMA busy_timeout = 5000');
    }

    public function handle(array $request): array
    {
        $action = $request['action'] ?? '';
        switch ($action) {
            case 'companies':
                $this->permit('companies_read');
                return ['companies' => $this->query(
                    'SELECT id, name, address, tax_office, tax_number FROM companies WHERE owner = ? ORDER BY id',
                    [$this->owner]
                )->fetchAll(PDO::FETCH_ASSOC)];
            case 'company_save':
                $this->permit('companies_write');
                return $this->saveCompany($request['company'] ?? []);
            case 'company_delete':
                $this->permit('companies_write');
                $deleted = $this->query('DELETE FROM companies WHERE owner = ? AND id = ?',
                    [$this->owner, $this->uuid($request['id'] ?? null)])->rowCount();
                return ['deleted' => $deleted === 1];
            case 'receipt_queue':
                $this->permit('companies_read');
                $this->permit('receipts_write');
                return $this->enqueue($request);
            case 'receipt_history':
                $this->permit('receipts_read');
                $offset = $request['offset'] ?? 0;
                if (!is_int($offset) || $offset < 0 || $offset > 1000000) {
                    throw new DomainException('Geçersiz sayfa.', 400);
                }
                $rows = $this->query("SELECT id, company, created_at, status FROM jobs
                    WHERE owner = ? AND test = 0 ORDER BY created_at DESC, id DESC LIMIT 31 OFFSET $offset",
                    [$this->owner])->fetchAll(PDO::FETCH_ASSOC);
                return ['jobs' => array_slice($rows, 0, 30), 'has_more' => count($rows) > 30];
            case 'receipt_get':
                $this->permit('receipts_read');
                return ['job' => $this->job($this->uuid($request['id'] ?? null))];
            case 'print_claim':
                $this->permit('print');
                return $this->claim($request);
            case 'print_finish':
                $this->permit('print');
                return $this->finish($request);
            default:
                throw new DomainException('Bilinmeyen işlem', 400);
        }
    }

    private function query(string $sql, array $values): PDOStatement
    {
        $query = $this->db->prepare($sql);
        $query->execute($values);
        return $query;
    }

    private function permit(string $permission): void
    {
        if (($this->acl[$permission] ?? false) !== true) {
            throw new DomainException('Bu işlem için yetkiniz yok.', 403);
        }
    }

    private function uuid($value): string
    {
        if (!is_string($value) || !preg_match('/\A[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}\z/', $value)) {
            throw new DomainException('Geçersiz işlem numarası.', 400);
        }
        return $value;
    }

    private function field($value, int $max, bool $required = false): string
    {
        if (!is_string($value) || !preg_match('//u', $value)) {
            throw new DomainException('Geçersiz metin.', 400);
        }
        $value = trim($value);
        if (($required && $value === '') || mb_strlen($value) > $max
            || preg_match('/[\x00-\x08\x0B\x0C\x0E-\x1F\x7F]/', $value)) {
            throw new DomainException('Geçersiz metin uzunluğu veya karakteri.', 400);
        }
        return $value;
    }

    private function saveCompany($data): array
    {
        if (!is_array($data)) {
            throw new DomainException('Geçersiz şirket bilgileri.', 400);
        }
        $id = $this->uuid($data['id'] ?? null);
        $create = $data['create'] ?? false;
        if (!is_bool($create)) {
            throw new DomainException('Geçersiz şirket işlemi.', 400);
        }
        $name = $this->field($data['name'] ?? null, 180, true);
        $address = $this->field($data['address'] ?? '', 500);
        $office = $this->field($data['tax_office'] ?? '', 120);
        $number = $this->field($data['tax_number'] ?? null, 10, true);
        if (!preg_match('/\A[0-9]{10}\z/', $number)) {
            throw new DomainException('VKN 10 haneli olmalıdır.', 400);
        }
        if ($create) {
            $this->query('INSERT INTO companies (name,address,tax_office,tax_number,owner,id)
                SELECT ?,?,?,?,?,? WHERE (SELECT COUNT(*) FROM companies WHERE owner = ?) < 10000
                ON CONFLICT(owner,id) DO NOTHING',
                [$name, $address, $office, $number, $this->owner, $id, $this->owner]);
            $saved = $this->query('SELECT name,address,tax_office,tax_number FROM companies WHERE owner=? AND id=?',
                [$this->owner, $id])->fetch(PDO::FETCH_ASSOC);
            if (!$saved) {
                throw new DomainException('10.000 şirket sınırına ulaşıldı.', 409);
            }
            if (array_values($saved) !== [$name, $address, $office, $number]) {
                throw new DomainException('Şirket kimliği başka bilgilerle kaydedildi. Listeyi yenileyin.', 409);
            }
        } else {
            $this->query('UPDATE companies SET name=?, address=?, tax_office=?, tax_number=? WHERE owner=? AND id=?',
                [$name, $address, $office, $number, $this->owner, $this->uuid($id)]);
        }
        return ['company' => $this->company($id)];
    }

    private function company(string $id): array
    {
        $row = $this->query('SELECT id,name,address,tax_office,tax_number FROM companies WHERE owner=? AND id=?',
            [$this->owner, $id])->fetch(PDO::FETCH_ASSOC);
        if (!$row) {
            throw new DomainException('Şirket bulunamadı.', 404);
        }
        return $row;
    }

    private function job(string $id): array
    {
        $row = $this->query('SELECT id,company,created_at,status,content FROM jobs WHERE owner=? AND id=? AND test=0',
            [$this->owner, $id])->fetch(PDO::FETCH_ASSOC);
        if (!$row) {
            throw new DomainException('Fiş bulunamadı.', 404);
        }
        return $row;
    }

    private function scaled($value, int $places, int $max, int $min = 0): int
    {
        if (!is_string($value) || !preg_match('/\A[0-9]{1,10}(?:\.[0-9]{1,' . $places . '})?\z/', $value)) {
            throw new DomainException('Geçersiz sayı.', 400);
        }
        $parts = explode('.', $value, 2);
        $scaled = (int) ($parts[0] . str_pad($parts[1] ?? '', $places, '0'));
        if ($scaled < $min || $scaled > $max) {
            throw new DomainException('Sayı izin verilen aralığın dışında.', 400);
        }
        return $scaled;
    }

    private function money(int $cents): string
    {
        return sprintf('%d,%02d', intdiv($cents, 100), $cents % 100);
    }

    private function enqueue(array $request): array
    {
        $id = $this->uuid($request['id'] ?? null);
        $companyId = $this->uuid($request['company_id'] ?? null);
        $items = $request['items'] ?? null;
        if (!is_array($items) || count($items) < 1 || count($items) > 100) {
            throw new DomainException('Fişte 1 ile 100 arasında ürün olmalıdır.', 400);
        }
        $payment = $request['payment'] ?? '';
        if (!in_array($payment, ['', 'cash', 'card'], true)) {
            throw new DomainException('Geçersiz ödeme şekli.', 400);
        }
        $payload = $payment === '' ? [$companyId, $items] : [$companyId, $items, $payment];
        $manualEku = $request['manual_eku'] ?? '';
        $manualZ = $request['manual_z'] ?? '';
        foreach ([$manualEku, $manualZ] as $reference) {
            if (!is_string($reference) || !preg_match('/\A[0-9]{0,12}\z/', $reference)) {
                throw new DomainException('Manuel EKÜ ve Z alanlarına en fazla 12 rakam girin.', 400);
            }
        }
        if ($manualEku !== '' || $manualZ !== '') {
            $payload[] = ['manual_eku' => $manualEku, 'manual_z' => $manualZ];
        }
        $hash = hash('sha256', json_encode($payload, JSON_THROW_ON_ERROR));
        $existing = $this->query('SELECT payload_hash FROM jobs WHERE owner=? AND id=? AND test=0',
            [$this->owner, $id])->fetchColumn();
        if ($existing !== false) {
            if (!hash_equals($existing, $hash)) {
                throw new DomainException('İşlem numarası farklı bir fiş için kullanılmış.', 409);
            }
            return ['job' => $this->job($id)];
        }
        $company = $this->company($companyId);
        $date = new DateTimeImmutable('now', new DateTimeZone('Europe/Istanbul'));
        $content = "BİLGİ FİŞİ\nMali değeri yoktur\n\n" . $company['name'] . "\n";
        foreach (['address' => '', 'tax_office' => 'Vergi dairesi: ', 'tax_number' => 'VKN: '] as $key => $prefix) {
            if ($company[$key] !== '') {
                $content .= $prefix . $company[$key] . "\n";
            }
        }
        $content .= $date->format('d.m.Y H:i:s O') . "\nİşlem no:\n$id\n\n";
        $subtotal = 0;
        $taxes = 0;
        foreach ($items as $item) {
            if (!is_array($item)) {
                throw new DomainException('Geçersiz ürün.', 400);
            }
            $name = $this->field($item['name'] ?? null, 100, true);
            $price = $this->scaled($item['price'] ?? null, 2, 999999999);
            $quantity = $this->scaled($item['quantity'] ?? null, 3, 999999999, 1);
            $rate = $this->scaled($item['vat'] ?? null, 2, 10000);
            $net = intdiv($price * $quantity + 500, 1000);
            $vat = intdiv($net, 10000) * $rate + intdiv(($net % 10000) * $rate + 5000, 10000);
            $subtotal += $net;
            $taxes += $vat;
            $qty = str_replace('.', ',', $item['quantity']);
            $content .= "$name\n$qty × " . $this->money($price) . " TL\nKDV %"
                . str_replace('.', ',', $item['vat']) . ' · ' . $this->money($net + $vat) . " TL\n";
        }
        $content .= "\nAra toplam: " . $this->money($subtotal) . " TL\nKDV: " . $this->money($taxes)
            . " TL\nTOPLAM: " . $this->money($subtotal + $taxes) . ' TL';
        if ($payment !== '') {
            $content .= "\nÖdeme: " . ($payment === 'cash' ? 'NAKİT' : 'KART');
        }
        $content .= "\nKasiyer: " . str_replace(["\r", "\n"], '', $this->owner);
        if ($manualEku !== '') $content .= "\nEKÜ (manuel): " . $manualEku;
        if ($manualZ !== '') $content .= "\nZ (manuel): " . $manualZ;
        $this->query("INSERT INTO jobs (owner,id,company,created_at,status,content,test,payload_hash)
            VALUES (?,?,?,?,'queued',?,0,?) ON CONFLICT(owner,id) DO NOTHING",
            [$this->owner, $id, $company['name'], $date->format('Y-m-d H:i:s'), $content, $hash]);
        $storedHash = $this->query('SELECT payload_hash FROM jobs WHERE owner=? AND id=?',
            [$this->owner, $id])->fetchColumn();
        if (!is_string($storedHash) || !hash_equals($storedHash, $hash)) {
            throw new DomainException('İşlem numarası farklı bir fiş için kullanılmış.', 409);
        }
        return ['job' => $this->job($id)];
    }

    private function claim(array $request): array
    {
        $id = $this->uuid($request['id'] ?? null);
        $test = $request['test'] ?? null;
        $printer = $request['printer'] ?? null;
        $width = $request['width'] ?? null;
        if (!is_bool($test) || !is_string($printer) || !preg_match('/\A(?:[0-9A-F]{2}:){5}[0-9A-F]{2}\z/i', $printer)
            || !in_array($width, [384, 576], true)) {
            throw new DomainException('Geçersiz yazıcı veya kağıt genişliği.', 400);
        }
        $grant = bin2hex(random_bytes(32));
        $hash = hash('sha256', $grant);
        if ($test) {
            $changed = $this->query("INSERT INTO jobs (owner,id,company,created_at,status,content,test,grant_hash,printer,width)
                VALUES (?,?,'',CURRENT_TIMESTAMP,'claimed','',1,?,?,?) ON CONFLICT(owner,id) DO NOTHING",
                [$this->owner, $id, $hash, $printer, $width])->rowCount();
        } else {
            $changed = $this->query("UPDATE jobs SET status='claimed', grant_hash=?, printer=?, width=?
                WHERE owner=? AND id=? AND test=0 AND status='queued'",
                [$hash, $printer, $width, $this->owner, $id])->rowCount();
        }
        if ($changed !== 1) {
            throw new DomainException('Baskı beklemiyor veya işlem daha önce alınmış. Fiş geçmişini kontrol edin.', 409);
        }
        return ['authorized' => true, 'id' => $id, 'grant' => $grant];
    }

    private function finish(array $request): array
    {
        $id = $this->uuid($request['id'] ?? null);
        $grant = $request['grant'] ?? null;
        $status = $request['status'] ?? null;
        if (!is_string($grant) || !preg_match('/\A[0-9a-f]{64}\z/', $grant)
            || !in_array($status, ['sent', 'unknown'], true)) {
            throw new DomainException('Geçersiz baskı sonucu.', 400);
        }
        $changed = $this->query("UPDATE jobs SET status=? WHERE owner=? AND id=? AND grant_hash=?
            AND (status='claimed' OR status=?)", [$status, $this->owner, $id, hash('sha256', $grant), $status])->rowCount();
        if ($changed !== 1) {
            throw new DomainException('Baskı onayı geçersiz.', 409);
        }
        return ['status' => $status];
    }
}

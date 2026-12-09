<?php
declare(strict_types=1);
require __DIR__ . '/mobile.php';

function check(bool $condition): void
{
    if (!$condition) {
        throw new RuntimeException('Test beklentisi karşılanmadı.');
    }
}

function denied(MobileApi $api, array $request, int $code): void
{
    try {
        $api->handle($request);
        throw new RuntimeException('İstek reddedilmeliydi.');
    } catch (DomainException $e) {
        check($e->getCode() === $code);
    }
}

$db = new PDO('sqlite::memory:');
$db->exec(file_get_contents(__DIR__ . '/schema.sql'));
$permissions = array_fill_keys(['companies_read', 'companies_write', 'receipts_read', 'receipts_write', 'print'], true);
$api = new MobileApi($db, 'user-1', $permissions);
$other = new MobileApi($db, 'user-2', $permissions);
$readOnly = new MobileApi($db, 'user-1', ['companies_read' => true]);
$company = ['id' => '50a60438-fc6c-4189-808d-0af670fac232', 'create' => true, 'name' => 'Örnek Şirket',
    'address' => 'İstanbul', 'tax_office' => 'Şişli', 'tax_number' => '0123456789'];
$save = ['action' => 'company_save', 'company' => $company];
denied($readOnly, $save, 403);
check($api->handle($save)['company']['tax_number'] === '0123456789');
$api->handle($save);
check(count($api->handle(['action' => 'companies'])['companies']) === 1);
check(count($other->handle(['action' => 'companies'])['companies']) === 0);
$company['create'] = false;
$company['name'] = 'Güncel Şirket';
check($api->handle(['action' => 'company_save', 'company' => $company])['company']['name'] === 'Güncel Şirket');

$id = 'c08040b5-1e15-40c2-bd51-079452624f84';
$queue = ['action' => 'receipt_queue', 'id' => $id, 'company_id' => $company['id'], 'payment' => 'cash', 'manual_eku' => '0001', 'manual_z' => '1854',
    'items' => [['name' => 'Çağla', 'price' => '0.05', 'quantity' => '0.500', 'vat' => '20'],
        ['name' => 'Yüksek tutar', 'price' => '9999999.99', 'quantity' => '999999.999', 'vat' => '100']]];
$job = $api->handle($queue)['job'];
check(strpos($job['content'], 'KDV %20 · 0,04 TL') !== false);
check(strpos($job['content'], "Ödeme: NAKİT\nKasiyer: user-1") !== false);
check($job === $api->handle($queue)['job']);
check(strpos($job['content'], "EKÜ (manuel): 0001\nZ (manuel): 1854") !== false);
$invalid = $queue;
$invalid['manual_eku'] = '1234567890123';
denied($api, $invalid, 400);
$queue['items'][0]['name'] = 'Değişti';
denied($api, $queue, 409);
$claim = ['action' => 'print_claim', 'id' => $id, 'test' => false, 'printer' => '00:11:22:33:44:55', 'width' => 384];
denied($readOnly, $claim, 403);
denied($other, $claim, 409);
$grant = $api->handle($claim)['grant'];
denied($api, $claim, 409);
$finish = ['action' => 'print_finish', 'id' => $id, 'grant' => $grant, 'status' => 'sent'];
check($api->handle($finish)['status'] === 'sent');
check($api->handle($finish)['status'] === 'sent');
check($api->handle(['action' => 'receipt_history'])['jobs'][0]['status'] === 'sent');
check($api->handle(['action' => 'company_delete', 'id' => $company['id']])['deleted']);
check($api->handle(['action' => 'receipt_get', 'id' => $id])['job']['content'] === $job['content']);

$claim['test'] = true;
$claim['id'] = '999f2507-b60e-4155-93b8-60ecd5fc4909';
denied($readOnly, $claim, 403);
check($api->handle($claim)['authorized']);
denied($api, $claim, 409);
echo "PHP API tests passed\n";

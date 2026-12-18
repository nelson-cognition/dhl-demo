<?php
// Test runner: php tests/run.php
require_once __DIR__ . '/../src/TrackingService.php';

$failed = 0;
$passed = 0;

function scan($code, $date, $terminal = 'Vilnius', $country = 'LT')
{
    return array('status_code' => $code, 'date' => $date, 'terminal' => $terminal, 'country' => $country);
}

function check($name, $expected, $actual)
{
    global $failed, $passed;
    if ($expected === $actual) {
        $passed++;
        echo "ok   $name\n";
    } else {
        $failed++;
        echo "FAIL $name\n     expected " . var_export($expected, true) . "\n     actual   " . var_export($actual, true) . "\n";
    }
}

$service = new TrackingService();

// --- times -----------------------------------------------------------
$r = $service->track('V1', array(scan('10', '2026-07-14 09:12:00')));
check('summer scan is UTC+3', '2026-07-14T09:12:00+03:00', $r['state_since']);

$r = $service->track('V1', array(scan('10', '2026-11-16 09:12:00', 'Riga', 'LV')));
check('winter scan is UTC+2', '2026-11-16T09:12:00+02:00', $r['state_since']);

// --- history ---------------------------------------------------------
$r = $service->track('V2', array(
    scan('20', '2026-11-16 19:05:00'),
    scan('10', '2026-11-16 13:40:00'),
    scan('99', '2026-11-16 14:00:00'),
    scan('20', '2026-11-16 19:05:00'),
    scan('47', '2026-11-16 20:00:00'),
));
check('history sorted, duplicates/internal/unknown dropped', array('10', '20'), array_column($r['history'], 'code'));
check('state is last scan', '20', $r['state']);

// --- failed deliveries -----------------------------------------------
$r = $service->track('V3', array(scan('50', '2026-11-17 08:00:00'), scan('51', '2026-11-17 11:30:00')));
check('one failed delivery keeps parcel in delivery', '51', $r['state']);
check('one failed delivery: no return', false, $r['return_to_sender']);

$r = $service->track('V3', array(
    scan('51', '2026-11-17 11:30:00'),
    scan('50', '2026-11-18 08:00:00'),
    scan('51', '2026-11-18 12:10:00'),
));
check('second failed delivery starts return', '80', $r['state']);
check('second failed delivery: attempts', 2, $r['attempts']);
check('second failed delivery: return', true, $r['return_to_sender']);
check('return starts at second attempt', '2026-11-18T12:10:00+02:00', $r['state_since']);

$r = $service->track('V4', array(scan('50', '2026-11-17 08:00:00'), scan('52', '2026-11-17 10:00:00')));
check('refused parcel returns at once', '80', $r['state']);

$r = $service->track('V5', array(scan('53', '2026-11-17 10:00:00')));
check('wrong address is not a delivery attempt', 0, $r['attempts']);

$r = $service->track('V6', array(
    scan('51', '2026-11-17 11:30:00'),
    scan('50', '2026-11-18 08:00:00'),
    scan('70', '2026-11-18 12:10:00'),
));
check('delivered on second try', '70', $r['state']);
check('delivered on second try: attempts', 1, $r['attempts']);

// --- lockers ---------------------------------------------------------
$r = $service->track('V7', array(scan('60', '2026-11-17 10:15:00', 'Locker Akropolis')));
check('locker parcel kept 5 days, to end of day', '2026-11-22T23:59:59+02:00', $r['pickup_until']);

$r = $service->track('V7', array(scan('60', '2026-10-22 10:15:00', 'Locker Akropolis')));
check('locker deadline across clock change', '2026-10-27T23:59:59+02:00', $r['pickup_until']);

$r = $service->track('V8', array(scan('60', '2026-11-17 10:15:00'), scan('71', '2026-11-18 18:00:00')));
check('collected parcel has no deadline', null, $r['pickup_until']);

$r = $service->track('V9', array(scan('60', '2026-11-17 10:15:00'), scan('61', '2026-11-23 07:00:00')));
check('uncollected locker parcel returns', true, $r['return_to_sender']);

echo "\n$passed passed, $failed failed\n";
exit($failed > 0 ? 1 : 0);

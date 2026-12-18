<?php
// Venipak tracking web service
//   POST /ws/tracking   {"pack_no": "...", "scans": [...]}
//   GET  /ws/ping

require_once __DIR__ . '/../src/TrackingService.php';

header('Content-Type: application/json; charset=utf-8');

$path = parse_url($_SERVER['REQUEST_URI'], PHP_URL_PATH);

if ($path == '/ws/ping') {
    echo json_encode(array('ok' => true));
    exit;
}

if ($path == '/ws/tracking' && $_SERVER['REQUEST_METHOD'] == 'POST') {
    $body = json_decode(file_get_contents('php://input'), true);
    if (!is_array($body) || empty($body['pack_no']) || !isset($body['scans'])) {
        http_response_code(400);
        echo json_encode(array('error' => 'pack_no and scans are required'));
        exit;
    }
    try {
        $service = new TrackingService();
        echo json_encode($service->track($body['pack_no'], $body['scans']));
    } catch (InvalidArgumentException $e) {
        http_response_code(400);
        echo json_encode(array('error' => $e->getMessage()));
    }
    exit;
}

http_response_code(404);
echo json_encode(array('error' => 'not found'));

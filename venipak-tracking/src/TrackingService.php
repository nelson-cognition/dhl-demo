<?php
require_once __DIR__ . '/../config.php';
require_once __DIR__ . '/ScanHistory.php';
require_once __DIR__ . '/ParcelState.php';

class TrackingService
{
    // $scans: rows as stored by the terminals: status_code, date, terminal, country
    public function track($packNo, $scans)
    {
        $history = ScanHistory::build($scans);
        if (count($history) == 0) {
            throw new InvalidArgumentException('No scans for ' . $packNo);
        }
        $state = ParcelState::resolve($history);

        $rows = array();
        foreach ($history as $row) {
            $rows[] = array(
                'code'     => $row['code'],
                'text'     => $row['text'],
                'time'     => $row['time']->format('c'),
                'terminal' => $row['terminal'],
                'country'  => $row['country'],
            );
        }

        return array(
            'pack_no'          => $packNo,
            'state'            => $state['state'],
            'state_text'       => $state['state_text'],
            'state_since'      => $state['state_since']->format('c'),
            'attempts'         => $state['attempts'],
            'return_to_sender' => $state['return_to_sender'],
            'pickup_until'     => $state['pickup_until'] ? $state['pickup_until']->format('c') : null,
            'history'          => $rows,
        );
    }
}

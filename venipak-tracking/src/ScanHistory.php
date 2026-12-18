<?php
require_once __DIR__ . '/StatusCodes.php';

// Cleans the raw scans of one parcel: drops internal and unknown codes,
// removes repeated uploads of the same scan and puts them in time order.
class ScanHistory
{
    public static function build($scans)
    {
        $tz = new DateTimeZone(VP_TIMEZONE);
        $seen = array();
        $history = array();

        foreach ($scans as $scan) {
            $code = isset($scan['status_code']) ? (string) $scan['status_code'] : '';
            if (!StatusCodes::isKnown($code)) {
                continue;
            }
            $terminal = isset($scan['terminal']) ? $scan['terminal'] : '';
            $key = $code . '|' . $scan['date'] . '|' . $terminal;
            if (isset($seen[$key])) {
                continue; // handheld uploaded the same scan twice
            }
            $seen[$key] = true;

            $time = DateTime::createFromFormat('Y-m-d H:i:s', $scan['date'], $tz);
            if ($time === false) {
                throw new InvalidArgumentException('Bad scan date: ' . $scan['date']);
            }
            $history[] = array(
                'code'     => $code,
                'text'     => StatusCodes::text($code),
                'time'     => $time,
                'terminal' => $terminal,
                'country'  => isset($scan['country']) ? $scan['country'] : '',
            );
        }

        usort($history, function ($a, $b) {
            return $a['time']->getTimestamp() - $b['time']->getTimestamp();
        });

        return $history;
    }
}

<?php
require_once __DIR__ . '/StatusCodes.php';

// Works out where a parcel stands for the customer from its scan history.
class ParcelState
{
    public static function resolve($history)
    {
        $attempts = 0;
        foreach ($history as $row) {
            if (StatusCodes::isFailedDelivery($row['code'])) {
                $attempts++;
            }
        }

        $last = $history[count($history) - 1];
        $state = $last['code'];

        // refused parcels go straight back, "not at home" after the 2nd try
        if ($state == StatusCodes::REFUSED) {
            $state = StatusCodes::RETURN_STARTED;
        } elseif ($state == StatusCodes::NOT_AT_HOME && $attempts >= VP_MAX_ATTEMPTS) {
            $state = StatusCodes::RETURN_STARTED;
        }

        $pickupUntil = null;
        if ($state == StatusCodes::IN_LOCKER) {
            $pickupUntil = clone $last['time'];
            $pickupUntil->modify('+' . VP_LOCKER_DAYS . ' days');
            $pickupUntil->setTime(23, 59, 59);
        }

        return array(
            'state'            => $state,
            'state_text'       => StatusCodes::text($state),
            'state_since'      => $last['time'],
            'attempts'         => $attempts,
            'return_to_sender' => $state == StatusCodes::RETURN_STARTED || $state == StatusCodes::RETURNED
                || $state == StatusCodes::LOCKER_EXPIRED,
            'pickup_until'     => $pickupUntil,
        );
    }
}

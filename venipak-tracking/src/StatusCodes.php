<?php
// Scan status codes used by terminals, couriers and lockers.
// See docs/status-codes.md

class StatusCodes
{
    const REGISTERED       = '01';
    const PICKED_UP        = '10';
    const AT_TERMINAL      = '20';
    const LEFT_TERMINAL    = '30';
    const OUT_FOR_DELIVERY = '50';
    const NOT_AT_HOME      = '51';
    const REFUSED          = '52';
    const WRONG_ADDRESS    = '53';
    const IN_LOCKER        = '60';
    const LOCKER_EXPIRED   = '61';
    const DELIVERED        = '70';
    const LOCKER_PICKED_UP = '71';
    const RETURN_STARTED   = '80';
    const RETURNED         = '81';
    const DAMAGED          = '90';
    const INFO             = '99'; // internal note, never shown to the customer

    public static $texts = array(
        '01' => 'Shipment registered',
        '10' => 'Picked up from sender',
        '20' => 'Arrived at terminal',
        '30' => 'Left terminal',
        '50' => 'Out for delivery',
        '51' => 'Recipient not at home',
        '52' => 'Refused by recipient',
        '53' => 'Address incorrect',
        '60' => 'Placed in locker',
        '61' => 'Not collected from locker',
        '70' => 'Delivered',
        '71' => 'Collected from locker',
        '80' => 'Returning to sender',
        '81' => 'Returned to sender',
        '90' => 'Damaged',
    );

    public static function isKnown($code)
    {
        return isset(self::$texts[$code]);
    }

    public static function text($code)
    {
        return self::$texts[$code];
    }

    public static function isFailedDelivery($code)
    {
        return $code == self::NOT_AT_HOME || $code == self::REFUSED;
    }
}

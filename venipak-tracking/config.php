<?php
// Venipak tracking - configuration
// All terminals in LT, LV and EE report scan times in local time, without offset.

define('VP_TIMEZONE', 'Europe/Vilnius');

// parcel goes back to sender after this many failed deliveries
define('VP_MAX_ATTEMPTS', 2);

// days a parcel is kept in a locker / pickup point (until end of that day)
define('VP_LOCKER_DAYS', 5);

date_default_timezone_set(VP_TIMEZONE);

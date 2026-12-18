# prove -l t
use strict;
use warnings;
use Test::More;
use Venipak::Label;

sub label {
    my (%changes) = @_;
    return Venipak::Label::build({ pack_no => 'V10242E0500493', postcode => 'LT-44280', country => 'LT',
                                   service => 'courier', %changes });
}

is_deeply(label(), { pack_no => 'V10242E0500493', barcode => 'V10242E05004938', depot => 'KUN',
                     route => 'LT-KUN-09', service_mark => 'K' }, 'Kaunas courier parcel');

is(label(postcode => '44280')->{route}, 'LT-KUN-09', 'postcode without country prefix');
is(label(postcode => '01103')->{route}, 'LT-VNO-04', 'Vilnius postcode with leading zero');
is(label(postcode => 'LV-1050', country => 'LV')->{route}, 'LV-RIX-03', 'Riga');
is(label(postcode => '51003', country => 'EE')->{route}, 'EE-TAY-04', 'Tartu');

is(label(postcode => 'LV-6001', country => 'LV')->{route}, 'LV-MAN-00', 'postcode outside all depots goes to manual sorting');
is(label(postcode => '4428', country => 'LT')->{depot}, 'MAN', 'wrong length goes to manual sorting');

is(label(service => 'locker')->{service_mark}, 'P', 'locker mark');
is(label(service => 'express')->{service_mark}, 'X', 'express mark');

is(Venipak::Label::check_digit('V10242E0500493'), 8, 'check digit');
is(Venipak::Label::check_digit('V10000E0000000'), 9, 'check digit skips letters');

eval { label(service => 'pallet') };
like($@, qr/unknown service/, 'unknown service is rejected');
eval { label(country => 'PL') };
like($@, qr/unknown country/, 'unknown country is rejected');

done_testing();

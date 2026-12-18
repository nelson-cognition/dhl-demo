package Venipak::Depots;
# Sorting depots by postcode. First match wins.
use strict;
use warnings;

# country => [ [from, to, depot], ... ]   compared on the first two digits
our %RANGES = (
    LT => [
        [  0, 19, 'VNO' ],    # Vilnius
        [ 20, 29, 'PNV' ],    # Panevezys
        [ 30, 39, 'PNV' ],
        [ 40, 59, 'KUN' ],    # Kaunas
        [ 60, 75, 'KUN' ],
        [ 76, 89, 'SQQ' ],    # Siauliai
        [ 90, 99, 'KLJ' ],    # Klaipeda
    ],
    LV => [
        [ 10, 29, 'RIX' ],    # Riga
        [ 30, 39, 'LPX' ],    # Liepaja
        [ 40, 49, 'RIX' ],
        [ 50, 59, 'DGP' ],    # Daugavpils
    ],
    EE => [
        [ 10, 19, 'TLL' ],    # Tallinn
        [ 20, 49, 'TLL' ],
        [ 50, 69, 'TAY' ],    # Tartu
        [ 70, 79, 'TLL' ],
        [ 80, 96, 'EPU' ],    # Parnu
    ],
);

# postcode length per country
our %DIGITS = ( LT => 5, LV => 4, EE => 5 );

sub lookup {
    my ($country, $postcode) = @_;
    my $prefix = substr($postcode, 0, 2);
    foreach my $r (@{ $RANGES{$country} || [] }) {
        return $r->[2] if $prefix >= $r->[0] && $prefix <= $r->[1];
    }
    return undef;
}

1;

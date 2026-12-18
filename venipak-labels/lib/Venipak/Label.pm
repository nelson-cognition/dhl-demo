package Venipak::Label;
# Venipak label data: barcode, sorting depot and delivery tour.
use strict;
use warnings;
use Venipak::Depots;

# printed in the corner of the label
my %SERVICE_MARK = ( courier => 'K', locker => 'P', express => 'X' );

# manual sorting table at the Vilnius hub
my $MANUAL_DEPOT = 'MAN';

sub build {
    my ($req) = @_;
    foreach my $f (qw(pack_no postcode country service)) {
        die "$f is required\n" unless defined $req->{$f} && $req->{$f} ne '';
    }
    my $mark = $SERVICE_MARK{ $req->{service} } or die "unknown service\n";
    my $country = $req->{country};
    die "unknown country\n" unless $Venipak::Depots::DIGITS{$country};

    my $postcode = $req->{postcode};
    $postcode =~ s/^[A-Z]{2}-//;    # LT-44280, LV-1050

    my ($depot, $tour);
    if ($postcode =~ /^\d+$/ && length($postcode) == $Venipak::Depots::DIGITS{$country}) {
        $depot = Venipak::Depots::lookup($country, $postcode);
    }
    if (defined $depot) {
        # 12 tours per depot, by the last two digits of the postcode
        $tour = sprintf('%02d', substr($postcode, -2) % 12 + 1);
    } else {
        $depot = $MANUAL_DEPOT;
        $tour  = '00';
    }

    return {
        pack_no      => $req->{pack_no},
        barcode      => $req->{pack_no} . check_digit($req->{pack_no}),
        depot        => $depot,
        route        => "$country-$depot-$tour",
        service_mark => $mark,
    };
}

# mod 10, weights 3 1 3 1 ... from the right, letters are skipped
sub check_digit {
    my ($pack_no) = @_;
    my @digits = reverse grep { /\d/ } split //, $pack_no;
    my $sum = 0;
    for my $i (0 .. $#digits) {
        $sum += $digits[$i] * ($i % 2 == 0 ? 3 : 1);
    }
    return (10 - $sum % 10) % 10;
}

1;

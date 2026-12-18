#!/usr/bin/perl
# Venipak label web service
#   POST /ws/label   {"pack_no": "...", "postcode": "...", "country": "LT", "service": "courier"}
#   GET  /ws/ping
#
#   perl bin/server.pl [port]
use strict;
use warnings;
use FindBin;
use lib "$FindBin::Bin/../lib";
use IO::Socket::INET;
use JSON::PP;
use Venipak::Label;

my $port = $ARGV[0] || 8085;
my $server = IO::Socket::INET->new(LocalAddr => '127.0.0.1', LocalPort => $port, Listen => 50, ReuseAddr => 1)
    or die "cannot listen on $port: $!\n";
my $json = JSON::PP->new->canonical;
$SIG{PIPE} = 'IGNORE';

while (my $client = $server->accept) {
    my $request = <$client>;
    if (!defined $request) { close $client; next; }
    my ($method, $path) = split ' ', $request;
    my $length = 0;
    while (my $header = <$client>) {
        last if $header =~ /^\r?\n$/;
        $length = $1 if $header =~ /^Content-Length:\s*(\d+)/i;
    }
    my $body = '';
    read($client, $body, $length) if $length;

    my ($code, $reply) = (404, { error => 'not found' });
    if ($method eq 'GET' && $path eq '/ws/ping') {
        ($code, $reply) = (200, { ok => JSON::PP::true });
    } elsif ($method eq 'POST' && $path eq '/ws/label') {
        my $label = eval { Venipak::Label::build($json->decode($body)) };
        if ($@) {
            chomp(my $error = $@);
            ($code, $reply) = (400, { error => $error });
        } else {
            ($code, $reply) = (200, $label);
        }
    }
    my $out = $json->encode($reply);
    my $text = $code == 200 ? 'OK' : $code == 400 ? 'Bad Request' : 'Not Found';
    print $client "HTTP/1.0 $code $text\r\nContent-Type: application/json; charset=utf-8\r\n"
        . "Content-Length: " . length($out) . "\r\nConnection: close\r\n\r\n$out";
    close $client;
}

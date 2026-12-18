#!/usr/bin/env python3
"""Generates the fictional recorded Venipak scans in recorded/venipak-parcels.jsonl.

The output is committed; rerun only to change the data set. Fixed seed, so reruns are identical.
"""
import json
import random
from datetime import datetime, timedelta
from pathlib import Path

rng = random.Random(4127)

TERMINALS = [("Vilnius", "LT"), ("Kaunas", "LT"), ("Klaipėda", "LT"), ("Šiauliai", "LT"), ("Panevėžys", "LT"),
             ("Rīga", "LV"), ("Daugavpils", "LV"), ("Liepāja", "LV"),
             ("Tallinn", "EE"), ("Tartu", "EE"), ("Pärnu", "EE")]
LOCKERS = {"LT": ["Locker Akropolis", "Locker Ozas", "Locker Mega"],
           "LV": ["Locker Alfa", "Locker Spice"],
           "EE": ["Locker Ülemiste", "Locker Lõunakeskus"]}


class Parcel:
    def __init__(self, n):
        self.origin = rng.choice(TERMINALS)
        self.dest = rng.choice(TERMINALS)
        self.pack_no = "V%05dE%07d" % (rng.randint(10000, 10999), 500000 + n)
        day = datetime(2026, 10, 12) + timedelta(days=rng.randint(0, 25))
        self.now = day.replace(hour=rng.randint(7, 15), minute=rng.randint(0, 59))
        self.scans = []

    def scan(self, code, place=None, wait=None):
        if wait:
            self.now += wait
        terminal, country = place or self.dest
        self.scans.append({"status_code": code, "date": self.now.strftime("%Y-%m-%d %H:%M:%S"),
                           "terminal": terminal, "country": country})

    def next_morning(self):
        day = (self.now + timedelta(days=1)).replace(hour=rng.randint(7, 9), minute=rng.randint(0, 59))
        if day.weekday() == 6:
            day += timedelta(days=1)
        self.now = day

    def linehaul(self):
        self.scan("01", self.origin)
        self.scan("10", self.origin, timedelta(minutes=rng.randint(30, 120)))
        self.now = self.now.replace(hour=rng.randint(18, 21), minute=rng.randint(0, 59))
        self.scan("20", self.origin)
        self.scan("30", self.origin, timedelta(minutes=rng.randint(30, 110)))
        self.now = (self.now + timedelta(days=1)).replace(hour=rng.randint(5, 6), minute=rng.randint(0, 59))
        self.scan("20")

    def out(self):
        self.next_morning()
        self.scan("50")

    def visit(self, code):
        self.scan(code, wait=timedelta(minutes=rng.randint(40, 420)))

    def locker(self):
        self.out()
        self.scan("60", (rng.choice(LOCKERS[self.dest[1]]), self.dest[1]),
                  timedelta(minutes=rng.randint(40, 300)))

    def add_noise(self):
        if rng.random() < 0.12:
            self.scans.append(dict(rng.choice(self.scans)))
        if rng.random() < 0.10:
            note = dict(rng.choice(self.scans))
            note["status_code"] = "99"
            self.scans.append(note)
        if rng.random() < 0.04:
            odd = dict(rng.choice(self.scans))
            odd["status_code"] = rng.choice(["47", "15"])
            self.scans.append(odd)
        if rng.random() < 0.15:
            i, j = rng.sample(range(len(self.scans)), 2)
            self.scans[i], self.scans[j] = self.scans[j], self.scans[i]


def delivered(p):
    p.linehaul(); p.out(); p.visit("70")

def delivered_second_try(p):
    p.linehaul(); p.out(); p.visit("51"); p.out(); p.visit("70")

def returned_after_two(p):
    p.linehaul(); p.out(); p.visit("51"); p.out(); p.visit("51")
    if rng.random() < 0.5:
        p.next_morning(); p.scan("80")
        if rng.random() < 0.5:
            p.next_morning(); p.scan("81", p.origin)

def refused(p):
    p.linehaul(); p.out(); p.visit("52")

def locker_waiting(p):
    p.linehaul(); p.locker()

def locker_collected(p):
    p.linehaul(); p.locker()
    p.scan("71", (p.scans[-1]["terminal"], p.dest[1]), timedelta(hours=rng.randint(2, 90)))

def locker_expired(p):
    p.linehaul(); p.locker()
    p.now = (p.now + timedelta(days=6)).replace(hour=7, minute=rng.randint(0, 59))
    p.scan("61", (p.scans[-1]["terminal"], p.dest[1]))

def in_transit(p):
    p.linehaul()
    del p.scans[rng.randint(2, 5):]

def wrong_address(p):
    p.linehaul(); p.out(); p.visit("53"); p.out(); p.visit("70")

def damaged(p):
    p.linehaul(); p.scan("90", wait=timedelta(minutes=rng.randint(10, 90)))

def double_scan(p, then_delivered):
    p.linehaul(); p.out(); p.visit("51")
    p.scan("51", wait=timedelta(seconds=rng.randint(15, 50)))
    if then_delivered:
        p.out(); p.visit("70")


MIX = [(delivered, 235), (delivered_second_try, 60), (returned_after_two, 30), (refused, 15),
       (locker_waiting, 40), (locker_collected, 60), (locker_expired, 15), (in_transit, 25),
       (wrong_address, 10), (damaged, 7)]

parcels = []
n = 0
for scenario, count in MIX:
    for _ in range(count):
        n += 1
        p = Parcel(n)
        scenario(p)
        p.add_noise()
        parcels.append(p)
for then_delivered in (False, False, True):
    n += 1
    p = Parcel(n)
    double_scan(p, then_delivered)
    parcels.append(p)

rng.shuffle(parcels)
out = Path(__file__).resolve().parent.parent / "recorded" / "venipak-parcels.jsonl"
with out.open("w", encoding="utf-8") as f:
    for p in parcels:
        f.write(json.dumps({"pack_no": p.pack_no, "scans": p.scans}, ensure_ascii=False) + "\n")
print(f"{len(parcels)} parcels, {sum(len(p.scans) for p in parcels)} scans -> {out}")

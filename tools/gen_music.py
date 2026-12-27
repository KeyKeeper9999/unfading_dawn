#!/usr/bin/env python3
"""The music of the mod: the scores. What plays them is musickit.py; what chooses among them in the game is Score.java and client/ScoreClient.

    PYTHONPATH=tools python3 tools/gen_music.py [NAME ...]        writes sounds/music/NAME.ogg (all, or the named ones, or 'boss_*')
    ... gen_music.py --list                                       the names

One melody goes through all of it, the DAWN: eight bars that climb towards the light and stop on the step before home. It is whole on the
title screen, plain by a hearth, turned upside down in the Coming's first half, and comes home once only: when the bell is struck.
Lords have two pieces each, for the two halves of their fight, in one key, so that one can give way to the other.
"""
import fnmatch
import os
import sys
from concurrent.futures import ProcessPoolExecutor

from musickit import Piece, loudness, write

OUT = 'src/main/resources/assets/unfading_dawn/sounds/music'
SCORES = {}


def score(f):
    SCORES[f.__name__] = f
    return f


def lord(f):
    """A lord's music, written once for both halves of the fight: boss_NAME and boss_NAME_2."""
    SCORES['boss_' + f.__name__] = lambda: f(1)
    SCORES['boss_' + f.__name__ + '_2'] = lambda: f(2)
    return f


DAWN = 'D4:2 A4:2 | G4:1.5 F4:.5 E4:2 | F4:2 D5:2 | C5:1 Bb4:1 A4:2 | Bb4:1.5 A4:.5 G4:1 F4:1 | E4:2 A4:2 | F4:1 E4:1 D4:1 F4:1 | E4:4'
DAWN_CHORDS = 'Dm C Bb F Gm A Bb A'
HOME = 'F4:1 E4:1 C#4:1 E4:1 | D4:4'
CALM = (0.6, 0.92, 0.55)
PRESS = (0.8, 1.0, 0.85)


def rep(chords, n):
    return ' '.join([chords] * n)


# ================================================================ the places: quiet, slow, with air between the phrases; played through once, then silence

@score
def borough():
    """The Dead Borough: night, a town with nobody up. A cello, a harp counting the hours, a bell a long way off."""
    p = Piece('borough', 58, 4, loop=False, seed=11, hall=3.4, lufs=-22)
    first = 'Dm Dm Bb A Dm Gm A Dm'
    p.drone(0, 29, 'D2 A2', 0.032, 320)
    p.wind(0, 29, 0.007, 420)
    for bar, k in ((0, 0), (12, 0), (21, 1), (27, 0)):
        p.note(p.part('bell', db=-31), bar, 0, 50 - 5 * k, 8, 70)
    p.arp('harp', 1, first, '0.2.4.3.', db=-28, low='D3')
    p.mel('cello', 1, 'D3:3 E3:1 | F3:2 E3:1 D3:1 | D3:3 Bb2:1 | C#3:4 | A3:3 G3:1 | Bb3:2 A3:1 G3:1 | A3:2 E3:2 | F3:4', db=-21, vel=78, shape=CALM)
    p.pad('violas', 5, 'Dm Gm A Dm', low='D3', db=-28, shape=CALM)
    p.arp('harp', 10, 'Bb F Gm Dm Bb Gm A A', '0.2.4.3.', low='Bb2', db=-28)
    p.pad('violas', 10, 'Bb F Gm Dm Bb Gm A A', low='D3', db=-28, shape=CALM)
    p.bass('basses', 10, 'Bb F Gm Dm Bb Gm A A', db=-27, shape=CALM)
    p.mel('ehorn', 10, 'D4:3 F4:1 | C4:4 | Bb3:2 D4:1 G4:1 | F4:4 | D4:2 F4:1 Bb4:1 | A4:2 G4:2 | E4:3 G4:1 | E4:4', db=-22, vel=74, shape=CALM)
    p.pad('choir', 14, 'Bb Gm A A', low='A3', db=-31, shape=CALM)
    # the dawn's own first bars, as somebody might hum them who has forgotten the rest
    p.arp('harp', 19, 'Dm C Bb F Gm A', '0.2.4.3.', low='D3', db=-28)
    p.mel('oohs', 19, 'D4:2 A4:2 | G4:1.5 F4:.5 E4:2 | F4:2 D5:2 | C5:1 Bb4:1 A4:2 | Bb4:2 G4:2 | E4:4', db=-24, vel=66, shape=CALM)
    p.pad('celli', 19, 'Dm C Bb F Gm A', low='D3', db=-28, shape=CALM)
    p.mel('cello', 25, 'D3:3 E3:1 | F3:2 E3:1 D3:1 | E3:4', db=-23, vel=66, shape=CALM)
    p.arp('harp', 25, 'Dm Bb A', '0...2...', low='D3', db=-29)
    return p


@score
def stockade():
    """The High Stockade: a fortress in the last of the light. Horns over low men's voices; a drum somewhere on the wall."""
    p = Piece('stockade', 56, 4, loop=False, seed=12, hall=4.0, lufs=-22)
    a, b = 'Cm Ab Eb Bb Cm Fm G G', 'Ab Eb Fm Cm Ab Fm G Cm'
    p.drone(0, 27, 'C2 G2', 0.032, 330)
    p.drum('taiko', 0, 27, 'X.....-.' + '........', note='A2', db=-29)
    p.pad('choir', 1, a, low='G3', db=-26, shape=CALM)
    p.pad('celli', 1, a, low='C3', db=-28, shape=CALM)
    p.mel('horns', 3, '-:2 Bb3:1 Eb4:1 | D4:3 Bb3:1 | C4:4 | -:2 C4:1 F4:1 | D4:2 B3:2 | G3:4', db=-22, vel=74, shape=CALM)
    p.pad('violas', 10, b, low='G3', db=-26, shape=CALM)
    p.bass('basses', 10, b, db=-26, shape=CALM)
    p.mel('violin', 10, 'C5:3 Bb4:1 | G4:4 | Ab4:2 C5:1 F5:1 | Eb5:4 | C5:2 Eb5:1 Ab5:1 | G5:2 F5:2 | D5:3 F5:1 | Eb5:4', db=-22, vel=70, shape=CALM)
    p.arp('harp', 10, b, '0.1.2.3.', low='C3', db=-30)
    p.mel('horns', 19, 'C4:3 G3:1 | Ab3:2 C4:2 | Bb3:3 G3:1 | D4:4 | C4:2 Eb4:2 | D4:4 | C4:4', db=-22, vel=78, shape=CALM)
    p.pad('choir', 19, 'Cm Ab Eb Bb Cm G Cm', low='G3', db=-25, shape=CALM)
    p.pad('celli', 19, 'Cm Ab Eb Bb Cm G Cm', low='C3', db=-27, shape=CALM)
    p.note(p.part('tubular', db=-31), 0, 2, 60, 8, 60)
    p.note(p.part('tubular'), 18, 2, 60, 8, 60)
    return p


@score
def quarry():
    """The White Pit: stone, dark and drip. A low piano, a dulcimer, and iron struck far down a drift."""
    p = Piece('quarry', 54, 4, loop=False, seed=13, hall=4.6, lufs=-23, wet=1.2)
    p.drone(0, 26, 'E1 B1 E2', 0.026, 300)
    p.wind(0, 26, 0.009, 260, 0.4, 0.05)
    for bar, beat, k, g in ((0, 2, 0, .07), (3, 3, 1, .05), (3, 3.75, 1, .035), (8, 1, 4, .06), (11, 2.5, 5, .05), (11, 3.25, 5, .035), (16, 3, 0, .06), (20, 1.5, 1, .05), (24, 2, 4, .05)):
        p.clip(bar, beat, 'steel', k, g, 0.6 if k % 2 else -0.6, 1.6, 0.7)
    p.mel('piano', 1, 'E2:3 B2:1 | G2:4 | C3:3 B2:1 | F#2:4 | E2:3 B2:1 | D3:2 C3:2 | A2:2 F#2:2 | B2:4', db=-23, vel=58)
    p.mel('dulcimer', 5, '-:1 E4:1 G4:1 F#4:1 | B4:4 | -:1 A4:1 C5:1 B4:1 | F#4:4', db=-26, vel=58)
    p.pad('celli', 9, 'Em C Am B Em C F# B', low='B2', db=-26, shape=CALM)
    p.mel('viola', 9, 'E4:3 F#4:1 | G4:2 E4:2 | C4:3 E4:1 | D#4:4 | G4:3 F#4:1 | E4:2 C4:2 | C#4:2 A#3:2 | B3:4', db=-22, vel=70, shape=CALM)
    p.mel('dulcimer', 9, 'E4:1 -:3 | -:2 G4:1 -:1 | C5:1 -:3 | -:4 | B4:1 -:3 | -:2 E4:1 -:1 | A#4:1 -:3 | -:4', db=-28, vel=50)
    p.pad('oohs', 13, 'Em C F# B', low='B3', db=-28, shape=CALM)
    p.mel('piano', 18, 'E2:3 B2:1 | G2:4 | A2:3 C3:1 | B2:4 | E2:2 G2:2 | F#2:2 F2:2 | E2:4', db=-23, vel=56)
    p.pad('oohs', 19, 'Em Am B Em F Em', low='B3', db=-28, shape=CALM)
    p.mel('dulcimer', 20, '-:1 C5:1 E5:1 D#5:1 | B4:4', db=-27, vel=50)
    return p


@score
def mire():
    """The Mire: a green noon that does not pass. A bassoon and a clarinet that never quite agree, drops on glass."""
    p = Piece('mire', 60, 3, loop=False, seed=14, hall=2.8, lufs=-22)
    a = 'Gm Gm Eb D Gm Cm Ab D'
    p.drone(0, 40, 'G1 D2', 0.034, 300, swell=0.7)
    p.arp('celesta', 0, rep('Gm Ab', 20), '..4...' + '.5....' + '....3.' + '......', low='G4', db=-31, ring=2)
    p.ost('basses_p', 2, a, '1 . . . 5 .', low='G1', db=-25, gate=1.5)
    p.mel('bassoon', 2, 'G2:1.5 Bb2:.5 D3:1 | C#3:2 D3:1 | Eb3:1.5 D3:.5 Bb2:1 | A2:3 | G2:1.5 Bb2:.5 D3:1 | F3:1 Eb3:2 | C3:1 Eb3:1 Ab3:1 | F#3:3', db=-22, vel=74, shape=CALM)
    p.mel('clarinet', 12, 'D4:2 C#4:1 | D4:1 G4:2 | F4:1 Eb4:1 D4:1 | F#4:3 | G4:2 Bb4:1 | Ab4:1 G4:2 | Eb4:1 C4:1 Ab4:1 | A4:3', db=-23, vel=70, shape=CALM)
    p.pad('violas_t', 12, a, low='D3', db=-31, shape=CALM)
    p.ost('basses_p', 12, a, '1 . . . 5 .', low='G1', db=-25, gate=1.5)
    b = 'Eb Bb Cm Gm Ab Eb D D'
    p.pad('violas', 21, b, low='D3', db=-27, shape=CALM)
    p.bass('basses', 21, b, db=-26, shape=CALM)
    p.mel('oohs', 21, 'Bb4:2 G4:1 | F4:3 | Eb4:1 G4:1 C5:1 | Bb4:3 | C5:2 Ab4:1 | G4:2 Bb4:1 | A4:2 C5:1 | A4:3', db=-24, vel=66, shape=CALM)
    p.mel('bassoon', 30, 'G2:1.5 Bb2:.5 D3:1 | C#3:2 D3:1 | Eb3:1.5 D3:.5 Bb2:1 | A2:3 | C3:1 Eb3:1 Ab3:1 | F#3:2 A2:1 | G2:3', db=-23, vel=70, shape=CALM)
    p.mel('clarinet', 30, '-:3 | G4:1 F#4:2 | G4:1 Bb4:2 | F#4:3 | Eb4:1 C4:2 | D4:3 | D4:3', db=-25, vel=60, shape=CALM)
    p.ost('basses_p', 30, 'Gm Gm Eb D Ab D Gm', '1 . . . 5 .', low='G1', db=-26, gate=1.5)
    return p


@score
def firwood():
    """The Black Firwood: before a dawn that does not come. A viola alone among the trees, and those who may not sleep, awake somewhere."""
    p = Piece('firwood', 52, 4, loop=False, seed=15, hall=3.0, lufs=-23)
    p.wind(0, 25, 0.013, 700, 0.7, 0.07)
    p.drone(0, 25, 'A1 E2', 0.028, 300)
    for bar in range(0, 25, 3):
        p.drum('woodblock', bar, 1, '..-...-.' if bar % 2 else '....-...', note='A4' if bar % 2 else 'E4', db=-33)
    p.mel('viola', 1, 'A3:3 B3:1 | C4:2 E4:2 | D4:1.5 C4:.5 B3:2 | A3:4 | E4:3 D4:1 | F4:2 E4:1 C4:1 | B3:2 D4:2 | B3:4', db=-21, vel=74, shape=CALM)
    p.pad('celli', 3, 'G Am Am F G E', low='A2', db=-28, shape=CALM)
    a = 'F C Dm Am F Dm E E'
    p.pad('choir', 10, a, low='E3', db=-26, shape=CALM)
    p.bass('basses', 10, a, db=-27, shape=CALM)
    p.mel('recorder', 10, 'C5:3 A4:1 | G4:4 | F4:2 A4:1 D5:1 | C5:4 | A4:2 C5:1 F5:1 | E5:1 D5:1 A4:2 | B4:3 G#4:1 | B4:4', db=-24, vel=66, shape=CALM)
    p.arp('harp', 14, 'F Dm E E', '0...2.3.', low='A2', db=-30)
    p.mel('viola', 19, 'A3:3 B3:1 | C4:2 E4:2 | D4:2 F4:2 | E4:4 | C4:2 B3:2 | A3:4', db=-22, vel=68, shape=CALM)
    p.pad('oohs', 19, 'Am Am Dm E F Am', low='E3', db=-27, shape=CALM)
    return p


@score
def wharf():
    """The Morning Wharf: the only sunrise there is, and it does not climb. The harp is the water; the flute and the strings nearly believe it."""
    p = Piece('wharf', 66, 3, loop=False, seed=16, hall=3.2, lufs=-22)
    a, b = 'Dm C Bb F Gm Dm C C', 'Bb F Gm Dm Bb C A A'
    p.arp('harp', 0, 'Dm Dm ' + a + ' ' + b + ' Dm C Bb F Gm C Dm Dm', '024542', low='D3', db=-26, ring=2.5)
    p.drone(0, 28, 'D2 A2', 0.024, 380)
    for bar in range(0, 28, 4):
        p.wind(bar, 4, 0.013, 900, 0.3, 0.02)
    p.mel('flute', 2, 'A4:2 D5:1 | E5:2 G4:1 | F4:1 Bb4:1 D5:1 | C5:3 | D5:2 Bb4:1 | A4:2 F4:1 | G4:1 E4:1 C5:1 | G4:3', db=-22, vel=72, shape=CALM)
    p.pad('violas', 6, 'Gm Dm C C', low='D3', db=-28, shape=CALM)
    p.pad('celli', 10, b, low='D3', db=-26, shape=CALM)
    p.pad('violas', 10, b, low='A3', db=-27, shape=CALM)
    p.bass('basses', 10, b, db=-27, shape=CALM)
    p.mel('violins', 10, 'D5:2 F5:1 | A5:3 | G5:1 F5:1 D5:1 | F5:3 | Bb4:1 D5:1 F5:1 | E5:2 G5:1 | E5:2 C#5:1 | A4:3', db=-22, vel=72, shape=CALM)
    # the dawn's first four bars, in three
    p.mel('horns', 18, 'D4:1 A4:2 | G4:1 F4:.5 E4:1.5 | F4:1 D5:2 | C5:1 Bb4:.5 A4:1.5 | Bb4:1 G4:2 | E4:1 G4:2 | A4:3 | A4:3', db=-23, vel=66, shape=CALM)
    p.pad('violas', 18, 'Dm C Bb F Gm C Dm Dm', low='D3', db=-27, shape=CALM)
    p.mel('flute', 24, 'F5:2 E5:1 | D5:3', db=-25, vel=58, shape=CALM)
    return p


@score
def stubble():
    """The Stubble: a harvest noon, white, without a cloud or a breath. Strings so high that they are only heat, and a pipe in the corn."""
    p = Piece('stubble', 58, 4, loop=False, seed=17, hall=2.0, lufs=-22)
    p.drone(0, 27, 'E2 B2', 0.036, 420, swell=0.8)
    p.pad('violins_t', 0, 'E E E F E E Am E E', low='E5', db=-32, voices=2, shape=(0.4, 0.8, 0.4))
    p.pad('violins_t', 18, 'E F E E Am F E E E', low='E5', db=-32, voices=2, shape=(0.4, 0.8, 0.4))
    p.drum('kit', 0, 27, '--------', note=70, step=0.25, db=-37)             # (dry seed heads)
    p.mel('ehorn', 1, 'E4:3 F4:1 | G#4:1 F4:1 E4:2 | -:1 E4:1 A4:1 G#4:1 | F4:3 E4:1 | -:1 B4:1 C5:1 B4:1 | A4:1 G#4:1 F4:1 E4:1 | A3:2 C4:1 E4:1 | E4:4', db=-21, vel=74, shape=CALM)
    b = 'Am F Dm E Am G F E'
    p.pad('violas', 10, b, low='E3', db=-26, shape=CALM)
    p.pad('celli', 10, b, low='A2', db=-27, shape=CALM)
    p.mel('fiddle', 10, 'A4:3 B4:1 | C5:2 A4:2 | F4:2 A4:1 D5:1 | B4:4 | C5:3 E5:1 | D5:2 B4:2 | C5:1 A4:1 F4:2 | G#4:4', db=-23, vel=68, shape=CALM)
    p.drum('taiko', 10, 8, 'X.......' + '..-.....', note='A2', db=-30)
    p.mel('ehorn', 19, 'E4:3 F4:1 | A4:1 G#4:1 F4:2 | E4:4 | -:1 B3:1 E4:1 G#4:1 | A4:2 E4:2 | F4:3 D4:1 | E4:4', db=-22, vel=68, shape=CALM)
    p.pad('oohs', 21, 'E E Am F E', low='E3', db=-29, shape=CALM)
    return p


@score
def under_sky():
    """The Sky Beneath: a dusk under the ground, with stars in the water. Glass, a celesta, and voices with no words and no breath."""
    p = Piece('under_sky', 50, 4, loop=False, seed=18, hall=5.2, lufs=-22, wet=1.25)
    a, b = 'C#m A F#m G# C#m E D G#', 'A E F#m C#m A D G# G#'
    p.drone(0, 27, 'C#2 G#2', 0.032, 360, swell=0.8)
    p.pad('glass', 0, 'C#m ' + a, low='G#3', db=-27, shape=CALM)
    p.arp('celesta', 1, a, '0.4.7.5.', low='C#4', db=-27, step=0.5, ring=3)
    p.pad('choir', 5, 'C#m E D G#', low='G#3', db=-28, shape=CALM)
    p.pad('oohs', 10, b, low='A3', db=-24, shape=CALM)
    p.pad('celli', 10, b, low='C#3', db=-27, shape=CALM)
    p.bass('basses', 10, b, db=-27, shape=CALM)
    p.mel('violin', 10, 'E5:3 C#5:1 | B4:4 | A4:2 C#5:1 F#5:1 | E5:4 | C#5:2 E5:1 A5:1 | F#5:2 D5:2 | D#5:3 B#4:1 | G#4:4'.replace('B#4', 'C5'), db=-23, vel=66, shape=CALM)
    p.arp('celesta', 14, 'A D G# G#', '0...4...', low='C#4', db=-28, step=0.5, ring=3)
    p.pad('glass', 18, 'C#m A F#m G# C#m D C#m C#m', low='G#3', db=-27, shape=CALM)
    p.arp('celesta', 18, 'C#m A F#m G# C#m D C#m', '0.4.7.5.', low='C#4', db=-28, step=0.5, ring=3)
    # the dawn, a step lower than anyone sings it, from very far down
    p.mel('horns', 18, 'C#4:2 G#4:2 | F#4:1.5 E4:.5 C#4:2 | C#4:2 F#4:2 | D#4:4 | E4:2 G#4:2 | F#4:2 D4:2 | E4:4', db=-26, vel=60, shape=CALM)
    return p


@score
def clock():
    """The clock runs: its hall, and the tower that has risen over the town. The same dusk with a mechanism in it."""
    p = Piece('clock', 60, 4, loop=True, seed=19, hall=4.4, lufs=-21)
    a = 'C#m A F#m G# C#m E D G#'
    p.drone(0, 24, 'C#2 G#2', 0.03, 340)
    for bar in range(24):
        for beat in range(4):
            p.clip(bar, beat, 'tick', beat % 2, 0.09 if beat % 2 else 0.12, 0.4 if beat % 2 else -0.4, 0.6)
    p.arp('celesta', 0, rep(a, 3), '0.2.4.2.', low='C#4', db=-27, step=0.5, ring=2)
    p.ost('celli_p', 0, rep(a, 3), '1 . 5 . 3 . 5 .', low='C#2', db=-25, gate=1.4)
    p.pad('violas', 8, rep(a, 2), low='G#3', db=-26, shape=CALM)
    p.mel('horns', 8, 'C#4:3 D#4:1 | E4:2 C#4:2 | A3:2 C#4:1 F#4:1 | D#4:4 | E4:3 G#4:1 | B4:2 G#4:2 | A4:2 F#4:2 | G#4:4', db=-23, vel=74, shape=CALM)
    p.pad('choir', 16, a, low='G#3', db=-24, shape=CALM)
    p.mel('violins', 16, 'G#5:2 E5:2 | C#5:4 | A4:2 C#5:1 F#5:1 | D#5:4 | G#5:2 C#5:2 | E5:1 F#5:1 G#5:2 | A5:2 F#5:2 | D#5:4', db=-22, vel=74, shape=CALM)
    p.bass('basses', 8, rep(a, 2), db=-26, shape=CALM)
    for bar in range(0, 24, 8):
        p.note(p.part('bell', db=-29), bar, 0, 49, 8, 74)
    return p


# ================================================================ what happens to a player

@score
def title():
    """The whole of the DAWN, twice: a voice and a harp, then everyone; and it stops where the dawn does."""
    p = Piece('title', 63, 4, loop=False, seed=21, hall=3.6, lufs=-19)
    p.drone(0, 29, 'D2 A2', 0.028, 380)
    p.arp('harp', 0, 'Dm Dm ' + DAWN_CHORDS, '02434342', low='D3', db=-26)
    p.mel('oohs', 2, DAWN, db=-20, vel=72, shape=CALM)
    p.pad('celli', 6, 'Gm A Bb A', low='D3', db=-26, shape=CALM)
    p.arp('harp', 10, DAWN_CHORDS, '02434342', low='D3', db=-27)
    p.pad('violas', 10, DAWN_CHORDS, low='D3', db=-24, shape=PRESS)
    p.pad('choir', 10, DAWN_CHORDS, low='A3', db=-24, shape=PRESS)
    p.bass('basses', 10, DAWN_CHORDS, db=-23)
    p.mel('violins', 10, DAWN, db=-18, vel=88, octave=1)
    p.mel('horns', 10, DAWN, db=-22, vel=84)
    p.drum('timpani', 10, 8, 'X.....x.', note='D2', db=-25)
    p.boom(10, 0, 0.22)
    p.roll('timpani', 17, 0, 4, note='A2')
    p.mel('cello', 19, 'F3:2 E3:2 | D3:2 A3:2 | G3:1.5 F3:.5 E3:2 | F3:2 E3:2 | E3:4', db=-22, vel=70, shape=CALM)
    p.arp('harp', 19, 'Bb Dm C Dm A', '0.2.4.3.', low='D3', db=-28)
    p.pad('oohs', 21, 'C Dm A A', low='D4', db=-28, shape=CALM)
    for bar in (0, 10, 25):
        p.note(p.part('bell', db=-29), bar, 0, 50, 8, 70)
    return p


@score
def hearth():
    """By the fire: nothing hunts here. The DAWN on a harp and a recorder, no louder than the coals."""
    p = Piece('hearth', 60, 4, loop=True, seed=22, hall=2.2, lufs=-24)
    b = 'Bb F Gm Dm Bb C A A'
    p.arp('harp', 0, DAWN_CHORDS + ' ' + b + ' ' + DAWN_CHORDS, '0.2.4.2.', low='D3', db=-24, ring=3)
    p.mel('recorder', 0, DAWN, db=-25, vel=60, shape=CALM)
    p.pad('violas', 8, b, low='D3', db=-27, shape=CALM)
    p.mel('cello', 8, 'F3:3 D3:1 | C3:2 A3:2 | Bb3:3 G3:1 | A3:4 | D3:2 F3:2 | G3:2 E3:2 | E3:3 G3:1 | E3:4', db=-23, vel=66, shape=CALM)
    p.pad('oohs', 16, DAWN_CHORDS, low='A3', db=-28, shape=CALM)
    p.mel('viola', 16, DAWN, db=-25, vel=62, shape=CALM)
    p.drone(0, 24, 'D2 A2', 0.012, 300)
    return p


@score
def danger():
    """Several of the dead at once: no melody, only drums, low strings and the wish to be elsewhere."""
    p = Piece('danger', 112, 4, loop=True, seed=23, hall=2.2, lufs=-20)
    a = 'Dm Dm Eb Dm Dm Bb Eb A'
    p.ost('celli_f', 0, rep(a, 2), '1! 1 . 1 +1 1 . 1', db=-22, gate=0.55)
    p.ost('basses_f', 0, rep(a, 2), '1! . . 1 . . 1 .', low='D1', db=-23)
    p.drum('taiko', 0, 16, 'X..x..x.' + 'X..x.xx.', note='A2', db=-21)
    p.drum('taiko2', 8, 8, '..x...xx', inst='taiko', note='E3', db=-25)
    p.pad('violas_t', 0, rep(a, 2), low='D3', db=-28)
    p.mel('horns', 8, 'D4:4 | D4:3 E4:1 | Eb4:4 | D4:4 | F4:4 | F4:2 D4:2 | G4:4 | C#4:4', db=-25, vel=70, shape=(0.5, 1.0, 0.4))
    p.drum('stick', 0, 16, '..x...x.', inst='woodblock', note='D4', db=-31)
    p.roll('timpani', 15, 0, 4, note='A2', db=-26)
    return p


@score
def fallen():
    """Struck down, waiting for a hand: a heart, and a high note that does not leave."""
    p = Piece('fallen', 54, 4, loop=True, seed=24, hall=3.6, lufs=-23)
    for bar in range(8):
        for beat in (0, 2):
            p.boom(bar, beat, 0.22, 42, 0.7)
            p.boom(bar, beat + 0.42, 0.13, 40, 0.6)
    p.pad('violins_t', 0, 'D5 D5 D5 D5 D5 D5 D5 D5', low='A5', voices=1, db=-31, shape=CALM)
    p.pad('oohs', 0, 'Dm Bb Gm A Dm Bb Eb A', low='D4', db=-25, shape=CALM)
    p.pad('celli', 0, 'Dm Bb Gm A Dm Bb Eb A', low='D3', db=-27, shape=CALM)
    p.drone(0, 8, 'D2', 0.03, 260)
    return p


@score
def victory():
    """A lord has fallen: the DAWN's climb in brass, once, and the quiet after it."""
    p = Piece('victory', 76, 4, loop=False, seed=25, hall=3.8, lufs=-18, tail=5)
    p.boom(0, 0, 0.3)
    p.mel('horns', 0, 'D4:2 A4:2 | G4:1.5 F4:.5 E4:2 | F4:2 D5:2 | A4:4', db=-19, vel=92)
    p.mel('violins', 0, 'D5:2 A5:2 | G5:1.5 F5:.5 E5:2 | F5:2 D6:2 | A5:4', db=-21, vel=86)
    p.pad('choir', 0, 'Dm C Bb D', low='A3', db=-22, shape=PRESS)
    p.pad('trombone', 0, 'Dm C Bb D', low='D3', db=-25, shape=PRESS)
    p.bass('basses', 0, 'Dm C Bb D', db=-23)
    p.roll('timpani', 0, 0, 1, note='D2', db=-24, a=100, b=50)
    p.roll('timpani', 2, 2, 2, note='A2', db=-24)
    p.mel('oohs', 4, 'F#4:2 E4:2 | D4:4', db=-25, vel=60, shape=CALM)
    p.arp('harp', 3, 'D D D', '02457542', low='D3', db=-26)
    p.pad('celli', 4, 'D D', low='D3', db=-27, shape=CALM)
    for bar in (0, 3):
        p.note(p.part('bell', db=-26), bar, 0, 50, 8, 84)
    return p


@score
def end_bell():
    """The bell is struck and the day may end: the DAWN comes home at last, and the night with it."""
    p = Piece('end_bell', 60, 4, loop=False, seed=26, hall=4.6, lufs=-18, tail=8)
    chords = 'Dm C Bb F Gm A A Dm'
    whole = DAWN.rsplit('|', 2)[0] + '| ' + HOME
    p.drone(0, 28, 'D2 A2', 0.036, 420)
    for bar in range(0, 28, 4):
        p.note(p.part('bell', db=-23), bar, 0, 38, 10, 96)
        p.note(p.part('bell'), bar, 0, 50, 10, 70)
    p.pad('choir', 2, 'Dm Bb', low='A3', db=-24, shape=(0.3, 0.8, 0.8))
    p.mel('horns', 4, whole, db=-20, vel=84)
    p.pad('celli', 4, chords, low='D3', db=-24, shape=PRESS)
    p.pad('choir', 4, chords, low='A3', db=-25, shape=PRESS)
    p.bass('basses', 4, chords, db=-23)
    p.roll('timpani', 11, 0, 4, note='D2', db=-23)
    p.boom(12, 0, 0.34)
    p.mel('violins', 12, whole, db=-17, vel=100, octave=1)
    p.mel('trumpet', 12, whole, db=-22, vel=88)
    p.mel('horns', 12, whole, db=-20, vel=96)
    p.pad('choir', 12, chords, low='D4', db=-19, vel=100, voices=4, shape=PRESS)
    p.pad('trombone', 12, chords, low='D3', db=-22, shape=PRESS)
    p.pad('violas', 12, chords, low='D3', db=-22, shape=PRESS)
    p.bass('basses', 12, chords, db=-20, pattern='X...x.x.', low='D1')
    p.drum('timpani', 12, 8, 'X...x.x.', note='D2', db=-22)
    p.boom(16, 0, 0.3)
    p.mel('oohs', 21, 'F4:2 E4:2 | D4:4 | -:4 | D4:4', db=-23, vel=62, shape=CALM)
    p.arp('harp', 20, 'Dm Gm Dm Dm Bb Dm', '0.2.4.5.', low='D3', db=-26)
    p.pad('celli', 20, 'Dm Gm Dm Dm Bb Dm Dm Dm', low='D3', db=-25, shape=CALM)
    return p


@score
def end_seat():
    """The seat is taken and nothing ends: the DAWN goes round, stops before home, and goes round again, a little further away."""
    p = Piece('end_seat', 58, 4, loop=False, seed=27, hall=5.0, lufs=-20, tail=8)
    for bar in range(25):
        for beat in range(4):
            p.clip(bar, beat, 'tick', beat % 2, 0.10 * (1 - bar / 30), 0.4 if beat % 2 else -0.4, 0.6)
    p.drone(0, 26, 'D2 A2', 0.03, 340)
    p.arp('musicbox', 1, DAWN_CHORDS, '0.2.4.2.', low='D4', db=-27)
    p.mel('violin', 1, DAWN, db=-21, vel=76, octave=1, shape=CALM)
    p.pad('oohs', 1, DAWN_CHORDS, low='A3', db=-26, shape=CALM)
    p.mel('horns', 9, DAWN, db=-21, vel=80, shape=CALM)
    p.pad('choir', 9, DAWN_CHORDS, low='A3', db=-22, shape=CALM)
    p.pad('celli', 9, DAWN_CHORDS, low='D3', db=-23, shape=CALM)
    p.bass('basses', 9, DAWN_CHORDS, db=-23, shape=CALM)
    p.arp('musicbox', 9, DAWN_CHORDS, '0.2.4.2.', low='D4', db=-28)
    p.mel('musicbox', 17, DAWN, db=-24, vel=64, octave=1)
    p.pad('glass', 17, DAWN_CHORDS, low='A3', db=-28, shape=CALM)
    return p


@score
def after():
    """The night after the end: a piano that knows the DAWN and where it goes."""
    p = Piece('after', 54, 4, loop=False, seed=28, hall=4.0, lufs=-24)
    whole = DAWN.rsplit('|', 2)[0] + '| ' + HOME
    p.drone(0, 21, 'D2 A2', 0.022, 280)
    p.wind(0, 21, 0.008, 400)
    p.mel('piano', 1, whole, db=-22, vel=52)
    p.arp('piano2', 1, 'Dm C Bb F Gm A A Dm', '0...2...', inst='piano', low='D2', db=-26, vel=44)
    p.pad('oohs', 9, 'Dm C Bb F Gm A A Dm', low='A3', db=-26, shape=CALM)
    p.pad('celli', 9, 'Dm C Bb F Gm A A Dm', low='D3', db=-26, shape=CALM)
    p.mel('cello', 9, whole, db=-22, vel=66, octave=-1, shape=CALM)
    p.mel('piano', 17, HOME, db=-22, vel=48)
    return p


# ================================================================ the lords

def march(p, bar, chords, low='D2', drums='X..x..x.', ostinato='1! 1 5 1 3 1 5 1', db=0, taiko='A2', step=0.5, bassline='X..x..x.', ost='celli_f'):
    """The engine of a fight: low strings with a figure, basses under them, a big drum."""
    n = len(chords.split())
    p.ost('engine', bar, chords, ostinato, inst=ost, low=low, db=-23 + db, step=step)
    p.bass('ground', bar, chords, inst='basses_f', pattern=bassline, db=-23 + db, step=step)
    p.drum('taiko', bar, n, drums, note=taiko, db=-21 + db, step=step)


@score
def hideout():
    """What the hideouts keep, the lesser lords: short, square and in a hurry."""
    p = Piece('hideout', 116, 4, seed=30, hall=2.2, lufs=-17)
    a, b = 'Am Am F E Am Dm F E', 'Dm Am E Am Dm F E E'
    march(p, 0, a + ' ' + b + ' ' + a, low='A1', ostinato='1! 1 5 1 +8 1 5 1')
    p.mel('trombone', 0, 'A3:1.5 C4:.5 B3:1 A3:1 | E4:3 C4:1 | A3:1.5 C4:.5 F4:1 C4:1 | B3:4 | A3:1.5 C4:.5 E4:1 A4:1 | F4:3 D4:1 | C4:1 A3:1 F4:1 C4:1 | E4:4', db=-20, vel=92)
    p.mel('violins', 8, 'F5:2 D5:2 | E5:3 C5:1 | B4:1.5 D5:.5 G#5:1 B4:1 | A4:4 | F5:2 A5:2 | C5:1 F5:1 A5:2 | G#5:2 E5:2 | B4:4', db=-19, vel=92)
    p.pad('choir', 8, b, low='A3', db=-25, shape=PRESS)
    p.mel('trombone', 16, 'A3:1.5 C4:.5 B3:1 A3:1 | E4:3 C4:1 | A3:1.5 C4:.5 F4:1 C4:1 | B3:4 | A3:1.5 C4:.5 E4:1 A4:1 | F4:3 D4:1 | C4:1 A3:1 F4:1 C4:1 | E4:4', db=-20, vel=92)
    p.pad('violas_t', 16, a, low='E4', db=-25, shape=PRESS)
    p.drum('snare', 8, 16, '..x...xx', note=38, db=-28)
    p.hits(0, 24, 'x...x...', 'steel', (2, 3), 0.09, pan=0.4)
    return p





@lord
def gravedigger(half):
    """The Gravedigger: a spade, a bell, and somebody large and patient."""
    p = Piece('gravedigger', 80 if half == 1 else 104, 4, seed=31, hall=3.0, lufs=-17.5 if half == 1 else -16)
    a, b = 'Dm Dm Bb A Dm Gm A Dm', 'Gm Dm Eb A Gm Dm A Dm'
    ma = 'D3:3 E3:1 | F3:2 E3:1 D3:1 | Bb2:3 D3:1 | C#3:2 A2:2 | D3:3 F3:1 | G3:2 A3:1 Bb3:1 | A3:2 G3:1 E3:1 | D3:4'
    mb = 'Bb3:3 A3:1 | A3:2 F3:2 | G3:3 Bb3:1 | A3:4 | D4:3 C4:1 | A3:2 F3:1 D3:1 | E3:2 C#3:2 | D3:4'
    if half == 1:
        march(p, 0, a + ' ' + b, drums='X.....x.', bassline='X.....x.', ostinato='1! . 1 . 5 . 1 +1')
        p.mel('bassoon', 0, ma, db=-20, vel=92)
        p.mel('cello', 0, ma, db=-20, vel=92)
        p.mel('horns', 8, mb, db=-19, vel=88)
        p.pad('violas', 8, b, low='D3', db=-24, shape=PRESS)
        p.pad('choir', 12, 'Gm Dm A Dm', low='A3', db=-25)
        p.hits(0, 16, '....x...', 'dull', (0, 2), 0.13, pan=-0.3, rate=0.7)
    else:
        march(p, 0, a + ' ' + b + ' ' + a, drums='X..x.xx.', bassline='X..x.xx.', ostinato='1! 1 1 +1 1 1 5 +8')
        p.mel('trombone', 0, ma, db=-19, vel=100)
        p.mel('violins', 0, ma, db=-20, vel=92, octave=2)
        p.mel('horns', 8, mb, db=-18, vel=100, octave=0)
        p.mel('violins', 8, mb, db=-19, vel=98, octave=1)
        p.pad('choir', 0, a + ' ' + b + ' ' + a, low='A3', db=-22, shape=PRESS)
        p.mel('trombone', 16, ma, db=-18, vel=104)
        p.ost('violas_f', 16, a, '8 10 12 10', low='D3', step=0.25, db=-25)
        p.hits(0, 24, 'x...x...', 'dull', (0, 2, 1), 0.13, pan=-0.3, rate=0.75)
        p.drum('snare', 8, 16, '....x..x', note=38, db=-28)
        p.roll('timpani', 23, 0, 4, note='A2')
    for bar in range(0, 24 if half == 2 else 16, 4):
        p.note(p.part('bell', db=-25), bar, 0, 50, 6, 90)
        p.boom(bar, 0, 0.25)
    return p


@lord
def overseer(half):
    """The Overseer: a parade for one. Horns, a snare, boots."""
    p = Piece('overseer', 100 if half == 1 else 118, 4, seed=32, hall=2.6, lufs=-17 if half == 1 else -16)
    a, b = 'Cm Cm Ab G Cm Fm G Cm', 'Ab Eb Bb Cm Ab Fm G G'
    ma = 'C4:1.5 G3:.5 C4:1 D4:1 | Eb4:3 D4:1 | C4:1.5 Ab3:.5 C4:1 Eb4:1 | D4:4 | G4:2 F4:1 Eb4:1 | F4:1.5 Eb4:.5 D4:1 C4:1 | B3:2 D4:2 | C4:4'
    mb = 'Eb4:2 C5:2 | Bb4:3 G4:1 | F4:1.5 G4:.5 F4:1 D4:1 | Eb4:4 | C5:2 Bb4:1 Ab4:1 | Ab4:1.5 G4:.5 F4:2 | G4:2 F4:1 D4:1 | B3:4'
    form = a + ' ' + b + ' ' + a
    march(p, 0, form, low='C2', drums='X...x...' if half == 1 else 'X..xX.x.', bassline='X...x...' if half == 1 else 'X.xxX.xx', ostinato='1! . 5 1 8! . 5 1' if half == 1 else '1! 1 5 1 8! 1 5 3')
    p.drum('snare', 0, 24, 'x.--x.--x.--x---' if half == 1 else 'x.xxx.xxx.xxxxxx', note=38, step=0.25, db=-25)
    p.mel('horns', 0, ma, db=-19, vel=94)
    p.mel('violins', 8, mb, db=-19, vel=90, octave=0 if half == 1 else 1)
    p.pad('violas', 8, b, low='G3', db=-24, shape=PRESS)
    p.mel('trumpet', 16, ma, db=-20, vel=94)
    p.mel('horns', 16, ma, db=-20, vel=94)
    p.pad('trombone', 16, a, low='C3', db=-24, shape=PRESS)
    if half == 2:
        p.mel('trombone', 8, mb, db=-20, vel=98, octave=-1)
        p.pad('choir', 0, form, low='G3', db=-22, shape=PRESS)
        p.ost('violins_f', 0, a, '8 5 3 5', low='C4', step=0.25, db=-26)
        p.ost('violins_f', 16, a, '8 5 3 5', low='C4', step=0.25, db=-25)
    p.hits(0, 24, 'x.......', 'plate', (0, 1, 2), 0.11, pan=0.35)
    p.roll('timpani', 23, 0, 4, note='G2')
    for bar in range(0, 24, 8):
        p.drum('crash', bar, 1, 'X.......', inst='kit', note=49, db=-28, ring=4)
    return p


@lord
def chaplain(half):
    """The Chaplain: an organ and a choir, and a service that has gone on too long."""
    p = Piece('chaplain', 84 if half == 1 else 108, 4, seed=33, hall=5.0, lufs=-17.5 if half == 1 else -16)
    a, b = 'F#m G F#m Bm F#m D G C#', 'Bm F#m G D Bm G C# C#'
    ma = 'C#5:2 F#4:2 | G4:3 A4:1 | F#4:2 A4:1 C#5:1 | D5:2 B4:2 | C#5:2 A4:2 | F#4:2 A4:2 | B4:2 A4:1 G4:1 | G#4:4'
    mb = 'D5:3 C#5:1 | C#5:2 A4:2 | B4:2 G4:2 | A4:4 | F#5:3 E5:1 | D5:2 B4:2 | C#5:2 G#4:1 B4:1 | C#5:4'
    p.pad('organ', 0, a + ' ' + b, low='F#3', db=-23, voices=3, shape=(0.9, 0.95, 0.9))
    p.bass('organ2', 0, a + ' ' + b, inst='organ2', low='F#1', db=-22, shape=(0.9, 0.95, 0.9))
    if half == 1:
        p.mel('choir', 0, ma, db=-20, vel=92)
        p.mel('choir', 8, mb, db=-19, vel=94)
        p.pad('violas', 8, b, low='F#3', db=-25)
        p.ost('celli_p', 0, a + ' ' + b, '1 . 5 . 8 . 5 .', low='F#2', db=-25, gate=1.2)
        p.drum('timpani', 0, 16, 'X.....x.' + 'x.......', note='F#2', db=-23)
        p.note(p.part('handbell', 'tubular', -27), 0, 0, 78, 5, 80)
    else:
        march(p, 0, a + ' ' + b + ' ' + a, low='F#2', drums='X..x..xx', ostinato='1! 5 8 5 10 8 5 +1')
        p.pad('organ', 16, a, low='F#3', db=-23, shape=(0.9, 0.95, 0.9))
        p.mel('choir', 0, ma, db=-18, vel=104)
        p.mel('choir', 8, mb, db=-18, vel=104)
        p.mel('trumpet', 8, mb, db=-22, vel=90)
        p.pad('choir2', 16, a, inst='choir', low='F#4', db=-20, vel=100, shape=PRESS)
        p.ost('violins_f', 0, a, '1 3 5 8 5 3 1 +1', low='F#4', step=0.25, db=-24)       # (a toccata's hand)
        p.ost('violins_f', 16, a, '8 5 3 5', low='F#4', step=0.25, db=-23)
        p.mel('trombone', 16, ma, db=-20, vel=98, octave=-1)
    for bar in range(0, 24 if half == 2 else 16, 8):
        p.note(p.part('bell', db=-26), bar, 0, 54, 8, 90)
        p.boom(bar, 0, 0.24)
    return p


@lord
def taskmaster(half):
    """The Taskmaster: five to the bar, and an anvil on two of them."""
    p = Piece('taskmaster', 122 if half == 1 else 142, 5, seed=34, hall=2.8, lufs=-17 if half == 1 else -16)
    a, b = 'Em Em C B Em Am C B', 'Am Em F# B Am Em C B'
    ma = 'E3:1.5 E3:.5 G3:1 F#3:1 E3:1 | B3:3 A3:1 G3:1 | C4:1.5 B3:.5 G3:1 E3:2 | D#3:3 F#3:2 | E3:1.5 E3:.5 G3:1 B3:1 D4:1 | C4:3 B3:1 A3:1 | G3:2 E3:1 C4:2 | B3:5'
    mb = 'E4:3 D4:1 C4:1 | B3:3 G3:2 | A#3:3 C#4:2 | B3:5 | E4:2 C4:1 A3:2 | G3:3 B3:2 | C4:2 B3:1 G3:2 | F#3:5'
    form = a + ' ' + b + ' ' + a
    march(p, 0, form, low='E2', drums='X.....x.x.' if half == 1 else 'X..x..X.xx', bassline='X.....x.x.' if half == 1 else 'X.xx..X.xx',
          ostinato='1! . 1 1 . 1 5! . +6 .' if half == 1 else '1! 1 1 1 5 1 8! 1 +6 1')
    p.hits(0, 24, '......X.x.' if half == 1 else 'x.....X.xx', 'steel', (0, 1, 7, 8), 0.2, pan=0.3)
    p.hits(0, 24, 'x.........', 'iron', (0, 1, 8), 0.12, pan=-0.45, rate=0.8)
    p.mel('trombone', 0, ma, db=-19, vel=98)
    p.mel('horns', 8, mb, db=-18, vel=96)
    p.pad('violas_t', 8, b, low='E3', db=-25, shape=PRESS)
    p.mel('trombone', 16, ma, db=-19, vel=100)
    p.mel('violins', 16, ma, db=-20, vel=94, octave=1)
    p.pad('choir', 16, a, low='G3', db=-24, shape=PRESS)
    if half == 2:
        p.mel('tuba', 0, ma, db=-22, vel=100, octave=-1)
        p.mel('violins', 8, mb, db=-19, vel=98, octave=1)
        p.pad('choir', 0, a + ' ' + b, low='G3', db=-23, shape=PRESS)
        p.ost('violas_f', 0, a, '8 7 5 7', low='E3', step=0.25, db=-26)
    return p


@lord
def stone_eater(half):
    """The Stone-Eater: too big to hurry. Then it hurries."""
    p = Piece('stone_eater', 66 if half == 1 else 132, 4, seed=35, hall=4.2, lufs=-17.5 if half == 1 else -16)
    a, b = 'Bbm Bbm Gb B Bbm Ebm B F', 'Ebm Bbm B F Ebm Gb F7 F'
    ma = 'Bb2:4 | Db3:2 C3:2 | Bb2:3 Gb2:1 | B2:4 | Db3:3 Bb2:1 | Eb3:2 Gb3:2 | F#3:2 D#3:2 | F3:4'
    mb = 'Gb3:3 F3:1 | Db3:4 | D#3:2 F#3:2 | F3:4 | Bb3:3 Ab3:1 | Gb3:2 Db3:2 | C3:2 Eb3:2 | A2:4'
    p.drone(0, 16 if half == 1 else 32, 'Bb1 F2', 0.05, 240)
    if half == 1:
        p.bass('basses', 0, a + ' ' + b, low='F1', db=-21)
        p.mel('trombone', 0, ma, db=-19, vel=98)
        p.mel('tuba', 0, ma, db=-20, vel=98, octave=-1)
        p.mel('horns', 8, mb, db=-19, vel=94)
        p.mel('tuba', 8, mb, db=-21, vel=94, octave=-1)
        p.pad('violas_t', 0, a + ' ' + b, low='F3', db=-25, shape=(0.4, 0.95, 0.4))
        p.drum('taiko', 0, 16, 'X.......x...X...' + 'X.....x.x.x.X...', step=0.25, note='F2', db=-20)
        p.pad('choir', 8, b, low='F3', db=-24)
        for bar in range(0, 16, 2):
            p.boom(bar, 0, 0.34, 40, 3)
        p.hits(0, 16, '......x.', 'wood', (0, 2), 0.12, rate=0.5, pan=0.3)
    else:
        slow = lambda s: ' '.join(c + ' ' + c for c in s.split())
        long = lambda m: ' | '.join(x for bar in m.split('|') for x in halves(bar))
        march(p, 0, slow(a) + ' ' + slow(b), low='Bb1', taiko='F2', drums='X..x..x.' + 'X.xx..xx', ostinato='1! 1 +1 1 5! 1 +1 1')
        p.mel('trombone', 0, long(ma), db=-18, vel=104)
        p.mel('tuba', 0, long(ma), db=-20, vel=104, octave=-1)
        p.mel('horns', 16, long(mb), db=-18, vel=102)
        p.mel('violins', 16, long(mb), db=-20, vel=96, octave=2)
        p.pad('choir', 0, slow(a) + ' ' + slow(b), low='F3', db=-22, shape=PRESS)
        p.ost('violas_f', 16, slow(b), '8 5 3 5', low='Bb2', step=0.25, db=-26)
        for bar in range(0, 32, 4):
            p.boom(bar, 0, 0.3, 40, 2.5)
        p.hits(0, 32, '....x...', 'wood', (0, 2, 3), 0.13, rate=0.5, pan=0.3)
        p.roll('timpani', 31, 0, 4, note='F2')
    return p


def halves(bar):
    """A bar of long notes, played at half the speed: two bars."""
    out, room = [[]], 4.0
    for token in bar.split():
        name, length = token.split(':')
        length = float(length) * 2
        while length > 0:
            if room == 0:
                out.append([])
                room = 4.0
            take = min(length, room)
            out[-1].append(f'{name}:{take:g}')
            length -= take
            room -= take
    return [' '.join(x) for x in out]


@lord
def wallower(half):
    """The Wallower: a dance for something that has forgotten its legs."""
    p = Piece('wallower', 92 if half == 1 else 120, 3, seed=36, hall=2.4, lufs=-17.5 if half == 1 else -16)
    a, b = 'Gm Gm Eb D Gm Cm Ab D', 'Cm Gm Ab D Cm Eb D D'
    ma = 'G2:1 Bb2:.5 D3:1 C#3:.5 | D3:1.5 Bb2:1.5 | Eb3:1 D3:.5 C3:1 Bb2:.5 | A2:3 | G2:1 Bb2:.5 D3:1 F3:.5 | Eb3:1.5 C3:1.5 | C3:1 Eb3:.5 Ab3:1 G3:.5 | F#3:3'
    mb = 'Eb3:1 G3:.5 C4:1.5 | Bb3:1.5 D3:1.5 | C4:1 Bb3:.5 Ab3:1.5 | A3:3 | G3:1 Ab3:.5 G3:1 Eb3:.5 | Bb3:1.5 G3:1.5 | F#3:1 A3:.5 C4:1.5 | D4:3'
    form = a + ' ' + b + ' ' + a + ' ' + b
    march(p, 0, form, low='G1', drums='X..x..' if half == 1 else 'X..xx.', bassline='X..x..' if half == 1 else 'X.xX.x', ostinato='1! . 5 1 . 3' if half == 1 else '1! 1 5 1 +1 5',
          ost='celli_p' if half == 1 else 'celli_f')
    p.mel('bassoon', 0, ma, db=-19, vel=96)
    p.mel('tuba', 0, ma, db=-22, vel=90)
    p.mel('clarinet', 8, mb, db=-19, vel=92, octave=1)
    p.mel('trombone', 16, ma, db=-19, vel=98)
    p.mel('clarinet', 16, ma, db=-22, vel=88, octave=2)
    p.mel('horns', 24, mb, db=-18, vel=96)
    p.pad('violas_t', 8, b, low='D3', db=-27)
    p.pad('violas_t', 24, b, low='D3', db=-25, shape=PRESS)
    p.hits(0, 32, 'x.....' + '...x..', 'splash', (0, 1, 2, 3), 0.1, pan=-0.3, rate=0.7)
    p.drum('temple', 0, 32, '.x..x.', note='G4', db=-29)
    if half == 2:
        p.pad('choir', 0, form, low='G3', db=-23, shape=PRESS)
        p.mel('violins', 24, mb, db=-19, vel=96, octave=1)
        p.ost('violins_f', 0, a + ' ' + b + ' ' + a, '8 5 3 5 8 10', low='G3', step=0.5, db=-26)
    return p


@lord
def weeping_mother(half):
    """The Weeping Mother: a lullaby. When she gets up, the same lullaby, much too fast."""
    p = Piece('weeping_mother', 80 if half == 1 else 144, 3, seed=37, hall=4.0, lufs=-18 if half == 1 else -16)
    a, b = 'Bm G Em F# Bm A G F#', 'G D Em Bm G Em F# F#'
    ma = 'F#5:2 E5:1 | D5:2 B4:1 | G4:2 B4:1 | A#4:3 | D5:2 F#5:1 | E5:2 C#5:1 | D5:1 B4:2 | C#5:3'
    mb = 'B5:2 A5:1 | F#5:3 | G5:2 E5:1 | F#5:2 D5:1 | B4:1 D5:1 G5:1 | E5:2 G5:1 | F#5:2 E5:1 | C#5:3'
    if half == 1:
        form = a + ' ' + b + ' ' + a
        p.arp('harp', 0, form, '0.2.4.', low='B2', db=-24)
        p.mel('oohs', 0, ma, db=-18, vel=88)
        p.mel('violin', 8, mb, db=-18, vel=88)
        p.pad('violas', 0, form, low='D3', db=-24)
        p.bass('basses', 0, form, db=-23)
        p.mel('oohs', 16, ma, db=-19, vel=90)
        p.mel('cello', 16, ma, db=-20, vel=88, octave=-1)
        p.pad('choir', 16, a, low='F#3', db=-24)
        p.drum('taiko', 0, 24, 'X.....' + '....x.', note='B2', db=-24)
        p.arp('musicbox', 8, b, '4.2.5.', low='B3', db=-30)
    else:
        form = a + ' ' + b + ' ' + a + ' ' + b + ' ' + a
        march(p, 0, form, low='B1', drums='X..x.x', bassline='X..x.x', ostinato='1! 1 5 1 +1 1')
        p.mel('violins', 0, ma, db=-18, vel=100)
        p.mel('choir', 8, mb, db=-18, vel=104)
        p.mel('violins', 16, ma, db=-18, vel=102, octave=0)
        p.mel('horns', 16, ma, db=-20, vel=100, octave=-1)
        p.mel('choir', 24, mb, db=-18, vel=106)
        p.mel('violin', 24, mb, db=-21, vel=98)
        p.mel('horns', 32, ma, db=-19, vel=104, octave=-1)
        p.mel('choir', 32, ma, db=-18, vel=106)
        p.ost('violins_f', 0, form, '8 5 3 5 3 5', low='B3', step=0.25, db=-25)
        p.pad('violas_t', 0, form, low='D3', db=-26, shape=PRESS)
        p.arp('musicbox', 0, form, '4.2.5.', low='B3', db=-31)
    return p


@lord
def shatun(half):
    """The Shatun: a hunt in seven, and no telling who hunts."""
    p = Piece('shatun', 138 if half == 1 else 158, 3.5, seed=38, hall=2.4, lufs=-17 if half == 1 else -16)
    a, b = 'Am Am F E Am Dm F E', 'Dm Am G Am Dm F E E'
    ma = 'A3:1.5 C4:1 D4:1 | E4:2.5 D4:1 | C4:1.5 A3:1 F4:1 | E4:3.5 | A4:1.5 G4:1 E4:1 | F4:1.5 D4:2 | C4:1.5 D4:1 C4:1 | B3:3.5'
    mb = 'F4:1.5 E4:1 D4:1 | E4:3.5 | D4:1.5 B3:1 G4:1 | A4:3.5 | F4:1.5 A4:1 D5:1 | C5:1.5 A4:2 | B4:1.5 G#4:1 E4:1 | E4:3.5'
    form = ' '.join((a, a, b, a, b))
    march(p, 0, form, low='A1', drums='X..x.x.' if half == 1 else 'X.xX.xx', bassline='X..x.x.', ostinato='1! 1 1 5! 1 5! 1' if half == 1 else '1! 1 +1 5! 1 8! 5')
    p.drum('rim', 0, 40, '.xx.x.x', inst='taiko', note='E3', db=-25)
    p.hits(0, 40, '...x.x.', 'wood', (0, 1, 4), 0.10, pan=0.4)
    p.mel('horns', 8, ma, db=-18, vel=98)
    p.mel('fiddle', 16, mb, db=-19, vel=92)
    p.mel('horns', 24, ma, db=-18, vel=100)
    p.mel('violins', 24, ma, db=-20, vel=94, octave=1)
    p.mel('horns', 32, mb, db=-19, vel=98)
    p.mel('violins', 32, mb, db=-19, vel=98, octave=1)
    p.pad('violas_t', 16, ' '.join((b, a, b)), low='E3', db=-26, shape=PRESS)
    if half == 2:
        p.mel('trombone', 0, ma, db=-19, vel=102)
        p.pad('choir', 0, form, low='A3', db=-22, shape=PRESS)
        p.mel('trombone', 24, ma, db=-20, vel=102)
    else:
        p.mel('shakuhachi', 0, 'A4:3.5 | -:3.5 | C5:1.5 A4:2 | B4:3.5 | -:3.5 | D5:1.5 A4:2 | C5:1.5 A4:2 | E4:3.5', db=-22, vel=84)
    return p


@lord
def elder(half):
    """The Elder of the Unsleeping: a music box that counts the hours of those who may not lie down."""
    p = Piece('elder', 104 if half == 1 else 126, 4, seed=39, hall=3.6, lufs=-17.5 if half == 1 else -16)
    a, b = 'F#m F#m G F#m Bm F#m G C#', 'Bm F#m D C# Bm G C# C#'
    ma = 'F#5:.5 C#5:.5 A5:1 G#5:1 F#5:1 | C#5:4 | B4:.5 D5:.5 G5:1 F#5:1 D5:1 | C#5:4 | D5:.5 F#5:.5 B5:1 A5:1 F#5:1 | A5:2 F#5:2 | G5:1 F#5:1 D5:1 B4:1 | G#4:4'
    mb = 'D5:4 | C#5:4 | F#5:2 D5:2 | F5:4 | B4:2 D5:2 | G5:3 F#5:1 | F5:2 G#4:2 | C#5:4'
    form = a + ' ' + b + ' ' + a
    for bar in range(24):
        for k in range(8):
            p.clip(bar, k * 0.5, 'tick', k % 2, 0.07 if k % 2 else 0.11, 0.35 if k % 2 else -0.35, 0.5)
    p.mel('musicbox', 0, ma, db=-20, vel=88)
    p.mel('choir', 8, mb, db=-19, vel=94)
    p.pad('violas_t', 0, form, low='F#3', db=-25, shape=(0.5, 0.95, 0.5))
    if half == 1:
        p.ost('celli_p', 0, form, '1! . 5 1 . 1 5 .', low='F#2', db=-23, gate=1.0)
        p.bass('basses', 0, form, db=-23)
        p.drum('taiko', 0, 24, 'X.....x.', note='F#2', db=-23)
        p.mel('musicbox', 16, ma, db=-20, vel=90)
        p.mel('viola', 16, ma, db=-20, vel=88, octave=-1)
    else:
        march(p, 0, form, low='F#2', drums='X..x..xx', ostinato='1! 1 +1 1 5 1 +1 1')
        p.mel('violins', 0, ma, db=-20, vel=96)
        p.mel('horns', 8, mb, db=-19, vel=98, octave=-1)
        p.mel('violins', 16, ma, db=-19, vel=100)
        p.mel('trombone', 16, ma, db=-20, vel=96, octave=-2)
        p.pad('choir', 16, a, low='F#3', db=-21, shape=PRESS)
        p.ost('violins2', 8, b, '8 5 3 5', inst='violas_f', low='F#3', step=0.25, db=-25)
    for bar in range(0, 24, 8):
        p.note(p.part('tubular', db=-26), bar, 0, 66, 6, 86)
    return p


@lord
def helmsman(half):
    """The Helmsman: a shanty his crew still pulls to, in minor since the water closed over it."""
    p = Piece('helmsman', 126 if half == 1 else 150, 3, seed=40, hall=2.6, lufs=-17 if half == 1 else -16)
    a, b = 'Dm C Dm Am Dm G Am Dm', 'F C Gm Dm Bb F A Dm'
    ma = 'D4:1 E4:.5 F4:1 D4:.5 | G4:1 E4:.5 C4:1.5 | D4:1 E4:.5 F4:1 G4:.5 | A4:3 | D5:1 C5:.5 A4:1 F4:.5 | G4:1 A4:.5 B4:1 G4:.5 | A4:1 G4:.5 E4:1 C4:.5 | D4:3'
    mb = 'A4:1 C5:.5 F5:1.5 | E5:1 C5:.5 G4:1.5 | Bb4:1 D5:.5 G5:1 F5:.5 | D5:1 A4:.5 F4:1.5 | D5:1 F5:.5 D5:1 Bb4:.5 | C5:1 A4:.5 F4:1.5 | E4:1 A4:.5 C#5:1 E5:.5 | D5:3'
    form = ' '.join((a, b, a, b))
    march(p, 0, form, drums='X..x..' if half == 1 else 'X.xX.x', bassline='X..x..', ostinato='1! . 5 8 . 5' if half == 1 else '1! 5 8 10 8 5')
    p.mel('accordion', 0, ma, db=-20, vel=90)
    p.mel('fiddle', 8, mb, db=-19, vel=92)
    p.pad('accordion2', 8, b, inst='accordion', low='D3', db=-26)
    p.mel('horns', 16, ma, db=-18, vel=96)
    p.mel('fiddle', 16, ma, db=-21, vel=88, octave=1)
    p.mel('violins', 24, mb, db=-18, vel=96)
    p.mel('horns', 24, mb, db=-20, vel=94, octave=-1)
    p.pad('choir', 16, a + ' ' + b, low='A3', db=-24, shape=PRESS)
    p.hits(0, 32, '...x..' + 'x.....', 'chain', (0, 1, 2), 0.08, pan=0.4)
    p.hits(0, 32, 'x.....' + '......', 'wood', (2, 5), 0.12, pan=-0.3, rate=0.7)
    if half == 2:
        p.mel('trombone', 0, ma, db=-20, vel=100, octave=-1)
        p.pad('choir', 0, a + ' ' + b, low='A3', db=-23, shape=PRESS)
        p.drum('snare', 0, 32, 'x.xx.x', note=38, db=-27)
        p.roll('timpani', 31, 0, 3, note='A2')
    return p


@lord
def capsized(half):
    """The Capsized: a tide with something standing up in it."""
    p = Piece('capsized', 100 if half == 1 else 132, 6, seed=41, hall=4.4, lufs=-17.5 if half == 1 else -16)
    a, b = 'Em Em F Em C Am F# B', 'Am Em F C Am F# B B'
    ma = 'E3:3 G3:3 | B3:4.5 A3:1.5 | A3:3 F3:3 | E3:6 | G3:3 E3:3 | C4:4.5 B3:1.5 | A#3:3 C#4:3 | B3:6'
    mb = 'C4:3 E4:3 | B3:6 | A3:3 C4:3 | G3:6 | E4:3 C4:3 | C#4:3 A#3:3 | D#4:4.5 C#4:1.5 | B3:6'
    form = a + ' ' + b
    p.ost('engine', 0, form, '1! 5 8 5 8 5 1! 5 8 5 8 5' if half == 1 else '1! 5 8 10 8 5 1! 5 8 10 +13 8', inst='celli_f', low='E2', db=-23)
    p.bass('ground', 0, form, inst='basses', db=-21)
    p.drum('taiko', 0, 16, 'X.....x.....' if half == 1 else 'X..x..X..xx.', note='E2', db=-20)
    p.mel('trombone', 0, ma, db=-19, vel=98)
    p.mel('tuba', 0, ma, db=-22, vel=96, octave=-1)
    p.mel('horns', 8, mb, db=-18, vel=98)
    p.pad('choir', 0, form, low='E3', db=-22, shape=(0.4, 1.0, 0.4))
    for bar in range(0, 16, 2):
        p.roll('timpani', bar + 1, 2, 4, note='B1', db=-24, a=25, b=95)
        p.boom(bar, 0, 0.3, 38, 3)
    p.hits(0, 16, 'x...........', 'splash', (0, 1, 2, 3), 0.12, rate=0.45, pan=-0.2)
    if half == 2:
        p.mel('violins', 0, ma, db=-20, vel=98, octave=2)
        p.mel('violins', 8, mb, db=-19, vel=100, octave=1)
        p.ost('violas_f', 0, form, '8 5 3 5', low='E3', step=0.25, db=-26)
        p.mel('trombone', 8, mb, db=-20, vel=100, octave=-1)
        p.bass('ground2', 0, form, inst='basses_f', pattern='X..x..X..x..', db=-23)
    return p


@lord
def scorched_warden(half):
    """The Scorched Warden: noon standing on a pole. A reed pipe, dry skins, a scale that burns."""
    p = Piece('scorched_warden', 108 if half == 1 else 128, 4, seed=42, hall=1.8, lufs=-17 if half == 1 else -16)
    a, b = 'E E F E Am G F E', 'Am E F Dm Am Dm E E'
    ma = 'E4:1.5 F4:.5 G#4:1 F4:1 | E4:3 B3:1 | C4:1.5 A4:.5 G4:1 F4:1 | E4:4 | A4:1.5 B4:.5 C5:1 B4:1 | B4:2 G4:1 D4:1 | F4:1 A4:1 G4:1 F4:1 | E4:4'
    mb = 'C5:2 E5:2 | B4:3 G#4:1 | A4:2 F4:2 | D5:4 | E5:1.5 D5:.5 C5:1 A4:1 | F4:1.5 E4:.5 D4:2 | G#4:2 B4:1 D5:1 | E5:4'
    form = a + ' ' + b + ' ' + a
    p.drone(0, 24, 'E2 B2', 0.045, 420, swell=0.7)
    march(p, 0, form, low='E2', drums='X..x..x.' if half == 1 else 'X.xX..xx', bassline='X..x..x.', ostinato='1! . 1 +1 1 . 5 .' if half == 1 else '1! 1 +1 1 +4 1 +1 1')
    p.drum('skin', 0, 24, 'x.x-x-x-', inst='taiko', note='B3', step=0.25, db=-26)
    p.drum('shaker', 0, 24, '-x-x', inst='kit', note=70, step=0.25, db=-31)
    p.mel('shenai', 0, ma, db=-20, vel=90)
    p.mel('violins', 8, mb, db=-19, vel=94)
    p.pad('violas_t', 8, b, low='E3', db=-25, shape=PRESS)
    p.mel('shenai', 16, ma, db=-20, vel=94)
    p.mel('horns', 16, ma, db=-19, vel=96)
    if half == 2:
        p.mel('trombone', 0, ma, db=-20, vel=100, octave=-1)
        p.mel('horns', 8, mb, db=-19, vel=100, octave=-1)
        p.pad('choir', 0, form, low='E3', db=-22, shape=PRESS)
        p.ost('violins_f', 0, form, '8 5 3 5', low='E4', step=0.25, db=-26)
        p.roll('timpani', 23, 0, 4, note='B1')
    return p


@lord
def hollow_miller(half):
    """The Hollow Miller: a waltz for a millstone."""
    p = Piece('hollow_miller', 152 if half == 1 else 184, 3, seed=43, hall=2.4, lufs=-17 if half == 1 else -16)
    a, b = 'Cm Cm Fm G Cm Ab Db G', 'Ab Eb Fm Cm Db Cm G G'
    ma = 'G4:1 C5:1 Eb5:1 | D5:2 C5:1 | Ab4:1 C5:1 F5:1 | D5:3 | Eb5:1 D5:1 C5:1 | Eb5:1 C5:1 Ab4:1 | F5:1 Db5:1 Ab4:1 | B4:3'
    mb = 'C5:1 Eb5:1 Ab5:1 | G5:2 Bb4:1 | Ab4:1 F5:1 Ab5:1 | G5:3 | F5:1 Ab5:1 F5:1 | Eb5:1 G5:1 C5:1 | D5:1 B4:1 G4:1 | G4:3'
    form = ' '.join((a, a, b, b, a, b))
    p.drum('taiko', 0, 48, 'X..' if half == 1 else 'X-x', step=1, note='G2', db=-21)
    p.bass('ground', 0, form, inst='basses_f', pattern='X..', step=1, db=-21)
    p.pad('oompah', 0, form, inst='reed', low='C3', db=-25, shape=(0.8, 0.8, 0.6))
    p.ost('celli_p', 0, form, '. 3 5', low='C3', step=1, db=-24)
    p.hits(0, 48, 'x..' + '..-', 'dull', (3, 4), 0.09, step=1, rate=0.4, pan=0.3)
    p.mel('fiddle', 0, ma, db=-19, vel=92)
    p.mel('fiddle', 8, ma, db=-19, vel=94)
    p.mel('clarinet', 8, ma, db=-22, vel=86, octave=-1)
    p.mel('violins', 16, mb, db=-18, vel=94)
    p.mel('horns', 24, mb, db=-19, vel=96, octave=-1)
    p.mel('violins', 24, mb, db=-20, vel=94)
    p.mel('fiddle', 32, ma, db=-19, vel=96)
    p.mel('trombone', 32, ma, db=-19, vel=98, octave=-1)
    p.mel('violins', 40, mb, db=-18, vel=98)
    p.mel('trombone', 40, mb, db=-20, vel=98, octave=-1)
    p.pad('choir', 32, a + ' ' + b, low='G3', db=-24, shape=PRESS)
    if half == 2:
        p.pad('choir', 0, ' '.join((a, a, b, b)), low='G3', db=-23, shape=PRESS)
        p.ost('violas_f', 0, form, '1 3 5 8 5 3', low='C3', step=0.5, db=-24)
        p.drum('snare', 0, 48, '.xx', step=1, note=38, db=-28)
        p.mel('trombone', 0, ma, db=-20, vel=100, octave=-1)
    return p


@lord
def bolt(half):
    """The Bolt: a machine keeps time. The time it keeps is wrong."""
    p = Piece('bolt', 120 if half == 1 else 140, 4, seed=44, hall=3.4, lufs=-17 if half == 1 else -16)
    a, b = 'C#m A F#m G# C#m E D G#', 'A E F#m C#m A D G# G#'
    ma = 'C#5:1 G#4:.5 G#4:.5 E5:1 D#5:1 | C#5:2 A4:2 | A4:1 F#4:.5 F#4:.5 C#5:1 A4:1 | G#4:4 | E5:1 C#5:.5 C#5:.5 G#5:1 F#5:1 | E5:2 B4:2 | D5:1 A4:.5 A4:.5 F#5:1 D5:1 | C5:4'
    mb = 'C#5:2 E5:2 | B4:2 G#4:2 | A4:1 C#5:1 F#5:2 | E5:4 | A5:2 E5:2 | F#5:2 D5:2 | D#5:1 C5:1 G#4:2 | G#5:4'
    form = ' '.join((a, b, a, b))
    for bar in range(32):
        for k in range(16 if half == 2 else 8):
            s = 0.25 if half == 2 else 0.5
            p.clip(bar, k * s, 'tick', k % 2, 0.06 if k % 2 else 0.1, 0.35 if k % 2 else -0.35, 0.4)
    p.hits(0, 32, 'x.....x.' + '..x.....', 'ratchet', (0, 1, 2, 3), 0.08, pan=0.5)
    p.hits(0, 32, '....x...', 'steel', (4, 5), 0.11, pan=-0.4)
    march(p, 0, form, low='C#2', drums='X...x...' if half == 1 else 'X..xx.x.', bassline='X...x...' if half == 1 else 'X.xxX.xx', ostinato='1! 5 8 5 3 5 8 5')
    p.mel('glock', 0, ma, db=-23, vel=86)
    p.mel('harpsichord', 0, ma, db=-20, vel=92)
    p.mel('violins', 8, mb, db=-18, vel=94)
    p.arp('harpsichord', 8, b, '02435342', low='C#4', db=-24, step=0.5, ring=0.6, vel=84)
    p.mel('horns', 16, ma, db=-18, vel=98, octave=-1)
    p.mel('glock', 16, ma, db=-24, vel=86)
    p.mel('violins', 24, mb, db=-18, vel=98)
    p.mel('horns', 24, mb, db=-20, vel=96, octave=-1)
    p.pad('choir', 16, a + ' ' + b, low='G#3', db=-23, shape=PRESS)
    p.pad('violas_t', 8, ' '.join((b, a, b)), low='E3', db=-26, shape=PRESS)
    if half == 2:
        p.mel('trombone', 0, ma, db=-19, vel=100, octave=-2)
        p.mel('violins', 0, ma, db=-20, vel=96)
        p.pad('choir', 0, a + ' ' + b, low='G#3', db=-23, shape=PRESS)
        p.ost('violins_f', 16, a, '8 5 3 5', low='C#4', step=0.25, db=-25)
    for bar in range(0, 32, 8):
        p.note(p.part('bell', db=-25), bar, 0, 49, 8, 92)
        p.boom(bar, 0, 0.26)
    return p


@lord
def coming(half):
    """The Coming: first the DAWN upside down, going under. Then the DAWN itself, as loud as it will ever be, and no morning in it."""
    p = Piece('coming', 90 if half == 1 else 112, 4, seed=45, hall=5.0, lufs=-17 if half == 1 else -15.5)
    a = 'Dm Eb Dm A Bb Gm Eb A'
    ma = 'D4:2 A3:2 | Bb3:1.5 C4:.5 Eb4:2 | D4:2 F4:2 | E4:1 C#4:1 A3:2 | D4:1.5 F4:.5 Bb4:2 | A4:1 G4:1 D4:2 | Eb4:2 G4:2 | E4:4'
    if half == 1:
        form = ' '.join((a, DAWN_CHORDS, a))
        p.drone(0, 24, 'D2 A2', 0.05, 340, swell=0.7)
        march(p, 0, form, drums='X.....x.' + 'X..x..x.', bassline='X.....x.', ostinato='1! . +1 1 . 1 5 .')
        p.mel('choir', 0, ma, db=-18, vel=98)
        p.pad('organ', 0, form, low='D3', db=-26, shape=(0.8, 0.9, 0.8))
        p.mel('horns', 8, DAWN, db=-18, vel=94)
        p.pad('violas_t', 0, form, low='D3', db=-25, shape=(0.4, 1.0, 0.4))
        p.mel('trombone', 16, ma, db=-19, vel=100, octave=-1)
        p.mel('choir', 16, ma, db=-18, vel=102)
        p.mel('violins', 16, ma, db=-20, vel=92, octave=1)
        bars = 24
    else:
        form = ' '.join((DAWN_CHORDS, a, DAWN_CHORDS, DAWN_CHORDS))
        march(p, 0, form, drums='X..x..xx' + 'X.xx.xxx', bassline='X..x..xx', ostinato='1! 1 5 1 8! 1 5 +1')
        p.mel('choir', 0, DAWN, db=-18, vel=108)
        p.mel('trombone', 0, DAWN, db=-19, vel=104, octave=-1)
        p.ost('violins_f', 0, form, '8 5 3 5', low='D4', step=0.25, db=-24)
        p.mel('horns', 8, ma, db=-18, vel=104)
        p.mel('violins', 8, ma, db=-19, vel=100, octave=1)
        p.pad('choir', 8, a, low='A3', db=-20, vel=104, shape=PRESS)
        p.mel('trumpet', 16, DAWN, db=-19, vel=100)
        p.mel('violins', 16, DAWN, db=-17, vel=106, octave=1)
        p.mel('trombone', 16, DAWN, db=-19, vel=106, octave=-1)
        p.pad('choir', 16, DAWN_CHORDS, low='D4', db=-18, vel=108, voices=4, shape=PRESS)
        # and once more a third higher in the voices, the tune passing into the bass
        p.mel('tuba', 24, DAWN, db=-19, vel=108, octave=-2)
        p.mel('trombone', 24, DAWN, db=-18, vel=108, octave=-1)
        p.pad('choir', 24, DAWN_CHORDS, low='F4', db=-17, vel=110, voices=3, shape=PRESS)
        p.pad('organ', 0, form, low='D3', db=-25, shape=(0.9, 0.95, 0.9))
        p.pad('violas_t', 24, DAWN_CHORDS, low='D4', db=-23, shape=PRESS)
        p.drum('snare', 16, 16, 'x..xx.xx', note=38, db=-27)
        p.roll('timpani', 15, 0, 4, note='A2')
        p.roll('timpani', 31, 0, 4, note='A2')
        bars = 32
    for bar in range(0, bars, 8):
        p.note(p.part('bell', db=-24), bar, 0, 38, 10, 100)
        p.boom(bar, 0, 0.32)
        p.drum('crash', bar, 1, 'X.......', inst='kit', note=49, db=-28, ring=4)
    return p



NAMES = list(SCORES)
PLACES = ('borough', 'stockade', 'quarry', 'mire', 'firwood', 'wharf', 'stubble', 'under_sky')


def make(name):
    p = SCORES[name]()
    x = p.render()
    path = f'{OUT}/{name}.ogg'
    write(x, path)
    loud = [f'{k}{"!" if raw < -52 else ""}' for k, raw, _ in p.report]
    return f'{name:24s} {len(x) / 44100:6.1f}s {loudness(x):6.1f} LUFS {os.path.getsize(path) / 1024:6.0f} KB  {" ".join(loud)}'


if __name__ == '__main__':
    if '--list' in sys.argv:
        print('\n'.join(NAMES))
        sys.exit()
    wanted = [n for n in NAMES if not sys.argv[1:] or any(fnmatch.fnmatch(n, a) for a in sys.argv[1:])]
    with ProcessPoolExecutor(4) as pool:
        for line in pool.map(make, wanted):
            print(line, flush=True)

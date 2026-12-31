"""The menus: the title of the game in both languages, the six sides of what turns behind the main menu, the words over
the pause and the death, and the forged look of the game's own buttons, fields, lists, tooltips and hotbar.

PYTHONPATH=tools python3 tools/gen_menu.py            everything but the background
PYTHONPATH=tools python3 tools/gen_menu.py PANO_DIR   also the background, of the six pictures the game took (panorama_0..5.png)

The six are taken by the client test in the finished map: put High_Stockade into run/saves and run it with
DUSHI_MAPTEST=map/menu.txt DUSHI_MAPONLY=pano (see "Building and checking" in CLAUDE.md); they come out in run/pano_menu/screenshots.
"""
import json
import os
import random
import sys

from PIL import Image, ImageDraw, ImageFilter, ImageFont

A = 'src/main/resources/assets'
FONT = '/usr/share/fonts/truetype/freefont/FreeSerifBold.ttf'     # (apt install fonts-freefont-ttf)
TOP, BOTTOM, EDGE = (255, 226, 150), (196, 120, 52), (18, 12, 8, 255)


def line(text, size):
    f = ImageFont.truetype(FONT, size)
    b = f.getbbox(text)
    m = Image.new('L', (b[2] - b[0] + 4, size + 10))
    d = ImageDraw.Draw(m)
    d.fontmode = '1'
    d.text((2 - b[0], 2), text, font=f, fill=255)
    return m


def cut(lines, size, step, box, top=TOP, bottom=BOTTOM, centre=False):
    """Words cut in one-pixel steps, light above and darker below, with a dark edge."""
    out = Image.new('RGBA', box)
    for i, text in enumerate(lines):
        m = line(text, size)
        x, y0 = (box[0] - m.width) // 2 if centre else 0, i * step
        edge = m.filter(ImageFilter.MaxFilter(3))
        for dy in (1, 0):
            out.paste(Image.new('RGBA', m.size, EDGE), (x, y0 + dy), edge)
        face = Image.new('RGBA', m.size)
        d = ImageDraw.Draw(face)
        for y in range(m.height):
            k = min(1.0, max(0.0, (y - size * 0.25) / (size * 0.75)))
            d.line((0, y, m.width, y), fill=tuple(round(top[c] * (1 - k) + bottom[c] * k) for c in range(3)) + (255,))
        out.paste(face, (x, y0), m)
    return out


# ---- the forged look: dark iron in a bronze frame, gold where the hand is
DARK, BRONZE, DULL, GOLD = (22, 18, 14, 255), (107, 90, 64, 255), (60, 52, 40, 255), (232, 200, 115, 255)


def plate(w, h, frame, base, alpha=245, seed=1, grain=4, sheen=6):
    r = random.Random(seed)
    im = Image.new('RGBA', (w, h), DARK)
    for y in range(1, h - 1):
        for x in range(1, w - 1):
            n = r.choice((0, 0, 0, grain // 2, grain)) + (sheen if y < h // 2 else 0)
            im.putpixel((x, y), tuple(c + n for c in base) + (alpha,))
    if frame:
        ImageDraw.Draw(im).rectangle((1, 1, w - 2, h - 2), outline=frame)
        for x in (1, w - 2):
            for y in (1, h - 2):
                im.putpixel((x, y), DARK)
        if w >= 40:                                   # rivets
            for x in (5, w - 7):
                ImageDraw.Draw(im).rectangle((x, h // 2 - 1, x + 1, h // 2), fill=frame)
    return im


def sprite(name, im, border=None):
    path = f'{A}/minecraft/textures/gui/{name}.png'
    os.makedirs(os.path.dirname(path), exist_ok=True)
    im.save(path, optimize=True)
    if border is not None:
        with open(path + '.mcmeta', 'w') as f:
            json.dump({'gui': {'scaling': {'type': 'nine_slice', 'width': im.width, 'height': im.height, 'border': border}}}, f, indent=2)
            f.write('\n')


def widgets():
    iron, warm = (34, 30, 27), (52, 40, 26)
    # (the rivets are left off: a square button for an icon is a slice of the same picture)
    for kind in ('button', 'realms_button'):
        for state, frame, base in (('', BRONZE, iron), ('_disabled', DULL, (26, 23, 21)), ('_highlighted', GOLD, warm)):
            im = plate(200, 20, frame, base)
            ImageDraw.Draw(im).rectangle((4, 9, 7, 10), fill=im.getpixel((9, 5)))
            ImageDraw.Draw(im).rectangle((192, 9, 196, 10), fill=im.getpixel((9, 5)))
            sprite(f'sprites/widget/{kind}{state}', im, 3)
    for state, frame in (('', DULL), ('_highlighted', BRONZE)):
        sprite(f'sprites/widget/slider{state}', plate(20, 20, frame, (16, 13, 11), sheen=0, grain=2), 2)
        sprite(f'sprites/widget/text_field{state}', field(state), 1)
        sprite(f'sprites/widget/slider_handle{state}', plate(8, 20, GOLD if state else BRONZE, warm if state else (58, 48, 36)), 2)
    sprite('sprites/widget/scroller', plate(6, 32, BRONZE, (70, 58, 42), 255), 2)
    sprite('sprites/widget/scroller_background', plate(6, 32, None, (16, 13, 11), 200, sheen=0, grain=0), 1)
    for name, frame, mark in (('', BRONZE, False), ('_highlighted', GOLD, False), ('_selected', BRONZE, True), ('_selected_highlighted', GOLD, True)):
        im = plate(20, 20, frame, (18, 15, 12), 255, sheen=0, grain=2)
        if mark:
            d = ImageDraw.Draw(im)
            d.line((5, 10, 8, 13), fill=GOLD, width=2)
            d.line((8, 13, 14, 6), fill=GOLD, width=2)
        sprite(f'sprites/widget/checkbox{name}', im)
    for state, line_colour, base, alpha in (('', DULL, (16, 13, 11), 220), ('_highlighted', GOLD, (30, 24, 17), 230), ('_selected', BRONZE, (34, 28, 21), 235),
                                            ('_selected_highlighted', GOLD, (40, 32, 22), 235)):
        im = Image.new('RGBA', (130, 24), base + (alpha,))
        d = ImageDraw.Draw(im)
        d.line((0, 24, 0, 0), fill=DARK)
        d.line((129, 24, 129, 0), fill=DARK)
        d.line((0, 0, 129, 0), fill=DARK)
        d.line((1, 1, 128, 1), fill=line_colour)
        d.line((1, 1, 1, 24), fill=line_colour)
        d.line((128, 1, 128, 24), fill=line_colour)
        sprite(f'sprites/widget/tab{state}', im, {'left': 2, 'top': 2, 'right': 2, 'bottom': 0})
    # what lies behind the lists and the pages of the settings, and the lines above and below a list
    for pre in ('', 'inworld_'):
        sprite(f'{pre}menu_background', Image.new('RGBA', (16, 16), (12, 9, 7, 120)))
        sprite(f'{pre}menu_list_background', Image.new('RGBA', (16, 16), (10, 8, 6, 150)))
        for name, first, second in (('header_separator', BRONZE, DARK), ('footer_separator', DARK, BRONZE)):
            im = Image.new('RGBA', (32, 2), first)
            ImageDraw.Draw(im).line((0, 1, 31, 1), fill=second)
            sprite(pre + name, im)


def field(state):
    im = Image.new('RGBA', (200, 20), (14, 11, 9, 255))
    ImageDraw.Draw(im).rectangle((0, 0, 199, 19), outline=GOLD if state else BRONZE)
    return im


def hotbar():
    bar = Image.new('RGBA', (182, 22), DARK)
    d = ImageDraw.Draw(bar)
    for i in range(9):
        x = 1 + i * 20
        d.rectangle((x, 1, x + 19, 20), outline=BRONZE, fill=(26, 21, 16, 215))
        d.line((x + 1, 2, x + 18, 2), fill=(16, 12, 8, 225))
    sprite('sprites/hud/hotbar', bar)
    chosen = Image.new('RGBA', (24, 23))
    d = ImageDraw.Draw(chosen)
    d.rectangle((0, 0, 23, 22), outline=DARK)
    d.rectangle((1, 1, 22, 21), outline=GOLD)
    d.rectangle((2, 2, 21, 20), outline=(150, 112, 62, 255))
    sprite('sprites/hud/hotbar_selection', chosen)
    for side, x in (('left', 0), ('right', 7)):
        im = Image.new('RGBA', (29, 24))
        d = ImageDraw.Draw(im)
        d.rectangle((x, 1, x + 21, 22), fill=DARK)
        d.rectangle((x + 1, 2, x + 20, 21), outline=BRONZE, fill=(26, 21, 16, 215))
        sprite(f'sprites/hud/hotbar_offhand_{side}', im)


def main():
    gui = f'{A}/unfading_dawn/textures/gui/menu'
    back = f'{A}/minecraft/textures/gui/title/background'
    os.makedirs(gui, exist_ok=True)
    os.makedirs(back, exist_ok=True)
    for lang, name, rest, end in (('ru_ru', ('Немеркнущий', 'рассвет'), 'Привал', 'Свет угас'), ('en_us', ('The Unfading', 'Dawn'), 'Respite', 'The light is out')):
        cut(name, 34, 34, (224, 80)).save(f'{gui}/title_{lang}.png', optimize=True)
        cut((rest,), 26, 0, (160, 36), (240, 222, 180), (150, 112, 62), True).save(f'{gui}/pause_{lang}.png', optimize=True)
        cut((end,), 40, 0, (320, 52), (196, 50, 40), (96, 18, 16), True).save(f'{gui}/death_{lang}.png', optimize=True)
    widgets()
    hotbar()
    # over the picture: dark on the left, where the lines are, and a little at the edges
    w, h = 160, 90
    shade = Image.new('RGBA', (w, h))
    for y in range(h):
        for x in range(w):
            left = 205 * max(0.0, 1 - x / (w * 0.56)) ** 1.1
            rim = 120 * max(0.0, abs(y / h - 0.5) * 2 - 0.45) / 0.55 + 90 * max(0.0, x / w - 0.72) / 0.28
            shade.putpixel((x, y), (6, 5, 6, round(min(235, left + rim * (1 - left / 255)))))
    shade.save(f'{gui}/shade.png', optimize=True)
    if len(sys.argv) > 1:
        for i in range(6):
            side = Image.open(f'{sys.argv[1]}/panorama_{i}.png').convert('RGB')
            side.quantize(256, dither=Image.Dither.NONE).convert('RGB').save(f'{back}/panorama_{i}.png', optimize=True)


if __name__ == '__main__':
    main()

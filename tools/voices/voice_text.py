"""The lines of talk.txt (the folk) and lords.txt (the lords in a fight): who says it, which line, the text, how to act it."""
import pathlib

HERE = pathlib.Path(__file__).parent

def lines(name='talk'):
    who = None
    for l in open(HERE / f'{name}.txt', encoding='utf-8'):
        l = l.rstrip('\n')
        if l.startswith('@'): who = l[1:].split('|')[0].strip()
        elif l and l[0] != '#':
            k, text, how = l.split('|')
            yield who, k, text, how


def english(name='talk'):
    """{(who, topic.n): the English text} of talk_en.txt or lords_en.txt."""
    out = {}
    for l in (HERE / f'{name}_en.txt').read_text(encoding='utf-8').splitlines():
        if l.startswith('@'):
            who = l[1:].strip()
        elif l.strip():
            k, text = l.split('|', 1)
            out[who, k] = text
    return out

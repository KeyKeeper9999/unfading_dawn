"""The lines of talk.txt: who says it, which line, the text, how to act it."""
import pathlib

HERE = pathlib.Path(__file__).parent

def lines():
    who = None
    for l in open(HERE / 'talk.txt', encoding='utf-8'):
        l = l.rstrip('\n')
        if l.startswith('@'): who = l[1:].split('|')[0].strip()
        elif l and l[0] != '#':
            k, text, how = l.split('|')
            yield who, k, text, how


def english():
    """{(who, topic.n): the English text} of talk_en.txt."""
    out = {}
    for l in (HERE / 'talk_en.txt').read_text(encoding='utf-8').splitlines():
        if l.startswith('@'):
            who = l[1:].strip()
        elif l.strip():
            k, text = l.split('|', 1)
            out[who, k] = text
    return out

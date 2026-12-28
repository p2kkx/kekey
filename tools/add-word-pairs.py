#!/usr/bin/env python3
"""Adds word pairs (bigrams) to a binary main dictionary, used as sentence context.

Usage: add-word-pairs.py main_de.dict deu_sentences.tsv.bz2 main_de.combined
Convert the result to a .dict file with DictIO.readCombinedDictionary and DictIO.writeBinaryDictionary, and increase
versionCode, otherwise updated apps keep their old copy.

Sentences: https://downloads.tatoeba.org/exports/per_language/ (CC BY 2.0). Existing word pairs are replaced.
"""
import bz2, collections, math, re, struct, sys, time

NOT_A_WORD, OFFENSIVE, HAS_BIGRAMS, HAS_SHORTCUTS, IS_TERMINAL, MULTIPLE_CHARS = 2, 1, 4, 8, 16, 32
MIN_COUNT = 2
UNITS_PER_NAT = 14  # how much the 0..255 frequency grows if a word gets e times more likely, tuned with real swipes


def read_dict(data):
    """Returns the header attributes and {word: (frequency, flags, shortcuts)}."""
    body, = struct.unpack('>I', data[8:12])
    fields = data[12:body].split(b'\x1f')
    attributes = dict(zip(*[(f.decode() for f in fields[:-1])] * 2))
    words = {}

    def char(i):
        return (data[i], i + 1) if data[i] >= 0x20 else (int.from_bytes(data[i:i + 3], 'big'), i + 3)

    def string(i):
        text = ''
        while data[i] != 0x1f:
            c, i = char(i)
            text += chr(c)
        return text, i + 1

    def node_array(i, prefix):
        count = data[i]
        i += 1
        if count >= 0x80:
            count = (count & 0x7f) << 8 | data[i]
            i += 1
        for _ in range(count):
            flags = data[i]
            i += 1
            if flags & MULTIPLE_CHARS:
                text, i = string(i)
            else:
                c, i = char(i)
                text = chr(c)
            word = prefix + text
            if flags & IS_TERMINAL:
                frequency = data[i]
                i += 1
            children, size = i, flags >> 6
            i += size
            shortcuts = []
            if flags & HAS_SHORTCUTS:
                end = i + int.from_bytes(data[i:i + 2], 'big')
                i += 2
                while i < end:
                    shortcut_frequency = data[i] & 0xf
                    shortcut, i = string(i + 1)
                    shortcuts.append((shortcut, shortcut_frequency))
            if flags & HAS_BIGRAMS:
                more = True
                while more:
                    more = data[i] & 0x80
                    i += 1 + (data[i] >> 4 & 3)
            if flags & IS_TERMINAL:
                words[word] = (frequency, flags, shortcuts)
            if size:
                node_array(children + int.from_bytes(data[children:children + size], 'big'), word)

    node_array(body, '')
    return attributes, words


def count_pairs(lines, words):
    singles, pairs = collections.Counter(), collections.Counter()

    def known(token, first):
        lower = token[0].lower() + token[1:]
        if first and words.get(lower, (-1,))[0] >= words.get(token, (-1,))[0]:
            token = lower  # only capitalised because it starts the sentence
        return next((w for w in (token, token.lower()) if w in words), None)

    for line in lines:
        previous, first = None, True
        for token in re.findall(r"[^\W\d_]+(?:['’-][^\W\d_]+)*|[.,;:!?…\"„“()–]", line.rstrip('\n').split('\t')[2]):
            word = known(token.replace('’', "'"), first) if token[0].isalpha() else None
            if word:
                first = False
                singles[word] += 1
                if previous:
                    pairs[previous, word] += 1
            previous = word
    return singles, pairs


def main(dictionary, sentences, output):
    attributes, words = read_dict(open(dictionary, 'rb').read())
    with bz2.open(sentences, 'rt', encoding='utf-8') as lines:
        singles, pairs = count_pairs(lines, words)
    total = sum(singles.values())
    followers = collections.Counter()
    for (first, _), count in pairs.items():
        followers[first] += count
    bigrams = collections.defaultdict(list)
    for (first, second), count in pairs.items():
        frequency = words[second][0]
        if count < MIN_COUNT or not 0 < frequency < 255 or (words[first][1] | words[second][1]) & (NOT_A_WORD | OFFENSIVE):
            continue
        gain = UNITS_PER_NAT * math.log((count - .75) / followers[first] * total / singles[second])
        if gain > (255 - frequency) / 16.5 / 2:  # smaller gains can't be stored
            bigrams[first].append((second, min(255, round(frequency + gain))))
    attributes['date'] = str(int(time.time()))
    attributes['version'] = str(int(attributes.get('version', 0)) + 1)
    with open(output, 'w', encoding='utf-8') as out:
        out.write(','.join(f'{k}={v}' for k, v in attributes.items()) + '\n')
        for word, (frequency, flags, shortcuts) in words.items():
            out.write(f' word={word},f={frequency}' + (',not_a_word=true' if flags & NOT_A_WORD else '')
                      + (',possibly_offensive=true' if flags & OFFENSIVE else '') + '\n')
            for shortcut, shortcut_frequency in shortcuts:
                out.write(f'  shortcut={shortcut},f={"whitelist" if shortcut_frequency == 15 else shortcut_frequency}\n')
            for second, bigram_frequency in sorted(bigrams[word], key=lambda b: -b[1]):
                out.write(f'  bigram={second},f={bigram_frequency}\n')
    print(attributes, len(words), 'words', sum(map(len, bigrams.values())), 'pairs')


main(*sys.argv[1:])

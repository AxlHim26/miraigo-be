#!/usr/bin/env python3
"""Add furigana to the JLPT mock exam JSON as inline markup: 漢字《かんじ》.

Readings come from MeCab (fugashi + unidic-lite), aligned per token so okurigana stay outside the markup.
Kanji reading and orthography questions (vocabulary, mondai 1 and 2) are skipped: a reading over the
answer would give it away. Idempotent: text that already has 《 is left alone. The source line of a passage and explanations are skipped.

    pip install fugashi unidic-lite
    python scripts/add_furigana.py [mock_tests/N5-MOCK-1.json ...]
"""
import json
import re
import sys
from pathlib import Path

from fugashi import Tagger

KANJI = r'㐀-鿿々〆'
HAS_KANJI = re.compile(f'[{KANJI}]')
RUN = re.compile(f'([{KANJI}]+)')
# UniDic picks the wrong reading for these words in the exam texts.
OVERRIDES = {'日本': 'にほん', '外': 'そと', '私': 'わたし', '千': 'せん'}
tagger = Tagger()


def hira(katakana: str) -> str:
    return ''.join(chr(ord(c) - 0x60) if 'ァ' <= c <= 'ヶ' else c for c in katakana)


def annotate_token(surface: str, reading: str) -> str:
    """Put the reading over each kanji run of one token; kana in the token must match the reading literally."""
    if surface in OVERRIDES:
        reading = OVERRIDES[surface]
    elif surface.startswith('言') and reading.startswith('ゆ'):
        reading = 'い' + reading[1:]  # 言う is read いう, not ゆう
    parts = RUN.split(surface)
    pattern = ''.join('(.+?)' if RUN.fullmatch(p) else re.escape(p) for p in parts if p)
    match = re.fullmatch(pattern, reading)
    if not match:
        return f'{surface}《{reading}》'
    groups = iter(match.groups())
    return ''.join(f'{p}《{next(groups)}》' if RUN.fullmatch(p) else p for p in parts if p)


def annotate(text: str) -> str:
    if not text or '《' in text or not HAS_KANJI.search(text):
        return text
    out = []
    for line in text.split('\n'):
        if '出典' in line or not HAS_KANJI.search(line):
            out.append(line)
            continue
        pieces = []
        for word in tagger(line):
            kana = word.feature.kana
            if HAS_KANJI.search(word.surface) and kana and kana != '*':
                pieces.append(word.white_space + annotate_token(word.surface, hira(kana)))
            else:
                pieces.append(word.white_space + word.surface)
        rebuilt = ''.join(pieces)
        # Never change the text itself: stripping the markup must give back the original line.
        out.append(rebuilt if re.sub(r'《[^》]*》', '', rebuilt) == line else line)
    return '\n'.join(out)


def process(path: Path) -> int:
    data = json.loads(path.read_text(encoding='utf-8'))
    changed = 0
    for section in data['sections']:
        for problem in section.get('problems', []):
            if section.get('type') == 'VOCABULARY' and str(problem.get('problemNumber')) in ('1', '2'):
                continue
            for question in problem.get('questions', []):
                for key in ('prompt', 'passage'):
                    if question.get(key):
                        new = annotate(question[key])
                        changed += new != question[key]
                        question[key] = new
                for option in question.get('options', []):
                    new = annotate(option['text'])
                    changed += new != option['text']
                    option['text'] = new
    path.write_text(json.dumps(data, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    return changed


if __name__ == '__main__':
    files = [Path(a) for a in sys.argv[1:]] or sorted(Path('mock_tests').glob('*.json'))
    for file in files:
        print(file, process(file), 'fields annotated')

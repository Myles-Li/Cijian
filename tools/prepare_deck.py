'将固定版本 Anki 文本转换为离线 SQLite 词库。 / Convert the pinned egg rolls Anki TSV into an offline SQLite vocabulary asset.'
import collections
from contextlib import closing
import csv
import hashlib
import html
import json
import math
from pathlib import Path
import re
import sqlite3

ROOT = Path(__file__).resolve().parents[1]
WORD_SCHEMA = '''(id TEXT PRIMARY KEY, word TEXT NOT NULL, reading TEXT NOT NULL,
    meaning TEXT NOT NULL, traditional TEXT, example TEXT, example_meaning TEXT,
    note TEXT, pitch TEXT, pos TEXT, level TEXT NOT NULL, rank REAL, category TEXT)'''
FIELDS = ('word', 'reading', 'meaning', 'traditional', 'example', 'example_meaning',
          'note', 'pitch', 'pos', 'level', 'rank', 'category')


def clean(value):
    value = re.sub(r'\[sound:[^\]]+\]', '', value)
    value = re.sub(r'<br\s*/?>|</div>|</p>', '\n', value, flags=re.I)
    value = re.sub(r'<[^>]+>', '', value)
    return html.unescape(value).replace('\xa0', ' ').strip()


def headword(value):
    # Remove only Anki's kana annotation. Keep the separate reading and source UUID.
    text = clean(value)
    return re.sub(r' *([一-龯々﨑]+)\[[ぁ-んー]+\]', r'\1', text) if '[' in text else text


def deck_rows(source):
    with source.open(encoding='utf-8-sig', newline='') as handle:
        for row in csv.reader((line for line in handle if not line.startswith('#')), delimiter='\t'):
            if len(row) != 39:
                raise ValueError(f'Expected 39 fields, got {len(row)}')
            match = re.search(r'::\d-(N[1-5])', row[1])
            if not match:
                raise ValueError('Unrecognized level: ' + row[2])
            level = match[1]
            try:
                rank = float(row[35])
            except ValueError:
                rank = 999999.0
            values = [row[2], headword(row[3]), clean(row[6]), clean(row[7]), clean(row[8]),
                      clean(row[12]), clean(row[14]), clean(row[9]), clean(row[4]), clean(row[5]), level,
                      rank, clean(row[38])]
            if not values[1] or not values[3] or not math.isfinite(rank):
                raise ValueError('Invalid word, meaning or rank: ' + row[2])
            yield values


def read_archive(path):
    def unique(pairs):
        obj = dict(pairs)
        if len(pairs) != len(obj):
            raise ValueError('Duplicate ID or field in retired.json')
        return obj
    archive = json.loads(path.read_text(encoding='utf-8'), object_pairs_hook=unique)
    if not isinstance(archive, dict):
        raise ValueError('Expected a retired.json object keyed by ID')
    for key, card in archive.items():
        if not isinstance(card, dict) or card.keys() != set(FIELDS):
            raise ValueError('Unexpected retired fields: ' + key)
        if any(not isinstance(card[f], str) for f in FIELDS if f != 'rank') or (
                type(card['rank']) not in (float, int) or not math.isfinite(card['rank'])):
            raise ValueError('Unexpected retired field type: ' + key)
    return archive


def archive_digest(path):
    # Keep the pin stable if Git checks this JSON out with Windows line endings.
    return hashlib.sha256(path.read_bytes().replace(b'\r\n', b'\n')).hexdigest()


def convert(source, output):
    output.parent.mkdir(parents=True, exist_ok=True)
    provenance = json.loads((source.parent / 'source.json').read_text(encoding='utf-8'))
    archive_path = source.parent / 'retired.json'
    # Historical source snapshots predating the first retirement have no archive.
    archive = read_archive(archive_path) if 'release' in provenance or archive_path.exists() else {}
    counts = collections.Counter()
    with closing(sqlite3.connect(output)) as db, db:
        db.executescript(f'''
            BEGIN;
            DROP TABLE IF EXISTS words;
            DROP TABLE IF EXISTS retired_words;
            CREATE TABLE words {WORD_SCHEMA};
            CREATE TABLE retired_words {WORD_SCHEMA};
            CREATE TABLE IF NOT EXISTS progress (id TEXT PRIMARY KEY, favorite INTEGER NOT NULL DEFAULT 0,
                familiar INTEGER NOT NULL DEFAULT 0, seen INTEGER NOT NULL DEFAULT 0, last_seen INTEGER NOT NULL DEFAULT 0);
            CREATE TABLE IF NOT EXISTS encounters (day TEXT NOT NULL, id TEXT NOT NULL, PRIMARY KEY(day,id));
            CREATE TABLE IF NOT EXISTS meta (key TEXT PRIMARY KEY, value TEXT NOT NULL);
            CREATE INDEX IF NOT EXISTS words_level_rank ON words(level,rank);
        ''')
        for values in deck_rows(source):
            if values[0] in archive:
                raise ValueError('Active ID in retired.json: ' + values[0])
            db.execute('INSERT INTO words VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)', values)
            counts[values[10]] += 1
        db.executemany('INSERT INTO retired_words VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)',
                       ((key, *(card[f] for f in FIELDS)) for key, card in sorted(archive.items())))
        provenance.update({'format_revision': 2, 'counts': dict(sorted(counts.items())), 'total': sum(counts.values()),
                           'source_sha256': hashlib.sha256(source.read_bytes()).hexdigest(),
                           'retired_total': len(archive),
                           'retired_sha256': archive_digest(archive_path) if archive_path.exists() else None,
                           'changes': 'Converted Anki fields to SQLite, removed inline kana annotations from headwords, stripped display HTML and sound markers; uses system Japanese TTS instead of deck audio; keeps first example. Archived retired IDs separately for restoring older records.'})
        db.execute('INSERT OR REPLACE INTO meta VALUES (?,?)', ('provenance', json.dumps(provenance, ensure_ascii=False)))
        if db.execute('PRAGMA integrity_check').fetchone()[0] != 'ok':
            raise ValueError('Invalid SQLite database')
    asset_dir = output.parent
    (asset_dir / 'deck-provenance.json').write_text(json.dumps(provenance, ensure_ascii=False, indent=2), encoding='utf-8')
    license_file = asset_dir / 'eggrolls-LICENSE.txt'
    license_data = (source.parent / 'LICENSE').read_bytes()
    if not license_file.exists() or license_file.read_bytes() != license_data:
        license_file.write_bytes(license_data)
    print(json.dumps(provenance, ensure_ascii=False, indent=2))
    return provenance


if __name__ == '__main__':
    convert(ROOT / 'data/upstream/notes.csv', ROOT / 'app/src/main/assets/vocabulary.db')

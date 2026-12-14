"""Read-only by default. Check the pinned egg rolls source or stage a reviewed release."""
import argparse
import collections
from contextlib import closing
import hashlib
import json
from pathlib import Path
import re
import sqlite3
import tempfile
import urllib.request
from prepare_deck import ROOT, convert

REPO = '5mdld/anki-jlpt-decks'
SOURCE = ROOT / 'data/upstream'
ASSETS = ROOT / 'app/src/main/assets'


def fetch(url, limit):
    request = urllib.request.Request(url, headers={'User-Agent': 'Cijian-dictionary-maintenance'})
    with urllib.request.urlopen(request, timeout=45) as response:
        data = response.read(limit + 1)
    if len(data) > limit:
        raise ValueError('Unexpected download size')
    return data


def rows(db):
    with closing(sqlite3.connect(db.resolve().as_uri() + '?mode=ro&immutable=1', uri=True)) as conn:
        if conn.execute('PRAGMA integrity_check').fetchone()[0] != 'ok':
            raise ValueError('Invalid SQLite database')
        result = conn.execute('SELECT * FROM words')
        columns = [field[0] for field in result.description][1:]
        return {key: dict(zip(columns, rest)) for key, *rest in result}


def compare(before, after):
    added = sorted(after.keys() - before.keys())
    removed = sorted(before.keys() - after.keys())
    changes = {}
    counts = collections.Counter()
    for key in sorted(before.keys() & after.keys()):
        diff = {}
        for field, value in after[key].items():
            old = before[key][field]
            if field == 'category':
                strip = lambda s: re.sub(r'::v\d{2}\.\d{2}\.\d{2}\b', '', s)
                old, value = strip(old), strip(value)
            if old != value:
                diff[field] = [old, value]
                counts[field] += 1
        if diff:
            changes[key] = {'word': after[key]['word'], 'fields': diff}
    return {'old_count': len(before), 'new_count': len(after), 'changed': len(changes),
            'added': {k: after[k]['word'] for k in added},
            'removed': {k: before[k]['word'] for k in removed},
            'changed_fields': dict(counts), 'changes': changes}


def validate(data):
    if not 0 < len(data) <= 50000:
        raise ValueError('Unexpected deck size')
    for key, card in data.items():
        if not re.fullmatch(r'[0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}', key):
            raise ValueError('Unexpected identifier ' + key)
        if not all(card[f] for f in ('word','reading','meaning','pos','example','example_meaning')):
            raise ValueError('Incomplete learning content ' + key)
        level = card['level']
        tiers = sum(b in card['category'] for b in ('高频','中频','低频'))
        if level not in ('N1','N2','N3','N4','N5') or tiers != int(level in ('N1','N2','N3')):
            raise ValueError('Review level and frequency for ' + key)
        if '[' in card['word'] or ']' in card['word']:
            raise ValueError('Review inline kana markup for ' + key)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--commit', help='Full 40-character upstream SHA. Default is latest stable release.')
    parser.add_argument('--report', type=Path, help='Write the full JSON diff outside the source files')
    parser.add_argument('--offline', action='store_true', help='Reproduce the pinned database with no network')
    parser.add_argument('--apply', metavar='SHA256', help='Apply only a reviewed commit with this raw TSV digest')
    args = parser.parse_args()
    if args.apply and (not args.commit or args.offline):
        parser.error('--apply requires --commit and online verification')
    if args.offline and args.commit:
        parser.error('--offline uses the currently pinned revision')
    current = json.loads((SOURCE/'source.json').read_text(encoding='utf-8'))
    url = 'https://api.github.com/repos/' + REPO
    if args.offline:
        sha = current['commit']
        notes = (SOURCE/'notes.csv').read_bytes()
    else:
        sha = args.commit
        if not sha:
            release = json.loads(fetch(url + '/releases/latest', 1024 * 1024))
            tag = release['tag_name']
            if not re.fullmatch(r'[\w.-]+', tag):
                raise ValueError('Unrecognized release tag')
            print('Latest stable release', tag)
            sha = json.loads(fetch(url + '/commits?sha=' + tag + '&per_page=1', 1024 * 1024))[0]['sha']
        if not re.fullmatch('[0-9a-f]{40}', sha):
            parser.error('Use the exact upstream commit SHA')
        raw = 'https://raw.githubusercontent.com/' + REPO + '/' + sha
        if fetch(raw + '/LICENSE', 1024 * 1024) != (SOURCE/'LICENSE').read_bytes():
            raise ValueError('Upstream license changed. Review before importing.')
        notes = fetch(raw + '/deck-source/notes.csv', 32 * 1024 * 1024)
    digest = hashlib.sha256(notes).hexdigest()
    print('Current', current['commit'], 'Candidate', sha, 'SHA256', digest, sep='\n')
    if args.apply and args.apply != digest:
        raise ValueError('Source digest differs from the reviewed file')
    with tempfile.TemporaryDirectory(prefix='cijian-deck-') as tmp:
        tmp = Path(tmp)
        (tmp/'notes.csv').write_bytes(notes)
        (tmp/'LICENSE').write_bytes((SOURCE/'LICENSE').read_bytes())
        (tmp/'source.json').write_text(json.dumps(dict(current,commit=sha), ensure_ascii=False, indent=2)+'\n', encoding='utf-8')
        meta = convert(tmp/'notes.csv', tmp/'vocabulary.db')
        old, new = rows(ASSETS/'vocabulary.db'), rows(tmp/'vocabulary.db')
        validate(new)
        report = dict(compare(old, new), commit=sha, source_sha256=digest, counts=meta['counts'])
        print('Added',len(report['added']),'Removed',len(report['removed']),'Changed',report['changed'])
        print('Changed fields',report['changed_fields'])
        if args.report:
            with args.report.open('x',encoding='utf-8') as report_file:
                json.dump(report,report_file,ensure_ascii=False,indent=2)
        if args.offline:
            if old != new or meta != json.loads((ASSETS/'deck-provenance.json').read_text(encoding='utf-8')):
                raise ValueError('Pinned source, provenance and packaged rows disagree')
            print('Verified offline')
        if args.apply:
            if report['removed']:
                raise ValueError('Existing IDs disappeared. Review history migration before proceeding.')
            for dest in (SOURCE/'notes.csv', SOURCE/'source.json', ASSETS/'vocabulary.db',
                         ASSETS/'eggrolls-LICENSE.txt', ASSETS/'deck-provenance.json'):
                staged = dest.with_suffix(dest.suffix+'.staged')
                with staged.open('xb') as out:
                    out.write((tmp/dest.name).read_bytes())
                staged.replace(dest)
            print('Local files updated. Run --offline, review the diff and test an upgrade before release.')


if __name__ == '__main__':
    main()

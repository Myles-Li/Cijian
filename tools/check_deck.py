"""Read-only by default. Check the pinned egg rolls source or stage a reviewed release."""
import argparse
import collections
from contextlib import closing
from datetime import date
import hashlib
import json
from pathlib import Path
import re
import sqlite3
import tempfile
import urllib.request
from prepare_deck import FIELDS, ROOT, archive_digest, convert, deck_rows, read_archive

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


def release_order(tag):
    match = re.fullmatch(r'([0-9]{2})\.([0-9]{2})\.([0-9]{2})(?:_([0-9]{1,9}))?', tag)
    if not match:
        raise ValueError('Unrecognized release tag: ' + tag)
    year, month, day, suffix = match.groups()
    return date(2000 + int(year), int(month), int(day)), int(suffix) if suffix is not None else -1


def resolve_release(url, tag, commit):
    if tag:
        release_order(tag)
    path = '/releases/tags/' + tag if tag else '/releases/latest'
    release = json.loads(fetch(url + path, 1024 * 1024))
    if release['draft'] or release['prerelease'] or (tag and tag != release['tag_name']):
        raise ValueError('Expected a published stable release')
    tag = release['tag_name']
    release_order(tag)
    ref = json.loads(fetch(url + '/git/ref/tags/' + tag, 1024 * 1024))['object']
    if ref['type'] == 'tag' and re.fullmatch('[0-9a-f]{40}', ref['sha']):
        ref = json.loads(fetch(url + '/git/tags/' + ref['sha'], 1024 * 1024))['object']
    if ref['type'] != 'commit' or not re.fullmatch('[0-9a-f]{40}', ref['sha']):
        raise ValueError('Release tag does not resolve to a commit')
    if commit and ref['sha'] != commit:
        raise ValueError('Commit differs from the release. Use --release TAG with its matching --commit.')
    return tag, ref['sha']


def rows(db, table='words'):
    if table not in ('words', 'retired_words'):
        raise ValueError('Unknown vocabulary table')
    with closing(sqlite3.connect(db.resolve().as_uri() + '?mode=ro&immutable=1', uri=True)) as conn:
        if conn.execute('PRAGMA integrity_check').fetchone()[0] != 'ok':
            raise ValueError('Invalid SQLite database')
        columns = conn.execute(f'PRAGMA table_info({table})').fetchall()
        if tuple(c[1] for c in columns) != ('id', *FIELDS) or [c[1] for c in columns if c[5]] != ['id']:
            raise ValueError('Wrong vocabulary schema: ' + table)
        if table == 'retired_words' and columns != conn.execute('PRAGMA table_info(words)').fetchall():
            raise ValueError('Retired words must have the same schema as active words')
        return {key: dict(zip(FIELDS, rest)) for key, *rest in conn.execute(f'SELECT * FROM {table}')}


def category_tags(category):
    # Only strip egg rolls' deck version and build date. Preserve real tags, including frequency.
    category = re.sub(r'\beggrolls-JLPT10k-v[0-9]+(?:\.[0-9]+)*(?=::)', 'eggrolls-JLPT10k', category)
    return re.sub(r'::v[0-9]{2}\.[0-9]{2}\.[0-9]{2}(?:_[0-9]{1,9})?(?=\s|$)', '', category)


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
                old, value = category_tags(old), category_tags(value)
            if old != value:
                diff[field] = [old, value]
                counts[field] += 1
        if diff:
            changes[key] = {'word': after[key]['word'], 'fields': diff}
    return {'old_count': len(before), 'new_count': len(after), 'changed': len(changes),
            'added': {k: after[k]['word'] for k in added},
            'removed': {k: before[k]['word'] for k in removed},
            'changed_fields': dict(counts), 'changes': changes}


def validate(data, *, retired=False):
    if not retired and not 0 < len(data) <= 50000:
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


def pinned(current):
    release_order(current['release'])
    if not re.fullmatch('[0-9a-f]{40}', current['commit']) or current['repository'] != 'https://github.com/' + REPO:
        raise ValueError('Unexpected pinned commit or repository')
    if (SOURCE/'LICENSE').read_bytes() != (ASSETS/'eggrolls-LICENSE.txt').read_bytes():
        raise ValueError('Packaged upstream license differs')
    db = ASSETS/'vocabulary.db'
    old = rows(db)
    archive = read_archive(SOURCE/'retired.json')
    validate(old)
    validate(archive, retired=True)
    if old.keys() & archive.keys() or archive != rows(db, 'retired_words'):
        raise ValueError('Invalid, overlapping or incomplete packaged archive')
    meta = json.loads((ASSETS/'deck-provenance.json').read_text(encoding='utf-8'))
    with closing(sqlite3.connect(db.resolve().as_uri() + '?mode=ro&immutable=1', uri=True)) as conn:
        embedded = json.loads(conn.execute("SELECT value FROM meta WHERE key='provenance'").fetchone()[0])
    if meta != embedded or any(meta.get(k) != v for k, v in current.items()):
        raise ValueError('Source, packaged and embedded provenance disagree')
    if meta['source_sha256'] != hashlib.sha256((SOURCE/'notes.csv').read_bytes()).hexdigest():
        raise ValueError('Pinned TSV SHA256 mismatch')
    if meta['retired_total'] != len(archive) or meta['retired_sha256'] != archive_digest(SOURCE/'retired.json'):
        raise ValueError('Pinned archive count or SHA256 mismatch')
    return old, archive, meta


def next_archive(old, archive, active_ids):
    return {key: card for key, card in sorted({**archive, **old}.items()) if key not in active_ids}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--commit', help='Require this exact 40-character upstream release commit.')
    parser.add_argument('--release', help='Official release tag. Default is the latest stable release.')
    parser.add_argument('--report', type=Path, help='Write the full JSON diff outside the source files')
    parser.add_argument('--offline', action='store_true', help='Reproduce the pinned database with no network')
    parser.add_argument('--apply', metavar='SHA256', help='Apply only a reviewed commit with this raw TSV digest')
    parser.add_argument('--allow-retirements', type=int, metavar='COUNT',
                        help='With --apply only, authorize exactly this many reviewed IDs to leave the active deck')
    args = parser.parse_args()
    if args.apply and (not args.commit or args.offline):
        parser.error('--apply requires --commit and online verification')
    if args.offline and (args.commit or args.release):
        parser.error('--offline uses the currently pinned revision')
    if args.allow_retirements is not None and (not args.apply or args.allow_retirements <= 0):
        parser.error('--allow-retirements requires --apply and a positive count')
    if args.commit and not re.fullmatch('[0-9a-f]{40}', args.commit):
        parser.error('Use the exact upstream commit SHA')
    current = json.loads((SOURCE/'source.json').read_text(encoding='utf-8'))
    old, archive, original = pinned(current)
    if args.apply and old != {key: dict(zip(FIELDS, card)) for key, *card in deck_rows(SOURCE/'notes.csv')}:
        raise ValueError('The existing rows cannot be archived safely. Check --offline first.')
    url = 'https://api.github.com/repos/' + REPO
    if args.offline:
        tag = current['release']
        sha = current['commit']
        notes = (SOURCE/'notes.csv').read_bytes()
    else:
        tag, sha = resolve_release(url, args.release, args.commit)
        if args.apply and release_order(tag) <= release_order(current['release']):
            raise ValueError('Only a newer official release can replace the pinned deck')
        raw = 'https://raw.githubusercontent.com/' + REPO + '/' + sha
        if fetch(raw + '/LICENSE', 1024 * 1024) != (SOURCE/'LICENSE').read_bytes():
            raise ValueError('Upstream license changed. Review before importing.')
        notes = fetch(raw + '/deck-source/notes.csv', 32 * 1024 * 1024)
    digest = hashlib.sha256(notes).hexdigest()
    print('Current', current['commit'], 'Candidate', tag, sha, 'SHA256', digest, sep='\n')
    if sha == current['commit'] and digest != original['source_sha256']:
        raise ValueError('Source differs from the same pinned commit')
    if args.apply and args.apply != digest:
        raise ValueError('Source digest differs from the reviewed file')
    with tempfile.TemporaryDirectory(prefix='cijian-deck-') as tmp:
        tmp = Path(tmp)
        (tmp/'notes.csv').write_bytes(notes)
        (tmp/'LICENSE').write_bytes((SOURCE/'LICENSE').read_bytes())
        (tmp/'source.json').write_bytes((json.dumps(dict(current, commit=sha, release=tag), ensure_ascii=False, indent=2)+'\n').encode('utf-8'))
        if args.offline:
            expected = archive
            (tmp/'retired.json').write_bytes((SOURCE/'retired.json').read_bytes())
        else:
            expected = next_archive(old, archive, {row[0] for row in deck_rows(tmp/'notes.csv')})
            (tmp/'retired.json').write_bytes((json.dumps(expected, ensure_ascii=False, indent=2)+'\n').encode('utf-8'))
        meta = convert(tmp/'notes.csv', tmp/'vocabulary.db')
        new = rows(tmp/'vocabulary.db')
        validate(new)
        if set(meta['counts']) != {'N1','N2','N3','N4','N5'}:
            raise ValueError('Expected all five JLPT levels')
        if (expected != rows(tmp/'vocabulary.db', 'retired_words') or expected.keys() & new.keys()
                or (old.keys() | archive.keys()) - new.keys() != expected.keys()):
            raise ValueError('Staged archive is inconsistent with the previous and active decks')
        report = dict(compare(old, new), release=tag, commit=sha, source_sha256=digest,
                      counts=meta['counts'], retired_total=len(expected), reactivated=sorted(archive.keys() & new.keys()))
        print('Added',len(report['added']),'Removed',len(report['removed']),'Changed',report['changed'])
        print('Changed fields',report['changed_fields'])
        if args.report:
            with args.report.open('x',encoding='utf-8') as report_file:
                json.dump(report,report_file,ensure_ascii=False,indent=2)
        if args.offline:
            if old != new or meta != original:
                raise ValueError('Pinned source, provenance and packaged rows disagree')
            print('Verified offline:', len(new), 'active and', len(expected), 'archived')
        if args.apply:
            if len(report['removed']) != (args.allow_retirements or 0):
                raise ValueError('Review removed IDs first, then authorize the exact --allow-retirements COUNT.')
            for dest in (SOURCE/'notes.csv', SOURCE/'source.json', SOURCE/'retired.json', ASSETS/'vocabulary.db',
                         ASSETS/'eggrolls-LICENSE.txt', ASSETS/'deck-provenance.json'):
                staged = dest.with_suffix(dest.suffix+'.staged')
                with staged.open('xb') as out:
                    out.write((tmp/dest.name).read_bytes())
                staged.replace(dest)
            print('Local files updated. Run --offline, review the diff and test an upgrade before release.')


if __name__ == '__main__':
    main()

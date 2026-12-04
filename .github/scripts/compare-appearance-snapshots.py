#!/usr/bin/env python3
"""Compare every emulator image; missing output and any changed pixel fail."""
import argparse
from pathlib import Path
import sys
from PIL import Image, ImageChops


def compare(before, after, output):
    output.mkdir(parents=True, exist_ok=True)
    names_before = {p.name for p in before.glob('*.png')}
    names_after = {p.name for p in after.glob('*.png')}
    rows = []
    failures = 0
    if not names_before or not names_after:
        raise ValueError('Both APKs must produce screenshots')
    for name in sorted(names_before | names_after):
        if name not in names_before or name not in names_after:
            rows.append((name, 'missing', ''))
            failures += 1
            continue
        with Image.open(before / name) as source, Image.open(after / name) as target:
            source = source.convert('RGBA')
            target = target.convert('RGBA')
            if source.size != target.size:
                rows.append((name, 'different size', f'{source.size} -> {target.size}'))
                failures += 1
                continue
            # RGB conversion is insufficient: an alpha-only change is visible
            # over the actual screen background too.
            delta = ImageChops.difference(source, target)
            changed = any(band.getbbox() is not None for band in delta.split())
            if changed:
                delta.save(output / name)
                failures += 1
            rows.append((name, 'changed' if changed else 'identical', ''))
    (output / 'comparison.tsv').write_text(
        'Image\tResult\tDetails\n' + ''.join('\t'.join(row) + '\n' for row in rows)
    )
    return len(rows), failures


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('before', type=Path)
    parser.add_argument('after', type=Path)
    parser.add_argument('output', type=Path)
    args = parser.parse_args()
    count, failures = compare(args.before, args.after, args.output)
    print(f'{count} screenshots compared; {failures} differences or missing images.')
    return int(failures > 0)


if __name__ == '__main__':
    sys.exit(main())

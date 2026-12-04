#!/usr/bin/env python3
"""Verify that moving layout attributes into styles preserves the exact XML contract.

This supplements rendered checks. It cannot certify Android style precedence or
runtime-created controls. The baseline records the pre-extraction layouts;
changes to an approved visual contract require an explicit baseline update.
"""
import argparse
import json
from pathlib import Path
import sys
import xml.etree.ElementTree as ET

ANDROID = 'http://schemas.android.com/apk/res/android'
APP = 'http://schemas.android.com/apk/res-auto'
PREFIX = '@style/Widget.App.Preserved.'


def named_resources(path, kind):
    found = {}
    for item in ET.parse(path).getroot().findall(kind):
        name = item.attrib['name']
        if name in found:
            raise ValueError(f'{path}: duplicate {kind} {name}')
        found[name] = item
    return found


def expand_layout(element, styles, dimensions, palette_aliases=None):
    attributes = dict(element.attrib)
    reference = attributes.get('style', '')
    if reference.startswith(PREFIX):
        style = styles[reference[len('@style/'):]]
        del attributes['style']
        parent = style.attrib.get('parent', '')
        if parent:
            attributes['style'] = '@style/' + parent
        for item in style:
            key = item.attrib['name']
            namespace = ANDROID if key.startswith('android:') else APP
            key = '{' + namespace + '}' + key.removeprefix('android:')
            if key in attributes:
                raise ValueError(f'{reference}: local appearance override remains: {key}')
            value = item.text
            if value and value.startswith('?attr/') and palette_aliases:
                value = palette_aliases.get(value[len('?attr/'):], value)
            if value and value.startswith('@dimen/preserved_'):
                value = dimensions[value.split('/')[1]].text
            attributes[key] = value
    return element.tag, attributes, [expand_layout(child, styles, dimensions, palette_aliases) for child in element]


def verify(root):
    styles = named_resources(root / 'app/src/main/res/values/themes.xml', 'style')
    dimensions = named_resources(root / 'app/src/main/res/values/dimens.xml', 'dimen')
    baseline = json.loads((root / '.github/appearance/layout-baseline.json').read_text())
    catalog = json.loads((root / '.github/appearance/extraction-catalog.json').read_text())
    problems = []
    for layer in ['Base.Theme.App', 'ThemeOverlay.Phosphor.Base']:
        items = {item.attrib['name']: item.text for item in styles[layer]}
        for role, value in catalog.get('palette_aliases', {}).items():
            if items.get(role) != value:
                problems.append(f'{layer}: palette role {role} changed its original color target')
    kinds = {}
    for path, original in baseline.items():
        try:
            old = expand_layout(ET.fromstring(original), styles, dimensions, catalog.get('palette_aliases'))
            new = expand_layout(ET.parse(root / path).getroot(), styles, dimensions, catalog.get('palette_aliases'))
            if old != new:
                problems.append(f'{path}: attributes, element order, or hierarchy changed')
        except (ET.ParseError, KeyError, ValueError, OSError) as error:
            problems.append(f'{path}: {error}')
    for path, uses in catalog['files'].items():
        for use in uses:
            kind = use['tag']
            previous = kinds.setdefault(use['style'], kind)
            if previous != kind:
                problems.append(f"{use['style']}: shared by different element kinds")
    for name, definition in catalog['dimensions'].items():
        if name not in dimensions or dimensions[name].text != definition['value']:
            problems.append(f'{name}: numeric value or unit changed')
    return len(baseline), problems


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--root', type=Path, default=Path(__file__).resolve().parents[2])
    args = parser.parse_args()
    count, problems = verify(args.root)
    for problem in problems:
        print(problem, file=sys.stderr)
    if problems:
        return 1
    print(f'Preserved {count} layouts: exact attributes, values, units, style parents, IDs, order, and hierarchy.')
    print('Rendered before/after checks are required separately.')
    return 0


if __name__ == '__main__':
    sys.exit(main())

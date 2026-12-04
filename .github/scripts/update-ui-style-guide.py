#!/usr/bin/env python3
"""Maintain the resource index inside the single existing appearance guide."""
import argparse
from pathlib import Path
import sys
import xml.etree.ElementTree as ET

ROOT=Path(__file__).resolve().parents[2]
MARKER='## Complete Resource Index'
def cell(value):
    return str(value).replace('|','&#124;').replace('\n',' ')
def quoted(value):
    return chr(96)+cell(value)+chr(96)
def resource_index(root):
    styles=[]; values=[]; attributes=[]
    for path in sorted((root/'app/src/main/res').glob('values*/*.xml')):
        origin=str(path.relative_to(root))
        for node in ET.parse(path).getroot():
            name=node.attrib.get('name','')
            if not name: continue
            if node.tag=='style':
                items='; '.join(item.attrib['name']+' = '+(item.text or '') for item in node)
                styles.append((name,origin,node.attrib.get('parent','(implicit)'),items))
            elif node.tag in ('dimen','color','integer','bool','fraction') or (
                node.tag=='item' and node.attrib.get('type') in ('dimen','color','integer','bool','fraction','float')):
                values.append((name,origin,node.attrib.get('type',node.tag),(node.text or '').strip()))
            elif node.tag=='attr':
                definition=node.attrib.get('format','') or '; '.join(
                    item.attrib.get('name','')+' = '+item.attrib.get('value','') for item in node
                ) or 'framework attribute'
                attributes.append((name,origin,definition))
            elif node.tag=='declare-styleable':
                for item in node:
                    if item.tag!='attr': continue
                    definition=item.attrib.get('format','') or '; '.join(
                        child.attrib.get('name','')+' = '+child.attrib.get('value','') for child in item
                    ) or 'existing attribute reference'
                    attributes.append((name+'.'+item.attrib['name'],origin,definition))
    text='''## Complete Resource Index

This generated index is part of this document. Run
python3 .github/scripts/update-ui-style-guide.py after changing a shared
resource. The build rejects a stale index. API-qualified definitions remain
qualified; their exact existing values are listed separately.

Read the component guidance above before adding an element. Choose the existing
component family, theme role and named dimension. Preserve current variants;
never make different approved numbers equal. New palettes must define the
complete theme-role contract. The intended eight themes and later glows,
textures and a theme editor are separate work.

Shared drawables and color state lists are stylesheet assets. Vector path data
describes artwork; layout constraints describe structure. Dynamic geometry,
gesture calculations and user-selected signature fonts remain behavior or user
settings. They are not fixed appearance defaults.

The build requires Python 3. The guard has no per-line suppression list.
Owner-frozen chat input, keyboard, speech and AMOLED code is recorded separately
and must remain unchanged during this extraction, including the existing crash
screen that uses AMOLED resources. Future work explicitly authorized to change
one of those areas must update its preservation record with its own validation.

The checksum and original-layout fixtures record this migration's preservation
contract. An authorized future behavior or appearance change must update the
affected contract deliberately. Keep the build guard and documentation checks
enabled; do not add a suppression to work around them.

### Shared Styles

| Style | Definition | Exact Parent | Items |
|---|---|---|---|
'''
    for name,origin,parent,items in sorted(styles):
        text+='| '+quoted(name)+' | '+quoted(origin)+' | '+quoted(parent)+' | '+cell(items)+' |\n'
    text+='\n### Named Values\n\n| Name | Definition | Kind | Exact Value |\n|---|---|---|---|\n'
    for name,origin,kind,value in sorted(values):
        text+='| '+quoted(name)+' | '+quoted(origin)+' | '+kind+' | '+quoted(value)+' |\n'
    text+='\n### Theme and Component Attributes\n\n| Name | Definition | Format or Enum |\n|---|---|---|\n'
    for name,origin,definition in sorted(attributes):
        text+='| '+quoted(name)+' | '+quoted(origin)+' | '+quoted(definition)+' |\n'
    text+='\n### Color State Assets\n\n| Asset | Exact State Definition |\n|---|---|\n'
    for path in sorted((root/'app/src/main/res/color').glob('*.xml')):
        definition=ET.tostring(ET.parse(path).getroot(),encoding='unicode')
        text+='| '+quoted(str(path.relative_to(root)))+' | '+cell(definition)+' |\n'
    text+='\nPixels remain pixels. Truncating dp conversions still truncate; rounded conversions still round. The drawer keeps its original system-default font. Future themes must be verified across all component families.\n'
    return text
def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--root',type=Path,default=ROOT)
    parser.add_argument('--check',action='store_true')
    args=parser.parse_args()
    guide=args.root/'ui-style-guide.md'
    current=guide.read_text()
    if MARKER not in current:
        print('The appearance guide resource index is missing.',file=sys.stderr)
        return 1
    desired=current[:current.index(MARKER)]+resource_index(args.root)
    if args.check:
        if current!=desired:
            print('ui-style-guide.md is stale. Run python3 .github/scripts/update-ui-style-guide.py.',file=sys.stderr)
            return 1
        print('The single appearance guide records every shared style and named appearance resource.')
    else:
        guide.write_text(desired)
    return 0
if __name__=='__main__': sys.exit(main())

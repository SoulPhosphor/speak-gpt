#!/usr/bin/env python3
"""Reject direct appearance defaults in the editable app UI.

Owner-frozen chat input, keyboard, speech and AMOLED code is checked separately
for preservation. Document export is not an Android screen.
"""
import argparse
from pathlib import Path
import re
import sys
import xml.etree.ElementTree as ET
from ui_appearance_source import code, mask, end_balanced
import hashlib
import json
import subprocess

ROOT = Path(__file__).resolve().parents[2]
# Owner hard limits: the chat message box, keyboard behavior and speech engine
# code stay unchanged. Voice and speech settings screens are ordinary screens.
FROZEN_NAME = re.compile(r'keyboard|composer', re.I)
FROZEN_EXACT = {'WindowInsetsUtil.kt', 'CrashHandler.kt', 'activity_crash.xml',
                'bg_input_surface.xml', 'bg_chat_composer_includes_action.xml'}
FROZEN_DIRECTORIES = re.compile(r'/(?:stt|tts|conversation/voice|preferences/tts|cpp)/')
# The message box inside the chat screen layout, and its controls.
FROZEN_LAYOUT_PARTS = {'activity_chat.xml': ('keyboard_input', 'include_strip')}
# The chat screen's functions that style the message box's microphone and send buttons.
FROZEN_FUNCTIONS = {'ChatActivity.kt': ('micIdle', 'micRecording', 'micTranscribing',
                                        'micReadbackStop', 'micHandsFreeActive')}
ANDROID_ID = '{http://schemas.android.com/apk/res/android}id'
VISUAL = re.compile(r'background.*|foreground.*|.*Tint.*|textColor.*|textSize|fontFamily|typeface|textStyle|letterSpacing|lineSpacing.*|padding.*|layout_margin.*|elevation|minWidth|minHeight|maxWidth|maxHeight|drawablePadding|gravity|alpha|rotation|scale[XY]|translation[XY]|stroke.*|corner.*|radius|fontFeatureSettings|includeFontPadding|width|height|cardElevation|indicatorColor|trackColor|trackThickness|boxStrokeColor|boxBackgroundColor|iconPadding|iconSize|blurOverlayColor')
NUMBER = re.compile(r'-?\d+(?:\.\d+)?[fF]?')
SINK = re.compile(r'\b(setPadding|setPaddingRelative|setMargins|LayoutParams|setTextSize|setStroke|setStrokeWidth|setCornerRadius|setElevation|setAlpha|setMinWidth|setMaxWidth|setMinHeight|setMaxHeight|setWidth|setHeight|setBackgroundColor|setTextColor|setColor|drawColor|ColorDrawable|setShadowLayer|setLineSpacing|setLetterSpacing)\s*\(')
SCALAR = re.compile(r'\b(alpha|scaleX|scaleY|elevation|cardElevation|strokeWidth|cornerRadius|textSize|minimumWidth|minimumHeight|minWidth|maxWidth|minHeight|maxHeight|width|height|radius|letterSpacing|textScaleX|dividerHeight)\s*=\s*(-?\d+(?:\.\d+)?[fF]?)(?![\w.])')
ENUM = re.compile(r'\b(?:gravity|orientation|shape)\s*=\s*(?:(?:android\.view\.)?Gravity\.|LinearLayout\.(?:HORIZONTAL|VERTICAL)|GradientDrawable\.)')

def frozen(path):
    return (path.name in FROZEN_EXACT or bool(FROZEN_NAME.search(path.name)) or
            bool(FROZEN_DIRECTORIES.search(str(path))))


def frozen_functions(path, text):
    spans = []
    for name in FROZEN_FUNCTIONS.get(path.name, ()):
        for match in re.finditer(r'\bfun\s+%s\s*\([^{}]*\{' % re.escape(name), text):
            spans.append((match.start(), end_balanced(text, match.end(), '{', '}')))
    return spans


def frozen_layout_elements(path, root):
    """Elements of an owner-frozen part of a layout, keyed by its identity."""
    parts = {}
    for element in root.iter():
        identity = element.attrib.get(ANDROID_ID, '').split('/')[-1]
        if identity in FROZEN_LAYOUT_PARTS.get(path.name, ()):
            parts[identity] = element
    return parts


def frozen_parts(source):
    text = mask(source)
    spans = []
    for match in re.finditer(r'\bif\s*\(', text):
        end = end_balanced(text, match.end())
        if 'amoled' not in source[match.end():end].lower(): continue
        begin = end
        while begin < len(text) and text[begin].isspace(): begin += 1
        if begin < len(text) and text[begin] == '{':
            spans.append((match.start(), end_balanced(text, begin+1, '{', '}')))
    for match in re.finditer(r'\bfun\s+\w*amoled\w*[^{}]*\{', text, re.I):
        spans.append((match.start(), end_balanced(text, match.end(), '{', '}')))
    for match in re.finditer(r'\blegacyAmoledTint\s*\(', text):
        spans.append((match.start(), end_balanced(text, match.end())))
    return [source[a:b] for a,b in sorted(set(spans))]

def frozen_state(root):
    files, branches, resources = {}, {}, {}
    base = root / 'app/src/main'
    for path in sorted(base.rglob('*')):
        if not path.is_file() or path.suffix not in ('.kt','.java','.cpp','.h','.xml','.cmake'):
            continue
        relative = str(path.relative_to(root))
        source = path.read_text()
        if frozen(path):
            files[relative] = hashlib.sha256(source.encode()).hexdigest()
        elif path.suffix == '.kt':
            parts = frozen_parts(source)
            parts += [source[a:b] for a, b in frozen_functions(path, mask(source))]
            if parts:
                branches[relative] = [hashlib.sha256(part.encode()).hexdigest() for part in parts]
        elif path.suffix == '.xml' and path.parent.name.startswith('values'):
            for node in ET.fromstring(source):
                name = node.attrib.get('name', '')
                if 'amoled' in name.lower() or 'composer' in name.lower():
                    resources[relative+':'+name] = ET.tostring(node, encoding='unicode').strip()
        elif path.suffix == '.xml' and path.name in FROZEN_LAYOUT_PARTS:
            for identity, element in frozen_layout_elements(path, ET.fromstring(source)).items():
                part = ET.tostring(element, encoding='unicode').strip()
                resources[relative+':'+identity] = hashlib.sha256(part.encode()).hexdigest()
    return dict(files=files, branches=branches, resources=resources)

def frozen_findings(root):
    path = root / '.github/appearance/frozen-scope.json'
    if not path.exists():
        return ['The owner-frozen appearance preservation record is missing.']
    expected = json.loads(path.read_text())
    actual = frozen_state(root)
    result = []
    for category in ('files','branches','resources'):
        for name in sorted(set(expected[category]) | set(actual[category])):
            if expected[category].get(name) != actual[category].get(name):
                result.append(name+': owner-frozen code or appearance changed')
    return result

def ui_source(source):
    return bool(re.search(r'^import (?:android\.(?:view|widget)|androidx\.\w+(?:\.\w+)*\.widget|com\.google\.android\.material\.)', source, re.M))

def editable_code(source, path=None):
    text = code(source)
    if path is not None:
        blanked = list(text)
        for start, end in frozen_functions(path, mask(source)):
            for index in range(start, end):
                if blanked[index] != '\n': blanked[index] = ' '
        text = ''.join(blanked)
    # These calls exist solely to pass the legacy AMOLED tint to its helper.
    result = list(text)
    for match in re.finditer(r'\blegacyAmoledTint\s*\(', text):
        end = end_balanced(text, match.end())
        for index in range(match.start(), end):
            if result[index] != '\n': result[index] = ' '
    return ''.join(result)

def arguments(text, start):
    end = end_balanced(text, start) - 1
    depth = 0
    last = start
    result = []
    for index in range(start, end + 1):
        char = text[index]
        if char in '([{': depth += 1
        if char in ')]}': depth -= 1
        if (char == ',' and depth == 0) or index == end:
            a, b = last, index
            while a < b and text[a].isspace(): a += 1
            while b > a and text[b-1].isspace(): b -= 1
            result.append((a, b))
            last = index + 1
    return result

def kotlin_findings(source, path=None):
    text = editable_code(source, path)
    found = []
    rules = [
        (r'\b(?:android\.graphics\.)?Color\.(?:BLACK|WHITE|TRANSPARENT|RED|GREEN|BLUE|GRAY|LTGRAY|DKGRAY|YELLOW|CYAN|MAGENTA)\b', 'fixed color'),
        (r'\bR\.color\.\w+', 'fixed color resource; use a theme role'),
        (r'\bcolor\s*=\s*0x[0-9A-Fa-f]+', 'fixed color literal'),
        (r'\b(?:setTextColor|setBackgroundColor|setColor|drawColor|ColorDrawable)\s*\(\s*0x', 'fixed color literal'),
        (r'\b(?:dp|dpToPx|dip|pxToDp)\s*\(\s*-?\d', 'literal dimension'),
        (r'\bTypedValue\.applyDimension\s*\(\s*[^,]+,\s*-?\d', 'literal dimension'),
        (r'(?<![\w.])-?\d+(?:\.\d+)?f?\s*\*\s*(?:[\w.]+\.)?displayMetrics\.(?:density|scaledDensity)', 'literal density conversion'),
        (r'\bdisplayMetrics\.(?:density|scaledDensity|densityDpi)\b(?:\.toFloat\(\))?\s*\*\s*-?\d', 'literal density conversion'),
        (r'(?<![\w.])-?\d+(?:\.\d+)?f?\s*\*\s*(?:dp|density)\b(?!\s*\()', 'literal density conversion'),
        (r'(?<![\w.])(?:dp|density)\s*\*\s*-?\d', 'literal density conversion'),
        (r'\b(?:width|height)\s*=\s*[^\n;]*displayMetrics\.(?:width|height)Pixels[^\n;]*[/\*]\s*-?\d', 'literal window-size proportion'),
        (ENUM.pattern, 'fixed appearance enum'),
        (r'\bsetTypeface\s*\([^,\n]+,\s*(?:android\.graphics\.)?Typeface\.(?:BOLD|NORMAL|ITALIC|BOLD_ITALIC)\b', 'fixed font weight'),
    ]
    for pattern, reason in rules:
        for match in re.finditer(pattern, text):
            found.append((match.start(), match.end(), reason))
    for match in re.finditer(r'\b(?:android\.graphics\.)?Color\.(rgb|argb|parseColor)\s*\(', text):
        args = arguments(text, match.end())
        if args and (all(NUMBER.fullmatch(text[a:b]) for a,b in args) or (
            match.group(1) == 'parseColor' and source[match.end():].lstrip().startswith('"')
        )):
            found.append((match.start(), match.end(), 'fixed color construction'))
    for match in SCALAR.finditer(text):
        # Zero-initialized measurement caches are behavior, not chosen sizes.
        if (re.search(r'\b(?:val|var)\s+$', text[:match.start()]) and
                float(match.group(2).rstrip('fF')) == 0):
            continue
        found.append((match.start(), match.end(), 'literal appearance property'))
    for match in SINK.finditer(text):
        args = arguments(text, match.end())
        for index, (a, b) in enumerate(args):
            # Android's two-argument text-size API also takes a unit enum.
            if match.group(1) == 'setTextSize' and len(args) == 2 and index == 0:
                continue
            if NUMBER.fullmatch(text[a:b]):
                found.append((a, b, 'literal layout dimension or weight'))
    return sorted(set(found))


def layout_findings(source, path=None):
    root = ET.fromstring(source)
    result = []
    skipped = set()
    if path is not None:
        for element in frozen_layout_elements(path, root).values():
            skipped.update(id(node) for node in element.iter())
    for element in root.iter():
        if id(element) in skipped: continue
        for key, value in element.attrib.items():
            local = key.split('}')[-1]
            if VISUAL.fullmatch(local) or (
                local in ('layout_width', 'layout_height') and re.match(r'-?\d', value)
            ):
                identity = element.attrib.get('{http://schemas.android.com/apk/res/android}id', element.tag)
                result.append(f'{identity}: {local}={value}')
    return result

def check(root=ROOT):
    problems = frozen_findings(root)
    for path in sorted((root / 'app/src/main/res').glob('layout*/*.xml')):
        if frozen(path): continue
        try:
            for problem in layout_findings(path.read_text(), path):
                problems.append(f'{path.relative_to(root)}: {problem}')
        except ET.ParseError as error:
            problems.append(f'{path.relative_to(root)}: {error}')
    for path in sorted((root / 'app/src/main').rglob('*.kt')):
        if frozen(path): continue
        source = path.read_text()
        if not ui_source(source): continue
        for start, _, reason in kotlin_findings(source, path):
            line = source.count('\n', 0, start) + 1
            problems.append(f'{path.relative_to(root)}:{line}: {reason}')
    return problems

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--root', type=Path, default=ROOT)
    args = parser.parse_args()
    problems = check(args.root)
    for problem in problems: print(problem, file=sys.stderr)
    if problems:
        print(f'{len(problems)} direct appearance settings remain.', file=sys.stderr)
        return 1
    subprocess.run([sys.executable, str(args.root / '.github/scripts/update-ui-style-guide.py'),
                    '--root', str(args.root), '--check'], check=True)
    print('No direct appearance settings in the editable app UI. No per-line exceptions.')
    return 0

if __name__ == '__main__':
    sys.exit(main())

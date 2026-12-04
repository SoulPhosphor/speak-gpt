#!/usr/bin/env python3
"""Finish the recorded appearance extraction, without normalizing values."""
from appearance_migration_common import *
import importlib.util
import xml.etree.ElementTree as ET
from xml.sax.saxutils import escape

spec = importlib.util.spec_from_file_location('ui_guard', ROOT/'.github/scripts/check-ui-styles.py')
guard = importlib.util.module_from_spec(spec)
spec.loader.exec_module(guard)
stage_path = ROOT/'.github/appearance/runtime-extra-extraction.json'
if stage_path.exists():
    print('This appearance checkpoint is already saved.')
    raise SystemExit(0)

records, dimensions, numeric, aliases, colors = [], {}, {}, {}, {}
gravity = {'NO_GRAVITY':0,'AXIS_SPECIFIED':1,'TOP':48,'BOTTOM':80,'LEFT':3,'RIGHT':5,
           'CENTER_VERTICAL':16,'FILL_VERTICAL':112,'CENTER_HORIZONTAL':1,
           'FILL_HORIZONTAL':7,'CENTER':17,'FILL':119,'START':8388611,'END':8388613}
for path in sorted((ROOT/'app/src/main').rglob('*.kt')):
    if guard.frozen(path): continue
    source = path.read_text()
    if not guard.ui_source(source): continue
    text = guard.editable_code(source)
    file = path.stem
    if file.endswith('Activity') or re.search(r'class\s+'+re.escape(file)+r'\b[^{]{0,500}:\s*FragmentActivity',source):
        context = 'this@'+file
    elif re.search(r':\s*(?:BottomSheetDialogFragment|DialogFragment|Fragment)\s*\(',source) or file.endswith(('Fragment','Sheet')):
        context = 'requireContext()'
    elif re.search(r'\bactivity\s*:\s*(?:android\.app\.)?Activity\b',source): context = 'activity'
    elif file == 'AppDropdown': context = 'context'
    elif file == 'ChatDrawerController': context = 'activity'
    elif file in ('PromptVariantEditor','DedicatedModelRows'): context = 'activity'
    elif re.search(r'\b(?:val|var)\s+context\s*:\s*Context\b',source) or re.search(r'\bcontext\s*:\s*Context', source):
        context = 'context'
    elif re.search(r'\b(?:val|var)\s+mContext\s*:',source):
        context = 'mContext'
    else:
        context = None
    changes = []
    ordinal = [0]
    def add(a,b,value,kind='dimension',unit='px'):
        if any(a<old_b and b>old_a for old_a,old_b,_ in changes): return
        if context is None:
            raise ValueError(f'{path}: appearance needs its existing themed context: {source[a:b]}')
        ordinal[0] += 1
        suffix = str(ordinal[0])
        value = value.removesuffix('f').removesuffix('F')
        if kind in ('dimension','pixels','logical'):
            name='preserved_runtime_'+snake(file)+'_appearance_'+suffix
            dimensions[name]=value+unit
            method={'dimension':'dimension','pixels':'pixels','logical':'logicalDimension'}[kind]
            replacement=f'UiAppearance.{method}({context}.resources, R.dimen.{name})'
        else:
            role='app'+file+'PreservedAppearance'+suffix
            numeric[role]=dict(kind=kind,value=value)
            method='opacity' if kind=='float' else 'integer'
            replacement=f'UiAppearance.{method}({context}, R.attr.{role})'
        changes.append((a,b,replacement))
    for match in guard.SINK.finditer(text):
        for index,(a,b) in enumerate(guard.arguments(text,match.end())):
            if guard.NUMBER.fullmatch(text[a:b]):
                add(a,b,text[a:b], 'float' if match.group(1)=='LayoutParams' and index>=2 else 'pixels')
    for match in guard.SCALAR.finditer(text):
        key=match.group(1); a,b=match.span(2)
        if key in ('alpha','scaleX','scaleY'):
            add(a,b,match.group(2),'float')
        elif key in ('minimumWidth','minimumHeight','dividerHeight'):
            add(a,b,match.group(2),'pixels')
        elif key=='textSize':
            add(a,b,match.group(2),'logical','sp')
        else:
            add(a,b,match.group(2),'dimension')
    # Keep the condition intact; only the two existing rendered values move.
    for match in re.finditer(r'\b(?:scaleX|scaleY|rotation)\s*=\s*if\s*\([^\n]*?\)\s*(-?\d+(?:\.\d+)?f?)\s*else\s*(-?\d+(?:\.\d+)?f?)',text):
        for group in (1,2):
            a,b=match.span(group); add(a,b,match.group(group),'float')
    for match in re.finditer(r'\b(?:scaleX|scaleY|rotation)\s*=\s*(-?\d+(?:\.\d+)?f?)(?![\w.])',text):
        a,b=match.span(1); add(a,b,match.group(1),'float')
    for match in guard.ENUM.finditer(text):
        start=match.start()
        equal=text.index('=',start,match.end())
        a=equal+1
        while text[a].isspace(): a+=1
        enum=re.match(r'(?:(?:android\.view\.)?Gravity\.\w+(?:\s+or\s+(?:android\.view\.)?Gravity\.\w+)*|LinearLayout\.(?:HORIZONTAL|VERTICAL)|GradientDrawable\.RECTANGLE)',text[a:])
        if not enum: continue
        expression=enum.group()
        if 'Gravity.' in expression:
            value=0
            for name in re.findall(r'Gravity\.(\w+)',expression): value |= gravity[name]
        elif expression.endswith('VERTICAL'): value=1
        else: value=0
        add(a,a+len(expression),str(value),'integer')
    if file=='ConversationPreviewSheet':
        for match in re.finditer(r'(?<=heightPixels \* )0\.92f',text):
            add(match.start(),match.end(),'0.92','float')
    if file=='FramingView':
        fixed='0x99000000.toInt()'
        start=text.find(fixed)
        if start>=0:
            role='appCropScrimColor'
            aliases[role]='@color/preserved_crop_scrim'
            colors['preserved_crop_scrim']='#99000000'
            changes.append((start,start+len(fixed),f'UiAppearance.color(context, R.attr.{role})'))
        for expression,role,value in [
            ('min(w, h) * 0.82f','appCropWindowFraction','0.82'),
            ('cropSize * 0.12f','appCropCornerGuideFraction','0.12')]:
            start=text.find(expression)
            if start>=0:
                original=value+'f'
                a=start+len(expression)-len(original)
                numeric[role]=dict(kind='float',value=value)
                changes.append((a,a+len(original),f'UiAppearance.opacity(context, R.attr.{role})'))
    if changes: write_stage(path,source,changes,records)
add_dimensions(dimensions)
add_roles(aliases,numeric)
if colors:
    p=ROOT/'app/src/main/res/values/colors.xml'
    p.write_text(p.read_text().replace('</resources>','\n'+''.join('    <color name="'+name+'">'+value+'</color>\n' for name,value in colors.items())+'</resources>'))
stage_path.write_text(json.dumps(dict(files=records,dimensions=dimensions,numeric_attributes=numeric,palette_aliases=aliases,colors=colors),indent=2)+'\n')

# Lift the final layout appearance attributes using the same element kind and
# full original style. Existing styles keep their exact parents and items.
catalog_path=ROOT/'.github/appearance/extraction-catalog.json'
baseline_path=ROOT/'.github/appearance/layout-baseline.json'
catalog=json.loads(catalog_path.read_text())
baseline=json.loads(baseline_path.read_text())
themes_path=ROOT/'app/src/main/res/values/themes.xml'
themes=themes_path.read_text()
style_nodes={e.attrib['name']:e for e in ET.fromstring(themes).findall('style')}
new_styles=[]
new_dims={}
prefix='{http://schemas.android.com/apk/res/android}'
style_count=[0]
for path in sorted((ROOT/'app/src/main/res').glob('layout*/*.xml')):
    if guard.frozen(path): continue
    source=path.read_text()
    if not guard.layout_findings(source): continue
    relative=str(path.relative_to(ROOT))
    baseline.setdefault(relative,subprocess.check_output(['git','show','e0f673f5:'+relative],text=True))
    ordinal=[0]
    def lift(match):
        tag=match.group(1)
        block=match.group()
        ordinal[0]+=1
        attrs=list(re.finditer(r'([\w:]+)\s*=\s*"([^"]*)"',block))
        visual=[a for a in attrs if guard.VISUAL.fullmatch(a.group(1).split(':')[-1]) or (
            a.group(1) in ('android:layout_width','android:layout_height') and re.match(r'-?\d',a.group(2))
        )]
        if not visual: return block
        old_style=next((a.group(2) for a in attrs if a.group(1)=='style'),'')
        identity=next((a.group(2).split('/')[-1] for a in attrs if a.group(1)=='android:id'),str(ordinal[0]))
        name='Widget.App.Preserved.'+tag.split('.')[-1]+'.'+pascal(path.stem)+'_'+pascal(identity)+'_Appearance'
        assert name not in style_nodes
        items=[]; definition={}
        if old_style.startswith('@style/Widget.App.Preserved.'):
            old=old_style.split('/',1)[1]
            node=style_nodes[old]
            parent=node.attrib.get('parent','')
            items=[(x.attrib['name'],x.text or '') for x in node]
            definition=dict(catalog['styles'][old])
        else:
            assert not old_style.startswith('?'),(path,old_style)
            parent=old_style.removeprefix('@style/')
        existing=dict(items)
        values={}
        for attr in visual:
            key,value=attr.group(1),attr.group(2)
            values[key]=value
            assert key not in existing,(path,key)
            item_key=key if key.startswith('android:') else key.removeprefix('app:')
            if re.fullmatch(r'-?\d+(?:\.\d+)?(?:dp|sp|px)',value):
                dim='preserved_'+snake(tag)+'_'+snake(key.split(':')[-1])+'_'+value.replace('-','minus_').replace('.','p')
                if dim in catalog['dimensions']:
                    assert catalog['dimensions'][dim]['value']==value
                    catalog['dimensions'][dim]['styles'].append(name)
                else:
                    new_dims[dim]=value
                    catalog['dimensions'][dim]=dict(value=value,styles=[name])
                value='@dimen/'+dim
            items.append((item_key,value))
        for attr in sorted(visual,key=lambda a:a.start(),reverse=True):
            block=block[:attr.start()]+block[attr.end():]
        if old_style:
            block=re.sub(r'\bstyle\s*=\s*"[^"]*"', 'style="@style/'+name+'"',block,count=1)
        else:
            block=block.replace('<'+tag,'<'+tag+'\n        style="@style/'+name+'"',1)
        definition.update(parent=parent,items=[list(x) for x in items],uses=[relative+':'+identity])
        catalog['styles'][name]=definition
        uses=catalog['files'].setdefault(relative,[])
        previous=next((u for u in uses if u['identity']==identity),None)
        if previous:
            values={**previous['values'],**values}
            previous.update(style=name,values=values)
        else:
            uses.append(dict(tag=tag,identity=identity,style=name,parent=old_style,values=values))
        new_styles.append('    <style name="'+name+'" parent="'+parent+'">\n'+
            ''.join('        <item name="'+k+'">'+escape(v)+'</item>\n' for k,v in items)+'    </style>\n')
        style_count[0]+=1
        return block
    converted=re.sub(r'<(?![!?/])([\w.$]+)\b[^<>]*?/?>',lift,source)
    path.write_text(re.sub(r'(?m)^[ \t]+
if new_styles:
    themes=themes.replace('</resources>','\n    <!-- Final exact appearance variants. -->\n'+''.join(new_styles)+'</resources>')
themes_path.write_text(themes)
add_dimensions(new_dims)
catalog_path.write_text(json.dumps(catalog,indent=2)+'\n')
baseline_path.write_text(json.dumps(baseline,indent=2)+'\n')
asset=ROOT/'app/src/androidTest/assets/appearance/layouts.txt'
asset.write_text('\n'.join(sorted(Path(p).stem for p in baseline))+'\n')

# Collect existing side styles in the owner's main stylesheet, unchanged.
for filename in ('experimental_setup_styles.xml','parallel_response_styles.xml'):
    path=ROOT/'app/src/main/res/values'/filename
    if not path.exists(): continue
    source=path.read_text()
    for kind,target in [('style',themes_path),('dimen',ROOT/'app/src/main/res/values/dimens.xml')]:
        values=re.findall(r'<'+kind+r'\b[^>]*>[\s\S]*?</'+kind+r'>',source)
        if values: target.write_text(target.read_text().replace('</resources>','\n    '+ '\n    '.join(values)+'\n</resources>'))
    path.unlink()

p=ROOT/'.github/scripts/verify-appearance-extraction.py'
source=p.read_text().replace("'runtime-state-extraction.json', 'runtime-geometry-extraction.json']:",
    "'runtime-state-extraction.json', 'runtime-geometry-extraction.json', 'runtime-extra-extraction.json']:")
p.write_text(source)
p=ROOT/'app/build.gradle'
source=p.read_text()
assert 'verifyUiStyles' not in source
source+='''

// Every APK build checks production UI source before resource compilation.
def verifyUiStyles = tasks.register('verifyUiStyles', Exec) {
    workingDir rootProject.projectDir
    commandLine 'python3', '.github/scripts/check-ui-styles.py'
}
tasks.matching { it.name == 'preBuild' }.configureEach {
    dependsOn verifyUiStyles
}
'''
p.write_text(source)

# One generated index in the existing appearance document.
guide_path=ROOT/'ui-style-guide.md'
guide=guide_path.read_text()
start=guide.index('### Extracted Styles and Consumers')
end=guide.index('## Rendered Preservation Checks',start)
guide=guide[:start]+'The complete style and named-value index appears at the end of this document.\n\n'+guide[end:]
start=guide.index('### Runtime Size Extraction')
guide=guide[:start]
guide+='''## Complete Resource Index

This is the single generated resource index. Every style is listed with its exact
parent and item values; every named dimension and color is listed unchanged.
Read the component guidance above before adding an element. Preserve existing
variants rather than making different current numbers equal.

Shared drawables and color state lists are stylesheet assets. Android vector
path data describes icon artwork, and layout constraints describe structure.
User-selected signature fonts and sizes remain user settings. Document-export
formatting belongs to the exported document, rather than the screen theme.

The build requires Python 3 and runs the UI appearance guard before preBuild.
The guard has no per-line suppression list. Owner-frozen chat input, keyboard,
speech and AMOLED files and branches are outside the editable migration scope.
The source preservation check and paired screenshots are separate checks.

### Shared Styles

| Style | Exact Parent | Items |
|---|---|---|
'''
def cell(value):
    return str(value).replace('|','&#124;').replace('\n',' ')
for node in sorted(ET.parse(themes_path).getroot().findall('style'),key=lambda e:e.attrib['name']):
    name=node.attrib['name']; parent=node.attrib.get('parent','(implicit)')
    items='; '.join(x.attrib['name']+' = '+(x.text or '') for x in node)
    guide+='| \x60'+cell(name)+'\x60 | \x60'+cell(parent)+'\x60 | '+cell(items)+' |\n'
for title,filename,kind in [
    ('Named Dimensions','dimens.xml','dimen'),('Named Colors','colors.xml','color'),
    ('Theme Roles','attrs.xml','attr')]:
    guide+='\n### '+title+'\n\n| Name | Exact Value or Format |\n|---|---|\n'
    for node in sorted(ET.parse(ROOT/'app/src/main/res/values'/filename).getroot().findall(kind),key=lambda e:e.attrib['name']):
        value=(node.text or '').strip() if kind!='attr' else node.attrib.get('format','defined by child enums')
        guide+='| \x60'+cell(node.attrib['name'])+'\x60 | \x60'+cell(value)+'\x60 |\n'
guide+='\nRuntime values preserve their original units, including raw pixels. Truncating dp conversions still truncate; rounded conversions still round. The drawer retains its original system-default font. A new palette must supply a complete set of theme roles and must be verified across all component families. Glows, textures and the future theme editor are separate work.\n'
guide_path.write_text(guide)
# Record frozen boundaries from the original main, not from migrated source.
import tempfile
with tempfile.TemporaryDirectory(prefix='appearance-frozen-') as temporary:
    base=Path(temporary)
    paths=subprocess.check_output(['git','ls-tree','-r','--name-only','e0f673f5','--','app/src/main'],text=True).splitlines()
    for relative in paths:
        path=Path(relative)
        if path.suffix not in ('.kt','.java','.cpp','.h','.xml','.cmake'): continue
        destination=base/path
        destination.parent.mkdir(parents=True,exist_ok=True)
        destination.write_text(subprocess.check_output(['git','show','e0f673f5:'+relative],text=True))
    frozen=guard.frozen_state(base)
(ROOT/'.github/appearance/frozen-scope.json').write_text(json.dumps(frozen,indent=2)+'\n')
remaining=guard.check(ROOT)
(ROOT/'.github/appearance/remaining-direct-appearance.json').write_text(json.dumps(remaining,indent=2)+'\n')
print(f'Extracted {sum(len(f["replacements"]) for f in records)} runtime expressions in {len(records)} files.')
print(f'Added {style_count[0]} exact layout variants; {len(remaining)} direct appearance settings remain.')
for item in remaining: print(item)
, '', converted))
if new_styles:
    themes=themes.replace('</resources>','\n    <!-- Final exact appearance variants. -->\n'+''.join(new_styles)+'</resources>')
themes_path.write_text(themes)
add_dimensions(new_dims)
catalog_path.write_text(json.dumps(catalog,indent=2)+'\n')
baseline_path.write_text(json.dumps(baseline,indent=2)+'\n')
asset=ROOT/'app/src/androidTest/assets/appearance/layouts.txt'
asset.write_text('\n'.join(sorted(Path(p).stem for p in baseline))+'\n')

# Collect existing side styles in the owner's main stylesheet, unchanged.
for filename in ('experimental_setup_styles.xml','parallel_response_styles.xml'):
    path=ROOT/'app/src/main/res/values'/filename
    if not path.exists(): continue
    source=path.read_text()
    for kind,target in [('style',themes_path),('dimen',ROOT/'app/src/main/res/values/dimens.xml')]:
        values=re.findall(r'<'+kind+r'\b[^>]*>[\s\S]*?</'+kind+r'>',source)
        if values: target.write_text(target.read_text().replace('</resources>','\n    '+ '\n    '.join(values)+'\n</resources>'))
    path.unlink()

p=ROOT/'.github/scripts/verify-appearance-extraction.py'
source=p.read_text().replace("'runtime-state-extraction.json', 'runtime-geometry-extraction.json']:",
    "'runtime-state-extraction.json', 'runtime-geometry-extraction.json', 'runtime-extra-extraction.json']:")
p.write_text(source)
p=ROOT/'app/build.gradle'
source=p.read_text()
assert 'verifyUiStyles' not in source
source+='''

// Every APK build checks production UI source before resource compilation.
def verifyUiStyles = tasks.register('verifyUiStyles', Exec) {
    workingDir rootProject.projectDir
    commandLine 'python3', '.github/scripts/check-ui-styles.py'
}
tasks.matching { it.name == 'preBuild' }.configureEach {
    dependsOn verifyUiStyles
}
'''
p.write_text(source)

# One generated index in the existing appearance document.
guide_path=ROOT/'ui-style-guide.md'
guide=guide_path.read_text()
start=guide.index('### Extracted Styles and Consumers')
end=guide.index('## Rendered Preservation Checks',start)
guide=guide[:start]+'The complete style and named-value index appears at the end of this document.\n\n'+guide[end:]
start=guide.index('### Runtime Size Extraction')
guide=guide[:start]
guide+='''## Complete Resource Index

This is the single generated resource index. Every style is listed with its exact
parent and item values; every named dimension and color is listed unchanged.
Read the component guidance above before adding an element. Preserve existing
variants rather than making different current numbers equal.

Shared drawables and color state lists are stylesheet assets. Android vector
path data describes icon artwork, and layout constraints describe structure.
User-selected signature fonts and sizes remain user settings. Document-export
formatting belongs to the exported document, rather than the screen theme.

The build requires Python 3 and runs the UI appearance guard before preBuild.
The guard has no per-line suppression list. Owner-frozen chat input, keyboard,
speech and AMOLED files and branches are outside the editable migration scope.
The source preservation check and paired screenshots are separate checks.

### Shared Styles

| Style | Exact Parent | Items |
|---|---|---|
'''
def cell(value):
    return str(value).replace('|','&#124;').replace('\n',' ')
for node in sorted(ET.parse(themes_path).getroot().findall('style'),key=lambda e:e.attrib['name']):
    name=node.attrib['name']; parent=node.attrib.get('parent','(implicit)')
    items='; '.join(x.attrib['name']+' = '+(x.text or '') for x in node)
    guide+='| \x60'+cell(name)+'\x60 | \x60'+cell(parent)+'\x60 | '+cell(items)+' |\n'
for title,filename,kind in [
    ('Named Dimensions','dimens.xml','dimen'),('Named Colors','colors.xml','color'),
    ('Theme Roles','attrs.xml','attr')]:
    guide+='\n### '+title+'\n\n| Name | Exact Value or Format |\n|---|---|\n'
    for node in sorted(ET.parse(ROOT/'app/src/main/res/values'/filename).getroot().findall(kind),key=lambda e:e.attrib['name']):
        value=(node.text or '').strip() if kind!='attr' else node.attrib.get('format','defined by child enums')
        guide+='| \x60'+cell(node.attrib['name'])+'\x60 | \x60'+cell(value)+'\x60 |\n'
guide+='\nRuntime values preserve their original units, including raw pixels. Truncating dp conversions still truncate; rounded conversions still round. The drawer retains its original system-default font. A new palette must supply a complete set of theme roles and must be verified across all component families. Glows, textures and the future theme editor are separate work.\n'
guide_path.write_text(guide)
# Record frozen boundaries from the original main, not from migrated source.
import tempfile
with tempfile.TemporaryDirectory(prefix='appearance-frozen-') as temporary:
    base=Path(temporary)
    paths=subprocess.check_output(['git','ls-tree','-r','--name-only','e0f673f5','--','app/src/main'],text=True).splitlines()
    for relative in paths:
        path=Path(relative)
        if path.suffix not in ('.kt','.java','.cpp','.h','.xml','.cmake'): continue
        destination=base/path
        destination.parent.mkdir(parents=True,exist_ok=True)
        destination.write_text(subprocess.check_output(['git','show','e0f673f5:'+relative],text=True))
    frozen=guard.frozen_state(base)
(ROOT/'.github/appearance/frozen-scope.json').write_text(json.dumps(frozen,indent=2)+'\n')
remaining=guard.check(ROOT)
(ROOT/'.github/appearance/remaining-direct-appearance.json').write_text(json.dumps(remaining,indent=2)+'\n')
print(f'Extracted {sum(len(f["replacements"]) for f in records)} runtime expressions in {len(records)} files.')
print(f'Added {style_count[0]} exact layout variants; {len(remaining)} direct appearance settings remain.')
for item in remaining: print(item)

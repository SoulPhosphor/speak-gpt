from appearance_migration_common import *
p=ROOT/'app/src/main/java/org/teslasoft/assistant/ui/style/UiAppearance.kt'
s=p.read_text().replace('import androidx.annotation.ColorInt','import androidx.annotation.ColorInt\nimport androidx.annotation.DimenRes')
methods='''object UiAppearance {
    fun opacity(context: Context, @AttrRes role: Int): Float {
        val attributes = context.obtainStyledAttributes(intArrayOf(role))
        return try {
            require(attributes.hasValue(0)) { "Appearance opacity role is missing" }
            attributes.getFloat(0, Float.NaN)
        } finally { attributes.recycle() }
    }

    fun integer(context: Context, @AttrRes role: Int): Int {
        val attributes = context.obtainStyledAttributes(intArrayOf(role))
        return try {
            require(attributes.hasValue(0)) { "Appearance integer role is missing" }
            attributes.getInt(0, 0)
        } finally { attributes.recycle() }
    }

    fun dimension(resources: Resources, @DimenRes value: Int): Float = resources.getDimension(value)

    /** Match existing truncation toward zero, including negative dimensions. */
    fun pixels(resources: Resources, @DimenRes value: Int): Int = dimension(resources, value).toInt()

    /** Logical units for calculations that already used integer dp. */
    fun logicalDimension(resources: Resources, @DimenRes value: Int): Float {
        val decoded = android.util.TypedValue()
        resources.getValue(value, decoded, true)
        require(decoded.type == android.util.TypedValue.TYPE_DIMENSION)
        return android.util.TypedValue.complexToFloat(decoded.data)
    }

    /** This marker preserves the former null typeface exactly. */
    fun font(context: Context, @AttrRes role: Int): android.graphics.Typeface? {
        val attributes = context.obtainStyledAttributes(intArrayOf(role))
        return try {
            require(attributes.hasValue(0)) { "Appearance font role is missing" }
            val resource = attributes.getResourceId(0, 0)
            if (resource != 0) {
                requireNotNull(androidx.core.content.res.ResourcesCompat.getFont(context, resource))
            } else {
                val family = requireNotNull(attributes.getString(0))
                if (family == "system-default") null
                else android.graphics.Typeface.create(family, android.graphics.Typeface.NORMAL)
            }
        } finally { attributes.recycle() }
    }
'''
assert 'fun dimension(' not in s
p.write_text(s.replace('object UiAppearance {',methods))
p=ROOT/'.github/scripts/verify-appearance-extraction.py'; s=p.read_text()
if 'import hashlib' not in s: s=s.replace('import argparse\n','import argparse\nimport hashlib\n')
start=s.index('    runtime_path = '); end=s.index('    return len(baseline), problems',start)
replacement=r'''    stages = []
    sources = {}
    for stage_name in ['runtime-color-extraction.json', 'runtime-size-extraction.json',
                       'runtime-state-extraction.json', 'runtime-geometry-extraction.json']:
        path = root / '.github/appearance' / stage_name
        if not path.exists():
            continue
        stage = json.loads(path.read_text())
        stages.append((stage_name, stage))
        for file in stage['files']:
            old = sources.setdefault(file['path'], file['original_normalized_sha256'])
            if old != file['original_normalized_sha256']:
                problems.append(file['path'] + ': inconsistent source preservation baseline')
        for name, value in stage.get('dimensions', {}).items():
            if name not in dimensions or dimensions[name].text != value:
                problems.append(f'{name}: code-built dimension changed its number or unit')
        for layer in ['Base.Theme.App', 'ThemeOverlay.Phosphor.Base']:
            items = {item.attrib['name']: item.text for item in styles[layer]}
            for role, value in stage.get('palette_aliases', {}).items():
                if items.get(role) != value:
                    problems.append(f'{layer}: runtime role {role} changed its original target')
            definitions = dict(stage.get('numeric_attributes', {}))
            definitions.update(stage.get('font_attributes', {}))
            for role, definition in definitions.items():
                if items.get(role) != definition['value']:
                    problems.append(f'{layer}: role {role} changed its original value')
    for path, expected_digest in sources.items():
        current = (root / path).read_text()
        for stage_name, stage in reversed(stages):
            for file in stage['files']:
                if file['path'] != path:
                    continue
                for change in file['replacements']:
                    current = current.replace(change['replacement'], change['original'], 1)
                if file.get('added_style_import', stage_name == 'runtime-color-extraction.json'):
                    current = current.replace('\n\nimport org.teslasoft.assistant.ui.style.UiAppearance', '', 1)
                if file.get('added_resource_import', False):
                    current = current.replace('\n\nimport org.teslasoft.assistant.R', '', 1)
        if hashlib.sha256(current.encode()).hexdigest() != expected_digest:
            problems.append(path + ': changes extend beyond the recorded appearance expressions')
'''
p.write_text(s[:start]+replacement+s[end:])
p=ROOT/'ui-style-guide.md'; guide=p.read_text(); tick=chr(96)
guide+='\n\n## Programmatic Appearance Values\n\nUiAppearance reads runtime colors, dimensions, opacity and typography from shared resources and the current theme. Its pixels method preserves truncation toward zero. Raw pixels remain pixels. Logical dp calculations retain their original integer arithmetic, including summing chart widths before conversion. The drawer system-default font marker preserves its former null typeface. A complete future theme may supply a font resource or family instead. That choice is independent from the existing Noto Sans UI family because those current fonts differ.\n\n'
for stage_name in ['runtime-size-extraction','runtime-state-extraction','runtime-geometry-extraction']:
    stage=json.loads((ROOT/'.github/appearance'/f'{stage_name}.json').read_text())
    guide+='### '+stage_name.replace('-',' ').title()+'\n\n'
    if stage.get('dimensions'):
        guide+='| Named Dimension | Exact Preserved Value |\n|---|---|\n'
        for name,value in sorted(stage['dimensions'].items()): guide+='| '+tick+name+tick+' | '+tick+value+tick+' |\n'
    roles={r:{'kind':'color/reference','value':v} for r,v in stage.get('palette_aliases',{}).items()}
    roles.update(stage.get('numeric_attributes',{})); roles.update(stage.get('font_attributes',{}))
    if roles:
        guide+='\n| Theme Role | Type | Exact Current Default |\n|---|---|---|\n'
        for name,definition in sorted(roles.items()):
            guide+='| '+tick+name+tick+' | '+tick+definition['kind']+tick+' | '+tick+definition['value']+tick+' |\n'
    guide+='\n'
guide+='The preservation check reverses recorded appearance substitutions and verifies the original implementation checksum. It does not replace paired emulator screenshots or runtime tests. The strict build guard and complete final verification remain required before this migration is finished.\n'
p.write_text(guide)

from appearance_migration_common import *
records=[]; dimensions={}; numeric={}; fonts={}
for p in (ROOT/'app/src/main/java/org/teslasoft/assistant/ui').rglob('*.kt'):
    if PROTECTED.search(p.stem) or p.stem in ['UiAppearance','ChatExportPdfWriter','ChatNameStyle']: continue
    s=p.read_text(); text=code(s); edits=[]
    def replace(old,new,required=False):
        matches=list(re.finditer(re.escape(old),s))
        if required: assert matches,(p,old)
        for m in matches:
            assert not any(a<m.end() and m.start()<b for a,b,_ in edits),(p,old)
            edits.append((m.start(),m.end(),new))
    if p.stem=='ChooseProviderActivity':
        for m in re.finditer(r'R.string.provider_col_(\w+) to (\d+)',text):
            name='provider_chart_column_'+m.group(1)+'_width'; dimensions[name]=m.group(2)+'dp'
            edits.append((m.start(2),m.end(2),'R.dimen.'+name))
        dimensions['provider_chart_lead_control_width']='40dp'; dimensions['provider_chart_spacer_height']='1px'
        replace('private const val LEAD_CONTROL_WIDTH_DP = 40','private val LEAD_CONTROL_WIDTH_DIMEN = R.dimen.provider_chart_lead_control_width',True)
        replace('dp(LEAD_CONTROL_WIDTH_DP)','UiAppearance.pixels(resources, LEAD_CONTROL_WIDTH_DIMEN)',True)
        replace('dp(widthDp)','UiAppearance.pixels(resources, widthDp)',True)
        for expression in ['CHART_COLUMNS[index].second','CHART_COLUMNS.first().second','CHART_COLUMNS.last().second']:
            replace('dp('+expression+')','UiAppearance.pixels(resources, '+expression+')',True)
        replace('CHART_COLUMNS.subList(1, CHART_COLUMNS.size - 1).sumOf { it.second }','CHART_COLUMNS.subList(1, CHART_COLUMNS.size - 1).sumOf { UiAppearance.logicalDimension(resources, it.second).toInt() }',True)
        replace('R.dimen.provider_chart_menu_width), 1','R.dimen.provider_chart_menu_width), UiAppearance.pixels(resources, R.dimen.provider_chart_spacer_height)',True)
        for m in re.finditer(r'LayoutParams\(dp\(LEAD_CONTROL_WIDTH_DP\), (1)\)',text):
            edits.append((m.start(1),m.end(1),'UiAppearance.pixels(resources, R.dimen.provider_chart_spacer_height)'))
    if p.stem=='ProfileImagesActivity':
        for constant,value,name in [('MIN_TILE_WIDTH_DP','110','profile_images_min_tile_width'),('HORIZONTAL_ALLOWANCE_DP','16','profile_images_horizontal_allowance')]:
            dimensions[name]=value+'dp'; replace('private const val '+constant+' = '+value,'private val '+constant+'_DIMEN = R.dimen.'+name,True)
        replace('screenWidthDp - HORIZONTAL_ALLOWANCE_DP','screenWidthDp - UiAppearance.logicalDimension(resources, HORIZONTAL_ALLOWANCE_DP_DIMEN).toInt()',True)
        replace('usableWidthDp / MIN_TILE_WIDTH_DP','usableWidthDp / UiAppearance.logicalDimension(resources, MIN_TILE_WIDTH_DP_DIMEN).toInt()',True)
    if p.stem=='IncludesPopupController':
        for constant,value,name in [('MAX_POPUP_HEIGHT_DP','400','includes_popup_max_height'),('POPUP_SIDE_MARGIN_DP','16','includes_popup_side_margin')]:
            dimensions[name]=value+'dp'; replace('private const val '+constant+' = '+value,'private val '+constant+'_DIMEN = R.dimen.'+name,True)
            replace('dp(anchor, '+constant+')','UiAppearance.pixels(anchor.resources, '+constant+'_DIMEN)',True)
    if p.stem=='DialogActionRow':
        dimensions['dialog_action_text_shrink_step']='0.5sp'
        replace('TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, STEP_SP, resources.displayMetrics)','UiAppearance.dimension(resources, STEP_DIMEN)',True)
        replace('const val STEP_SP = 0.5f','val STEP_DIMEN = R.dimen.dialog_action_text_shrink_step',True)
    if p.stem=='RotationDialView':
        for literal,role in [('0.5f','appRotationMajorTickHeight'),('0.3f','appRotationMinorTickHeight'),('0.15f','appRotationPointerTop'),('0.85f','appRotationPointerBottom')]:
            numeric[role]=dict(kind='float',value=literal[:-1])
            replace('h * '+literal,'h * UiAppearance.opacity(context, R.attr.'+role+')',True)
    if p.stem in ['FlatChatIdentityBinder','DrawerHierarchyAdapter']:
        fonts['appDrawerFontFamily']=dict(kind='reference|string',value='system-default')
        for flag,value,role in [('NORMAL','0','appDrawerRegularTextStyle'),('BOLD','1','appDrawerEmphasisTextStyle')]:
            numeric[role]=dict(kind='integer',value=value)
            replace('title.setTypeface(null, android.graphics.Typeface.'+flag+')','title.setTypeface(UiAppearance.font(title.context, R.attr.appDrawerFontFamily), UiAppearance.integer(title.context, R.attr.'+role+'))',True)
    else:
        for m in re.finditer(r'(?:android\.graphics\.)?Typeface\.(BOLD_ITALIC|BOLD|ITALIC|NORMAL)\b',text):
            flag=m.group(1); value={'NORMAL':'0','BOLD':'1','ITALIC':'2','BOLD_ITALIC':'3'}[flag]
            role='app'+p.stem+pascal(flag.lower())+'TextStyle'
            context='activity' if p.stem=='SearchResultAdapter' else 'context' if p.stem=='AppDropdown' else 'this@'+p.stem if p.stem.endswith('Activity') else None
            assert context,(p,flag)
            numeric[role]=dict(kind='integer',value=value)
            edits.append((m.start(),m.end(),'UiAppearance.integer('+context+', R.attr.'+role+')'))
    if edits: write_stage(p,s,edits,records)
add_dimensions(dimensions); add_roles({},numeric)
p=ROOT/'app/src/main/res/values/attrs.xml'; s=p.read_text()
for role,definition in fonts.items():
    if '<attr name="'+role+'"' not in s: s=s.replace('</resources>','    <attr name="'+role+'" format="'+definition['kind']+'" />\n</resources>')
p.write_text(s)
p=ROOT/'app/src/main/res/values/themes.xml'; s=p.read_text()
items=''.join('\n        <item name="'+role+'">'+definition['value']+'</item>' for role,definition in fonts.items())
for name in ['Base.Theme.App','ThemeOverlay.Phosphor.Base']: s=re.sub(r'(<style name="'+re.escape(name)+r'"[^>]*>)',lambda m:m.group()+items,s,count=1)
p.write_text(s)
(ROOT/'.github/appearance/runtime-geometry-extraction.json').write_text(json.dumps(dict(files=records,dimensions=dimensions,numeric_attributes=numeric,font_attributes=fonts),indent=2)+'\n')
print('Centralized hidden geometry and runtime typography:',len(records),'files.')

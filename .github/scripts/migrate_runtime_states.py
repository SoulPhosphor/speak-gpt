from appearance_migration_common import *
roles={'accent_100':'appTagChipBackgroundColor','accent_300':'appSelectedChatBackgroundColor','accent_900':'appAccentForegroundColor','card_count_alert':'appCardWordCountAlertColor','text_subtitle':'appSubtleTextColor'}
for color in ['music','development','productivity','gaming','education','art','business']:
    roles['tint_cat_'+color]='appCategory'+color.capitalize()+'SampleColor'
for color in ['epic','red','yellow','purple','green','orange','blue','cyan']:
    roles['tint_'+color]='appAvatar'+color.capitalize()+'BackgroundColor'
    roles['gpt_icon_'+color]='appAvatar'+color.capitalize()+'ForegroundColor'
contexts={'AboutActivity':'this@AboutActivity','SettingsActivity':'this@SettingsActivity','ChatOutlineActivity':'this@ChatOutlineActivity','ConversationSummaryActivity':'this@ConversationSummaryActivity','PromptVariantEditor':'activity','IncludesPopupController':'anchor.context','AppDropdown':'context','FramingView':'this@FramingView.context','RotationDialView':'this@RotationDialView.context','GeneratedImageGalleryAdapter':'itemView.context','ProfileImageGalleryAdapter':'root.context','SimpleDialogFragment':'requireContext()','CardEntryTags':'activity','CardZoneUi':'context','FavoriteModelListAdapter':'viewHolder.reasoningSettings.context','ModelListAdapter':'viewHolder.reasoningIndicator.context','ChatListAdapter':'itemView.context','MaterialAdapter':'itemView.context','QuickSettingsBottomSheetDialogFragment':'requireContext()','DedicatedModelRows':'activity','LoreBookItemAdapter':'mContext'}
records=[]; aliases={}; numeric={}; dimensions={}
for p in (ROOT/'app/src/main/java/org/teslasoft/assistant/ui').rglob('*.kt'):
    if PROTECTED.search(p.stem) or p.stem in ['UiAppearance','ChatExportPdfWriter']: continue
    s=p.read_text(); text=code(s); edits=[]
    def add(a,b,new):
        assert not any(x<b and a<y for x,y,_ in edits),(p,s[a:b])
        edits.append((a,b,new))
    def replace(old,new):
        for m in re.finditer(re.escape(old),s):
            if text[m.start():m.end()].strip(): add(m.start(),m.end(),new)
    context=contexts.get(p.stem,'this@'+p.stem if p.stem.endswith('Activity') else 'context')
    for m in re.finditer(r'(?:(?:android\.)?graphics\.)?Color\.(TRANSPARENT|WHITE|BLACK)\b',text):
        color=m.group(1)
        if color=='TRANSPARENT': role='appTransparentColor'; target='transparent'
        elif color=='WHITE': role='appGalleryBadgeIconColor' if 'Gallery' in p.stem else 'appCropGuideColor'; target='white'
        else: role='appCropCanvasBackgroundColor'; target='black'
        add(m.start(),m.end(),'UiAppearance.color('+context+', R.attr.'+role+')'); aliases[role]='@color/'+target
    for m in re.finditer(r'ContextCompat.getColor\(this, R.color.(\w+)\)',text):
        color=m.group(1)
        if color in roles:
            add(m.start(),m.end(),'UiAppearance.color(this, R.attr.'+roles[color]+')')
            aliases[roles[color]]='@color/'+color
    if p.stem=='CardZoneUi':
        for color in ['card_count_alert','text_subtitle']:
            replace('ResourcesCompat.getColor(res, R.color.'+color+', null)','UiAppearance.color(context, R.attr.'+roles[color]+')')
            aliases[roles[color]]='@color/'+color
    if p.stem=='MemoryFilterPanelActivity':
        replace('setChipBackgroundColorResource(R.color.accent_100)','chipBackgroundColor = UiAppearance.colors(context, R.attr.appTagChipBackgroundColor)')
        aliases['appTagChipBackgroundColor']='@color/accent_100'
    if p.stem=='ChatBackgroundActivity':
        replace('ContextCompat.getDrawable(activity, android.R.color.transparent)','android.graphics.drawable.ColorDrawable(UiAppearance.color(activity, R.attr.appTransparentColor))')
        aliases['appTransparentColor']='@color/transparent'
    if p.stem=='ChatListAdapter':
        for m in re.finditer(re.escape('mContext.requireActivity().getColor(R.color.accent_300)'),text):
            add(m.start(),m.end(),'UiAppearance.color(mContext.requireActivity(), R.attr.appSelectedChatBackgroundColor)')
            aliases['appSelectedChatBackgroundColor']='@color/accent_300'
        for m in re.finditer(r'R.color.(\w+)',text):
            if any(a<m.end() and m.start()<b for a,b,_ in edits): continue
            color=m.group(1)
            if color in roles:
                add(m.start(),m.end(),'R.attr.'+roles[color]); aliases[roles[color]]='@color/'+color
        replace('mContext.requireActivity().getColor(tintColor)','UiAppearance.color(mContext.requireActivity(), tintColor)')
        replace('ContextCompat.getColor(mContext.requireActivity(), iconColor)','UiAppearance.color(mContext.requireActivity(), iconColor)')
    if p.stem=='CardEntryTags':
        for value,name in [('4f','preserved_tag_chip_corner_radius'),('1f','preserved_tag_chip_stroke_width')]:
            replace('TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, '+value+', dm)','UiAppearance.dimension(group.resources, R.dimen.'+name+')')
            dimensions[name]=value.rstrip('f')+'dp'
    for m in re.finditer(r'(?P<left>(?:[\w?]+\.)*alpha)\s*=\s*(?P<right>[^\n]+)',text):
        for number in re.finditer(r'(?<![\w.])-?\d+(?:\.\d+)?[fF]?(?![\w.])',m.group('right')):
            if ';' in m.group('right')[:number.start()]: continue
            literal=number.group(); a=m.start('right')+number.start(); b=m.start('right')+number.end()
            role='appPreserved'+p.stem+pascal(m.group('left'))+'Opacity'+literal.rstrip('fF').replace('.','p')
            kind='float' if literal.endswith(('f','F')) or '.' in literal else 'integer'
            numeric[role]=dict(kind=kind,value=literal.rstrip('fF'))
            add(a,b,'UiAppearance.'+('opacity' if kind=='float' else 'integer')+'('+context+', R.attr.'+role+')')
    if edits: write_stage(p,s,edits,records)
assert sum(len(r['replacements']) for r in records)==93
assert len(records)==27 and len(numeric)>0
add_dimensions(dimensions); add_roles(aliases,numeric)
(ROOT/'.github/appearance/runtime-state-extraction.json').write_text(json.dumps(dict(files=records,palette_aliases=aliases,numeric_attributes=numeric,dimensions=dimensions),indent=2)+'\n')
print('Recovered 93 runtime-state expressions in 27 UI files.')

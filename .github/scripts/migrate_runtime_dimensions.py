from appearance_migration_common import *
records=[]; dimensions={}
for p in (ROOT/'app/src/main/java/org/teslasoft/assistant/ui').rglob('*.kt'):
    if PROTECTED.search(p.stem) or p.stem in ['UiAppearance','ChatExportPdfWriter']: continue
    s=p.read_text(); text=code(s); edits=[]; ordinal=0
    def token(value,unit,kind):
        global ordinal
        ordinal+=1; name='preserved_runtime_'+snake(p.stem)+'_'+kind+'_'+str(ordinal)
        dimensions[name]=str(value).rstrip('fF')+unit
        return name
    def scope():
        if p.stem=='PromptVariantEditor': return 'activity.resources'
        if p.stem=='ChatsListFragment': return 'mContext!!.resources'
        if p.stem.endswith('Fragment'): return 'resources'
        if re.search(r'\bclass\s+'+re.escape(p.stem)+r'\b',s): return 'this@'+p.stem+'.resources'
        return 'resources'
    for m in re.finditer(r'\b(dp|dpToPx|pxToDp|dip)\(\s*(-?\d+(?:\.\d+)?[fF]?)\s*\)',text):
        floating=bool(re.search(r'fun\s+'+m.group(1)+r'\([^)]*:\s*Float\)\s*:\s*Float',s))
        name=token(m.group(2),'dp','spacing')
        edits.append((m.start(),m.end(),'UiAppearance.'+('dimension' if floating else 'pixels')+'('+scope()+', R.dimen.'+name+')'))
    for m in re.finditer(r'\bdp\(\s*(\w+)\s*,\s*(-?\d+)\s*\)',text):
        name=token(m.group(2),'dp','popup_spacing')
        edits.append((m.start(),m.end(),'UiAppearance.pixels('+m.group(1)+'.resources, R.dimen.'+name+')'))
    patterns=[r'(-?\d+(?:\.\d+)?[fF]?)\s*\*\s*((?:\w+\.)*resources)\.displayMetrics\.density',r'((?:\w+\.)*resources)\.displayMetrics\.density\s*\*\s*(-?\d+(?:\.\d+)?[fF]?)']
    for inverse,pattern in enumerate(patterns):
        for m in re.finditer(pattern,text):
            if any(a<m.end() and m.start()<b for a,b,_ in edits): continue
            amount=m.group(2) if inverse else m.group(1); resources=m.group(1) if inverse else m.group(2)
            name=token(amount,'dp','dimension')
            edits.append((m.start(),m.end(),'UiAppearance.dimension('+resources+', R.dimen.'+name+')'))
    if re.search(r'val density\s*=\s*resources.displayMetrics.density',text):
        for m in re.finditer(r'(-?\d+(?:\.\d+)?[fF]?)\s*\*\s*density\b',text):
            name=token(m.group(1),'dp','dimension')
            edits.append((m.start(),m.end(),'UiAppearance.dimension('+scope()+', R.dimen.'+name+')'))
    for m in re.finditer(r'\bsetPadding(?:Relative)?\(',text):
        end=end_balanced(text,m.end()); start=m.end(); depth=0; positions=[start]
        for i in range(start,end-1):
            if text[i]=='(': depth+=1
            elif text[i]==')': depth-=1
            elif text[i]==',' and depth==0: positions.append(i+1)
        for j,a in enumerate(positions):
            b=positions[j+1]-1 if j+1<len(positions) else end-1
            pure=re.fullmatch(r'\s*(-?\d+)\s*',text[a:b])
            if pure and int(pure.group(1))!=0:
                begin=a+pure.start(1); finish=a+pure.end(1); name=token(pure.group(1),'px','padding')
                edits.append((begin,finish,'UiAppearance.pixels('+scope()+', R.dimen.'+name+')'))
    if edits: write_stage(p,s,edits,records)
assert sum(len(r['replacements']) for r in records)==129
add_dimensions(dimensions)
(ROOT/'.github/appearance/runtime-size-extraction.json').write_text(json.dumps(dict(files=records,dimensions=dimensions),indent=2)+'\n')
print('Recovered 129 dimension expressions in',len(records),'UI files.')

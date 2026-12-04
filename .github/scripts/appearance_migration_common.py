from pathlib import Path
import re, json, hashlib, subprocess
ROOT = Path(__file__).resolve().parents[2]
PROTECTED = re.compile(r'(Voice|Whisper|Tts|Composer|Keyboard|Speech|^ChatActivity$|^ChatAdapter$)', re.I)
def mask(source):
    result=list(source); i=0
    while i<len(source):
        start=i
        if source.startswith('//',i):
            end=source.find('\n',i); i=len(source) if end<0 else end
        elif source.startswith('/*',i):
            i+=2; depth=1
            while i<len(source) and depth:
                if source.startswith('/*',i): depth+=1; i+=2
                elif source.startswith('*/',i): depth-=1; i+=2
                else: i+=1
        elif source.startswith('"""',i):
            end=source.find('"""',i+3); i=len(source) if end<0 else end+3
        elif source[i] in ('"',"'"):
            q=source[i]; i+=1
            while i<len(source):
                if source[i]=='\\': i+=2
                elif source[i]==q: i+=1; break
                else: i+=1
        else: i+=1; continue
        for k in range(start,min(i,len(source))):
            if source[k]!='\n': result[k]=' '
    return ''.join(result)
def end_balanced(source,start,opening='(',closing=')'):
    depth=1; i=start
    while i<len(source) and depth:
        if source[i]==opening: depth+=1
        elif source[i]==closing: depth-=1
        i+=1
    return i
def code(source):
    text=mask(source); spans=[]
    for m in re.finditer(r'\bif\s*\(',text):
        end=end_balanced(text,m.end())
        if 'amoled' not in source[m.end():end].lower(): continue
        begin=end
        while begin<len(text) and text[begin].isspace(): begin+=1
        if begin<len(text) and text[begin]=='{': spans.append((m.start(),end_balanced(text,begin+1,'{','}')))
    for m in re.finditer(r'\bfun\s+\w*amoled\w*[^{}]*\{',text,re.I):
        spans.append((m.start(),end_balanced(text,m.end(),'{','}')))
    result=list(text)
    for a,b in spans:
        for k in range(a,b):
            if result[k]!='\n': result[k]=' '
    return ''.join(result)
def snake(value):
    return re.sub(r'[^a-z0-9_]+','_',re.sub(r'([a-z0-9])([A-Z])',r'\1_\2',value).lower()).strip('_')
def pascal(value):
    return ''.join(w[:1].upper()+w[1:] for w in re.split('[^A-Za-z0-9]+',value) if w)
def original_hash(path):
    return hashlib.sha256(subprocess.check_output(['git','show','e0f673f5:'+str(path.relative_to(ROOT))],text=True).encode()).hexdigest()
def write_stage(path, source, substitutions, records):
    ordered=sorted(substitutions)
    for left,right in zip(ordered,ordered[1:]): assert left[1]<=right[0],(path,left,right)
    result=source
    for a,b,new in reversed(ordered): result=result[:a]+new+result[b:]
    added='import org.teslasoft.assistant.ui.style.UiAppearance' not in result
    if added: result=re.sub(r'^(package [^\n]+)',r'\1\n\nimport org.teslasoft.assistant.ui.style.UiAppearance',result,count=1,flags=re.M)
    add_r='import org.teslasoft.assistant.R' not in result
    if add_r: result=re.sub(r'^(package [^\n]+)',r'\1\n\nimport org.teslasoft.assistant.R',result,count=1,flags=re.M)
    records.append(dict(path=str(path.relative_to(ROOT)),added_style_import=added,added_resource_import=add_r,original_normalized_sha256=original_hash(path),replacements=[dict(original=source[a:b],replacement=new) for a,b,new in ordered]))
    path.write_text(result)
def add_dimensions(values):
    p=ROOT/'app/src/main/res/values/dimens.xml'
    p.write_text(p.read_text().replace('</resources>','\n    <!-- Preserved runtime appearance values. -->\n'+''.join('    <dimen name="'+n+'">'+v+'</dimen>\n' for n,v in values.items())+'</resources>'))
def add_roles(aliases,numeric):
    p=ROOT/'app/src/main/res/values/attrs.xml'; s=p.read_text()
    existing=set(re.findall(r'<attr name="([^"]+)"',s))
    new={r:('color|reference',v) for r,v in aliases.items() if r not in existing}
    new.update({r:(v['kind'],v['value']) for r,v in numeric.items() if r not in existing})
    p.write_text(s.replace('</resources>','\n    <!-- Existing runtime appearance roles. -->\n'+''.join('    <attr name="'+r+'" format="'+kind+'" />\n' for r,(kind,value) in new.items())+'</resources>'))
    p=ROOT/'app/src/main/res/values/themes.xml'; s=p.read_text()
    items=''.join('\n        <item name="'+r+'">'+value+'</item>' for r,(kind,value) in new.items())
    for name in ['Base.Theme.App','ThemeOverlay.Phosphor.Base']:
        s=re.sub(r'(<style name="'+re.escape(name)+r'"[^>]*>)',lambda m:m.group()+items,s,count=1)
    p.write_text(s)

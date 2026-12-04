"""Lex Kotlin UI source without changing owner-frozen appearance code."""
import re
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

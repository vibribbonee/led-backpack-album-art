import sys,re,os
src,out=sys.argv[1:3]; os.makedirs(out,exist_ok=True)
t=open(src,encoding='utf8').read()
# module boundaries: ,"id":function(e,t,a){  or ,id:function(
pos=[m for m in re.finditer(r'[{,]"?([0-9a-f]{4,6})"?:function\((?:e|t|a|i|n|r)?(?:,\w)*\)\{',t)]
def pretty(s):
    o=[];i=0;d=0;n=len(s)
    while i<n:
        c=s[i]
        if c in '"\'`':
            j=i+1
            while j<n and s[j]!=c: j+=2 if s[j]=='\\' else 1
            o.append(s[i:j+1]); i=j+1; continue
        if c=='{': d+=1; o.append('{\n'+' '*d)
        elif c=='}': d=max(0,d-1); o.append('\n'+' '*d+'}')
        elif c==';': o.append(';\n'+' '*d)
        else: o.append(c)
        i+=1
    return ''.join(o)
for k,m in enumerate(pos):
    e=pos[k+1].start() if k+1<len(pos) else len(t)
    open(f'{out}/{m[1]}.js','w').write(pretty(t[m.start()+1:e]))
print(len(pos))

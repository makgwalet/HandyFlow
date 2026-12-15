import re,sys,glob,os
import os
REPO=os.path.abspath(os.path.join(os.path.dirname(__file__),'..','..','..'))
root=REPO+'/platform/src/main/java/za/co/handyflow/platform/'
def scan(mod):
    rows=[]
    for f in sorted(glob.glob(root+mod+'/api/*.java')):
        s=open(f,encoding='utf-8').read()
        cname=os.path.basename(f)[:-5]
        m=re.search(r'@RequestMapping\("([^"]*)"\)',s); base=m.group(1) if m else ''
        cm=re.search(r'(@PreAuthorize\(([^\n]*)\))\s*\n(?:@\w+[^\n]*\n)*\s*public class',s)
        cls_auth=None
        head=s[:s.find('public class')]
        pm=re.findall(r'@PreAuthorize\((.*)\)\s*$',head,re.M)
        if pm: cls_auth=pm[-1]
        consts=dict(re.findall(r'private static final String (\w+)\s*=\s*"((?:[^"\\]|\\.)*)"',s))
        body=s[s.find('public class'):]
        sigs=list(re.finditer(r'\n[ \t]*public [^\n]*?\b(\w+)\(',body))
        prev=0
        for sg in sigs:
            chunk=body[prev:sg.start()]
            prev=body.find('\n',sg.start()+1)
            if prev<0: prev=len(body)
            hm=re.search(r'@(Get|Post|Put|Delete|Patch)Mapping(?:\(([^)]*)\))?',chunk)
            if not hm: continue
            p=''
            if hm.group(2):
                q=re.search(r'"([^"]*)"',hm.group(2)); p=q.group(1) if q else ''
            auth=None
            pa=re.search(r'@(?:[\w.]*\.)?PreAuthorize\(([^\n]*)\)',chunk)
            if pa: auth=pa.group(1)
            if auth is None: auth=cls_auth
            if auth and auth in consts: auth=consts[auth]
            if auth:
                auth=re.sub(r'^"|"$','',auth)
                auth=re.findall(r"'([A-Z_]+)'",auth)
                auth=','.join(a.replace('AUDITPRACTICE_','AP_') for a in auth) or 'custom'
            rows.append((cname,hm.group(1).upper(),(base+p).replace('/api/v1',''),auth or 'PUBLIC',sg.group(1)))
    return rows
mod=sys.argv[1]
for r in scan(mod): print('|'.join(r))

#!/usr/bin/env python3
"""Finds methods/constructors declared twice with the same signature in one class. javac normally reports this, but it skips the
check for a class whose superclass it cannot resolve, so without the Minecraft jars it slips through. Usage: python3 tools/selftest/check_duplicates.py"""
import re, sys, glob

def strip(src):
    out=[];i=0;n=len(src)
    while i<n:
        c=src[i]
        if src.startswith("//",i):
            while i<n and src[i]!="\n": i+=1
        elif src.startswith("/*",i):
            j=src.find("*/",i+2); i=n if j<0 else j+2
        elif src.startswith('"""',i):
            j=src.find('"""',i+3); i=n if j<0 else j+3; out.append('""')
        elif c=='"':
            i+=1
            while i<n and src[i]!='"':
                i+=2 if src[i]=="\\" else 1
            i+=1; out.append('""')
        elif c=="'":
            i+=1
            while i<n and src[i]!="'":
                i+=2 if src[i]=="\\" else 1
            i+=1; out.append("''")
        else: out.append(c); i+=1
    return "".join(out)

def erase_generics(t):
    prev=None
    while prev!=t:
        prev=t; t=re.sub(r"<[^<>]*>","",t)
    return t

def split_params(p):
    parts=[];depth=0;cur=""
    for ch in p:
        if ch in "<([": depth+=1
        elif ch in ">)]": depth-=1
        if ch=="," and depth==0: parts.append(cur); cur=""
        else: cur+=ch
    if cur.strip(): parts.append(cur)
    types=[]
    for part in parts:
        part=re.sub(r"@\w+(\([^)]*\))?","",part).replace("final ","").strip()
        part=erase_generics(part)
        tokens=part.split()
        types.append("".join(tokens[:-1]) if len(tokens)>1 else part)
    return tuple(types)

def check(path):
    s=strip(open(path,encoding="utf-8").read())
    stack=[]            # each entry: ("class", name, {sigs}) or ("block",)
    last=0;problems=[]
    i=0
    while i<len(s):
        c=s[i]
        if c in ";{}":
            header=s[last:i].strip()
            if c=="{":
                m=re.search(r"\b(class|interface|enum|record)\s+(\w+)",header)
                top=stack[-1] if stack else None
                if m and "(" not in header.split(m.group(0))[0]:
                    stack.append(("class",m.group(2),{}))
                elif top and top[0]=="class" and "(" in header and "=" not in header.split("(")[0] \
                        and not re.match(r"(new|if|for|while|switch|try|catch|synchronized|return|else|do)\b",header):
                    mm=re.search(r"(\w+)\s*\((.*)\)\s*(throws\s+[\w.,\s]+)?$",header,re.S)
                    if mm:
                        sig=(mm.group(1),split_params(mm.group(2)))
                        if sig in top[2]: problems.append((top[1],mm.group(1),sig[1]))
                        top[2][sig]=1
                    stack.append(("block",))
                else:
                    stack.append(("block",))
            elif c=="}":
                if stack: stack.pop()
            last=i+1
        i+=1
    return problems

bad=0
for f in sorted(glob.glob("src/main/java/**/*.java",recursive=True)):
    for cls,name,params in check(f):
        bad+=1; print(f"DUPLICATE: {f}: {cls}.{name}({', '.join(params)})")
print("duplicate-member check:", "FOUND "+str(bad) if bad else "none found")
sys.exit(1 if bad else 0)

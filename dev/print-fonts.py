# Makes the three fixed fonts of printed documents (apps/web/src/print/fonts) from the platform's own Inter and Newsreader files (SIL Open Font License).
# Figures all have one width, so columns of numbers line up. Run: python3 dev/print-fonts.py (needs fonttools and brotli).
from fontTools.ttLib import TTFont
from fontTools.varLib.instancer import instantiateVariableFont as inst
from fontTools.merge import Merger, Options
from fontTools import subset
import os, tempfile
W=os.path.join(os.path.dirname(os.path.abspath(__file__)),'..','apps','web','src'); A=W+'/assets/fonts/'; O=W+'/print/fonts/'
U=list(range(0x20,0x7f))+list(range(0xa0,0x180))+[0x181,0x18a,0x189,0x190,0x196,0x197,0x198,0x199,0x19d,0x1b3,0x1b4,0x1cd,0x1ce,0x1cf,0x1d0,0x1d1,0x1d2,0x1d3,0x1d4,0x186,0x187,0x18e,0x1dd,0x244,0x246,0x247,0x253,0x254,0x256,0x257,0x25b,0x259,0x268,0x269,0x272,0x289,0x28b,0x2013,0x2014,0x2018,0x2019,0x201c,0x201d,0x201a,0x201e,0x2022,0x2026,0x202f,0x2009,0x2032,0x20ac,0x2122,0x2190,0x2191,0x2192,0x2193,0x2212,0x2215]
for fam,name,w in [('inter','DocInter',400),('inter','DocInter',650),('newsreader','DocNewsreader',600)]:
    tmp=[]
    for part in ('latin','latin-ext'):
        f=TTFont(f'{A}{fam}-{part}-wght-normal.woff2'); f.flavor=None
        ax={a.axisTag:(w if a.axisTag=='wght' else a.defaultValue) for a in f['fvar'].axes}
        f=inst(f,ax)
        if 'GSUB' in f:
            g=f['GSUB'].table
            for fr in g.FeatureList.FeatureRecord:
                if fr.FeatureTag=='tnum':
                    for i in fr.Feature.LookupListIndex:
                        for st in g.LookupList.Lookup[i].SubTable:
                            st=getattr(st,'ExtSubTable',st)
                            for ct in f['cmap'].tables:
                                for c in range(0x30,0x3a):
                                    if c in ct.cmap: ct.cmap[c]=st.mapping.get(ct.cmap[c],ct.cmap[c])
                    break
        for t in ('GSUB','GPOS','GDEF','STAT','avar','HVAR','MVAR','DSIG'):
            if t in f: del f[t]
        p=os.path.join(tempfile.gettempdir(),f'{fam}{w}{part}.ttf'); f.save(p); tmp.append(p)
    m=Merger(options=Options(drop_tables=['vmtx','vhea'])).merge(tmp)
    o=subset.Options(); o.layout_features=[]; o.hinting=False; o.name_IDs=['*']; o.notdef_outline=True; o.glyph_names=False
    s=subset.Subsetter(o); s.populate(unicodes=U); s.subset(m)
    for r in list(m['name'].names):
        if r.nameID in (1,16): r.string=name
        elif r.nameID in (4,): r.string=f'{name} {w}'
        elif r.nameID==6: r.string=f'{name}-{w}'
        elif r.nameID not in (0,2,13,14): m['name'].removeNames(nameID=r.nameID)
    out=f'{O}{name.lower()}-{w}.ttf'; m.save(out)
    print(out,os.path.getsize(out),len(m.getBestCmap()), m['head'].indexToLocFormat, sorted((t.platformID,t.platEncID,t.format) for t in m['cmap'].tables))

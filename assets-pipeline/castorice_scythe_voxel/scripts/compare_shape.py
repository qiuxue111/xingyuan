"""Orthographic silhouette overlap, using a shared camera and the unmodified reference files."""
from inspect_forms import ZONES
from export import *
from shapely import contains_xy
def silhouette(model):
    parts=[]
    for e in model['elements']:
        lo,hi=arr(e['from']),arr(e['to'])
        if (lo>=hi).any():continue  # exclude inverted outline shells
        q=arr([[lo[0],lo[1]],[hi[0],lo[1]],[hi[0],hi[1]],[lo[0],hi[1]]])
        o=arr(e['origin'][:2])
        a=e.get('rotation',[0,0,0])
        assert a[:2]==[0,0]
        q=(q-o)@rot(a[2]).T+o
        parts.append(Polygon(q*[U,-U]+[107,494]))
    return union_all(parts)
def read(p):return json.loads(p.read_text('utf8'))
def main():
    final=silhouette(read(OUT/'castorice_gpt.bbmodel'))
    baseline=silhouette(read(BASE))
    report={'method':'Orthographic projected solid silhouette at reference pixel centers. Fixed camera for both projects, front x=107+15.35X, y=494-15.35Y. Back uses horizontally mirrored x. Foreground max absolute RGB delta from upper left > threshold. No inverted glow shells, no lighting, no material comparison, no per-region alignment or scores for game performance.','baseline':str(BASE),'candidate':'castorice_gpt.bbmodel','results':{}}
    for which in ('front','back'):
        pixels=np.array(Image.open(BASE.parents[1]/'ref'/('scythe_'+which+'_clean.png')).convert('RGB'),dtype=int)
        h,w=pixels.shape[:2]
        y,x=np.mgrid[:h,:w]
        x=x+.5 if which=='front' else w-x-.5
        y=y+.5
        fg=np.max(np.abs(pixels-pixels[0,0]),axis=2)
        allscores={}
        for name,shape in [('baseline',baseline),('candidate',final)]:
            mask=contains_xy(shape,x,y)
            vals={}
            for t in [10,20,30]:
                ref=fg>t
                inter=mask&ref
                both=mask|ref
                by_crop={}
                for i,(x0,y0,x1,y1) in enumerate(ZONES):
                    roi=(x>=x0)&(x<x1)&(y>=y0)&(y<y1)
                    by_crop[str(i+1)]=round(float((inter&roi).sum()/(both&roi).sum()),5)
                vals[t]={'silhouette_iou':round(float(inter.sum()/both.sum()),5),'by_crop_iou':by_crop}
            allscores[name]=vals
            print(which,name,vals[20])
        report['results'][which]=allscores
    report['crops']=ZONES
    write_json(OUT/'audits'/'silhouette.json',report)
if __name__=='__main__':main()


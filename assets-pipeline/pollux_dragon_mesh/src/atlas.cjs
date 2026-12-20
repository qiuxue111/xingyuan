// Deterministic PMX UV rasterization + spectral material shader. All RGB values are sRGB bytes.
const fs=require('node:fs'), cp=require('node:child_process'), path=require('node:path')
process.chdir(path.resolve(__dirname,'..'))
const target='export/neoforge_1.21.1/textures/entity/pollux_dragon/'
const clip=x=>Math.max(0,Math.min(1,x))
const smooth=(lo,hi,x)=>{let t=clip((x-lo)/(hi-lo));return t*t*(3-2*t)}
const mix=(a,b,t)=>a.map((v,i)=>v+(b[i]-v)*t)
const scale=(a,t)=>a.map(v=>v*t)
const rgba=(a,i,rgb,opacity)=>{i*=4; for(let c=0;c<3;c++) a[i+c]=Math.max(0,Math.min(255,Math.round(rgb[c])));a[i+3]=Math.round(255*clip(opacity))}
function ff(args,input) {
    const a=cp.spawnSync('ffmpeg',['-hide_banner','-loglevel','error','-y',...args],{input,maxBuffer:128*1024*1024,windowsHide:true})
    if(a.status!==0)throw Error(a.stderr.toString())
    return a.stdout
}
function save(name,bytes,w,h) {
    ff(['-f','rawvideo','-pix_fmt','rgba','-s',w+'x'+h,'-i','pipe:0','-frames:v','1','-compression_level','9','-pix_fmt','rgba',name],bytes)
}
function field(w,h,init) {
    const d=new Float32Array(w*h)
    for(let i=0;i<d.length;i++) d[i]=init(i)?0:1e4
    for(let i=w+1;i<d.length-w-1;i++) d[i]=Math.min(d[i],d[i-1]+1,d[i-w]+1,d[i-w-1]+1.4142,d[i-w+1]+1.4142)
    for(let i=d.length-w-2;i>=w+1;i--) d[i]=Math.min(d[i],d[i+1]+1,d[i+w]+1,d[i+w-1]+1.4142,d[i+w+1]+1.4142)
    return d
}
function atlas(name,w,h) {
    const bytes=fs.readFileSync('work/'+name+'.uvbin')
    const src=new Float32Array(bytes.buffer,bytes.byteOffset,bytes.byteLength/4)
    const n=w*h, tag=new Int8Array(n).fill(-1), edge=new Uint8Array(n)
    const world=new Float32Array(n*3), charts=Buffer.alloc(n*4)
    for(let j=0;j<src.length;j+=19) {
        let u=[],v=[]
        for(let k=0;k<3;k++) { u.push(src[j+4+2*k]*w-.5);v.push(src[j+5+2*k]*h-.5) }
        const [x0,x1,x2]=u,[y0,y1,y2]=v,det=(x1-x0)*(y2-y0)-(x2-x0)*(y1-y0)
        for(let k=0;k<3;k++) if(src[j+1+k]||name==='wing') {
            const l=(k+1)%3, steps=Math.ceil(2*Math.hypot(u[l]-u[k],v[l]-v[k]))
            for(let t=0;t<=steps;t++) {
                let a=t/(steps||1)
                const idx=Math.round(v[k]*(1-a)+v[l]*a)*w+Math.round(u[k]*(1-a)+u[l]*a)
                if(src[j+1+k])edge[idx]=1
                // Preserve sub-pixel tapered tips even when no pixel centre hits their triangles.
                if(name==='wing' && tag[idx]===-1){
                    tag[idx]=src[j]
                    for(let q=0;q<3;q++)world[3*idx+q]=(1-a)*src[j+10+3*k+q]+a*src[j+10+3*l+q]
                }
            }
        }
        if(Math.abs(det)<1e-8) continue
        let xlo=Math.ceil(Math.min(...u)),xhi=Math.floor(Math.max(...u)),yhi=Math.floor(Math.max(...v))
        for(let y=Math.ceil(Math.min(...v));y<=yhi;y++)
            for(let x=xlo;x<=xhi;x++) {
                const s=((x-x0)*(y2-y0)-(y-y0)*(x2-x0))/det,t=((y-y0)*(x1-x0)-(x-x0)*(y1-y0))/det
                if(s< -1e-6||t< -1e-6||s+t>1.000001) continue
                const i=y*w+x
                if(src[j]<tag[i]) continue
                tag[i]=src[j]
                for(let q=0;q<3;q++)world[3*i+q]=(1-s-t)*src[j+10+q]+s*src[j+13+q]+t*src[j+16+q]
            }
    }
    const colors=[[120,135,160],[178,53,166],[255,156,70],[235,56,113],[92,38,245],[53,255,230]]
    for(let i=0;i<n;i++) rgba(charts,i,edge[i]?[255,253,80]:colors[tag[i]]||[20,16,38],1)
    save('work/'+name+'_zones.png',charts,w,h)
    return {tag,world,edge}
}
function bake(name){
    const wing=name==='wing', w=wing?1024:2048,h=1024,n=w*h
    const input='work/Servant_CastoriceServant_00_'+(wing?'Wing_Color':'Body_Color_A_L')+'.png'
    const src=ff(['-i',input,'-vf','scale='+w+':'+h+':flags=area','-pix_fmt','rgba','-f','rawvideo','pipe:1'])
    const {tag,edge,world}=atlas(name,w,h)
    const luma=new Float32Array(n),chroma=new Float32Array(n)
    for(let i=0;i<n;i++){
        const r=src[4*i],g=src[4*i+1],b=src[4*i+2]
        luma[i]=.26*r+.51*g+.23*b
        chroma[i]=r-g
    }
    for(let k=0;k<=5;k++){
        const values=luma.filter((_,i)=>tag[i]===k).sort()
        if(values.length)console.log(name,k,values.length,[0,.1,.25,.5,.75,.9,.95,.99,1].map(p=>Math.round(values[Math.floor(p*(values.length-1))])))
    }
    if(process.argv.includes('--charts'))return
    shade({name,w,h,n,tag,world,edge,src,luma,chroma,wing})
}
bake('body')
bake('wing')

function ramp(z,keys){
    if(z<=keys[0][0])return keys[0][1]
    for(let i=1;i<keys.length;i++) if(z<=keys[i][0]) {
        let [x,a]=keys[i-1],[y,b]=keys[i]
        return mix(a,b,(z-x)/(y-x))
    }
    return keys[keys.length-1][1]
}
function shade({name,w,h,n,tag,world,edge,src,luma,chroma,wing}) {
    const base=Buffer.alloc(n*4),glow=Buffer.alloc(n*4),dist=field(w,h,i=>tag[i]<0)
    const rim=field(w,h,i=>edge[i]>0)
    const boneRamp=[[43,[22,5,40]],[91,[59,16,106]],[150,[110,40,200]],[181,[155,101,227]],[214,[211,176,255]],[232,[230,200,255]]]
    const shaftRamp=[[68,[20,4,44]],[102,[42,15,87]],[136,[93,46,172]],[176,[172,128,235]],[225,[230,207,255]]]
    const filmRamp=[[90,[38,6,92]],[133,[73,19,173]],[164,[125,39,219]],[211,[182,85,246]],[235,[232,139,255]]]
    const black=[0,0,0]
    let count=0,active=0
    for(let i=0;i<n;i++){
        const k=tag[i],x=i%w,y=(i/w)|0
        if(k<0) continue
        const X=Math.abs(world[3*i]),Y=world[3*i+1],Z=world[3*i+2]
        const L=luma[i], c=chroma[i],sat=smooth(15,63,c)
        let high=0
        if(x>=3&&y>=3&&x<w-3&&y<h-3) {
            // Positive curvature of source luminance, for narrow painted ridges.
            for(const d of [3,3*w,2*w+2,2*w-2]) if(tag[i+d]===k&&tag[i-d]===k)
                high=Math.max(high,L-.5*(luma[i+d]+luma[i-d]))
        }
        let rgb,opacity,hot=0,em=black
        if(wing) {
            const membrane=k===1,r=dist[i]
            if(membrane) {
                const tip=smooth(1.5,7.2,X)
                const wave=smooth(18,55,c)*smooth(98,149,L)
                rgb=ramp(L,filmRamp)
                rgb=mix(rgb,[217,38,222],clip(.72*wave+.24*tip))
                const edge=1-smooth(.8,6,r)
                rgb=mix(rgb,[253,125,254],edge*.52)
                opacity=.35+.145*smooth(103,228,L)+.044*wave+.074*edge
                opacity=Math.min(.58,opacity)
                let bright=.66*edge+.20*(1-smooth(2,13,r))+.32*smooth(13,32,high)+.27*smooth(43,65,c)*smooth(144,181,L)
                hot=clip(bright*(.58+.42*smooth(117,208,L)))
                const cyan=smooth(215,234,L)*smooth(3,6,X)*.87
                em=mix([213,44,247],[89,226,255],cyan)
            } else {
                rgb=ramp(L,shaftRamp)
                opacity=.755+.05*smooth(82,166,L)
                const streak=smooth(6,23,high)*smooth(95,159,L),ext=(1-smooth(0,2.8,dist[i]))
                const vein=smooth(156,227,L)
                hot=Math.max(.44*streak,.43*vein,.23*ext*smooth(85,143,L),.32*sat)
                em=mix([173,47,255],[74,207,255],smooth(193,236,L)*.9)
            }
            opacity*=src[i*4+3]/255
        } else if(k===5) {
            // The original eye UV is a white disc. Shade that exact chart only.
            const a=(x+.5-45.02)/43.1,b=(y+.5-46)/43.1,rr=Math.hypot(a,b)
            const slit=(1-smooth(.03,.125,Math.abs(a)+.08*b*b))*(1-smooth(.4,.75,Math.abs(b)))
            const core=1-smooth(.32,.94,rr)
            rgb=mix(mix([242,50,215],[255,206,152],core),[71,8,124],slit*.95)
            hot=(1-.85*slit)*(.74+.26*core)
            em=mix([255,48,218],[255,194,112],core)
            opacity=.9
        } else {
            const soft=(k===1||k===2||k===3), jewel=(k===4),tint=smooth(14,63,c)
            const porcelain=smooth(102,224,L)
            rgb=ramp(L+Math.min(7,high*.19),boneRamp)
            rgb=mix(rgb,ramp(L,[[60,[55,8,102]],[148,[135,28,201]],[196,[202,69,225]],[234,[245,180,255]]]),.80*tint)
            if(soft||sat>.64) opacity=.45+.22*porcelain+.05*smooth(1,11,Math.min(dist[i],rim[i]))
            else opacity=.78+.12*porcelain
            const ridge=smooth(6,26,high)*smooth(154,214,L)
            const ivory=smooth(207,232,L)
            const chest=(k===2|| (Z>.71&&Z<1.34&&Y>-.45&&Y<.8&&X<.72))
            const crack=chest?Math.max((1-smooth(0,4.8,dist[i]))*smooth(95,176,L),smooth(4,19,high)*smooth(95,184,L),smooth(186,231,L)*.64):0
            const crest=jewel?.56*smooth(193,225,L):0
            hot=Math.max(.25*ivory,.39*ridge,.54*crack,crest)
            if(chest)hot*=1.-.28*porcelain
            em=mix([184,56,255],[251,103,224],chest?.96:tint)
            if(ivory>.65)em=mix(em,[245,166,243],.49*ivory)
        }
        rgba(base,i,rgb,opacity)
        if(hot>.038) {rgba(glow,i,scale(em,hot),hot);active++}
        count++
    }
    // Guard bands prevent bilinear seams. No luminous grey is written outside the emission mask.
    const fill=Uint8Array.from(tag,v=>v>=0)
    for(let step=1;step<=4;step++){
        for(let i=0;i<n;i++) if(!fill[i]){
            let best=-1
            for(const a of [i-w,i+w,i-1,i+1,i-w-1,i-w+1,i+w-1,i+w+1]) {
                if(fill[a]&&fill[a]<=step&&Math.abs(a%w-i%w)<2){best=a;break}
            }
            if(best<0)continue
            for(let j=0;j<4;j++){
                base[i*4+j]=base[best*4+j]
                if(step<=2)glow[i*4+j]=glow[best*4+j]
            }
            fill[i]=step+1
        }
    }
    if(!wing) for(let i=0;i<n;i++)if(!fill[i])rgba(base,i,ramp(luma[i],boneRamp),.81)
    console.log('emission on occupied UV %',100*active/count)
    save(target+'pollux_'+name+'_spectral.png',base,w,h)
    save(target+'pollux_'+name+'_glow.png',glow,w,h)
}

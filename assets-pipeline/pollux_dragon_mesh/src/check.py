"""Validate the artifact as read from disk, sample hinge animation, build a deterministic resources ZIP and write the manifest."""
import json,hashlib
from model import *
from export_mesh import partition,arrays
from preview import VIEWS
from PIL import Image
from itertools import product

def sha(data):return hashlib.sha256(data).hexdigest()
def rel(f):return f.relative_to(ROOT).as_posix()
def vec(v):return np.round(v,10).tolist()
def bounds(x):return {'min':vec(x.min(0)),'max':vec(x.max(0))}
def counts(m):
    return {MATERIALS[int(a)]:int(b) for a,b in zip(*np.unique(m,return_counts=True))}
def motion(part,body):
    i=part.id
    if i==1:angles=[(x,0,0) for x in np.arange(0.,22.1,.5)]
    elif i==4:angles=[(x,y,0) for x,y in product(np.arange(-3.,3.1,.5),np.arange(-7.,7.1,.5))]
    else:angles=[(0,0,z*(1 if i==2 else -1)) for z in np.arange(-58.,28.1,.5)]
    ar,_=face_stats(part.bind,part.norm,part.f)
    cut=part.lock
    nearest=cKDTree(body.bind).query(part.bind[cut])[1]
    gap=0.;hard=0.;ratio=1.;mind=1.
    for angle in angles:
        v,n=part.pose(angle)
        areas,dp=face_stats(v,n,part.f)
        gap=max(gap,float(np.linalg.norm(v[cut]-body.bind[nearest],axis=1).max()))
        hard=max(hard,float(np.linalg.norm(part.pos[cut]@rotate(angle)-part.pos[cut],axis=1).max()))
        ratio=min(ratio,float((areas/ar).min()));mind=min(mind,float(dp.min()))
    assert gap<1e-6 and ratio>0 and mind>0
    return dict(samples=len(angles),locked_vertices=int(cut.sum()),blended_vertices=int(((part.w>0)&(part.w<1)).sum()),
                blend_radius_mc=RADII[i],max_seam_gap_mc=gap,rigid_only_max_gap_mc=hard,min_area_ratio=ratio,min_face_normal_cosine=mind)

def textures(p):
    stats={}
    for f in sorted(TEX.glob('*.png')):
        img=Image.open(f)
        wing='_wing_' in f.name;glow='_glow' in f.name
        assert img.mode=='RGBA' and img.size==((1024,1024) if wing else (2048,1024))
        px=np.asarray(img)
        a=px[:,:,3];black=(px[:,:,:3]==0).all(2)
        st=dict(size=list(img.size),mode=img.mode,alpha_u8=[int(a.min()),int(a.max())],
                black_rgb_fraction=round(float(black.mean()),9),transparent_pixels=int((a==0).sum()))
        st['nonblack_pixels_at_alpha_zero']=int((~black&(a==0)).sum())
        if glow:
            assert st['nonblack_pixels_at_alpha_zero']==0 and np.array_equal(black,a==0)
            assert black.mean()>.7
            if not wing:
                eyes=p.uv[p.faces[p.mat==1]].mean(1)
                x,y=(eyes*img.size).astype(int).T
                assert np.all(~black[y,x])
                st['eye_faces_with_emission_at_centroid']=int((~black[y,x]).sum())
        else:
            tt=p.faces[(p.mat==2) if wing else (p.mat!=2)]
            uvs=p.uv[tt]; uv=np.concatenate((uvs.reshape(-1,2),uvs.mean(1)))
            x,y=(uv*img.size-.5).astype(int).T
            samples=np.concatenate([a[y+dy,x+dx] for dx,dy in product(range(2),repeat=2)])
            st['rgba_bilinear_taps_at_corners_and_centroids']=len(samples)
            st['alpha_u8_at_these_taps']=[int(samples.min()),int(samples.max())]
            assert samples.min()>=88
        stats[f.name]=st
    assert len(stats)==4
    return stats

def package():
    paths=sorted(x for x in EXPORT.rglob('*') if x.is_file())
    assert len(paths)==10
    out=ROOT/'pollux_dragon_neoforge_1.21.1.zip'
    with zipfile.ZipFile(out,'w') as archive:
        for f in paths:
            zinfo=zipfile.ZipInfo('assets/castorice_scythe/'+f.relative_to(EXPORT).as_posix())
            archive.writestr(zinfo,f.read_bytes(),compress_type=zipfile.ZIP_DEFLATED,compresslevel=9)
    with zipfile.ZipFile(out) as z:
        assert z.testzip() is None and len(z.namelist())==10
        for f in paths:
            assert z.read('assets/castorice_scythe/'+f.relative_to(EXPORT).as_posix())==f.read_bytes()
    return paths+[out]

def main():
    p=Pollux(); meshes=load()
    tri,uv,fix,bad=arrays(p)
    owner=partition(p)
    _,unflipped=face_stats(p.mc,p.norm,p.faces)
    pos,n,tex,mat,faces=assemble(meshes)
    assert len(faces)==len(p.faces)==34780 and len(p.pos)==31218 and len(p.bones)==165
    assert counts(mat)=={'body':27348,'eyes':224,'wings':7208}
    alpha=np.asarray(Image.open(WORK/Path(p.tex[1].replace('\\','/')).name))[:,:,3]
    source_files=[WORK/'Pollux.pmx']+sorted(WORK.glob('Servant*.png'))
    report={
      'asset':'死龙·玻吕刻斯 / Pollux', 'minecraft':'1.21.1', 'loader':'NeoForge', 'namespace':'castorice_scythe',
      'source':dict(archive=ZIP.name,archive_sha256=sha(ZIP.read_bytes()),
                    sha256={x.name:sha(x.read_bytes()) for x in source_files},
                    vertices=len(p.pos),triangles=len(p.faces),bones=len(p.bones),unreferenced_vertices=len(p.pos)-len(np.unique(p.faces)),
                    wing_alpha_u8_histogram={str(a):int(b) for a,b in zip(*np.unique(alpha,return_counts=True))},
                    wing_alpha_note='原图没有透明孔。保留翼面几何轮廓，依照 UV 岛、原图明暗和色度生成翼骨与翼膜透明度，乘回原 Alpha。'),
      'transform':dict(origin_pmx=[0,44.05,-4.68],axis_scale=[.042,.042,-.042],forward='+Z',up='+Y',
          uv_obj=['u_pmx','1-v_pmx'],uv_renderer=['u_obj','1-v_obj'],winding='CCW',source_corner_order_zero_based=[0,2,1],
          negative_dot_faces_if_source_index_order_kept=int((unflipped<0).sum()),corrected_normal_corners=int(bad.sum()),
          local_rule='local_mc = transform(pmx_vertex) - pivot_mc. Use pivot_mc for assembly. raw_bone_mc is for reference only.'),
      'assembled':dict(vertices=len(pos),triangles=len(faces),material_triangles=counts(mat),aabb_mc=bounds(pos),
          wingspan_mc=float(np.ptp(pos[:,0])),ultimate_scale=2.15,wingspan_blocks_at_2_15=float(np.ptp(pos[:,0])*2.15),
          aabb_at_2_15=bounds(pos*2.15),uv_obj_bounds=bounds(np.vstack([m.uv for m in meshes]))),
      'pivots_mc':{k:vec(v) for k,v in zip(NAMES,PIVOTS)},
      'breath_origin_mc':vec(mouth(0)),
      'breath':dict(space='assembled model before entity translation, yaw, pitch and uniform scale',basis='midpoint of paired forward lip vertices on bones 36 and 25',
        upper_lip_mc=vec(UPPER),lower_lip_bind_mc=vec(LOWER),lower_lip_jaw_local=vec(LOWER-PIVOTS[1]),
        closed_mc=vec(mouth(0)),jaw_x_22deg_mc=vec(mouth(22)),closed_scaled_2_15=vec(mouth(0)*2.15),
        formula='0.5 * (upper_lip_mc + jaw_pivot_mc + Rx(jaw_degrees) * lower_lip_jaw_local)'),
      'parts':{},'motion_checks':{},'textures':textures(p),
      'animation':dict(step_degrees=.5,angle_limits_degrees={'jaw_x':[0,22],'left_z':[-58,28],'right_z':[-28,58],'tail_x':[-3,3],'tail_y':[-7,7]},
        seam='Shared vertices locked at 1e-6 MC. Lerp rest and rotated positions by smoothstep(0, radius, distance to nearest locked point). Normalize blended normals.'),
      'validation':{'offline':True,'game_launched':False,'iris_complementary_tested':False,
                    'java':'JDK 21 / NeoForge 21.1.268 on isolated copy, real OBJ parser and vertex submission test',
                    'preview_method':'Offline OBJ readback, depth-sorted translucency, separate additive RGB and simulated bloom. Voxel meadow is procedural.'},
      'renders':{},
    }
    for i,m in enumerate(meshes):
        s=owner==i
        assert np.array_equal(m.mat,p.mat[s])
        err=np.max(abs(m.bind[m.f]-p.mc[tri[s]]))
        uerr=np.max(abs(m.uv[m.f]-uv[tri[s]]))
        nerr=np.max(abs(m.norm[m.f]-fix[s]))
        a,cos=face_stats(m.bind,m.norm,m.f)
        x=m.bind[m.f]
        fn=unit(np.cross(x[:,1]-x[:,0],x[:,2]-x[:,0]))
        orientation=np.einsum('ijk,ik->ij',m.norm[m.f],fn)
        norm_error=np.max(abs(np.linalg.norm(m.norm,axis=1)-1))
        assert err<5.01e-10 and uerr<5.01e-10 and nerr<5.01e-10
        assert orientation.min()>0 and a.min()>0 and norm_error<1e-8 and m.uv.min()>=0 and m.uv.max()<=1
        st=dict(file=rel(m.file),bone_index=BONES[i],bone=p.bones[BONES[i]][1],pivot_mc=vec(m.pivot),
            raw_bone_mc=vec(p.bp[BONES[i]]),vertices=len(m.pos),triangles=len(m.f),material_triangles=counts(m.mat),
            aabb_local=bounds(m.pos),aabb_mc=bounds(m.bind),min_triangle_area_mc2=float(a.min()/2),
            degenerate_faces=int((a==0).sum()),reversed_faces=int((cos<=0).sum()),min_corner_normal_cosine=float(orientation.min()),
            normal_max_length_error=float(norm_error),roundtrip_max_position_error=float(err),roundtrip_max_uv_error=float(uerr))
        report['parts'][m.name]=st
        if i:report['motion_checks'][m.name]=motion(m,meshes[0])
        print(m.name,len(m.pos),len(m.f),err,uerr)
    for bone,lip in [(25,LOWER),(36,UPPER)]:
        sub=p.mc[p.dominant==bone]
        assert np.linalg.norm(sub[sub[:,2]==sub[:,2].max()].mean(0)-lip)<1e-7
    report['validation']['part_pose_samples']=sum(v['samples'] for v in report['motion_checks'].values())
    report['validation']['max_seam_gap_mc']=max(v['max_seam_gap_mc'] for v in report['motion_checks'].values())
    report['validation']['degenerate_faces']=0;report['validation']['reversed_faces']=0
    report['validation']['corners_compared']=int(faces.size)
    mtl=(OBJ/'pollux_dragon.mtl').read_text('ascii').splitlines()
    assert [s.split()[1] for s in mtl if s.startswith('newmtl ')]==MATERIALS
    for s in mtl:
        if s.startswith('map_Kd '):assert (OBJ/s.split()[1]).is_file()
    paths=package()
    for name,az,el,size,*args in VIEWS:
        path=ROOT/'renders'/(name+'.png')
        img=Image.open(path);assert img.size==size;img.verify()
        report['renders'][path.name]=dict(size=size,azimuth_deg=az,elevation_deg=el,pose_degrees=args[0] if args else {},
            scale=2.15 if name=='04_meadow' else 1,global_pitch_deg=6 if name=='04_meadow' else 0)
        paths.append(path)
    paths+=list((ROOT/'integration').glob('*'))+[ROOT/'README.md']
    paths+=[x for x in (ROOT/'src').glob('*') if x.is_file() and x.suffix in ('.py','.cjs')]
    report['hash_base']='projects/pollux_dragon_mesh/ (all exported files, renders, resource ZIP, integration, guide and build scripts. Excludes this manifest and scratch work/.)'
    report['files_sha256']={rel(x):sha(x.read_bytes()) for x in sorted(paths)}
    checks=ROOT/'checks';checks.mkdir(exist_ok=True)
    out=checks/'neoforge_1.21.1.json'
    out.write_text(json.dumps(report,ensure_ascii=False,indent=2,allow_nan=False)+'\n',encoding='utf-8')
    assert all(sha((ROOT/f).read_bytes())==v for f,v in json.loads(out.read_text('utf-8'))['files_sha256'].items())
    print('PASS',report['validation'],len(report['files_sha256']),'hashes')
if __name__=='__main__':main()

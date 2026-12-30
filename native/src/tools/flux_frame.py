#!/usr/bin/env python3
"""Writes the frame of Radiante Flux, the "ray_query" section of radiante-pt's configs.json: its settings, passes, images
and buffers, and the script that runs them. Change the frame here and run it; the section is never edited by hand.

    python native/src/tools/flux_frame.py

What each pass does is told at the top of its shader (world/flux/) and in docs/dev/flux.md."""
import json
import re
from pathlib import Path

CONFIG = Path(__file__).resolve().parents[1] / "shader/world/ray_tracing/internal/radiante-pt/configs.json"
s = CONFIG.read_text(encoding="utf-8")
i = s.find(',\n    "ray_query": {')
if i >= 0:
    s = s[:i] + "\n}\n"

# Settings of Flux's own, after the path tracer's: how much it does, never what.
OWN = [
    ("flux_full_light", "bool", "render_pipeline.false"),  # soft light for every pixel rather than one of four
    ("flux_gather_rays", "int_range:1-2", "1"),
    ("flux_cache_updates", "int_range:4-128", "32"),  # faces of the world given light a frame, in 1024
    ("flux_sharp_reflections", "bool", "render_pipeline.true"),  # a ray to the sun from what a mirror shows
    ("flux_raw_light", "bool", "render_pipeline.false"),  # left as it was found, for Ray Reconstruction (not a player's setting)
]
listed = json.loads(s)["attributes"]
for name, kind, default in OWN:
    full_name = "render_pipeline.module.ray_tracing.attribute." + name
    if any(a["name"] == full_name for a in listed):
        continue
    entry = json.dumps({"name": full_name, "type": kind, "default_value": default, "define": name.upper()}, indent=4)
    entry = "\n".join("        " + line for line in entry.split("\n"))
    end = s.index('\n    ],\n    "textures"')
    s = s[:end] + ",\n" + entry + s[end:]

full='(RENDER_WIDTH + 7) / 8','(RENDER_HEIGHT + 7) / 8'; half='(RENDER_WIDTH * (1 + FLUX_FULL_LIGHT) + 15) / 16','(RENDER_HEIGHT * (1 + FLUX_FULL_LIGHT) + 15) / 16'
faces='FLUX_CACHE_UPDATES * 2','8' # of eight by eight: FLUX_CACHE_UPDATES times 1024
half_picture='(RENDER_WIDTH + 15) / 16','(RENDER_HEIGHT + 15) / 16'
air='(RENDER_WIDTH + 95) / 96','(RENDER_HEIGHT + 95) / 96','16' # FLUX_AIR_CELL * 8, FLUX_AIR_SLICES
S,Li,So,F,Sh='flux_state','flux_light','flux_soft','flux_frame','flux_shade'
Cl,Do,Cs='flux_clouds','flux_cloud_dome','flux_cloud_shade' # the volumetric clouds (flux_clouds.glsl), a pixel each without them
KEPT={S,Li,So,F,Sh,Cl,'flux_air_light'}
FA,AS,WK='flux_faces','flux_asks','flux_work'
ASKS=([FA,AS],[FA,AS]) # reads the faces' light and asks for it
guides=['out:normal_roughness','out:motion_vector','out:linear_depth','out:first_hit_depth']
def P(name,file,inp,out,size=full,defs=None,bufs=None):
    d={'type':'compute','name':name,'inputs':{'images':inp},'outputs':{'images':out},'compute':'world/flux/'+file+'.comp','gx':size[0],'gy':size[1],'gz':size[2] if len(size)>2 else '1'}
    if bufs: d['inputs']['buffers']=bufs[0]; d['outputs']['buffers']=bufs[1]
    # What the pass only reads (flux_state.glsl).
    defs={**(defs or {}),**{i.upper()+'_READ':'1' for i in inp if i in KEPT and i not in out}}
    if defs: d['definitions']=defs
    return d
passes=[
 P('flux_frame','frame',['trans_lut','sky_cube'],[F],('1','1')),
 P('flux_camera','camera',[],[S,Li]),
 P('flux_fall','fall',['sky_cube',S],['radiante_weather_layer']),
 P('flux_through','through',['sky_cube',F],[S,Li],full,None,ASKS),
 P('flux_trace','trace',[],[S]),
 P('flux_trace_last','trace',[],[S],full,{'FLUX_LAST_TURN':'1'}),
 P('flux_wet','wet',['sky_cube',F],[S,Li]),
 P('flux_carve','carve',[F],[S]),
 P('flux_carve_smooth','carve',[F],[S],full,{'FLUX_SMOOTH':'1'}),
 P('flux_snow','weather',[S],[Li],full,{'FLUX_SNOW':'1'}),
 P('flux_rain','weather',[S],[Li]),
 P('flux_surface','surface',['sky_cube',F],[S,Li]),
 P('flux_motion','motion',[S],guides),
 P('flux_mirror','mirror',[],[S,Li]),
 P('flux_mirrored','mirrored',['sky_cube',F,Cs],[S,Li],full,None,ASKS),
 P('flux_mirror_sun','mirror_sun',[F,S],[Li]),
 P('flux_cloud_shade','cloud_shade',['trans_lut','sky_cube'],[Cs],('16','16')),
 P('flux_cloud_dome','clouds',['trans_lut','sky_cube'],[Do],('8','8'),{'FLUX_DOME':'1'}),
 P('flux_clouds','clouds',['trans_lut','sky_cube',S],[Cl],half_picture),
 P('flux_over','over',['trans_lut','sky_cube',Cl,Do],[S,Li]),
 P('flux_sky','sky',['trans_lut','sky_cube',F],[S,Li]),
 P('flux_guides','guides',[S,Li],['out:diffuse_albedo_metallic','out:specular_albedo','out:specular_hit_depth']),
 P('flux_sun','sun',[F,S,Cs],[Li]),
 P('flux_sun_settle','sun_settle',['out:motion_vector',F,S,Li,So],[Sh]),
 P('flux_lamps','lamps',[S],[So],half,None,(['light_grid_resolved'],['light_grid_feedback'])),
 P('flux_bounce','bounce',[],[S,So],half),
 P('flux_gather','gather',['sky_cube',F,Cs],[S,So],half,None,ASKS),
 P('flux_bounce_2','bounce',[],[S,So],half,{'FLUX_TURN':'1'}),
 P('flux_gather_2','gather',['sky_cube',F,Cs],[S,So],half,{'FLUX_TURN':'1'},ASKS),
 P('flux_ask_begin','ask_begin',[],[],('1','1'),None,([AS],[AS])),
 P('flux_face_sun','face_sun',[F],[],faces,None,([FA,AS],[WK])),
 P('flux_face_lamp','face_lamp',[],[],faces,None,(['light_grid_resolved',FA],[WK])),
 P('flux_face_bounce','face_bounce',[],[],faces,None,([FA],[WK])),
 P('flux_face_gather','face_gather',['sky_cube',F,Cs],[],faces,None,([WK,FA,AS],[FA,AS])),
 P('flux_settle','settle',['out:motion_vector',F,S],[So],half,None,ASKS),
 P('flux_smooth_1','smooth',[],[So],half),
 P('flux_smooth_2','smooth',[],[So],half,{'FLUX_STEP':'2','FLUX_FROM':'FLUX_SOFT_B','FLUX_TO':'FLUX_SOFT_A'}),
 P('flux_smooth_3','smooth',[],[So],half,{'FLUX_STEP':'4'}),
 P('flux_outline','outline',[],[S]),
 P('flux_air','air',[F,S,Cs],['flux_air_light'],air),
 P('flux_air_sum','air_sum',['sky_cube',F,'flux_air_light'],['flux_air'],air[:2]),
 P('flux_finish','finish',['sky_cube',F,S,Li,So,Sh,'flux_air'],['out:radiance','post_star_cloud_transmittance']),
 P('flux_debug','debug',['sky_cube',F,S,Li,So,Sh,'flux_air','out:motion_vector'],['radiante_debug_view']),
 P('flux_meter','meter',[F,S,Li,So,Sh],[],('3','2')),
]+[{'type':'full_screen','name':f'flux_sky_face_{n}','fragment':'sky_cube/sky_cube.frag','inputs':{'images':['trans_lut']},'outputs':{'images':['sky_cube']},'target':'sky_cube','face':n} for n in range(6)]
def T(name,fmt,w,h,binding,depth=None):
    d={'name':name,'type':'intermediate','shared':True}
    if depth: d['dimension']='2d_array'
    d.update({'format':fmt,'width':w,'height':h})
    if depth: d['depth']=depth
    d['storage_binding']=binding
    return d
W,H='RENDER_WIDTH','RENDER_HEIGHT'
def G(name,storage,sampled=None):
    d={'name':name,'type':'intermediate','shared':True,'dimension':'3d','format':'R16G16B16A16_SFLOAT','width':'floor((RENDER_WIDTH + 11) / 12)','height':'floor((RENDER_HEIGHT + 11) / 12)','depth':32,'storage_binding':storage}
    if sampled: d.update({'sampled_binding':sampled,'filter':'linear','address_mode':'clamp_to_edge'})
    return d
frame={
 # One for all the frames under way, as it is drawn a face a frame.
 'textures':[{'name':'sky_cube','type':'intermediate','shared':True,'dimension':'cube','format':'R16G16B16A16_SFLOAT','width':128,'height':128,'sampled_binding':2},
             T(S,'R32G32B32A32_UINT',W,H,56,6),T(Li,'R16G16B16A16_SFLOAT',W,H,57,3),T(F,'R32G32B32A32_SFLOAT',4,1,58),
             T(So,'R16G16B16A16_SFLOAT','if(FLUX_FULL_LIGHT, RENDER_WIDTH, floor((RENDER_WIDTH + 1) / 2))','if(FLUX_FULL_LIGHT, RENDER_HEIGHT, floor((RENDER_HEIGHT + 1) / 2))',59,8),
             T(Sh,'R16G16B16A16_SFLOAT','if(FLUX_RAW_LIGHT, 1, RENDER_WIDTH)','if(FLUX_RAW_LIGHT, 1, RENDER_HEIGHT)',63,2),
             T(Cl,'R16G16B16A16_SFLOAT','if(VPT_CLOUD_MODE == 2, floor((RENDER_WIDTH + 1) / 2), 1)','if(VPT_CLOUD_MODE == 2, floor((RENDER_HEIGHT + 1) / 2), 1)',8,2),
             {**T(Do,'R16G16B16A16_SFLOAT','if(VPT_CLOUD_MODE == 2, 256, 1)','if(VPT_CLOUD_MODE == 2, 256, 1)',9),'sampled_binding':10,'filter':'linear','address_mode':'clamp_to_edge'},
             {**T(Cs,'R16G16B16A16_SFLOAT','if(VPT_CLOUD_MODE == 2, 128, 1)','if(VPT_CLOUD_MODE == 2, 128, 1)',11),'sampled_binding':12,'filter':'linear','address_mode':'repeat'},
             G('flux_air_light',60),G('flux_air',61,62)],
 # Two grids of 64 by 32 by 64 cells, six sides each, 32 bytes a side; what was asked for, by turns; and work under way.
 'buffers':[{'name':FA,'type':'intermediate','shared':True,'size':str(2*64*32*64*6*32),'binding':27},
            {'name':AS,'type':'intermediate','shared':True,'size':str(16+2*262144*4),'binding':28},
            {'name':WK,'type':'intermediate','shared':True,'size':'FLUX_CACHE_UPDATES * 1024 * 80','binding':29}],
 'passes':passes,
 'execution':{'global_variables':[{'VPT_TRANS_LUT_READY':False},{'FLUX_SKY_READY':False},{'FLUX_SKY_FACE':0}],'commands':
   [{'if_else':{'condition':'!VPT_TRANS_LUT_READY','then':[{'pass':'trans_lut'},{'assign':{'VPT_TRANS_LUT_READY':True}}],'else':[]}},{'if_else':{'condition':'!FLUX_SKY_READY','then':[{'pass':'sky_cube'},{'assign':{'FLUX_SKY_READY':True}}],
     'else':[{'if_else':{'condition':f'FLUX_SKY_FACE == {n}','then':[{'pass':f'flux_sky_face_{n}'}]}} for n in range(6)]}},
    {'assign':{'FLUX_SKY_FACE':'(FLUX_SKY_FACE + 1) % 6'}},{'pass':'flux_frame'},{'pass':'flux_ask_begin'},{'pass':'flux_camera'},{'pass':'flux_fall'},
    {'if_else':{'condition':'VPT_CLOUD_MODE == 2','then':[{'pass':'flux_cloud_shade'}],'else':[]}}]
   +[{'pass':n} for turn in range(3) for n in('flux_through','flux_trace_last' if turn==2 else 'flux_trace')]
   +[{'pass':n} for n in('flux_wet','flux_carve','flux_carve_smooth','flux_snow','flux_rain','flux_surface','flux_motion','flux_sun','flux_mirror','flux_mirrored')]
   +[{'if_else':{'condition':'FLUX_SHARP_REFLECTIONS != 0','then':[{'pass':'flux_mirror_sun'}],'else':[]}}]
   +[{'if_else':{'condition':'VPT_CLOUD_MODE == 2','then':[{'pass':'flux_cloud_dome'},{'pass':'flux_clouds'}],'else':[]}},{'pass':'flux_over'}]
   +[{'pass':'flux_sky'},{'if_else':{'condition':'FLUX_RAW_LIGHT == 0','then':[{'pass':'flux_sun_settle'}],'else':[{'pass':'flux_guides'}]}},{'pass':'flux_lamps'}]
   +[{'if_else':{'condition':'VPT_ADAPTIVE_LIGHT_GRID != 0','then':[{'pass':'light_grid_resolve'}],'else':[]}}]
   +[{'pass':'flux_bounce'},{'pass':'flux_gather'},{'if_else':{'condition':'FLUX_GATHER_RAYS > 1','then':[{'pass':'flux_bounce_2'},{'pass':'flux_gather_2'}],'else':[]}}]
   +[{'pass':n} for n in('flux_face_sun','flux_face_lamp','flux_face_bounce','flux_face_gather')]
   +[{'if_else':{'condition':'FLUX_RAW_LIGHT == 0','then':[{'pass':n} for n in('flux_settle','flux_smooth_1','flux_smooth_2','flux_smooth_3')],'else':[]}}]
   +[{'pass':n} for n in('flux_outline','flux_meter','flux_air','flux_air_sum','flux_finish')]
   +[{'if_else':{'condition':'RADIANTE_DEBUG_VIEW != 0','then':[{'pass':'flux_debug'}],'else':[]}}]}}
text=json.dumps(frame,indent=4)
text='\n'.join('    '+l if k else l for k,l in enumerate(text.split('\n')))
s=s.rstrip(); assert s.endswith('}'); s=s[:-1].rstrip()+',\n    "ray_query": '+text+'\n}\n'
c=json.loads(s)
CONFIG.write_text(s,encoding='utf-8',newline='\n')
print(len(c['ray_query']['passes']),'passes,',len(c['attributes']),'settings')

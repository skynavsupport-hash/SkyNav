// 3D flight lines for the live pages: tracks drawn in the air at their altitude (deck.gl, loaded only
// when 3D is switched on). Each page gives tracks as {path:[[lon,lat,alt]...], head:[lon,lat,alt], color:[r,g,b], label}.
// Written without template literals because it is embedded in page templates in index.js.
import { GLIDER3D } from "./glider3d.js";
import { CUSPOTS } from "./cloudspots.js";
export const LIVE3D = GLIDER3D + CUSPOTS + String.raw`
EXAG3D=1;   // true-scale terrain so the tracks sit at the right height over it
var ov3=null;
function ensureDeck(cb){
  if(window.deck && window.deck.MapboxOverlay) return cb();
  var sc=document.createElement('script'); sc.src='/lib/deck.gl-9.4.1/dist.min.js'; sc.onload=cb;
  document.head.appendChild(sc);
}
function hexRgb(c){ var x=parseInt(String(c).slice(1),16); return [(x>>16)&255,(x>>8)&255,x&255]; }
// the tube pieces of a list of tracks (kept per track and per list, so an unchanged track isn't rebuilt every frame)
var TUBES=new WeakMap(), TUBELISTS=new WeakMap();
function rgbArr(c){ if(Array.isArray(c)) return c; if(c[0]==='#') return hexRgb(c); var m=c.match(/\d+/g); return [+m[0],+m[1],+m[2]]; }
function tubesOf(tracks){
  var L=TUBELISTS.get(tracks); if(L) return L; L=[];
  tracks.forEach(function(t){ var c=TUBES.get(t);
    if(!c){ c=[]; var p=t.path;
      for(var i=1;i<p.length;i++){ var a=p[i-1], b=p[i]; if(a[0]===b[0]&&a[1]===b[1]) continue;
        c.push(tubeSeg({lon:a[0],lat:a[1]},{lon:b[0],lat:b[1]},a[2],b[2],{color:t.vs&&t.vs[i]!=null?rgbArr(liftCol(t.vs[i])):t.color})); }
      TUBES.set(t,c); }
    for(var k=0;k<c.length;k++) L.push(c[k]); });
  TUBELISTS.set(tracks,L); return L;
}
function liveTubeW(pvm){
  if(pvm) return 1.5;
  var mpp=78271.5*Math.cos(map.getCenter().lat*Math.PI/180)/Math.pow(2,map.getZoom());
  return Math.pow(1.3,Math.round(Math.log(Math.max(1.5,Math.min(80,5*mpp)))/Math.log(1.3)));
}
// ---- Clouds in 3D, as on the replay page: from today's forecast (Open-Meteo) on a 5 × 5 grid around the pilots
// (about 30 km across), this hour. Only on a cumulus day there (the model has low cloud, or its thermals reach its
// cloud base: the app's "not blue"), scattered where the model has them; and over each thermal pilots climbed in
// the last 30 min (the live thermals), a cloud where its column reaches the base, carried downwind. The base: the
// forecast's (temperature and dew point near the ground), never below the highest pilot. The forecast knows how much
// cloud there is around, not where each cloud is: apart from those over thermals, the clouds show the sky's look.
var LC={grid:null, key:'', busy:false, img:null};
function lcImg(){
  if(LC.img) return LC.img;
  var c=document.createElement('canvas'); c.width=256; c.height=128; var g=c.getContext('2d');
  [[128,78,52],[82,88,38],[176,86,40],[108,58,40],[152,60,36],[60,98,26],[198,98,26]].forEach(function(b){
    var r=g.createRadialGradient(b[0],b[1],b[2]*0.2,b[0],b[1],b[2]);
    r.addColorStop(0,'rgba(255,255,255,0.95)'); r.addColorStop(0.6,'rgba(250,250,252,0.75)'); r.addColorStop(1,'rgba(240,242,246,0)');
    g.fillStyle=r; g.beginPath(); g.arc(b[0],b[1],b[2],0,2*Math.PI); g.fill(); });
  g.globalCompositeOperation='source-atop'; var u=g.createLinearGradient(0,70,0,128); u.addColorStop(0,'rgba(0,0,0,0)'); u.addColorStop(1,'rgba(120,128,140,0.35)');
  g.fillStyle=u; g.fillRect(0,0,256,128); g.globalCompositeOperation='destination-out'; g.fillRect(0,116,256,12);
  return (LC.img=c.toDataURL());
}
function lcRnd(seed){ var x=Math.sin(seed*12.9898)*43758.5453; return x-Math.floor(x); }
function lcFetch(lat,lon){
  var key=lat.toFixed(1)+','+lon.toFixed(1)+'|'+new Date().toISOString().slice(0,13);
  if(LC.key===key || LC.busy) return; LC.busy=true;
  var N=5, d=0.15, lats=[], lons=[];
  for(var i=0;i<N;i++) for(var j=0;j<N;j++){ lats.push((lat-d+2*d*(i+0.5)/N).toFixed(3)); lons.push((lon-d+2*d*(j+0.5)/N).toFixed(3)); }
  // SkyNav's own forecast first (the server: no Open-Meteo limits in India), Open-Meteo itself if that fails
  var qs='?latitude='+lats.join(',')+'&longitude='+lons.join(',')+'&hourly=temperature_2m,dew_point_2m,cloud_cover_low,boundary_layer_height&forecast_days=1&timeformat=unixtime&timezone=GMT';
  var direct=function(){ return fetch('https://api.open-meteo.com/v1/forecast'+qs); };
  (/^https?:$/.test(location.protocol)?fetch('/om/forecast'+qs).then(function(r){ return r.ok?r:direct(); },direct):direct())
    .then(function(r){ return r.ok?r.json():null; }).then(function(j){
      LC.busy=false; if(!j) return; LC.key=key;
      var arr=Array.isArray(j)?j:[j];
      LC.grid={cell:2*d/N, pts:arr.filter(function(o){ return o&&o.hourly&&o.hourly.time; }).map(function(o){ return {lat:o.latitude, lon:o.longitude, el:o.elevation||0, H:o.hourly}; })};
      if(typeof lastTracks3d!=='undefined' && lastTracks3d) draw3d(lastTracks3d);
    }).catch(function(){ LC.busy=false; });
}
function liveClouds(tracks){
  var heads=tracks.filter(function(t){ return t.head; });
  if(!heads.length) return [];
  var cla=0, clo=0, hi=-Infinity; heads.forEach(function(t){ cla+=t.head[1]; clo+=t.head[0]; hi=Math.max(hi,t.head[2]||0); });
  cla/=heads.length; clo/=heads.length; lcFetch(cla,clo);
  var G=LC.grid; if(!G) return [];
  var now=Date.now(), hr=Math.floor(now/3600000), out=[], pts=[], raised=false;
  // the wind from pilots' recent thermals (their drift), for carrying each cloud downwind of its trigger
  var we=0, wn=0, wc=0; (typeof pubTh!=='undefined'?pubTh:[]).forEach(function(t){ if(t.age<=3600 && t.we!=null && t.wn!=null){ we+=t.we; wn+=t.wn; wc++; } });
  var wNow=wc?{e:we/wc, n:wn/wc}:null;
  // the field of clouds only changes with the hour, the forecast, the highest pilot (100 m steps) and the terrain loading
  var ready=cuElev(clo,cla)!==null, ck=hr+'|'+LC.key+'|'+Math.round(hi/100)+'|'+ready+'|'+(wNow?Math.round(wNow.e)+','+Math.round(wNow.n):'-');
  if(LC.cache && LC.cache.k===ck){ out=LC.cache.out.slice(); pts=LC.cache.pts; }
  else {
  G.pts.forEach(function(p,pi){
    var H=p.H, i=0, best=Infinity; H.time.forEach(function(t,k){ var dd=Math.abs(t*1000-now); if(dd<best){ best=dd; i=k; } });
    var cov=H.cloud_cover_low[i], T=H.temperature_2m[i], Td=H.dew_point_2m[i], blh=H.boundary_layer_height?H.boundary_layer_height[i]:null;
    if(T==null || Td==null) return;
    var fb=p.el+Math.max(300,Math.min(4000,125*(T-Td)));
    var base=Math.max(fb, hi+100); if(hi+100>fb) raised=true;   // pilots only ever raise the base
    var cu=(cov!=null && cov>=8) || (blh!=null && p.el+blh>=base-50);
    pts.push({lat:p.lat, lon:p.lon, b:base, cu:cu, top:blh!=null?p.el+blh:null});
    if(!cu) return;
    if(cov==null || cov<8) cov=Math.min(50, 20+(p.el+blh-base)/20);
    var n=Math.round(cov/100*5);
    // over likely triggers in the cell (ridge tops, sunny slopes), drifted downwind to where the column reaches the base
    cuSpots(p.lat,p.lon,G.cell,G.cell,n,pi*97+hr,hr*3600000+1800000).forEach(function(c,k){ var sd=pi*97+k*13+hr;
      var xy=cuDrift(c,base,p.el,wNow);
      out.push({p:[xy[0],xy[1],base], s:700+lcRnd(sd+9)*900, a:Math.round(130+60*lcRnd(sd+3))}); });
  });
  LC.cache={k:ck, out:out.slice(), pts:pts};
  cuChip(cuSummary(pts,raised));
  }
  var near=function(la,lo){ var nb=null, nd=Infinity; pts.forEach(function(g){ var dd=Math.abs(g.lat-la)+Math.abs(g.lon-lo); if(dd<nd){ nd=dd; nb=g; } }); return nb; };
  (typeof pubTh!=='undefined'?pubTh:[]).forEach(function(t){
    if(t.kd!=='T' || t.age>1800) return; var g=near(t.lat,t.lon); if(!g || !g.cu) return;
    var rise=Math.max(0,g.b-(t.top||g.b))/Math.max(0.5,t.avg||1), e=(t.we||0)*rise, n=(t.wn||0)*rise;
    var la=t.lat+n/111195, lo=t.lon+e/(111195*Math.cos(t.lat*Math.PI/180));
    out.push({p:[lo,la,g.b],s:1500,a:235}); out.push({p:[lo+0.004,la+0.002,g.b],s:1000,a:215}); out.push({p:[lo-0.004,la-0.001,g.b],s:1100,a:215});
  });
  return out;
}
function cloudLayer3d(tracks,sfx){
  var d=liveClouds(tracks); if(!d.length) return null;
  return new window.deck.IconLayer({id:'clouds3d'+(sfx||''), data:d, getPosition:function(x){ return x.p; },
    getIcon:function(){ return {url:lcImg(), width:256, height:128, anchorY:116}; }, sizeUnits:'meters', getSize:function(x){ return x.s; },
    billboard:true, getColor:function(x){ return [255,255,255,x.a]; }, parameters:{depthWrite:false}});
}
function layers3d(tracks,glider,pvm,sfx){
  var D=window.deck; sfx=sfx||'';
  return [
    sfx?null:cloudLayer3d(lastTracks3d||tracks, pvm?'p':''),
    // pilot view: the followed pilot as a 3D paraglider at true size (12 m wide), facing the way they fly, banked in turns
    glider?new D.SimpleMeshLayer({id:'glider3d',data:[glider],mesh:gliderMesh(),sizeScale:1,getPosition:function(d){return d.p;},getColor:function(d){return d.color;},
      getOrientation:function(d){return [0,90-d.hd,d.bank];},material:{ambient:0.75,diffuse:0.5,shininess:20,specularColor:[60,60,60]}}):null,
    // the track as a solid tube, as on the replay page (about 5 px thick on the map, 1.5 m in pilot view); on the main
    // map also a faint copy drawn through the terrain, so track behind a ridge stays visible
    !pvm&&!sfx?tubeLayer(D,'t3g',tubesOf(tracks),liveTubeW(pvm)*0.6,0.28,true):null,
    tubeLayer(D,'t3'+sfx,tubesOf(tracks),liveTubeW(pvm)),
    // main map in 3D: each flying pilot as the 3D paraglider, drawn larger than life (about 45 px wide) so it can be seen
    !pvm?new D.SimpleMeshLayer({id:'gl3'+sfx,data:tracks.filter(function(t){return t.head&&t.hd!=null;}),mesh:gliderMesh(),sizeScale:mainGliderScale(),
      getPosition:function(d){return d.head;},getColor:function(d){return d.color;},getOrientation:function(d){return [0,90-d.hd,d.bank||0];},
      material:{ambient:0.75,diffuse:0.5,shininess:20,specularColor:[60,60,60]}}):null,
    new D.ScatterplotLayer({id:'h3'+sfx,data:tracks.filter(function(t){return t.head&&(pvm||t.hd==null);}),getPosition:function(d){return d.head;},getRadius:7,radiusUnits:'pixels',billboard:!!pvm,
      getFillColor:function(d){return d.color;},stroked:true,getLineColor:[255,255,255],getLineWidth:2.5,lineWidthUnits:'pixels'}),
    new D.TextLayer({id:'n3'+sfx,data:tracks.filter(function(t){return t.label&&t.head;}),getPosition:function(d){return d.head;},getText:function(d){return d.label;},
      getSize:13,getPixelOffset:[0,pvm?-16:-30],getColor:[20,34,53],background:true,getBackgroundColor:[255,255,255,128],backgroundPadding:[5,2,5,2],getBorderColor:function(d){return d.color||[31,79,209];},getBorderWidth:2,fontWeight:'bold',characterSet:'auto'}),
  ];
}
// tracks in the air: on the main map while it is in 3D, and in the pilot-view pane while that is open
function mainGliderScale(){ var mpp=78271.5*Math.cos(map.getCenter().lat*Math.PI/180)/Math.pow(2,map.getZoom()); return Math.max(1,45*mpp/12.4); }
var lastTracks3d=null;
map.on('zoomend',function(){ if(is3d && lastTracks3d) draw3d(lastTracks3d); });   // the wings keep their size on screen
// Heading and bank from a pilot's last 2 s points [[t,lat,lon,(alt)],...]: heading over the last step, bank = atan(v × turn rate / g)
function hdBank(P){
  if(!P || P.length<2) return null;
  var n=P.length, cl=Math.cos(P[n-1][1]*Math.PI/180), seg=function(a,b){ var dy=(b[1]-a[1])*111320, dx=(b[2]-a[2])*111320*cl; return {h:(Math.atan2(dx,dy)*180/Math.PI+360)%360, d:Math.hypot(dx,dy), t:Math.max(0.5,b[0]-a[0])}; };
  var s2=seg(P[n-2],P[n-1]); if(s2.d<2) return null;
  var bank=0; if(n>=3){ var s1=seg(P[n-3],P[n-2]); if(s1.d>=2){ var w=(((s2.h-s1.h+540)%360)-180)*Math.PI/180/((s1.t+s2.t)/2); bank=Math.max(-50,Math.min(50,Math.atan(s2.d/s2.t*w/9.81)*180/Math.PI)); } }
  return {hd:s2.h, bank:bank};
}
// Track (live pages, button next to 3D): the whole track, or only a tail of the last 90 s that fades out behind
// the glider (2D, 3D and pilot view). Remembered. Pages give tails(): [{pts:[[t,lat,lon,alt],...], col:[r,g,b], css:'#hex'}].
var TAIL_S=90, trkMode='full'; try{ var tm=localStorage.getItem('skynavTrack'); if(tm==='tail'||tm==='0') trkMode='tail'; }catch(e){}
function tailSegs(){
  var out=[]; ((typeof tails==='function')?tails():[]).forEach(function(x){ var P=x.pts; if(!P||P.length<2) return; var tn=P[P.length-1][0];
    for(var i=1;i<P.length;i++){ var a=P[i-1], b=P[i]; if(tn-b[0]>TAIL_S||b[0]<=a[0]) continue;
      var tr=x.id&&PB.st[x.id]?PB.st[x.id].tp:tn; if(b[0]>tr) continue;   // not flown yet in the play-back
      out.push({a:[a[2],a[1],a[3]], b:[b[2],b[1],b[3]], t:b[0], o:Math.max(0.05,1-(tr-b[0])/TAIL_S), col:x.col, css:x.css, id:x.id}); }
    var s=x.id&&PB.st[x.id]; if(s && out.length && out[out.length-1].id===x.id){ var l=out[out.length-1]; out.push({a:l.b, b:[s.lon,s.lat,s.alt], t:s.tp, o:1, col:x.col, css:x.css, id:x.id}); } });
  return out;
}
function trackVis(){
  if(typeof TRK_LAYERS==='undefined') return;
  PB.key2d='';   // sources were (re)made: cut them again
  if(!map.getSource('tail2d') && (map.style&&map.style._loaded)){
    map.addSource('tail2d',{type:'geojson',data:{type:'FeatureCollection',features:[]}});
    map.addLayer({id:'tail2d',type:'line',source:'tail2d',layout:{'line-cap':'round'},paint:{'line-color':['get','c'],'line-opacity':['get','o'],'line-width':3.5}},
      typeof TAIL_BEFORE!=='undefined'&&map.getLayer(TAIL_BEFORE)?TAIL_BEFORE:undefined);
  }
  TRK_LAYERS.forEach(function(id){ if(map.getLayer(id)) map.setLayoutProperty(id,'visibility',trkMode==='full'&&!is3d?'visible':'none'); });
  if(map.getLayer('tail2d')) map.setLayoutProperty('tail2d','visibility',trkMode==='tail'&&!is3d?'visible':'none');
  tail2d();
}
function tail2d(){
  var src=map.getSource('tail2d'); if(!src) return;
  src.setData({type:'FeatureCollection',features:trkMode!=='tail'?[]:tailSegs().map(function(g){
    return {type:'Feature',properties:{c:g.css,o:g.o},geometry:{type:'LineString',coordinates:[g.a.slice(0,2),g.b.slice(0,2)]}}; })});
}
function trackButton(redraw){
  var bar=document.getElementById('styles'); if(!bar) return;
  var b=document.createElement('button');
  var show=function(){ b.textContent=trkMode==='full'?'Track':'Tail'; b.className='on';
    b.title=trkMode==='full'?'Whole track shown: tap for only the last 90 s, fading out':'Only the last 90 s of track, fading out: tap for the whole track'; };
  show();
  b.onclick=function(){ trkMode=trkMode==='full'?'tail':'full'; show(); try{ localStorage.setItem('skynavTrack',trkMode); }catch(e){} trackVis(); redraw(); };
  bar.appendChild(b);
}
// Follow (live pages, button next to Track): keeps the map on the pilot (page gives followTarget(): {c:[lon,lat]} for one
// pilot, {b:LngLatBounds} for several, or null). Moving the map by hand turns it off. Remembered.
var following=false; try{ following=localStorage.getItem('skynavFollow')==='1'; }catch(e){}
var followBtn=null;
function setFollow(on){ following=on; if(followBtn) followBtn.className=on?'on':''; try{ localStorage.setItem('skynavFollow',on?'1':'0'); }catch(e){} if(on) followNow(true); }
function followNow(first){
  if(!following || typeof followTarget!=='function') return;
  var t=followTarget(); if(!t) return; if(!first && t.id && PB.st[t.id]) return;   // followed by the frame loop
  map._skyFollow=true;
  if(t.c) map.easeTo({center:t.c, duration:first?600:1500, easing:function(x){ return x; }});
  else if(t.b) map.fitBounds(t.b,{padding:80,maxZoom:Math.max(map.getZoom(),11),duration:first?600:1500});
  map.once('moveend',function(){ map._skyFollow=false; });
}
function followButton(){
  var bar=document.getElementById('styles'); if(!bar) return;
  followBtn=document.createElement('button'); followBtn.textContent='Follow'; followBtn.className=following?'on':'';
  followBtn.title='Keep the map on the pilot (on the live map: the pilot you tapped last, else everyone flying). Moving the map stops it.';
  followBtn.onclick=function(){ setFollow(!following); };
  bar.appendChild(followBtn);
  // dragging, pinching or the wheel by hand stops following (the page's own moves don't)
  ['dragstart','zoomstart','rotatestart','pitchstart'].forEach(function(ev){ map.on(ev,function(e){ if(following && e.originalEvent && !map._skyFollow) setFollow(false); }); });
}
// ---- Play-back: the live pages show every flying pilot a steady few seconds behind live, gliding between their
// 2 s points, so the main map (2D and 3D), the tail, Follow and pilot view all move smoothly and together.
// The points come in batches (every ~10 s from the app): each pilot's delay is the oldest their newest point got
// before a batch came (last few batches) + 1.5 s, so play-back never runs out between batches. It changes gently
// (at most 10 % faster or slower, never a stop); only when points are really late does it slow to half speed.
// Pages give playList(): [{id, P:[[t,lat,lon,alt],...] (2 s points, oldest first), css:'#hex'}] for pilots in the air,
// and mark their tracks / map features with that id (track.id, feature property pid).
var PB={est:{}, st:{}, frame:0, t2d:0, key2d:'', key3d:'', stat3d:null};
function pbAt(P,t){
  if(t<=P[0][0]) return P[0];
  for(var i=1;i<P.length;i++) if(P[i][0]>=t){ var a=P[i-1], b=P[i], f=(t-a[0])/Math.max(0.001,b[0]-a[0]); return [t,a[1]+(b[1]-a[1])*f,a[2]+(b[2]-a[2])*f,a[3]+(b[3]-a[3])*f]; }
  return P[P.length-1];
}
// Points as recorded every ~2 s, with times evened out: apps up to 0.9.44 send ages in whole seconds, so where two batches
// meet the points look 1 or 3 s apart and that stretch played at double or two-thirds speed. A run of points close to
// the usual step snaps to a 2 s grid placed at the points' average timing (steady as batches arrive); a real gap stays.
function pbRegular(P,id){
  var n=P.length; if(n<3) return P;
  var d=[]; for(var i=1;i<n;i++){ var x=P[i][0]-P[i-1][0]; if(x>0.4&&x<4) d.push(x); }
  if(!d.length) return P; d.sort(function(a,b){ return a-b; }); var step=Math.round(d[d.length>>1]*2)/2 || 2;
  var e=id!=null?(PB.est[id]||(PB.est[id]={})):{};
  if(e.step==null || Math.abs(e.step-step)>=1){ e.step=step; e.sx=0; e.sy=0; e.phT=-Infinity; }   // a new grid only when the step really changes
  step=e.step;
  // where the grid lies: the average of every point's time within the step (a circular mean, kept as points arrive),
  // so it settles and doesn't shift when a batch comes in (the rounding error moves batch to batch, its average doesn't)
  for(var k=0;k<n;k++) if(P[k][0]>e.phT){ var ang=2*Math.PI*(P[k][0]/step); e.sx+=Math.cos(ang); e.sy+=Math.sin(ang); e.phT=P[k][0]; }
  var off=Math.atan2(e.sy,e.sx)/(2*Math.PI)*step;
  var out=[], prev=-Infinity;
  // whole-second rounding (apps up to 0.9.44) puts a point up to 1 s off its grid line: within 0.55 of a step it snaps,
  // and two points never share a line (the later one takes the next); further off (a gap, a late fix): its own time
  for(var j=0;j<n;j++){ var t=P[j][0], g=off+step*Math.round((t-off)/step), tt=Math.abs(g-t)<=0.55*step?g:t;
    if(tt<=prev) tt=(t-prev<1.5*step)?prev+step:Math.max(t,prev+0.1);
    var q=P[j].slice(); q[0]=tt; out.push(q); prev=tt; }
  return out;
}
// this pilot's play-back time (unix s) now; once per frame per pilot
function pbTime(id,P){
  var e=PB.est[id]||(PB.est[id]={}), nowS=Date.now()/1000;
  if(e.frame===PB.frame && e.tp!=null) return e.tp;
  var fdt=e.at?Math.min(0.2,nowS-e.at):0; e.at=nowS; e.frame=PB.frame;
  var lastT=P[P.length-1][0];
  if(e.lastT!==lastT){ if(e.lastT!=null) e.peaks=(e.peaks||[]).concat([nowS-e.lastT]).slice(-6); e.lastT=lastT; }
  var peak=e.peaks&&e.peaks.length?Math.max.apply(null,e.peaks):12, target=Math.max(4,Math.min(40,peak+1.5));
  if(e.delay==null) e.delay=Math.max(target,nowS-lastT+1);
  var need=nowS-lastT+0.5;
  if(need>e.delay) e.delay+=Math.min(need-e.delay,0.5*fdt);
  else e.delay+=Math.max(-0.1*fdt,Math.min(0.1*fdt,target-e.delay));
  return (e.tp=nowS-e.delay);
}
// every frame: where each pilot is in the play-back (position, heading, bank, points not reached yet)
function pbPlay(){
  PB.frame++; var L=(typeof playList==='function')?playList():[], st={};
  L.forEach(function(x){ var P=x.P&&pbRegular(x.P,x.id); if(!P||P.length<2) return;
    var tp=pbTime(x.id,P), q=pbAt(P,tp), e=PB.est[x.id], hb=hdBank([pbAt(P,tp-3),pbAt(P,tp-1),pbAt(P,tp+1)]);
    if(hb){ e.hd=hb.hd; e.bank=(e.bank||0)+(hb.bank-(e.bank||0))*0.1; }
    st[x.id]={lon:q[2],lat:q[1],alt:q[3],tp:tp,hd:e.hd,bank:e.bank||0,css:x.css,lastT:P[P.length-1][0],
      pend:P.filter(function(p){ return p[0]>tp; })};
  });
  PB.st=st;
}
// a track's last line without the points the play-back hasn't reached (matched by position: within ~3 m)
function pbCut(path,s,lonI,latI){
  var k=path.length;
  while(k>0 && s.pend.some(function(p){ var q=path[k-1]; return Math.abs(p[1]-q[latI])+Math.abs(p[2]-q[lonI])<3e-5; })) k--;
  return k;
}
function pbKey(){ var k=''; for(var id in PB.st){ var s=PB.st[id]; k+=id+':'+s.pend.length+':'+s.lastT+'|'; } return k+trkMode; }
// 3D main map: tracks cut where the play-back is (rebuilt only when that changes, about every 2 s), plus a short
// piece from there to each glider and the gliders themselves (every frame)
function pbTracks3d(tracks){
  var key=pbKey()+'|'+(tracks===PB.src3d);
  if(PB.key3d!==key || PB.src3d!==tracks){ PB.key3d=key; PB.src3d=tracks; PB.ends={};
    PB.stat3d=tracks.map(function(t){
      var s=t.id&&PB.st[t.id]; if(!s) return t;
      if(t.t!=null) return t.t<=s.tp?t:null;   // tail pieces: only those already flown
      var k=pbCut(t.path,s,0,1); PB.ends[t.id]=k?t.path[k-1]:null;
      return Object.assign({},t,{path:t.path.slice(0,k)});
    }).filter(Boolean);
    if(trkMode==='tail') for(var id in PB.st){ var last=null; PB.stat3d.forEach(function(t){ if(t.id===id && t.t!=null) last=t.path[1]; }); PB.ends[id]=last; }
    PB.statOut=PB.stat3d.map(function(t){ return t.id&&PB.st[t.id]&&t.head?Object.assign({},t,{head:null,hd:null,label:''}):t; });
  }
  var dyn=[];
  PB.stat3d.forEach(function(t){ var s=t.id&&PB.st[t.id]; if(s && t.head){ var here=[s.lon,s.lat,s.alt], e=PB.ends[t.id];
    if(e) dyn.push({path:[e,here],color:t.vs&&t.vs.length?rgbArr(liftCol(t.vs[t.vs.length-1])):t.color.slice(0,3)});
    dyn.push({head:here,hd:s.hd,bank:s.bank,color:t.color,label:t.label,path:[]}); } });
  return {stat:PB.statOut, dyn:dyn};
}
// 2D: the page's line and point sources follow the play-back (lines when the cut changes, points 10 times a second)
function pb2d(force){
  if(typeof PB2D==='undefined' || !(map.style&&map.style._loaded)) return;
  var now=performance.now(); if(!force && now-PB.t2d<100) return; PB.t2d=now;
  if(!map.getSource('pbconn')){
    map.addSource('pbconn',{type:'geojson',data:{type:'FeatureCollection',features:[]}});
    map.addLayer({id:'pbconn',type:'line',source:'pbconn',layout:{'line-cap':'round'},paint:{'line-color':['get','c'],'line-width':3}},
      typeof TAIL_BEFORE!=='undefined'&&map.getLayer(TAIL_BEFORE)?TAIL_BEFORE:undefined);
  }
  map.setLayoutProperty('pbconn','visibility',is3d?'none':'visible');
  var lfc=PB2D.lines(), key=pbKey(), conn=[];
  if(lfc && map.getSource(PB2D.lineSrc) && (PB.key2d!==key || PB.lfc2d!==lfc)){ PB.key2d=key; PB.lfc2d=lfc; PB.ends2d={};
    map.getSource(PB2D.lineSrc).setData({type:'FeatureCollection',features:lfc.features.map(function(f){
      var s=PB.st[f.properties.pid]; if(!s) return f;
      var lines=f.geometry.coordinates, ln=lines[lines.length-1]||[], k=pbCut(ln,s,0,1); PB.ends2d[f.properties.pid]=k?ln[k-1]:null;
      return {type:'Feature',properties:f.properties,geometry:{type:'MultiLineString',coordinates:lines.slice(0,-1).concat([ln.slice(0,k)])}}; })});
  }
  for(var id in PB.st){ var s=PB.st[id], e=trkMode==='full'?(PB.ends2d||{})[id]:null;
    if(e) conn.push({type:'Feature',properties:{c:s.css},geometry:{type:'LineString',coordinates:[e,[s.lon,s.lat]]}}); }
  map.getSource('pbconn').setData({type:'FeatureCollection',features:conn});
  var pfc=PB2D.points();
  if(pfc && map.getSource(PB2D.pointSrc)) map.getSource(PB2D.pointSrc).setData({type:'FeatureCollection',features:pfc.features.map(function(f){
    var s=PB.st[f.properties.pid]; return s?{type:'Feature',properties:f.properties,geometry:{type:'Point',coordinates:[s.lon,s.lat]}}:f; })});
  if(PB2D.extra) PB2D.extra();
  if(trkMode==='tail') tail2d();
}
// the frame loop: play-back, 2D, 3D, follow
function pbLoop(){
  pbPlay();
  if(!is3d) pb2d(false);
  if(is3d && ov3 && lastTracks3d && window.deck){ var r=pbTracks3d(noTrack(lastTracks3d)); ov3.setProps({layers:layers3d(r.stat).concat(layers3d(r.dyn,null,false,'d'))}); }
  if(following && typeof followTarget==='function'){ var ft=followTarget(), s=ft&&ft.id&&PB.st[ft.id];
    if(s){ map._skyFollow=true; map.jumpTo({center:[s.lon,s.lat]}); map._skyFollow=false; } }
  requestAnimationFrame(pbLoop);
}
requestAnimationFrame(pbLoop);
// in tail mode: only the pilots' positions from the page's tracks, and the tail as short pieces (fading colour)
function noTrack(tracks){
  if(trkMode==='full') return tracks;
  return tracks.filter(function(t){ return t.head; }).map(function(t){ return Object.assign({},t,{path:[]}); })
    .concat(tailSegs().map(function(g){ return {path:[g.a,g.b], color:g.col.concat([Math.round(g.o*255)]), t:g.t, id:g.id, head:null, label:''}; }));
}
function draw3d(tracks){
  lastTracks3d=tracks; tail2d(); pb2d(true); followNow(false); tracks=noTrack(tracks);
  if(!window.deck || !window.deck.MapboxOverlay) return;
  if(is3d){
    if(!ov3){ nearFix(map); ov3=new deck.MapboxOverlay({interleaved:true,layers:[]}); map.addControl(ov3); }
    if(!Object.keys(PB.st).length) ov3.setProps({layers:layers3d(tracks)});   // nobody playing back: draw as it is
  }
  if(pv){ pv.tracks=tracks; pvDraw(); }
}
// Pilot pane: the followed pilot is drawn where the view is (it plays a few seconds behind the newest point):
// the dot at that place, the track cut there, and no name (it would sit right in front of the camera)
function pvDraw(){
  if(!pv || !pv.ov || !pv.tracks) return;
  var c=pv.cur, p=pv.get(), tr=pv.tracks, gl=null, dyn=[];
  if(pv.tp!=null) tr=tr.filter(function(t){ return t.t==null||t.t<=pv.tp; });
  if(c && p){
    var best=-1, bd=0.01;
    tr.forEach(function(t,i){ if(!t.head) return; var d=Math.abs(t.head[1]-p.lat)+Math.abs(t.head[0]-p.lon); if(d<bd){ bd=d; best=i; } });
    var here=[c.lon,c.lat,c.alt], j=-1;
    if(best>=0){ var path=tr[best].path, n=path.length, jd=1e9; j=n-1;
      // the track ends where the glider is: cut by time (the points the play-back hasn't reached), as on the main map.
      // The nearest point would do when the pilot flies back over the same line (ridge soaring), so it's only the
      // fallback when there's no play-back.
      if(pv.pend && pv.pend.length) j=pbCut(path,{pend:pv.pend},0,1)-1;
      else if(!pv.pend) for(var k=Math.max(0,n-25);k<n;k++){ var d=Math.abs(path[k][1]-c.lat)+Math.abs(path[k][0]-c.lon); if(d<jd){ jd=d; j=k; } }
      gl={p:here,hd:c.brg,bank:pv.bank||0,color:tr[best].color};
      var t0=tr[best]; if(j>=0) dyn.push({path:[path[j],here],color:t0.vs&&t0.vs[j]!=null?rgbArr(liftCol(t0.vs[j])):t0.color}); }
    var key=(pv.tracks===pv.srcT)+'|'+tr.length+'|'+best+'|'+j+'|'+(pv.cam?Math.round(pv.cam[0]*5000)+','+Math.round(pv.cam[1]*5000):'');
    if(pv.key!==key || pv.srcT!==pv.tracks){ pv.key=key; pv.srcT=pv.tracks;
      var st=tr.map(function(t,i){ return i===best?Object.assign({},t,{label:'',head:null,path:t.path.slice(0,j+1)}):t; });
      // track passing right by the camera (the part just flown, earlier circles in the same thermal) hides the view:
      // leave out what is within 150 m of the camera, as the replay page does
      if(pv.cam){ var cl=Math.cos(pv.cam[1]*Math.PI/180), cut=[];
        var far=function(q){ var dx=(q[0]-pv.cam[0])*111320*cl, dy=(q[1]-pv.cam[1])*111320; return dx*dx+dy*dy>150*150; };
        st.forEach(function(t){ var run=[], vr=[];
          t.path.forEach(function(q,qi){ if(far(q)){ run.push(q); if(t.vs) vr.push(t.vs[qi]); } else { if(run.length>1) cut.push(Object.assign({},t,{path:run,vs:t.vs?vr:null,head:null,label:''})); run=[]; vr=[]; } });
          cut.push(Object.assign({},t,{path:run,vs:t.vs?vr:null})); });
        st=cut; }
      pv.stat=st;
    }
    tr=pv.stat;
    if(pv.cam){ var cl2=Math.cos(pv.cam[1]*Math.PI/180); dyn=dyn.filter(function(t){ var q=t.path[0], dx=(q[0]-pv.cam[0])*111320*cl2, dy=(q[1]-pv.cam[1])*111320; return dx*dx+dy*dy>150*150; }); }
  }
  pv.ov.setProps({layers:layers3d(tr,gl,true).concat(layers3d(dyn,null,true,'d'))});
}
function clear3d(){ if(ov3) ov3.setProps({layers:[]}); }
// deck.gl reads the map's near/far planes as transform._nearZ/_farZ (MapLibre 4 names them nearZ/farZ):
// without this, things right in front of a low camera (pilot view) were clipped away
function nearFix(m){ try{ ['nearZ','farZ'].forEach(function(k){ if(!('_'+k in m.transform)) Object.defineProperty(m.transform,'_'+k,{get:function(){ return this[k]; }}); }); }catch(e){} }

// ---- Pilot view: ride along with one pilot in 3D, from just behind and above, facing the way they fly.
// It opens in its own pane next to the main map (right half on a wide screen, bottom half on a tall one), so
// the overview stays usable in 2D or 3D. Drag the divider to share the screen differently (double-click: half).
// Positions arrive every few seconds; in between the pilot is carried on at their speed and heading, and
// the camera eases towards that, so the view moves smoothly instead of jumping at each update.
// get() returns the pilot's latest {lon,lat,alt,trk (deg),spd (km/h),t (s)} or null.
var pv=null;
var PV_EL0L=Math.atan2(25,70)*180/Math.PI;   // camera 70 m behind, 25 m above: the angle the view starts at
function pvOffset(lon,lat,brg,m){ var r=brg*Math.PI/180; return [lon+m*Math.sin(r)/(111320*Math.cos(lat*Math.PI/180)), lat+m*Math.cos(r)/111320]; }
function pvFrac(){ var f=0.5; try{ var v=parseFloat(localStorage.getItem('skynavPvF')); if(v>=0.2&&v<=0.8) f=v; }catch(e){} return f; }
// place the two maps and the divider: f = the pilot pane's share of the screen
function pvLayout(){
  if(!pv) return;
  var wide=innerWidth>innerHeight, f=pv.f, P=(f*100)+'%', Q=((1-f)*100)+'%', m=document.getElementById('map').style, w=pv.wrap.style, d=pv.div.style;
  m.top='0'; m.left='0'; m.right=wide?P:'0'; m.bottom=wide?'0':P;
  w.top=wide?'0':Q; w.left=wide?Q:'0'; w.right='0'; w.bottom='0';
  if(wide){ d.left='calc('+Q+' - 5px)'; d.top='0'; d.bottom='0'; d.right='auto'; d.width='10px'; d.height='auto'; d.cursor='col-resize'; }
  else { d.top='calc('+Q+' - 5px)'; d.left='0'; d.right='0'; d.bottom='auto'; d.height='10px'; d.width='auto'; d.cursor='row-resize'; }
  pv.grip.style.cssText=wide?'position:absolute;left:3px;top:50%;width:4px;height:44px;margin-top:-22px;border-radius:2px;background:#fff9'
    :'position:absolute;top:3px;left:50%;height:4px;width:44px;margin-left:-22px;border-radius:2px;background:#fff9';
  try{ map.resize(); }catch(e){} try{ pv.map.resize(); }catch(e){}
}
// list() (optional): pilots to switch to [{id,name}]; pick(id) starts the view on that pilot.
function pilotView(get,name,list,pick,curId){
  if(pv){ pv.get=get; pv.cur=null; pv.id=curId||'me'; pvBar(name,list,pick,curId); var p0=get(); if(p0) map.easeTo({center:[p0.lon,p0.lat]}); return; }   // switch pilot, keep the pane
  document.body.classList.add('pv');
  var wrap=document.createElement('div'); wrap.id='pvwrap'; wrap.style.cssText='position:absolute;z-index:4;background:#7fb7e6;overflow:hidden';
  var pm=document.createElement('div'); pm.style.cssText='position:absolute;inset:0'; wrap.appendChild(pm);
  var div=document.createElement('div'); div.id='pvdiv'; div.title='Drag to resize · double-click: half and half';
  div.style.cssText='position:absolute;z-index:6;background:#142235;touch-action:none;box-shadow:0 0 4px #0006';
  var grip=document.createElement('div'); div.appendChild(grip);
  document.body.appendChild(wrap); document.body.appendChild(div);
  // the map style bar stays with the main map
  var sb=document.getElementById('styles'); if(sb) document.getElementById('map').appendChild(sb);
  // Phones give a page too little graphics memory for two 3D maps: the main map goes to 2D (3D can be switched back on)
  // and pilot view draws at normal sharpness
  var phone=pvPhone();
  if(phone && is3d){ var b3=Array.prototype.find.call(document.querySelectorAll('#styles button'),function(x){return x.textContent==='3D';}); if(b3) b3.click(); }
  var m=new maplibregl.Map({container:pm,style:STYLES[pvStyleKey()].style,center:[map.getCenter().lng,map.getCenter().lat],zoom:13,pitch:75,maxPitch:85,
    interactive:false,pixelRatio:phone?1:Math.min(MAP_DPR,1.5),attributionControl:{compact:true}});
  pv={get:get,id:curId||'me',cur:null,last:performance.now(),z:1,yaw:0,el:PV_EL0L,map:m,ov:null,wrap:wrap,div:div,grip:grip,f:pvFrac()};
  m.on('style.load',function(){ pvDecorate(m); }); PVMAP=m;
  // its own map style (top left of the pane)
  var ss=pvStyleSelect(); ss.className='pvsel'; ss.style.cssText='position:absolute;left:8px;top:8px;z-index:5;font:600 13px system-ui,sans-serif;color:#142235;border:0;border-radius:8px;padding:5px 6px;background:rgba(255,255,255,var(--op,.5));text-shadow:0 0 3px #fff;box-shadow:0 1px 5px #0003;cursor:pointer'; wrap.appendChild(ss);
  // (closing pilot view frees its graphics on purpose: that isn't the phone running short)
  m.getCanvas().addEventListener('webglcontextlost',function(){ if(!pv||pv.map!==m) return; mapWarn('The phone stopped the pilot-view graphics (short of memory). Close pilot view and open it again.'); });
  ensureDeck(function(){ if(!pv||pv.map!==m) return; nearFix(m); pv.ov=new deck.MapboxOverlay({interleaved:true,layers:[]}); m.addControl(pv.ov); draw3d(tracks3d()); });
  orbitGestures(function(){ return !!pv; }, function(dx,dy,f){
    pv.yaw=(pv.yaw-dx*0.3+540)%360-180; pv.el=Math.max(-5,Math.min(70,pv.el+dy*0.25)); pv.z=Math.max(0.4,Math.min(40,pv.z*f)); }, m);
  // divider: drag to share the screen (20–80 %), double-click back to half
  var drag=false;
  div.addEventListener('pointerdown',function(e){ drag=true; try{ div.setPointerCapture(e.pointerId); }catch(x){} e.preventDefault(); });
  div.addEventListener('pointermove',function(e){ if(!drag||!pv) return; var wide=innerWidth>innerHeight;
    pv.f=Math.max(0.2,Math.min(0.8,wide?1-e.clientX/innerWidth:1-e.clientY/innerHeight)); if(!pv.lay) pv.lay=requestAnimationFrame(function(){ if(pv){ pv.lay=0; pvLayout(); } }); });
  var end=function(){ if(!drag) return; drag=false; try{ localStorage.setItem('skynavPvF',String(pv.f)); }catch(x){} };
  div.addEventListener('pointerup',end); div.addEventListener('pointercancel',end);
  div.addEventListener('dblclick',function(){ if(!pv) return; pv.f=0.5; pvLayout(); try{ localStorage.setItem('skynavPvF','0.5'); }catch(x){} });
  pv.onResize=function(){ pvLayout(); }; window.addEventListener('resize',pv.onResize);
  // zoom: + / − on the right of the pane (and the mouse wheel / pinch): further back and up, same angle
  var zz=document.createElement('div'); zz.id='pvz';
  zz.style.cssText='position:absolute;right:10px;top:50%;transform:translateY(-50%);display:flex;flex-direction:column;gap:6px;z-index:5';
  zz.innerHTML='<button title="Closer">+</button><button title="Further back">−</button><button title="Back to the view from behind">⟲</button>';
  Array.prototype.forEach.call(zz.children,function(b,i){ b.style.cssText='width:40px;height:40px;border-radius:20px;border:0;background:rgba(20,34,53,var(--op,.5));color:#fff;font:600 22px system-ui,sans-serif;box-shadow:0 1px 5px #0005;cursor:pointer';
    b.onclick=function(){ if(!pv) return; if(i===2){ pv.z=1; pv.yaw=0; pv.el=PV_EL0L; } else pv.z=Math.max(0.4,Math.min(40,pv.z*(i?1.6:1/1.6))); }; });
  wrap.appendChild(zz);
  pvBar(name,list,pick,curId);
  pvLayout();
  var p0=get(); if(p0) map.easeTo({center:[p0.lon,p0.lat]});
  var loop=function(){
    if(!pv||pv.map!==m) return;
    var p=pv.get(), now=performance.now(), fdt=Math.min(0.2,(now-pv.last)/1000); pv.last=now;
    if(p){
      var tg, ta, tb, kf=0.9;
      var P=p.pts&&p.pts.length>1?pbRegular(p.pts,pv.id):null;
      if(P){
        // the same play-back clock as the main map (pbTime): smooth, a steady few seconds behind live
        var tp=pbTime(pv.id,P), at=function(t){ return pbAt(P,t); };
        pv.tp=tp; pv.pend=P.filter(function(x){ return x[0]>tp; });   // points the glider hasn't flown yet
        var q=at(tp), q0=at(tp-1.5), q1=at(tp+1.5);
        tg=[q[2],q[1]]; ta=q[3];
        var dy=(q1[1]-q0[1])*111320, dx=(q1[2]-q0[2])*111320*Math.cos(q[1]*Math.PI/180);
        tb=Math.hypot(dx,dy)>2?(Math.atan2(dx,dy)*180/Math.PI+360)%360:(pv.cur?pv.cur.brg:(p.trk||0));
        kf=0.25;   // the points are smooth already: follow them closely
      } else {
        // only the latest position: carried on at its speed and heading (at most 20 s, then it waits for the next one)
        pv.pend=null;
        var dt=Math.max(0,Math.min(20,Date.now()/1000-p.t)), go=(p.spd||0)/3.6*dt; tg=pvOffset(p.lon,p.lat,p.trk||0,go); ta=p.alt; tb=p.trk||0;
      }
      var c=pv.cur, k=c?1-Math.exp(-fdt/kf):1;
      if(c && Math.abs(c.lat-tg[1])+Math.abs(c.lon-tg[0])>0.02) k=1;   // far away (other pilot, long gap): straight there
      if(!c) c=pv.cur={lon:tg[0],lat:tg[1],alt:ta,brg:tb};
      c.lon+=(tg[0]-c.lon)*k; c.lat+=(tg[1]-c.lat)*k; c.alt+=(ta-c.alt)*k;
      var db=((tb-c.brg+540)%360)-180; c.brg=(c.brg+db*(1-Math.exp(-fdt/(P?0.6:1.5)))+360)%360;
      // bank of the 3D wing: atan(speed × turn rate / g), both eased over about a second
      if(fdt>0.001 && pv.lon0!=null){
        var ek=1-Math.exp(-fdt/1), vv=Math.hypot((c.lon-pv.lon0)*111320*Math.cos(c.lat*Math.PI/180),(c.lat-pv.lat0)*111320)/fdt, wr=(((c.brg-pv.brg0+540)%360)-180)*Math.PI/180/fdt;
        if(vv<60){ pv.vs=(pv.vs||0)+(vv-(pv.vs||0))*ek; pv.wr=(pv.wr||0)+(wr-(pv.wr||0))*ek; }
        pv.bank=Math.max(-50,Math.min(50,Math.atan((pv.vs||0)*(pv.wr||0)/9.81)*180/Math.PI));
      }
      pv.lon0=c.lon; pv.lat0=c.lat; pv.brg0=c.brg;
      var dir=(c.brg+pv.yaw+360)%360, back=70*pv.z, cam=pv.cam=pvOffset(c.lon,c.lat,dir,-back), h=c.alt+back*Math.tan(pv.el*Math.PI/180), D=1500, ht=h-D*Math.tan((12+pv.el-PV_EL0L)*Math.PI/180), to=pvOffset(cam[0],cam[1],dir,D);
      pvDraw();   // the 3D wing moves with the view, every frame
      try{
        // never below the ground, and only real numbers: a camera under the terrain or a NaN breaks the map's maths
        // ("failed to invert matrix") and the view stops
        var gc=null; try{ gc=m.queryTerrainElevation([cam[0],cam[1]]); }catch(x){}
        if(gc!=null && isFinite(gc) && h<gc+30){ var up=gc+30-h; h+=up; ht+=up; }
        var ct=m.getContainer();   // a window squeezed to nothing has no view to set
        if(ct.clientWidth>=20 && ct.clientHeight>=20 && [cam[0],cam[1],h,to[0],to[1],ht].every(isFinite)){
          var o=m.calculateCameraOptionsFromTo(new maplibregl.LngLat(cam[0],cam[1]),h,new maplibregl.LngLat(to[0],to[1]),ht);
          if(o && isFinite(o.zoom) && isFinite(o.pitch) && isFinite(o.bearing) && o.pitch<89.5){
            m._elevationFreeze=true; m.transform.elevation=ht; m.jumpTo(o); m.transform.elevation=ht; }
        }
      }catch(e){}
    }
    pv.raf=requestAnimationFrame(loop);
  };
  pv.raf=requestAnimationFrame(loop);
}
// bar at the bottom of the pane: whose view (switch pilot) and close
function pvBar(name,list,pick,curId){
  var old=document.getElementById('pvexit'); if(old) old.remove();
  var bar=document.createElement('div'); bar.id='pvexit';
  bar.style.cssText='position:absolute;bottom:24px;left:50%;transform:translateX(-50%);z-index:5;display:flex;gap:8px;align-items:center;background:rgba(20,34,53,var(--op,.5));text-shadow:0 0 3px #000;color:#fff;border-radius:22px;padding:6px 8px 6px 16px;font:600 14px system-ui,sans-serif;box-shadow:0 1px 6px #0005;max-width:calc(100% - 20px);box-sizing:border-box';
  var lab=document.createElement('span'); lab.textContent='Pilot view:'; bar.appendChild(lab);
  if(list){
    var sel=document.createElement('select'); sel.style.cssText='font:600 14px system-ui,sans-serif;border-radius:12px;padding:3px 6px;max-width:220px;min-width:0';
    var fill=function(){ var L=list(); sel.innerHTML=''; L.forEach(function(x){ var o=document.createElement('option'); o.value=x.id; o.textContent=x.name; sel.appendChild(o); }); sel.value=curId; };
    fill(); sel.onfocus=fill; sel.onmousedown=fill;
    sel.onchange=function(){ pick(sel.value); };
    bar.appendChild(sel);
  } else { var nm=document.createElement('span'); nm.textContent=name; nm.style.cssText='overflow:hidden;text-overflow:ellipsis;white-space:nowrap'; bar.appendChild(nm); }
  var x=document.createElement('button'); x.textContent='✕ Close'; x.title='Close pilot view';
  x.style.cssText='background:rgba(255,255,255,.85);color:#142235;border:0;border-radius:16px;padding:5px 12px;font:600 13px system-ui,sans-serif;cursor:pointer;flex:none';
  x.onclick=function(){ pilotViewOff(); };
  // minimise: the bar folds into a small round button in the corner; tap it to open the bar again (remembered)
  var mn=document.createElement('button'); mn.textContent='▾'; mn.title='Minimise';
  mn.style.cssText='background:none;color:#fff;border:0;font:600 18px system-ui,sans-serif;cursor:pointer;flex:none;padding:0 4px';
  bar.appendChild(x); bar.appendChild(mn);
  var chip=document.createElement('button'); chip.id='pvchip'; chip.textContent='👁'; chip.title='Pilot view: show the bar';
  chip.style.cssText='position:absolute;left:8px;bottom:24px;z-index:5;width:36px;height:36px;border-radius:18px;border:0;background:rgba(20,34,53,var(--op,.5));color:#fff;font:16px system-ui,sans-serif;cursor:pointer;box-shadow:0 1px 5px #0004;display:none';
  var mini=function(on){ bar.style.display=on?'none':'flex'; chip.style.display=on?'block':'none'; try{ localStorage.setItem('skynavPvMini',on?'1':''); }catch(e){} };
  mn.onclick=function(){ mini(true); }; chip.onclick=function(){ mini(false); };
  var oldc=document.getElementById('pvchip'); if(oldc) oldc.remove();
  pv.wrap.appendChild(bar); pv.wrap.appendChild(chip);
  var was=''; try{ was=localStorage.getItem('skynavPvMini')||''; }catch(e){} if(was) mini(true);
}
function pilotViewOff(){
  if(!pv) return;
  cancelAnimationFrame(pv.raf); window.removeEventListener('resize',pv.onResize);
  var gone=pv; pv=null; PVMAP=null;   // first, so the map's own shutdown isn't taken for a graphics failure
  try{ gone.map.remove(); }catch(e){}
  gone.wrap.remove(); gone.div.remove();
  document.body.classList.remove('pv');
  var sb=document.getElementById('styles'); if(sb) document.body.appendChild(sb);
  var m=document.getElementById('map').style; m.top=m.left=m.right=m.bottom='';
  try{ map.resize(); }catch(e){}
}
function flatVis(ids,show){ ids.forEach(function(id){ var on=show&&(typeof TRK_LAYERS==='undefined'||TRK_LAYERS.indexOf(id)<0||trkMode==='full'); if(map.getLayer(id)) map.setLayoutProperty(id,'visibility',on?'visible':'none'); }); }
`;

import { GLIDER3D } from "./glider3d.js";
import { CUSPOTS } from "./cloudspots.js";
// Flight replay page (/replay): drop an IGC file and watch the flight on the map with a height
// graph. The file is read in the browser and never uploaded. Written without template literals
// (no backticks or ${...}) because it is embedded in a page template in index.js.

// shown on the page, so it is easy to see which version the browser is running
export const REPLAY_BUILD = "2026-12-07a";

// Pure part: IGC parsing and flight analysis (tested with node, see server/test/replay.test.mjs)
export const REPLAY_CORE = String.raw`
// Geoid height (EGM96, 2° grid, metres, int8): GPS heights in IGC files are above the WGS84 ellipsoid
// (HFALGALTGPS:ELL); sea level is the geoid, about 70 m higher around Pune. Bilinear, mean error < 1 m.
var GEOID_B64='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y8vLy8vLzMvLy8zMzMvMzc3Oz8/Q0dHS1NbX19jY2dra2trb3d/g4uTm5+jp6unq6unn5+jp6err6+vs6+vq6uvs7u/v7u7v7+7t7/Hx8fLz8/T19fb39/j5+fn6+/z9/v7/AAEBAgMEBAMDAgMEBQUFBQYGBwkJCAcGBQQFBQUGBQQDAgD//vz59vTy8O7s6ujl4+Lg3tza2djX1tTT0c/Ozs7Ozs3NzczKysvNzc3NzczM0NDQz8/Pz8/Pz8/Q0NDR0tLS09PT1NXV1tbW19jZ2tvc3d7f3+Dh4uLi4+Pk5OTj4+Pj5OPk5OXl5ufn5+fn5+jp6ejo6uzs7e3v7+/v8fP09PX19vb29vb19fb29vf39/j4+fr7/f8AAQEBAP//////////AAABAQEBAQECAgIBAP/+/fz6+ff18/Hw7u3r6ujm5ePh4N/d29nX2NfW1NTU1NTU1NTV19jW09LS0dHR0NDQ1NPT09TU09PU1NTU09PU1NXV1tbX19fY2NnZ2dna29zc3N3e4OHi4uLj5OTk5OTj4+Pj5OXl5ufo6Ofm5ufp6enp6err7O3u7u7u7e3u7u/v8PHx8vLy8vLy8fHx8fLy8/T09PT19vf5+fr6+vr5+fj4+fn5+fr6+fn5+vr6+fj39vb19PPy8fDv7u3s6+rp6Ofm5OPi4N/d3dzc29vb2tra2tra2tvc3d7e3t7c2tfW1tbV397e3t7d3d3d3Nzc29vb29zd3t/g4ODg397e3t/g4eHh4ODg4eLj5OTk5OPj4+Pj4+Pj5OXm5+jp6enp6Ojo5+fm5uXm5+jq6+zt7e3t7e3u7u7u7u7u7u7u7u7u7u7v7/Dw8PDw8PDx8fLy8vLy8vLy8vHx8fHx8fHw8PDv7+/u7u3t7Ovr6urp6ejo5+bl5eTj4+Lh4eDg39/f397e3t3d3d3d3d3c3Nzc3N3d3t7f39/f4uLj4+Pj4+Pj5OTk4+Pj4+Pj4+Li4uLi4uLi4uPj4+Pj4+Pj4+Pj4+Pj5OTk5OTk5OXl5eXl5ubm5ubm5ubl5eXl5eXm5ubm5+fn5+fn5+fn5+fn5+fn5+fn5+fn6Ojo6Ojo6Ojp6enp6enp6enp6enp6ejo6Ojo6Ofn5+fn5+fn5+bm5ubl5eXl5OTk5OTj4+Pj4+Li4uLi4uLh4eHh4eHh4eHh4eHh4eHh4eHh4eHh4uLi4uLi4uLi4uLi4uLi4uLi4uLi4uLi4uLi4uLi4uLi4uLi4uLi4uLi4uLi4uLi4uLi4uLi4uLi4uLi4uLi4uLi4uLi4uLi4uLi4uLi4uLi4uLi4uLi4uLi4uLi4uLi4uLi4uLi4uLi4uLi4uLi4uLi4uLi4uLi4uLi4uLi4uLi4uLi4uLi4uLi4uLi4uLi4uLi4uLi4uLi4uLi4uLi4uLi4uLi4uLi4uLi4uLi4uLi4uLi4uLi';
var GEOID=null;
function geoidN(lat,lon){
  if(!GEOID){ var bin=atob(GEOID_B64); GEOID=new Int8Array(bin.length); for(var i=0;i<bin.length;i++) GEOID[i]=(bin.charCodeAt(i)<<24)>>24; }
  var r=(90-Math.max(-90,Math.min(90,lat)))/2, c=(((lon+180)%360)+360)%360/2;
  var r0=Math.min(89,Math.floor(r)), c0=Math.floor(c)%180, c1=(c0+1)%180, fr=r-r0, fc=c-Math.floor(c);
  function v(rr,cc){ return GEOID[rr*180+cc]; }
  return v(r0,c0)*(1-fr)*(1-fc)+v(r0,c1)*(1-fr)*fc+v(r0+1,c0)*fr*(1-fc)+v(r0+1,c1)*fr*fc;
}
function parseIgc(text){
  var pts=[], pilot='', glider='', date=null, dayOff=0, lastSec=-1, geo=false, alg=false, netto=[], winds=[], nLast=-1, nOff=0, air=[];
  var lines=text.split(/\r?\n/);
  for(var i=0;i<lines.length;i++){
    var l=lines[i];
    if(l.indexOf('HFDTE')===0){ var m=l.match(/(\d{2})(\d{2})(\d{2})/); if(m) date=Date.UTC(2000+ +m[3], +m[2]-1, +m[1]); }
    else if(/^HFPLT/i.test(l)) pilot=(l.split(':')[1]||'').trim();
    else if(/^HFGTY/i.test(l)) glider=(l.split(':')[1]||'').trim();
    // SkyNav with a Vector Vario: LSKYNETTO,hhmmss,estimated netto,vario netto,estimated airspeed,TAS,IAS (m/s)
    else if(l.indexOf('LSKYNETTO,')===0){
      var q=l.split(','), hs=q[1]||''; var ns=(+hs.substr(0,2))*3600+(+hs.substr(2,2))*60+(+hs.substr(4,2));
      if(!isNaN(ns)){ if(nLast>=0 && ns<nLast-3600) nOff+=86400; nLast=ns;
        var num=function(x){ return x===''||x==null||isNaN(+x)?null:+x; };
        netto.push({t:(date||0)+(ns+nOff)*1000, est:num(q[2]), vv:num(q[3]), as:num(q[4]), tas:num(q[5]), ias:num(q[6]), hd:num(q[7]), vhd:num(q[8])}); }
    }
    // LSKYWIND,hhmmss,wind from circling: speed m/s,from °,Vector Vario's wind: speed,from (every 10 s)
    else if(l.indexOf('LSKYWIND,')===0){
      var w=l.split(','), ws=w[1]||''; var wsec=(+ws.substr(0,2))*3600+(+ws.substr(2,2))*60+(+ws.substr(4,2));
      var nm=function(x){ return x===''||x==null||isNaN(+x)?null:+x; };
      if(!isNaN(wsec)) winds.push({t:(date||0)+(wsec+(nLast>=0&&wsec<nLast-3600?nOff+86400:nOff))*1000, es:nm(w[2]), ed:nm(w[3]), vs:nm(w[4]), vd:nm(w[5])});
    }
    // Vector Vario's own IGC: an LXVVT line after each fix; W then 3 digits where the wind is from (°) and 3 digits its
    // speed (0.1 m/s): "W070029" = from 70°, 2.9 m/s (checked against the drift in the climbs). One every 5 s is plenty.
    else if(l.indexOf('LXVVT')===0 && pts.length){
      var vw=l.match(/W(\d{3})(\d{3})/), lt=pts[pts.length-1].t;
      if(vw && (!winds.length || lt-winds[winds.length-1].t>=5000)) winds.push({t:lt, es:null, ed:null, vs:+vw[2]/10, vd:+vw[1]});
      // T then the air temperature (0.1 °C, signed), H the relative humidity (0.1 %): for the cloudbase measured in climbs
      var th=l.match(/T([+-]\d{3})H(\d{3})/);
      if(th && (!air.length || lt-air[air.length-1].t>=2000)) air.push({t:lt, T:+th[1]/10, H:+th[2]/10});
    }
    // SkyNav with a vario that has air sensors: LSKYAIR,hhmmss,°C,% relative humidity,measured cloudbase (every 5 s)
    else if(l.indexOf('LSKYAIR,')===0){
      var qa=l.split(','), hsa=qa[1]||'', as=(+hsa.substr(0,2))*3600+(+hsa.substr(2,2))*60+(+hsa.substr(4,2));
      if(!isNaN(as) && qa[2]!=='' && qa[3]!=='') air.push({t:(date||0)+(as+(nLast>=0&&as<nLast-3600?nOff+86400:nOff))*1000, T:+qa[2], H:+qa[3]});
    }
    else if(/^HFALG/i.test(l)){ alg=true; geo=/GEO|MSL/i.test(l.split(':')[1]||''); }   // GPS height already above sea level
    else if(l[0]==='B' && l.length>=35){
      var sec=(+l.substr(1,2))*3600+(+l.substr(3,2))*60+(+l.substr(5,2));
      if(isNaN(sec)) continue;
      if(lastSec>=0 && sec<lastSec-3600) dayOff+=86400;   // past midnight UTC
      lastSec=sec;
      var lat=+l.substr(7,2)+(+l.substr(9,5))/60000; if(l[14]==='S') lat=-lat;
      var lon=+l.substr(15,3)+(+l.substr(18,5))/60000; if(l[23]==='W') lon=-lon;
      if(isNaN(lat)||isNaN(lon)||(lat===0&&lon===0)) continue;
      var pa=parseInt(l.substr(25,5),10)||0, ga=parseInt(l.substr(30,5),10)||0;
      var pt={t:(date||0)+(sec+dayOff)*1000, lat:lat, lon:lon, pa:pa, ga:ga};
      // several fixes in one second (some phones gave SkyNav before 0.9.58 up to 3 a second, all stamped with the same
      // second): one point per second, the last, or headings and climbs between them come out as nothing
      if(pts.length && pts[pts.length-1].t===pt.t) pts[pts.length-1]=pt; else pts.push(pt);
    }
  }
  var press=pts.some(function(p){return p.pa!==0;});
  pts.forEach(function(p){
    p.alt=press?p.pa:p.ga;
    // true height above sea level for 3D and Google Earth
    p.msl=p.ga ? (geo ? p.ga : Math.round(p.ga-geoidN(p.lat,p.lon))) : p.alt;
  });
  // gpsRef: what the GPS height is measured from: 'msl' or 'ell' as the file says, 'unknown' when it doesn't
  return {pilot:pilot, glider:glider, pts:pts, pressure:press, gpsGeoid:geo, gpsRef:alg?(geo?'msl':'ell'):'unknown', netto:netto, winds:winds, air:air};
}
function dist(a,b){
  var R=6371000, la1=a.lat*Math.PI/180, la2=b.lat*Math.PI/180, dl=(b.lat-a.lat)*Math.PI/180, dn=(b.lon-a.lon)*Math.PI/180;
  var h=Math.sin(dl/2)*Math.sin(dl/2)+Math.cos(la1)*Math.cos(la2)*Math.sin(dn/2)*Math.sin(dn/2);
  return 2*R*Math.asin(Math.min(1,Math.sqrt(h)));
}
function bearing(a,b){
  var la1=a.lat*Math.PI/180, la2=b.lat*Math.PI/180, dn=(b.lon-a.lon)*Math.PI/180;
  return (Math.atan2(Math.sin(dn)*Math.cos(la2),Math.cos(la1)*Math.sin(la2)-Math.sin(la1)*Math.cos(la2)*Math.cos(dn))*180/Math.PI+360)%360;
}
// Climb (±5 s), ground speed, stats, and thermals (circling in lift for at least 30 s)
function analyse(f){
  var p=f.pts, n=p.length, climb=new Array(n), spd=new Array(n), j0=0, j1=0;
  for(var i=0;i<n;i++){
    while(p[j0].t<p[i].t-5000) j0++;
    while(j1+1<n && p[j1+1].t<=p[i].t+5000) j1++;
    var dt=(p[j1].t-p[j0].t)/1000;
    climb[i]=dt>0?(p[j1].alt-p[j0].alt)/dt:0;
    var k=Math.max(0,i-1), dts=(p[i].t-p[k].t)/1000;
    spd[i]=dts>0?dist(p[k],p[i])/dts:0;
  }
  var len=0, maxAlt=-1e9, maxFrom=0, best=0;
  for(i=0;i<n;i++){
    if(i>0) len+=dist(p[i-1],p[i]);
    if(p[i].alt>maxAlt) maxAlt=p[i].alt;
    var d0=dist(p[0],p[i]); if(d0>maxFrom) maxFrom=d0;
  }
  // 30-s average climb, best of the flight
  j0=0;
  for(i=0;i<n;i++){
    while(p[j0].t<p[i].t-30000) j0++;
    var d30=(p[i].t-p[j0].t)/1000;
    if(d30>=25){ var c=(p[i].alt-p[j0].alt)/d30; if(c>best) best=c; }
  }
  // turning: heading change per second, smoothed over 20 s
  var turn=new Array(n).fill(0), hd=new Array(n).fill(null);
  for(i=1;i<n;i++) if(dist(p[i-1],p[i])>2) hd[i]=bearing(p[i-1],p[i]);
  var cum=new Array(n).fill(0);
  for(i=1;i<n;i++){
    var dh=0; if(hd[i]!==null && hd[i-1]!==null){ dh=((hd[i]-hd[i-1]+540)%360)-180; }
    cum[i]=cum[i-1]+Math.abs(dh);
  }
  j0=0; j1=0;
  for(i=0;i<n;i++){
    while(p[j0].t<p[i].t-10000) j0++;
    while(j1+1<n && p[j1+1].t<=p[i].t+10000) j1++;
    var dtt=(p[j1].t-p[j0].t)/1000;
    turn[i]=dtt>0?(cum[j1]-cum[j0])/dtt:0;
  }
  var thermals=[], s=-1;
  for(i=0;i<=n;i++){
    var on=i<n && turn[i]>=8;
    if(on && s<0) s=i;
    if(!on && s>=0){
      var e=i-1, dur=(p[e].t-p[s].t)/1000, gain=p[e].alt-p[s].alt;
      // circling climbs from 0.25 m/s: classed T (thermal) or L (lift) below, weaker ones are exploring
      if(dur>=30 && gain>0 && gain/dur>=0.25){
        var la=0, lo=0; for(var q=s;q<=e;q++){ la+=p[q].lat; lo+=p[q].lon; }
        var th={from:s, to:e, lat:la/(e-s+1), lon:lo/(e-s+1), avg:gain/dur, gain:gain, dur:dur};
        th.kd=thKind(f,th); thermals.push(th);
      }
      s=-1;
    }
  }
  // straight-line lift bands (L): 60 s+ without circling, holding height or climbing. Whether they're 300 m+ above
  // the ground (not ridge lift) is checked when drawn, against the map's terrain (thShown).
  // (kept apart from the circling thermals, which the stats, chart and comparisons count)
  var bands=[], bs=-1;
  for(i=0;i<=n;i++){
    if(i<n && turn[i]<8){
      if(bs<0) bs=i;
      // the minute up to here held height?
      var k0=i; while(k0>bs && p[i].t-p[k0-1].t<=60000) k0--;
      // ... while flying (18 km/h+ on average: not sitting on launch or walking)
      var sv=0; for(var q2=k0;q2<=i;q2++) sv+=spd[q2]; sv/=Math.max(1,i-k0+1);
      if(p[i].t-p[k0].t>=57000 && p[i].alt-p[k0].alt>=-5 && sv>=5){ var last=bands.length?bands[bands.length-1]:null;
        if(last && last.to>=k0-1) last.to=i; else bands.push({from:k0, to:i, band:true, kd:'L'}); }
    } else bs=-1;
  }
  bands.forEach(function(t){ var a0=p[t.from], b0=p[t.to], m=p[Math.floor((t.from+t.to)/2)];
    t.dur=(b0.t-a0.t)/1000; t.gain=b0.alt-a0.alt; t.avg=t.dur>0?t.gain/t.dur:0; t.lat=m.lat; t.lon=m.lon;
    t._core={lat:m.lat, lon:m.lon, alt:m.alt, t:m.t}; });
  return {climb:climb, spd:spd, len:len, maxAlt:maxAlt, maxFrom:maxFrom, best:best, thermals:thermals, bands:bands,
    dur:n>1?(p[n-1].t-p[0].t)/1000:0};
}

// ---- Several pilots: the same numbers side by side, and the thermals two pilots shared (same time, same
// place): who climbed better in them is the fairest comparison there is (same air, same moment).
function compareFlights(list){   // list: [{name, f, A}], first = main
  var rows=list.map(function(x){ return {name:x.name, f:x.f, A:x.A, r:insights(x.f,x.A)}; });
  var main=rows[0], shared=[], tips=[];
  var climbIn=function(f,t0,t1){ var p=f.pts, a=0, b; while(a<p.length-1 && p[a].t<t0) a++; b=a; while(b<p.length-1 && p[b].t<t1) b++; var d=(p[b].t-p[a].t)/1000; return d>=20?(p[b].alt-p[a].alt)/d:null; };
  rows.slice(1).forEach(function(o){
    main.A.thermals.forEach(function(t){
      var ta=main.f.pts[t.from].t, tb=main.f.pts[t.to].t;
      o.A.thermals.forEach(function(u){
        var ua=o.f.pts[u.from].t, ub=o.f.pts[u.to].t, a=Math.max(ta,ua), b=Math.min(tb,ub);
        if(b-a<45000 || dist(t,u)>600) return;
        var cm=climbIn(main.f,a,b), co=climbIn(o.f,a,b); if(cm==null || co==null) return;
        shared.push({t:a, other:o.name, me:cm, them:co, dur:(b-a)/1000});
      });
    });
  });
  var f1=function(x){ return (x>0?'+':'')+x.toFixed(1); };
  var meName=main.name;
  shared.sort(function(a,b){ return Math.abs(b.me-b.them)-Math.abs(a.me-a.them); });
  shared.slice(0,4).forEach(function(x){
    var d=x.them-x.me, who=d>0?x.other:meName;
    tips.push({t:x.t, text:'Same thermal as '+x.other+' ('+Math.round(x.dur/60)+' min together): '+meName+' '+f1(x.me)+' m/s, '+x.other+' '+f1(x.them)+' m/s. '+
      (Math.abs(d)<0.25?'About the same.':who+' climbed '+Math.abs(d).toFixed(1)+' m/s better: replay it and compare where each of you circled.')});
  });
  rows.slice(1).forEach(function(o){
    var a=main.r.num, b=o.r.num; if(!a || !b) return;
    if(a.avgTh && b.avgTh && Math.abs(a.avgTh-b.avgTh)>=0.3) tips.push({text:(b.avgTh>a.avgTh?o.name:meName)+' climbed better overall: '+f1(Math.max(a.avgTh,b.avgTh))+' vs '+f1(Math.min(a.avgTh,b.avgTh))+' m/s average in thermals.'});
    if(a.ld && b.ld && Math.abs(a.ld-b.ld)>=1.5) tips.push({text:(b.ld>a.ld?o.name:meName)+' glided better: 1:'+Math.max(a.ld,b.ld).toFixed(1)+' vs 1:'+Math.min(a.ld,b.ld).toFixed(1)+' between thermals (line choice and speed).'});
  });
  return {rows:rows, shared:shared, tips:tips};
}
// ---- Flight insights: what went well and what to try next, from the track alone (no barometer or
// terrain needed). Every finding points at a moment of the flight so the pilot can replay it.
// SkyNav's netto estimate (any vario: wind from circling + wing polar) against the Vector Vario's own netto,
// from the LSKYNETTO lines in a SkyNav IGC: overall, on glides and circling; and its airspeed estimate against TAS
function nettoCompare(f,A){
  var L=(f.netto||[]).filter(function(x){ return x.est!=null && x.vv!=null; });
  if(L.length<20 && !(f.winds||[]).length && !(f.netto||[]).some(function(x){ return x.hd!=null&&x.vhd!=null; })) return null;
  var circ=(A.thermals||[]).map(function(th){ return [f.pts[th.from].t, f.pts[th.to].t]; });
  var inTh=function(t){ for(var i=0;i<circ.length;i++) if(t>=circ[i][0]&&t<=circ[i][1]) return true; return false; };
  var stat=function(xs){ if(xs.length<10) return null; var d=xs.map(function(x){ return x.est-x.vv; });
    var bias=d.reduce(function(a,b){return a+b;},0)/d.length, mae=d.reduce(function(a,b){return a+Math.abs(b);},0)/d.length;
    var within=d.filter(function(x){ return Math.abs(x)<=0.3; }).length/d.length;
    return {n:xs.length, bias:bias, mae:mae, within:within}; };
  var ang=function(a,b){ var d=((a-b)%360+540)%360-180; return d; };
  var A2=(f.netto||[]).filter(function(x){ return x.as!=null && x.tas!=null; });
  var asd=A2.length>=10 ? A2.reduce(function(a,x){ return a+(x.as-x.tas); },0)/A2.length : null;
  var asm=A2.length>=10 ? A2.reduce(function(a,x){ return a+Math.abs(x.as-x.tas); },0)/A2.length : null;
  // heading on glides only (circling turns it all the time; a second's lag would dominate)
  var H=(f.netto||[]).filter(function(x){ return x.hd!=null && x.vhd!=null && !inTh(x.t); });
  var hd=H.length>=10 ? {n:H.length, bias:H.reduce(function(a,x){ return a+ang(x.hd,x.vhd); },0)/H.length, mae:H.reduce(function(a,x){ return a+Math.abs(ang(x.hd,x.vhd)); },0)/H.length} : null;
  var W=(f.winds||[]).filter(function(x){ return x.es!=null && x.vs!=null; });
  var wd=W.length>=3 ? {n:W.length, sb:W.reduce(function(a,x){ return a+(x.es-x.vs); },0)/W.length, sm:W.reduce(function(a,x){ return a+Math.abs(x.es-x.vs); },0)/W.length,
    dm:W.filter(function(x){ return x.ed!=null&&x.vd!=null&&x.vs>1.5; }).reduce(function(a,x,i,arr){ return a+Math.abs(ang(x.ed,x.vd))/arr.length; },0),
    dn:W.filter(function(x){ return x.ed!=null&&x.vd!=null&&x.vs>1.5; }).length} : null;
  // The same after averaging both over 10 s and 20 s and lining them up in time (best shift within ±5 s): second by
  // second the estimate jitters more and reacts about a second later, which hides how well they agree over a thermal
  // or a glide (Ketan's flight, 5 Dec: 45 % within 0.3 m/s second by second, 82 % at 10 s, 89 % at 20 s)
  var aligned=function(w){
    if(L.length<60) return null;
    var t0=L[0].t, n=Math.round((L[L.length-1].t-t0)/1000)+1, E=new Array(n), V=new Array(n);
    L.forEach(function(x){ var i=Math.round((x.t-t0)/1000); E[i]=x.est; V[i]=x.vv; });
    var avg=function(a){ var o=new Array(n); for(var i=0;i<n;i++){ var s=0,c=0; for(var j=Math.max(0,i-w+1);j<=i;j++) if(a[j]!=null){ s+=a[j]; c++; } o[i]=c>=w/2?s/c:null; } return o; };
    var Ea=avg(E), Va=avg(V), best=null;
    for(var k=-5;k<=5;k++){ var d=[];
      for(var i=0;i<n;i++){ var j=i+k; if(j<0||j>=n||Ea[j]==null||Va[i]==null) continue; d.push(Ea[j]-Va[i]); }
      if(d.length<30) continue;
      var bias=d.reduce(function(a,b){return a+b;},0)/d.length, mae=d.reduce(function(a,b){return a+Math.abs(b);},0)/d.length;
      var r={n:d.length, bias:bias, mae:mae, within:d.filter(function(x){ return Math.abs(x)<=0.3; }).length/d.length, shift:k};
      if(!best||r.mae<best.mae) best=r; }
    return best; };
  return {all:L.length>=20?stat(L):null, glide:stat(L.filter(function(x){ return !inTh(x.t); })), circ:stat(L.filter(function(x){ return inTh(x.t); })),
    a10:aligned(10), a20:aligned(20), asBias:asd, asMae:asm, head:hd, wind:wd, L:L, W:W};
}
function nettoSvg(L){   // both nettos over the flight (estimate dashed)
  var W=300, H=80, t0=L[0].t, t1=L[L.length-1].t, lo=-3, hi=3;
  var X=function(t){ return ((t-t0)/(t1-t0||1)*W).toFixed(1); }, Y=function(v){ return (H-(Math.max(lo,Math.min(hi,v))-lo)/(hi-lo)*H).toFixed(1); };
  var step=Math.max(1,Math.floor(L.length/300)), pa='', pb='';
  for(var i=0;i<L.length;i+=step){ pa+=(pa?'L':'M')+X(L[i].t)+','+Y(L[i].vv); pb+=(pb?'L':'M')+X(L[i].t)+','+Y(L[i].est); }
  return '<svg viewBox="0 0 '+W+' '+H+'" style="width:100%;height:80px;background:#f6f8fa;border-radius:6px"><line x1="0" x2="'+W+'" y1="'+Y(0)+'" y2="'+Y(0)+'" stroke="#c9d2dc"/>'+
    '<path d="'+pa+'" fill="none" stroke="#1f6fd1" stroke-width="1.3"/><path d="'+pb+'" fill="none" stroke="#e8792b" stroke-width="1.3" stroke-dasharray="3 2"/></svg>'+
    '<div style="font-size:11px;color:#5a6b7f"><span style="color:#1f6fd1">━ Vector Vario</span> &nbsp; <span style="color:#e8792b">╍ SkyNav estimate</span> &nbsp; (−3 … +3 m/s)</div>';
}
function insights(f,A){
  var p=f.pts, n=p.length, th=A.thermals, out={stats:[],good:[],tips:[]};
  if(n<60 || A.dur<300){ out.tips.push({text:'Flight too short for an analysis (under 5 minutes).'}); return out; }
  var mm=function(s){ s=Math.round(s); return s<90?s+' s':Math.round(s/60)+' min'; };
  var km=function(m){ return m<1000?Math.round(m)+' m':(m/1000).toFixed(1)+' km'; };
  var f1=function(x){ return (x>0?'+':'')+x.toFixed(1); };
  // time circling vs gliding
  var circ=0; th.forEach(function(t){ circ+=t.dur; });
  var gain=0; th.forEach(function(t){ gain+=t.gain; });
  var avgTh=circ>0?gain/circ:0;
  // per thermal: direction, circle time, the first 30 s (centring) and the last 60 s (leaving)
  var L={n:0,g:0,d:0}, R={n:0,g:0,d:0}, circleT=[];
  th.forEach(function(t){
    var sum=0, k, cw=0;
    for(k=t.from+1;k<=t.to;k++){ var b0=bearing(p[k-1],p[k]), b1=k+1<=t.to?bearing(p[k],p[k+1]):b0; var dh=((b1-b0+540)%360)-180; sum+=Math.abs(dh); cw+=dh; }
    t.right=cw>0; var S=t.right?R:L; S.n++; S.g+=t.gain; S.d+=t.dur;
    if(sum>300) circleT.push(t.dur/(sum/360));
    var j=t.from; while(j<t.to && p[j].t<p[t.from].t+30000) j++;
    t.first30=(p[j].alt-p[t.from].alt)/Math.max(1,(p[j].t-p[t.from].t)/1000);
    var k2=t.to; while(k2>t.from && p[k2].t>p[t.to].t-60000) k2--;
    t.last60=(p[t.to].alt-p[k2].alt)/Math.max(1,(p[t.to].t-p[k2].t)/1000);
    // strongest 20 s inside the thermal: how good the core was
    var best=0, a=t.from; for(k=t.from;k<=t.to;k++){ while(p[a].t<p[k].t-20000) a++; var dd=(p[k].t-p[a].t)/1000; if(dd>=15){ var c=(p[k].alt-p[a].alt)/dd; if(c>best) best=c; } }
    t.core=best;
  });
  // glides: stretches between thermals of at least 60 s
  var glides=[], prevEnd=0;
  th.concat([{from:n-1,to:n-1}]).forEach(function(t){
    var s0=prevEnd, e0=t.from; prevEnd=t.to;
    if(e0-s0<2 || (p[e0].t-p[s0].t)<60000) return;
    var dd=dist(p[s0],p[e0]), dh=p[s0].alt-p[e0].alt;
    glides.push({from:s0,to:e0,dist:dd,loss:dh,ld:dh>5?dd/dh:null,spd:dd/((p[e0].t-p[s0].t)/1000)});
  });
  // speed in sink vs in calm air while gliding (should fly faster in sink)
  var sinkS=0,sinkN=0,calmS=0,calmN=0;
  glides.forEach(function(g){ for(var k=g.from;k<=g.to;k++){ var c=A.climb[k]; if(c<-2){ sinkS+=A.spd[k]; sinkN++; } else if(c>-1 && c<0.5){ calmS+=A.spd[k]; calmN++; } } });
  var gTime=0, gDist=0, gLoss=0; glides.forEach(function(g){ gTime+=(p[g.to].t-p[g.from].t)/1000; gDist+=g.dist; gLoss+=Math.max(0,g.loss); });
  var avgLD=gLoss>20?gDist/gLoss:null;

  out.num={dur:A.dur, circPct:100*circ/A.dur, avgTh:avgTh, core:th.length?Math.max.apply(null,th.map(function(t){return t.core;})):0,
    ld:avgLD, circle:circleT.length?circleT.slice().sort(function(a,b){return a-b;})[circleT.length>>1]:null, maxAlt:A.maxAlt, from:A.maxFrom, len:A.len, n:th.length};
  out.stats.push(['Circling', mm(circ)+' ('+Math.round(100*circ/A.dur)+'%) in '+th.length+' thermals']);
  if(th.length) out.stats.push(['Average climb in thermals', f1(avgTh)+' m/s (best core '+f1(Math.max.apply(null,th.map(function(t){return t.core;})))+')']);
  if(glides.length) out.stats.push(['Gliding', mm(gTime)+', '+km(gDist)+(avgLD?', glide 1:'+avgLD.toFixed(1):'')]);
  if(circleT.length){ circleT.sort(function(a,b){return a-b;}); out.stats.push(['Time per circle', Math.round(circleT[circleT.length>>1])+' s (median)']); }
  if(L.n+R.n) out.stats.push(['Turn direction', 'left '+L.n+'× ('+(L.d?f1(L.g/L.d):'–')+' m/s) · right '+R.n+'× ('+(R.d?f1(R.g/R.d):'–')+' m/s)']);
  out.stats.push(['Distance', km(A.maxFrom)+' from takeoff, track '+km(A.len)]);

  // ---- findings
  if(!th.length){ out.tips.push({text:'No thermals were circled. If there was lift, try turning in the first good surge: a full 360 tells you more than flying straight through it.'}); return out; }
  // centring: climb in thermals vs the cores they had
  var weakCentre=th.filter(function(t){ return t.dur>=90 && t.core>1 && t.gain/t.dur<0.5*t.core; });
  if(weakCentre.length){ var w=weakCentre.slice().sort(function(a,b){ return b.dur-a.dur; })[0];   // the longest one: the clearest example
    out.tips.push({t:p[w.from].t, text:'Centring: in '+weakCentre.length+' thermal'+(weakCentre.length>1?'s':'')+' you climbed at less than half the core you found (e.g. '+f1(w.gain/w.dur)+' m/s vs a core of '+f1(w.core)+'). When the vario surges, flatten the turn for 2–3 s, then bank back in to move your circle onto the core.'}); }
  else if(avgTh>0.8) out.good.push({text:'Well centred: your average climb in thermals ('+f1(avgTh)+' m/s) was close to the cores you found.'});
  // slow to centre
  var slow=th.filter(function(t){ return t.dur>=120 && t.first30<0.3*t.gain/t.dur; });
  if(slow.length) out.tips.push({t:p[slow[0].from].t, text:'Slow start: in '+slow.length+' thermal'+(slow.length>1?'s':'')+' the first 30 s climbed little compared with the rest. Commit to the turn on the strong side, where the surge was, rather than circling where you first felt it.'});
  // stayed in weakening lift
  var late=th.filter(function(t){ return t.dur>=150 && t.last60<0.3*Math.max(0.2,t.gain/t.dur) && t.last60<0.4; });
  if(late.length){ var lt=0; late.forEach(function(t){ lt+=60; });
    out.tips.push({t:p[late[0].to].t-60000, text:'Leaving: you stayed about '+mm(lt)+' in total in thermals that had already weakened (last minute under '+f1(0.4)+' m/s). Leave when the climb drops to about half of what the thermal gave you, unless you need the height for a crossing.'}); }
  // weak thermals taken when better ones existed
  var weak=th.filter(function(t){ return t.gain/t.dur<0.5 && t.dur>=120; }), weakT=0; weak.forEach(function(t){ weakT+=t.dur; });
  var strong=th.filter(function(t){ return t.gain/t.dur>=1.2; });
  if(weak.length && strong.length && weakT>=240)
    out.tips.push({t:p[weak[0].from].t, text:'Weak lift: '+mm(weakT)+' was spent circling in lift under 0.5 m/s, while the day also had thermals over 1.2 m/s. High up, keep gliding to the next good source; take weak lift only when low.'});
  // direction
  if(L.n>=3 && R.n>=3 && L.d>180 && R.d>180){ var lc=L.g/L.d, rc=R.g/R.d;
    if(Math.abs(lc-rc)>0.4) out.tips.push({text:'Turn direction: you climbed better turning '+(lc>rc?'left':'right')+' ('+f1(Math.max(lc,rc))+' vs '+f1(Math.min(lc,rc))+' m/s). Practise centring in your weaker direction on easy days.'});
    else out.good.push({text:'You centre equally well in both directions.'}); }
  else if(L.n+R.n>=4 && (L.n===0 || R.n===0)) out.tips.push({text:'You only turned '+(L.n?'left':'right')+'. Turning the other way is sometimes needed (traffic rules, the side the core is on): practise it on easy days.'});
  // circle size
  if(circleT.length>=3){ var med=circleT[circleT.length>>1];
    if(med>30) out.tips.push({text:'Wide circles: about '+Math.round(med)+' s per turn. In most thermals a steadier, steeper bank (18–25 s per circle) keeps you nearer the core.'});
    else if(med<14) out.tips.push({text:'Very tight circles: about '+Math.round(med)+' s per turn. Such steep banks sink more; ease off a little unless the core is really narrow.'});
    else out.good.push({text:'Good circle size: about '+Math.round(med)+' s per turn.'}); }
  // speed in sink
  if(sinkN>=20 && calmN>=20){ var vs=sinkS/sinkN*3.6, vc=calmS/calmN*3.6;
    if(vs<vc+3) out.tips.push({t:null, text:'Speed in sink: you flew about as fast in strong sink ('+Math.round(vs)+' km/h) as in calm air ('+Math.round(vc)+' km/h). Use the speed bar in sink to spend less time in it, and slow down again in lift.'});
    else out.good.push({text:'You sped up in sink ('+Math.round(vs)+' vs '+Math.round(vc)+' km/h in calm air).'}); }
  // worst glide
  var bad=glides.filter(function(g){ return g.ld!=null && g.dist>1500 && g.ld<5; }).sort(function(a,b){ return a.ld-b.ld; })[0];
  if(bad) out.tips.push({t:p[bad.from].t, w:3, text:'Hard glide: 1:'+bad.ld.toFixed(1)+' over '+km(bad.dist)+' (lost '+Math.round(bad.loss)+' m'+(bad.spd*3.6<25?', at only '+Math.round(bad.spd*3.6)+' km/h over the ground: probably into wind':'')+'). Look for a better line next time: along sunny slopes, under clouds or upwind of the trigger, rather than straight through sinking air'+(bad.spd*3.6<25?'; into wind, use some speed bar':'')+'.'});
  if(avgLD && avgLD>=8) out.good.push({text:'Efficient gliding: 1:'+avgLD.toFixed(1)+' on average between thermals.'});
  // best thermal
  var bt=th.slice().sort(function(a,b){ return b.gain/b.dur-a.gain/a.dur; })[0];
  out.good.push({t:p[bt.from].t, text:'Best thermal: '+f1(bt.gain/bt.dur)+' m/s average, +'+Math.round(bt.gain)+' m in '+mm(bt.dur)+'.'});
  var W={'Centring':9,'Weak lift':8,'Leaving':7,'Speed in sink':6,'Slow start':5,'Hard glide':4,'Wide circles':4,'Very tight':4,'Turn direction':3,'You only':2};
  out.tips.forEach(function(x){ x.w=0; for(var k in W) if(x.text.indexOf(k)===0) x.w=W[k]; });
  out.tips.sort(function(a,b){ return b.w-a.w; }); out.tips=out.tips.slice(0,4);
  if(!out.tips.length) out.tips.push({text:'Nothing stands out. Next step: fly further from the hill. Pick the next thermal source before you leave the current one.'});
  return out;
}
`;

// Browser part: map, graph and controls. Uses parseIgc/analyse above plus map/STYLES from the page.
export const REPLAY_UI = GLIDER3D + CUSPOTS + String.raw`
var F=null, A=null, pos=0, playing=false, speed=30, follow=false, timer=null;
// More pilots flying together: each extra IGC is drawn in its own colour, all on one clock (UTC times
// in the files). The main flight (F) keeps the lift colours, thermals and stats; tap a name to make it main.
var dragging=false, OTH=[], curT=0, T0=0, T1=1;
var PCOL=['#8e24aa','#e8231a','#00897b','#f57c00','#c2185b','#303f9f','#6d4c41','#0097a7','#7cb342','#5e35b1'];
// Some loggers record for a long time on the ground: cut each file to takeoff..landing (first and last
// moment of 10-s ground speed over 5 m/s or climb/sink over 1.5 m/s), keeping 30 s either side
function airOnly(f){
  var p=f.pts, n=p.length, a=-1, b=-1, j=0;
  for(var i=0;i<n;i++){
    while(p[j].t<p[i].t-10000) j++;
    var dt=(p[i].t-p[j].t)/1000; if(dt<5) continue;
    if(dist(p[j],p[i])/dt>5 || Math.abs(p[i].alt-p[j].alt)/dt>1.5){ if(a<0) a=j; b=i; }
  }
  if(a<0) return f;
  var t0=p[a].t-30000, t1=p[b].t+30000, q=p.filter(function(x){ return x.t>=t0 && x.t<=t1; });
  if(q.length>=2) f.pts=q;
  return f;
}
// position between two fixes at time t (IGC fixes are 1 s or more apart: without this the glider and camera jump)
function ptAt(f,t){
  var p=f.pts, j=idxAtT(f,t), a=p[j], b=p[Math.min(p.length-1,j+1)];
  if(b===a || b.t<=a.t || t<=a.t) return a;
  var u=Math.min(1,(t-a.t)/(b.t-a.t)), L=function(x,y){ return x+(y-x)*u; };
  return {t:t, lat:L(a.lat,b.lat), lon:L(a.lon,b.lon), alt:Math.round(L(a.alt,b.alt)), msl:L(a.msl,b.msl)};
}
function idxAtT(f,t){ var p=f.pts, a=0, b=p.length-1; if(t<=p[0].t) return 0; while(a<b){ var m=(a+b+1)>>1; if(p[m].t<=t) a=m; else b=m-1; } return a; }
function span(){ var all=[F].concat(OTH.map(function(o){return o.f;})); T0=Math.min.apply(null,all.map(function(f){return f.pts[0].t;})); T1=Math.max.apply(null,all.map(function(f){return f.pts[f.pts.length-1].t;})); }
function inAir(f,t){ return t>=f.pts[0].t && t<=f.pts[f.pts.length-1].t; }
EXAG3D=1;   // true-scale terrain, so the 3D flight sits at the right height over it
// ---- 3D: the flight drawn in the air at its GPS height (deck.gl, loaded only when 3D is switched on)
var overlay=null, deckData=null;
function ensureDeck(cb){
  if(window.deck && window.deck.MapboxOverlay) return cb();
  var sc=document.createElement('script'); sc.src='/lib/deck.gl-9.4.1/dist.min.js';
  sc.onload=cb; sc.onerror=function(){ document.getElementById('msg3d').textContent='3D flight could not load (no internet?)'; };
  document.head.appendChild(sc);
}
function rgb(c){ if(c[0]==='#'){ var x=parseInt(c.slice(1),16); return [(x>>16)&255,(x>>8)&255,x&255]; } var m=c.match(/\d+/g); return [+m[0],+m[1],+m[2]]; }
function h3(q){ return q.msl; }   // GPS height above sea level (pressure altitude is not true height)
// ---- 3D shapes for deck.gl SimpleMeshLayer (metres; x = forward/east, y = north/left, z = up)
// tube thickness: about 5 px on screen, 1.5 m in pilot view; stepped so zooming doesn't rebuild it every frame
function tubeW(pvm){
  if(pvm) return 1.5;
  var mpp=78271.5*Math.cos(map.getCenter().lat*Math.PI/180)/Math.pow(2,map.getZoom());
  return Math.pow(1.3,Math.round(Math.log(Math.max(1.5,Math.min(80,5*mpp)))/Math.log(1.3)));
}
function buildDeckData(){
  var p=F.pts, step=Math.max(1,Math.floor(p.length/3000)), segs=[];
  for(var i=step;i<p.length;i+=step){
    segs.push(tubeSeg(p[i-step],p[i],h3(p[i-step]),h3(p[i]),{i:i,t:p[i].t,color:rgb(liftCol(A.climb[i]))}));
  }
  var labels=A.thermals.concat(A.bands||[]).filter(thShown).map(function(t){ var top=0, i0=t.from; for(var k=t.from;k<=t.to;k++) top=Math.max(top,h3(p[k]));
    var cp=coreOf(t); return {i:i0, pos:[cp.lon,cp.lat,cp.alt], kd:t.kd||'T', text:(t.avg>=0?'+':'')+t.avg.toFixed(1)+' m/s'}; });   // at the core, on the spiral
  deckData={segs:segs, labels:labels};
}
function head3d(){
  var a=F.pts[headIdx(3000)], q=ptAt(F,curT);
  if(!progressive() || curT<=a.t+50) return [];
  return [tubeSeg(a,q,h3(a),h3(q),{color:rgb(liftCol(A.climb[pos]))})];
}
// ---- Clouds in 3D, from the forecast (Open-Meteo, as the winds): on a 5 × 5 grid over the flight, each hour's low
// cloud cover and the cloud base worked out from the temperature and dew point near the ground (base ≈ 125 m for
// each °C of difference, above the ground). Where the model has low cloud, puffs at that base, more of them for more
// cover. The model knows how much cloud there is around, not where each cloud is: the puffs are placed at random in
// their grid cell, the same way every time. Settings → Clouds (forecast) shows or hides them.
// Clouds: 'auto' = from the forecast; or the pilot says how cloudy it was (the model often misses fair-weather
// cumulus): 'few' 15 %, 'sct' 35 %, 'bkn' 65 % of the sky; 'off'.
// Open-Meteo answers about days that are over (a replayed flight's day) never change: kept in this browser (the last
// 30), so replaying a flight again asks nothing, and the free limit per connection (429) is rarely reached
function omFetch(url, past){
  var key='om:'+url.length+':'+url.slice(-40)+':'+url.split('').reduce(function(h,c){ return (h*31+c.charCodeAt(0))|0; },7);
  if(past){ try{ var hit=localStorage.getItem(key); if(hit) return Promise.resolve({ok:true,status:200,json:function(){ return Promise.resolve(JSON.parse(hit)); }}); }catch(e){} }
  return omTry(url).then(function(r){
    if(!r.ok || !past) return r;
    return r.text().then(function(t){
      try{ var idx=JSON.parse(localStorage.getItem('om:index')||'[]'); idx=idx.filter(function(x){ return x!==key; }); idx.push(key);
        while(idx.length>30){ localStorage.removeItem(idx.shift()); }
        localStorage.setItem(key,t); localStorage.setItem('om:index',JSON.stringify(idx)); }catch(e){}
      return {ok:true,status:r.status,json:function(){ return Promise.resolve(JSON.parse(t)); }}; }); });
}
// Open-Meteo through the SkyNav server first (its cache answers repeated requests from everyone), else straight from
// this browser (its own free limit): never worse than asking directly
function omTry(u){
  var m=/^https:\/\/(api|historical-forecast-api)\.open-meteo\.com\/v1\/forecast(\?.*)$/.exec(u);
  if(!m) return fetch(u);
  return fetch('/om/'+(m[1]==='api'?'forecast':'historical')+m[2]).then(function(r){ return r.ok?r:fetch(u); }, function(){ return fetch(u); });
}
function dayOver(d){ return d < new Date().toISOString().slice(0,10); }
var cloudMode='auto'; try{ cloudMode=localStorage.getItem('replayCloudMode')||(localStorage.getItem('replayClouds')==='0'?'off':'auto'); }catch(e){}
var showClouds=cloudMode!=='off';
var CLOUD_COVER={few:15, sct:35, bkn:65};
var CLOUD_IMG=null;
function cloudImg(){
  if(CLOUD_IMG) return CLOUD_IMG;
  var c=document.createElement('canvas'); c.width=256; c.height=128; var g=c.getContext('2d');
  // a few soft round puffs on a flat base
  [[128,78,52],[82,88,38],[176,86,40],[108,58,40],[152,60,36],[60,98,26],[198,98,26]].forEach(function(b){
    var r=g.createRadialGradient(b[0],b[1],b[2]*0.2,b[0],b[1],b[2]);
    r.addColorStop(0,'rgba(255,255,255,0.95)'); r.addColorStop(0.6,'rgba(250,250,252,0.75)'); r.addColorStop(1,'rgba(240,242,246,0)');
    g.fillStyle=r; g.beginPath(); g.arc(b[0],b[1],b[2],0,2*Math.PI); g.fill(); });
  // a slightly grey, flat underside
  g.globalCompositeOperation='source-atop'; var u=g.createLinearGradient(0,70,0,128); u.addColorStop(0,'rgba(0,0,0,0)'); u.addColorStop(1,'rgba(120,128,140,0.35)');
  g.fillStyle=u; g.fillRect(0,0,256,128); g.globalCompositeOperation='destination-out'; g.fillRect(0,116,256,12);
  CLOUD_IMG=c.toDataURL(); return CLOUD_IMG;
}
function cloudGrid(f){
  if(f._clouds!==undefined) return f._clouds;
  var la0=Infinity,la1=-Infinity,lo0=Infinity,lo1=-Infinity; f.pts.forEach(function(q){ la0=Math.min(la0,q.lat); la1=Math.max(la1,q.lat); lo0=Math.min(lo0,q.lon); lo1=Math.max(lo1,q.lon); });
  la0-=0.08; la1+=0.08; lo0-=0.08; lo1+=0.08;
  // 3 × 3 = 9 places (was 25): Open-Meteo counts each place as a call
  var N=3, lats=[], lons=[]; for(var i=0;i<N;i++) for(var j=0;j<N;j++){ lats.push((la0+(la1-la0)*(i+0.5)/N).toFixed(3)); lons.push((lo0+(lo1-lo0)*(j+0.5)/N).toFixed(3)); }
  var q=f.pts[0], d0=new Date(q.t).toISOString().slice(0,10), d1=new Date(f.pts[f.pts.length-1].t).toISOString().slice(0,10);
  var host=Date.now()-q.t>80*864e5?'historical-forecast-api.open-meteo.com':'api.open-meteo.com';
  f._clouds=null;
  omFetch('https://'+host+'/v1/forecast?latitude='+lats.join(',')+'&longitude='+lons.join(',')+'&hourly=temperature_2m,dew_point_2m,cloud_cover_low,boundary_layer_height'+
    '&start_date='+d0+'&end_date='+d1+'&timeformat=unixtime&timezone=GMT', dayOver(d1))
    .then(function(r){
      // refused (Open-Meteo's free limit per hour or day is used up: 429) or down: say so, and try again in 2 minutes
      if(!r.ok){ console.warn('Clouds: the forecast (Open-Meteo) answered '+r.status+(r.status===429?' (too many requests from this connection for now)':'')+'; trying again in 2 min');
        cloudFail('not available right now ('+(r.status===429?'Open-Meteo request limit reached for this connection':'Open-Meteo answered '+r.status)+'), trying again every 2 min', f); return null; }
      CLOUD_FC=''; cloudNote(); return r.json(); }).then(function(j){
      if(!j) return; var arr=Array.isArray(j)?j:[j];
      f._clouds={cellLat:(la1-la0)/N, cellLon:(lo1-lo0)/N, pts:arr.filter(function(o){ return o&&o.hourly&&o.hourly.time; }).map(function(o){
        return {lat:o.latitude, lon:o.longitude, el:o.elevation||0, H:o.hourly}; })};
      cloudCache=null; draw3dNow();
    }).catch(function(e){ console.warn('Clouds: no forecast ('+(e&&e.message||e)+'); trying again in 2 min');
      cloudFail('not available right now (no connection to Open-Meteo), trying again every 2 min', f); });
  return null;
}
// why there are no clouds, under Settings → Clouds (empty once the forecast came); asked again 2 minutes later
var CLOUD_FC='';
function cloudFail(msg, f){ CLOUD_FC='Clouds (forecast): '+msg; cloudNote();
  setTimeout(function(){ if(f._clouds===null){ f._clouds=undefined; cloudCache=null; draw3dNow(); } },120000); }
var WIND_FC='';
function cloudNote(){ fcDot([CLOUD_FC, WIND_FC].filter(function(x){ return x; }).join('\n')); }
// A small red dot next to ⚙ Settings while the forecast (clouds, forecast wind) can't be had: hover it (or tap it on
// a phone) for why. It goes by itself once the forecast comes.
function fcDot(msg){ var b=document.getElementById('setb'); if(!b) return; var d=document.getElementById('fcdot');
  if(!d){ d=document.createElement('span'); d.id='fcdot'; d.style.cssText='display:inline-block;width:11px;height:11px;border-radius:50%;background:#e0352b;'+
      'box-shadow:0 0 0 2px #fff,0 0 4px #e0352b;margin:0 4px 0 6px;vertical-align:middle;cursor:help;flex:none';
    d.onclick=function(e){ e.stopPropagation(); alert(d.title); };
    b.parentNode.insertBefore(d,b.nextSibling); }
  d.title=msg+(msg?'\n\nThis is not a fault in SkyNav: Open-Meteo, the free forecast service, limits how often one internet connection may ask. Your own wind (from your turns) still shows.':'');
  d.style.display=msg?'inline-block':'none'; }
// Cloudbase measured in the climbs (as the app: core/Cloudbase.kt) when the IGC has air temperature and humidity
// (Vector Vario, or SkyNav with one): rising air cools ~1 °C per 100 m and its dew point ~0.2 °C, so cloud forms
// about 125 m higher for each °C between them. The median over the upper half of each climb.
function dewPt(t,rh){ var a=17.62,b=243.12,g=Math.log(Math.max(1,Math.min(100,rh))/100)+a*t/(b+t); return b*g/(a-g); }
function measuredBases(){
  if(A._mb) return A._mb;
  var air=F.air||[], out=[];
  if(air.length) (A.thermals||[]).forEach(function(th){
    var p=F.pts, t0=p[th.from].t, t1=p[th.to].t, a0=h3(p[th.from]), S=[];
    air.forEach(function(x){ if(x.t>=t0 && x.t<=t1 && x.H>=5){ var h=h3(ptAt(F,x.t)); S.push([h, h+125*(x.T-dewPt(x.T,x.H))]); } });
    if(!S.length) return; var top=Math.max.apply(null,S.map(function(s){ return s[0]; }));
    if(top-a0<60) return;
    var up=S.filter(function(s){ return s[0]>=a0+(top-a0)*0.5; }).map(function(s){ return s[1]; }).sort(function(x,y){ return x-y; });
    if(up.length<10) return; var m=up[Math.floor(up.length/2)]; if(m<top) return;
    out.push({t:t1, from:t0, base:m}); });
  return (A._mb=out);
}
/** The cloudbase now: measured in the climbs if the file has the sensors, else null (the forecast then). */
function baseNow(){
  var L=measuredBases(); if(!L.length) return null;
  var b=null; L.forEach(function(x){ if(x.from<=curT) b=x; }); return b||L[0];
}
/** The highest anyone in the replay climbed within an hour of now: cloud can't be lower than that. */
function topNear(){
  var hi=-Infinity; [F].concat(OTH.map(function(o){ return o.f; })).forEach(function(f){
    f.pts.forEach(function(q){ if(Math.abs(q.t-curT)<=3600000) hi=Math.max(hi,h3(q)); }); }); return hi; }
function rnd(seed){ var x=Math.sin(seed*12.9898)*43758.5453; return x-Math.floor(x); }
var cloudCache=null;
function cloudsNow(){
  if(!showClouds || !F) return [];
  var G=cloudGrid(F);   // null until the forecast is in (or if it can't be had): the clouds over thermals still show
  var hr=Math.floor(curT/3600000), mb=baseNow(), key=hr+'|'+Math.floor(curT/60000)+'|'+(mb?Math.round(mb.base/20):'f')+'|'+(G?1:0);
  if(cloudCache && cloudCache.key===key) return cloudCache.d;
  var out=[], hiTop=topNear(), raised=false;
  var fcBase=null;   // the forecast's base at the grid point nearest each thermal, for its cloud
  var wl0=windList(), wNow=null; wl0.forEach(function(x){ if(x.t<=curT) wNow=x; }); if(!wNow && wl0.length) wNow=wl0[0];
  (G?G.pts:[]).forEach(function(p,pi){
    var H=p.H, i=0, best=Infinity; H.time.forEach(function(t,k){ var d=Math.abs(t*1000-curT); if(d<best){ best=d; i=k; } });
    var cov=H.cloud_cover_low[i], T=H.temperature_2m[i], Td=H.dew_point_2m[i], blh=H.boundary_layer_height?H.boundary_layer_height[i]:null;
    if(T==null || Td==null) return;
    // measured in the climbs when the file has the sensors; else the forecast's, but never below where pilots climbed
    var fb=p.el+Math.max(300,Math.min(4000,125*(T-Td)));
    var base=mb?mb.base:Math.max(fb, hiTop+100); if(!mb && hiTop+100>fb) raised=true;
    // a cumulus day here: the model has low cloud, or its thermals reach the cloud base (the app's "not blue")
    var cu=(cov!=null && cov>=8) || (blh!=null && p.el+blh>=base-50);
    (fcBase=fcBase||[]).push({lat:p.lat, lon:p.lon, b:base, cu:cu, top:blh!=null?p.el+blh:null});
    if(CLOUD_COVER[cloudMode]) cov=CLOUD_COVER[cloudMode];
    // the model's low cloud often misses fair-weather cumulus: on a cumulus day draw scattered ones anyway, more the
    // higher its thermals go above the base
    else if((cov==null || cov<8) && cu) cov=Math.min(50, 20+(p.el+blh-base)/20);
    if(cov==null || cov<8) return;
    var n=Math.round(cov/100*14);   // 3 × 3 bigger cells: about as many clouds as the 5 × 5 grid gave
    // over likely triggers in the cell (ridge tops, sunny slopes), drifted downwind to where the column reaches the base
    cuSpots(p.lat,p.lon,G.cellLat,G.cellLon,n,pi*97+hr,hr*3600000+1800000).forEach(function(c,k){ var s=pi*97+k*13+hr;
      var xy=cuDrift(c,base,p.el,wNow);
      out.push({p:[xy[0],xy[1],base], s:700+rnd(s+9)*900, a:Math.round(130+60*rnd(s+3))}); });
  });
  if(G) cuChip(showClouds?(mb?'\u2601 Cloud base ~'+Math.round(mb.base/50)*50+' m, measured in the climbs (air temperature and humidity) \u00b7 positions indicative':cuSummary(fcBase||[],raised)):'');
  // and a cloud over each thermal you climbed (T) in the last 30 min, or the next 10: where its column reaches the
  // base, carried on downwind from the top of your climb at the climb's rate (the one cloud that is really there)
  // only when there are cumulus: you said so (Few / Scattered / Broken), or the forecast has a cumulus day there.
  // On a blue day (thermals stop below the base) a thermal has no cloud on top.
  var near=function(q){ var nb=null, nd=Infinity; (fcBase||[]).forEach(function(g){ var d=Math.abs(g.lat-q.lat)+Math.abs(g.lon-q.lon); if(d<nd){ nd=d; nb=g; } }); return nb; };
  var wl=windList(), baseFor=function(q){ var g=near(q); return mb?mb.base:Math.max(hiTop+100, g?g.b:h3(q)+300); };
  (A.thermals||[]).forEach(function(th,ti){
    if(th.kd!=='T') return; var q=F.pts[th.to], dt=curT-q.t; if(dt<-600000 || dt>1800000) return;
    if(!CLOUD_COVER[cloudMode]){ var g=near(q); if(!g || !g.cu) return; }
    var w=null; wl.forEach(function(x){ if(x.t<=q.t) w=x; }); if(!w && wl.length) w=wl[0];
    var b=baseFor(q), rise=Math.max(0,b-h3(q))/Math.max(0.5,th.avg||1), e=w?w.e*rise:0, n=w?w.n*rise:0;
    var c=moveM(q,e,n);
    out.push({p:[c.lon,c.lat,b], s:1500, a:235});
    out.push({p:[c.lon+0.004,c.lat+0.002,b], s:1000, a:215}); out.push({p:[c.lon-0.004,c.lat-0.001,b], s:1100, a:215});
  });
  cloudCache={key:key, d:out}; return out;
}
function cloudLayer(D){
  var d=cloudsNow(); if(!d.length) return [];
  return [new D.IconLayer({id:'clouds3d', data:d, getPosition:function(x){ return x.p; },
    getIcon:function(){ return {url:cloudImg(), width:256, height:128, anchorY:116}; },
    sizeUnits:'meters', getSize:function(x){ return x.s; }, billboard:true,
    getColor:function(x){ return [255,255,255,x.a]; }, parameters:{depthWrite:false}})];
}
function setCloudMode(m){ cloudMode=m; showClouds=m!=='off'; if(!showClouds) cuChip(''); try{ localStorage.setItem('replayCloudMode',m); }catch(e){} document.getElementById('cloudsel').value=m; cloudCache=null; draw3dNow(); }
function deckLayers(pvm){
  if(!deckData) return [];
  var q=F.pts[pos], D=window.deck, prog=progressive();
  // the tube data only changes when a new fix is reached: keep the same arrays between frames so deck.gl
  // doesn't rebuild thousands of tube pieces 60 times a second
  var heads=[], w=tubeW(pvm), cnt=[], key;
  OTH.forEach(function(o){
    var pp=o.f.pts;
    if(!o.tube){ var st=Math.max(1,Math.floor(pp.length/1500)), cc=rgb(o.col); o.tube=[];
      for(var k=st;k<pp.length;k+=st) o.tube.push(tubeSeg(pp[k-st],pp[k],h3(pp[k-st]),h3(pp[k]),{t:pp[k].t,color:cc})); }
    var n=0; while(n<o.tube.length && (!prog || o.tube[n].t<=curT)) n++; cnt.push(n);
    if(prog && curT<pp[0].t) return;
    var qq=ptAt(o.f,curT); heads.push({p:[qq.lon,qq.lat,h3(qq)],color:rgb(o.col),text:othLabel(o,qq)});
  });
  if(barMini || narrowBar()){ var qm=ptAt(F,curT); heads.push({p:[qm.lon,qm.lat,h3(qm)],color:[31,79,209],text:mainLabel()}); }
  var tailOn=showTail && prog;
  key=(prog?pos:-1)+'|'+cnt.join(',')+'|'+OTH.length+(tailOn?'|t'+Math.floor(curT/500):'');
  if(deckData.key!==key){
    deckData.key=key;
    deckData.vsegs=prog?deckData.segs.filter(function(d){return d.i<=pos;}):deckData.segs;
    // Tail: only the last TAIL_S s, fading (alpha in the colour)
    var tailOf=function(list){ var t0=curT-TAIL_S*1000; return list.filter(function(d){ return d.t>=t0 && d.t<=curT+1000; }).map(function(d){
      var o=Math.max(0.05,1-(curT-d.t)/(TAIL_S*1000)), c=d.color; return Object.assign({},d,{color:[c[0],c[1],c[2],Math.round(255*o)]}); }); };
    if(tailOn) deckData.vsegs=tailOf(deckData.vsegs);
    deckData.vlabs=prog?deckData.labels.filter(function(d){return d.i<=pos;}):deckData.labels;
    var o2=[]; OTH.forEach(function(o,ix){ for(var k3=0;k3<cnt[ix];k3++) o2.push(o.tube[k3]); }); deckData.voth=tailOn?tailOf(o2):o2;
  }
  var segs=deckData.vsegs, labs=deckData.vlabs, oth=deckData.voth;
  if(pvm && pvCam){
    // the track just flown (and earlier circles in the same thermal) passes right by the camera: leave out
    // pieces within 150 m of it, recomputed only when the camera has moved about 20 m
    var ck=Math.round(pvCam[0]*5000)+','+Math.round(pvCam[1]*5000)+'|'+deckData.key;
    if(deckData.pvKey!==ck){ deckData.pvKey=ck;
      var cl=Math.cos(pvCam[1]*Math.PI/180), near=function(d){ var dx=(d.mid[0]-pvCam[0])*111320*cl, dy=(d.mid[1]-pvCam[1])*111320; return dx*dx+dy*dy<150*150; };
      deckData.pvSegs=segs.filter(function(d){ return !near(d); }); deckData.pvOth=oth.filter(function(d){ return !near(d); }); }
    segs=deckData.pvSegs; oth=deckData.pvOth;
  }
  return [
    tubeLayer(D,'oth3d',oth,w*0.75,0.9),
    new D.TextLayer({id:'othlab3d',data:heads,getPosition:function(d){return d.p;},getText:function(d){return d.text;},getSize:13,getPixelOffset:[0,-26],getColor:[20,34,53],background:true,getBackgroundColor:[255,255,255,128],backgroundPadding:[5,2,5,2],getBorderColor:function(d){return d.color;},getBorderWidth:2,fontWeight:'bold',characterSet:'auto'}),
    pvm?null:tubeLayer(D,'trkghost3d',segs,w*0.6,0.28,true),   // faint copy drawn through the terrain: track behind a ridge stays visible
    tubeLayer(D,'trk3d',segs,w),
    pvm?null:tubeLayer(D,'trkhead3d',head3d(),w),
    // each thermal as in the app: a golden circle with a T at its core, the climb just above it
    new D.ScatterplotLayer({id:'thdot3d',data:showTh?labs:[],getPosition:function(d){return d.pos;},radiusUnits:'pixels',getRadius:10,
      getFillColor:[255,179,0],stroked:true,getLineColor:[74,47,0],lineWidthUnits:'pixels',getLineWidth:2,billboard:true,parameters:{depthTest:false}}),
    new D.TextLayer({id:'thT3d',data:showTh?labs:[],getPosition:function(d){return d.pos;},getText:function(d){return d.kd||'T';},
      getSize:14,getColor:[58,36,0],fontSettings:{sdf:true},fontWeight:'bold',parameters:{depthTest:false}}),
    new D.TextLayer({id:'th3d',data:showTh?labs:[],getPosition:function(d){return d.pos;},getText:function(d){return d.text;},getPixelOffset:[0,-22],
      getSize:13,getColor:[110,47,0],background:true,getBackgroundColor:[255,255,255,128],backgroundPadding:[4,1,4,1],fontWeight:'bold',parameters:{depthTest:false}}),
  ].concat(trig3d(D),[
    new D.SimpleMeshLayer({id:'glider3d',data:gliderData(),mesh:gliderMesh(),sizeScale:gliderScale(pvm),
      getPosition:function(d){return d.p;},getColor:function(d){return d.color;},
      getOrientation:function(d){return [0,90-d.hd,GSIGN*d.bank];},   // [pitch, yaw, roll]: the model faces east, yaw counter-clockwise
      material:{ambient:0.75,diffuse:0.5,shininess:20,specularColor:[60,60,60]}}),
  ], cloudLayer(D));
}
// ---- the pilot drawn as a paraglider: a 3D wing in the air, a wing icon on the flat map. Nose = heading over the
// last 3 s; in 3D the wing banks in turns (bank = atan(speed x turn rate / g)).
function hdAt(f,j){
  var p=f.pts, k=j; while(k>0 && p[j].t-p[k].t<3000) k--;
  if(k===j || dist(p[k],p[j])<3){ var m=j; while(m+1<p.length && p[m].t-p[j].t<3000) m++; if(m===j || dist(p[j],p[m])<3) return 0; return bearing(p[j],p[m]); }
  return bearing(p[k],p[j]);
}
function bankAt(f,j){
  var p=f.pts, k=j; while(k>0 && p[j].t-p[k].t<4000) k--;
  var dt=(p[j].t-p[k].t)/1000; if(dt<2) return 0;
  var w=((((hdAt(f,j)-hdAt(f,k))+540)%360)-180)*Math.PI/180/dt, v=dist(p[k],p[j])/dt;
  return Math.max(-50,Math.min(50,Math.atan(v*w/9.81)*180/Math.PI));
}
// on the overview the wing is drawn larger than life (about 45 px wide) so it can be seen; in pilot view at true size
function gliderScale(pvm){
  if(pvm) return 1;
  var mpp=78271.5*Math.cos(map.getCenter().lat*Math.PI/180)/Math.pow(2,map.getZoom());
  return Math.max(1,45*mpp/12.4);
}
function gliderData(){
  var out=[], q=ptAt(F,curT);
  out.push({p:[q.lon,q.lat,h3(q)],hd:hdAt(F,pos),bank:bankAt(F,pos),color:[31,79,209]});
  OTH.forEach(function(o){ var pp=o.f.pts; if(progressive() && curT<pp[0].t) return;
    var j=idxAtT(o.f,curT), qq=ptAt(o.f,curT); out.push({p:[qq.lon,qq.lat,h3(qq)],hd:hdAt(o.f,j),bank:inAir(o.f,curT)?bankAt(o.f,j):0,color:rgb(o.col)}); });
  return out;
}
var GSIGN=1;    // roll sign: right turn = right wing down
// flat-map wing icons, one per pilot colour: the canopy seen from above with its cells, nose up (north)
// before rotation. The pilot hangs under the middle of the wing, so the GPS position is the icon's centre (no dot).
function gliderCanvas(col){
  var c=document.createElement('canvas'), S=2, w=40; c.width=c.height=w*S; var g=c.getContext('2d'); g.scale(S,S);
  g.lineJoin='round'; g.lineCap='round';
  function wing(){ g.beginPath(); g.moveTo(3,21); g.bezierCurveTo(6,12,34,12,37,21); g.bezierCurveTo(34,25.5,6,25.5,3,21); g.closePath(); }
  g.strokeStyle='#fff'; g.lineWidth=3.5; wing(); g.stroke();
  g.fillStyle=col; wing(); g.fill();
  g.save(); wing(); g.clip(); g.strokeStyle='rgba(255,255,255,0.45)'; g.lineWidth=0.7;   // cells
  for(var x=6;x<36;x+=3){ g.beginPath(); g.moveTo(x,10); g.lineTo(x,28); g.stroke(); }
  g.restore();
  g.strokeStyle='rgba(0,0,0,0.35)'; g.lineWidth=0.7; wing(); g.stroke();
  return c;
}
// 2D gliders are map markers moved directly every frame. As GeoJSON map data they were updated through
// MapLibre's background worker, which fell behind at 60 updates a second, so the glider trailed the track.
var MK=[], markersShown=true;
function markers(rebuild){
  if(!F) return;
  if(rebuild){
    MK.forEach(function(m){ m.icon.remove(); if(m.lab) m.lab.remove(); }); MK=[];
    var mk=function(f,col,name,size){
      var img=new Image(); img.src=gliderCanvas(col).toDataURL(); img.style.width=img.style.height=size+'px'; img.style.pointerEvents='none';
      var o={f:f, icon:new maplibregl.Marker({element:img,rotationAlignment:'map',pitchAlignment:'map'}).setLngLat([f.pts[0].lon,f.pts[0].lat]).addTo(map)};
      if(name!=null){ var d=document.createElement('div'); d.className='glab'; d.style.borderLeftColor=col; if(!name) d.style.fontSize='13px';
        o.lab=new maplibregl.Marker({element:d,anchor:'bottom',offset:[0,-14]}).setLngLat([f.pts[0].lon,f.pts[0].lat]).addTo(map); o.name=name; }
      MK.push(o);
    };
    OTH.forEach(function(o){ mk(o.f,o.col,o.name,38); });
    mk(F,'#1f4fd1','',44);   // main pilot last: drawn on top (label only while the panel is minimised)
  }
  MK.forEach(function(m){
    var f=m.f, before=progressive() && curT<f.pts[0].t, show=markersShown && !before;
    var main=f===F, labOn=show && (!main || barMini || narrowBar());
    m.icon.getElement().style.display=show?'':'none'; if(m.lab) m.lab.getElement().style.display=labOn?'':'none';
    if(!show) return;
    var q=ptAt(f,curT), ll=[q.lon,q.lat];
    m.icon.setLngLat(ll).setRotation(hdAt(f,idxAtT(f,curT)));
    if(m.lab && labOn){ m.lab.setLngLat(ll); var t=main?mainLabel():othLabel(m,q); if(m.lab.getElement().textContent!==t) m.lab.getElement().textContent=t; }
  });
}
function flat(show){ markersShown=show; markers(false); ['trk','th','thdot','thT','oth','trigl','trigp'].forEach(function(id){ if(map.getLayer(id)) map.setLayoutProperty(id,'visibility',show&&(id.indexOf('th')!==0||showTh)&&(id.indexOf('trig')<0||anyTrig())?'visible':'none'); }); }
// Thermal labels (average climb, e.g. +1.8 m/s) on or off: main map in 2D and 3D, and the pilot-view window. Remembered.
var showTh=true; try{ showTh=localStorage.getItem('replayThermals')!=='0'; }catch(e){}
function setThermals(on){ showTh=on; try{ localStorage.setItem('replayThermals',on?'1':'0'); }catch(e){} document.getElementById('thchk').checked=on;
  ['th','thdot','thT'].forEach(function(id){ if(map.getLayer(id)) map.setLayoutProperty(id,'visibility',on&&!is3d?'visible':'none'); }); if(deckData) deckData.key=null; draw3dNow(); }
// The flat map stays north up (no rotating by right-drag, two fingers or keys); in 3D the view can turn
function rotation(on){
  try{ if(on){ map.dragRotate.enable(); map.touchZoomRotate.enableRotation(); map.keyboard.enableRotation&&map.keyboard.enableRotation(); }
       else { map.dragRotate.disable(); map.touchZoomRotate.disableRotation(); map.keyboard.disableRotation&&map.keyboard.disableRotation(); } }catch(e){}
}
rotation(false);
function on3d(on){
  rotation(on);
  if(!on){ if(overlay) overlay.setProps({layers:[]}); flat(true); return; }
  if(!F) return;
  ensureDeck(function(){
    if(!is3d) return;
    buildDeckData();
    if(!overlay){
      // deck.gl reads the map's near/far clipping planes as transform._nearZ/_farZ, which MapLibre 4 names nearZ/farZ.
      // Without them deck.gl clips everything closer than ~10% of the view distance: in pilot view the glider vanished.
      try{ ['nearZ','farZ'].forEach(function(k){ if(!('_'+k in map.transform)) Object.defineProperty(map.transform,'_'+k,{get:function(){ return this[k]; }}); }); }catch(e){}
      overlay=new deck.MapboxOverlay({interleaved:true,layers:[]}); map.addControl(overlay); }
    overlay.setProps({layers:deckLayers(false)});
    flat(false);
    // Once the terrain heights have loaded, nudge the camera so MapLibre and deck.gl both take the new ground
    // height: switching to 3D during a replay left the 3D track drawn too high until the map was moved.
    map.once('idle',function(){ if(is3d){ map.jumpTo({center:map.getCenter()}); if(overlay) overlay.setProps({layers:deckLayers(false)}); map.triggerRepaint(); } });
  });
}
function hms(s){ s=Math.max(0,Math.round(s)); var h=Math.floor(s/3600), m=Math.floor(s%3600/60), x=s%60; return h+':'+(m<10?'0':'')+m+':'+(x<10?'0':'')+x; }
function km(m){ return m<1000?Math.round(m)+' m':(m/1000).toFixed(1)+' km'; }
function trackFc(){
  var p=F.pts, feats=[], step=Math.max(1,Math.floor(p.length/4000));
  for(var i=step;i<p.length;i+=step){
    feats.push({type:'Feature',id:feats.length,properties:{c:liftCol(A.climb[i]),i:i},geometry:{type:'LineString',coordinates:[[p[i-step].lon,p[i-step].lat],[p[i].lon,p[i].lat]]}});
  }
  return {type:'FeatureCollection',features:feats};
}

// ---- Thermal triggers after the flight. While circling up, the centre of the circles drifts with the air, so the
// climb itself shows how the column leaned (the measured wind at every height flown). Below the lowest circle the
// column is followed down to the ground two ways:
//  • one wind (brown): the drift over the whole climb, all the way down (as the app's "Thermal triggers")
//  • by height (teal): 100 m slices, each with the forecast wind at that height and hour (Open-Meteo), nudged
//    towards the drift measured low in the climb, fading over ~400 m; without a forecast, that low drift.
// Rise rate below the climb: the thermal's average climb. At most 15 min of drift, as in the app.
// Low triggers: thermals caught within 500 m of the ground (reliable). High triggers: joined higher (rough guesses,
// drawn lighter). Independent: each box shows its own kind.
var showTrig=false; try{ showTrig=localStorage.getItem('replayTriggers')==='1'; }catch(e){}
function anyTrig(){ return showTrig || showHigh; }
function trigShown(r){ return r.far ? showHigh : showTrig; }
// High: also draw the lines of triggers of thermals joined more than 500 m up (rough guesses, lighter)
var showHigh=false; try{ showHigh=localStorage.getItem('replayTrigHigh')==='1'; }catch(e){}
var FCW={};
function fcProfile(f){
  var q=f.pts[0], d0=new Date(q.t).toISOString().slice(0,10), d1=new Date(f.pts[f.pts.length-1].t+864e5).toISOString().slice(0,10);
  var k=d0+'|'+q.lat.toFixed(2)+','+q.lon.toFixed(2);
  if(FCW[k]) return FCW[k];
  var L=[1000,975,950,925,900,850,800,700,600], hr=['wind_speed_10m','wind_direction_10m'];
  L.forEach(function(p){ hr.push('wind_speed_'+p+'hPa','wind_direction_'+p+'hPa','geopotential_height_'+p+'hPa'); });
  var host=Date.now()-q.t>80*864e5?'historical-forecast-api.open-meteo.com':'api.open-meteo.com';
  FCW[k]=omFetch('https://'+host+'/v1/forecast?latitude='+q.lat.toFixed(3)+'&longitude='+q.lon.toFixed(3)+'&hourly='+hr.join(',')+
    '&start_date='+d0+'&end_date='+d1+'&wind_speed_unit=ms&timeformat=unixtime&timezone=GMT', dayOver(d1))
    .then(function(r){
      // refused (429: Open-Meteo's free limit for this connection) or down: not kept, so it's asked again 2 min later
      if(!r.ok){ console.warn('Wind forecast (Open-Meteo) answered '+r.status+'; trying again in 2 min');
        WIND_FC='Forecast wind: not available right now ('+(r.status===429?'Open-Meteo request limit reached for this connection':'Open-Meteo answered '+r.status)+'), trying again every 2 min'; cloudNote();
        setTimeout(function(){ delete FCW[k]; },120000); return null; }
      if(WIND_FC){ WIND_FC=''; cloudNote(); } return r.json(); }).then(function(j){
      if(!j || !j.hourly || !j.hourly.time) return null;
      var H=j.hourly, el=j.elevation||0;
      var vec=function(s,dir){ var r=dir*Math.PI/180; return [-s*Math.sin(r),-s*Math.cos(r)]; };   // towards: east, north
      var hours=H.time.map(function(t,i){ var lv=[];
        if(H.wind_speed_10m[i]!=null && H.wind_direction_10m[i]!=null){ var v=vec(H.wind_speed_10m[i],H.wind_direction_10m[i]); lv.push([el+10,v[0],v[1]]); }
        L.forEach(function(p){ var s=H['wind_speed_'+p+'hPa'][i], dr=H['wind_direction_'+p+'hPa'][i], z=H['geopotential_height_'+p+'hPa'][i];
          if(s!=null && dr!=null && z!=null && z>el){ var v=vec(s,dr); lv.push([z,v[0],v[1]]); } });
        lv.sort(function(a,b){ return a[0]-b[0]; }); return {t:t*1000, lv:lv}; }).filter(function(h){ return h.lv.length; });
      if(!hours.length) return null;
      var atH=function(lv,h){ if(h<=lv[0][0]) return [lv[0][1],lv[0][2]]; for(var i=1;i<lv.length;i++) if(h<=lv[i][0]){
          var a=lv[i-1], b=lv[i], u=(h-a[0])/(b[0]-a[0]); return [a[1]+(b[1]-a[1])*u, a[2]+(b[2]-a[2])*u]; }
        var z=lv[lv.length-1]; return [z[1],z[2]]; };
      return function(h,t){ var i=0; while(i+1<hours.length && hours[i+1].t<=t) i++;
        var a=hours[i], b=hours[Math.min(i+1,hours.length-1)], u=b.t>a.t?Math.max(0,Math.min(1,(t-a.t)/(b.t-a.t))):0;
        var wa=atH(a.lv,h), wb=atH(b.lv,h); return [wa[0]+(wb[0]-wa[0])*u, wa[1]+(wb[1]-wa[1])*u]; };
    }).catch(function(e){ console.warn('Wind forecast: no answer ('+(e&&e.message||e)+'); trying again in 2 min');
      WIND_FC='Forecast wind: not available right now (no connection to Open-Meteo), trying again every 2 min'; cloudNote(); setTimeout(function(){ delete FCW[k]; },120000); return null; });
  return FCW[k];
}
// circle centres through a thermal: positions averaged over one turn, every half turn
function thCentres(f,t){
  var p=f.pts, a=t.from, b=t.to, cum=0, k;
  for(k=a+2;k<=b;k++) if(dist(p[k-1],p[k])>2 && dist(p[k-2],p[k-1])>2) cum+=Math.abs(((bearing(p[k-1],p[k])-bearing(p[k-2],p[k-1])+540)%360)-180);
  var rate=cum/Math.max(1,(p[b].t-p[a].t)/1000), W=Math.max(12,Math.min(45,360/Math.max(1,rate)))*1000, out=[];
  // the climb is detected ~10 s early and ends ~10 s late (turn rate smoothed over ±10 s): leave those out, and use
  // only windows with at least 3/4 of a circle flown in them, so the straight approach doesn't pull a centre aside
  for(var ts=p[a].t+10000; ts+W<=p[b].t-10000+1; ts+=W/2){ var la=0, lo=0, al=0, m=0, turned=0, prev=-1;
    for(k=a;k<=b;k++) if(p[k].t>=ts && p[k].t<ts+W){ la+=p[k].lat; lo+=p[k].lon; al+=h3(p[k]); m++;
      if(prev>=1 && dist(p[prev],p[k])>2 && dist(p[prev-1],p[prev])>2) turned+=Math.abs(((bearing(p[prev],p[k])-bearing(p[prev-1],p[prev])+540)%360)-180);
      prev=k; }
    if(m>=3 && turned>=270) out.push({lat:la/m, lon:lo/m, alt:al/m, t:ts+W/2}); }
  return out;
}
// Thermal (T) or lift (L), the same rule as the app (LiveThermals.classify): T = 5+ full turns at 0.6 m/s or
// better with a clean core (most turns climbing, steady drift, weak climbs turning mostly one way), or short but
// strong (3+ turns at 1.5 m/s, or 150 m+ at 0.6 m/s); anything else from 0.25 m/s is L.
function thKind(f,t){
  var c=thCentres(f,t), q=thQuality(f,t,c), clean=q.upFrac>=0.6 && q.resid<=120 && (t.avg>=1.0 || q.oneWay>=0.5);
  t.turns=q.turns;
  if(q.turns>=5 && t.avg>=0.6 && clean) return 'T';
  if(q.turns>=3 && t.avg>=1.5) return 'T';
  if(t.gain>=150 && t.avg>=0.6) return 'T';
  return 'L';
}
// "4 thermals · 3 lift": T and L marks (lift bands included, where shown)
function thCount(){ var T=A.thermals.filter(function(t){ return t.kd==='T'; }).length, L=A.thermals.concat(A.bands||[]).filter(function(t){ return t.kd==='L' && thShown(t); }).length;
  return T+' thermal'+(T===1?'':'s')+(L?' · '+L+' lift':''); }
// L lift bands only 300 m+ above the ground (ridge lift is obvious to every pilot); unknown ground: not shown
function thShown(t){
  if(!t.band) return true;
  // (the terrain may not be loaded yet: asked again on the map's next idle, see below)
  if(t._agl===undefined){ var cp=t._core, g=groundAt([cp.lon,cp.lat],null); if(g!=null) t._agl=cp.alt-g; }
  return t._agl!=null && t._agl>=300;
}
// Is this real thermalling (not a few exploring turns)? Full turns, how much of the turning is one way, the share of
// turns that gained height, and how far the circle centres stray from a steady drift (m, RMS about a straight-line fit).
function thQuality(f,t,c){
  var p=f.pts, a=t.from, b=t.to, signed=0, abs=0, k;
  for(k=a+2;k<=b;k++) if(dist(p[k-1],p[k])>2 && dist(p[k-2],p[k-1])>2){ var dh=((bearing(p[k-1],p[k])-bearing(p[k-2],p[k-1])+540)%360)-180; signed+=dh; abs+=Math.abs(dh); }
  var turns=abs/360, oneWay=abs>0?Math.abs(signed)/abs:0;
  // gain per turn: split the climb into whole turns by heading
  var up=0, n=0, acc=0, h0=p[a].alt;
  for(k=a+2;k<=b;k++){ if(dist(p[k-1],p[k])>2 && dist(p[k-2],p[k-1])>2) acc+=Math.abs(((bearing(p[k-1],p[k])-bearing(p[k-2],p[k-1])+540)%360)-180);
    if(acc>=360){ n++; if(p[k].alt>h0) up++; h0=p[k].alt; acc-=360; } }
  if(c.length<2) return {turns:turns, oneWay:oneWay, upFrac:n?up/n:0, resid:0, ok:false};
  var fit=driftFit(c), resid=0;
  c.forEach(function(q){ var dt=(q.t-fit.t0)/1000, cl=Math.cos(q.lat*Math.PI/180);
    var ex=(q.lon-fit.lon0)*111195*cl-fit.e*dt, ny=(q.lat-fit.lat0)*111195-fit.n*dt; resid+=ex*ex+ny*ny; });
  resid=Math.sqrt(resid/Math.max(1,c.length));
  return {turns:turns, oneWay:oneWay, upFrac:n?up/n:0, resid:resid, // weak lift with the turning switching both ways is searching, not thermalling (a strong climb may switch)
    ok: turns>=5 && (n?up/n:0)>=0.6 && resid<=120 && !(t.avg<1.0 && oneWay<0.5)};
}
// steady drift of the circle centres: least-squares line through them (m/s east, north), from the first centre's place
function driftFit(c){
  var t0=c[0].t, lat0=c[0].lat, lon0=c[0].lon, cl=Math.cos(lat0*Math.PI/180), st=0, stt=0, sx=0, sy=0, stx=0, sty=0, m=c.length;
  c.forEach(function(q){ var dt=(q.t-t0)/1000, x=(q.lon-lon0)*111195*cl, y=(q.lat-lat0)*111195; st+=dt; stt+=dt*dt; sx+=x; sy+=y; stx+=dt*x; sty+=dt*y; });
  var den=m*stt-st*st; if(den<=0) return {t0:t0,lat0:lat0,lon0:lon0,e:0,n:0};
  var e=(m*stx-st*sx)/den, n=(m*sty-st*sy)/den, ix=(sx-e*st)/m, iy=(sy-n*st)/m;
  return {t0:t0, lat0:lat0+iy/111195, lon0:lon0+ix/(111195*cl), e:e, n:n};
}
function driftMs(a,b){ var dt=(b.t-a.t)/1000, cl=Math.cos(a.lat*Math.PI/180); if(dt<=0) return [0,0];
  return [(b.lon-a.lon)*111195*cl/dt, (b.lat-a.lat)*111195/dt]; }
function moveM(c,e,n){ return {lat:c.lat+n/111195, lon:c.lon+e/(111195*Math.cos(c.lat*Math.PI/180))}; }
function compass(deg){ return ['north','north-east','east','south-east','south','south-west','west','north-west'][Math.round(((deg%360)+360)%360/45)%8]; }
function trigOne(f,t,c,g,prof){
  // the bottom of the column: the centre of your first proper circle (the straight approach is left out of the
  // centres, see thCentres), so the lines end inside the bottom of the spiral; the wind is the best-fit drift
  var fit=driftFit(c), c0={lat:c[0].lat, lon:c[0].lon, alt:c[0].alt, t:c[0].t};
  var cl=c[c.length-1], avg=Math.max(0.2,t.avg), H=Math.max(0,c0.alt-g), scale=Math.min(1,900/Math.max(1,H/avg));
  var w=[fit.e,fit.n], dtB=H/avg*scale, s=moveM(c0,-w[0]*dtB,-w[1]*dtB);
  var k=1; while(k+1<c.length && c[k+1].alt<=c0.alt+300) k++;
  var lowFit=k>=2?driftFit(c.slice(0,k+1)):fit, wl=[lowFit.e,lowFit.n], f0=prof?prof(c0.alt,c0.t):null, oE=f0?wl[0]-f0[0]:0, oN=f0?wl[1]-f0[1]:0;
  var path=[[c0.lon,c0.lat,c0.alt]], e=0, n=0, h=c0.alt;
  while(h>g+1e-6){ var sl=Math.min(100,h-g), at=h-sl/2, d=c0.alt-at, fw=prof?prof(at,c0.t-(c0.alt-at)/avg*1000):null, x=Math.exp(-d/400);
    var we=fw?fw[0]+oE*x:wl[0], wn=fw?fw[1]+oN*x:wl[1], dt=sl/avg*scale; e-=we*dt; n-=wn*dt; h-=sl;
    var m=moveM(c0,e,n); path.push([m.lon,m.lat,h]); }
  var hb=moveM(c0,e,n);
  // started circling far above the ground: the column followed a long way down, so the trigger is a long guess
  return {i:t.from, t:t, c:c, base:c0, g:g, s:s, h:hb, path:path.reverse(), wind:w, low:wl, fc:!!prof, far:c0.alt-g>500};
}
function computeTriggers(){
  var f=F, a=A; if(!f || !a || a.trig || a.trigBusy) return; a.trigBusy=true;
  // only real climbs: a turn or two of weak lift only shows where the circles wandered, not the wind (a real flight
  // gave a 21 m "thermal" a trigger 4.9 km away). At least 100 m gained, +0.5 m/s on average, a minute of circling.
  // and real thermalling, not exploring: 5+ full turns, climbing in most of them, a steady drift, and not weak lift
  // with the turning switching both ways (searching)
  // ... and only thermals (T): lift (L) is too weak or broken to trace back to a trigger
  var list=a.thermals.filter(function(t){ return t.kd==='T' && !t.band && t.gain>=100 && t.avg>=0.5 && t.dur>=60; })
    .map(function(t){ return {t:t, c:thCentres(f,t)}; }).filter(function(x){ return x.c.length>=3 && thQuality(f,x.t,x.c).ok; });
  fcProfile(f).then(function(prof){
    // ground under the base of the column, then once more under the trigger found
    return Promise.all(list.map(function(x){ var c0=x.c[0];
      var fb=function(la,lo){ return groundAt([lo,la],f.pts[f.pts.length-1].msl); };   // map terrain, else the landing height
      return groundElev(c0.lat,c0.lon).catch(function(){ return fb(c0.lat,c0.lon); }).then(function(g0){
        if(g0==null || !isFinite(g0)) return null; var r=trigOne(f,x.t,x.c,g0,prof);
        return groundElev(r.h.lat,r.h.lon).catch(function(){ return fb(r.h.lat,r.h.lon); }).then(function(g1){ return trigOne(f,x.t,x.c,g1,prof); }).catch(function(){ return r; }); }); }));
  }).then(function(rs){ if(a!==A) return; a.trig=rs.filter(Boolean); a.trigBusy=false; trigRefresh(); })
    .catch(function(){ a.trigBusy=false; });
}
function trigFc(lines){
  var T=(A && A.trig)||[], feats=[];
  T.forEach(function(r,ix){ var c0=r.base;
    if(!trigShown(r)) return;
    var fl=r.far?1:0;
    // each trigger joined straight to its thermal's label (the "+1.3 m/s" marker), so it's clear which thermal it belongs to
    var cp=coreOf(r.t);
    if(lines){ feats.push({type:'Feature',properties:{k:'s',i:r.i,f:fl},geometry:{type:'LineString',coordinates:[[r.s.lon,r.s.lat],[cp.lon,cp.lat]]}});
      feats.push({type:'Feature',properties:{k:'h',i:r.i,f:fl},geometry:{type:'LineString',coordinates:[[r.h.lon,r.h.lat],[cp.lon,cp.lat]]}}); }
    else { feats.push({type:'Feature',properties:{k:'s',i:r.i,x:ix,f:r.far?1:0},geometry:{type:'Point',coordinates:[r.s.lon,r.s.lat]}});
      feats.push({type:'Feature',properties:{k:'h',i:r.i,x:ix,f:r.far?1:0},geometry:{type:'Point',coordinates:[r.h.lon,r.h.lat]}}); } });
  return {type:'FeatureCollection',features:feats};
}
function trigRefresh(){
  if(map.getSource('trigl')) map.getSource('trigl').setData(trigFc(true));
  if(map.getSource('trigp')) map.getSource('trigp').setData(trigFc(false));
  if(deckData) deckData.key=null; draw3dNow();
}
function trigVis(){
  if(anyTrig()) computeTriggers();
  ['trigl','trigp'].forEach(function(id){ if(map.getLayer(id)) map.setLayoutProperty(id,'visibility',anyTrig()&&!is3d?'visible':'none'); });
  trigRefresh(); }
function setTriggers(on){ showTrig=on; try{ localStorage.setItem('replayTriggers',on?'1':'0'); }catch(e){} document.getElementById('trchk').checked=on; trigVis(); }
function setTrigHigh(on){ showHigh=on; try{ localStorage.setItem('replayTrigHigh',on?'1':'0'); }catch(e){} document.getElementById('trhigh').checked=on; trigVis(); }
function trigPopup(r){
  var c0=r.base, dm=function(p){ var d=dist(c0,p); return d<30?'right under where you started circling':Math.round(d)+' m '+compass(bearing(c0,p))+' of where you started circling'; };
  var ws=Math.hypot(r.wind[0],r.wind[1])*3.6, wf=(Math.atan2(-r.wind[0],-r.wind[1])*180/Math.PI+360)%360;
  return '<b>Thermal +'+r.t.avg.toFixed(1)+' m/s</b>, circled from '+Math.round(c0.alt)+' m (ground '+Math.round(r.g)+' m)<br>'+
    'Column drift in the climb: '+(ws<1?'calm':Math.round(ws)+' km/h from the '+compass(wf))+'<br>'+
    '<span style="color:#8a5a00">●</span> One wind: '+dm(r.s)+'<br>'+
    '<span style="color:#00897b">●</span> By height: '+dm(r.h)+(r.fc?'':' (no forecast: the low drift)')+
    (r.far?'<br><i>Faint: you started circling '+Math.round(c0.alt-r.g)+' m above the ground, so the column is followed a long way down: a rough guess.</i>':'');
}
function trig3d(D){
  if(!anyTrig() || !A || !A.trig || !A.trig.length) return [];
  var prog=progressive(), T=A.trig.filter(function(r){ return trigShown(r) && (!prog || r.i<=pos); }), P=[], G=[];
  T.forEach(function(r){ var c0=r.base, p=F.pts, top=0;
    for(var k=r.t.from;k<=r.t.to;k++) top=Math.max(top,h3(p[k]));
    var cp=coreOf(r.t), lab=[cp.lon,cp.lat,cp.alt];   // the thermal's golden T in 3D: at its core, on the spiral
    var al=r.far?110:255;
    if(!r.far || showHigh){   // a long guess: just its faint dot, no line across the valley
      P.push({p:[[r.s.lon,r.s.lat,r.g],lab], c:[138,90,0,al]});
      P.push({p:[[r.h.lon,r.h.lat,r.g],lab], c:[0,137,123,al]}); }   // straight to the thermal's label
    G.push({p:[r.s.lon,r.s.lat,r.g], c:[138,90,0,al]}, {p:[r.h.lon,r.h.lat,r.g], c:[0,137,123,al]}); });
  return [new D.PathLayer({id:'trigpath3d',data:P,getPath:function(d){ return d.p; },getColor:function(d){ return d.c; },getWidth:3,widthUnits:'pixels',opacity:0.85,parameters:{depthTest:false}}),
    new D.ScatterplotLayer({id:'trigpt3d',data:G,getPosition:function(d){ return d.p; },getFillColor:function(d){ return d.c; },getLineColor:[255,255,255],
      stroked:true,lineWidthMinPixels:2,radiusUnits:'pixels',getRadius:7,parameters:{depthTest:false}})];
}
// The thermal's core: the centre of your strongest full circle (the one turn with the best climb, skipping the first
// and last 10 s while flying in and out). The thermal's label and its trigger lines go there: by then you'd found the
// core, and it's where pilots arriving later want to aim. Falls back to the middle of the climb.
function coreOf(t){
  if(t._core) return t._core;
  var f=F, p=f.pts, a=t.from, b=t.to, cum=0, k;
  for(k=a+2;k<=b;k++) if(dist(p[k-1],p[k])>2 && dist(p[k-2],p[k-1])>2) cum+=Math.abs(((bearing(p[k-1],p[k])-bearing(p[k-2],p[k-1])+540)%360)-180);
  var rate=cum/Math.max(1,(p[b].t-p[a].t)/1000), W=Math.max(12,Math.min(45,360/Math.max(1,rate)))*1000;
  var best=null, i0=a;
  for(k=a;k<=b;k++){
    if(p[k].t<p[a].t+10000+W || p[k].t>p[b].t-10000) continue;
    while(p[i0].t<p[k].t-W) i0++;
    if(p[i0].t<p[a].t+10000) continue;
    var dt=(p[k].t-p[i0].t)/1000; if(dt<W/1000*0.8) continue;
    var c=(p[k].alt-p[i0].alt)/dt;
    if(!best || c>best.climb){ var la=0, lo=0, al=0, m=0; for(var q=i0;q<=k;q++){ la+=p[q].lat; lo+=p[q].lon; al+=h3(p[q]); m++; } best={lat:la/m, lon:lo/m, alt:al/m, climb:c}; }
  }
  t._core=best||{lat:t.lat, lon:t.lon, alt:(h3(p[a])+h3(p[b]))/2, climb:t.avg};
  return t._core;
}
function thermalFc(){
  return {type:'FeatureCollection',features:A.thermals.concat(A.bands||[]).filter(thShown).map(function(t){ var cp=coreOf(t); return {type:'Feature',
    properties:{label:(t.band?'lift band ':'')+(t.avg>=0?'+':'')+t.avg.toFixed(1)+' m/s\n'+(t.band?Math.round(t.dur/60)+' min':Math.round(t.gain)+' m'),i:t.from,kd:t.kd||'T'},
    geometry:{type:'Point',coordinates:[cp.lon,cp.lat]}};})};
}
function othFc(){
  var feats=[];
  OTH.forEach(function(o){ var p=o.f.pts, step=Math.max(1,Math.floor(p.length/1500));
    for(var i=step;i<p.length;i+=step) feats.push({type:'Feature',id:feats.length,properties:{c:o.col,t:p[i].t/1000},geometry:{type:'LineString',coordinates:[[p[i-step].lon,p[i-step].lat],[p[i].lon,p[i].lat]]}}); });
  return {type:'FeatureCollection',features:feats};
}
function othPosFc(){
  // each pilot appears at their own start (their first track point) and stays where they landed
  return {type:'FeatureCollection',features:OTH.filter(function(o){ return curT>=o.f.pts[0].t || curT<=T0; }).map(function(o){ var q=ptAt(o.f,curT);
    return {type:'Feature',properties:{c:o.col,hd:hdAt(o.f,idxAtT(o.f,curT)),label:othLabel(o,q)+(inAir(o.f,curT)?'':' ·')},geometry:{type:'Point',coordinates:[q.lon,q.lat]}}; })};
}
// the track is drawn in pieces of whole fixes (every step-th fix); this joins its end to the glider
function headIdx(n){ var st=Math.max(1,Math.floor(F.pts.length/n)); return Math.floor(pos/st)*st; }
function headFc(){
  var q=ptAt(F,curT), a=F.pts[headIdx(4000)];
  if(!progressive() || curT<=a.t) return {type:'FeatureCollection',features:[]};
  return {type:'FeatureCollection',features:[{type:'Feature',properties:{c:liftCol(A.climb[pos])},geometry:{type:'LineString',coordinates:[[a.lon,a.lat],[q.lon,q.lat]]}}]};
}
function posFc(){ var q=ptAt(F,curT); return {type:'FeatureCollection',features:[{type:'Feature',properties:{hd:hdAt(F,pos)},geometry:{type:'Point',coordinates:[q.lon,q.lat]}}]}; }
function addOverlays(){
  if(!F) return;
  var p=F.pts;
  map.addSource('trk',{type:'geojson',data:trackFc(),tolerance:0});  // no simplification: short segments vanished when zoomed out
  map.addLayer({id:'trk',type:'line',source:'trk',layout:{'line-cap':'round','line-join':'round'},paint:{'line-color':['get','c'],'line-width':3.5,'line-opacity':['case',['boolean',['feature-state','h'],false],0,['coalesce',['feature-state','o'],1]]}});
  map.addSource('ends',{type:'geojson',data:{type:'FeatureCollection',features:[
    {type:'Feature',properties:{c:'#2fcb5c'},geometry:{type:'Point',coordinates:[p[0].lon,p[0].lat]}},
    {type:'Feature',properties:{c:'#e8231a'},geometry:{type:'Point',coordinates:[p[p.length-1].lon,p[p.length-1].lat]}}]}});
  map.addLayer({id:'ends',type:'circle',source:'ends',paint:{'circle-radius':7,'circle-color':['get','c'],'circle-stroke-color':'#fff','circle-stroke-width':2.5}});
  map.addSource('th',{type:'geojson',data:thermalFc()});
  // lift bands wait for the terrain under them (300 m+ above the ground): redraw once it's there
  if(!map._bandIdle){ map._bandIdle=true; map.on('idle',function(){ if(!A || !(A.bands||[]).some(function(t){ return t._agl===undefined; })) return;
    var src=map.getSource('th'); if(src) src.setData(thermalFc()); if(deckData) deckData.key=null; }); }
  // T thermal and L lift (weak or broken climbs, lift bands): both golden, L a little smaller
  map.addLayer({id:'thdot',type:'circle',source:'th',layout:{visibility:showTh?'visible':'none','circle-sort-key':['case',['==',['get','kd'],'L'],0,1]},
    paint:{'circle-radius':['case',['==',['get','kd'],'L'],8,10],'circle-color':'#ffb300',
      'circle-stroke-color':'#4a2f00','circle-stroke-width':2}});
  map.addLayer({id:'thT',type:'symbol',source:'th',layout:{visibility:showTh?'visible':'none','text-field':['get','kd'],'text-size':['case',['==',['get','kd'],'L'],11,13],'text-font':['Noto Sans Bold'],
    'text-allow-overlap':true,'text-ignore-placement':true},paint:{'text-color':'#3a2400'}});
  map.addLayer({id:'th',type:'symbol',source:'th',layout:{visibility:showTh?'visible':'none','text-field':['get','label'],'text-size':12,'text-font':['Noto Sans Bold'],'text-anchor':'bottom','text-offset':[0,-1.1]},
    paint:{'text-color':'#6e2f00','text-halo-color':'#fff','text-halo-width':2.2,'text-halo-blur':0}});
  map.addSource('trigl',{type:'geojson',data:trigFc(true)});
  map.addLayer({id:'trigl',type:'line',source:'trigl',layout:{visibility:anyTrig()?'visible':'none'},
    paint:{'line-color':['match',['get','k'],'s','#8a5a00','#00897b'],'line-width':1.8,'line-dasharray':[1,2],'line-opacity':['case',['==',['get','f'],1],0.4,0.85]}});
  map.addSource('trigp',{type:'geojson',data:trigFc(false)});
  map.addLayer({id:'trigp',type:'circle',source:'trigp',layout:{visibility:anyTrig()?'visible':'none'},
    paint:{'circle-radius':6,'circle-color':['match',['get','k'],'s','#8a5a00','#00897b'],'circle-stroke-color':'#fff','circle-stroke-width':2,
      'circle-opacity':['case',['==',['get','f'],1],0.35,1],'circle-stroke-opacity':['case',['==',['get','f'],1],0.5,1]}});
  if(!map._trigClick){ map._trigClick=true;
    map.on('click','trigp',function(e){ var x=e.features[0].properties.x, r=A&&A.trig&&A.trig[x]; if(!r) return;
      new maplibregl.Popup({maxWidth:'300px'}).setLngLat(e.lngLat).setHTML(trigPopup(r)).addTo(map); });
    map.on('mouseenter','trigp',function(){ map.getCanvas().style.cursor='pointer'; });
    map.on('mouseleave','trigp',function(){ map.getCanvas().style.cursor=''; }); }
  if(anyTrig()) computeTriggers();
  map.addSource('oth',{type:'geojson',data:othFc(),tolerance:0});
  map.addLayer({id:'oth',type:'line',source:'oth',layout:{'line-cap':'round','line-join':'round'},paint:{'line-color':['get','c'],'line-width':2.5,'line-opacity':['case',['boolean',['feature-state','h'],false],0,['*',0.9,['coalesce',['feature-state','o'],1]]]}});
  lastFilt=''; progInit(); trackFilter(); markers(true);
  if(is3d && overlay && deckData){ flat(false); overlay.setProps({layers:deckLayers()}); }
}
// While replaying, the track grows as it is flown; at the start, before Play or a jump, the whole flight shows
function progressive(){ return playing || curT>T0; }
var lastFilt='';
// The flat track grows with the replay by hiding the pieces not flown yet with feature-state ('h'), which
// MapLibre applies at once. A filter goes through its background worker and fell behind the glider.
var PG={};
function progInit(){
  PG={};
  var step=Math.max(1,Math.floor(F.pts.length/4000)), tr=[];
  for(var i=step;i<F.pts.length;i+=step) tr.push(F.pts[i].t);
  PG.trk={times:tr,shown:tr.length};               // features start visible (no state = shown)
  var ot=[]; OTH.forEach(function(o){ var p=o.f.pts, st=Math.max(1,Math.floor(p.length/1500)); for(var k=st;k<p.length;k+=st) ot.push(p[k].t); });
  PG.oth={times:ot,sorted:false,shown:null};
}
function progSet(src,T){
  var g=PG[src]; if(!g || !map.getSource(src)) return;
  var tm=g.times;
  if(src==='oth'){   // several pilots one after another: not one sorted list, so compare every piece (only on change of second)
    var key=Math.floor(T/1000); if(g.shown===key) return; g.shown=key;
    for(var j=0;j<tm.length;j++){ var hid=tm[j]>T; if(g.st && g.st[j]===hid) continue; (g.st=g.st||[])[j]=hid; map.setFeatureState({source:src,id:j},{h:hid}); }
    return;
  }
  var n=0, a=0, b=tm.length; while(a<b){ var m=(a+b)>>1; if(tm[m]<=T) a=m+1; else b=m; } n=a;   // pieces ending at or before T
  while(g.shown<n){ map.setFeatureState({source:src,id:g.shown},{h:false}); g.shown++; }
  while(g.shown>n){ g.shown--; map.setFeatureState({source:src,id:g.shown},{h:true}); }
}
// Tail (checkbox): while replaying, only the last TAIL_S s of track behind each glider, fading out ("o" feature-state:
// 1 at the glider, ~0.05 at TAIL_S s back, 0 older). Off, or before Play: the whole track.
var showTail=false; try{ showTail=localStorage.getItem('replayTail')==='1'; }catch(e){}
var TAIL_S=90;
function tailSet(src,T){
  var g=PG[src]; if(!g || !map.getSource(src)) return;
  var tm=g.times, on=showTail && T!==Infinity, key=on?Math.floor(T/500):'off';
  if(g.tk===key) return; g.tk=key;
  var fade=function(t){ return !on ? 1 : (t<T-TAIL_S*1000 ? 0 : Math.max(0.05,1-(T-t)/(TAIL_S*1000))); };
  if(src==='oth' || !on || g.tlo==null){   // other pilots (not one sorted list), switching on/off: every piece
    for(var j=0;j<tm.length;j++){ var o=fade(tm[j]); if(g.to && g.to[j]===o) continue; (g.to=g.to||[])[j]=o; map.setFeatureState({source:src,id:j},{o:o}); }
    g.tlo=on?0:null; return;
  }
  // the main track is in time order: only the pieces in the tail, and those that just left it
  var lo=0, a=0, b=tm.length; while(a<b){ var m=(a+b)>>1; if(tm[m]<T-TAIL_S*1000) a=m+1; else b=m; } lo=a;
  for(var k=Math.min(g.tlo,lo);k<lo;k++) if(g.to[k]!==0){ g.to[k]=0; map.setFeatureState({source:src,id:k},{o:0}); }
  for(k=lo;k<tm.length && tm[k]<=T+1000;k++){ var v=Math.round(fade(tm[k])*20)/20; if(g.to[k]===v) continue; g.to[k]=v; map.setFeatureState({source:src,id:k},{o:v}); }
  g.tlo=lo;
}
function setTail(on){ showTail=on; try{ localStorage.setItem('replayTail',on?'1':'0'); }catch(e){} document.getElementById('tailchk').checked=on;
  ['trk','oth'].forEach(function(s){ if(PG[s]) PG[s].tk=null; }); trackFilter(true); if(deckData) deckData.key=null; draw3dNow(); }
function trackFilter(force){
  var prog=progressive(), T=prog?curT:Infinity;
  progSet('trk',T); progSet('oth',T); tailSet('trk',T); tailSet('oth',T);
  if(force) lastFilt='';
  var fk=prog+'|'+pos;
  if(fk===lastFilt) return; lastFilt=fk;   // thermal labels: a filter is fine for these
  ['th','thdot','thT'].forEach(function(id){ if(map.getLayer(id)) map.setFilter(id, prog?['<=',['get','i'],pos]:null); });
  ['trigl','trigp'].forEach(function(id){ if(map.getLayer(id)) map.setFilter(id, prog?['<=',['get','i'],pos]:null); });
}
// Pilot view: the 3D camera sits just behind and above the main pilot, faces the direction of flight
// and looks a little down (12°) at the ground ahead: roughly what the pilot sees
var pilotView=false, pvBear=null, pvT=0, pvH=null, pvHT=0, pvCam=null;
var PV_DOWN=12, PV_BACK=50, PV_UP=18, pvZ=1;   // pvZ: pilot view zoom (camera further back and up, same angle)
// Pilot view angle the pilot can change while it plays: pvYaw = around the glider (°, 0 = from behind),
// pvEl = how high the camera sits above the glider (°, as seen from it; the look-down angle follows it)
var PV_EL0=Math.atan2(PV_UP,PV_BACK)*180/Math.PI, pvYaw=0, pvEl=PV_EL0;   // the wing sits in the middle of the view, the pilot just below
// Heading = direction of flight over the last 2 s (from positions between fixes, so it turns continuously and
// the view goes round with the pilot in a thermal), eased over about a third of a second
function pvHeading(){
  var t=curT, a=ptAt(F,t-2000), b=ptAt(F,t);
  var hb=dist(a,b)<3 ? pvBear : bearing(a,b);
  if(hb===null) return pvBear;
  if(pvBear===null) return hb;
  var now=performance.now(), dt=Math.min(0.5,(now-pvWall)/1000); pvWall=now;
  var d=((hb-pvBear+540)%360)-180, k=1-Math.exp(-dt/0.35);
  return (pvBear+d*k+360)%360;
}
var pvWall=0;
function setSpeed(v){ speed=v; var sel=document.getElementById('spd'); if(sel) sel.value=String(v); if(playing){ play(false); play(true); } }
function offset(lon,lat,brg,m){ var r=brg*Math.PI/180, dl=m*Math.cos(r)/111320, dn=m*Math.sin(r)/(111320*Math.cos(lat*Math.PI/180)); return [lon+dn,lat+dl]; }
function groundAt(ll,fb){ try{ var e=map.queryTerrainElevation(ll); if(e!==null && e!==undefined && isFinite(e)) return e; }catch(x){} return fb; }
// The camera position comes only from the (smooth) GPS track: the point it looks at is 1.5 km ahead on a line
// 12° below horizontal, and the map is told that this point's height is that line's height. MapLibre would
// otherwise re-read the terrain height under the look-at point every frame and move the camera up and down.
// The pilot view has its own small map window over the main map (move it by its title bar, resize it from the
// corner), so the overview stays usable in 2D or 3D next to it.
var pvMap=null, pvOv=null, pvWin=null;
// the 3D layers on both maps: the main map while it is in 3D, the pilot window while it is open
function draw3dNow(){
  if(!deckData) return;
  if(is3d && overlay) overlay.setProps({layers:deckLayers(false)});
  if(pilotView && pvOv) pvOv.setProps({layers:deckLayers(true)});
}
function pilotCam(){
  if(!pilotView || !pvMap || !F) return;
  var q=ptAt(F,curT);
  if(Math.abs(q.t-pvT)>20000){ pvBear=null; pvH=null; }   // a jump on the graph: point straight at the new heading
  pvT=q.t;
  pvBear=pvHeading(); if(pvBear===null) pvBear=0;
  var now2=performance.now(), hk=pvH===null||Math.abs(h3(q)-pvH)>50?1:1-Math.exp(-Math.min(0.5,(now2-pvHT)/1000)/0.6); pvHT=now2;
  pvH=pvH===null||hk===1?h3(q):pvH+(h3(q)-pvH)*hk;   // GPS height comes in 1 m steps: ease it a little
  var dir=(pvBear+pvYaw+360)%360, back=PV_BACK*pvZ, down=PV_DOWN+(pvEl-PV_EL0);
  var cam=offset(q.lon,q.lat,dir,-back), h=pvH+back*Math.tan(pvEl*Math.PI/180), D=1500; pvCam=cam; var ht=h-D*Math.tan(down*Math.PI/180);
  var to=offset(cam[0],cam[1],dir,D);
  try{
    // never below the ground, and only real numbers (else the map's maths fails: "failed to invert matrix")
    var gc=null; try{ gc=pvMap.queryTerrainElevation([cam[0],cam[1]]); }catch(x2){}
    if(gc!=null && isFinite(gc) && h<gc+30){ var up=gc+30-h; h+=up; ht+=up; }
    var ct=pvMap.getContainer(); if(ct.clientWidth<20 || ct.clientHeight<20) return;   // squeezed to nothing: no view to set
    if(![cam[0],cam[1],h,to[0],to[1],ht].every(isFinite)) return;
    var o=pvMap.calculateCameraOptionsFromTo(new maplibregl.LngLat(cam[0],cam[1]),h,new maplibregl.LngLat(to[0],to[1]),ht);
    if(!o || !isFinite(o.zoom) || !isFinite(o.pitch) || !isFinite(o.bearing) || o.pitch>=89.5) return;
    pvMap._elevationFreeze=true; pvMap.transform.elevation=ht;
    pvMap.jumpTo(o);
    pvMap.transform.elevation=ht;
  }catch(x){}
}
// Pilot view zoom: + / − buttons on the right of the window, the mouse wheel and pinch too
function pvZoom(f){ pvZ=Math.max(0.4,Math.min(40,pvZ*f)); pilotCam(); }
function pvReset(){ pvZ=1; pvYaw=0; pvEl=PV_EL0; pilotCam(); }
function pvBox(){ try{ return JSON.parse(localStorage.getItem('replayPvWin')||'null'); }catch(e){ return null; } }
// keep the window on the screen and not larger than it (phone turned, window made smaller)
function pvFit(){
  if(!pvWin) return; var W=innerWidth, H=innerHeight-snBT(), r=pvWin.getBoundingClientRect();
  var w=Math.max(200,Math.min(r.width,W-8)), h=Math.max(150,Math.min(r.height,H-8));
  pvWin.style.width=w+'px'; pvWin.style.height=h+'px';
  pvWin.style.left=Math.max(4,Math.min(W-w-4,r.left))+'px'; pvWin.style.top=Math.max(4,Math.min(H-h-4,(r.top-snBT())))+'px';
  if(pvMap) pvMap.resize();
}
function pvSaveBox(){ if(!pvWin) return; var r=pvWin.getBoundingClientRect();
  try{ localStorage.setItem('replayPvWin',JSON.stringify({l:Math.round(r.left),t:Math.round((r.top-snBT())),w:Math.round(r.width),h:Math.round(r.height)})); }catch(e){} }
function pvOpen(){
  var W=innerWidth, H=innerHeight-snBT(), wide=W>H, b=pvBox();
  // first time: top left, about 40 % of the screen, clear of the map style buttons (a phone held upright: full
  // width, a third of the height, below those buttons)
  if(!b) b=wide ? {w:Math.round(W*0.4),h:Math.round(H*0.45),l:10,t:10} : {w:W-16,h:Math.round(H*0.34),l:8,t:52};
  var win=document.createElement('div'); win.id='pvwin'; pvWin=win;
  win.style.cssText='position:absolute;z-index:4;background:#7fb7e6;border-radius:10px;overflow:hidden;box-shadow:0 2px 12px #0006;border:2px solid #142235;box-sizing:border-box;'+
    'left:'+b.l+'px;top:'+b.t+'px;width:'+b.w+'px;height:'+b.h+'px';
  win.innerHTML='<div class="pvh" style="position:absolute;left:0;right:0;top:0;height:30px;z-index:3;display:flex;align-items:center;gap:8px;padding:0 4px 0 10px;background:#142235;color:#fff;font:600 13px system-ui,sans-serif;cursor:move;touch-action:none;user-select:none">'+
    '<span style="opacity:.7">⠿</span><span style="flex:1;white-space:nowrap;overflow:hidden">Pilot view</span><span class="pvss"></span><button class="pvx" title="Close pilot view" style="border:0;background:none;color:#fff;font:600 18px system-ui,sans-serif;cursor:pointer;padding:0 6px">×</button></div>'+
    '<div class="pvm" style="position:absolute;left:0;right:0;top:30px;bottom:0"></div>'+
    '<div class="pvzb" style="position:absolute;right:8px;top:calc(50% + 15px);transform:translateY(-50%);display:flex;flex-direction:column;gap:5px;z-index:3">'+
    '<button title="Closer">+</button><button title="Further back">−</button><button title="Back to the view from behind" style="font-size:17px">⟲</button></div>'+
    '<div class="pvrs" title="Drag to resize" style="position:absolute;right:0;bottom:0;width:22px;height:22px;z-index:3;cursor:nwse-resize;touch-action:none;background:linear-gradient(135deg,transparent 50%,#142235 50%)"></div>';
  document.body.appendChild(win);
  Array.prototype.forEach.call(win.querySelectorAll('.pvzb button'),function(x,i){
    x.style.cssText+=';width:34px;height:34px;border-radius:17px;border:0;background:#142235;color:#fff;font:600 19px system-ui,sans-serif;box-shadow:0 1px 5px #0005;cursor:pointer';
    x.onclick=[function(){ pvZoom(1/1.6); },function(){ pvZoom(1.6); },pvReset][i]; });
  win.querySelector('.pvx').onclick=function(){ setPilotView(false); };
  var ss=pvStyleSelect(); ss.style.cssText='font:600 12px system-ui,sans-serif;border:0;border-radius:6px;padding:2px 4px;background:#fff;color:#142235;cursor:pointer;max-width:120px'; win.querySelector('.pvss').appendChild(ss);
  // move by the title bar, resize by the corner; both remembered in this browser
  var hd=win.querySelector('.pvh'), rs=win.querySelector('.pvrs');
  hd.addEventListener('pointerdown',function(e){ if(e.target.closest('.pvx')||e.target.closest('select')) return; var r=win.getBoundingClientRect(), sx=e.clientX, sy=e.clientY;
    hd.setPointerCapture(e.pointerId); e.preventDefault();
    hd.onpointermove=function(m){ win.style.left=(r.left+m.clientX-sx)+'px'; win.style.top=((r.top-snBT())+m.clientY-sy)+'px'; };
    hd.onpointerup=function(){ hd.onpointermove=null; hd.onpointerup=null; pvFit(); pvSaveBox(); }; });
  rs.addEventListener('pointerdown',function(e){ var r=win.getBoundingClientRect(), sx=e.clientX, sy=e.clientY, raf=0;
    rs.setPointerCapture(e.pointerId); e.preventDefault(); e.stopPropagation();
    rs.onpointermove=function(m){ win.style.width=Math.max(200,r.width+m.clientX-sx)+'px'; win.style.height=Math.max(150,r.height+m.clientY-sy)+'px';
      if(!raf) raf=requestAnimationFrame(function(){ raf=0; if(pvMap) pvMap.resize(); }); };
    rs.onpointerup=function(){ rs.onpointermove=null; rs.onpointerup=null; pvFit(); pvSaveBox(); }; });
  var c=map.getCenter(), phone=pvPhone();
  // phones: main map in 2D while the pilot window is open (two 3D maps need more memory than a phone gives a page)
  if(phone && is3d){ var b3=Array.prototype.find.call(document.querySelectorAll('#styles button'),function(x){return x.textContent==='3D';}); if(b3) b3.click(); }
  pvMap=new maplibregl.Map({container:win.querySelector('.pvm'),style:STYLES[pvStyleKey()].style,center:[c.lng,c.lat],zoom:13,pitch:75,maxPitch:85,
    interactive:false,pixelRatio:phone?1:Math.min(MAP_DPR,1.5),attributionControl:{compact:true}});
  pvMap.on('style.load',function(){ if(!pvMap) return; pvDecorate(pvMap); pilotCam(); });
  PVMAP=pvMap;
  pvMap.on('load',function(){ pilotCam(); draw3dNow(); });
  var pvm0=pvMap; pvMap.getCanvas().addEventListener('webglcontextlost',function(){ if(pvMap!==pvm0) return; mapWarn('The phone stopped the pilot-view graphics (short of memory). Close pilot view and open it again.'); });
  orbitGestures(function(){ return pilotView; }, function(dx,dy,f){
    pvYaw=(pvYaw-dx*0.3+540)%360-180; pvEl=Math.max(-5,Math.min(70,pvEl+dy*0.25)); pvZ=Math.max(0.4,Math.min(40,pvZ*f)); pilotCam(); }, pvMap);
  ensureDeck(function(){ if(!pvMap||!pilotView) return;
    try{ ['nearZ','farZ'].forEach(function(k){ if(!('_'+k in pvMap.transform)) Object.defineProperty(pvMap.transform,'_'+k,{get:function(){ return this[k]; }}); }); }catch(e){}
    if(!deckData) buildDeckData();
    pvOv=new deck.MapboxOverlay({interleaved:true,layers:[]}); pvMap.addControl(pvOv); draw3dNow(); });
  pvFit();
}
function pvCloseWin(){
  var m=pvMap, w=pvWin; pvMap=null; pvOv=null; pvWin=null; pvCam=null; PVMAP=null;   // first: the map's shutdown isn't a graphics failure
  if(m){ try{ m.remove(); }catch(e){} }
  if(w) w.remove();
}
window.addEventListener('resize',function(){ if(pvWin) pvFit(); });
function setPilotView(on){
  if(on===pilotView) return;
  pilotView=on; pvBear=null; pvH=null; document.getElementById('pview').checked=on;
  if(on){ if(!F){ pilotView=false; document.getElementById('pview').checked=false; return; }
    pvYaw=0; pvEl=PV_EL0; pvZ=1; if(speed>10) setSpeed(3); pvOpen(); }   // slower replay: the view turns gently and the terrain loads
  else pvCloseWin();
}
// ⤢ Whole flight: leave pilot view and follow, north up, every loaded track on screen (3D: tilted again)
function fitAll(){
  if(!F) return;
  follow=false; document.getElementById('follow').checked=false;
  var b=new maplibregl.LngLatBounds(); [F].concat(OTH.map(function(o){return o.f;})).forEach(function(f){ f.pts.forEach(function(q){ b.extend([q.lon,q.lat]); }); });
  // the map may have only half the screen (Insights beside it): keep the track clear of the bottom panel in it
  var mc=map.getContainer().getBoundingClientRect(), bar=document.getElementById('bar').getBoundingClientRect();
  var bot=(bar.top<mc.bottom && bar.top>mc.top+mc.height/3) ? mc.bottom-bar.top+20 : 40;
  map.jumpTo({bearing:0,pitch:0});
  map.fitBounds(b,{padding:{top:mc.width<500?50:60,bottom:Math.min(bot,mc.height*0.65),left:30,right:50},maxZoom:15,duration:0});
  if(is3d) map.easeTo({pitch:60,duration:700});
}
map.addControl({onAdd:function(){ var d=document.createElement('div'); d.className='maplibregl-ctrl maplibregl-ctrl-group';
  d.innerHTML='<button type="button" class="fitc" title="Whole flight (reset the view)">⤢</button>'; d.firstChild.onclick=fitAll; return d; },
  onRemove:function(){}},'top-right');
function setPos(i){ if(F) setTime(F.pts[Math.max(0,Math.min(F.pts.length-1,i))].t); }
// Wind for the arrow at the replay time: the IGC's own wind records (SkyNav's LSKYWIND: the Vector Vario's measured
// wind when it has one, else SkyNav's from circling), else, for any IGC, the drift of the circles in each climb.
function windList(){
  if(A._wl) return A._wl;
  var L=[];
  (F.winds||[]).forEach(function(w){ var vv=w.vs!=null&&w.vd!=null, s=vv?w.vs:w.es, d=vv?w.vd:w.ed; if(s==null||d==null) return;
    var to=(d+180)*Math.PI/180; L.push({t:w.t, e:s*Math.sin(to), n:s*Math.cos(to), src:vv?'Vector Vario':'from circling'}); });
  if(!L.length) L=appWinds(F);
  L.sort(function(a,b){ return a.t-b.t; });
  return (A._wl=L);
}
// The wind as the SkyNav app works it out from the track alone (core/Wind.kt), every 5 s of the flight:
//  • circles: every full 360° flown within 60 s, a circle fitted through the ground velocities (centre = wind);
//  • turns that aren't circles (landing pattern, S-turns): the last 2 min, mean velocity per 30° of direction, a
//    circle through those once they cover at least half a circle (airspeed assumed steady);
//  • shown: the readings of the last 15 min blended (better, newer and nearer your height count more); a turn
//    reading replaces readings more than 2 min older.
function kasa(P){ var sxx=0,sxy=0,syy=0,sx=0,sy=0,sxz=0,syz=0,sz=0,n=P.length;
  P.forEach(function(q){ var x=q[0],y=q[1],z=x*x+y*y; sxx+=x*x; sxy+=x*y; syy+=y*y; sx+=x; sy+=y; sxz+=x*z; syz+=y*z; sz+=z; });
  var M=[[sxx,sxy,sx,-sxz],[sxy,syy,sy,-syz],[sx,sy,n,-sz]];
  for(var c=0;c<3;c++){ var pv=c; for(var r=c+1;r<3;r++) if(Math.abs(M[r][c])>Math.abs(M[pv][c])) pv=r; if(Math.abs(M[pv][c])<1e-9) return null;
    var tmp=M[c]; M[c]=M[pv]; M[pv]=tmp; for(var r2=0;r2<3;r2++) if(r2!==c){ var f=M[r2][c]/M[c][c]; for(var k=c;k<4;k++) M[r2][k]-=f*M[c][k]; } }
  var D=M[0][3]/M[0][0], E=M[1][3]/M[1][1], Fv=M[2][3]/M[2][2], cx=-D/2, cy=-E/2, r2=cx*cx+cy*cy-Fv; if(r2<=0) return null;
  var r=Math.sqrt(r2), rms=Math.sqrt(P.reduce(function(s,q){ var d=Math.hypot(q[0]-cx,q[1]-cy)-r; return s+d*d; },0)/n);
  return {e:cx, n:cy, r:r, rms:rms}; }
function maxGap(P,cx,cy){ var a=P.map(function(q){ return Math.atan2(q[1]-cy,q[0]-cx); }).sort(function(x,y){return x-y;});
  var g=a[0]+2*Math.PI-a[a.length-1]; for(var i=1;i<a.length;i++) g=Math.max(g,a[i]-a[i-1]); return g; }
function appWinds(f){
  var p=f.pts, V=[];
  for(var i=1;i<p.length;i++){ var dt=(p[i].t-p[i-1].t)/1000; if(dt<=0||dt>4) continue; var cl=Math.cos(p[i].lat*Math.PI/180);
    var e=(p[i].lon-p[i-1].lon)*111320*cl/dt, n=(p[i].lat-p[i-1].lat)*111320/dt; V.push({t:p[i].t, e:e, n:n, g:Math.hypot(e,n), alt:p[i].alt}); }
  var S=[], out=[], lastC=-1e18, lastTry=-1e18, start=0;
  function blend(t,alt){ S=S.filter(function(s){ return t-s.t<=900000; }); if(!S.length) return null;
    var we=0,wn=0,w=0; S.forEach(function(s){ var wt=s.q*s.q*Math.exp(-(t-s.t)/600000)*Math.exp(-Math.abs(alt-s.alt)/800); we+=s.e*wt; wn+=s.n*wt; w+=wt; });
    var nw=S[S.length-1]; return w>0?{t:t, e:we/w, n:wn/w, at:nw.t, src:nw.pat?'from turns':'from circling'}:null; }
  for(var j=1;j<V.length;j++){ var v=V[j];
    // circles: turn accumulated over the last 60 s since the last fitted circle
    while(start<j && v.t-V[start].t>60000) start++;
    var turn=0; for(var k=Math.max(start+1,1);k<=j;k++){ if(V[k].g<1||V[k-1].g<1) continue; turn+=((Math.atan2(V[k].e,V[k].n)-Math.atan2(V[k-1].e,V[k-1].n))*180/Math.PI+540)%360-180; }
    if(Math.abs(turn)>=360 && v.t-lastC>20000){
      var P=V.slice(start,j+1).filter(function(q){return q.g>=1;}).map(function(q){ return [q.e,q.n]; });
      var c=P.length>=8?kasa(P):null;
      if(c && c.r>=4 && c.r<=25 && Math.hypot(c.e,c.n)<=25 && maxGap(P,c.e,c.n)<=Math.PI/2 && c.rms<2.2){
        S.push({t:v.t, e:c.e, n:c.n, q:c.rms<0.5?5:c.rms<0.9?4:c.rms<1.4?3:2, alt:v.alt}); if(S.length>8) S.shift(); }
      lastC=v.t; start=j; }
    // turns that aren't circles, every 10 s while not circling
    if(v.t-lastTry>=10000 && v.t-lastC>60000){ lastTry=v.t;
      var W=V.filter(function(q){ return q.t>v.t-120000 && q.t<=v.t && q.g>=2; });
      if(W.length>=30){ var B=[]; for(var b=0;b<12;b++) B.push([]);
        W.forEach(function(q){ B[Math.floor(((Math.atan2(q.e,q.n)*180/Math.PI+360)%360)/30)%12].push(q); });
        var M2=B.filter(function(x){ return x.length>=3; }).map(function(x){ return [x.reduce(function(s,q){return s+q.e;},0)/x.length, x.reduce(function(s,q){return s+q.n;},0)/x.length]; });
        if(M2.length>=4){ var g=maxGap(M2,0,0), c2=g<=Math.PI+1e-6?kasa(M2):null;
          if(c2 && c2.r>=6 && c2.r<=16 && Math.hypot(c2.e,c2.n)<=0.8*c2.r && c2.rms<1.2){
            S=S.filter(function(s){ return !s.pat && v.t-s.t<=120000; });
            S.push({t:v.t, e:c2.e, n:c2.n, q:(c2.rms<0.6&&g<Math.PI*0.75)?3:2, alt:W.reduce(function(s,q){return s+q.alt;},0)/W.length, pat:true}); } } } }
    if(j%5===0){ var bw=blend(v.t,v.alt); if(bw) out.push(bw); }
  }
  return out;
}
function replayWind(){
  if(typeof setWind!=='function') return;
  var L=windList(), w=null;
  for(var i=0;i<L.length;i++){ if(L[i].t<=curT || (L[i].from!=null && L[i].from<=curT)) w=L[i]; else break; }
  var later=!w && L.length; if(later) w=L[0];   // before the first: the first one
  if(!w) return setWind(null);
  var mbn=baseNow(); window.CBTXT=mbn?'Cloudbase '+Math.round(mbn.base)+' m, measured in the climbs':'';
  var ago=(curT-(w.at!=null?w.at:w.t))/1000;
  setWind(w.e,w.n,w.src+(later?' (later)':ago>120?', measured '+Math.round(ago/60)+' min before':''));
}
function setTime(t){
  if(!F) return;
  curT=Math.max(T0,Math.min(T1,t)); pos=idxAtT(F,curT);
  trackFilter();
  markers(false);
  legend();
  var q=F.pts[pos];
  document.getElementById('t').textContent=hms((curT-T0)/1000);
  document.getElementById('v').textContent=q.alt+' m · '+(A.climb[pos]>0?'+':'')+A.climb[pos].toFixed(1)+' m/s · '+Math.round(A.spd[pos]*3.6)+' km/h';
  if(pilotView) pilotCam();
  if(follow && playing){ var qi=ptAt(F,curT); map.jumpTo({center:[qi.lon,qi.lat]}); }
  draw3dNow();
  drawGraph();
  replayWind();
}
// ---- the bottom panel: see-through, minimised (height and climb then show by the glider), moved, resized.
// Remembered in this browser.
var barMini=false;
// phones: the panel leaves out height, climb and speed, so they show next to the glider instead
function narrowBar(){ try{ return matchMedia('(max-width:600px)').matches; }catch(e){ return false; } }
function mainLabel(){ var c=A.climb[pos]; return ptAt(F,curT).alt+' m  '+(c>0?'+':'')+c.toFixed(1)+' m/s  '+Math.round(A.spd[pos]*3.6)+' km/h'; }
// another pilot's ground speed (km/h) over 3 s around time t
function spdAt(f,t){ var a=ptAt(f,t-1500), b=ptAt(f,t+1500), dt=(b.t-a.t)/1000; return dt>0.5?Math.round(dist(a,b)/dt*3.6):0; }
function othLabel(o,q){ return o.name+' '+q.alt+' m'+(inAir(o.f,curT)?' '+spdAt(o.f,curT)+' km/h':''); }
function barSave(){ var b=document.getElementById('bar'); if(!F || b.style.display==='none') return; try{ localStorage.setItem('replayBar',JSON.stringify({
  op:+document.getElementById('op').value, mini:barMini, l:b.style.left, t:b.style.top, w:b.style.width, h:b.style.height, moved:b.dataset.moved==='1'})); }catch(e){} }
function barLayout(){
  var b=document.getElementById('bar'), s={}; try{ s=JSON.parse(localStorage.getItem('replayBar')||'{}'); }catch(e){}
  // 50% see-through by default (2026-11); a setting saved before that (often 100% by default) starts at 50% once
  var op50=false; try{ op50=!!localStorage.getItem('skynavOp50'); if(!op50) localStorage.setItem('skynavOp50','1'); }catch(e){}
  setOp(op50&&s.op?s.op:50); setMini(!!s.mini, true);
  if(s.moved && s.l){ b.style.left=s.l; b.style.top=s.t; b.style.right='auto'; b.style.bottom='auto'; b.dataset.moved='1'; }
  if(s.w) b.style.width=s.w; if(s.h && !s.mini) b.style.height=s.h;
  keepOnScreen();
}
function setOp(v){ document.documentElement.style.setProperty('--op',v/100); document.getElementById('op').value=v; document.getElementById('opv').textContent=v+'%'; }
function setMini(on, quiet){
  var b=document.getElementById('bar'); barMini=on; b.classList.toggle('mini',on);
  if(on){ b.dataset.h=b.style.height||''; b.style.height=''; } else if(b.dataset.h) b.style.height=b.dataset.h;
  document.getElementById('minb').textContent=on?'▢':'▁';
  document.getElementById('minb').title=on?'Show the height chart again':'Minimise: hide the height chart; height and climb show next to the glider';
  if(F){ markers(false); if(deckData) deckData.key=null; draw3dNow(); drawGraph(); }
  if(!quiet) barSave();
}
function keepOnScreen(){
  var b=document.getElementById('bar'); if(b.dataset.moved!=='1') return;
  var r=b.getBoundingClientRect(), W=window.innerWidth, H=window.innerHeight-snBT();
  b.style.left=Math.max(0,Math.min(W-80,r.left))+'px'; b.style.top=Math.max(0,Math.min(H-40,(r.top-snBT())))+'px';
}
document.getElementById('minb').onclick=function(){ setMini(!barMini); setTimeout(function(){ splitLayout(); if(document.body.classList.contains('split')&&!follow) fitAll(); },30); };
// ⚙ Settings: Follow, Pilot view, Thermals, Tail, Low/High triggers and See-through in one panel. It sits outside the
// bar (which clips what sticks out) next to the button: above it, or below when the bar is near the top. A tap
// elsewhere closes it; ticking boxes inside doesn't.
(function(){ var p=document.getElementById('setpop'), btn=document.getElementById('setb');
  document.body.appendChild(p);   // out of the bar: it clips what sticks out
  btn.onclick=function(e){ e.stopPropagation(); if(p.classList.toggle('on')){
    var r=btn.getBoundingClientRect(), w=p.offsetWidth, h=p.offsetHeight;
    p.style.left=Math.max(6,Math.min(r.left,innerWidth-w-6))+'px';
    p.style.top=(r.top>h+16 ? r.top-h-6 : r.bottom+6)+'px'; } };
  document.addEventListener('click',function(e){ if(!p.contains(e.target) && e.target!==btn) p.classList.remove('on'); });
})();
document.getElementById('op').oninput=function(){ setOp(+this.value); barSave(); };
(function(){   // drag the panel by its ⠿ grip
  var g=document.getElementById('grip'), b=document.getElementById('bar'), sx, sy, ox, oy, on=false;
  g.addEventListener('pointerdown',function(e){ var r=b.getBoundingClientRect(); on=true; sx=e.clientX; sy=e.clientY; ox=r.left; oy=r.top-snBT();
    b.style.width=r.width+'px'; b.style.left=ox+'px'; b.style.top=oy+'px'; b.style.right='auto'; b.style.bottom='auto'; b.dataset.moved='1';
    g.setPointerCapture(e.pointerId); e.preventDefault(); });
  g.addEventListener('pointermove',function(e){ if(!on) return; b.style.left=(ox+e.clientX-sx)+'px'; b.style.top=(oy+e.clientY-sy)+'px'; });
  g.addEventListener('pointerup',function(){ if(!on) return; on=false; keepOnScreen(); barSave(); });
  // resized by its corner (CSS resize): redraw the chart to the new size and remember it
  if(window.ResizeObserver) new ResizeObserver(function(){ if(F) drawGraph(); clearTimeout(b._rs); b._rs=setTimeout(barSave,400); }).observe(b);
  window.addEventListener('resize',keepOnScreen);
})();
// ---- Insights panel: drag its title to move it, its ⇲ corner to resize it; both remembered (this browser)
function insSaved(){ try{ return JSON.parse(localStorage.getItem('replayIns')||'{}'); }catch(e){ return {}; } }
function insSave(el){ var r=el.getBoundingClientRect(), s=insSaved();
  if(el.dataset.moved==='1'){ s.l=Math.round(r.left); s.t=Math.round((r.top-snBT())); }
  if(el.dataset.sized==='1'){ s.w=Math.round(r.width); s.h=Math.round(r.height); }
  try{ localStorage.setItem('replayIns',JSON.stringify(s)); }catch(e){} }
function insFit(el){   // keep it on the screen (window resized, phone turned, a big saved size on a small screen)
  var W=innerWidth, H=innerHeight-snBT();
  if(el.dataset.sized==='1'){ el.style.width=Math.min(parseFloat(el.style.width)||340,W-8)+'px'; el.style.height=Math.min(parseFloat(el.style.height)||300,H-8)+'px'; }
  if(el.dataset.moved==='1'){ var r=el.getBoundingClientRect();
    el.style.left=Math.max(0,Math.min(W-Math.min(r.width,W),r.left))+'px'; el.style.top=Math.max(0,Math.min(H-40,(r.top-snBT())))+'px'; } }
function insPlace(el){
  var s=insSaved();
  if(s.w&&s.h){ el.dataset.sized='1'; el.style.width=s.w+'px'; el.style.height=s.h+'px'; el.style.maxHeight='none'; el.style.maxWidth='none'; }
  if(s.l!=null&&s.t!=null){ el.dataset.moved='1'; el.style.left=s.l+'px'; el.style.top=s.t+'px'; el.style.right='auto'; }
  insFit(el);
  var hd=el.querySelector('.ih'), rs=el.querySelector('.irs');
  hd.addEventListener('pointerdown',function(e){ if(e.target.closest('.x')||e.target.closest('.sp')||document.body.classList.contains('split')) return;
    var r=el.getBoundingClientRect(), sx=e.clientX, sy=e.clientY;
    el.style.left=r.left+'px'; el.style.top=(r.top-snBT())+'px'; el.style.right='auto'; el.style.width=r.width+'px'; el.dataset.moved='1';
    hd.setPointerCapture(e.pointerId); e.preventDefault();
    hd.onpointermove=function(m){ el.style.left=(r.left+m.clientX-sx)+'px'; el.style.top=((r.top-snBT())+m.clientY-sy)+'px'; };
    hd.onpointerup=function(){ hd.onpointermove=null; hd.onpointerup=null; insFit(el); insSave(el); }; });
  rs.addEventListener('pointerdown',function(e){
    var r=el.getBoundingClientRect(), sx=e.clientX, sy=e.clientY;
    el.style.left=r.left+'px'; el.style.top=(r.top-snBT())+'px'; el.style.right='auto'; el.style.maxHeight='none'; el.style.maxWidth='none';
    el.dataset.moved='1'; el.dataset.sized='1';
    rs.setPointerCapture(e.pointerId); e.preventDefault();
    rs.onpointermove=function(m){ el.style.width=Math.max(220,r.width+m.clientX-sx)+'px'; el.style.height=Math.max(120,r.height+m.clientY-sy)+'px'; };
    rs.onpointerup=function(){ rs.onpointermove=null; rs.onpointerup=null; insFit(el); insSave(el); }; });
}
window.addEventListener('resize',function(){ var el=document.getElementById('ins'); if(el.style.display==='flex') insFit(el); });
// ---- Insights panel (computed from the main flight; tap a line to replay that moment)
// Half the screen (default) or a floating window, remembered in this browser
function insSplit(){ try{ return localStorage.getItem('replayInsMode')!=='float'; }catch(e){ return true; } }
// the play panel's height: the map sits between Insights and the panel (CSS var --barh)
function splitLayout(){
  if(!document.body.classList.contains('split')) return;
  var h=document.getElementById('bar').offsetHeight||200;
  document.documentElement.style.setProperty('--barh',h+'px'); map.resize();
}
window.addEventListener('resize',function(){ setTimeout(splitLayout,50); });
// the wind arrow sits at the map's bottom right, just above the play panel wherever that is (it floats, folds, moves)
function windPlace(){ var b=document.getElementById('bar'); if(!b) return; var r=b.getBoundingClientRect(), H=window.innerHeight;
  var px=(b.offsetHeight && r.top>H/2) ? Math.round(H-r.top+14) : 20;
  document.documentElement.style.setProperty('--windb',px+'px'); }
setInterval(windPlace,700); window.addEventListener('resize',windPlace);
// ---- Air buddies list: drag it by its ⠿ grip (remembered in this browser; double-click the grip puts it back). Not
// moved: top left, or just below the play panel when the panel was moved up there, so it never covers its controls
(function(){
  var el=document.getElementById('bud'), g=document.getElementById('budg'); if(!el||!g) return;
  var sx, sy, ox, oy, on=false;
  function fit(){ var r=el.getBoundingClientRect(), W=innerWidth, H=innerHeight-snBT();
    el.style.left=Math.max(4,Math.min(r.left,W-Math.min(r.width,W)-4))+'px'; el.style.top=Math.max(4,Math.min((r.top-snBT()),H-40))+'px'; }
  function auto(){ if(el.dataset.moved==='1'||document.body.classList.contains('split')||el.style.display!=='flex') return;
    var b=document.getElementById('bar').getBoundingClientRect(), top=44;
    if(b.height && b.top<innerHeight/2 && b.left<560) top=Math.round(b.bottom-snBT()+8);   // the panel is up there: below it
    el.style.top=top+'px'; el.style.left='10px'; el.style.maxHeight='calc(100% - '+(top+(b.top>innerHeight/2?innerHeight-b.top+16:16))+'px)'; }
  try{ var s=JSON.parse(localStorage.getItem('replayBud')||'null');
    if(s){ el.dataset.moved='1'; el.style.left=s.l+'px'; el.style.top=s.t+'px'; } }catch(e){}
  g.addEventListener('pointerdown',function(e){ var r=el.getBoundingClientRect(); on=true; sx=e.clientX; sy=e.clientY; ox=r.left; oy=r.top-snBT();
    el.dataset.moved='1'; el.style.left=ox+'px'; el.style.top=oy+'px'; el.style.zIndex=5; document.getElementById('bar').style.zIndex='';
    g.setPointerCapture(e.pointerId); e.preventDefault(); e.stopPropagation(); });
  g.addEventListener('pointermove',function(e){ if(!on) return; el.style.left=(ox+e.clientX-sx)+'px'; el.style.top=(oy+e.clientY-sy)+'px'; });
  g.addEventListener('pointerup',function(){ if(!on) return; on=false; fit(); var r=el.getBoundingClientRect();
    try{ localStorage.setItem('replayBud',JSON.stringify({l:Math.round(r.left),t:Math.round((r.top-snBT()))})); }catch(e){} });
  g.addEventListener('dblclick',function(){ el.dataset.moved=''; try{ localStorage.removeItem('replayBud'); }catch(e){} auto(); });
  // the play panel comes to the front when it's being used, so neither hides the other for good
  document.getElementById('bar').addEventListener('pointerdown',function(){ el.style.zIndex=3; this.style.zIndex=5; },true);
  setInterval(auto,700); window.addEventListener('resize',function(){ if(el.dataset.moved==='1') fit(); else auto(); });
})();
// Share of the screen Insights takes in half-screen mode (0.2–0.8), remembered; snaps to half near the middle
function insFrac(f){ if(f!=null){ document.documentElement.style.setProperty('--insf',f); try{ localStorage.setItem('replayInsFrac',f); }catch(e){} }
  else { var v=0.5; try{ v=parseFloat(localStorage.getItem('replayInsFrac'))||0.5; }catch(e){} document.documentElement.style.setProperty('--insf',v); } }
insFrac();
function insDivider(dv){
  var raf=0;
  dv.addEventListener('pointerdown',function(e){
    dv.setPointerCapture(e.pointerId); e.preventDefault(); e.stopPropagation();
    dv.onpointermove=function(m){
      var land=innerWidth>innerHeight, f=land ? m.clientX/innerWidth : m.clientY/Math.max(1,innerHeight-(document.getElementById('bar').offsetHeight||200)-12);
      f=Math.max(0.2,Math.min(0.8,f)); if(Math.abs(f-0.5)<0.04) f=0.5;
      document.documentElement.style.setProperty('--insf',f.toFixed(3));
      if(!raf) raf=requestAnimationFrame(function(){ raf=0; map.resize(); drawGraph(); });
    };
    dv.onpointerup=function(){ dv.onpointermove=null; dv.onpointerup=null;
      insFrac(getComputedStyle(document.documentElement).getPropertyValue('--insf').trim());
      map.resize(); drawGraph(); if(!follow) fitAll(); };
  });
}
function setSplit(on){
  if(document.body.classList.contains('split')===on) return;
  document.body.classList.toggle('split',on); splitLayout(); if(F) drawGraph();
  if(F && !follow) fitAll();   // the whole flight in the space the map has now
}
function showInsights(on){
  var el=document.getElementById('ins'); if(!on || !F){ el.style.display='none'; setSplit(false); return; }
  var r=insights(F,A), h='<table>';
  r.stats.forEach(function(s){ h+='<tr><td>'+s[0]+'</td><td>'+s[1]+'</td></tr>'; });
  h+='</table>';
  var li=function(x,i,k){ return '<li'+(x.t?' class="t" data-t="'+x.t+'" title="Replay from here"':'')+'>'+x.text+'</li>'; };
  if(r.good.length) h+='<h3>✓ What went well</h3><ul>'+r.good.map(li).join('')+'</ul>';
  if(r.tips.length) h+='<h3>→ What to try next</h3><ul>'+r.tips.map(li).join('')+'</ul>';
  var nc=nettoCompare(F,A);
  if(nc){
    var row=function(name,x){ return x ? '<tr><td>'+name+'</td><td>'+(x.bias>=0?'+':'')+x.bias.toFixed(2)+' m/s average, ±'+x.mae.toFixed(2)+' typical; within 0.3 m/s '+Math.round(x.within*100)+'% of the time</td></tr>' : ''; };
    var sg=function(x,d){ return (x>=0?'+':'')+x.toFixed(d); };
    h+='<h3>≈ SkyNav estimates vs Vector Vario</h3><table>'+
      (nc.all?'<tr><td colspan="2"><b>Netto</b>, second by second</td></tr>'+row('Whole flight',nc.all)+row('On glides',nc.glide)+row('Circling',nc.circ):'')+
      (nc.a10||nc.a20?'<tr><td colspan="2"><b>Netto</b>, both averaged and lined up in time (what matters over a thermal or a glide)</td></tr>'+
        row('Averaged 10 s',nc.a10)+row('Averaged 20 s',nc.a20):'')+
      (nc.asBias!=null?'<tr><td>Airspeed</td><td>'+sg(nc.asBias*3.6,1)+' km/h average vs the vario\'s TAS, ±'+(nc.asMae*3.6).toFixed(1)+' typical</td></tr>':'')+
      (nc.head?'<tr><td>Heading (glides)</td><td>'+sg(nc.head.bias,0)+'° average vs its compass, ±'+nc.head.mae.toFixed(0)+'° typical</td></tr>':'')+
      (nc.wind?'<tr><td>Wind (from circles)</td><td>speed '+sg(nc.wind.sb*3.6,1)+' km/h average vs measured, ±'+(nc.wind.sm*3.6).toFixed(1)+' typical'+
        (nc.wind.dn?'; direction ±'+Math.round(nc.wind.dm)+'° typical':'')+' ('+nc.wind.n+' checks)</td></tr>':'')+
      '</table>'+(nc.L.length>=20?nettoSvg(nc.L):'')+
      '<div class="note" style="font-size:12px;color:#5a6b7f;margin-top:4px">The estimates are what SkyNav works out with any vario: wind from your circles, airspeed and heading from ground speed minus that wind, netto from your wing\'s figures. The Vector measures airspeed, wind and heading. A steady netto offset usually means the wing figures in Settings → Pilot need adjusting; a steady airspeed offset points at the wind.</div>';
  }
  if(OTH.length){
    var cmp=compareFlights([{name:(F.pilot||'Main').split(' ')[0],f:F,A:A}].concat(OTH.map(function(o){ return {name:o.name.split(' ')[0],f:o.f,A:analyse(o.f)}; })));
    var cell=function(x){ return x==null?'–':x; };
    h+='<h3>⇄ Compared</h3><table class="cmp"><tr><td></td>'+cmp.rows.map(function(r){ return '<td><b>'+r.name+'</b></td>'; }).join('')+'</tr>';
    [['Time in air',function(n){ return hms(n.dur); }],['Max height',function(n){ return n.maxAlt+' m'; }],['From takeoff',function(n){ return km(n.from); }],
     ['Thermals',function(n){ return n.n+' ('+Math.round(n.circPct)+'% circling)'; }],['Avg climb',function(n){ return (n.avgTh>0?'+':'')+n.avgTh.toFixed(1); }],
     ['Best core',function(n){ return '+'+n.core.toFixed(1); }],['Glide',function(n){ return n.ld?'1:'+n.ld.toFixed(1):'–'; }],['Per circle',function(n){ return n.circle?Math.round(n.circle)+' s':'–'; }]
    ].forEach(function(rw){ h+='<tr><td>'+rw[0]+'</td>'+cmp.rows.map(function(r){ return '<td>'+(r.r.num?cell(rw[1](r.r.num)):'–')+'</td>'; }).join('')+'</tr>'; });
    h+='</table>';
    if(cmp.tips.length) h+='<ul>'+cmp.tips.map(li).join('')+'</ul>';
    else h+='<div class="note">No thermal shared (same place and time) with the other pilots.</div>';
    h+='<div class="note">Tap a pilot\'s name under the chart to see their own insights.</div>';
  }
  h+='<div class="note">From the GPS track alone (no wind or terrain), so treat these as hints to look at, not verdicts. Tap a line with ▶ to replay that moment.</div>';
  el.innerHTML='<div class="ih" title="Drag to move"><span class="ig">⠿</span><h2>Flight insights</h2><button class="sp" title="Half the screen / floating window">'+(insSplit()?'⧉':'◫')+'</button><button class="x" title="Close">×</button></div>'+
    '<div class="ib">'+h+'</div><span class="irs" title="Drag to resize">⇲</span><div class="dv" title="Drag to share the screen differently"></div>';
  el.style.display='flex'; insPlace(el); setSplit(insSplit());
  insDivider(el.querySelector('.dv'));
  el.querySelector('.sp').onclick=function(){ try{ localStorage.setItem('replayInsMode',insSplit()?'float':'split'); }catch(e){} showInsights(true); };
  // phones: end above the bottom panel (insights and the chart both stay readable)
  // until the pilot sizes it: end just above the bottom panel (when that is below it), so neither hides the other
  if(el.dataset.sized!=='1'){ var b=document.getElementById('bar').getBoundingClientRect(), it=el.getBoundingClientRect().top;
    el.style.maxHeight=(b.top>it+140? (b.top-it-8)+'px' : ''); }
  el.querySelector('.x').onclick=function(){ showInsights(false); };
  el.querySelectorAll('li.t').forEach(function(x){ x.onclick=function(){ play(false); setTime(+x.dataset.t); if(!follow){ var q=ptAt(F,curT); map.easeTo({center:[q.lon,q.lat]}); } }; });
}
document.getElementById('insb').onclick=function(){ var el=document.getElementById('ins'); showInsights(el.style.display==='none'||!el.style.display); };
function drawGraph(){
  var c=document.getElementById('g'), dpr=window.devicePixelRatio||1, w=c.clientWidth, h=c.clientHeight;
  if(!w || !h) return;   // minimised
  if(c.width!==Math.round(w*dpr) || c.height!==Math.round(h*dpr)){ c.width=Math.round(w*dpr); c.height=Math.round(h*dpr); }
  var g=c.getContext('2d'); g.setTransform(dpr,0,0,dpr,0,0); g.clearRect(0,0,w,h);
  if(!F) return;
  var p=F.pts, t0=T0, span=Math.max(1,T1-T0), lo=1e9, hi=-1e9;
  [F].concat(OTH.map(function(o){return o.f;})).forEach(function(f){ f.pts.forEach(function(q){ if(q.alt<lo) lo=q.alt; if(q.alt>hi) hi=q.alt; }); });
  lo-=20; hi+=20;
  function X(i){ return w*(p[i].t-t0)/span; } function Y(a){ return h-6-(h-12)*(a-lo)/(hi-lo); }
  function XT(t){ return w*(t-t0)/span; }
  OTH.forEach(function(o){ var pp=o.f.pts, st=Math.max(1,Math.floor(pp.length/w)); g.strokeStyle=o.col; g.globalAlpha=0.85; g.lineWidth=1.5; g.beginPath();
    for(var k=0;k<pp.length;k+=st){ if(k===0) g.moveTo(XT(pp[k].t),Y(pp[k].alt)); else g.lineTo(XT(pp[k].t),Y(pp[k].alt)); } g.stroke(); g.globalAlpha=1;
    var j=idxAtT(o.f,curT); g.fillStyle=o.col; g.beginPath(); g.arc(XT(curT),Y(pp[j].alt),4,0,7); g.fill(); });
  A.thermals.forEach(function(t){ g.fillStyle='rgba(255,154,31,0.15)'; g.fillRect(X(t.from),0,Math.max(1,X(t.to)-X(t.from)),h); });
  var step=Math.max(1,Math.floor(p.length/w));
  g.lineWidth=2.5;
  for(var i=step;i<p.length;i+=step){ g.strokeStyle=liftCol(A.climb[i]); g.beginPath(); g.moveTo(X(i-step),Y(p[i-step].alt)); g.lineTo(X(i),Y(p[i].alt)); g.stroke(); }
  g.fillStyle='#5a6b7f'; g.font='11px system-ui,sans-serif'; g.fillText(Math.round(hi-20)+' m',4,12); g.fillText(Math.round(lo+20)+' m',4,h-8);
  var x=XT(curT); g.strokeStyle='#142235'; g.lineWidth=1.5; g.beginPath(); g.moveTo(x,0); g.lineTo(x,h); g.stroke();
  g.fillStyle='#e8231a'; g.beginPath(); g.arc(x,Y(p[pos].alt),5,0,7); g.fill();
}
function tAtX(x){ var c=document.getElementById('g'); return T0+(T1-T0)*Math.max(0,Math.min(1,x/c.clientWidth)); }
function play(on){
  playing=on; document.getElementById('play').textContent=on?'Pause':'Play';
  if(timer) cancelAnimationFrame(timer); timer=null; if(!on) return;
  if(curT>=T1) setTime(T0);
  // advance every screen frame by the real time since the last one (smooth at any speed); steps from the
  // current time, so a drag or tap on the graph while playing moves the replay there
  var last=performance.now();
  function tick(now){
    if(!playing) return;
    var dt=Math.min(1000,now-last); last=now;
    if(!dragging) setTime(curT+dt*speed);
    if(curT>=T1){ play(false); return; }
    timer=requestAnimationFrame(tick);
  }
  timer=requestAnimationFrame(tick);
}
// GPS height reference. The IGC standard is height above the ellipsoid, but many loggers (Flyskyhy, phones,
// GPS units' NMEA) write height above sea level without saying so; read as ellipsoid it came out ~66 m too high
// around Pune and the 3D track floated above the hills. When the file doesn't say, both readings are compared
// with the ground under the first and last fix (at least one of them is on the ground) and the one that fits wins.
var demCache={};
function demTile(z,x,y){
  var k=z+'/'+x+'/'+y;
  if(!demCache[k]) demCache[k]=fetch('https://s3.amazonaws.com/elevation-tiles-prod/terrarium/'+k+'.png').then(function(r){ return r.blob(); })
    .then(function(b){ return createImageBitmap(b); }).then(function(bm){ var c=document.createElement('canvas'); c.width=c.height=256;
      var g=c.getContext('2d'); g.drawImage(bm,0,0); return g.getImageData(0,0,256,256).data; });
  return demCache[k];
}
function groundElev(lat,lon){
  var z=12, n=1<<z, xf=(lon+180)/360*n, yr=lat*Math.PI/180, yf=(1-Math.log(Math.tan(yr)+1/Math.cos(yr))/Math.PI)/2*n;
  var x=Math.floor(xf), y=Math.floor(yf), px=Math.min(255,Math.floor((xf-x)*256)), py=Math.min(255,Math.floor((yf-y)*256));
  return demTile(z,x,y).then(function(d){ var i=(py*256+px)*4; return d[i]*256+d[i+1]+d[i+2]/256-32768; });
}
// Heights to the terrain. GPS height is often 20-50 m off, and the map's terrain model is smoothed on
// ridges, so a track that starts on launch can float above it and land "under" the field. Where the flight
// is on the ground (standing at launch before takeoff, after landing), the track is moved to the terrain
// height there: one shift if only one end is on the ground, else a shift that goes evenly from the
// takeoff one to the landing one over the flight. Shifts over 150 m are not trusted and left out.
function onGroundAt(f,fromEnd){
  var p=f.pts, n=p.length, a=fromEnd?n-1:0, k=a, step=fromEnd?-1:1;
  while(k>=0 && k<n && Math.abs(p[k].t-p[a].t)<15000) k+=step;
  k=Math.max(0,Math.min(n-1,k-step));
  return dist(p[a],p[k])<25 && Math.abs(p[a].alt-p[k].alt)<8;
}
function fixGpsRef(f){
  if(f.gpsRef==='checking') return;
  var a=f.pts[0], b=f.pts[f.pts.length-1];
  if(!a.ga || !b.ga){ pinToGround(f); return; }
  var unknown=f.gpsRef==='unknown';
  f.gpsRef='checking';
  Promise.all([groundElev(a.lat,a.lon),groundElev(b.lat,b.lon)]).then(function(g){
    if(unknown){
      // which reference the file uses: both readings compared with the ground under the first and last fix
      var na=geoidN(a.lat,a.lon), nb=geoidN(b.lat,b.lon);
      var eEll=Math.min(Math.abs(a.ga-na-g[0]),Math.abs(b.ga-nb-g[1])), eMsl=Math.min(Math.abs(a.ga-g[0]),Math.abs(b.ga-g[1]));
      f.gpsRef=eMsl+15<eEll?'msl':'ell';
      if(f.gpsRef==='msl'){ f.pts.forEach(function(p){ if(p.ga) p.msl=p.ga; }); f.gpsGeoid=true; }
    } else f.gpsRef=f.gpsGeoid?'msl':'ell';
    pinToGround(f,g);
  }).catch(function(){ f.gpsRef=unknown?'unknown':(f.gpsGeoid?'msl':'ell'); });
}
function pinToGround(f,g){
  var p=f.pts, a=p[0], b=p[p.length-1];
  var s0=onGroundAt(f,false)&&g?g[0]-a.msl:null, s1=onGroundAt(f,true)&&g?g[1]-b.msl:null;
  if(s0!==null && Math.abs(s0)>150) s0=null;
  if(s1!==null && Math.abs(s1)>150) s1=null;
  if(s0===null && s1===null) return;
  var span=Math.max(1,b.t-a.t);
  p.forEach(function(q){
    var u=(q.t-a.t)/span, sh=s0!==null&&s1!==null ? s0+(s1-s0)*u : (s0!==null?s0:s1);
    q.msl=q.msl+sh;
  });
  f.pinned=[s0,s1];
  if(f===F && A && A.trig){ A.trig=null; if(anyTrig()) computeTriggers(); }   // heights moved: the column bases with them
  OTH.forEach(function(o){ if(o.f===f) o.tube=null; });
  if(F && (overlay||pvOv)){ buildDeckData(); draw3dNow(); }
}
// Clear: remove every flight from the page and show the file picker again
function clearAll(){
  play(false); if(pilotView) setPilotView(false);
  MK.forEach(function(m){ m.icon.remove(); if(m.lab) m.lab.remove(); }); MK=[];
  ['othlab','othpos','oth','pos','trkhead','trigp','trigl','thT','thdot','th','ends','trk'].forEach(function(id){ if(map.getLayer(id)) map.removeLayer(id); if(map.getSource(id)) map.removeSource(id); });
  if(overlay) overlay.setProps({layers:[]});
  F=null; A=null; OTH=[]; deckData=null; curT=0; T0=0; T1=1; pos=0;
  document.getElementById('bar').style.display='none'; showInsights(false);
  document.getElementById('drop').style.display='';
  document.getElementById('msg').textContent=''; document.getElementById('msg3d').textContent='';
  ['file','file3'].forEach(function(id){ document.getElementById(id).value=''; });
  legend();
}
document.getElementById('clear').onclick=clearAll;
function load(text,name){
  var f=airOnly(parseIgc(text));
  if(f.pts.length<2){ document.getElementById('msg').textContent='No track points found in '+name+'. Is it an IGC file?'; return; }
  play(false); F=f; A=analyse(f); pos=0; OTH=[];
  document.getElementById('drop').style.display='none';
  document.getElementById('bar').style.display='flex'; barLayout(); if(document.getElementById('ins').style.display==='flex') showInsights(true);
  document.getElementById('name').textContent=(f.pilot||name)+(f.glider?' · '+f.glider:'')+' · '+new Date(f.pts[0].t).toUTCString().slice(0,16);
  document.getElementById('stats').textContent=hms(A.dur)+' · max '+A.maxAlt+' m · '+km(A.maxFrom)+' from takeoff · track '+km(A.len)+
    ' · best climb +'+A.best.toFixed(1)+' m/s · '+thCount();
  // the map style may still be loading: then its 'style.load' adds the overlays
  if(styleReady()){
    ['pos','trkhead','trigp','trigl','thT','thdot','th','ends','trk'].forEach(function(id){ if(map.getLayer(id)) map.removeLayer(id); if(map.getSource(id)) map.removeSource(id); });
    addOverlays();
  }
  var b=new maplibregl.LngLatBounds(); f.pts.forEach(function(q){ b.extend([q.lon,q.lat]); });
  map.fitBounds(b,{padding:{top:60,bottom:220,left:40,right:40},maxZoom:15,duration:0});
  span(); markers(true); setTime(T0);
  if(is3d) on3d(true);
  fixGpsRef(f);
}
// another pilot of the same flight day
function addPilot(text,name,key){
  var f=airOnly(parseIgc(text));
  if(f.pts.length<2){ document.getElementById('msg3d').textContent=name+': no track points'; return; }
  if(!F){ load(text,name); if(F) F._key=key; return; }
  f._key=key;
  var day=function(x){ return new Date(x.pts[0].t).toISOString().slice(0,10); };
  // a colour no other pilot on the page has (pilots can be taken off again)
  var used=OTH.map(function(o){ return o.col; }), col=PCOL.filter(function(c){ return used.indexOf(c)<0; })[0]||PCOL[OTH.length%PCOL.length];
  var o={f:f, name:(f.pilot||name.replace(/\.igc$/i,'')).slice(0,24), col:col};
  if(day(f)!==day(F)) o.name+=' ('+day(f)+')';
  OTH.push(o); refreshAll(); fixGpsRef(f); if(document.getElementById('ins').style.display==='flex') showInsights(true);
}
// takes a pilot added with a key (an Air buddy) off the page again
function removePilot(key){
  if(F && F._key===key){ if(!OTH.length) return; makeMain(0); }
  var i=-1; OTH.forEach(function(o,j){ if(o.f._key===key) i=j; });
  if(i<0) return;
  OTH.splice(i,1); refreshAll(); legend(); if(document.getElementById('ins').style.display==='flex') showInsights(true);
}
// The map style itself is ready (overlays can be added). map.isStyleLoaded() also waits for every source to
// finish loading, so right after the first flight was added it said "no" and a second pilot's track was
// never drawn on the flat map (3D draws it separately, so it showed there).
function styleReady(){ try{ return !!(map.style && map.style._loaded) || map.isStyleLoaded(); }catch(e){ return false; } }
function refreshAll(){
  span();
  if(styleReady()){
    ['othlab','othpos','oth','pos','trkhead','trigp','trigl','thT','thdot','th','ends','trk'].forEach(function(id){ if(map.getLayer(id)) map.removeLayer(id); if(map.getSource(id)) map.removeSource(id); });
    addOverlays();
  }
  var b=new maplibregl.LngLatBounds(); [F].concat(OTH.map(function(o){return o.f;})).forEach(function(f){ f.pts.forEach(function(q){ b.extend([q.lon,q.lat]); }); });
  map.fitBounds(b,{padding:{top:60,bottom:240,left:40,right:40},maxZoom:15,duration:0});
  if(is3d) on3d(true);
  markers(true);   // also when the map style was still loading (then addOverlays didn't run)
  setTime(curT);
}
// pilots list: colour, name, height and climb now; tap a name to make that flight the main one
function legend(){
  var el=document.getElementById('pilots'); if(!el) return;
  if(!OTH.length){ el.innerHTML=''; return; }
  var row=function(col,name,f,i,main){ var j=idxAtT(f,curT), q=f.pts[j], k=Math.max(0,j-10), dt=(q.t-f.pts[k].t)/1000, c=dt>0?(q.alt-f.pts[k].alt)/dt:0;
    return '<span class="pl'+(main?' main':'')+'" data-i="'+i+'"><b style="background:'+col+'"></b>'+name.replace(/[<&]/g,'')+' <i>'+(inAir(f,curT)?q.alt+' m '+(c>=0?'+':'')+c.toFixed(1):'–')+'</i></span>'; };
  el.innerHTML=row('#1f4fd1',(F.pilot||'Main flight').slice(0,24),F,-1,true)+OTH.map(function(o,i){ return row(o.col,o.name,o.f,i,false); }).join('');
  el.querySelectorAll('.pl').forEach(function(s){ s.onclick=function(){ var i=+s.dataset.i; if(i<0) return; makeMain(i); }; });
}
// another pilot on the page becomes the main flight (the one Insights, the stats and pilot view are about)
function makeMain(i){
    var o=OTH[i], old={f:F, name:(F.pilot||'Main flight').slice(0,24), col:o.col}; F=o.f; A=analyse(F); OTH[i]=old; pvBear=null;
    document.getElementById('name').textContent=(F.pilot||o.name)+(F.glider?' · '+F.glider:'')+' · '+new Date(F.pts[0].t).toUTCString().slice(0,16);
    document.getElementById('stats').textContent=hms(A.dur)+' · max '+A.maxAlt+' m · '+km(A.maxFrom)+' from takeoff · track '+km(A.len)+' · best climb +'+A.best.toFixed(1)+' m/s · '+thCount();
    refreshAll(); if(document.getElementById('ins').style.display==='flex') showInsights(true);
    if(window.budDraw) budDraw();
}
// ---- A flight from the archive (/replay?f=<id>, from My flights or a shared link) and its Air buddies: everyone who
// took off within 2 km that day with their archive set to public. Tick a pilot to add their track, untick to take it off.
// &with=<id>,<id>: those buddies ticked straight away (a shared link keeps the selection).
var BUD=null, budSel={}, budBusy={};
function budTime(f){ var d=new Date((f.t0+(f.tz||0)*60)*1000); return String(d.getUTCHours()).padStart(2,'0')+':'+String(d.getUTCMinutes()).padStart(2,'0'); }
function budHm(s){ s=Math.round(s/60); return Math.floor(s/60)+':'+String(s%60).padStart(2,'0'); }
function budEsc(s){ return String(s==null?'':s).replace(/[&<>"']/g,function(c){ return {'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]; }); }
function budCol(id){ if(F && F._key===id) return '#1f4fd1'; var c=null; OTH.forEach(function(o){ if(o.f._key===id) c=o.col; }); return c; }
function budDraw(){
  var el=document.getElementById('bud'); if(!el||!BUD) return;
  var f=BUD.flight, d=new Date((f.t0+(f.tz||0)*60)*1000), MON=['Jan','Feb','Mar','Apr','May','Jun','Jul','Aug','Sep','Oct','Nov','Dec'];
  var all=[f].concat(BUD.buddies).sort(function(a,b){ return a.t0-b.t0; });
  var row=function(b){ var main=b.id===f.id, on=main||!!budSel[b.id], col=on?budCol(b.id):null;
    return '<label class="br'+(main?' me':'')+'"><input type="checkbox" data-b="'+b.id+'"'+(on?' checked':'')+(main?' disabled':'')+'>'+
      '<span class="bn"><i style="background:'+(col||'#d5dbe2')+'"></i>'+budEsc(b.name)+(main?' ★':'')+(budBusy[b.id]?' …':'')+'</span>'+
      '<span class="bt">'+budTime(b)+'</span><span class="bv">'+budHm(b.dur)+'</span><span class="bv">'+(b.xc||0).toFixed(1)+' km</span><span class="bv">'+b.maxalt+' m</span>'+
      '<span class="bg">'+budEsc(b.glider||'')+(b.cls?' · '+budEsc(b.cls==='HG'?'Hang glider':b.cls.length===1?'EN '+b.cls:b.cls):'')+'</span></label>'; };
  document.getElementById('budh').innerHTML='<b>Air buddies</b><span class="bsub"> · '+budEsc(f.site||'same takeoff')+' · '+d.getUTCDate()+' '+MON[d.getUTCMonth()]+' '+d.getUTCFullYear()+'</span>';
  document.getElementById('budl').innerHTML=(BUD.buddies.length?'<div class="bhd"><span></span><span>Pilot</span><span>Takeoff</span><span>Airtime</span><span>XC</span><span>Max</span><span>Glider</span></div>'+all.map(row).join('')+
    '<div class="bft"><a id="budall">Tick all</a> · <a id="budnone">Untick all</a> · <a id="budlink">Copy link</a></div>'
    :'<div class="bft">No other public flights from this takeoff on this day yet. Pilots appear here when their SkyNav flight archive is set to Public.</div>')+
    (BUD.signedIn?'<div class="bft"><a href="/flights">← My flights</a></div>':'');
  el.querySelectorAll('input[data-b]').forEach(function(c){ c.onchange=function(){ budToggle(c.dataset.b,c.checked); }; });
  var a=document.getElementById('budall'), n=document.getElementById('budnone'), l=document.getElementById('budlink');
  if(a) a.onclick=function(){ BUD.buddies.forEach(function(b){ if(!budSel[b.id]) budToggle(b.id,true); }); };
  if(n) n.onclick=function(){ BUD.buddies.forEach(function(b){ if(budSel[b.id]) budToggle(b.id,false); }); };
  if(l) l.onclick=function(){ try{ navigator.clipboard.writeText(location.href); l.textContent='Link copied'; setTimeout(function(){ l.textContent='Copy link'; },2000); }catch(e){} };
}
function budUrl(){ var w=Object.keys(budSel).filter(function(k){ return budSel[k]; });
  try{ history.replaceState(null,'','/replay?f='+BUD.flight.id+(w.length?'&with='+w.join(','):'')); }catch(e){} }
function budToggle(id,on){
  var b=null; BUD.buddies.forEach(function(x){ if(x.id===id) b=x; }); if(!b) return;
  if(!on){ budSel[id]=false; removePilot(id); budUrl(); budDraw(); return; }
  if(budSel[id]||budBusy[id]) return;
  budBusy[id]=true; budDraw();
  fetch('/api/arc/igc/'+id).then(function(r){ if(!r.ok) throw 0; return r.text(); }).then(function(t){
    budBusy[id]=false; budSel[id]=true; addPilot(t,b.name,id);
    // the glider as the pilot gave it on My flights (the IGC file keeps what was recorded)
    OTH.forEach(function(o){ if(o.f._key===id && b.glider) o.f.glider=b.glider; });
    budUrl(); budDraw();
  }).catch(function(){ budBusy[id]=false; budDraw(); document.getElementById('msg3d').textContent=b.name+': could not load the track'; });
}
(function(){
  var m=/[?&]f=([A-Za-z0-9]{6,16})/.exec(location.search); if(!m) return;
  var id=m[1], w=/[?&]with=([A-Za-z0-9,]+)/.exec(location.search), want=w?w[1].split(','):[];
  var msg=document.getElementById('msg'); msg.style.color='#5a6b7f'; msg.textContent='Loading the flight…';
  fetch('/api/arc/flight/'+id,{credentials:'same-origin'}).then(function(r){ return r.json(); }).then(function(j){
    if(j.error){ msg.style.color='#b00020'; msg.textContent=j.error; return; }
    BUD=j;
    return fetch('/api/arc/igc/'+id,{credentials:'same-origin'}).then(function(r){ return r.text(); }).then(function(t){
      msg.textContent=''; msg.style.color='';
      load(t,j.flight.name); if(!F) return; F._key=id;
      if(j.flight.glider){ F.glider=j.flight.glider;
        document.getElementById('name').textContent=(F.pilot||j.flight.name)+' · '+F.glider+' · '+new Date(F.pts[0].t).toUTCString().slice(0,16); }
      document.getElementById('bud').style.display='flex'; document.body.classList.add('hasbud'); budDraw();
      want.forEach(function(k){ budToggle(k,true); });
    });
  }).catch(function(){ msg.style.color='#b00020'; msg.textContent='Could not load the flight. Check your connection and reload.'; });
  // minimised: just "Air buddies ▸" (remembered in this browser)
  try{ if(localStorage.getItem('replayBudShut')==='1') document.getElementById('bud').classList.add('shut'); }catch(e){}
  document.getElementById('budx').onclick=function(){ var sh=document.getElementById('bud').classList.toggle('shut');
    try{ localStorage.setItem('replayBudShut',sh?'1':'0'); }catch(e){} };
  document.getElementById('clear').onclick=function(){ clearAll(); budSel={}; document.getElementById('bud').style.display='none'; document.body.classList.remove('hasbud'); BUD=null; try{ history.replaceState(null,'','/replay'); }catch(e){} };
})();
function readFile(file,add){ var r=new FileReader(); r.onload=function(){ if(add) addPilot(r.result,file.name); else load(r.result,file.name); }; r.readAsText(file); }
// several files at once: the first is the main flight, the others are added
function readFiles(list,addAll){ var fs=Array.prototype.slice.call(list); fs.forEach(function(f,i){ readFile(f, addAll || i>0); }); }
document.getElementById('file').onchange=function(e){ readFiles(e.target.files,false); };
document.getElementById('file3').onchange=function(e){ readFiles(e.target.files,!!F); e.target.value=''; };
['dragover','dragenter'].forEach(function(ev){ document.addEventListener(ev,function(e){ e.preventDefault(); }); });
document.addEventListener('drop',function(e){ e.preventDefault(); if(e.dataTransfer.files.length) readFiles(e.dataTransfer.files,!!F); });
document.getElementById('play').onclick=function(){ if(F) play(!playing); };
document.getElementById('spd').onchange=function(){ setSpeed(+this.value); };
document.getElementById('follow').onchange=function(e){ follow=e.target.checked; };
document.getElementById('pview').onchange=function(e){ setPilotView(e.target.checked); };
document.getElementById('thchk').checked=showTh;
document.getElementById('thchk').onchange=function(e){ setThermals(e.target.checked); };
document.getElementById('cloudsel').value=cloudMode;
document.getElementById('cloudsel').onchange=function(e){ setCloudMode(e.target.value); };
document.getElementById('tailchk').checked=showTail;
document.getElementById('tailchk').onchange=function(e){ setTail(e.target.checked); };
document.getElementById('trchk').checked=showTrig;
document.getElementById('trchk').onchange=function(e){ setTriggers(e.target.checked); };
document.getElementById('trhigh').checked=showHigh;
document.getElementById('trhigh').onchange=function(e){ setTrigHigh(e.target.checked); };
(function(){ var c=document.getElementById('g'), down=false;
  function at(e){ var r=c.getBoundingClientRect(), x=(e.touches?e.touches[0].clientX:e.clientX)-r.left; if(F) setTime(tAtX(x)); }
  c.addEventListener('mousedown',function(e){ down=dragging=true; at(e); });
  window.addEventListener('mousemove',function(e){ if(down) at(e); });
  window.addEventListener('mouseup',function(){ down=dragging=false; });
  c.addEventListener('touchstart',function(e){ dragging=true; at(e); e.preventDefault(); },{passive:false});
  c.addEventListener('touchend',function(){ dragging=false; });
  c.addEventListener('touchmove',function(e){ at(e); e.preventDefault(); },{passive:false});
})();
window.addEventListener('resize',drawGraph);
map.on('zoomend',function(){ if(is3d && overlay && deckData) overlay.setProps({layers:deckLayers()}); });
document.addEventListener('keydown',function(e){ if(e.code==='Space'&&F){ e.preventDefault(); play(!playing); } });
`;

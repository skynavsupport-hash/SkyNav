// Where forecast cumulus are drawn in 3D (replay page and the live pages). The forecast says how much cumulus there
// is in each grid cell and at what base, not where each cloud is. So instead of scattering them at random, each cloud
// goes over a likely trigger in its cell: ridge tops and spurs (higher than the ground around them) and slopes facing
// the sun at that hour; then it is carried downwind for the time the thermal takes to rise from the ground to the base
// (about 1.5 m/s, at most 15 min, as the app's thermal triggers). Positions are indicative, and the chip says so.
// Pilots never lower the base (a ceiling or the pilots' own choices can stop them below it): they can only raise it.
// Written without template literals (no backticks or dollar-braces): it is embedded in page templates.
export const CUSPOTS = String.raw`
// sun azimuth (degrees from north) and elevation at time t (ms) and place
function cuSun(t,lat,lon){
  var d=t/864e5-10957.5, g=(357.529+0.98560028*d)*Math.PI/180, q=280.459+0.98564736*d;
  var L=(q+1.915*Math.sin(g)+0.020*Math.sin(2*g))*Math.PI/180, e=(23.439-0.00000036*d)*Math.PI/180;
  var ra=Math.atan2(Math.cos(e)*Math.sin(L),Math.cos(L)), dec=Math.asin(Math.sin(e)*Math.sin(L));
  var gmst=(18.697374558+24.06570982441908*d)%24, ha=((gmst*15+lon)*Math.PI/180)-ra, la=lat*Math.PI/180;
  var el=Math.asin(Math.sin(la)*Math.sin(dec)+Math.cos(la)*Math.cos(dec)*Math.cos(ha));
  var az=Math.atan2(-Math.sin(ha),Math.tan(dec)*Math.cos(la)-Math.sin(la)*Math.cos(ha));
  return {az:(az*180/Math.PI+360)%360, el:el*180/Math.PI};
}
function cuRnd(s){ var x=Math.sin(s*12.9898)*43758.5453; return x-Math.floor(x); }
function cuElev(lon,lat){ try{ var e=map.queryTerrainElevation([lon,lat]); return (e===null||e===undefined||!isFinite(e))?null:e; }catch(x){ return null; } }
// n trigger spots in the cell centred on lat/lon (cell size dLat × dLon degrees), best first, spread apart.
// Falls back to random spots where the terrain isn't loaded yet. Same answer every time for the same seed.
function cuSpots(lat,lon,dLat,dLon,n,seed,t){
  if(n<=0) return [];
  var sun=cuSun(t,lat,lon), sa=sun.az*Math.PI/180, sunW=sun.el>8?1:0.3, K=7, cand=[];
  var mLat=1/111195, mLon=1/(111195*Math.cos(lat*Math.PI/180)), r=350;
  for(var i=0;i<K;i++) for(var j=0;j<K;j++){
    var s=seed*131+i*K+j, la=lat-dLat/2+dLat*(i+0.2+0.6*cuRnd(s))/K, lo=lon-dLon/2+dLon*(j+0.2+0.6*cuRnd(s+7))/K;
    var e=cuElev(lo,la), sc=cuRnd(s+3)*0.5;
    if(e!==null){
      var eN=cuElev(lo,la+r*mLat), eS=cuElev(lo,la-r*mLat), eE=cuElev(lo+r*mLon,la), eW=cuElev(lo-r*mLon,la);
      if(eN!==null&&eS!==null&&eE!==null&&eW!==null){
        var relief=e-(eN+eS+eE+eW)/4;                       // ridge or spur: higher than around it
        var gx=(eE-eW)/(2*r), gy=(eN-eS)/(2*r), slope=Math.sqrt(gx*gx+gy*gy);
        var face=slope>0.03?(-gx*Math.sin(sa)-gy*Math.cos(sa))/slope:0;   // 1 = the slope faces the sun
        sc+=Math.max(-1,Math.min(3,relief/40))+2*sunW*face*Math.min(1,slope/0.25)+Math.min(1,slope*3);
      }
    }
    cand.push({lat:la, lon:lo, e:e, sc:sc});
  }
  cand.sort(function(a,b){ return b.sc-a.sc; });
  var out=[], gap=Math.min(dLat,dLon)/(Math.sqrt(n)+1.5);
  cand.forEach(function(c){ if(out.length>=n) return;
    if(out.every(function(o){ return Math.abs(o.lat-c.lat)>gap||Math.abs(o.lon-c.lon)>gap; })) out.push(c); });
  for(var k=0;out.length<n&&k<cand.length;k++) if(out.indexOf(cand[k])<0) out.push(cand[k]);
  return out;
}
// carried downwind while the thermal rises from the trigger to the base. w = {e,n} wind in m/s (or null)
function cuDrift(c,base,ground,w){
  if(!w) return [c.lon,c.lat];
  var tr=Math.min(900,Math.max(0,base-(c.e!=null?c.e:ground))/1.5);
  return [c.lon+w.e*tr/(111195*Math.cos(c.lat*Math.PI/180)), c.lat+w.n*tr/111195];
}
// the small chip at the bottom left of the 3D map: what the clouds are based on
function cuChip(text){
  var m=(typeof map!=='undefined')?map:null; if(!m) return; var box=m.getContainer(), d=document.getElementById('cuchip');
  if(!d){ d=document.createElement('div'); d.id='cuchip';
    d.style.cssText='position:absolute;left:10px;bottom:34px;z-index:5;max-width:min(330px,70%);padding:4px 9px;border-radius:8px;'+
      'background:rgba(255,255,255,0.82);color:#142235;font:12px/1.35 system-ui,sans-serif;box-shadow:0 1px 4px rgba(0,0,0,.2);pointer-events:auto;cursor:help';
    d.title='From the forecast (Open-Meteo): cloud base from the temperature and dew point near the ground, thermal top from the boundary layer. '+
      'Cumulus when thermals reach the base. Pilots in the air can only raise the base (a ceiling may stop them below it). '+
      'Each cloud is drawn over a likely trigger (ridge tops, sunny slopes), drifted downwind: positions are indicative, not observed.';
    box.appendChild(d);
    setInterval(function(){ var on3=false; try{ on3=!!m.getTerrain(); }catch(x){} if(!on3) d.style.display='none'; },1000); }
  var on=false; try{ on=!!m.getTerrain(); }catch(x){}
  d.textContent=text||''; d.style.display=(text&&on)?'block':'none';
}
// one line for the chip from the grid cells: {cu, b (base), top (thermal top)}; pilots = how many raised the base
function cuSummary(cells,raised){
  if(!cells.length) return '';
  var med=function(a){ a=a.slice().sort(function(x,y){ return x-y; }); return a[Math.floor(a.length/2)]; };
  var cu=cells.filter(function(c){ return c.cu; }), r100=function(x){ return Math.round(x/50)*50; };
  if(cu.length) return '☁ Cumulus, base ~'+r100(med(cu.map(function(c){ return c.b; })))+' m'+(raised?' (raised to where pilots climbed)':' (forecast)')+
    (cu.length<cells.length?' · blue in parts':'')+' · positions indicative';
  var tops=cells.filter(function(c){ return c.top!=null; }).map(function(c){ return c.top; });
  return '☀ Blue day (forecast)'+(tops.length?': thermals top ~'+r100(med(tops))+' m, below the cloud base':'')+' · no cumulus drawn';
}
`;

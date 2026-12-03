// The 3D paraglider (a wing with lines and a pilot) and the 3D track tube, shared by the replay page and the live pages' pilot view.
// meshOf/Mb build deck.gl SimpleMeshLayer meshes (metres; x = forward/east, y = north/left, z = up).
// Written without template literals because it is embedded in page templates in index.js.
export const GLIDER3D = String.raw`
function meshOf(P,C){
  var pos=new Float32Array(P), nor=new Float32Array(P.length), col=new Float32Array(C);
  for(var i=0;i<P.length;i+=9){
    var ux=P[i+3]-P[i],uy=P[i+4]-P[i+1],uz=P[i+5]-P[i+2],vx=P[i+6]-P[i],vy=P[i+7]-P[i+1],vz=P[i+8]-P[i+2];
    var nx=uy*vz-uz*vy, ny=uz*vx-ux*vz, nz=ux*vy-uy*vx, l=Math.hypot(nx,ny,nz)||1;
    for(var k=0;k<3;k++){ nor[i+3*k]=nx/l; nor[i+3*k+1]=ny/l; nor[i+3*k+2]=nz/l; }
  }
  return {attributes:{positions:{value:pos,size:3},normals:{value:nor,size:3},colors:{value:col,size:3}}};
}
function Mb(){ var P=[],C=[]; return {P:P,C:C,
  tri:function(a,b,c,col){ P.push(a[0],a[1],a[2],b[0],b[1],b[2],c[0],c[1],c[2]); C.push(col,col,col,col,col,col,col,col,col); },
  quad:function(a,b,c,d,col){ this.tri(a,b,c,col); this.tri(a,c,d,col); }}; }
var GLIDER=null;
function gliderMesh(){
  if(GLIDER) return GLIDER;
  var m=Mb(), N=14, R=7.5, A=50*Math.PI/180, top=[], bot=[], i;
  // model faces +x, wing span along y, about 7 m above the pilot, tips curving down
  for(i=0;i<=N;i++){
    var a=-A+2*A*i/N, u=a/A, y=R*Math.sin(a), z=7.5-R*(1-Math.cos(a)), hc=1.35*(1-0.45*u*u), sw=-0.7*u*u, t=0.32*(1-0.5*u*u);
    var ny=Math.sin(a)*t, nz=Math.cos(a)*t;
    bot.push([[sw+hc,y,z],[sw-hc,y,z]]); top.push([[sw+hc,y+ny*0.3,z+nz*0.3],[sw+0.35*hc,y+ny,z+nz],[sw-hc,y,z]]);
  }
  for(i=0;i<N;i++){
    var b0=bot[i], b1=bot[i+1], t0=top[i], t1=top[i+1];
    m.quad(b0[0],b1[0],b1[1],b0[1],0.75);
    m.quad(t0[0],t0[1],t1[1],t1[0],1); m.quad(t0[1],t0[2],t1[2],t1[1],1);
    m.quad(b0[0],t0[0],t1[0],b1[0],0.9);
  }
  [3,5,9,11].forEach(function(i){ var w=bot[i], mx=(w[0][0]+w[1][0])/2;
    m.tri([0,0,0.4],[mx+0.12,w[0][1],w[0][2]],[mx-0.12,w[0][1],w[0][2]],0.25); m.tri([0,0,0.4],[mx-0.12,w[0][1],w[0][2]],[mx+0.12,w[0][1],w[0][2]],0.25); });
  var v=[[-0.5,-0.3,-0.4],[0.4,-0.3,-0.4],[0.4,0.3,-0.4],[-0.5,0.3,-0.4],[-0.5,-0.3,0.45],[0.4,-0.3,0.45],[0.4,0.3,0.45],[-0.5,0.3,0.45]];
  [[0,3,2,1],[4,5,6,7],[0,1,5,4],[1,2,6,5],[2,3,7,6],[3,0,4,7]].forEach(function(f){ m.quad(v[f[0]],v[f[1]],v[f[2]],v[f[3]],0.3); });
  GLIDER=meshOf(m.P,m.C); return GLIDER;
}
// the track as a solid tube: one 8-sided prism per segment, length 1 along x, diameter 1
var TUBE=null;
function tubeMesh(){
  if(TUBE) return TUBE;
  var m=Mb(), n=8;
  for(var i=0;i<n;i++){ var a0=2*Math.PI*i/n, a1=2*Math.PI*(i+1)/n, y0=0.5*Math.cos(a0), z0=0.5*Math.sin(a0), y1=0.5*Math.cos(a1), z1=0.5*Math.sin(a1);
    m.quad([-0.5,y0,z0],[0.5,y0,z0],[0.5,y1,z1],[-0.5,y1,z1],1); }
  TUBE=meshOf(m.P,m.C); return TUBE;
}
function tubeSeg(a,b,ha,hb,extra){
  var cl=Math.cos(a.lat*Math.PI/180), dx=(b.lon-a.lon)*111320*cl, dy=(b.lat-a.lat)*111320, dz=hb-ha, hz=Math.hypot(dx,dy);
  var o={mid:[(a.lon+b.lon)/2,(a.lat+b.lat)/2,(ha+hb)/2], len:Math.hypot(hz,dz), yaw:Math.atan2(dy,dx)*180/Math.PI, pitch:Math.atan2(dz,hz)*180/Math.PI};
  for(var k in extra) o[k]=extra[k]; return o;
}
var PSIGN=-1;   // deck.gl pitch turns the nose down for positive values
function tubeLayer(D,id,data,w,opacity,through){
  return new D.SimpleMeshLayer({id:id,parameters:through?{depthCompare:'always',depthWriteEnabled:false}:{},data:data,mesh:tubeMesh(),getPosition:function(d){return d.mid;},getColor:function(d){return d.color;},
    getOrientation:function(d){return [PSIGN*d.pitch,d.yaw,0];},getScale:function(d){return [d.len+0.6*w,w,w];},
    updateTriggers:{getScale:w},opacity:opacity||1,material:{ambient:0.5,diffuse:0.65,shininess:24,specularColor:[50,50,50]}});
}
// climb colours of the track (m/s): blue sink … green 0 … red strong climb
var LIFT=[[-3,'#1E50FF'],[-1.5,'#2EB4FF'],[0,'#2FCB5C'],[1,'#FFE135'],[2,'#FF9A1F'],[3.5,'#E8231A']];
function liftCol(v){
  if(v<=LIFT[0][0]) return LIFT[0][1];
  for(var i=1;i<LIFT.length;i++) if(v<=LIFT[i][0]){
    var f=(v-LIFT[i-1][0])/(LIFT[i][0]-LIFT[i-1][0]); return mix(LIFT[i-1][1],LIFT[i][1],f);
  }
  return LIFT[LIFT.length-1][1];
}
function mix(a,b,f){
  var x=parseInt(a.slice(1),16), y=parseInt(b.slice(1),16);
  var r=Math.round(((x>>16)&255)*(1-f)+((y>>16)&255)*f), g=Math.round(((x>>8)&255)*(1-f)+((y>>8)&255)*f), bb=Math.round((x&255)*(1-f)+(y&255)*f);
  return 'rgb('+r+','+g+','+bb+')';
}
`;

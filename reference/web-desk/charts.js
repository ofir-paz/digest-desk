(function(){
var NS='http://www.w3.org/2000/svg';
function el(tag,attrs,parent){var e=document.createElementNS(NS,tag);for(var k in attrs)e.setAttribute(k,attrs[k]);if(parent)parent.appendChild(e);return e;}
function niceTicks(lo,hi,n){var span=hi-lo,step=Math.pow(10,Math.floor(Math.log10(span/n))),err=n/span*step;if(err<=.15)step*=10;else if(err<=.35)step*=5;else if(err<=.75)step*=2;var t=[],v=Math.ceil(lo/step)*step;for(;v<=hi+1e-9;v+=step)t.push(+v.toFixed(10));return t;}
function fmt(v){var a=Math.abs(v);if(a===0)return'0';if(a>=100)return v.toFixed(0);if(a>=10)return v.toFixed(1).replace(/\.0$/,'');if(a>=1)return v.toFixed(2).replace(/0$/,'').replace(/\.0$/,'');return v.toFixed(3).replace(/0+$/,'');}
// opts: {series:[{name,color,pts:[[x,y]...],label}], xLabel, yLabel, xTicks?, yMin?, yMax?, xLog?, markers?}
window.digestLineChart=function(holder,opts){
  holder.innerHTML='';
  var W=440,H=270,m={l:40,r:84,t:12,b:38},iw=W-m.l-m.r,ih=H-m.t-m.b;
  var svg=el('svg',{viewBox:'0 0 '+W+' '+H,role:'img','aria-label':opts.aria||''},holder);
  var xs=[],ys=[];opts.series.forEach(function(s){s.pts.forEach(function(p){xs.push(p[0]);ys.push(p[1]);});});
  var xLo=opts.xMin!=null?opts.xMin:Math.min.apply(null,xs),xHi=opts.xMax!=null?opts.xMax:Math.max.apply(null,xs);
  var yLo=opts.yMin!=null?opts.yMin:Math.min.apply(null,ys),yHi=opts.yMax!=null?opts.yMax:Math.max.apply(null,ys);
  var lx=opts.xLog?function(v){return Math.log10(v);}:function(v){return v;};
  var X=function(v){return m.l+(lx(v)-lx(xLo))/(lx(xHi)-lx(xLo))*iw;},Y=function(v){return m.t+ih-(v-yLo)/(yHi-yLo)*ih;};
  var ax=el('g',{'class':'ax'},svg);
  var yt=niceTicks(yLo,yHi,4);yt.forEach(function(v){var y=Y(v);el('line',{x1:m.l,x2:m.l+iw,y1:y,y2:y},ax);var t=el('text',{x:m.l-6,y:y+3.5,'text-anchor':'end'},ax);t.textContent=fmt(v);});
  var xt=opts.xTicks||niceTicks(xLo,xHi,5);xt.forEach(function(v){var x=X(v);var t=el('text',{x:x,y:m.t+ih+16,'text-anchor':'middle'},ax);t.textContent=fmt(v);});
  el('line',{'class':'base',x1:m.l,x2:m.l+iw,y1:m.t+ih,y2:m.t+ih},ax);
  var xl=el('text',{x:m.l+iw/2,y:H-4,'text-anchor':'middle'},ax);xl.textContent=opts.xLabel;
  var yl=el('text',{x:11,y:m.t+ih/2,'text-anchor':'middle',transform:'rotate(-90 12 '+(m.t+ih/2)+')'},ax);yl.textContent=opts.yLabel;
  var labs=[];
  opts.series.forEach(function(s){
    var d=s.pts.map(function(p,i){return(i?'L':'M')+X(p[0]).toFixed(1)+' '+Y(p[1]).toFixed(1);}).join('');
    el('path',{d:d,fill:'none',stroke:s.color,'stroke-width':2,'stroke-linejoin':'round','stroke-linecap':'round','stroke-dasharray':s.dash||''},svg);
    if(opts.markers)s.pts.forEach(function(p){el('circle',{cx:X(p[0]),cy:Y(p[1]),r:4.5,fill:s.color,stroke:'var(--surface)','stroke-width':2},svg);});
    var last=s.pts[s.pts.length-1];labs.push({y:Y(last[1]),x:X(last[0]),s:s});
  });
  labs.sort(function(a,b){return a.y-b.y;});for(var i=1;i<labs.length;i++)if(labs[i].y-labs[i-1].y<14)labs[i].y=labs[i-1].y+14;
  labs.forEach(function(L){var t=el('text',{'class':'lab',x:L.x+8,y:L.y+4,fill:'var(--ink)'},svg);t.textContent=L.s.label||L.s.name;el('rect',{x:L.x+2,y:L.y-1,width:4,height:2,rx:1,fill:L.s.color},svg);});
  // hover crosshair
  var cross=el('line',{y1:m.t,y2:m.t+ih,stroke:'var(--muted)','stroke-width':1,'stroke-dasharray':'3 3',visibility:'hidden'},svg);
  var dots=opts.series.map(function(s){return el('circle',{r:4,fill:s.color,stroke:'var(--surface)','stroke-width':2,visibility:'hidden'},svg);});
  var tip=document.createElement('div');tip.className='tip';tip.hidden=true;holder.appendChild(tip);
  var hit=el('rect',{x:m.l,y:m.t,width:iw,height:ih,fill:'transparent'},svg);
  function move(ev){var r=svg.getBoundingClientRect(),sx=(ev.clientX-r.left)/r.width*W;if(sx<m.l||sx>m.l+iw){hide();return;}
    var xv=opts.xLog?Math.pow(10,lx(xLo)+(sx-m.l)/iw*(lx(xHi)-lx(xLo))):xLo+(sx-m.l)/iw*(xHi-xLo);
    cross.setAttribute('x1',sx);cross.setAttribute('x2',sx);cross.setAttribute('visibility','visible');
    var html='<div style="color:var(--muted);margin-bottom:3px">'+opts.xLabel+' = '+fmt(xv)+'</div>';
    opts.series.forEach(function(s,i){var best=s.pts[0];s.pts.forEach(function(p){if(Math.abs(p[0]-xv)<Math.abs(best[0]-xv))best=p;});
      dots[i].setAttribute('cx',X(best[0]));dots[i].setAttribute('cy',Y(best[1]));dots[i].setAttribute('visibility','visible');
      html+='<div><span class="sw" style="background:'+s.color+'"></span>'+(s.label||s.name)+': <b>'+fmt(best[1])+'</b></div>';});
    tip.innerHTML=html;tip.hidden=false;var px=(sx/W)*r.width,hw=holder.clientWidth;tip.style.left=Math.min(px+12,hw-tip.offsetWidth-4)+'px';tip.style.top='8px';}
  function hide(){cross.setAttribute('visibility','hidden');dots.forEach(function(d){d.setAttribute('visibility','hidden');});tip.hidden=true;}
  hit.addEventListener('pointermove',move);hit.addEventListener('pointerleave',hide);hit.addEventListener('pointerdown',move);
};
window.digestErf=function(x){var s=x<0?-1:1;x=Math.abs(x);var t=1/(1+0.3275911*x),y=1-(((((1.061405429*t-1.453152027)*t)+1.421413741)*t-0.284496736)*t+0.254829592)*t*Math.exp(-x*x);return s*y;};
window.digestSup=function(n){var m={'-':'⁻','0':'⁰','1':'¹','2':'²','3':'³','4':'⁴','5':'⁵','6':'⁶','7':'⁷','8':'⁸','9':'⁹','.':'·'};return String(n).split('').map(function(ch){return m[ch]||ch;}).join('');};
window.digestSeg=function(group,cb){var bs=group.querySelectorAll('button');bs.forEach(function(b){b.addEventListener('click',function(){bs.forEach(function(o){o.setAttribute('aria-pressed',o===b?'true':'false');});cb(b.getAttribute('data-v'));});});};
})();

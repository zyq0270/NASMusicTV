(() => {
  'use strict';
  TrailNature.forestSound=function(ctx,mixer){
    const {T,world,settings:v,camera}=ctx,{direction,loop,voice}=mixer;
    const r=Gorge.random(2401,world.route.seed);
    const windL=loop('breeze','lowpass',560,.45,.72,-.72);
    const windR=loop('breeze','lowpass',620,.45,.91,.72);
    const rustle=loop('breeze','bandpass',2500,.61,1.06);
    const bank=loop('brook','bandpass',1460,.68,.82);
    const bubbles=loop('brook','bandpass',3500,1.2,1.11);
    const rumble=loop('falls','lowpass',490,.65,.64);
    const foam=loop('falls','bandpass',1850,.54,.93);
    let rainLeft,rainRight;
    const origin=new T.Vector3(),toward=new T.Vector3();
    let nextBird=1.8,nextBug=.91,nextBubble=.43;
    function stream(areas,t){
      let closest=null,fall=null,min=25*25,nearFall=35*35;
      for(const area of areas){
        for(const point of area.creek){
          const d=point.distanceToSquared(camera.position);
          if(d<min){min=d;closest=point;}
        }
        if(area.fall){
          const d=area.fall.distanceToSquared(camera.position);
          if(d<nearFall){nearFall=d;fall=area.fall;}
        }
      }
      if(closest&&v.brook){
        const {pan,gain}=direction(closest,23);
        bank(.124*gain,pan,1260+160*Math.sin(.94*t));
        bubbles((.027+.009*Math.sin(2.27*t))*gain,.8*pan,3270+340*Math.sin(1.73*t));
        if(t>nextBubble){
          nextBubble=t+.19+r()*.85;
          const f=560+r()*780;
          voice('brook',pan*.85+.13*(r()-.5),0,.009,.065+r()*.065,.008*gain,f,1.27*f);
        }
      }else{bank(0);bubbles(0);}
      if(fall&&v.falls){
        const {pan,gain}=direction(fall,32);
        rumble(.35*gain,pan,460+45*Math.sin(t*.91));
        foam(.15*gain,pan*.91,1660+121*Math.sin(t*1.14));
      }else{rumble(0);foam(0);}
    }
    function perch(p,height){
      const angle=r()*Math.PI*2,dist=5+r()*10;
      origin.set(p.x+dist*Math.cos(angle),p.y+height,p.z+dist*Math.sin(angle));
      return direction(origin,26);
    }
    function update(areas,t,p){
      const shelter=1-.58*Math.max(p.slot||0,p.overhang||0,.63*p.highland);
      const gust=.63+.17*Math.sin(t*.67-p.x*.19)+.12*Math.cos(t*1.47+p.z*.24)+.08*Math.sin(.27*t);
      const windLevel=gust*shelter*ctx.weather.wind;
      const rain=ctx.weather.rain*(.33+.67*ctx.weather.exposure);
      if(rain>.001&&v.rain&&!rainLeft){
        rainLeft=loop('rain','bandpass',2480,.52,.83,-.71);
        rainRight=loop('rain','bandpass',3070,.63,1.08,.71);
      }
      if(rainLeft){
        rainLeft(.052*rain*(.88+.12*Math.sin(t*.61)));
        rainRight(.047*rain*(.89+.11*Math.cos(t*.74)));
      }
      windL(.142*windLevel,undefined,310+430*gust);
      windR(.124*windLevel,undefined,387+321*gust);
      toward.set(.91,0,-.41);
      rustle(.022*windLevel**2,toward.dot(ctx.right)*.62,1580+1400*gust);
      stream(areas,t);
      if(t>nextBird&&v.birds){
        nextBird=t+4.5+r()*10;
        const {pan,gain}=perch(p,5+r()*6),base=1620+1050*r(),n=2+Math.floor(3*r());
        const strength=.051*gain*shelter*(1-.72*rain);
        for(let j=0;j<n;j++){
          const f=base*(1+.17*Math.sin(1.86*j)),when=j*.21;
          voice('birds',pan,when,.018,.123,strength,f,f*1.35);
          voice('birds',pan,when+.071,.012,.117,strength*.65,f*1.35,f*.89);
          voice('birds',pan,when,.013,.093,strength*.085,f*2,f*2.58);
        }
      }
      if(t>nextBug&&v.crickets){
        nextBug=t+1.7+r()*4.3;
        const {pan,gain}=perch(p,.48),f=3980+r()*880;
        for(let j=0;j<7;j++){
          const when=.055*j+(j>=4?.16:0);
          voice('crickets',pan,when,.009,.061,.017*gain*shelter,f,f*1.028);
        }
      }
    }
    function drop(pos,wet){
      const {pan,gain:distanceGain}=direction(pos,10),f=wet?650+r()*570:1380+r()*700;
      const gain=distanceGain*ctx.weather.drip;
      voice('drips',pan,0,.002,.062,.05*gain,2780,null,1.1);
      voice('drips',pan,.003,.003,wet?.14:.068,(wet?.033:.012)*gain,f,f*1.53);
    }
    return {update,drop};
  };
})();

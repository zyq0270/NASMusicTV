(() => {
  'use strict';
  const {noise,smooth,mix,vertex,quad}=Gorge;

  // Cross-sections of the three projecting lips, from the source to the pool.
  // The curtain generator uses these same edges as its launch and impact lines.
  const depths=[8.62,7.68,6.76,5.62];
  function lip(fall,k,x){
    return depths[k]+.11*Math.sin(x*3.8+k+fall.station)+.095*Math.sin(x*7.2-k*1.3);
  }

  // Sweep both banks in trail coordinates. On consecutive reaches the profile
  // depends only on the shared station, so the walls meet even on a steep climb.
  function* ravine(b,route,sec,seed,ferns){
    const fall=sec.sideFall,steps=route.length*4;
    for(const side of [-sec.left,sec.left]){
      const outer=side===sec.left;
      let previous;
      for(let j=0;j<=steps;j++){
        if(j%16===0)yield;
        const s=sec.i*route.length+j*.25,p=route.sample(s);
        const mass=noise(s*.18,side,seed+503),seam=noise(s*.82,side,seed+37);
        const x=fall?s-fall.station:0;
        const channel=outer&&fall?1-smooth(fall.width*.52,fall.width*.83,Math.abs(x)):0;
        const near=1.37+.54*mass+.16*Math.sin(.85*s);
        const face=6.58+.92*mass+.29*Math.sin(.52*s);
        const height=outer?mix(7.4+4.5*mass,fall?.height||0,channel):3.4+2.6*mass+2.5*p.cliff;
        const base=outer?p.wetY:p.y;
        const strength=p.highland*(outer?1:1-.88*p.chasm);
        const row=[];
        function point(d,h,shade,plant=false){
          const strata=noise(s*.55+.26*h,h*.74,seed+242);
          const chip=noise(s*2.3,h*2.1+side,seed+635);
          const split=1-smooth(.02,.12,Math.abs(strata-.52));
          const rough=(.68*(strata-.5)+.29*(chip-.5)+.15*split)*(1-channel);
          const width=side*Math.max(p.width+.23,d+rough);
          const y=base+mix(-2.1,h+.35*rough,strength);
          const q=route.at(p,width);
          const tint=shade*(.72+.27*seam+.23*chip-.22*split)*(1-.20*channel);
          const moss=smooth(.27,.72,strata+.23*seam)*(1-.86*channel);
          row.push(vertex(b,[q.x,y,q.z],[s*.5,y*.46],[tint*(1-.34*moss),tint*(1+.16*moss),tint*(1-.42*moss)]));
          if(plant&&j<steps&&strength>.73&&channel<.08&&Gorge.hash(j,row.length,seed+sec.i+side)<.17)
            ferns.push({s,d:width,y:y-.04,side});
        }
        if(outer){
          // Break the horizontal bands between falls into offset, tilted strata.
          const levels=[1,.64+.14*(seam-.5),.32+.16*(noise(s*.35,side,seed+314)-.5),0];
          if(channel)for(let i=1;i<3;i++)levels[i]=mix(levels[i],fall.levels[i],channel);
          point(face+.24,-1.8,.46);
          point(face-.19,.17,.61);
          for(let k=2;k>=0;k--){
            const spur=.91*(noise(s*.32,k+side,seed+51)-.5);
            const edge=mix(face+.46*(2-k)+spur,fall?lip(fall,k,x):0,channel);
            const top=height*levels[k],bottom=height*levels[k+1];
            point(edge+.34,bottom+.18,.53);
            point(edge+.12,mix(bottom,top,.58),.81);
            point(edge-.06,top-.29,.90);
            point(edge,top-.075,.98,true);
          }
          point(mix(face+3.12,fall?lip(fall,0,x)+1.12:0,channel),height+.28,.83,true);
          point(face+4.56,height+1.1,.91);
          point(face+6.18,height*.67,.78);
          point(face+7.6,-1.2,.55);
          point(face+8.3,-2,.46);
        }else{
          // An uneven cut bank, close enough for fronds to hang over the steps.
          const setback=2.95*p.chasm+.76*p.ridge;
          const foot=near+setback;
          point(foot+.62,-2.4,.52);
          point(foot+.04,.18,.75);
          point(foot-.10,.75,.92,true);
          point(foot+.34,1.04,.62);
          point(foot+.22,height*.38,.77,true);
          point(foot-.13,height*.62,.81);
          point(foot+.26,height*.69,.91,true);
          point(foot+.78,height*.73,.65);
          point(foot+.59,height*.91,.80);
          point(foot+1.16,height,.92,true);
          point(foot+2.33,height*.91,.80);
          point(foot+3.68,height*.49,.70);
          point(foot+4.63,-1.6,.56);
        }
        if(previous)for(let k=1;k<row.length;k++)quad(b,previous[k-1],row[k-1],row[k],previous[k],side>0);
        previous=row;
      }
    }
  }
  Object.assign(Gorge,{ravine,fallLip:lip});
})();

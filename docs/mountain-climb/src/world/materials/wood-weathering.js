(() => {
  const {hash, mix, smooth, clamp} = Gorge;
  const tau = Math.PI * 2;
  const centered = x => x - Math.round(x);

  // Periodic value noise. Independent repeat counts across/along the trunk keep fibres longitudinal.
  function noiseGrid(cols, rows, seed) {
    const grid = Float32Array.from({length:cols*rows}, (_, i) => hash(i, 0, seed));
    return (u,v) => {
      const x=(u-Math.floor(u))*cols, y=(v-Math.floor(v))*rows;
      const ix=Math.floor(x), iy=Math.floor(y), jx=(ix+1)%cols, jy=(iy+1)%rows;
      const a=smooth(0,1,x-ix), b=smooth(0,1,y-iy);
      return mix(mix(grid[iy*cols+ix],grid[iy*cols+jx],a),mix(grid[jy*cols+ix],grid[jy*cols+jx],a),b);
    };
  }

  // Finite splits taper at both ends. Rasterising them once avoids a crack search per texel.
  function splitMask(size) {
    const mask=new Float32Array(size*size), r=Gorge.random(31,5273);
    for(let j=0;j<29;j++){
      const x0=r(), y0=r(), length=.045+.39*r(), phase=r()*tau;
      const radius=.43+1.15*r(), drift=(r()-.5)*.027, count=Math.ceil(length*size);
      for(let i=0;i<count;i++){
        const t=(i+.5)/count, taper=Math.sin(Math.PI*t);
        const y=(Math.floor(y0*size)+i)%size;
        const x=size*(x0+t*drift+.0018*Math.sin(10*t+phase)+.0009*Math.sin(29*t+phase));
        for(let dx=-2;dx<=2;dx++){
          const px=Math.floor(x)+dx, k=y*size+(px+size)%size;
          const coverage=clamp(taper*radius+.5-Math.abs(px+.5-x));
          mask[k]=Math.max(mask[k],coverage);
        }
      }
    }
    return mask;
  }

  Gorge.weatheredWoodPixels = function(size) {
    const width=size*2, count=width*size;
    const color=new Uint8Array(count*4), roughness=new Uint8Array(count*4), height=new Float32Array(count);
    const warp=noiseGrid(9,5,541), broad=noiseGrid(6,4,311), stain=noiseGrid(17,10,745);
    const growth=noiseGrid(43,5,81), fibres=noiseGrid(173,21,118), pores=noiseGrid(239,65,921);
    const checks=splitMask(size);
    const knots=[[.17,.38,.043,.029],[.49,.76,.071,.035],[.72,.29,.034,.017],[.92,.58,.037,.031]];
    const rayAngles=[-.84,1.44,2.98];
    const rayLengths=[.23,.31,.27];
    for(let y=0;y<size;y++)for(let x=0;x<width;x++){
      const cap=x>=size, localX=x%size, u=(localX+.5)/size, v=(y+.5)/size;
      const patches=broad(u,v), weather=stain(u,v), grit=hash(localX,y,919)-.5;
      let grain, relief, crack, heart=0;
      if(!cap){
        let g=u+.039*(warp(u,v)-.5)+.011*(weather-.5);
        for(const [kx,ky,rx,ry] of knots){
          const dx=centered(u-kx)/rx, dy=centered(v-ky)/ry;
          const d=dx*dx+dy*dy;
          if(d>8)continue;
          g+=rx*.76*dx*Math.exp(-d*.61);
          heart+=Math.exp(-d*3.3)*(.7+.3*Math.cos(19*Math.sqrt(d)));
        }
        const latewood=smooth(.62,.89,growth(g,v)), strand=fibres(g,v)-.5, pit=smooth(.70,.91,pores(g,v));
        crack=checks[y*size+localX];
        grain=25*strand-24*latewood-13*pit+7*(weather-.5);
        relief=.00061*strand-.00064*latewood-.00032*pit;
      }else{
        const dx=u-.46,dy=v-.52,a=Math.atan2(dy,dx),d=Math.hypot(dx,dy);
        const radius=d*(1+.047*Math.sin(3*a)+.023*Math.cos(5*a))+.012*(weather-.5);
        const ring=smooth(.59,.97,.5+.5*Math.cos(tau*(22*radius+.18*Math.sin(23*radius))));
        const pits=smooth(.71,.92,pores(u,v));
        crack=0;
        for(let j=0;j<rayAngles.length;j++){
          const angle=a-rayAngles[j]-.075*Math.sin(14*d+j);
          const signed=centered(angle/tau)*tau;
          crack=Math.max(crack,(1-smooth(.0009,.004,Math.abs(signed)*d))*smooth(rayLengths[j],rayLengths[j]+.07,d));
        }
        grain=6-23*ring-10*pits+6*(weather-.5);
        relief=-.00053*ring-.00025*pits;
      }
      const silver=smooth(.32,.77,.66*patches+.34*weather);
      const wet=smooth(.49,.74,.52*(1-patches)+.48*weather);
      const abrasion=cap?0:silver*(1-wet);
      const light=grain*(1-.23*abrasion)+11*grit-41*crack-34*heart;
      const i=y*width+x,k=i*4;
      color[k]=clamp(mix(121,159,silver)-38*wet+light,0,255);
      color[k+1]=clamp(mix(99,153,silver)-36*wet+light,0,255);
      color[k+2]=clamp(mix(77,140,silver)-34*wet+light,0,255);
      color[k+3]=255;
      height[i]=relief*(1-.38*abrasion)-.0021*crack-.0009*heart+.00012*grit;
      roughness.fill(255*clamp(.85+.07*silver-.26*wet-.12*abrasion+.08*crack+.04*grit),k,k+3);
      roughness[k+3]=255;
    }
    // Differentiate each chart separately. The cap has no relation to the last fibre of the side chart.
    const normal=new Uint8Array(count*4), heightPixels=new Uint8Array(count*4);
    for(let y=0;y<size;y++)for(let x=0;x<width;x++){
      const local=x%size, start=x-local, cap=start>0;
      const left=cap?Math.max(0,local-1):(local+size-1)%size;
      const right=cap?Math.min(size-1,local+1):(local+1)%size;
      const prev=cap?Math.max(0,y-1):(y+size-1)%size;
      const next=cap?Math.min(size-1,y+1):(y+1)%size;
      const nx=(height[y*width+start+left]-height[y*width+start+right])*size/(cap ? .58 : 1.30);
      const ny=(height[prev*width+x]-height[next*width+x])*size/(cap ? .58 : 3.8);
      const pixel=y*width+x, scale=127.5/Math.hypot(nx,ny,1), i=pixel*4;
      normal[i]=Math.round(127.5+nx*scale);
      normal[i+1]=Math.round(127.5+ny*scale);
      normal[i+2]=Math.round(127.5+scale);
      normal[i+3]=255;
      const shade=Math.round(255*clamp(.85+200*height[pixel]));
      heightPixels.fill(shade,i,i+3);
      heightPixels[i+3]=255;
    }
    return {color,normal,roughness,height:heightPixels};
  };
})();

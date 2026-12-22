(() => {
  'use strict';
  // One turn around the tube, repeated along its length. All helix frequencies
  // are integral so both the main twists and fine fibres meet across the seam.
  Gorge.braidedRope=function(T,canopy){
    const width=128,height=256,count=width*height,tau=2*Math.PI;
    const relief=new Float32Array(count);
    const color=new Uint8Array(4*count),normal=new Uint8Array(4*count),rough=new Uint8Array(4*count);
    for(let y=0;y<height;y++)for(let x=0;x<width;x++){
      const u=tau*x/width,v=tau*y/height,k=y*width+x;
      const twist=3*u-12*v+.07*Math.sin(u+4*v);
      const strand=(.5+.5*Math.cos(twist))**.36;
      const fibre=Math.cos(31*u-82*v+.81*Math.sin(twist)+.2*Math.cos(5*u+v));
      const wear=.5+.27*Math.cos(2*u+v)+.23*Math.sin(5*u-7*v);
      const grain=Gorge.hash(x,y,357)-.5;
      relief[k]=strand+.055*fibre+.052*grain;
      const value=83+78*strand+12*fibre+21*wear+27*grain;
      color.set([value,value*(.82+.09*wear),value*(.61+.14*wear),255],4*k);
      const grit=Math.round(222-48*strand+17*grain);
      rough.set([grit,grit,grit,255],4*k);
    }
    const sample=(x,y)=>relief[((y+height)%height)*width+(x+width)%width];
    for(let y=0;y<height;y++)for(let x=0;x<width;x++){
      const dx=(sample(x-1,y)-sample(x+1,y))*3.8;
      const dy=(sample(x,y-1)-sample(x,y+1))*1.43;
      const scale=127.5/Math.hypot(dx,dy,1);
      normal.set([127.5+dx*scale,127.5+dy*scale,127.5+scale,255],4*(y*width+x));
    }
    function texture(pixels,srgb=false){
      const map=new T.DataTexture(pixels,width,height);
      if(srgb)map.colorSpace=T.SRGBColorSpace;
      map.wrapS=map.wrapT=T.RepeatWrapping;
      map.generateMipmaps=true;
      map.minFilter=T.LinearMipmapLinearFilter;
      map.anisotropy=4;
      map.needsUpdate=true;
      return map;
    }
    const rope=new T.MeshStandardMaterial({
      name:'山道绞索',vertexColors:true,map:texture(color,true),
      normalMap:texture(normal),roughnessMap:texture(rough),roughness:.94
    });
    return Gorge.rainFilm(rope,canopy,'rope',.87,`
      float grooves=1.-smoothstep(.09,.39,sampledDiffuseColor.g);
      float soaked=wetness*(.54+.43*grooves);
      diffuseColor.rgb*=mix(vec3(1.),vec3(.46,.41,.36),soaked);
      float film=soaked*(.44+.46*smoothstep(-.65,.91,rainUp));
      rainRoughnessFloor=.35;`);
  };
})();

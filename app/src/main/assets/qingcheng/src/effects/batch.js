(() => {
  'use strict';
  // A fixed number of dynamic quads per material for the entire visible trail.
  // Both axes are half-extents, so the same batch supports sloping and upright cards.
  TrailNature.batch=function(T,root,name,capacity,fragment,uniforms={},additive=false){
    const geo=new T.BufferGeometry(),indices=[];
    function attr(key,n){
      const a=new T.BufferAttribute(new Float32Array(capacity*4*n),n);
      a.setUsage(T.DynamicDrawUsage);
      geo.setAttribute(key,a);
      return a;
    }
    const pos=attr('position',3),uv=attr('uv',2),tint=attr('shade',4);
    for(let i=0;i<capacity*4;i+=4)indices.push(i,i+1,i+2,i,i+2,i+3);
    geo.setIndex(indices);
    const material=new T.ShaderMaterial({
      transparent:true,depthWrite:false,side:T.DoubleSide,forceSinglePass:true,
      blending:additive?T.AdditiveBlending:T.NormalBlending,uniforms,
      vertexShader:`attribute vec4 shade;
        varying vec4 paint;
        varying vec2 st;
        varying vec3 worldPos;
        void main(){
          paint=shade;st=uv;worldPos=position;
          gl_Position=projectionMatrix*viewMatrix*vec4(position,1.);
        }`,
      fragmentShader:`varying vec4 paint;
        varying vec2 st;
        varying vec3 worldPos;
        `+fragment+`
        void main(){
          vec4 result=pixel();
          if(result.a<.001)discard;
          gl_FragColor=result;
          #include <tonemapping_fragment>
          #include <colorspace_fragment>
        }`
    });
    const mesh=new T.Mesh(geo,material);
    mesh.name=name;mesh.frustumCulled=false;mesh.visible=false;mesh.renderOrder=additive?6:5;
    root.add(mesh);
    let used=0;
    function card(c,a,b,r,g,blue,alpha,u0=0,v0=0,u1=1,v1=1){
      if(alpha<.001||used>=capacity)return;
      for(let j=0;j<4;j++){
        const i=4*used+j,x=j===1||j===2?1:-1,y=j<2?-1:1;
        pos.setXYZ(i,c.x+x*a.x+y*b.x,c.y+x*a.y+y*b.y,c.z+x*a.z+y*b.z);
        tint.setXYZW(i,r,g,blue,alpha);
        uv.setXY(i,x<0?u0:u1,y<0?v0:v1);
      }
      used++;
    }
    function flush(){
      mesh.visible=used>0;
      if(used){
        geo.setDrawRange(0,used*6);
        for(const a of [pos,uv,tint]){
          a.clearUpdateRanges();a.addUpdateRange(0,used*4*a.itemSize);a.needsUpdate=true;
        }
      }
      used=0;
    }
    return {card,flush,mesh};
  };
})();

(() => {
  Gorge.projectionWeights=`
    vec3 gorgeProjectionWeights(vec3 p,vec3 smoothN){
      vec3 dx=dFdx(p),dy=dFdy(p);
      vec3 face=abs(cross(dx,dy));
      face/=max(max(face.x,face.y),max(face.z,1.e-14));
      // Reject edge-on planes even where the interpolated normal points across a bevel.
      vec3 w=(.16+abs(smoothN)*abs(smoothN))*face*face*smoothstep(vec3(.10),vec3(.48),face);
      return w/max(dot(w,vec3(1.)),1.e-12);
    }`;
})();

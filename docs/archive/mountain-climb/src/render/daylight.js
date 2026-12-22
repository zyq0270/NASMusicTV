(() => {
  'use strict';
  Gorge.shadowSteps={near:2.5,far:6};
  Gorge.sunDirection = T => new T.Vector3(.54,.95,-.30).normalize();
  window.Gorge.createShadowGrid = function(T) {
    const direction = Gorge.sunDirection(T);
    const right = new T.Vector3(0,1,0).cross(direction).normalize();
    const up = new T.Vector3().crossVectors(direction,right);

    function place(center, position, texelSize) {
      center.copy(position).addScaledVector(up,-2);
      const x=center.dot(right), y=center.dot(up);
      center.addScaledVector(right,Math.round(x/texelSize)*texelSize-x);
      center.addScaledVector(up,Math.round(y/texelSize)*texelSize-y);
    }
    return {direction,right,up,place};
  };

  window.createTrailDaylight = function (T, scene, renderer) {
    const sky = new T.HemisphereLight(0xe5f2ff, 0x9b9b80, 1.35);
    const sun = new T.DirectionalLight(0xffefd7, 2.24);
    sun.castShadow = true;
    Object.assign(sun.shadow.camera, {left:-21, right:21, top:21, bottom:-21, near:2, far:175});
    sun.shadow.camera.updateProjectionMatrix();
    sun.shadow.mapSize.set(2048, 2048);
    sun.shadow.normalBias = .022;
    sun.shadow.bias = -.00019;
    scene.add(sky, sun, sun.target);
    const grid = Gorge.createShadowGrid(T);
    const last = new T.Vector3(Infinity, Infinity, Infinity);
    let lastStation=0;
    return {sun, update(position, station, force = false) {
      const step=Gorge.shadowSteps.near;
      if (!force && Math.abs(station-lastStation)<step && last.distanceToSquared(position)<step*step) return false;
      lastStation=station;
      last.copy(position);
      const texelSize=(sun.shadow.camera.right-sun.shadow.camera.left)/sun.shadow.mapSize.x;
      grid.place(sun.target.position,position,texelSize);
      sun.position.copy(sun.target.position).addScaledVector(grid.direction,108);
      renderer.shadowMap.needsUpdate = true;
      return true;
    }};
  };
})();

(() => {
  'use strict';
  TrailNature.stride=function(ctx,mixer){
    const {world,camera,settings:v}=ctx;
    const previous=camera.position.clone(),r=Gorge.random(347,world.route.seed);
    let distance=0,stride=.48,side=-1,lastFrame,lastMove=-Infinity,lastStep=-Infinity;
    let running=0;
    const slotSeconds=.432,lastVariant=[];
    function surface(){
      const {x,z}=camera.position,{p,d}=world.route.locate(x,z);
      if(Math.abs(d)>p.width+.03)return 'earth';
      return p.board>.3?'wood':'stone';
    }
    function footfall(starting){
      const kind=surface();
      // Three takes per foot on stone and dirt. Wood shares three takes.
      const foot=side<0?0:3;
      const base=kind==='wood'?6:kind==='earth'?9+foot:foot;
      let variant=Math.floor(r()*3);
      if(variant===lastVariant[base])variant=(variant+1+Math.floor(r()*2))%3;
      lastVariant[base]=variant;
      const pan=side*(.045+.025*r());
      side=-side;
      const rate=.965+.06*r()+.045*running;
      const pressure=(starting ? .88 : 1)*(.93+.14*r())*(1+.08*running);
      const offset=(base+variant)*slotSeconds;
      if(!mixer.playStep(offset,.405,rate,.20*pressure,pan)){
        // Keep a quiet contact on WebViews without an MP3 decoder.
        mixer.voice('steps',pan,0,.015,.18,.17*pressure,kind==='earth'?480:250,null,.8);
      }
    }
    return function(now){
      const {x,z}=camera.position,delta=Math.hypot(previous.x-x,previous.z-z);
      previous.copy(camera.position);
      const dt=now-lastFrame;
      lastFrame=now;
      if(!dt||dt>.3||delta>.38){
        running=0;lastMove=-Infinity;return;
      }
      const speed=Math.min(3,delta/dt);
      const target=Gorge.smooth(1.74,2.32,speed);
      running+=(target-running)*(1-Math.exp(-dt/(target>running ? .043 : .14)));
      if(delta<.0001)return;
      if(now-lastMove>.25){distance=0;stride=.46+.06*r();lastStep=-Infinity;}
      lastMove=now;
      // Returning to the spline can pull the camera sideways very quickly.
      // Limit that correction to walking motion and never queue missed steps.
      distance+=Math.min(delta,3*dt);
      if(distance<stride)return;
      if(now-lastStep<.39){distance=stride;return;}
      if(v.steps&&v.volume)footfall(lastStep===-Infinity);
      lastStep=now;
      distance=Math.min(.08,distance-stride);
      // Longer strides keep a sprint from turning into a rapid drum roll.
      stride=.81+.08*r()+running*(.39+.06*r());
    };
  };
})();

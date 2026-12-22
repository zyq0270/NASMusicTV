(() => {
  'use strict';
  // A small stereo graph shared by persistent beds and short local voices.
  // Pan is listener-relative. The same moving source becomes quieter behind us.
  TrailNature.mixer=function(ctx,ac){
    const {T,settings:v,camera}=ctx;
    const master=ac.createGain(),dry=ac.createGain(),limiter=ac.createDynamicsCompressor();
    master.gain.value=0;
    limiter.threshold.value=-8;limiter.ratio.value=5;limiter.attack.value=.006;
    dry.connect(master);master.connect(limiter);limiter.connect(ac.destination);
    const buses={},voices=new Set(),beds=[];
    // Mix trims apply before the echo send and preserve the user's saved sliders.
    const trimDb={steps:4,birds:-5,crickets:-5,drips:-5,brook:-9,falls:-11,breeze:-8,music:0,rain:-6};
    const level=id=>v[id]*10**(trimDb[id]/20);
    for(const id in trimDb){
      const bus=ac.createGain();
      bus.gain.value=level(id);bus.connect(dry);buses[id]=bus;
    }
    const echo=ac.createGain(),feedback=ac.createGain(),delay=ac.createDelay(.5),wall=ac.createBiquadFilter();
    echo.gain.value=0;feedback.gain.value=.24;delay.delayTime.value=.147;
    wall.type='lowpass';wall.frequency.value=1950;
    for(const id of ['drips','birds','falls'])buses[id].connect(delay);
    // A faint return keeps the canyon's space without a second distinct step.
    const footSend=ac.createGain();
    footSend.gain.value=.16;
    buses.steps.connect(footSend);footSend.connect(delay);
    delay.connect(wall);wall.connect(feedback);feedback.connect(delay);wall.connect(echo);echo.connect(master);
    const buffer=ac.createBuffer(1,Math.floor(ac.sampleRate*4.73),ac.sampleRate);
    const samples=buffer.getChannelData(0),rng=Gorge.random(51,ctx.world.route.seed);
    for(let i=0;i<samples.length;i++)samples[i]=rng()*2-1;
    function target(param,value,smooth=.07){
      param.setTargetAtTime(value,ac.currentTime,smooth);
    }
    const loc=new T.Vector3(),forward=new T.Vector3();
    function direction(pos,range){
      const dist=loc.subVectors(pos,camera.position).length();
      loc.multiplyScalar(1/Math.max(dist,.001));
      camera.getWorldDirection(forward);
      const gain=(1-Gorge.smooth(.12,1,dist/range))**2*(.85+.15*forward.dot(loc));
      return {pan:Gorge.clamp(loc.dot(ctx.right)*.92,-1,1),gain};
    }
    function panner(id,pan=0){
      const p=ac.createStereoPanner();
      p.pan.value=pan;p.connect(buses[id]);return p;
    }
    function filter(type,hz,q){
      const f=ac.createBiquadFilter();
      f.type=type;f.frequency.value=hz;f.Q.value=q;return f;
    }
    function noise(){
      const source=ac.createBufferSource();source.buffer=buffer;return source;
    }
    function loop(id,type,hz,q,rate,pan=0){
      const src=noise(),band=filter(type,hz,q),gain=ac.createGain(),stereo=panner(id,pan);
      gain.gain.value=0;src.loop=true;src.playbackRate.value=rate;
      beds.push(gain.gain);
      src.connect(band);band.connect(gain);gain.connect(stereo);
      src.start(0,rng()*buffer.duration);
      return (level,x,frequency,response=.24)=>{
        target(gain.gain,level,response);
        if(x!==undefined)target(stereo.pan,x,.16);
        if(frequency)target(band.frequency,frequency,.23);
      };
    }
    function connectVoice(src,env,id,pan){
      const stereo=panner(id,pan);
      env.connect(stereo);
      voices.add(src);
      src.onended=()=>{voices.delete(src);src.disconnect();env.disconnect();stereo.disconnect();};
    }
    let recording;
    async function loadFootsteps(){
      try{
        const bytes=Uint8Array.from(atob(TrailNature.footstepsMp3),c=>c.charCodeAt(0));
        recording=await ac.decodeAudioData(bytes.buffer);
      }catch(error){
        console.warn('脚步录音解码失败',error);
      }
    }
    const stepsReady=loadFootsteps();
    function playStep(offset,duration,rate,volume,pan){
      if(!recording)return false;
      const src=ac.createBufferSource(),env=ac.createGain();
      src.buffer=recording;
      src.playbackRate.value=rate;
      env.gain.value=volume;
      src.connect(env);
      connectVoice(src,env,'steps',pan);
      src.start(ac.currentTime,offset,duration);
      return true;
    }
    function voice(id,pan,when,attack,duration,volume,frequency,endHz,q){
      if(!v[id]||!v.volume||volume<.0001)return;
      const start=ac.currentTime+when,stop=start+duration;
      const src=endHz?ac.createOscillator():noise(),env=ac.createGain();
      if(endHz){
        src.frequency.setValueAtTime(frequency,start);
        src.frequency.exponentialRampToValueAtTime(endHz,start+duration*.78);
        src.connect(env);
      }else{
        const band=filter('bandpass',frequency,q||.8);
        src.connect(band);band.connect(env);
      }
      env.gain.setValueAtTime(0,start);
      env.gain.linearRampToValueAtTime(volume,start+attack);
      env.gain.exponentialRampToValueAtTime(.00001,stop);
      connectVoice(src,env,id,pan);
      if(endHz)src.start(start);
      else src.start(start,rng()*(buffer.duration-duration));
      src.stop(stop+.01);
    }
    function mix(p){
      target(master.gain,v.volume,.025);
      for(const id in buses)target(buses[id].gain,level(id),.04);
      const enclosure=Math.max(p.slot||0,(p.overhang||0)*.84,(p.giants||0)*.67,
        p.sec.biome==='gorge'?.30:0);
      target(echo.gain,enclosure*v.echo*.63,.22);
      target(feedback.gain,.16+.27*enclosure,.22);
    }
    function silence(){
      for(const src of voices)src.stop(ac.currentTime+.018);
      voices.clear();
      for(const gain of [...beds,master.gain,echo.gain,feedback.gain]){
        gain.cancelScheduledValues(ac.currentTime);
        target(gain,0,.006);
      }
    }
    return {direction,loop,voice,playStep,stepsReady,mix,silence,musicOutput:buses.music};
  };
})();

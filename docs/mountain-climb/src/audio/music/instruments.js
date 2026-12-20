(() => {
  'use strict';
  TrailNature.instruments=function(ac,output){
    const input=ac.createGain(),wet=ac.createGain(),air=ac.createBiquadFilter();
    const tails=ac.createConvolver(),voices=new Set();
    // A short stereo impulse of diffuse reflections. The slow onset leaves
    // the first few milliseconds of the string clear of the reverberation.
    const ir=ac.createBuffer(2,Math.ceil(ac.sampleRate*2.8),ac.sampleRate);
    const noise=Gorge.random(31,1719);
    for(let c=0;c<2;c++){
      const samples=ir.getChannelData(c);
      let energy=0;
      for(let i=0;i<samples.length;i++){
        const t=i/ac.sampleRate;
        const a=Math.min(1,Math.max(0,(t-.035)/.10))*(1-i/samples.length)**5;
        const y=(noise()*2-1)*a;
        samples[i]=y;energy+=y*y;
      }
      const scale=1/Math.sqrt(energy);
      for(let i=0;i<samples.length;i++)samples[i]*=scale;
    }
    tails.normalize=false;tails.buffer=ir;
    air.type='lowpass';air.frequency.value=2300;air.Q.value=-3;
    wet.gain.value=.48;
    input.connect(output);input.connect(air);air.connect(tails);tails.connect(wet);wet.connect(output);
    const wave=partials=>ac.createPeriodicWave(new Float32Array(partials.length),Float32Array.from(partials));
    const body=wave([0,1,.31,.14,.051,.028,.011]);
    const flute=wave([0,1,.092,.065,.009,.007]);
    const cloud=wave([0,1,.17,.076,.019]);
    const silk=wave([0,0,.43,.19,.23,.08,.047,.025]);
    function tone(shape,midi,start,attack,hold,release,level,pan,cents=0){
      const osc=ac.createOscillator(),env=ac.createGain(),place=ac.createStereoPanner();
      osc.setPeriodicWave(shape);
      osc.frequency.value=440*2**((midi-69)/12);
      osc.detune.setValueAtTime(cents+(shape===flute?-11:shape===body?4:0),start);
      osc.detune.linearRampToValueAtTime(cents,start+attack);
      if(shape===flute){
        for(let n=1;n<hold*7;n++)osc.detune.linearRampToValueAtTime(cents+3.2*Math.sin(n*2.6),start+attack+n/7);
      }
      const peak=start+attack,end=peak+hold+release;
      env.gain.setValueAtTime(0,start);
      env.gain.linearRampToValueAtTime(level,peak);
      env.gain.linearRampToValueAtTime(level*.78,peak+hold);
      env.gain.exponentialRampToValueAtTime(.00001,end);
      place.pan.value=pan;
      osc.connect(env);env.connect(place);place.connect(input);
      voices.add(osc);
      osc.onended=()=>{voices.delete(osc);osc.disconnect();env.disconnect();place.disconnect();};
      osc.start(start);osc.stop(end+.01);
    }
    function play(note,start){
      const {kind,key,pan,gain}=note;
      if(kind==='pad'){
        tone(cloud,key,start,3.9,4.6,10,.014*gain,pan,-2);
        tone(cloud,key+12,start+.57,4.6,3.5,8,.006*gain,-pan,3);
      }else if(kind==='flute'){
        tone(flute,key,start,.56,note.hold,3.7,.036*gain,pan);
        tone(flute,key+12,start+.19,.85,note.hold*.64,2.8,.0025*gain,-pan,5);
      }else{
        tone(body,key,start,.032,.05,5.8,.061*gain,pan);
        tone(silk,key,start,.019,.022,1.6,.013*gain,pan,3);
      }
    }
    return {play,dispose(){
      for(const voice of voices)voice.stop();
      voices.clear();input.disconnect();air.disconnect();tails.disconnect();wet.disconnect();
    }};
  };
})();

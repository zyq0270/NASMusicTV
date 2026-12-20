(() => {
  'use strict';
  // D major pentatonic. Each 16-beat line leaves space after its cadence.
  // The third column gives the breath length of a sustained note in seconds.
  const phrases=[
    [[50,57],[[.5,69],[2,66],[4.5,64],[6,62,2.1],[10.5,57],[12,62]]],
    [[47,54],[[1,62,2.4],[4,64],[5,66],[8,69,2.7],[12,66]]],
    [[45,52],[[.5,64],[2.5,69],[4,71],[5.5,69,1.8],[9,64],[10.5,62]]],
    [[50,57],[[1,66,1.8],[3.5,64],[5,62],[8.5,57,2.6],[12,62]]],
    [[47,54],[[1,59],[2.5,62],[4,66,2.7],[8,69],[9.5,71],[11,74]]],
    [[52,59],[[.5,71,2.5],[4.5,69],[6,66],[8,64,2.2],[12,59]]],
    [[45,52],[[1.5,57],[3,64],[5.5,69,2.8],[9,66],[10,64],[12,62]]],
    [[50,57],[[.5,66],[2,64,1.7],[5,62,3.6],[10.5,57],[12,50]]]
  ];
  TrailNature.music=function(ctx,ac,output){
    const r=Gorge.random(921,ctx.world.route.seed),beat=60/40;
    let instruments,queue=[],line=0,next=0,mutedAt=null;
    function compose(){
      const [bass,melody]=phrases[line%phrases.length];
      const pan=(line%2?1:-1)*(.16+r()*.17);
      const add=(at,kind,key,gain,side,hold=0)=>{
        queue.push({time:next+at*beat,kind,key,gain,pan:side,hold});
      };
      add(0,'pad',bass[0],1,-.37);
      add(1.35,'pad',bass[1],.73,.42);
      for(const [at,key,hold] of melody){
        const breath=hold&&!(line>=phrases.length&&r()<.22);
        add(at+.095*(r()-.5),breath?'flute':'string',key,.82+.18*r(),breath?-pan:pan,hold);
      }
      if(r()<.49)add(13.7,'string',bass[1]+12,.34,-pan);
      queue.sort((a,b)=>a.time-b.time);
      next+=(16+(line%4===3?2:0))*beat;
      line++;
    }
    function update(){
      const now=ac.currentTime;
      if(!ctx.settings.music){
        mutedAt??=now;
        if(instruments&&now-mutedAt>.3){instruments.dispose();instruments=null;queue=[];}
        return;
      }
      mutedAt=null;
      if(!instruments){
        instruments=TrailNature.instruments(ac,output);
        next=ac.currentTime+.1;
      }
      // Schedule against the audio clock so a slow render frame cannot compress a phrase.
      const horizon=now+.65;
      if(next<now-.2){queue=[];next=now+.1;}
      if(next<=horizon)compose();
      while(queue.length&&queue[0].time<=horizon){
        const note=queue.shift();
        if(note.time>=now-.09)instruments.play(note,Math.max(now+.008,note.time));
      }
    }
    return {update,dispose(){instruments?.dispose();}};
  };
})();

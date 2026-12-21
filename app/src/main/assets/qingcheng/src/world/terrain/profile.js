(() => {
  const {noise,smooth,mix,clamp}=Gorge;
  function createProfile(route,seed){
    const step=.5, strip=36, cells=strip*2/step;
    function heightAt(p,d){
      const s=p.s, x=p.x+d, creekDist=Math.abs(d-p.creek);
      const side=p.creek>=0?1:-1;
      const n=noise(x*.22,s*.22,seed), wide=noise(x*.08,s*.06,seed+11);
      // On inland trails the hillside continues across the former channel. At the
      // mouth of a valley it slopes into the creek, covering the end of the mesh.
      let floor;
      if(p.channel<1){
        const verge=Math.max(0,Math.abs(d)-p.width);
        const steepness=side*d<0?.30+.31*wide:.08+.13*wide;
        const relief=.68*(n-.5)+.36*Math.sin(.68*d+s*.43+wide*3)+.22*Math.cos(.39*d-s*.51);
        const hill=verge*steepness*(1-.52*p.grove-.26*p.forest)
          +smooth(4,14,verge)*(1.6+4.2*wide)+relief;
        floor=p.y-.15+smooth(.04,1.65,verge)*hill;
        if(p.vista&&side*d>0){
          const drop=Math.min(15,verge*(.87+.28*wide));
          const spur=(wide-.45)*8.4+(n-.5)*4.1+1.94*Math.sin(s*.43+d*.16);
          const valley=p.y-.18-drop+smooth(2,13,verge)*spur;
          const cut=p.vista+p.vista*(1-p.vista)*(wide-.5)*1.7;
          floor=mix(floor,valley,cut*smooth(.32,2.9,verge));
        }
        if(!p.channel)return floor;
      }
      const gap=creekDist-p.waterWidth;
      const centre=1-smooth(.15,1,creekDist/p.waterWidth);
      let bed=p.wetY-.68-.48*centre+.31*n+.12*Math.sin(s*1.35+d);
      if(p.shoal||p.ford){
        const bar=noise(s*.32,d*.51,seed+104);
        const bankward=(Math.abs(p.creek)-side*d)/p.waterWidth;
        const shelf=1-smooth(.10,.43,Math.abs(bankward-Gorge.gravelBar(s,seed)));
        const shoal=p.shoal*shelf*(.16+.19*noise(s*.24,d*.35,seed+27));
        const depth=.07+.19*centre+.17*(bar-.5)+.10*(n-.5)+.12*p.ford-shoal;
        bed=mix(bed,p.wetY-depth,p.shoal+p.ford);
      }
      if(p.tarn)bed-=p.tarn*centre*(1.77+.65*wide);
      const rise=Math.max(0,gap+.54);
      const bank=p.wetY-.35+Math.max(0,rise-1.8)*(.58+.35*wide)+Math.min(1.8,rise)*.69
        +smooth(.2,3.8,rise)*(.68*(n-.5)+.48*Math.sin(.83*d+.47*s+wide*4.));
      let y=mix(bed,bank,smooth(-1.5,.68,gap));
      // The sloping channel bed otherwise rises through the pool under the waterfall.
      let lowerPool,cut=0;
      if(p.cascade && gap<0 && p.fallDistance>0 && p.fallDistance<3.2){
        const lower=route.sample(s-p.fallDistance-.65).wetY;
        lowerPool=lower-.32;
        cut=smooth(0,.55,-gap)*smooth(0,.45,p.fallDistance)*(1-smooth(2.25,3.2,p.fallDistance));
        y=mix(y,Math.min(y,lowerPool),cut);
      }
      const edge=p.width+.13*Math.sin(s*.71);
      const dry=p.sec.type==='pool'?smooth(p.waterWidth+.24,p.waterWidth+1.54,Math.abs(p.creek)):1-smooth(.73,1,p.ford);
      const inner=-side*d;
      const bluff=1.8+1.65*noise(s*.11,2,seed)+.72*Math.sin(s*.52)+.68*Math.sin(s*.17);
      const steep=clamp((inner-bluff)*.49), wall=steep*steep*(3-2*steep);
      let slope=p.y-.24 + Math.max(0,inner-edge)*(.39+.33*wide)
        +wall*(1.65+2.7*noise(s*.08,4,seed)) + (.15+.52*wall)*(n-.5);
      // Break up the cut face without moving the trail shoulder or the stream bed.
      if(inner>edge+1.18 && inner<10){
        const face=smooth(edge+1.18,edge+2.3,inner)*(1-smooth(5,10,inner));
        const outcrop=noise(s*.72+wide,inner*.89,seed+33);
        const chips=noise(s*1.46,inner*1.34,seed+34);
        slope+=face*(.58*(outcrop-.5)+.21*(chips-.5));
      }
      if(inner>0)y=mix(y,slope,dry*smooth(0,1.15,inner));
      const woodland=Math.max(p.grove,p.forest);
      if(woodland>0 && inner>-Math.abs(p.creek)){
        const shelf=p.y-.18+Math.max(0,Math.abs(d)-edge)*(.08+.12*wide)+.32*(n-.5)+.27*Math.sin(.52*s+.8*d);
        y=mix(y,shelf,woodland*smooth(.25,2.4,gap)*(1-smooth(5.,14.,Math.abs(d))));
      }
      if(gap>4){
        const outer=p.ford?mix(.5,side*d>0?1:0,smooth(0,2.5,Math.abs(p.creek))):side*d>0?1:0;
        y+=outer*smooth(4,12,gap)*(1.8+4.5*wide);
      }
      if(dry>0){
        const shoulder=1-smooth(edge-.16,edge+1.18,Math.abs(d));
        y=mix(y,p.y-.16-p.board*.72,shoulder*dry);
      }
      if(p.ford)y=mix(y,Math.min(y,p.y-.18),p.ford*(1-smooth(.72,1.48,Math.abs(d))));
      if(p.channel<1)y=mix(floor,y,p.channel);
      if(p.highland){
        const across=d*p.sec.left;
        const ripple=.27*(n-.5)+.13*Math.sin(s*1.35+d);
        let basin=p.wetY-.63-.66*centre+ripple;
        if(cut)basin=mix(basin,Math.min(basin,lowerPool),cut);
        const far=Math.abs(p.creek)+p.waterWidth;
        const near=far-2*(p.waterWidth-2.52*p.chasm);
        const rock=(n-.5)*1.23+.43*Math.sin(d*1.84+s*.63);
        // Only cut out the trail foundation between the two bridge towers.
        const shoulder=p.y-.16+smooth(p.width+.12,5.8,-across)*(3.7+3.4*wide+rock);
        const bank=smooth(p.width+.21,Math.max(near+.66,p.width+1.1),across);
        const crossing=p.chasm*smooth(-3.66,-1.7,across);
        let valley=mix(shoulder,basin,mix(bank,1,crossing));
        const hill=smooth(far-.61,far+1.33,across)*(1.48+.41*n)
          +smooth(far+.93,far+6.8,across)*(9.7+4.7*wide+rock)
          +smooth(far+5,far+20,across)*(8.6+5.3*wide+rock);
        valley+=hill;
        y=mix(y,valley,p.highland);
      }
      return y;
    }
    return {heightAt,step,strip,cells};
  }
  Gorge.createProfile=createProfile;
})();

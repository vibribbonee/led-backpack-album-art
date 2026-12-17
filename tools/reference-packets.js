// Runs the vendor encoder locally; only resulting bytes are written out.
const fs=require('fs'),vm=require('vm');const dir=process.argv[2],out=process.argv[3];
const cache={};const ctx=vm.createContext({Uint8Array,Uint32Array,Array,Math,Date,Object,parseInt,console:{log(){},error(){}}});
function req(id){ if(cache[id])return cache[id].exports; const m=cache[id]={exports:{}};
 let src;try{src=fs.readFileSync(`${dir}/${id}.js`,'utf8')}catch(e){src=null}
 if(id=='47a9'){m.exports=e=>e&&e.__esModule?e:{default:e};return m.exports}
 if(id=='3b2d'){m.exports=x=>typeof x;m.exports.default=m.exports;return m.exports}
 if(id=='f3b9'){m.exports={default:()=>{}};return m.exports}
 if(!src)throw Error('missing '+id);
 const i=src.indexOf('function'); let body=src.slice(i).trim().replace(/,$/,'');
 vm.runInContext('('+body+')',ctx).call(m.exports,m,m.exports,req); return m.exports}
const enc=req('a829').default; enc.set_pkt_size(960,997);
const hex=u=>Buffer.from(u).toString('hex');
const W=64,H=64;
function bmp(fn){const b=new Uint8Array(54+W*H*3);b[0]=66;b[1]=77;b[18]=W;b[22]=H;for(let y=0;y<H;y++)for(let x=0;x<W;x++){const[r,g,bl]=fn(x,y),o=54+(H-1-y)*W*3+x*3;b[o]=bl;b[o+1]=g;b[o+2]=r}return b}
const grad=(x,y)=>[x*4,y*4,(x*7+y*13)&255];
const gif=Uint8Array.from({length:2000},(_,i)=>i<6?'GIF89a'.charCodeAt(i):(i*31+7)&255);
const prog=(id,pp,item)=>({pkts_program:{id_pro:id,property_pro:Object.assign({width:W,height:H,send_gif_src:1},pp),list_region:[{info_pos:{x:0,y:0,w:W,h:H},list_item:[Object.assign({type_item:'graphic',isGif:1,info_animate:{speed:14,model_normal:1}},item)]}]},id_res:'',ts_update:0,sno:7});
const cases={
 info:[{cmd:{get:'dev_info_all'},sno:1}], info_key:[{cmd:{get:'dev_info_all',dev_key:'123456'},sno:1}],
 get_play:[{cmd:{get:'pgm_play'},sno:3}], get_keys:[{cmd:{get:'pgm_key',ids_pro:[]},sno:4}],
 play:[{cmd:{pgm_play:{model:1,index:0,ids_pro:[12]}},sno:5}], loop:[{cmd:{pgm_play:{model:0,index:1,ids_pro:[1,2,3]}},sno:5}],
 light:[{cmd:{light:{type:0,value_fix:6}},sno:2}], power:[{cmd:{power:{type:1}},sno:2}],
 pwd_verify:[{cmd:{pwd:{type:0,val:'123456'}},sno:9}], pwd_set:[{cmd:{pwd:{type:1,val:'123456'}},sno:9}], pwd_off:[{cmd:{pwd:{type:2}},sno:9}], pwd_on:[{cmd:{pwd:{type:3}},sno:9}], pwd_get:[{cmd:{get:'pwd',type:2},sno:9}],
 power_off:[{cmd:{power:{type:0}},sno:2}], get_rotate:[{cmd:{get:'rotate'},sno:3}], rotate:[{cmd:{rotate:270},sno:3}],
 countdown:[{cmd:{ani_num:{type:1,fmt:0,h:1,m:2,s:3}},sno:4}], stopwatch:[{cmd:{ani_num:{type:2,fmt:0}},sno:4}],
 del:[{cmd:{delete:{del_ids:[12]}},sno:6}],
 preview_static:[prog(1,{type_pro:1,play_fixed_time:32767},{gamma:1}),[bmp(grad)]], preview_gif:[prog(1,{type_pro:1,play_fixed_time:32767},{}),[gif]],
 save_static:[prog(12,{show_now:1},{gamma:1}),[bmp(grad)]], save_gif:[prog(12,{show_now:1},{}),[gif]], save_keyed:[Object.assign(prog(12,{show_now:1},{}),{id_res:'0001020304050607080910111213141516171819'}),[gif]], save_gif_quiet:[prog(12,{},{}),[gif]],
 show_static:[{cmd:{rt_show:{id_pro:1,data_save:1,width:W,height:H,res_show:[{info_pos:{x:0,y:0,w:W,h:H},list_item:[{type_item:'graphic',isGif:1,info_animate:{speed:14,model_normal:1},gamma:1}]}]}},sno:7},[bmp(grad)]],
};
let t='';for(const[k,[c,d]]of Object.entries(cases)){const r=enc.parse_data(JSON.parse(JSON.stringify(c)),d);const pk=[];if(r)for(let i=0;;i++){const p=enc.get_pkt_by_idx(r,i);if(!p)break;pk.push(hex(p))}t+=k+' '+pk.join(',')+'\n';console.log(k,pk.length,(pk[0]||'NULL').slice(0,170),'| last',(pk[pk.length-1]||'').length/2)}
fs.writeFileSync(out,t);

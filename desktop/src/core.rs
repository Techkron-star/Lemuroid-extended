//! Minimal single-threaded libretro host. Core calls and callbacks stay on the UI thread.
use std::{cell::RefCell,collections::HashMap,ffi::{c_char,c_void,CStr,CString},path::Path,ptr,slice};
use libloading::Library;

type Env=unsafe extern "C" fn(u32,*mut c_void)->bool;
type Video=unsafe extern "C" fn(*const c_void,u32,u32,usize);
type Sample=unsafe extern "C" fn(i16,i16);
type Batch=unsafe extern "C" fn(*const i16,usize)->usize;
type Poll=unsafe extern "C" fn();
type Input=unsafe extern "C" fn(u32,u32,u32,u32)->i16;
#[repr(C)] struct Game{path:*const c_char,data:*const c_void,size:usize,meta:*const c_char}
#[repr(C)] struct Var{key:*const c_char,value:*const c_char}
#[repr(C)] #[derive(Default)] struct Geometry{w:u32,h:u32,max_w:u32,max_h:u32,aspect:f32}
#[repr(C)] #[derive(Default)] struct Timing{fps:f64,sample_rate:f64}
#[repr(C)] #[derive(Default)] struct Av{geometry:Geometry,timing:Timing}

#[derive(Default)] pub struct Frame{pub pixels:Vec<u8>,pub width:usize,pub height:usize}
struct Host{
    save_dir:CString,system_dir:CString, options:HashMap<String,CString>,
    pixel:u32, keys:u16, frame:Option<Frame>, audio:Vec<i16>, changed:bool
}
thread_local!{static HOST:RefCell<Option<Host>>=const{RefCell::new(None)};}
unsafe extern "C" fn environment(cmd:u32,data:*mut c_void)->bool{
    if cmd==51 || cmd==(51|0x10000) {return true} // input bitmask
    if data.is_null(){return false}
    HOST.with(|cell|{
        let mut borrow=cell.borrow_mut();
        let Some(h)=borrow.as_mut() else{return false};
        match cmd{
            9=>{*data.cast::<*const c_char>()=h.system_dir.as_ptr();true}
            31=>{*data.cast::<*const c_char>()=h.save_dir.as_ptr();true}
            10=>{let fmt=*data.cast::<u32>();if fmt>2{return false}h.pixel=fmt;true}
            3=>{*data.cast::<bool>()=true;true}
            15=>{
                let v=&mut *data.cast::<Var>();
                if v.key.is_null(){return false}
                let key=CStr::from_ptr(v.key).to_string_lossy();
                v.value=h.options.get(key.as_ref()).map_or(ptr::null(),|x|x.as_ptr());
                !v.value.is_null()
            }
            16=>{ // Libretro v0 variable declarations; retain explicitly configured options.
                let mut p=data.cast::<Var>();
                while !(*p).key.is_null(){
                    let v=&*p;
                    if !v.value.is_null(){
                        let key=CStr::from_ptr(v.key).to_string_lossy().into_owned();
                        let description=CStr::from_ptr(v.value).to_string_lossy();
                        if let Some((_,values))=description.split_once(';'){
                            if let Ok(first)=CString::new(values.trim().split('|').next().unwrap_or("")){
                                h.options.entry(key).or_insert(first);
                            }
                        }
                    }
                    p=p.add(1);
                }
                true
            }
            17=>{*data.cast::<bool>()=std::mem::take(&mut h.changed);true}
            52=>{*data.cast::<u32>()=0;true} // request legacy core options
            11|35|37=>true, // descriptors, controller info, geometry
            _=>false
        }
    })
}
unsafe extern "C" fn video(data:*const c_void,w:u32,h:u32,pitch:usize){
    if data.is_null()||w==0||h==0||w>512||h>512{return}
    HOST.with(|cell|{
        let mut b=cell.borrow_mut();let Some(host)=b.as_mut()else{return};
        let bytes_per=if host.pixel==1{4}else{2};
        if pitch<(w as usize)*bytes_per{return}
        let mut frame=Frame{pixels:Vec::with_capacity(w as usize*h as usize*4),width:w as usize,height:h as usize};
        for y in 0..h as usize{
            let row=slice::from_raw_parts(data.cast::<u8>().add(y*pitch),w as usize*bytes_per);
            for p in row.chunks_exact(bytes_per){
                // Expand 5/6-bit RGB channels without integer overflow.
                let (r,g,b)=if host.pixel==1{(p[2],p[1],p[0])}else{
                    let v=u16::from_ne_bytes([p[0],p[1]]);
                    let (r,g,b,gm)=if host.pixel==2{((v>>11)&31,(v>>5)&63,v&31,63)}else{((v>>10)&31,(v>>5)&31,v&31,31)};
                    ((r*255/31)as u8,(g*255/gm)as u8,(b*255/31)as u8)
                };
                frame.pixels.extend_from_slice(&[r,g,b,255]);
            }
        }
        host.frame=Some(frame);
    });
}
unsafe extern "C" fn sample(l:i16,r:i16){HOST.with(|c|{if let Some(h)=c.borrow_mut().as_mut(){if h.audio.len()<65536{h.audio.extend_from_slice(&[l,r]);}}})}
unsafe extern "C" fn batch(data:*const i16,n:usize)->usize{
    if !data.is_null()&&n<=32768{HOST.with(|c|{if let Some(h)=c.borrow_mut().as_mut(){let count=n.min((65536-h.audio.len())/2);h.audio.extend_from_slice(slice::from_raw_parts(data,count*2));}});}
    n
}
unsafe extern "C" fn poll(){}
unsafe extern "C" fn input(port:u32,device:u32,_index:u32,id:u32)->i16{
    if port!=0||device!=1{return 0}
    HOST.with(|c|{let b=c.borrow();let keys=b.as_ref().map_or(0,|h|h.keys);if id==256{keys as i16}else if id<16{((keys>>id)&1)as i16}else{0}})
}

pub struct Core{
    _dll:Library, run:unsafe extern "C" fn(), unload:unsafe extern "C" fn(), deinit:unsafe extern "C" fn(),
    size:unsafe extern "C" fn()->usize, serialize:unsafe extern "C" fn(*mut c_void,usize)->bool,
    unserialize:unsafe extern "C" fn(*const c_void,usize)->bool,
    mem_size:unsafe extern "C" fn(u32)->usize, mem:unsafe extern "C" fn(u32)->*mut c_void,
    pub fps:f64,pub sample_rate:f64
}
impl Core{
    pub fn open(dll:&Path,rom:&[u8],save:&Path,system:&Path,cpu:&str,budget:&str)->Result<Self,String>{
        let cstr=|p:&Path|CString::new(p.to_str().ok_or("Non-Unicode path")?).map_err(|_|"Invalid path");
        let mut options=HashMap::new();
        for(k,v)in[("mgba_gbax_cpu",cpu),("mgba_gbax_rewind_budget",budget),("mgba_gbax_rewind_command","idle"),("mgba_gbax_turbo_rate","15")]{options.insert(k.to_owned(),CString::new(v).map_err(|e|e.to_string())?);}
        let save_dir=cstr(save)?;let system_dir=cstr(system)?;
        // One core instance only. Validate every symbol before calling init.
        unsafe{
            let dll=Library::new(dll).map_err(|e|e.to_string())?;
            macro_rules! sym{($name:literal,$ty:ty)=>{*dll.get::<$ty>(concat!($name,"\0").as_bytes()).map_err(|e|e.to_string())?}}
            let api=sym!("retro_api_version",unsafe extern "C" fn()->u32);
            if api()!=1{return Err("Unsupported libretro ABI".into())}
            let set_env=sym!("retro_set_environment",unsafe extern "C" fn(Env));
            let set_video=sym!("retro_set_video_refresh",unsafe extern "C" fn(Video));
            let set_sample=sym!("retro_set_audio_sample",unsafe extern "C" fn(Sample));
            let set_batch=sym!("retro_set_audio_sample_batch",unsafe extern "C" fn(Batch));
            let set_poll=sym!("retro_set_input_poll",unsafe extern "C" fn(Poll));
            let set_input=sym!("retro_set_input_state",unsafe extern "C" fn(Input));
            let init=sym!("retro_init",unsafe extern "C" fn());
            let load=sym!("retro_load_game",unsafe extern "C" fn(*const Game)->bool);
            let av=sym!("retro_get_system_av_info",unsafe extern "C" fn(*mut Av));
            let run=sym!("retro_run",unsafe extern "C" fn());
            let unload=sym!("retro_unload_game",unsafe extern "C" fn());
            let deinit=sym!("retro_deinit",unsafe extern "C" fn());
            let size=sym!("retro_serialize_size",unsafe extern "C" fn()->usize);
            let serialize=sym!("retro_serialize",unsafe extern "C" fn(*mut c_void,usize)->bool);
            let unserialize=sym!("retro_unserialize",unsafe extern "C" fn(*const c_void,usize)->bool);
            let mem_size=sym!("retro_get_memory_size",unsafe extern "C" fn(u32)->usize);
            let mem=sym!("retro_get_memory_data",unsafe extern "C" fn(u32)->*mut c_void);
            let already=HOST.with(|c|c.borrow().is_some());if already{return Err("Core already loaded".into())}
            HOST.with(|c|*c.borrow_mut()=Some(Host{save_dir,system_dir,options,pixel:0,keys:0,frame:None,audio:Vec::new(),changed:false}));
            set_env(environment);set_video(video);set_sample(sample);set_batch(batch);set_poll(poll);set_input(input);init();
            let game=Game{path:ptr::null(),data:rom.as_ptr().cast(),size:rom.len(),meta:ptr::null()};
            if !load(&game){deinit();HOST.with(|c|*c.borrow_mut()=None);return Err("Core rejected ROM".into())}
            let mut info=Av::default();av(&mut info);
            let fps=if info.timing.fps.is_finite()&&info.timing.fps>1.0{info.timing.fps}else{59.7275};
            Ok(Self{_dll:dll,run,unload,deinit,size,serialize,unserialize,mem_size,mem,fps,sample_rate:info.timing.sample_rate})
        }
    }
    pub fn step(&mut self,keys:u16){HOST.with(|c|{if let Some(h)=c.borrow_mut().as_mut(){h.keys=keys;}});unsafe{(self.run)()}}
    pub fn take_output(&mut self)->(Option<Frame>,Vec<i16>){HOST.with(|c|{let mut b=c.borrow_mut();let h=b.as_mut().unwrap();(h.frame.take(),std::mem::take(&mut h.audio))})}
    pub fn option(&mut self,key:&str,value:&str){HOST.with(|c|{if let Some(h)=c.borrow_mut().as_mut(){h.options.insert(key.into(),CString::new(value).unwrap());h.changed=true;}})}
    pub fn state_size(&self)->usize{unsafe{(self.size)()}}
    pub fn snapshot(&self)->Result<Vec<u8>,String>{
        let n=self.state_size();if n==0||n>crate::storage::STATE_MAX{return Err("Unsupported state size".into())}
        let mut data=vec![0;n];if unsafe{(self.serialize)(data.as_mut_ptr().cast(),n)}{Ok(data)}else{Err("Serialization failed".into())}
    }
    pub fn restore(&mut self,data:&[u8])->Result<(),String>{
        if data.len()!=self.state_size()||!unsafe{(self.unserialize)(data.as_ptr().cast(),data.len())}{return Err("State rejected by core".into())}Ok(())
    }
    pub fn battery(&self)->Vec<u8>{unsafe{let n=(self.mem_size)(0);let p=(self.mem)(0);if p.is_null()||n==0||n>1024*1024{vec![]}else{slice::from_raw_parts(p.cast::<u8>(),n).to_vec()}}}
    pub fn set_battery(&mut self,bytes:&[u8])->Result<(),String>{unsafe{
        let n=(self.mem_size)(0);let p=(self.mem)(0);
        if p.is_null()||bytes.is_empty()||bytes.len()>n||n>1024*1024{return Err("Battery save size incompatible".into())}
        ptr::copy_nonoverlapping(bytes.as_ptr(),p.cast(),bytes.len());Ok(())
    }}
}
impl Drop for Core{fn drop(&mut self){unsafe{(self.unload)();(self.deinit)();}HOST.with(|c|*c.borrow_mut()=None);}}

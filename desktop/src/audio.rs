use std::{collections::VecDeque,sync::{Arc,Mutex}};
use cpal::{traits::{DeviceTrait,HostTrait,StreamTrait},SampleFormat,Sample,FromSample,SizedSample,Stream,StreamConfig};

pub struct Audio{
    _stream:Stream,queue:Arc<Mutex<VecDeque<[f32;2]>>>,rate:f64,source:f64,phase:f64
}
impl Audio{
    pub fn new(source:f64)->Result<Self,String>{
        let device=cpal::default_host().default_output_device().ok_or("No audio output")?;
        let supported=device.default_output_config().map_err(|e|e.to_string())?;
        let config=supported.config();
        let queue=Arc::new(Mutex::new(VecDeque::new()));
        let stream=match supported.sample_format(){
            SampleFormat::F32=>build::<f32>(&device,&config,queue.clone()),
            SampleFormat::I16=>build::<i16>(&device,&config,queue.clone()),
            SampleFormat::U16=>build::<u16>(&device,&config,queue.clone()),
            _=>return Err("Unsupported audio format".into())
        }?;
        stream.play().map_err(|e|e.to_string())?;
        let rate=config.sample_rate.0 as f64;
        Ok(Self{_stream:stream,queue,rate,source:if source.is_finite()&&source>0.0{source}else{32768.0},phase:0.0})
    }
    pub fn push(&mut self,data:&[i16],speed:f64){
        if let Ok(mut q)=self.queue.lock(){
            // Bounded latency, simple nearest-sample resampling. FF raises pitch.
            let limit=(self.rate*0.12) as usize;
            for p in data.chunks_exact(2){
                self.phase+=self.rate/(self.source*speed.max(1.0));
                while self.phase>=1.0{
                    self.phase-=1.0;
                    if q.len()>=limit{q.pop_front();}
                    q.push_back([p[0]as f32/32768.0,p[1]as f32/32768.0]);
                }
            }
        }
    }
    pub fn clear(&mut self){if let Ok(mut q)=self.queue.lock(){q.clear();}self.phase=0.0;}
}
fn build<T:SizedSample+FromSample<f32>>(device:&cpal::Device,config:&StreamConfig,queue:Arc<Mutex<VecDeque<[f32;2]>>>)->Result<Stream,String>{
    let channels=config.channels as usize;
    device.build_output_stream(config,move|out:&mut[T],_|{
        if let Ok(mut q)=queue.lock(){
            for frame in out.chunks_mut(channels){
                let [l,r]=q.pop_front().unwrap_or([0.0,0.0]);
                for (i,s) in frame.iter_mut().enumerate(){
                    *s=T::from_sample(if channels==1{(l+r)*0.5}else if i==0{l}else if i==1{r}else{0.0});
                }
            }
        }else{for s in out{*s=T::from_sample(0.0);}}
    },|e|eprintln!("Audio: {e}"),None).map_err(|e|e.to_string())
}

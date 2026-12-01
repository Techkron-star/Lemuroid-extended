#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]
mod core;
mod storage;
mod audio;
use std::{fs,path::{Path,PathBuf},time::{Duration,Instant}};
use eframe::egui::{self,Color32,Key,TextureHandle,TextureOptions};
use gilrs::{Gilrs,Button};
use serde::{Deserialize,Serialize};

const LABELS:[&str;12]=["B","Turbo B","Select","Start","Up","Down","Left","Right","A","Turbo A","L","R"];
const DEFAULT_KEYS:[Key;12]=[Key::Z,Key::V,Key::Backspace,Key::Enter,Key::ArrowUp,Key::ArrowDown,Key::ArrowLeft,Key::ArrowRight,Key::X,Key::C,Key::A,Key::S];
const PAD:[Button;12]=[Button::South,Button::West,Button::Select,Button::Start,Button::DPadUp,Button::DPadDown,Button::DPadLeft,Button::DPadRight,Button::East,Button::North,Button::LeftTrigger,Button::RightTrigger];
#[derive(Clone,Serialize,Deserialize)]
#[serde(default)]
struct Settings{keys:[Key;12],pad:[Button;12],speed:u32,mute_ff:bool,linear:bool,rewind:u32,cpu:u32}
impl Default for Settings{fn default()->Self{Self{keys:DEFAULT_KEYS,pad:PAD,speed:1,mute_ff:true,linear:false,rewind:32,cpu:4}}}
struct App{
    root:PathBuf,dll:PathBuf,core:Option<core::Core>,audio:Option<audio::Audio>,pad:Option<Gilrs>,
    settings:Settings,texture:Option<TextureHandle>,paused:bool,settings_open:bool,bind_key:Option<usize>,bind_pad:Option<usize>,
    title:String,notice:String,rom_dir:Option<PathBuf>,last_battery:Vec<u8>,last_flush:Instant,
    last_tick:Instant,accumulator:f64,rewind_flip:bool,show_help:bool,
}
fn data_dir()->PathBuf{
    // Stable writable directory independent of executable location.
    std::env::var_os("LOCALAPPDATA").map(PathBuf::from).unwrap_or_else(||std::env::temp_dir()).join("RacoonGBA")
}
impl App{
    fn new(cc:&eframe::CreationContext<'_>)->Self{
        let root=data_dir();
        let _=fs::create_dir_all(root.join("bios"));
        let settings=fs::read(root.join("settings.json")).ok().and_then(|b|serde_json::from_slice::<Settings>(&b).ok()).unwrap_or_default();
        let dll=std::env::current_exe().unwrap_or_default().with_file_name("mgba_libretro.dll");
        let mut style=(*cc.egui_ctx.style()).clone();style.visuals=egui::Visuals::dark();
        style.visuals.panel_fill=Color32::from_rgb(20,15,24);
        style.visuals.widgets.active.bg_fill=Color32::from_rgb(143,37,58);
        style.visuals.selection.bg_fill=Color32::from_rgb(139,38,55);
        cc.egui_ctx.set_style(style);
        Self{root,dll,core:None,audio:None,pad:Gilrs::new().ok(),settings,texture:None,paused:false,settings_open:false,bind_key:None,bind_pad:None,title:"No game loaded".into(),notice:"Open a GBA or ZIP ROM. GBAX core is bundled with the CI package.".into(),rom_dir:None,last_battery:vec![],last_flush:Instant::now(),last_tick:Instant::now(),accumulator:0.0,rewind_flip:false,show_help:false}
    }
    fn config(&mut self){match serde_json::to_vec_pretty(&self.settings){Ok(b)=>if let Err(e)=storage::atomic(&self.root.join("settings.json"),&b){self.notice=e.to_string()},Err(e)=>self.notice=e.to_string()}}
    fn flush(&mut self)->Result<(),String>{
        if let (Some(core),Some(dir))=(&self.core,&self.rom_dir){
            let bytes=core.battery();
            if !bytes.is_empty()&&bytes!=self.last_battery{
                storage::atomic(&dir.join("battery.sav"),&bytes).map_err(|e|e.to_string())?;
                self.last_battery=bytes;
            }
        }
        self.last_flush=Instant::now();Ok(())
    }
    fn open_rom(&mut self,path:&Path)->Result<(),String>{
        let rom=storage::rom(path).map_err(|e|e.to_string())?;
        if !self.dll.is_file(){return Err(format!("Missing pinned GBAX core: {}",self.dll.display()))}
        self.flush()?;
        self.audio=None;self.core=None;self.texture=None;self.rom_dir=None;self.title="No game loaded".into();
        let crc=crc32fast::hash(&rom);
        let dir=self.root.join("games").join(format!("{crc:08x}"));
        fs::create_dir_all(&dir).map_err(|e|e.to_string())?;
        let cpu=match self.settings.cpu{1|2|4|8=>self.settings.cpu,_=>4};
        let budget=match self.settings.rewind{0|16|32|64|96=>self.settings.rewind,_=>32};
        let mut core=core::Core::open(&self.dll,&rom,&dir,&self.root.join("bios"),&cpu.to_string(),&budget.to_string())?;
        let save=dir.join("battery.sav");
        if save.exists(){let bytes=storage::bounded(fs::File::open(&save).map_err(|e|e.to_string())?,1024*1024).map_err(|e|e.to_string())?;core.set_battery(&bytes)?;}
        self.last_battery=core.battery();
        self.audio=AudioResult::open(core.sample_rate,&mut self.notice);
        self.title=path.file_name().unwrap_or_default().to_string_lossy().into_owned();
        self.rom_dir=Some(dir);self.core=Some(core);self.paused=false;self.last_tick=Instant::now();self.accumulator=0.0;self.last_flush=Instant::now();self.rewind_flip=false;
        Ok(())
    }
    fn state_path(&self)->Option<PathBuf>{self.rom_dir.as_ref().map(|d|d.join("quick.state"))}
    fn save_to(&mut self,path:&Path)->Result<(),String>{
        let c=self.core.as_ref().ok_or("Load a ROM first")?;
        let state=c.snapshot()?;storage::write_state(path,&state).map_err(|e|e.to_string())?;
        self.notice=format!("Saved {}",path.display());Ok(())
    }
    fn load_from(&mut self,path:&Path)->Result<(),String>{
        let c=self.core.as_mut().ok_or("Load a ROM first")?;
        let bytes=storage::read_state(path,c.state_size()).map_err(|e|e.to_string())?;
        c.restore(&bytes)?;if let Some(a)=&mut self.audio{a.clear();}
        self.accumulator=0.0;self.notice=format!("Restored {}",path.display());Ok(())
    }
    fn quick(&mut self,save:bool){
        if let Some(path)=self.state_path(){let r=if save{self.save_to(&path)}else{self.load_from(&path)};if let Err(e)=r{self.notice=e;}}
    }
    fn rewind(&mut self,seconds:u32){
        if let Some(c)=&mut self.core{
            self.rewind_flip=!self.rewind_flip;
            c.option("mgba_gbax_rewind_command",&format!("{seconds}-{}",if self.rewind_flip{"a"}else{"b"}));
            c.step(0);let _=c.take_output();if let Some(a)=&mut self.audio{a.clear();}
            self.notice=format!("Requested {seconds}s rewind; core may reject if insufficient history or a persistent save crossed.");
        }
    }
    fn import_battery(&mut self,path:&Path)->Result<(),String>{
        let file=storage::bounded(fs::File::open(path).map_err(|e|e.to_string())?,2*1024*1024).map_err(|e|e.to_string())?;
        let bytes=if file.starts_with(&[0x1f,0x8b]){storage::bounded(flate2::read::GzDecoder::new(&file[..]),1024*1024).map_err(|e|e.to_string())?}else{file};
        // Imported battery data must be present before the core's deferred setup.
        // Store it atomically then close the current game; user reopens the same ROM.
        let dir=self.rom_dir.clone().ok_or("Load a ROM first")?;
        if bytes.is_empty()||bytes.len()>128*1024{return Err("Invalid GBA battery size".into())}
        self.flush()?;
        storage::atomic(&dir.join("battery.sav"),&bytes).map_err(|e|e.to_string())?;
        self.audio=None;self.core=None;self.texture=None;self.rom_dir=None;self.last_battery.clear();self.title="No game loaded".into();self.notice="Battery imported. Reopen the same ROM.".into();Ok(())
    }
    fn tick(&mut self,ctx:&egui::Context,keys:u16){
        let now=Instant::now();let dt=now.duration_since(self.last_tick).as_secs_f64().min(0.1);self.last_tick=now;
        if self.paused||self.settings_open||self.core.is_none(){self.accumulator=0.0;if let Some(a)=&mut self.audio{a.clear();}return}
        let c=self.core.as_mut().unwrap();let speed=self.settings.speed;
        let fps=c.fps;let unlimited=speed==0;
        self.accumulator=(self.accumulator+dt*fps*speed.max(1) as f64).min(30.0);
        let count=if unlimited{120}else{self.accumulator.floor()as usize};
        let start=Instant::now();let mut latest=None;
        for _ in 0..count{
            c.step(keys);let (frame,samples)=c.take_output();if frame.is_some(){latest=frame;}
            if let Some(a)=&mut self.audio{
                if unlimited||(speed>1&&self.settings.mute_ff){a.clear()}else{a.push(&samples,speed as f64)}
            }
            if !unlimited{self.accumulator-=1.0;}
            if start.elapsed()>=Duration::from_millis(9){break}
        }
        if let Some(f)=latest{
            let image=egui::ColorImage::from_rgba_unmultiplied([f.width,f.height],&f.pixels);
            let opts=if self.settings.linear{TextureOptions::LINEAR}else{TextureOptions::NEAREST};
            if let Some(t)=&mut self.texture{t.set(image,opts)}else{self.texture=Some(ctx.load_texture("gba",image,opts));}
        }
        if self.last_flush.elapsed()>Duration::from_secs(5){if let Err(e)=self.flush(){self.notice=e;self.last_flush=now;}}
        if unlimited{ctx.request_repaint();}else{ctx.request_repaint_after(Duration::from_millis(if self.accumulator>=1.0{0}else{4}));}
    }
}
struct AudioResult;
impl AudioResult{fn open(rate:f64,notice:&mut String)->Option<audio::Audio>{match audio::Audio::new(rate){Ok(a)=>{*notice="GBAX core loaded".into();Some(a)},Err(e)=>{*notice=format!("Core loaded without audio: {e}");None}}}}

impl eframe::App for App{
    fn update(&mut self,ctx:&egui::Context,_:&mut eframe::Frame){
        let mut keys=0u16;
        if let Some(g)=&mut self.pad{
            while let Some(event)=g.next_event(){
                if let (Some(index),gilrs::EventType::ButtonPressed(button,_))=(self.bind_pad,event.event){
                    self.settings.pad[index]=button;self.bind_pad=None;
                }
            }
            if !self.settings_open{
                for (_,p)in g.gamepads(){if p.is_connected(){for(i,b)in self.settings.pad.iter().enumerate(){if p.is_pressed(*b){keys|=1<<i}}}}
            }
        }
        if let Some(i)=self.bind_key{
            let pressed=ctx.input(|input|input.events.iter().find_map(|e|match e{egui::Event::Key{key,pressed:true,repeat:false,..}=>Some(*key),_=>None}));
            if let Some(k)=pressed{self.settings.keys[i]=k;self.bind_key=None;}
        }
        if !self.settings_open{
            ctx.input(|input|{if input.focused{for(i,k)in self.settings.keys.iter().enumerate(){if input.key_down(*k){keys|=1<<i}}}else{keys=0}});
            if ctx.input(|i|i.key_pressed(Key::F5)){self.quick(true);}
            if ctx.input(|i|i.key_pressed(Key::F8)){self.quick(false);}
        }
        egui::TopBottomPanel::top("top").show(ctx,|ui|{
            ui.horizontal_wrapped(|ui|{
                ui.heading(egui::RichText::new("RACOON GBA").color(Color32::from_rgb(251,89,112)));
                ui.separator();
                if ui.button("Open ROM").clicked(){
                    if let Some(p)=rfd::FileDialog::new().add_filter("GBA ROM",&["gba","zip"]).pick_file(){
                        if let Err(e)=self.open_rom(&p){self.notice=e;}
                    }
                }
                let loaded=self.core.is_some();
                if ui.add_enabled(loaded,egui::Button::new(if self.paused{"Resume"}else{"Pause"})).clicked(){self.paused=!self.paused;}
                if ui.add_enabled(loaded,egui::Button::new("Quick save")).clicked(){self.quick(true);}
                if ui.add_enabled(loaded,egui::Button::new("Quick load")).clicked(){self.quick(false);}
                ui.menu_button("States / saves",|ui|{
                    if ui.add_enabled(loaded,egui::Button::new("Export state")).clicked(){
                        if let Some(p)=rfd::FileDialog::new().set_file_name("game.state").save_file(){if let Err(e)=self.save_to(&p){self.notice=e;}}
                    }
                    if ui.add_enabled(loaded,egui::Button::new("Import state")).clicked(){
                        if let Some(p)=rfd::FileDialog::new().pick_file(){if let Err(e)=self.load_from(&p){self.notice=e;}}
                    }
                    if ui.add_enabled(loaded,egui::Button::new("Import battery save (reopen ROM)")).clicked(){
                        if let Some(p)=rfd::FileDialog::new().pick_file(){if let Err(e)=self.import_battery(&p){self.notice=e;}}
                    }
                });
                ui.menu_button("Rewind",|ui|{for s in [5,10,20]{if ui.add_enabled(loaded&&self.settings.rewind>0,egui::Button::new(format!("{s}s"))).clicked(){self.rewind(s);}}});
                egui::ComboBox::from_id_salt("ff").selected_text(if self.settings.speed==0{"Unlimited".into()}else{format!("{}x",self.settings.speed)}).show_ui(ui,|ui|{
                    for s in [1,2,4,8,16,0]{ui.selectable_value(&mut self.settings.speed,s,if s==0{"Unlimited".into()}else{format!("{s}x")});}
                });
                if ui.button("Settings").clicked(){self.settings_open=!self.settings_open;}
                if ui.button("Help").clicked(){self.show_help=!self.show_help;}
            });
        });
        if self.show_help{
            let mut open=true;
            egui::Window::new("About Racoon Desktop").open(&mut open).show(ctx,|ui|{
                ui.label("Native Rust frontend • mGBA GBAX Libretro • Windows x64");
                ui.label("F5 quick save / F8 quick load. Native rewind is measured in emulated seconds.");
                ui.label(format!("Data: {}",self.root.display()));
                ui.label("SAVX files: close both emulators, copy both gbax-CRC.savx.0/.1 files into games/CRC before opening the ROM.");
                ui.label("Use the same exact ROM and compatible GBAX core for Android state imports.");
            });self.show_help=open;
        }
        if self.settings_open{
            let mut open=true;let mut save=false;
            egui::Window::new("Settings").open(&mut open).show(ctx,|ui|{
                ui.checkbox(&mut self.settings.mute_ff,"Mute fast-forward");
                ui.checkbox(&mut self.settings.linear,"Linear filter (off = sharp pixels)");
                egui::ComboBox::from_id_salt("cpu").selected_text(format!("GBAX CPU {}x (next ROM)",self.settings.cpu)).show_ui(ui,|ui|{for x in [1,2,4,8]{ui.selectable_value(&mut self.settings.cpu,x,format!("{x}x"));}});
                let old=self.settings.rewind;
                egui::ComboBox::from_id_salt("budget").selected_text(format!("Rewind {} MiB",old)).show_ui(ui,|ui|{for x in [0,16,32,64,96]{ui.selectable_value(&mut self.settings.rewind,x,format!("{x} MiB"));}});
                if old!=self.settings.rewind{if let Some(c)=&mut self.core{c.option("mgba_gbax_rewind_budget",&self.settings.rewind.to_string());}}
                egui::Grid::new("controls").show(ui,|ui|{for(i,label)in LABELS.iter().enumerate(){
                    ui.label(*label);
                    if ui.button(if self.bind_key==Some(i){"Press key".into()}else{format!("{:?}",self.settings.keys[i])}).clicked(){self.bind_key=Some(i);self.bind_pad=None;}
                    if ui.button(if self.bind_pad==Some(i){"Press button".into()}else{format!("{:?}",self.settings.pad[i])}).clicked(){self.bind_pad=Some(i);self.bind_key=None;}
                    ui.end_row();
                }});
                if ui.button("Restore defaults").clicked(){self.settings=Settings::default();self.bind_key=None;self.bind_pad=None;if let Some(c)=&mut self.core{c.option("mgba_gbax_rewind_budget",&self.settings.rewind.to_string());}}
                if ui.button("Save and close").clicked(){save=true;}
            });
            if !open||save{self.settings_open=false;self.bind_key=None;self.bind_pad=None;self.config();}
            ctx.request_repaint_after(Duration::from_millis(30));
        }
        self.tick(ctx,keys);
        egui::TopBottomPanel::bottom("status").show(ctx,|ui|{ui.label(format!("{} | {}",self.title,self.notice));});
        egui::CentralPanel::default().show(ctx,|ui|{
            if let Some(t)=&self.texture{
                let avail=ui.available_size();let original=t.size_vec2();
                let scale=(avail.x/original.x).min(avail.y/original.y).max(0.01);
                let size=original*scale;let rect=egui::Rect::from_center_size(ui.available_rect_before_wrap().center(),size);
                ui.put(rect,egui::Image::new(t).fit_to_exact_size(size));
            }else{
                ui.centered_and_justified(|ui|{ui.label(egui::RichText::new("Racoon GBA  •  GBAX").size(26).color(Color32::from_rgb(218,89,107)));});
            }
        });
    }
}
impl Drop for App{fn drop(&mut self){if let Err(e)=self.flush(){eprintln!("Battery save: {e}");}self.config();}}
fn main()->eframe::Result{
    let options=eframe::NativeOptions{renderer:eframe::Renderer::Wgpu,viewport:egui::ViewportBuilder::default().with_inner_size([1000.0,700.0]).with_min_inner_size([480.0,320.0]),..Default::default()};
    eframe::run_native("Racoon GBA Desktop",options,Box::new(|cc|Ok(Box::new(App::new(cc)))))
}

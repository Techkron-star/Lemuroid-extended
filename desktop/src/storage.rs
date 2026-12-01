use std::{fs::{self,File}, io::{self,Read,Write},path::Path};
use flate2::{read::GzDecoder,write::GzEncoder,Compression};

pub const ROM_MAX:usize=128*1024*1024;
pub const STATE_MAX:usize=4+164+0x61000+1024*(65536+4);
const MIN_PAYLOAD:usize=164+0x61000;

pub fn bounded(r:impl Read, limit:usize)->io::Result<Vec<u8>>{
    let mut bytes=Vec::new();
    r.take(limit as u64+1).read_to_end(&mut bytes)?;
    if bytes.len()>limit {return Err(io::Error::other("Size limit exceeded"))}
    Ok(bytes)
}
pub fn rom(path:&Path)->Result<Vec<u8>,Box<dyn std::error::Error>>{
    let file=File::open(path)?;
    let bytes=if path.extension().and_then(|x|x.to_str()).is_some_and(|x|x.eq_ignore_ascii_case("zip")){
        let mut archive=zip::ZipArchive::new(file)?;
        if archive.len()>256{return Err("Too many ZIP entries".into())}
        let mut selected=None;
        for i in 0..archive.len(){
            let entry=archive.by_index(i)?;
            if !entry.is_file() || !entry.name().to_ascii_lowercase().ends_with(".gba"){continue}
            if entry.enclosed_name().is_none(){return Err("Unsafe ZIP entry".into())}
            if selected.is_some(){return Err("ZIP must contain exactly one GBA ROM".into())}
            selected=Some(bounded(entry,ROM_MAX)?);
        }
        selected.ok_or("ZIP contains no GBA ROM")?
    }else{bounded(file,ROM_MAX)?};
    if bytes.len()<192 || bytes[0xb2]!=0x96{return Err("Invalid GBA header".into())}
    Ok(bytes)
}

pub fn atomic(path:&Path,bytes:&[u8])->io::Result<()>{
    let dir=path.parent().ok_or_else(||io::Error::other("No parent directory"))?;
    fs::create_dir_all(dir)?;
    let mut temp=tempfile::NamedTempFile::new_in(dir)?;
    temp.write_all(bytes)?;
    temp.as_file().sync_all()?;
    temp.persist(path).map_err(|e|e.error)?;
    Ok(())
}

fn payload_len(bytes:&[u8])->io::Result<Option<usize>>{
    if bytes.get(4..12)!=Some(b"GBAXST01".as_slice()){return Ok(None)}
    let len=u32::from_le_bytes(bytes[..4].try_into().unwrap()) as usize;
    if !(MIN_PAYLOAD..=STATE_MAX-4).contains(&len)||bytes.len()<4+len{
        return Err(io::Error::other("Invalid GBAX length"))
    }
    Ok(Some(len))
}
pub fn write_state(path:&Path,bytes:&[u8])->io::Result<()>{
    let mut gzip=GzEncoder::new(Vec::new(),Compression::fast());
    if let Some(n)=payload_len(bytes)?{
        gzip.write_all(b"NEBSTATE")?;
        gzip.write_all(&bytes[..4+n])?;
    }else{gzip.write_all(bytes)?}
    atomic(path,&gzip.finish()?)
}
pub fn read_state(path:&Path,expected:usize)->io::Result<Vec<u8>>{
    if expected==0||expected>STATE_MAX{return Err(io::Error::other("Unsupported state size"))}
    let file=fs::read(path)?;
    if file.len()>STATE_MAX+1024*1024{return Err(io::Error::other("State file too large"))}
    let mut bytes=if file.starts_with(&[0x1f,0x8b]){
        bounded(GzDecoder::new(&file[..]),STATE_MAX+8)?
    }else{file};
    if bytes.starts_with(b"NEBSTATE"){
        bytes.drain(..8);
        let n=payload_len(&bytes)?.ok_or_else(||io::Error::other("Missing GBAX marker"))?;
        if bytes.len()!=4+n||expected!=STATE_MAX{return Err(io::Error::other("Incompatible compact state"))}
        bytes.resize(expected,0);
    }
    if bytes.len()!=expected{return Err(io::Error::other("State length mismatch"))}
    payload_len(&bytes)?;
    Ok(bytes)
}

#[cfg(test)]
mod tests{
    use super::*;
    #[test] fn compact_roundtrip(){
        let dir=tempfile::tempdir().unwrap();
        let path=dir.path().join("quick.state");
        let mut bytes=vec![0;STATE_MAX];
        bytes[..4].copy_from_slice(&(MIN_PAYLOAD as u32).to_le_bytes());
        bytes[4..12].copy_from_slice(b"GBAXST01");
        bytes[MIN_PAYLOAD+3]=42;
        write_state(&path,&bytes).unwrap();
        assert_eq!(read_state(&path,STATE_MAX).unwrap(),bytes);
        assert!(read_state(&path,16).is_err());
    }
    #[test] fn rejects_oversized_stream(){assert!(bounded(&[1,2,3][..],2).is_err());}
    #[test] fn raw_state_roundtrip(){
        let dir=tempfile::tempdir().unwrap();let path=dir.path().join("state");
        write_state(&path,&[3;256]).unwrap();assert_eq!(read_state(&path,256).unwrap(),vec![3;256]);
    }
}

//! The source files: download each once into the cache folder, then keep it open.

use crate::Result;
use crate::geotiff::GeoTiff;
use std::collections::HashMap;
use std::fs;
use std::path::PathBuf;
use std::process::Command;

const BASE: &str = "https://prd-tnm.s3.amazonaws.com/StagedProducts/Elevation/";

pub struct Cache {
    dir: PathBuf,
    open: HashMap<String, GeoTiff>, // by path under BASE
}

impl Cache {
    pub fn new(dir: PathBuf) -> Cache {
        Cache {
            dir,
            open: HashMap::new(),
        }
    }

    /// The opened file for `BASE + rel`, or `None` if the server has no such file.
    pub fn get(&mut self, rel: &str) -> Result<Option<&mut GeoTiff>> {
        if !self.open.contains_key(rel) {
            let Some(path) = self.fetch(rel)? else {
                return Ok(None);
            };
            self.open.insert(rel.to_string(), GeoTiff::open(&path)?);
        }
        Ok(self.open.get_mut(rel))
    }

    fn fetch(&self, rel: &str) -> Result<Option<PathBuf>> {
        let name = rel.rsplit('/').next().unwrap_or(rel); // the part after the last '/'
        let path = self.dir.join(name);
        if path.exists() {
            return Ok(Some(path));
        }
        // Remember "no such file" so we do not ask the server again for every tile.
        let missing = self.dir.join(format!("{name}.missing"));
        if missing.exists() {
            return Ok(None);
        }
        fs::create_dir_all(&self.dir)?;
        // Download under another name and rename at the end, so a half-finished download is
        // never mistaken for a good file. The process id keeps two running copies apart.
        let part = self.dir.join(format!("{name}.{}.part", std::process::id()));
        eprintln!("downloading {name}");
        let url = format!("{BASE}{rel}");
        let done = Command::new("curl")
            .args(["-sS", "--retry", "3", "-w", "%{http_code}", "-o"])
            .arg(&part)
            .arg(&url)
            .output()?; // `output` captures curl's stdout, so it cannot mix with ours
        let status = String::from_utf8_lossy(&done.stdout).into_owned();
        if done.status.success() && status == "200" {
            fs::rename(&part, &path)?;
            return Ok(Some(path));
        }
        let _ = fs::remove_file(&part); // fine if there is nothing to remove
        if done.status.success() && (status == "403" || status == "404") {
            fs::write(&missing, "")?;
            return Ok(None);
        }
        let why = String::from_utf8_lossy(&done.stderr);
        Err(format!("download failed (HTTP {status}): {url} {}", why.trim()).into())
    }
}

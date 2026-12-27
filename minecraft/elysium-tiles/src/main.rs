//! Makes elevation, water and land cover tiles of the real Earth for the 1:1 world. See README.md.

mod cache;
mod cover;
mod creeks;
mod frame;
mod geotiff;
mod heights;
mod remote;
mod rise;
mod tile;
mod water;
mod wet;

use std::collections::HashMap;
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicUsize, Ordering};
use std::sync::{Arc, Mutex};
use std::time::Instant;
use tile::Maker;

pub type Result<T> = std::result::Result<T, Box<dyn std::error::Error>>;

const USAGE: &str = "usage:
  elysium-tiles area --out DIR --levels 0,1,2 --at X,Z --size BLOCKS   tiles around a block, as files
  elysium-tiles list FILE --out DIR                                    the tiles in a list, one `level tx tz` a line
  elysium-tiles http --port 8080                                      a web server that makes tiles
  elysium-tiles block LON LAT                                         where a place is in the world
options: --cache DIR (downloads), --data URL_OR_DIR (our water cells), --threads N, --cover (area: land cover too)";

fn main() -> Result<()> {
    let mut words = Vec::new();
    let mut options: HashMap<String, String> = HashMap::new();
    let mut args = std::env::args().skip(1).peekable();
    while let Some(arg) = args.next() {
        match arg.strip_prefix("--") {
            Some("cover") => drop(options.insert("cover".into(), String::new())),
            Some(name) => drop(options.insert(name.into(), args.next().ok_or(USAGE)?)),
            None => words.push(arg),
        }
    }
    let option = |name: &str, or: &str| options.get(name).cloned().unwrap_or(or.to_string());
    let env = |name: &str| std::env::var(name).unwrap_or_default();
    let threads: usize = option("threads", "8").parse()?;
    let web = remote::Web::new(
        PathBuf::from(option("cache", "dem-cache")),
        option("data", &env("EARTH_DATA_URL")),
        env("EARTH_TOKEN"),
    );
    let new_maker = || Maker::new(heights::Heights::new(Arc::new(web)));

    match words.first().map(String::as_str) {
        Some("area") => {
            let levels = option("levels", "0").split(',').map(str::parse).collect::<std::result::Result<Vec<u8>, _>>()?;
            let at = option("at", "").split(',').map(str::parse).collect::<std::result::Result<Vec<f64>, _>>()?;
            let [x, z] = at[..] else { return Err(USAGE.into()) };
            let half = option("size", "0").parse::<f64>()? / 2.0;
            let mut jobs = Vec::new();
            for level in levels {
                let size = f64::from(512 << (2 * level));
                let span = |v: f64| ((v - half) / size).floor() as i32..=((v + half) / size).floor() as i32;
                for tz in span(z) {
                    jobs.extend(span(x).map(|tx| (level, tx, tz)));
                }
            }
            let cover = options.contains_key("cover");
            area(&new_maker(), &jobs, Path::new(&option("out", "tiles")), threads, cover)
        }
        Some("list") if words.len() == 2 => {
            let mut jobs = Vec::new();
            for line in std::fs::read_to_string(&words[1])?.lines() {
                let mut n = line.split_whitespace().map(str::parse::<i32>);
                let mut next = || n.next().ok_or(USAGE);
                jobs.push((next()?? as u8, next()??, next()??));
            }
            let cover = options.contains_key("cover");
            area(&new_maker(), &jobs, Path::new(&option("out", "tiles")), threads, cover)
        }
        Some("http") => serve(&new_maker(), &option("port", "8080"), threads),
        Some("block") if words.len() == 3 => {
            let (x, z) = frame::Frame::world().to_block(words[1].parse()?, words[2].parse()?);
            println!("{x:.1} {z:.1}");
            Ok(())
        }
        _ => Err(USAGE.into()),
    }
}

/// Make a list of tiles as files, several at once. Tiles that exist already are left alone.
fn area(maker: &Maker, jobs: &[(u8, i32, i32)], out: &Path, threads: usize, cover: bool) -> Result<()> {
    let (next, start, failures) = (AtomicUsize::new(0), Instant::now(), Mutex::new(Vec::new()));
    let bytes = AtomicUsize::new(0);
    let one = |&(level, tx, tz): &(u8, i32, i32)| -> std::result::Result<(), String> {
        let folder = out.join(level.to_string());
        std::fs::create_dir_all(&folder).map_err(|e| e.to_string())?;
        for ending in ["elt", "elc"] {
            let path = folder.join(format!("{tx}_{tz}.{ending}"));
            if path.exists() || (ending == "elc" && !(cover && level >= 2)) {
                continue;
            }
            let file = make(maker, level, tx, tz, ending)?;
            bytes.fetch_add(file.len(), Ordering::Relaxed);
            std::fs::write(&path, file).map_err(|e| e.to_string())?;
        }
        Ok(())
    };
    std::thread::scope(|scope| {
        for _ in 0..threads {
            scope.spawn(|| {
                while let Some(job) = jobs.get(next.fetch_add(1, Ordering::Relaxed)) {
                    if let Err(e) = one(job) {
                        failures.lock().unwrap().push(format!("{job:?}: {e}"));
                    }
                }
            });
        }
    });
    let (mb, seconds) = (bytes.into_inner() as f64 / 1e6, start.elapsed().as_secs_f64());
    println!("{} tiles, {mb:.1} MB, {seconds:.1} s", jobs.len());
    let failures = failures.into_inner().unwrap();
    if failures.is_empty() { Ok(()) } else { Err(failures.join("\n").into()) }
}

fn make(maker: &Maker, level: u8, tx: i32, tz: i32, ending: &str) -> std::result::Result<Vec<u8>, String> {
    match ending {
        "elt" => maker.tile(level, tx, tz),
        _ => cover::file(&maker.heights, level, tx, tz),
    }
}

/// `/{level}/{tx}_{tz}.elt` (or `.elc`) -> its parts.
fn parse_path(path: &str) -> Option<(u8, i32, i32, &str)> {
    let (level, file) = path.strip_prefix('/')?.split_once('/')?;
    let (name, ending) = file.split_once('.')?;
    let (tx, tz) = name.split_once('_')?;
    let level = level.parse().ok().filter(|l| *l <= 4)?;
    let known = ending == "elt" || (ending == "elc" && level >= 2);
    known.then_some((level, tx.parse().ok()?, tz.parse().ok()?, ending))
}

fn serve(maker: &Maker, port: &str, threads: usize) -> Result<()> {
    let server = tiny_http::Server::http(format!("0.0.0.0:{port}")).map_err(|e| e.to_string())?;
    std::thread::scope(|scope| {
        for _ in 0..threads {
            scope.spawn(|| {
                for request in server.incoming_requests() {
                    let (status, body) = match (request.url(), parse_path(request.url())) {
                        ("/health", _) => (200, b"ok".to_vec()),
                        (_, None) => (404, b"no such tile".to_vec()),
                        (url, Some((level, tx, tz, ending))) => {
                            let start = Instant::now();
                            let made = make(maker, level, tx, tz, ending);
                            eprintln!("{url} {} ms {:?}", start.elapsed().as_millis(), made.as_ref().err());
                            match made {
                                Ok(file) => (200, file),
                                Err(e) => (500, e.into_bytes()),
                            }
                        }
                    };
                    // The other side may have hung up; that is no problem of ours.
                    let _ = request.respond(tiny_http::Response::from_data(body).with_status_code(status));
                }
            });
        }
    });
    Ok(())
}

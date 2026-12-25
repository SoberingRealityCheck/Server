//! 1 block = 1 metre elevation tiles for the Grand Teton experiment, made one at a time.
//! A port of python/teton_tiles.py; the output must be the same bytes after gunzip.

mod geotiff; // reading one GeoTIFF
mod source; // downloading and keeping the source files
mod tile; // building one output tile
mod utm; // map grid -> longitude/latitude

use std::io::{BufRead, Write};
use std::path::PathBuf;

/// Every function that can fail returns this. `?` passes the error up to the caller.
/// `Box<dyn Error>` means "any kind of error".
pub type Result<T> = std::result::Result<T, Box<dyn std::error::Error>>;

const USAGE: &str = "usage:
  elysium-tiles --out DIR [--cache DIR] [--west E] [--north N] [--nx N] [--ny N] --tile IX,IY
  elysium-tiles serve --out DIR [the same options, without --tile]";

fn main() {
    if let Err(e) = run() {
        eprintln!("error: {e}");
        std::process::exit(1);
    }
}

fn run() -> Result<()> {
    // The defaults are the same as in the Python.
    let mut area = tile::Area {
        west: 509770,
        north: 4854411,
        nx: 44,
        ny: 39,
    };
    let mut out: Option<PathBuf> = None; // `Option` = maybe a value, maybe `None`
    let mut cache = PathBuf::from("dem-cache");
    let mut wanted: Option<(i64, i64)> = None;
    let mut serve = false;

    let mut args = std::env::args().skip(1); // skip the program's own name
    while let Some(arg) = args.next() {
        if arg == "serve" {
            serve = true;
            continue;
        }
        // Every other option is followed by its value.
        let value = args.next().ok_or(USAGE)?;
        match arg.as_str() {
            "--out" => out = Some(value.into()),
            "--cache" => cache = value.into(),
            "--west" => area.west = value.parse()?,
            "--north" => area.north = value.parse()?,
            "--nx" => area.nx = value.parse()?,
            "--ny" => area.ny = value.parse()?,
            "--tile" => wanted = Some(parse_pair(&value, ',')?),
            _ => return Err(USAGE.into()),
        }
    }
    let out = out.ok_or(USAGE)?;
    let mut builder = tile::Builder::new(area, out, source::Cache::new(cache))?;

    match (serve, wanted) {
        (false, Some((ix, iy))) => println!("{}", builder.tile(ix, iy)?.display()),
        (true, None) => serve_stdin(&mut builder)?,
        _ => return Err(USAGE.into()),
    }
    Ok(())
}

/// Read "IX IY" lines until stdin closes. Each line gets exactly one line back on stdout:
/// the tile's path, or "ERROR ..." so the caller is never left waiting.
fn serve_stdin(builder: &mut tile::Builder) -> Result<()> {
    let mut stdout = std::io::stdout();
    for line in std::io::stdin().lock().lines() {
        let line = line?;
        match parse_pair(line.trim(), ' ').and_then(|(ix, iy)| builder.tile(ix, iy)) {
            Ok(path) => writeln!(stdout, "{}", path.display())?,
            Err(e) => writeln!(stdout, "ERROR {}", e.to_string().replace('\n', " "))?,
        }
        stdout.flush()?; // without this the reply could sit in a buffer
    }
    Ok(())
}

/// "3,4" or "3 4" -> (3, 4)
fn parse_pair(text: &str, separator: char) -> Result<(i64, i64)> {
    let (a, b) = text.split_once(separator).ok_or("expected two numbers")?;
    Ok((a.trim().parse()?, b.trim().parse()?))
}

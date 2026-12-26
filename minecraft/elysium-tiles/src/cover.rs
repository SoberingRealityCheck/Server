//! Land cover (trees, grass, water...) from ESA WorldCover 2021, a 10 m map of the world's land.
//! CC BY 4.0, (c) ESA WorldCover project, contains modified Copernicus Sentinel data (2021).

use crate::geotiff::PixelReader;
use crate::heights::{Heights, Window};
use std::io::Write;

const URL: &str = "https://esa-worldcover.s3.eu-central-1.amazonaws.com/v200/2021/map/ESA_WorldCover_10m_2021_v200_";
const TREES: u8 = 10;
pub const WATER: u8 = 80;
const MARSH: [u8; 2] = [90, 95]; // reeds and sedges, mangroves
const OTHER: [u8; 10] = [20, 30, 40, 50, 60, 70, 80, 90, 95, 100];

/// The class at each place, 0 where there is no map (open sea).
fn classes(h: &Heights, lonlats: &[(f64, f64)], metres: f64) -> Result<Vec<u8>, String> {
    // Files are 3 x 3 degree sheets named by their south-west corner.
    let corner = |p: &(f64, f64)| ((p.0 / 3.0).floor() as i32 * 3, (p.1 / 3.0).floor() as i32 * 3);
    let mut sheets: Vec<(i32, i32)> = Vec::new();
    let mut files = Vec::new();
    for p in lonlats {
        if sheets.last() != Some(&corner(p)) && !sheets.contains(&corner(p)) {
            let (lon, lat) = corner(p);
            let lon = if lon < -180 { lon + 360 } else { lon };
            let (ew, ns) = (if lon < 0 { 'W' } else { 'E' }, if lat < 0 { 'S' } else { 'N' });
            files.push(h.file(format!("{URL}{ns}{:02}{ew}{:03}_Map.tif", lat.abs(), lon.abs()))?);
            sheets.push(corner(p));
        }
    }
    let mut readers: Vec<Option<(_, PixelReader)>> = files
        .iter()
        .map(|f| f.as_ref().map(|f| (f.copy_for(metres / 111_320.0), f)))
        .map(|f| f.map(|(copy, f)| ((f, copy), f.reader(copy, &h.chunks))))
        .collect();
    let mut out = Vec::with_capacity(lonlats.len());
    for p in lonlats {
        let i = sheets.iter().position(|s| *s == corner(p)).unwrap();
        out.push(match &mut readers[i] {
            Some(((file, copy), reader)) => {
                let (c, r) = file.place(copy, if p.0 < -180.0 { p.0 + 360.0 } else { p.0 }, p.1);
                reader.class(c as i64, r as i64)?
            }
            None => 0,
        });
    }
    Ok(out)
}

/// Share of water around each pixel of a window, 0..1, with the map's square pixels smoothed off.
pub fn water_share(h: &Heights, w: &Window) -> Result<Vec<f32>, String> {
    share_of(h, w, &[WATER])
}

/// The same for marsh.
pub fn marsh_share(h: &Heights, w: &Window) -> Result<Vec<f32>, String> {
    share_of(h, w, &MARSH)
}

fn share_of(h: &Heights, w: &Window, wanted: &[u8]) -> Result<Vec<f32>, String> {
    let at = w.positions(|x, z| h.frame.to_lonlat(x, z));
    let wet: Vec<f32> =
        classes(h, &at, w.spacing)?.iter().map(|&c| if wanted.contains(&c) { 1.0 } else { 0.0 }).collect();
    let reach = (7.0 / w.spacing).round() as usize;
    Ok(if reach == 0 { wet } else { crate::water::average(&wet, w.size, reach, |_| true) })
}

/// The `.elc` file for a tile: tree cover 0..255, then the commonest other class.
pub fn file(h: &Heights, level: u8, tx: i32, tz: i32) -> Result<Vec<u8>, String> {
    const SUB: usize = 2; // samples per pixel each way
    let spacing = f64::from(1 << (2 * level));
    let size = 512 * SUB;
    let w = Window {
        x0: tx as f64 * 512.0 * spacing,
        z0: tz as f64 * 512.0 * spacing,
        spacing: spacing / SUB as f64,
        size,
    };
    let kinds = classes(h, &w.positions(|x, z| h.frame.to_lonlat(x, z)), w.spacing)?;
    let (mut trees, mut others) = (Vec::with_capacity(512 * 512), Vec::with_capacity(512 * 512));
    for i in 0..512 * 512 {
        let corner = (i / 512 * size + i % 512) * SUB;
        let mut four = [0; SUB * SUB];
        for (k, kind) in four.iter_mut().enumerate() {
            *kind = kinds[corner + k / SUB * size + k % SUB];
        }
        let count = |class: u8| four.iter().filter(|&&k| k == class).count();
        trees.push((count(TREES) * 255 / four.len()) as u8);
        let best = OTHER.iter().rev().max_by_key(|&&c| count(c)).unwrap();
        others.push(if count(*best) > 0 { *best } else { 0 });
    }
    let mut out = Vec::from(*b"ELC1");
    out.extend([level, 0, 0, 0]);
    out.extend(tx.to_le_bytes());
    out.extend(tz.to_le_bytes());
    let mut zip = flate2::write::ZlibEncoder::new(out, flate2::Compression::new(7));
    zip.write_all(&trees).and_then(|_| zip.write_all(&others)).map_err(|e| e.to_string())?;
    zip.finish().map_err(|e| e.to_string())
}

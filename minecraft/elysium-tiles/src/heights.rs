//! Ground heights at any place, from the best source there is.
//!
//! Sources, best first: USGS 1 m lidar (many projects, some overlapping), Canada's 1 m and 2 m
//! lidar, USGS 10 m for the whole US, Canada's 30 m, and a worldwide picture set (about 30 m on
//! land, coarser under the sea). Where a source
//! ends or has a hole, the next one takes over across a soft edge, so there is no step.

use crate::cache::Cache;
use crate::frame::{Frame, to_utm, to_web};
use crate::geotiff::{Chunks, GeoTiff, PixelReader};
use crate::remote::Web;
use std::collections::HashMap;
use std::io::Read;
use std::sync::Arc;

const USGS: &str = "https://prd-tnm.s3.amazonaws.com/StagedProducts/Elevation/";
const CANADA: &str = "https://canelevation-dem.s3.ca-central-1.amazonaws.com/";
const WORLD: &str = "https://s3.amazonaws.com/elevation-tiles-prod/terrarium/";
const WORLD_ZOOM: i32 = 13; // about 14 m a pixel at 43 N; finer adds nothing outside the US
/// Width of the soft edge between two sources, in pixels.
pub const FEATHER: usize = 24;

/// A square of pixels: the tile and some margin around it.
#[derive(Clone, Copy)]
pub struct Window {
    pub x0: f64, // block at the corner of the first pixel
    pub z0: f64,
    pub spacing: f64,
    pub size: usize,
}

impl Window {
    /// Work out `f(block x, block z)` for every pixel. Map maths is slow and very smooth, so it is
    /// done at every 16th pixel and filled in with straight lines (off by under 1/500 of a pixel).
    pub fn positions(&self, f: impl Fn(f64, f64) -> (f64, f64)) -> Vec<(f64, f64)> {
        const STEP: usize = 16;
        let n = self.size.div_ceil(STEP) + 1;
        let at = |k: usize| (k * STEP) as f64 + 0.5;
        let nodes: Vec<(f64, f64)> = (0..n * n)
            .map(|k| f(self.x0 + at(k % n) * self.spacing, self.z0 + at(k / n) * self.spacing))
            .collect();
        let mix = |a: (f64, f64), b: (f64, f64), t: f64| (a.0 + (b.0 - a.0) * t, a.1 + (b.1 - a.1) * t);
        let mut out = Vec::with_capacity(self.size * self.size);
        for row in 0..self.size {
            let (j, v) = (row / STEP * n, (row % STEP) as f64 / STEP as f64);
            for col in 0..self.size {
                let (i, u) = (col / STEP + j, (col % STEP) as f64 / STEP as f64);
                out.push(mix(mix(nodes[i], nodes[i + 1], u), mix(nodes[i + n], nodes[i + n + 1], u), v));
            }
        }
        out
    }
}

enum Layer {
    Lidar { zone: i32, files: Vec<Arc<GeoTiff>> },
    /// Canada's lidar, joined up in sheets of 500 km. The number is its pixel size, 1 or 2 m.
    CanadaLidar(u16),
    Usgs10,
    Canada30,
    World,
}

impl Layer {
    /// How fine it really is, in metres.
    fn detail(&self) -> u16 {
        match self {
            Layer::Lidar { .. } => 1,
            Layer::CanadaLidar(metres) => *metres,
            Layer::Usgs10 => 10,
            Layer::Canada30 | Layer::World => WORLD_DETAIL,
        }
    }
}

pub struct Ground {
    pub heights: Vec<f32>,
    /// Real detail of the source at each pixel, in metres.
    pub detail: Vec<u16>,
}

const SEA_ZOOM: i32 = 7;
pub const WORLD_DETAIL: u16 = 30;

type Picture = Option<Arc<Vec<f32>>>;

pub struct Heights {
    pub frame: Frame,
    canada: Frame,
    pub web: Arc<Web>,
    /// (UTM zone, x, y) of a 10 km square -> lidar files, newest first.
    lidar: HashMap<(i32, i32, i32), Vec<&'static str>>,
    files: Cache<String, Option<Arc<GeoTiff>>>,
    pub chunks: Chunks,
    pictures: Cache<(i32, i64, i64), Picture>,
}

impl Heights {
    pub fn new(web: Arc<Web>) -> Heights {
        let mut text = String::new();
        flate2::read::GzDecoder::new(&include_bytes!("lidar.txt.gz")[..])
            .read_to_string(&mut text)
            .expect("the lidar list is part of the program");
        let mut lidar: HashMap<_, Vec<&'static str>> = HashMap::new();
        for line in Box::leak(text.into_boxed_str()).lines() {
            let mut parts = line.splitn(4, ' ');
            let mut number = || parts.next().unwrap().parse::<i32>().unwrap();
            let key = (number(), number(), number());
            lidar.entry(key).or_default().push(parts.next().unwrap());
        }
        Heights {
            frame: Frame::world(),
            canada: Frame::canada(),
            web,
            lidar,
            files: Cache::new(2000),
            chunks: Cache::new(1200), // about 1 MB each
            pictures: Cache::new(1000), // 256 KB each
        }
    }

    pub fn file(&self, url: String) -> Result<Option<Arc<GeoTiff>>, String> {
        self.files.get(&url, || Ok(GeoTiff::open(&self.web, &url)?.map(Arc::new)))
    }

    /// Lidar projects near these places, newest first.
    fn lidar_layers(&self, lonlats: &[(f64, f64)]) -> Result<Vec<Layer>, String> {
        let zone_of = |lon: f64| ((lon + 180.0) / 6.0) as i32 + 1;
        let first = lonlats.iter().map(|p| zone_of(p.0)).min().unwrap() - 1;
        let last = lonlats.iter().map(|p| zone_of(p.0)).max().unwrap() + 1;
        // project and zone -> files, keeping the order in which projects turn up
        let mut found: Vec<((&str, i32), Vec<&str>)> = Vec::new();
        for zone in first..=last {
            let mut cells: Vec<(i32, i32)> = Vec::new();
            for &(lon, lat) in lonlats {
                let (e, n) = to_utm(lon, lat, zone);
                let cell = ((e / 1e4).floor() as i32, (n / 1e4).ceil() as i32);
                if !cells.contains(&cell) {
                    cells.push(cell);
                }
            }
            for (x, y) in cells {
                for path in self.lidar.get(&(zone, x, y)).into_iter().flatten() {
                    let key = (path.split('/').next().unwrap(), zone);
                    match found.iter_mut().find(|f| f.0 == key) {
                        Some(f) => f.1.push(path),
                        None => found.push((key, vec![path])),
                    }
                }
            }
        }
        // Newest first overall: the year is in most project names; ties keep the list's order.
        found.sort_by_key(|f| std::cmp::Reverse(year(f.0.0)));
        let mut layers = Vec::new();
        for ((_, zone), paths) in found {
            let mut files = Vec::new();
            for path in paths {
                files.extend(self.file(format!("{USGS}1m/Projects/{path}"))?);
            }
            layers.push(Layer::Lidar { zone, files });
        }
        Ok(layers)
    }

    /// Where a layer keeps the height of this place.
    fn place(&self, layer: &Layer, lon: f64, lat: f64) -> (f64, f64) {
        match layer {
            Layer::CanadaLidar(_) | Layer::Canada30 => {
                let (x, z) = self.canada.to_block(lon, lat);
                (x, -z)
            }
            Layer::Lidar { zone, .. } => to_utm(lon, lat, *zone),
            Layer::Usgs10 => (lon, lat),
            Layer::World => to_web(lon, lat),
        }
    }

    /// Heights at places given in the layer's own coordinates. NaN where it has none.
    fn sample(&self, layer: &Layer, at: &[(f64, f64)], spacing: f64) -> Result<Vec<f32>, String> {
        let mut out = vec![f32::NAN; at.len()];
        match layer {
            Layer::Lidar { files, .. } => {
                let mut open: Vec<_> = files.iter().map(|f| Open::new(f, spacing, &self.chunks)).collect();
                let mut last = 0;
                for (h, &(x, y)) in out.iter_mut().zip(at) {
                    if open.get(last).is_none_or(|o| !o.covers(x, y)) {
                        match open.iter().position(|o| o.covers(x, y)) {
                            Some(i) => last = i,
                            None => continue,
                        }
                    }
                    *h = open[last].height(x, y)?;
                }
            }
            Layer::CanadaLidar(m) => {
                let sheet = |x: f64, y: f64| ((x / 5e5).floor() as i32 + 6, (y / 5e5).floor() as i32 + 3);
                let url = |(i, j): (i32, i32)| format!("{CANADA}hrdem-mosaic-{m}m/{i}_{j}-mosaic-{m}m-dtm.tif");
                self.sample_sheets(at, spacing, sheet, url, &mut out)?;
            }
            Layer::Canada30 => {
                let url = |_| format!("{CANADA}mrdem-30/mrdem-30-dtm.tif");
                self.sample_sheets(at, spacing, |_, _| (0, 0), url, &mut out)?;
            }
            Layer::Usgs10 => {
                let sheet = |x: f64, y: f64| (y.ceil() as i32, (-x).ceil() as i32); // n44w111
                let url = |(n, w): (i32, i32)| {
                    format!("{USGS}13/TIFF/current/n{n:02}w{w:03}/USGS_13_n{n:02}w{w:03}.tif")
                };
                self.sample_sheets(at, spacing / 111_320.0, sheet, url, &mut out)?;
            }
            Layer::World => {
                // Picture pixels are 156 km / 2^zoom wide at the equator, and narrower up north.
                let lat = (0.5 - at[0].1) * std::f64::consts::TAU;
                let wanted = (156_543.0 / lat.cosh() / spacing / 1.2).log2().ceil() as i32;
                out = self.sample_world(at, spacing, wanted.clamp(0, WORLD_ZOOM))?;
            }
        }
        Ok(out)
    }

    /// The worldwide set at one of its zooms, in web map places from 0 to 1.
    fn sample_world(&self, at: &[(f64, f64)], spacing: f64, zoom: i32) -> Result<Vec<f32>, String> {
        let lat = (0.5 - at[0].1) * std::f64::consts::TAU;
        let mut out = vec![f32::NAN; at.len()];
        let across = 1i64 << zoom;
        let mut held: Vec<((i64, i64), Picture)> = Vec::new();
        let mut pixel = |col: i64, row: i64| -> Result<f32, String> {
            let col = col.rem_euclid(across * 256);
            if row < 0 || row >= across * 256 {
                return Ok(f32::NAN);
            }
            let key = (col / 256, row / 256);
            if held.last().is_none_or(|h| h.0 != key) {
                match held.iter().position(|h| h.0 == key) {
                    Some(i) => {
                        let last = held.len() - 1;
                        held.swap(i, last);
                    }
                    None => held.push((key, self.picture(zoom, key.0, key.1)?)),
                }
            }
            let picture = &held.last().unwrap().1;
            Ok(picture.as_ref().map_or(f32::NAN, |p| p[(row % 256 * 256 + col % 256) as usize]))
        };
        let pixels = (across * 256) as f64;
        let smooth = 156_543.0 / across as f64 / lat.cosh() > 1.5 * spacing;
        for (h, &(x, y)) in out.iter_mut().zip(at) {
            *h = between(x * pixels, y * pixels, smooth, &mut pixel)?;
        }
        Ok(out)
    }

    /// Fill `out` from a source that is cut into a grid of files. `spacing` is in its map units.
    fn sample_sheets(
        &self,
        at: &[(f64, f64)],
        spacing: f64,
        sheet: impl Fn(f64, f64) -> (i32, i32),
        url: impl Fn((i32, i32)) -> String,
        out: &mut [f32],
    ) -> Result<(), String> {
        let mut sheets: Vec<(i32, i32)> = Vec::new();
        for &(x, y) in at {
            if sheets.last() != Some(&sheet(x, y)) && !sheets.contains(&sheet(x, y)) {
                sheets.push(sheet(x, y));
            }
        }
        let files = sheets.iter().map(|&s| self.file(url(s))).collect::<Result<Vec<_>, _>>()?;
        let mut open: Vec<_> =
            files.iter().map(|f| f.as_ref().map(|f| Open::new(f, spacing, &self.chunks))).collect();
        for (h, &(x, y)) in out.iter_mut().zip(at) {
            let i = sheets.iter().position(|s| *s == sheet(x, y)).unwrap();
            if let Some(open) = &mut open[i] {
                *h = open.height(x, y)?;
            }
        }
        Ok(())
    }

    /// The sources worth asking for these places, best first.
    fn layers(&self, lonlats: &[(f64, f64)], spacing: f64) -> Result<Vec<Layer>, String> {
        let canada = lonlats.iter().any(|p| p.1 > 41.5 && (-142.0..-50.0).contains(&p.0));
        let fine = spacing < 10.0;
        let mut layers = if fine { self.lidar_layers(lonlats)? } else { Vec::new() };
        if canada && fine {
            layers.extend([Layer::CanadaLidar(1), Layer::CanadaLidar(2)]);
        }
        layers.push(Layer::Usgs10);
        if canada {
            layers.push(Layer::Canada30);
        }
        layers.push(Layer::World);
        Ok(layers)
    }

    /// One worldwide picture; red, green and blue spell the height.
    fn picture(&self, zoom: i32, x: i64, y: i64) -> Result<Picture, String> {
        self.pictures.get(&(zoom, x, y), || {
            let Some(bytes) = self.web.whole(&format!("{WORLD}{zoom}/{x}/{y}.png"))? else { return Ok(None) };
            let mut reader = png::Decoder::new(std::io::Cursor::new(bytes)).read_info().map_err(|e| e.to_string())?;
            let mut rgb = vec![0; reader.output_buffer_size().ok_or("odd picture")?];
            let info = reader.next_frame(&mut rgb).map_err(|e| e.to_string())?;
            let step = info.line_size / 256;
            let height = |p: &[u8]| p[0] as f32 * 256.0 + p[1] as f32 + p[2] as f32 / 256.0 - 32768.0;
            let mut heights: Vec<f32> = rgb.chunks(step).take(65536).map(height).collect();
            if zoom >= 10 {
                remove_spikes(&mut heights);
            }
            Ok(Some(Arc::new(heights)))
        })
    }

    /// Heights for a whole window, from as many sources as it takes.
    pub fn ground(&self, w: &Window) -> Result<Ground, String> {
        let k = (w.size - 1) as f64;
        let spots: Vec<_> = (0..81)
            .map(|i| ((i % 9) as f64 / 8.0 * k + 0.5, (i / 9) as f64 / 8.0 * k + 0.5))
            .map(|(c, r)| self.frame.to_lonlat(w.x0 + c * w.spacing, w.z0 + r * w.spacing))
            .collect();
        let layers = self.layers(&spots, w.spacing)?;

        let mut parts: Vec<(Vec<f32>, u16)> = Vec::new();
        let mut missing = vec![true; w.size * w.size];
        for layer in &layers {
            let at = w.positions(|x, z| {
                let (lon, lat) = self.frame.to_lonlat(x, z);
                self.place(layer, lon, lat)
            });
            let heights = self.sample(layer, &at, w.spacing)?;
            let mut useful = false;
            for (m, h) in missing.iter_mut().zip(&heights) {
                if *m && !h.is_nan() {
                    *m = false;
                    useful = true;
                }
            }
            if useful {
                parts.push((heights, layer.detail()));
            }
            if !missing.contains(&true) {
                break; // nothing below can show
            }
        }

        // Paint from the worst source up to the best.
        let mut out = Ground { heights: vec![0.0; missing.len()], detail: vec![WORLD_DETAIL; missing.len()] };
        let mut empty = vec![true; missing.len()];
        while let Some((heights, detail)) = parts.pop() {
            let inside = distance_inside(&heights, w.size);
            for i in 0..heights.len() {
                if heights[i].is_nan() {
                    continue;
                }
                let t = if empty[i] { 1.0 } else { (inside[i] / FEATHER as f32).min(1.0) };
                let t = t * t * (3.0 - 2.0 * t);
                out.heights[i] += (heights[i] - out.heights[i]) * t;
                if t >= 0.5 {
                    out.detail[i] = detail;
                }
                empty[i] = false;
            }
        }
        Ok(out)
    }

    /// How deep the sea is, from the worldwide set. Its detailed pictures have 0 in many places
    /// where the coarser ones know the depth, so we always ask those: about 1 km a pixel.
    pub fn sea_floor(&self, w: &Window) -> Result<Vec<f32>, String> {
        let at = w.positions(|x, z| {
            let (lon, lat) = self.frame.to_lonlat(x, z);
            to_web(lon, lat)
        });
        self.sample_world(&at, w.spacing, SEA_ZOOM)
    }

    /// Heights at a few single blocks, from the best source at each that suits this spacing.
    pub fn points(&self, blocks: &[(f64, f64)], spacing: f64) -> Result<Vec<f32>, String> {
        let lonlats: Vec<_> = blocks.iter().map(|b| self.frame.to_lonlat(b.0, b.1)).collect();
        let layers = self.layers(&lonlats, spacing)?;
        let mut out = vec![f32::NAN; blocks.len()];
        for layer in &layers {
            let at: Vec<_> = lonlats.iter().map(|p| self.place(layer, p.0, p.1)).collect();
            for (h, new) in out.iter_mut().zip(self.sample(layer, &at, spacing)?) {
                if h.is_nan() {
                    *h = new;
                }
            }
            if !out.iter().any(|h| h.is_nan()) {
                break;
            }
        }
        Ok(out)
    }
}

/// The worldwide set has a few broken pixels, hundreds of metres deep, near some coasts. Give a
/// pixel that stands far apart from all its neighbours the middle one of their heights.
fn remove_spikes(heights: &mut [f32]) {
    let old = heights.to_vec();
    for i in 0..old.len() {
        let (c, r) = (i % 256, i / 256);
        if old[i] > -100.0 {
            continue; // only pits are ever broken
        }
        let mut near = Vec::new();
        for r in r.saturating_sub(2)..(r + 3).min(256) {
            near.extend_from_slice(&old[r * 256 + c.saturating_sub(2)..r * 256 + (c + 3).min(256)]);
        }
        near.sort_by(f32::total_cmp);
        let middle = near[near.len() / 2];
        if middle - old[i] > 80.0 {
            heights[i] = middle;
        }
    }
}

/// A lidar project's year, from names like NM_SouthCentral_2018_D19 (the last part is the budget year).
fn year(project: &str) -> i32 {
    let part = |p: &str| -> Option<i32> {
        let digits = p.trim_start_matches(|c: char| c.is_ascii_uppercase());
        let n: i32 = digits.parse().ok()?;
        match (digits.len(), p.len()) {
            (4, 4) if (2000..2030).contains(&n) => Some(n),
            (2, 3) => Some(2000 + n),
            _ => None,
        }
    };
    project.split('_').filter_map(part).max().unwrap_or(2010)
}

/// A file opened at the size we need.
struct Open<'a> {
    tiff: &'a GeoTiff,
    copy: crate::geotiff::Copy,
    reader: PixelReader<'a>,
    smooth: bool,
}

impl<'a> Open<'a> {
    fn new(tiff: &'a GeoTiff, spacing: f64, chunks: &'a Chunks) -> Open<'a> {
        let copy = tiff.copy_for(spacing);
        Open { tiff, copy, reader: tiff.reader(copy, chunks), smooth: tiff.pixel_y > 1.5 * spacing }
    }

    /// Whether the place is inside, with room for its neighbour pixels.
    fn covers(&self, x: f64, y: f64) -> bool {
        let (c, r) = self.tiff.place(&self.copy, x, y);
        c >= 0.5 && r >= 0.5 && c <= self.copy.width as f64 - 0.5 && r <= self.copy.height as f64 - 0.5
    }

    fn height(&mut self, x: f64, y: f64) -> Result<f32, String> {
        let (c, r) = self.tiff.place(&self.copy, x, y);
        let (reader, copy) = (&mut self.reader, self.copy);
        // Repeat the edge pixels a little way out, so that sheets laid side by side leave no gap.
        let edge = |i: i64, n: usize| if (-2..n as i64 + 2).contains(&i) { i.clamp(0, n as i64 - 1) } else { i };
        between(c, r, self.smooth, &mut |col, row| reader.height(edge(col, copy.width), edge(row, copy.height)))
    }
}

/// The height between pixel centres. `smooth` fits a curve through 4 x 4 pixels, which hides the
/// grid when we zoom in on a coarse source; otherwise straight lines between 2 x 2.
fn between(
    col: f64,
    row: f64,
    smooth: bool,
    pixel: &mut impl FnMut(i64, i64) -> Result<f32, String>,
) -> Result<f32, String> {
    let (col, row) = (col - 0.5, row - 0.5);
    let (c, r) = (col.floor(), row.floor());
    let (u, v) = ((col - c) as f32, (row - r) as f32);
    let (c, r) = (c as i64, r as i64);
    if smooth {
        let weights = |t: f32| {
            let (t2, t3) = (t * t, t * t * t);
            [
                (-t + 2.0 * t2 - t3) / 2.0,
                (2.0 - 5.0 * t2 + 3.0 * t3) / 2.0,
                (t + 4.0 * t2 - 3.0 * t3) / 2.0,
                (t3 - t2) / 2.0,
            ]
        };
        let (wu, wv) = (weights(u), weights(v));
        let mut sum = 0.0;
        for (j, wv) in wv.iter().enumerate() {
            for (i, wu) in wu.iter().enumerate() {
                sum += wu * wv * pixel(c - 1 + i as i64, r - 1 + j as i64)?;
            }
        }
        if !sum.is_nan() {
            return Ok(sum);
        }
    }
    let mut sum = 0.0;
    for (i, j, weight) in
        [(0, 0, (1.0 - u) * (1.0 - v)), (1, 0, u * (1.0 - v)), (0, 1, (1.0 - u) * v), (1, 1, u * v)]
    {
        if weight > 0.0 {
            sum += weight * pixel(c + i, r + j)?;
        }
    }
    Ok(sum)
}

/// For each pixel with a height, roughly how many pixels away the nearest gap is.
fn distance_inside(heights: &[f32], size: usize) -> Vec<f32> {
    const SIDE: f32 = 1.0;
    const CORNER: f32 = 1.414;
    let far = FEATHER as f32 * 2.0;
    let mut d: Vec<f32> = heights.iter().map(|h| if h.is_nan() { 0.0 } else { far }).collect();
    if d.iter().all(|&v| v == far) {
        return d;
    }
    // One pass down and one pass back up; each pixel learns from neighbours already done.
    for i in 0..d.len() {
        let (c, r) = (i % size, i / size);
        if c > 0 {
            d[i] = d[i].min(d[i - 1] + SIDE);
        }
        if r > 0 {
            d[i] = d[i].min(d[i - size] + SIDE);
            if c > 0 {
                d[i] = d[i].min(d[i - size - 1] + CORNER);
            }
            if c + 1 < size {
                d[i] = d[i].min(d[i - size + 1] + CORNER);
            }
        }
    }
    for i in (0..d.len()).rev() {
        let (c, r) = (i % size, i / size);
        if c + 1 < size {
            d[i] = d[i].min(d[i + 1] + SIDE);
        }
        if r + 1 < size {
            d[i] = d[i].min(d[i + size] + SIDE);
            if c > 0 {
                d[i] = d[i].min(d[i + size - 1] + CORNER);
            }
            if c + 1 < size {
                d[i] = d[i].min(d[i + size + 1] + CORNER);
            }
        }
    }
    d
}

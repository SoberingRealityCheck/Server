//! Build one 512 x 512 tile.
//!
//! The order matters and follows the Python: start with "no data" everywhere, copy in the newest
//! lidar survey, then the older one where there are still holes, then the 10 m model.

use crate::Result;
use crate::geotiff::GeoTiff;
use crate::source::Cache;
use crate::utm::utm_to_lonlat;
use flate2::{Compression, write::GzEncoder};
use std::fs;
use std::io::Write;
use std::path::PathBuf;

const SIZE: usize = 512;

/// The lidar surveys, newest first. `{cell}` is replaced by e.g. `x51y485`.
const LIDAR: [&str; 2] = [
    "1m/Projects/WY_GrandTetonNP_D22/TIFF/USGS_1M_12_{cell}_WY_GrandTetonNP_D22.tif",
    "1m/Projects/ID_2020TetonCounty_ContributedProcessing_D25/TIFF/USGS_1M_12_{cell}_ID_2020TetonCounty_ContributedProcessing_D25.tif",
];
/// The 10 m model, on a latitude/longitude grid. 43..44 N, 110..111 W.
const TEN_M: &str = "13/TIFF/current/n44w111/USGS_13_n44w111.tif";

/// A lidar file is a 10 km square plus a few metres of overlap with its neighbours (6 m).
const COLLAR: i64 = 10;

/// The whole play area: its north-west corner (UTM metres) and its size in tiles.
pub struct Area {
    pub west: i64,
    pub north: i64,
    pub nx: i64,
    pub ny: i64,
}

pub struct Builder {
    area: Area,
    out: PathBuf,
    cache: Cache,
}

impl Builder {
    pub fn new(area: Area, out: PathBuf, cache: Cache) -> Result<Builder> {
        if area.nx <= 0 || area.ny <= 0 {
            return Err("--nx and --ny must be positive".into());
        }
        fs::create_dir_all(&out)?;
        write_meta(&area, &out)?;
        Ok(Builder { area, out, cache })
    }

    /// Return the path of tile (ix, iy), making it first if it is not there yet.
    pub fn tile(&mut self, ix: i64, iy: i64) -> Result<PathBuf> {
        if !(0..self.area.nx).contains(&ix) || !(0..self.area.ny).contains(&iy) {
            return Err(format!("tile {ix},{iy} is outside the area").into());
        }
        let path = self.out.join(format!("{ix}_{iy}.i16.gz"));
        if path.exists() {
            return Ok(path);
        }
        // North-west corner of this tile. One sample is one metre, row 0 is north.
        let west = self.area.west + ix * SIZE as i64;
        let north = self.area.north - iy * SIZE as i64;

        // NaN ("not a number") marks a sample nothing has filled yet.
        let mut heights = vec![f32::NAN; SIZE * SIZE];
        self.fill_from_lidar(&mut heights, west, north)?;
        if heights.iter().any(|h| h.is_nan()) {
            let ten_m = self
                .cache
                .get(TEN_M)?
                .ok_or("the 10 m file is not on the server")?;
            fill_from_10m(&mut heights, west, north, ten_m)?;
        }
        if heights.iter().any(|h| h.is_nan()) {
            return Err("some samples have no height".into());
        }

        // Quarter metres as little-endian 16-bit integers. This is f32 arithmetic on purpose:
        // numpy also stays in float32 for `metres * 4 + 0.5`.
        let bytes: Vec<u8> = heights
            .iter()
            .flat_map(|&m| ((m * 4.0 + 0.5).floor() as i16).to_le_bytes())
            .collect();
        let mut gzip = GzEncoder::new(Vec::new(), Compression::new(6));
        gzip.write_all(&bytes)?;

        // Write then rename: a reader never sees half a tile.
        let part = path.with_extension(format!("{}.part", std::process::id()));
        fs::write(&part, gzip.finish()?)?;
        fs::rename(&part, &path)?;
        Ok(path)
    }

    fn fill_from_lidar(&mut self, heights: &mut [f32], west: i64, north: i64) -> Result<()> {
        // USGS 1 m files are 10 km squares named by west edge and north edge. Like the Python we
        // go through the cells of the *whole area*, in the same order (where two files overlap,
        // the first one wins), and then skip the ones that do not reach this tile.
        let a = &self.area;
        let east = a.west + a.nx * SIZE as i64;
        let south = a.north - a.ny * SIZE as i64;
        let xs = a.west.div_euclid(10000)..=(east - 1).div_euclid(10000);
        let ys = south.div_euclid(10000) + 1..=(a.north + 9999).div_euclid(10000);
        let size = SIZE as i64;

        for survey in LIDAR {
            for x in xs.clone() {
                for y in ys.clone() {
                    let reaches_x =
                        x * 10000 - COLLAR < west + size && (x + 1) * 10000 + COLLAR > west;
                    let reaches_y =
                        (y - 1) * 10000 - COLLAR < north && y * 10000 + COLLAR > north - size;
                    if !(reaches_x && reaches_y && heights.iter().any(|h| h.is_nan())) {
                        continue;
                    }
                    let rel = survey.replace("{cell}", &format!("x{x}y{y}"));
                    if let Some(file) = self.cache.get(&rel)? {
                        paste(heights, file, west, north)?;
                    }
                }
            }
        }
        Ok(())
    }
}

/// Copy one lidar file into the still-empty samples of the tile. Both are 1 m grids, so this is
/// a plain copy with an offset.
fn paste(heights: &mut [f32], file: &mut GeoTiff, west: i64, north: i64) -> Result<()> {
    if (file.pixel_x, file.pixel_y) != (1.0, 1.0) {
        return Err("lidar file is not on a 1 m grid".into());
    }
    // Where the file's top-left pixel falls, counted in samples from the tile's top-left.
    let col = (file.left - west as f64).round() as i64;
    let row = (north as f64 - file.top).round() as i64;
    // The overlapping rectangle, in tile samples: x0..x1, y0..y1.
    let size = SIZE as i64;
    let (x0, y0) = (col.max(0), row.max(0));
    let (x1, y1) = (
        (col + file.width as i64).min(size),
        (row + file.height as i64).min(size),
    );
    if x0 >= x1 || y0 >= y1 {
        return Ok(());
    }
    // The same rectangle in file pixels, and the chunks it touches.
    let (left, right) = ((x0 - col) as usize, (x1 - col) as usize);
    let (top, bottom) = ((y0 - row) as usize, (y1 - row) as usize);
    let (cw, ch) = (file.chunk_width, file.chunk_height);

    for cy in top / ch..=(bottom - 1) / ch {
        for cx in left / cw..=(right - 1) / cw {
            let chunk = file.chunk(cx, cy)?;
            for fy in top.max(cy * ch)..bottom.min((cy + 1) * ch) {
                for fx in left.max(cx * cw)..right.min((cx + 1) * cw) {
                    let value = chunk.values[(fy - cy * ch) * chunk.width + (fx - cx * cw)];
                    let x = (fx as i64 + col) as usize;
                    let y = (fy as i64 + row) as usize;
                    let sample = &mut heights[y * SIZE + x];
                    // -999999 in the file means "no data".
                    if sample.is_nan() && value > -1000.0 {
                        *sample = value;
                    }
                }
            }
        }
    }
    Ok(())
}

/// Fill the remaining holes by bilinear interpolation in the 10 m model.
fn fill_from_10m(heights: &mut [f32], west: i64, north: i64, grid: &mut GeoTiff) -> Result<()> {
    for (i, sample) in heights.iter_mut().enumerate() {
        if !sample.is_nan() {
            continue;
        }
        let (c, r) = ((i % SIZE) as i64, (i / SIZE) as i64);
        let (lon, lat) = utm_to_lonlat((west + c) as f64 + 0.5, (north - r) as f64 - 0.5);
        // Position in the grid, in pixels, measured from the centre of pixel (0, 0).
        // (The Python divides by a negative pixel height; `top - lat` is the same thing.)
        let x = (lon - grid.left) / grid.pixel_x - 0.5;
        let y = (grid.top - lat) / grid.pixel_y - 0.5;
        let (x0, y0) = (x.floor(), y.floor());
        let (wx, wy) = (x - x0, y - y0);
        let (x0, y0) = (x0 as usize, y0 as usize);

        // The four neighbours. They are f32 in the file; numpy widens them to f64 before
        // multiplying by the weights, so we do too, and round to f32 only at the end.
        let nw = grid.pixel(x0, y0)? as f64;
        let ne = grid.pixel(x0 + 1, y0)? as f64;
        let sw = grid.pixel(x0, y0 + 1)? as f64;
        let se = grid.pixel(x0 + 1, y0 + 1)? as f64;
        let v = nw * (1.0 - wx) * (1.0 - wy)
            + ne * wx * (1.0 - wy)
            + sw * (1.0 - wx) * wy
            + se * wx * wy;
        *sample = v as f32;
    }
    Ok(())
}

/// meta.json describes the grid. It is written once. If the folder already holds tiles of a
/// different area, stop: mixing them would be silently wrong.
fn write_meta(area: &Area, out: &std::path::Path) -> Result<()> {
    let Area {
        west,
        north,
        nx,
        ny,
    } = *area;
    let grid = [
        format!("\"e0\":{west},"),
        format!("\"n0\":{north},"),
        format!("\"nx\":{nx},"),
        format!("\"ny\":{ny},"),
    ];
    let path = out.join("meta.json");
    if let Ok(old) = fs::read_to_string(&path) {
        let old: String = old.split_whitespace().collect();
        if grid.iter().all(|field| old.contains(field)) {
            return Ok(());
        }
        return Err(format!("{} is for a different area", path.display()).into());
    }
    let json = format!(
        "{{\"crs\":\"EPSG:32612\",{}\"spacing_m\":1,\"tile\":{SIZE},\"scale\":0.25,\"nodata\":-32768}}\n",
        grid.concat()
    );
    fs::write(&path, json)?;
    Ok(())
}

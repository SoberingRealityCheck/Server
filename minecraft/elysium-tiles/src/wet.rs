//! Ground that is under water only at times: ponds that dry out, playas and marsh. `python/wet_cells.py` made the
//! outlines, and the land cover map adds marsh. A tile says how high a pond stands when it is full. How full it is
//! today is up to the game.
//!
//! Each pixel is one byte: the class in the low two bits, and a number in the other six. For the classes POND and MARSH
//! that is the depth when full, in the tile's height steps. For LIKELY it is the share of the ground, in per cent, that small
//! ponds cover which no map shows. The game puts them where it likes.

use crate::cover;
use crate::heights::{Heights, Window};
use crate::water::{Packs, Polygon, fill, parse};
use std::io::Read;
use std::sync::OnceLock;

pub const POND: u8 = 1;
pub const MARSH: u8 = 2;
pub const LIKELY: u8 = 3;
/// In the packs only: seen under water at times. Inside a marsh that means it floods.
const FLOODED: u8 = 3;
/// The largest number that fits in six bits.
const MOST: i32 = 63;
/// Ground this far above a full pond is a bank or an error in the outline, in metres.
const BANK: f32 = 1.5;
/// Steeper ground than this (metres per metre) holds no ponds.
const STEEP: f32 = 0.06;
/// Width of a cell of the share map, in blocks.
const CELL: f64 = 8192.0;

pub struct Wet {
    packs: Packs,
    share: OnceLock<Result<Option<Share>, String>>,
}

impl Wet {
    pub fn new() -> Wet {
        Wet { packs: Packs::new(), share: OnceLock::new() }
    }

    /// One byte per pixel of the window. `ground` and `water` are what the tile will hold, in steps of `scale` metres.
    pub fn over(&self, h: &Heights, w: &Window, scale: f32, ground: &[i16], water: &[Option<i16>]) -> Result<Vec<u8>, String> {
        let n = w.size;
        let mut class = vec![0u8; n * n];
        let mut full = vec![i16::MAX; n * n]; // a pond's surface
        let mut floods = vec![false; n * n];

        for (i, marsh) in cover::marsh_share(h, w)?.into_iter().enumerate() {
            if marsh > 0.5 {
                class[i] = MARSH;
            }
        }
        let (zoom, cell_size) = if w.spacing <= 16.0 { (0, 8192.0) } else { (1, 131_072.0) };
        let reach = n as f64 * w.spacing;
        let span = |from: f64| (from / cell_size).floor() as i32..=((from + reach) / cell_size).floor() as i32;
        for cz in span(w.z0) {
            for cx in span(w.x0) {
                let Some(bytes) = self.packs.cell(h, &format!("wet/{zoom}"), cx, cz)? else { continue };
                for polygon in parse(&bytes).ok_or("damaged wet cell")? {
                    let mut inside = Vec::new();
                    fill(&polygon.rings, w, |i| inside.push(i));
                    match polygon.kind {
                        _ if inside.is_empty() => {}
                        POND => {
                            let level = (shore(h, &polygon, w.spacing)? / scale).round();
                            if level.is_nan() {
                                continue;
                            }
                            for i in inside {
                                // Two maps may draw one pond. The lower surface wins, whichever comes first.
                                class[i] = POND;
                                full[i] = full[i].min(level as i16);
                            }
                        }
                        FLOODED => inside.into_iter().for_each(|i| floods[i] = true),
                        _ => {
                            for i in inside {
                                if class[i] != POND {
                                    class[i] = MARSH;
                                }
                            }
                        }
                    }
                }
            }
        }

        let around = |i: usize| {
            let (c, r) = (i % n, i / n);
            (r.saturating_sub(1)..(r + 2).min(n)).flat_map(move |r| (c.saturating_sub(1)..(c + 2).min(n)).map(move |c| r * n + c))
        };
        let slope = |i: usize| {
            let (c, r) = ((i % n).clamp(4, n - 5), (i / n).clamp(4, n - 5));
            let across = ground[r * n + c + 4] as f32 - ground[r * n + c - 4] as f32;
            let down = ground[(r + 4) * n + c] as f32 - ground[(r - 4) * n + c] as f32;
            across.hypot(down) * scale / (8.0 * w.spacing as f32)
        };
        let share = self.share(h)?;
        let mut out = vec![0u8; n * n];
        for i in 0..n * n {
            if water[i].is_some() {
                continue;
            }
            out[i] = match class[i] {
                POND => {
                    let depth = full[i] as i32 - ground[i] as i32;
                    // Never a wall of water: no pond beside a lake or a pond that stands at another height.
                    let wall = around(i).any(|j| water[j].is_some_and(|s| s != full[i]) || class[j] == POND && full[j] < full[i]);
                    if -depth as f32 * scale > BANK {
                        0
                    } else if depth < 0 || wall {
                        MARSH // its damp edge
                    } else {
                        POND | (depth.min(MOST) as u8) << 2
                    }
                }
                MARSH => MARSH | (floods[i] as u8) << 2,
                _ => match share {
                    Some(share) if slope(i) < STEEP => {
                        let (x, z) = ((i % n) as f64 + 0.5, (i / n) as f64 + 0.5);
                        let percent = share.at(w.x0 + x * w.spacing, w.z0 + z * w.spacing).round() as u8;
                        if percent > 0 { LIKELY | percent.min(MOST as u8) << 2 } else { 0 }
                    }
                    _ => 0,
                },
            };
        }
        Ok(out)
    }

    fn share(&self, h: &Heights) -> Result<&Option<Share>, String> {
        self.share.get_or_init(|| Share::load(h)).as_ref().map_err(String::clone)
    }
}

/// How high a pond stands when full: the ground along its shore. A quarter of the points may lie lower, because the
/// outline is a few metres off here and there.
fn shore(h: &Heights, pond: &Polygon, spacing: f64) -> Result<f32, String> {
    let blocks: Vec<_> = pond.samples.iter().map(|p| (p.0 as f64 / 4.0, p.1 as f64 / 4.0)).collect();
    let mut heights = h.points(&blocks, spacing.max(4.0))?;
    heights.retain(|h| !h.is_nan());
    heights.sort_by(f32::total_cmp);
    Ok(heights.get(heights.len() / 4).copied().unwrap_or(f32::NAN))
}

/// A coarse map of the small ponds that the outlines miss.
struct Share {
    first: (i32, i32),
    size: (usize, usize),
    cells: Vec<u8>, // in 1/400 of the ground
}

impl Share {
    fn load(h: &Heights) -> Result<Option<Share>, String> {
        let Some(file) = h.web.own("wet/share.bin")? else { return Ok(None) };
        let mut raw = Vec::new();
        flate2::read::GzDecoder::new(&file[..]).read_to_end(&mut raw).map_err(|e| e.to_string())?;
        if raw.len() < 20 || !raw.starts_with(b"WSH1") {
            return Err("damaged share map".into());
        }
        let int = |at: usize| i32::from_le_bytes([raw[at], raw[at + 1], raw[at + 2], raw[at + 3]]);
        let size = (int(12) as usize, int(16) as usize);
        if raw.len() != 20 + size.0 * size.1 {
            return Err("damaged share map".into());
        }
        Ok(Some(Share { first: (int(4), int(8)), size, cells: raw[20..].to_vec() }))
    }

    /// Per cent at a block, blended between the middles of the four cells around it.
    fn at(&self, x: f64, z: f64) -> f64 {
        let (x, z) = (x / CELL - 0.5 - self.first.0 as f64, z / CELL - 0.5 - self.first.1 as f64);
        let cell = |x: f64, z: f64| {
            let inside = x >= 0.0 && z >= 0.0 && x < self.size.0 as f64 && z < self.size.1 as f64;
            if inside { self.cells[z as usize * self.size.0 + x as usize] as f64 / 4.0 } else { 0.0 }
        };
        let (c, r) = (x.floor(), z.floor());
        let (u, v) = (x - c, z - r);
        let row = |r: f64| cell(c, r) * (1.0 - u) + cell(c + 1.0, r) * u;
        row(r) * (1.0 - v) + row(r + 1.0) * v
    }
}

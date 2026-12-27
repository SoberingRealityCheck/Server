//! How far the sea would have to rise to cover each pixel. The game picks the sea level, so a tile holds the answer for
//! every level at once.
//!
//! Being low is not enough: Death Valley is below the sea and stays dry, because the sea cannot get there.
//! `python/reach.py` works that out once for the whole map, in cells of 64 blocks: the lowest sea that has a way in.
//! Here we join that with the exact height of each pixel.

use crate::cache::Cache;
use crate::heights::{Heights, Window};
use crate::water::Packs;
use std::sync::Arc;

/// No sea covers this pixel, up to 70 m, which is about all the ice there is.
pub const NEVER: u8 = 255;
const HIGHEST: f32 = 70.0;
/// A cell without data: open ocean if there is water at 0 there, else high land.
const UNLISTED: u8 = 254;
/// Width of a cell in blocks, and how many of them a file is wide and high.
const CELL: f64 = 64.0;
const CELLS: i32 = 128;
/// A cell can look blocked where the sea does get in, through a gap or past a bad height. So this many cells around count.
const NEAR: i32 = 2;

type Square = Option<Arc<Vec<u8>>>;

pub struct Rise {
    packs: Packs,
    squares: Cache<(i32, i32), Square>,
}

impl Rise {
    pub fn new() -> Rise {
        Rise { packs: Packs::new(), squares: Cache::new(2000) }
    }

    /// For each pixel the lowest sea that covers it in whole metres: 0 where the sea is today. `None` if there is
    /// nothing low around.
    pub fn over(&self, h: &Heights, w: &Window, ground: &[f32], water: &[f32]) -> Result<Option<Vec<u8>>, String> {
        // The cells under the window, and NEAR more all around.
        let cells = |from: f64| {
            let last = ((from + w.size as f64 * w.spacing) / CELL).floor() as i32 + NEAR;
            ((from / CELL).floor() as i32 - NEAR, last)
        };
        let ((x0, x1), (z0, z1)) = (cells(w.x0), cells(w.z0));
        let wide = (x1 - x0 + 1) as usize;
        let mut reach = vec![UNLISTED; wide * (z1 - z0 + 1) as usize];
        let mut any = false;
        for sz in z0.div_euclid(CELLS)..=z1.div_euclid(CELLS) {
            for sx in x0.div_euclid(CELLS)..=x1.div_euclid(CELLS) {
                let square =
                    self.squares.get(&(sx, sz), || Ok(self.packs.cell(h, "rise/0", sx, sz)?.map(Arc::new)))?;
                let Some(square) = square else { continue };
                any = true;
                for cz in z0.max(sz * CELLS)..=z1.min(sz * CELLS + CELLS - 1) {
                    for cx in x0.max(sx * CELLS)..=x1.min(sx * CELLS + CELLS - 1) {
                        let from = (cz - sz * CELLS) * CELLS + cx - sx * CELLS;
                        reach[(cz - z0) as usize * wide + (cx - x0) as usize] = square[from as usize];
                    }
                }
            }
        }
        if !any {
            return Ok(None);
        }

        // The cells a pixel touches, and their neighbours: ground in a narrow gully is lower than its cell.
        let near = |from: f64, first: i32, k: usize| {
            let at = |p: f64| ((from + p * w.spacing) / CELL).floor() as i32 - first;
            (at(k as f64) - NEAR) as usize..=(at(k as f64 + 0.999) + NEAR) as usize
        };
        let columns: Vec<_> = (0..w.size).map(|col| near(w.x0, x0, col)).collect();
        let mut out = vec![NEVER; w.size * w.size];
        for row in 0..w.size {
            let rows = near(w.z0, z0, row);
            for col in 0..w.size {
                let i = row * w.size + col;
                let surface = if water[i].is_nan() { ground[i] } else { water[i] };
                if surface < HIGHEST {
                    let near = rows.clone().flat_map(|r| &reach[r * wide..][columns[col].clone()]);
                    let way_in = *near.min().unwrap();
                    let covers = (surface.floor() + 1.0).max(1.0) as u8;
                    out[i] = match way_in {
                        // Water at 0 can also be a canal in a basin below the sea. The sea is where the ocean leads to.
                        0 | UNLISTED if water[i] == 0.0 => 0,
                        UNLISTED => NEVER,
                        way_in => covers.max(way_in),
                    };
                }
            }
        }
        Ok(Some(out))
    }
}

//! Puts one tile together and packs it as described in FORMAT.md.

use crate::heights::{FEATHER, Heights, Window};
use crate::rise::{NEVER, Rise};
use crate::water::{EVEN, LOWEST, SPREAD, Water};
use crate::wet::Wet;
use std::io::Write;

const SIZE: usize = 512;
const CELL: usize = 32; // pixels per source detail cell
/// Everything that looks at neighbours must fit in the margin, or tiles would not meet exactly.
const MARGIN: usize = 64;
const _: () = assert!(FEATHER + SPREAD as usize + EVEN < MARGIN && FEATHER + 4 + LOWEST + EVEN < MARGIN);
const DRY: i16 = i16::MIN;

pub struct Maker {
    pub heights: Heights,
    water: Water,
    rise: Rise,
    wet: Wet,
}

impl Maker {
    pub fn new(heights: Heights) -> Maker {
        Maker { heights, water: Water::new(), rise: Rise::new(), wet: Wet::new() }
    }

    pub fn tile(&self, level: u8, tx: i32, tz: i32) -> Result<Vec<u8>, String> {
        let spacing = f64::from(1 << (2 * level));
        let corner = |t: i32| (t as f64 * SIZE as f64 - MARGIN as f64) * spacing;
        let w = Window { x0: corner(tx), z0: corner(tz), spacing, size: SIZE + 2 * MARGIN };
        let mut ground = self.heights.ground(&w)?;
        let (water, wash) = self.water.surface(&self.heights, &w, &mut ground)?;
        let inner = |i: usize| (i / SIZE + MARGIN) * w.size + i % SIZE + MARGIN;

        // A step of 0.25 m reaches 8191 m. Only Asia and the deepest seas need the coarser one.
        let tallest = (0..SIZE * SIZE).map(|i| ground.heights[inner(i)].abs()).fold(0.0, f32::max);
        let scale: f32 = if tallest < 8190.0 { 0.25 } else { 0.5 };
        let step = |metres: f32| (metres / scale).round() as i16;

        let mut raw = Vec::with_capacity(SIZE * SIZE * 4 + 512);
        for cell in 0..(SIZE / CELL) * (SIZE / CELL) {
            let (col, row) = (cell % (SIZE / CELL) * CELL, cell / (SIZE / CELL) * CELL);
            let total: u32 = (0..CELL * CELL)
                .map(|k| ground.detail[inner((row + k / CELL) * SIZE + col + k % CELL)] as u32)
                .sum();
            raw.extend(((total / (CELL * CELL) as u32) as u16).to_le_bytes());
        }
        let land: Vec<i16> = (0..SIZE * SIZE).map(|i| step(ground.heights[inner(i)])).collect();
        pack(&land, &mut raw);
        let surface: Vec<i16> = (0..SIZE * SIZE)
            .map(|i| water[inner(i)])
            .map(|h| if h.is_nan() { DRY } else { step(h) })
            .collect();
        let wet = surface.iter().any(|&h| h != DRY);
        if wet {
            pack(&surface, &mut raw);
        }
        let washes = (0..SIZE * SIZE).any(|i| wash[inner(i)]);
        if washes {
            // One bit per pixel, the first in the lowest bit.
            raw.extend((0..SIZE * SIZE / 8).map(|byte| {
                (0..8).fold(0u8, |bits, k| bits | (wash[inner(byte * 8 + k)] as u8) << k)
            }));
        }

        // The lowest sea that covers each pixel, one byte each, as the change from the left neighbour like the heights.
        let rise: Option<Vec<u8>> = self.rise.over(&self.heights, &w, &ground.heights, &water)?;
        let rise = rise.map(|all| (0..SIZE * SIZE).map(|i| all[inner(i)]).collect::<Vec<u8>>());
        // Left out where it says no more than the water does: the sea is what lies at 0, and no other sea gets here.
        let rise = rise.filter(|r| (0..r.len()).any(|i| r[i] != if water[inner(i)] == 0.0 { 0 } else { NEVER }));
        if let Some(r) = &rise {
            raw.extend((0..r.len()).map(|i| r[i].wrapping_sub(before(r, i).unwrap_or(0))));
        }

        // What is wet only at times, one byte each, stored in the same way.
        let land: Vec<i16> = ground.heights.iter().map(|&h| step(h)).collect();
        let surface: Vec<Option<i16>> = water.iter().map(|&h| (!h.is_nan()).then(|| step(h))).collect();
        let wetness = self.wet.over(&self.heights, &w, scale, &land, &surface)?;
        let wetness: Vec<u8> = (0..SIZE * SIZE).map(|i| wetness[inner(i)]).collect();
        let at_times = wetness.iter().any(|&b| b != 0);
        if at_times {
            raw.extend((0..wetness.len()).map(|i| wetness[i].wrapping_sub(before(&wetness, i).unwrap_or(0))));
        }

        let mut out = Vec::from(*b"ELT1");
        out.extend([level, wet as u8 | (washes as u8) << 1 | (rise.is_some() as u8) << 2 | (at_times as u8) << 3, 0, 0]);
        out.extend(tx.to_le_bytes());
        out.extend(tz.to_le_bytes());
        out.extend(scale.to_le_bytes());
        out.extend(0f32.to_le_bytes());
        let mut zip = flate2::write::ZlibEncoder::new(out, flate2::Compression::new(6));
        zip.write_all(&raw).map_err(|e| e.to_string())?;
        zip.finish().map_err(|e| e.to_string())
    }
}

/// Neighbouring heights are close, so their differences are small numbers that zip well.
/// All low bytes go first, then all high bytes, which are nearly always 0 or 255.
fn pack(values: &[i16], out: &mut Vec<u8>) {
    let change = |i: usize| values[i].wrapping_sub(before(values, i).unwrap_or(0)).to_le_bytes();
    out.extend((0..values.len()).map(|i| change(i)[0]));
    out.extend((0..values.len()).map(|i| change(i)[1]));
}

/// The neighbour a pixel is stored as a change from: the left one, or in the first column the one above.
fn before<T: Copy>(values: &[T], i: usize) -> Option<T> {
    match i {
        0 => None,
        _ if i % SIZE == 0 => Some(values[i - SIZE]),
        _ => Some(values[i - 1]),
    }
}

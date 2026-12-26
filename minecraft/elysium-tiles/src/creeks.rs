//! Streams too narrow to have an outline on the map: only a line and a guessed width.
//!
//! The line is often some metres beside the real stream. So at every step we look across it for the
//! lowest ground, which is where the water must be, and draw the stream there. Going down the line
//! the surface may only fall; where a road crosses, the stream cuts through.
//!
//! The lines come from `python/creek_cells.py`, in the same bundles of cells as the lakes.

use crate::cache::Cache;
use crate::heights::{Ground, Heights, Window};
use crate::water::Packs;
use std::sync::Arc;

const CELL: f64 = 8192.0;
/// How far beside the line we look for the stream, in blocks.
const ASIDE: f64 = 8.0;
/// Going sideways costs this many metres of height per block, or flat ground would pull lines about.
const SIDEWAYS: f32 = 0.03;
/// The surface is the lowest of this many steps upstream.
const UPSTREAM: usize = 20;
/// Streams narrower than this many blocks are not drawn on level 1; from level 2 on, none are.
const FAR_WIDTH: f64 = 3.0;

struct Line {
    width: f64,
    /// Without water for part of the year.
    dry: bool,
    points: Vec<(f64, f64)>,
}

pub struct Creeks {
    cells: Cache<(i32, i32), Option<Arc<Vec<Line>>>>,
}

impl Creeks {
    pub fn new() -> Creeks {
        Creeks { cells: Cache::new(200) }
    }

    /// Draw the streams of this window into the dry pixels of `water`, and cut them into the ground.
    /// Beds without water go into `wash`, and leave the ground alone: the survey saw them as they are.
    pub fn draw(
        &self, packs: &Packs, h: &Heights, w: &Window, ground: &mut Ground, water: &mut [f32], wash: &mut [bool],
    ) -> Result<(), String> {
        if w.spacing > 4.0 {
            return Ok(());
        }
        let end = w.size as f64 * w.spacing;
        let span = |from: f64| (from / CELL).floor() as i32..=((from + end) / CELL).floor() as i32;
        let mut creek = vec![f32::NAN; water.len()];
        let mut bed = creek.clone();
        for cz in span(w.z0) {
            for cx in span(w.x0) {
                let cell = self.cells.get(&(cx, cz), || {
                    let Some(bytes) = packs.cell(h, "streams", cx, cz)? else { return Ok(None) };
                    Ok(Some(Arc::new(parse(&bytes).ok_or("damaged creek cell")?)))
                })?;
                for line in cell.iter().flat_map(|lines| lines.iter()) {
                    let near = |p: &(f64, f64)| {
                        p.0 > w.x0 - CELL && p.0 < w.x0 + end + CELL && p.1 > w.z0 - CELL && p.1 < w.z0 + end + CELL
                    };
                    if (w.spacing == 1.0 || line.width >= FAR_WIDTH) && line.points.iter().any(near) {
                        let onto = if line.dry { &mut bed } else { &mut creek };
                        draw_line(line, (cx, cz), w, &ground.heights, onto);
                    }
                }
            }
        }
        for i in 0..water.len() {
            wash[i] |= !bed[i].is_nan();
            if water[i].is_nan() && !creek[i].is_nan() {
                water[i] = creek[i];
                ground.heights[i] = ground.heights[i].min(creek[i]);
            }
        }
        Ok(())
    }
}

fn draw_line(line: &Line, cell: (i32, i32), w: &Window, heights: &[f32], creek: &mut [f32]) {
    // Everything below is in pixels. The stretch outside the window has no ground to look at.
    let size = w.size as f64;
    let path = steps(line, w);
    let height = |x: f64, z: f64| -> f32 {
        let inside = x >= 0.0 && z >= 0.0 && x < size && z < size;
        if inside { heights[z as usize * w.size + x as usize] } else { f32::NAN }
    };

    // Which way is across, and how far across is the lowest ground?
    let reach = (ASIDE / w.spacing) as i32;
    let across: Vec<(f64, f64)> = (0..path.len())
        .map(|k| {
            let (a, b) = (path[k.saturating_sub(4)], path[(k + 4).min(path.len() - 1)]);
            let (dx, dz) = (b.0 - a.0, b.1 - a.1);
            let length = dx.hypot(dz).max(1e-6);
            (-dz / length, dx / length)
        })
        .collect();
    let aside: Vec<f64> = std::iter::zip(&path, &across)
        .map(|(p, a)| {
            let cost = |k: i32| {
                let there = height(p.0 + a.0 * k as f64, p.1 + a.1 * k as f64);
                let cost = there + SIDEWAYS * w.spacing as f32 * k.abs() as f32;
                if cost.is_nan() { f32::INFINITY } else { cost }
            };
            // The middle comes first, so where all is level the line stays.
            let mut best = 0;
            for k in (1..=reach).flat_map(|k| [k, -k]) {
                if cost(k) < cost(best) {
                    best = k;
                }
            }
            best as f64
        })
        .collect();

    // Even that out, or the stream would jump from side to side.
    let real: Vec<(f64, f64)> = (0..path.len())
        .map(|k| {
            let around = &aside[k.saturating_sub(5)..(k + 6).min(path.len())];
            let mean = around.iter().sum::<f64>() / around.len() as f64;
            (path[k].0 + across[k].0 * mean, path[k].1 + across[k].1 * mean)
        })
        .collect();
    let lowest: Vec<f32> = real
        .iter()
        .map(|p| {
            let around = (-1..=1).flat_map(|b| (-1..=1).map(move |a| (a as f64, b as f64)));
            around.map(|(a, b)| height(p.0 + a, p.1 + b)).fold(f32::INFINITY, f32::min)
        })
        .collect();

    for k in 0..real.len() {
        // Every step belongs to one cell, so cells that both hold this line do not draw it twice.
        let (x, z) = (w.x0 + path[k].0 * w.spacing, w.z0 + path[k].1 * w.spacing);
        if ((x / CELL).floor() as i32, (z / CELL).floor() as i32) != cell {
            continue;
        }
        let level = lowest[k.saturating_sub(UPSTREAM)..=k].iter().copied().fold(f32::INFINITY, f32::min);
        if level.is_infinite() {
            continue;
        }
        // Wider here, narrower there, by up to a third.
        let radius = (line.width / 2.0 * (1.0 + 0.33 * wave(x, z)) / w.spacing).max(0.9);
        let (px, pz) = real[k];
        let range = |c: f64| (c - radius).floor().max(0.0) as usize..(c + radius + 1.0).clamp(0.0, size) as usize;
        for row in range(pz) {
            for col in range(px) {
                if (col as f64 + 0.5 - px).hypot(row as f64 + 0.5 - pz) <= radius {
                    let here = &mut creek[row * w.size + col];
                    *here = here.min(level); // min ignores a NaN
                }
            }
        }
    }
}

/// The line in steps of about one pixel.
fn steps(line: &Line, w: &Window) -> Vec<(f64, f64)> {
    let place = |p: (f64, f64)| ((p.0 - w.x0) / w.spacing, (p.1 - w.z0) / w.spacing);
    let mut out = vec![place(line.points[0])];
    for pair in line.points.windows(2) {
        let (a, b) = (place(pair[0]), place(pair[1]));
        let count = (b.0 - a.0).hypot(b.1 - a.1).ceil().max(1.0);
        for k in 1..=count as usize {
            let t = k as f64 / count;
            out.push((a.0 + (b.0 - a.0) * t, a.1 + (b.1 - a.1) * t));
        }
    }
    out
}

/// A smooth number from -1 to 1 that changes over some tens of blocks and does not visibly repeat.
fn wave(x: f64, z: f64) -> f64 {
    let a = (x / 7.3 + 1.7 * (z / 23.0).sin()).sin();
    let b = (z / 9.1 + 2.1 * (x / 31.0).sin()).sin();
    (a + b) / 2.0
}

/// Read a cell; the layout is in `python/creek_cells.py`. `None` if it is damaged.
fn parse(bytes: &[u8]) -> Option<Vec<Line>> {
    let mut rest = bytes.strip_prefix(b"CRK1")?;
    let mut take = |n: usize| -> Option<&[u8]> {
        let (head, tail) = rest.split_at_checked(n)?;
        rest = tail;
        Some(head)
    };
    let int = |b: &[u8]| i32::from_le_bytes([b[0], b[1], b[2], b[3]]);
    let short = |b: &[u8]| i16::from_le_bytes([b[0], b[1]]) as i32;
    let count = int(take(4)?);
    let mut out = Vec::new();
    for _ in 0..count {
        let head = take(4)?;
        let (width, dry, points) = (head[0] as f64 / 4.0, head[1] == 1, u16::from_le_bytes([head[2], head[3]]) as usize);
        let first = take(8)?;
        let (mut x, mut z) = (int(first), int(&first[4..]));
        let mut line = Line { width, dry, points: vec![(x as f64 / 4.0, z as f64 / 4.0)] };
        for change in take(points.checked_sub(1)? * 4)?.chunks_exact(4) {
            x += short(change);
            z += short(&change[2..]);
            line.points.push((x as f64 / 4.0, z as f64 / 4.0));
        }
        out.push(line);
    }
    Some(out)
}

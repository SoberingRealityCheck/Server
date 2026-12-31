//! Lakes, rivers and sea: where they are, and how high their surface is.
//!
//! In the US the outlines are USGS polygons, cut into cells by `python/water_cells.py`. Elsewhere
//! they are OpenStreetMap's, from `python/abroad_cells.py`, and where that has none, the land cover
//! map's. The coast is OpenStreetMap's everywhere. Streams too narrow for an outline are in `creeks.rs`.
//! Heights come from the ground data: USGS survey maps have no
//! lake beds, only the flat surface of the water.

use crate::cache::Cache;
use crate::cover;
use crate::creeks::Creeks;
use crate::heights::{Ground, Heights, WORLD_DETAIL, Window};
use std::collections::VecDeque;
use std::io::Read;
use std::sync::Arc;

const LAKE: u8 = 1;
const RIVER: u8 = 2;
const SEA: u8 = 3;
/// A lake or a river; its surface tells.
const UNSURE: u8 = 4;
/// Metres of slope that make it a river.
const SLOPING: f32 = 3.0;
/// How far a lake may spread past its drawn outline over ground that is just as flat, in pixels.
pub const SPREAD: u32 = 24;
/// Land cover outlines climb a little way up the shore, so there the surface is the lowest ground
/// under water this near, in pixels.
pub const LOWEST: usize = 16;
/// Radius for evening out a river's surface where the source is coarse, in pixels.
pub const EVEN: usize = 8;

/// Cells come in bundles of this many each way.
const PACK: i32 = 16;

pub struct Polygon {
    pub kind: u8,
    pub samples: Vec<(i32, i32)>, // points well inside a lake, in quarter blocks
    pub rings: Vec<Vec<(i32, i32)>>,
}

pub struct Water {
    packs: Packs,
    cells: Cache<(&'static str, u8, i32, i32), Option<Arc<Vec<Polygon>>>>,
    /// Of each lake: the middle height, and how much its sample points differ.
    levels: Cache<(i32, i32, u32), (f32, f32)>,
    creeks: Creeks,
}

impl Water {
    pub fn new() -> Water {
        Water { packs: Packs::new(), cells: Cache::new(400), levels: Cache::new(20_000), creeks: Creeks::new() }
    }

    fn cell(&self, h: &Heights, map: &'static str, zoom: u8, cx: i32, cz: i32) -> Result<Option<Arc<Vec<Polygon>>>, String> {
        self.cells.get(&(map, zoom, cx, cz), || {
            let Some(bytes) = self.packs.cell(h, &format!("{map}/{zoom}"), cx, cz)? else { return Ok(None) };
            Ok(Some(Arc::new(parse(&bytes).ok_or("damaged water cell")?)))
        })
    }

    /// A lake's surface: the middle one of the ground heights at its sample points, and how much they differ.
    fn level(&self, h: &Heights, lake: &Polygon, spacing: f64) -> Result<(f32, f32), String> {
        let Some(&(x, z)) = lake.samples.first() else { return Ok((f32::NAN, 0.0)) };
        // Close up, both fine levels must agree; far off, the coarse source is enough.
        let spacing = spacing.max(4.0);
        self.levels.get(&(x, z, spacing as u32), || {
            let blocks: Vec<_> =
                lake.samples.iter().map(|p| (p.0 as f64 / 4.0, p.1 as f64 / 4.0)).collect();
            let mut heights = h.points(&blocks, spacing)?;
            heights.retain(|h| !h.is_nan());
            heights.sort_by(f32::total_cmp);
            let Some(&middle) = heights.get(heights.len() / 2) else { return Ok((f32::NAN, 0.0)) };
            Ok((middle, heights[heights.len() - 1] - heights[0]))
        })
    }

    /// The water surface (NaN where dry), and the beds that have water only at times. Also fits the ground to it: sea floor in, lake edges flat.
    pub fn surface(&self, h: &Heights, w: &Window, ground: &mut Ground) -> Result<(Vec<f32>, Vec<bool>), String> {
        let (zoom, cell_size) = if w.spacing <= 16.0 { (0, 8192.0) } else { (1, 131_072.0) };
        let n = w.size * w.size;
        let mut kinds = vec![0u8; n];
        let mut water = vec![f32::NAN; n];
        let mut unmapped = vec![false; n];

        let reach = w.size as f64 * w.spacing;
        let span = |from: f64| (from / cell_size).floor() as i32..=((from + reach) / cell_size).floor() as i32;
        for cz in span(w.z0) {
            for cx in span(w.x0) {
                let home = self.cell(h, "water", zoom, cx, cz)?;
                if home.is_none() {
                    let pixels = |c: i32, from: f64| {
                        let p = |c: f64| ((c * cell_size - from) / w.spacing).round().clamp(0.0, w.size as f64) as usize;
                        p(c as f64)..p(c as f64 + 1.0)
                    };
                    for row in pixels(cz, w.z0) {
                        unmapped[row * w.size..][pixels(cx, w.x0)].fill(true);
                    }
                }
                let abroad = self.cell(h, "abroad", zoom, cx, cz)?;
                for polygon in home.iter().chain(&abroad).flat_map(|cell| cell.iter()) {
                    let mut inside = Vec::new();
                    fill(&polygon.rings, w, |i| inside.push(i));
                    if inside.is_empty() {
                        continue;
                    }
                    let (level, slope) = match polygon.kind {
                        LAKE | UNSURE => self.level(h, polygon, w.spacing)?,
                        _ => (f32::NAN, 0.0),
                    };
                    let kind = match polygon.kind {
                        UNSURE if slope > SLOPING => RIVER,
                        UNSURE => LAKE,
                        known => known,
                    };
                    let level = if kind == RIVER { f32::NAN } else { level };
                    for i in inside {
                        // Where shapes overlap, a lake beats a river, and a river beats the sea.
                        if kinds[i] == 0 || kind < kinds[i] {
                            kinds[i] = kind;
                            water[i] = level;
                        }
                    }
                }
            }
        }

        // The coastline. Where the US map covers the shore it knows better, except on ground this low.
        for cz in span(w.z0) {
            for cx in span(w.x0) {
                let cell = self.cell(h, "sea", zoom, cx, cz)?;
                for polygon in cell.iter().flat_map(|cell| cell.iter()) {
                    fill(&polygon.rings, w, |i| {
                        let rough = unmapped[i] || ground.detail[i] == WORLD_DETAIL;
                        if kinds[i] == 0 && (rough || ground.heights[i] < 1.0) {
                            kinds[i] = SEA;
                        }
                    });
                }
            }
        }

        // Outside the US outlines may be missing, so ask the land cover map too.
        for i in 0..n {
            unmapped[i] |= ground.detail[i] == WORLD_DETAIL;
        }
        let mut from_cover = vec![false; n];
        if unmapped.contains(&true) {
            for (i, share) in cover::water_share(h, w)?.into_iter().enumerate() {
                if unmapped[i] && kinds[i] == 0 && share > 0.5 {
                    kinds[i] = if ground.heights[i] < 0.5 { SEA } else { RIVER };
                    from_cover[i] = kinds[i] == RIVER;
                }
            }
        }
        // The drawn coast can lie a little off the real one. The strip of water between them is sea, not a river.
        if from_cover.contains(&true) {
            let coast = self.coastal_water(h, w)?;
            for i in 0..n {
                if from_cover[i] && coast(i) {
                    kinds[i] = SEA;
                    from_cover[i] = false;
                }
            }
        }
        // USGS has patches of exactly 0 in the sea; land that low is never exactly 0.
        let maybe_sea = |i: usize| ground.heights[i] == 0.0 && ground.detail[i] != WORLD_DETAIL;
        if kinds.contains(&SEA) || (0..n).any(maybe_sea) {
            let floor = h.sea_floor(w)?;
            for i in 0..n {
                if kinds[i] == 0 && maybe_sea(i) && floor[i] < -0.5 {
                    kinds[i] = SEA;
                }
            }
            for i in 0..n {
                if kinds[i] == SEA {
                    // The coastline is far better than the worldwide heights, which have false islands.
                    if ground.detail[i] != WORLD_DETAIL && ground.heights[i] > 2.0 {
                        kinds[i] = 0; // a cliff or pier the outline cut through
                        continue;
                    }
                    water[i] = 0.0;
                    ground.heights[i] = if floor[i] < -0.5 { floor[i] } else { 0.0 };
                }
            }
        }

        // On small islands and beaches the worldwide heights can still be the sea bed's, and a few
        // pits inland are errors: outside the US, no land here is below -50 m.
        let below: Vec<usize> = (0..n)
            .filter(|&i| kinds[i] == 0 && ground.detail[i] == WORLD_DETAIL && ground.heights[i] < 0.0)
            .collect();
        if !below.is_empty() {
            let sea: Vec<f32> = kinds.iter().map(|&k| if k == SEA { 1.0 } else { 0.0 }).collect();
            let near = average(&sea, w.size, 4, |_| true);
            for i in below {
                if near[i] > 0.0 || ground.heights[i] < -50.0 {
                    ground.heights[i] = 1.0;
                }
            }
        }

        // Rivers slope, so their surface is the ground itself, evened out where the source is coarse.
        if kinds.contains(&RIVER) {
            // Worldwide heights are too rough for that: in a gorge, the walls and trees blur into the river.
            // There it is the lowest ground nearby, after a little averaging so that one bad pixel can't set it.
            let blurred: Vec<bool> =
                (0..n).map(|i| from_cover[i] || kinds[i] == RIVER && ground.detail[i] >= WORLD_DETAIL).collect();
            let even = if w.spacing < 20.0 && ground.detail.iter().any(|&d| d > 1) {
                let mut rough = ground.heights.clone();
                if blurred.contains(&true) {
                    let reach = |metres: f64, most: usize| ((metres / w.spacing) as usize).clamp(1, most);
                    let calm = average(&rough, w.size, reach(16.0, 4), |i| blurred[i]);
                    let low = lowest(&calm, w.size, reach(64.0, LOWEST), |i| blurred[i]);
                    (0..n).filter(|&i| blurred[i]).for_each(|i| rough[i] = low[i]);
                }
                average(&rough, w.size, reach_even(w.spacing), |i| kinds[i] == RIVER)
            } else {
                ground.heights.clone()
            };
            for i in 0..n {
                if kinds[i] != RIVER {
                    continue;
                }
                let level = if ground.detail[i] > 1 { even[i] } else { ground.heights[i] };
                if ground.heights[i] > level + if blurred[i] { 25.0 } else { 2.0 } {
                    continue; // a bank, not water
                }
                water[i] = level;
                ground.heights[i] = level;
            }
        }

        let mut shore = VecDeque::new();
        for i in 0..n {
            if kinds[i] == LAKE {
                if water[i].is_nan() {
                    water[i] = ground.heights[i];
                }
                // The worldwide heights are rough, even on water.
                let bank = if ground.detail[i] >= WORLD_DETAIL { 12.0 } else { 1.5 };
                if ground.heights[i] > water[i] + bank {
                    water[i] = f32::NAN; // the outline is off here: this is a bank
                    kinds[i] = 0;
                } else {
                    ground.heights[i] = ground.heights[i].min(water[i]);
                    shore.push_back((i, 0));
                }
            }
        }
        // Outlines are a few metres off. Let the lake spread over ground at the same height.
        while let Some((i, steps)) = shore.pop_front() {
            if steps == SPREAD {
                continue;
            }
            let (c, r) = (i % w.size, i / w.size);
            let around = [
                (c > 0).then(|| i - 1),
                (c + 1 < w.size).then(|| i + 1),
                (r > 0).then(|| i - w.size),
                (r + 1 < w.size).then(|| i + w.size),
            ];
            for j in around.into_iter().flatten() {
                // The two maps outline one lake a little differently: one lake, one level.
                let same_lake = from_cover[j] && kinds[j] == RIVER && (ground.heights[j] - water[i]).abs() < 4.0;
                if same_lake || kinds[j] == 0 && (ground.heights[j] - water[i]).abs() < 0.15 {
                    kinds[j] = LAKE;
                    water[j] = water[i];
                    ground.heights[j] = ground.heights[j].min(water[i]);
                    shore.push_back((j, steps + 1));
                }
            }
        }
        let mut wash = vec![false; n];
        if zoom == 0 {
            for cz in span(w.z0) {
                for cx in span(w.x0) {
                    let cell = self.cell(h, "washes", 0, cx, cz)?;
                    for polygon in cell.iter().flat_map(|cell| cell.iter()) {
                        fill(&polygon.rings, w, |i| wash[i] = true);
                    }
                }
            }
        }
        self.creeks.draw(&self.packs, h, w, ground, &mut water, &mut wash)?;
        // The game takes water at exactly 0 for sea.
        for i in 0..n {
            if kinds[i] != SEA && water[i].abs() < 0.2 {
                water[i] = 0.25;
            }
            wash[i] &= water[i].is_nan();
        }
        Ok((water, wash))
    }
}

/// Water on the land cover map this near the drawn sea, and joined to it, is sea too. In metres.
const OFF_COAST: f64 = 304.0;

impl Water {
    /// Tells for each pixel of the window if it is in or next to land cover water that the sea reaches within OFF_COAST.
    fn coastal_water(&self, h: &Heights, w: &Window) -> Result<impl Fn(usize) -> bool, String> {
        // A coarser and wider window. It lies on the same grid for every tile, so neighbours agree.
        let spacing = w.spacing.max(8.0);
        let steps = (OFF_COAST / spacing).ceil() as usize;
        let start = |from: f64| (from / spacing).floor() * spacing - (steps + 2) as f64 * spacing;
        let size = (w.size as f64 * w.spacing / spacing).ceil() as usize + 2 * steps + 5;
        let wide = Window { x0: start(w.x0), z0: start(w.z0), spacing, size };

        let (zoom, cell_size) = if w.spacing <= 16.0 { (0, 8192.0) } else { (1, 131_072.0) };
        let span = |from: f64| {
            (from / cell_size).floor() as i32..=((from + size as f64 * spacing) / cell_size).floor() as i32
        };
        let mut reached = vec![false; size * size];
        for cz in span(wide.z0) {
            for cx in span(wide.x0) {
                let cell = self.cell(h, "sea", zoom, cx, cz)?;
                for polygon in cell.iter().flat_map(|cell| cell.iter()) {
                    fill(&polygon.rings, &wide, |i| reached[i] = true);
                }
            }
        }
        if reached.contains(&true) {
            let wet = cover::water_share(h, &wide)?;
            let mut edge: Vec<usize> = (0..size * size).filter(|&i| reached[i]).collect();
            for _ in 0..steps {
                let mut next = Vec::new();
                for i in edge {
                    let (c, r) = (i % size, i / size);
                    for r in r.saturating_sub(1)..(r + 2).min(size) {
                        for c in c.saturating_sub(1)..(c + 2).min(size) {
                            let j = r * size + c;
                            if !reached[j] && wet[j] > 0.5 {
                                reached[j] = true;
                                next.push(j);
                            }
                        }
                    }
                }
                edge = next;
            }
        }
        let (x0, z0, fine, across) = (w.x0, w.z0, w.spacing, w.size);
        Ok(move |i: usize| {
            let place = |k: usize, from: f64, first: f64| ((from + (k as f64 + 0.5) * fine - first) / spacing) as usize;
            let (c, r) = (place(i % across, x0, wide.x0), place(i / across, z0, wide.z0));
            (r - 1..=r + 1).any(|r| (c - 1..=c + 1).any(|c| reached[r * size + c]))
        })
    }
}

/// The bundles of cells made by the scripts in `python/`.
pub struct Packs(Cache<String, Option<Arc<Vec<u8>>>>);

impl Packs {
    pub fn new() -> Packs {
        Packs(Cache::new(40))
    }

    /// The unpacked cell, or `None` if there is no data.
    pub fn cell(&self, h: &Heights, folder: &str, cx: i32, cz: i32) -> Result<Option<Vec<u8>>, String> {
        let path = format!("{folder}/{}_{}.wpk", cx.div_euclid(PACK), cz.div_euclid(PACK));
        let pack = self.0.get(&path, || Ok(h.web.own(&path)?.map(Arc::new)))?;
        let Some(packed) = pack.as_deref().and_then(|pack| find_in_pack(pack, cx, cz)) else { return Ok(None) };
        let mut bytes = Vec::new();
        flate2::read::GzDecoder::new(packed).read_to_end(&mut bytes).map_err(|e| e.to_string())?;
        Ok(Some(bytes))
    }
}

/// A cell's bytes inside its pack; the layout is in `python/water_pack.py`.
fn find_in_pack(pack: &[u8], cx: i32, cz: i32) -> Option<&[u8]> {
    let count = u32::from_le_bytes(pack.get(4..8)?.try_into().ok()?) as usize;
    let mut wanted = cx.to_le_bytes().to_vec();
    wanted.extend(cz.to_le_bytes());
    let entry = pack.get(8..8 + 16 * count)?.chunks_exact(16).find(|e| e[..8] == wanted)?;
    let number = |b: &[u8]| u32::from_le_bytes([b[0], b[1], b[2], b[3]]) as usize;
    let (start, length) = (number(&entry[8..]), number(&entry[12..]));
    pack.get(start..start + length)
}

/// Read a cell file; the layout is in `python/water_cells.py`. `None` if it is damaged.
pub fn parse(bytes: &[u8]) -> Option<Vec<Polygon>> {
    let mut rest = bytes.strip_prefix(b"WCL1")?;
    let mut take = |n: usize| -> Option<&[u8]> {
        let (head, tail) = rest.split_at_checked(n)?;
        rest = tail;
        Some(head)
    };
    let int = |b: &[u8]| i32::from_le_bytes([b[0], b[1], b[2], b[3]]);
    let points = |b: &[u8]| b.chunks_exact(8).map(|p| (int(p), int(&p[4..]))).collect::<Vec<_>>();
    let count = int(take(4)?);
    let mut out = Vec::new();
    for _ in 0..count {
        let head = take(4)?;
        let (kind, samples, rings) = (head[0], head[1] as usize, u16::from_le_bytes([head[2], head[3]]));
        let samples = points(take(samples * 8)?);
        let mut polygon = Polygon { kind, samples, rings: Vec::new() };
        for _ in 0..rings {
            let n = int(take(4)?) as usize;
            polygon.rings.push(points(take(n * 8)?));
        }
        out.push(polygon);
    }
    Some(out)
}

/// Call `paint` for every pixel whose centre is inside the rings (a ring inside a ring is a hole).
pub fn fill(rings: &[Vec<(i32, i32)>], w: &Window, mut paint: impl FnMut(usize)) {
    // Each row collects the places where an edge crosses it; pixels lie between pairs of crossings.
    let mut rows: Vec<Vec<f64>> = vec![Vec::new(); w.size];
    let place = |p: (i32, i32)| {
        ((p.0 as f64 / 4.0 - w.x0) / w.spacing - 0.5, (p.1 as f64 / 4.0 - w.z0) / w.spacing - 0.5)
    };
    for ring in rings {
        for k in 0..ring.len() {
            let (a, b) = (place(ring[k]), place(ring[(k + 1) % ring.len()]));
            let (low, high) = if a.1 < b.1 { (a, b) } else { (b, a) };
            let from = low.1.ceil().max(0.0) as usize;
            let to = high.1.ceil().clamp(0.0, w.size as f64) as usize;
            for row in from..to {
                rows[row].push(low.0 + (high.0 - low.0) * (row as f64 - low.1) / (high.1 - low.1));
            }
        }
    }
    for (row, crossings) in rows.iter_mut().enumerate() {
        crossings.sort_by(f64::total_cmp);
        for pair in crossings.chunks_exact(2) {
            let from = pair[0].ceil().max(0.0) as usize;
            let to = pair[1].ceil().clamp(0.0, w.size as f64) as usize;
            for col in from..to {
                paint(row * w.size + col);
            }
        }
    }
}

/// The lowest value in a (2 * reach + 1) square, counting only pixels that are `in_use`.
fn lowest(values: &[f32], size: usize, reach: usize, in_use: impl Fn(usize) -> bool) -> Vec<f32> {
    // Along rows first, then along columns of that result: the same answer for far less work.
    let start: Vec<f32> =
        (0..values.len()).map(|i| if in_use(i) { values[i] } else { f32::INFINITY }).collect();
    let pass = |from: &[f32], step: usize, place: fn(usize, usize) -> usize| -> Vec<f32> {
        (0..from.len())
            .map(|i| {
                let k = place(i, size);
                let (back, ahead) = (reach.min(k), reach.min(size - 1 - k));
                (0..=back + ahead).map(|j| from[i - back * step + j * step]).fold(f32::INFINITY, f32::min)
            })
            .collect()
    };
    pass(&pass(&start, 1, |i, size| i % size), size, |i, size| i / size)
}

/// Coarse levels need less evening out: their pixels already are averages.
fn reach_even(spacing: f64) -> usize {
    if spacing < 10.0 { EVEN } else { EVEN / 4 }
}

/// Mean over a (2 * reach + 1) square, counting only pixels that are `in_use`.
pub fn average(values: &[f32], size: usize, reach: usize, in_use: impl Fn(usize) -> bool) -> Vec<f32> {
    // sums[r][c] = total of everything above and left of (c, r), so any square is four look-ups.
    let wide = size + 1;
    let mut sums = vec![(0.0f64, 0.0f64); wide * wide];
    for r in 0..size {
        let mut line = (0.0, 0.0);
        for c in 0..size {
            let i = r * size + c;
            if in_use(i) {
                line = (line.0 + values[i] as f64, line.1 + 1.0);
            }
            let above = sums[r * wide + c + 1];
            sums[(r + 1) * wide + c + 1] = (above.0 + line.0, above.1 + line.1);
        }
    }
    (0..size * size)
        .map(|i| {
            let (c, r) = (i % size, i / size);
            let (c0, r0) = (c.saturating_sub(reach), r.saturating_sub(reach));
            let (c1, r1) = ((c + reach + 1).min(size), (r + reach + 1).min(size));
            let at = |r: usize, c: usize| sums[r * wide + c];
            let (a, b, c, d) = (at(r1, c1), at(r0, c1), at(r1, c0), at(r0, c0));
            ((a.0 - b.0 - c.0 + d.0) / (a.1 - b.1 - c.1 + d.1).max(1.0)) as f32
        })
        .collect()
}

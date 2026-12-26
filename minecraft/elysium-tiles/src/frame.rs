//! Map maths: blocks <-> longitude/latitude (see FORMAT.md), and the grids our sources use.

use std::f64::consts::{FRAC_PI_4, PI};

const A: f64 = 6378137.0; // Earth's radius at the equator, metres
const F: f64 = 1.0 / 298.257223563; // how flattened Earth is

/// A Lambert conformal conic: Earth wrapped onto a cone that cuts it at two latitudes.
/// x grows east and z grows south.
pub struct Frame {
    lon0: f64,
    e: f64,
    n: f64,
    c: f64,
    r0: f64,
}

impl Frame {
    /// The world's own frame. Same numbers as `WorldFrame.java`.
    pub fn world() -> Frame {
        Frame::conic(30.0, 50.0, 40.0, -100.0)
    }

    /// The Canadian survey's (EPSG:3979).
    pub fn canada() -> Frame {
        Frame::conic(49.0, 77.0, 49.0, -95.0)
    }

    /// True to scale at latitudes `lat1` and `lat2`, with (0, 0) at `lat0`, `lon0`.
    fn conic(lat1: f64, lat2: f64, lat0: f64, lon0: f64) -> Frame {
        let e = (F * (2.0 - F)).sqrt();
        let m = |lat: f64| lat.cos() / (1.0 - (e * lat.sin()).powi(2)).sqrt();
        let (p1, p2) = (lat1.to_radians(), lat2.to_radians());
        let n = (m(p1) / m(p2)).ln() / (cone(p1, e) / cone(p2, e)).ln();
        let c = A * m(p1) / (n * cone(p1, e).powf(n));
        let r0 = c * cone(lat0.to_radians(), e).powf(n);
        Frame { lon0, e, n, c, r0 }
    }

    pub fn to_block(&self, lon: f64, lat: f64) -> (f64, f64) {
        let r = self.c * cone(lat.to_radians(), self.e).powf(self.n);
        let a = self.n * ((lon - self.lon0 + 540.0).rem_euclid(360.0) - 180.0).to_radians();
        (r * a.sin(), r * a.cos() - self.r0)
    }

    /// Longitude runs on past -180, down to -280, so that it has no jump inside the map.
    pub fn to_lonlat(&self, x: f64, z: f64) -> (f64, f64) {
        let south = self.r0 + z;
        let t = (x.hypot(south) / self.c).powf(1.0 / self.n);
        let mut lat = 0.0;
        for _ in 0..7 {
            let s = self.e * f64::sin(lat);
            lat = PI / 2.0 - 2.0 * (t * ((1.0 - s) / (1.0 + s)).powf(self.e / 2.0)).atan();
        }
        (self.lon0 + (x.atan2(south) / self.n).to_degrees(), lat.to_degrees())
    }
}

fn cone(lat: f64, e: f64) -> f64 {
    let s = e * lat.sin();
    (FRAC_PI_4 - lat / 2.0).tan() / ((1.0 - s) / (1.0 + s)).powf(e / 2.0)
}

/// Longitude/latitude -> UTM easting, northing in metres (used by the 1 m lidar files).
pub fn to_utm(lon: f64, lat: f64, zone: i32) -> (f64, f64) {
    let (k0, e2) = (0.9996, F * (2.0 - F));
    let ep2 = e2 / (1.0 - e2);
    let (p, l) = (lat.to_radians(), (lon - (zone * 6 - 183) as f64).to_radians());
    let nn = A / (1.0 - e2 * p.sin().powi(2)).sqrt();
    let (t, c, a) = (p.tan().powi(2), ep2 * p.cos().powi(2), l * p.cos());
    let (e4, e6) = (e2 * e2, e2 * e2 * e2);
    let m = A
        * ((1.0 - e2 / 4.0 - 3.0 * e4 / 64.0 - 5.0 * e6 / 256.0) * p
            - (3.0 * e2 / 8.0 + 3.0 * e4 / 32.0 + 45.0 * e6 / 1024.0) * (2.0 * p).sin()
            + (15.0 * e4 / 256.0 + 45.0 * e6 / 1024.0) * (4.0 * p).sin()
            - (35.0 * e6 / 3072.0) * (6.0 * p).sin());
    let east = a + (1.0 - t + c) * a.powi(3) / 6.0
        + (5.0 - 18.0 * t + t * t + 72.0 * c - 58.0 * ep2) * a.powi(5) / 120.0;
    let north = a * a / 2.0
        + (5.0 - t + 9.0 * c + 4.0 * c * c) * a.powi(4) / 24.0
        + (61.0 - 58.0 * t + t * t + 600.0 * c - 330.0 * ep2) * a.powi(6) / 720.0;
    (500_000.0 + k0 * nn * east, k0 * (m + nn * p.tan() * north))
}

/// Longitude/latitude -> position on the square web map, 0..1 from its top-left corner.
pub fn to_web(lon: f64, lat: f64) -> (f64, f64) {
    let y = (FRAC_PI_4 + lat.to_radians() / 2.0).tan().ln();
    ((lon + 180.0) / 360.0, 0.5 - y / (2.0 * PI))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn known_places() {
        let f = Frame::world();
        let (x, z) = f.to_block(-110.8024, 43.7412); // Grand Teton, from PROJ
        assert!((x + 856468.0).abs() < 1.0 && (z + 461707.0).abs() < 1.0, "{x} {z}");
        let (lon, lat) = f.to_lonlat(x, z);
        assert!((lon + 110.8024).abs() < 1e-9 && (lat - 43.7412).abs() < 1e-9);
        let (x, z) = Frame::canada().to_block(-114.07, 51.05); // Calgary, from PROJ
        assert!((x - (-1307487.1)).abs() < 1.0 && (z - (-424636.0)).abs() < 1.0, "{x} {z}");
        let (e, n) = to_utm(-110.8024, 43.7412, 12); // from PROJ, EPSG:32612
        assert!((e - 515911.106).abs() < 0.01 && (n - 4843148.118).abs() < 0.01, "{e} {n}");
    }
}

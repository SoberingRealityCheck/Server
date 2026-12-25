//! Inverse transverse Mercator, UTM zone 12 on GRS80: the same series as `utm_to_lonlat` in the
//! Python. The formulas are copied term by term, so do not "simplify" them: regrouping
//! floating-point arithmetic can change the last bit of the result.
//!
//! `f64` is Python's float. `powi(2)` is x*x (what numpy does for `x**2`); `powf` is the general
//! power function (what numpy does for other exponents).

/// (easting, northing) in metres -> (longitude, latitude) in degrees.
pub fn utm_to_lonlat(e: f64, n: f64) -> (f64, f64) {
    let a = 6378137.0_f64;
    let f = 1.0 / 298.257222101;
    let k0 = 0.9996;
    let e2: f64 = f * (2.0 - f);
    let ep2 = e2 / (1.0 - e2);
    let e1 = (1.0 - (1.0 - e2).sqrt()) / (1.0 + (1.0 - e2).sqrt());

    let mu =
        n / k0 / (a * (1.0 - e2 / 4.0 - 3.0 * e2.powf(2.0) / 64.0 - 5.0 * e2.powf(3.0) / 256.0));
    let p1 = mu
        + (3.0 * e1 / 2.0 - 27.0 * e1.powf(3.0) / 32.0) * (2.0 * mu).sin()
        + (21.0 * e1.powf(2.0) / 16.0 - 55.0 * e1.powf(4.0) / 32.0) * (4.0 * mu).sin()
        + (151.0 * e1.powf(3.0) / 96.0) * (6.0 * mu).sin()
        + (1097.0 * e1.powf(4.0) / 512.0) * (8.0 * mu).sin();

    let (s, c, t) = (p1.sin(), p1.cos(), p1.tan());
    let nn = a / (1.0 - e2 * s * s).sqrt(); // "N" in the Python
    let tt = t * t; // "T"
    let cc = ep2 * c * c; // "C"
    let r = a * (1.0 - e2) / (1.0 - e2 * s * s).powf(1.5);
    let d = (e - 500000.0) / (nn * k0);

    let lat = p1
        - (nn * t / r)
            * (d.powi(2) / 2.0
                - (5.0 + 3.0 * tt + 10.0 * cc - 4.0 * cc.powi(2) - 9.0 * ep2) * d.powf(4.0) / 24.0
                + (61.0 + 90.0 * tt + 298.0 * cc + 45.0 * tt.powi(2)
                    - 252.0 * ep2
                    - 3.0 * cc.powi(2))
                    * d.powf(6.0)
                    / 720.0);
    let lon = (d - (1.0 + 2.0 * tt + cc) * d.powf(3.0) / 6.0
        + (5.0 - 2.0 * cc + 28.0 * tt - 3.0 * cc.powi(2) + 8.0 * ep2 + 24.0 * tt.powi(2))
            * d.powf(5.0)
            / 120.0)
        / c;

    (lon.to_degrees() - 111.0, lat.to_degrees())
}

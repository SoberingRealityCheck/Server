//! Stands in for elysium-tiles: same command line and HTTP, fake tiles.
//! A fake starts with "FAKE", so the Worker never files it as a real tile.
use std::io::{BufRead, BufReader, Write};
use std::net::{TcpListener, TcpStream};
use std::process::Command;
use std::{env, thread, time::Duration};

/// HTTP status of a download, to prove the container can reach its sources.
fn probe(url: &str, token: Option<&str>) -> String {
    let mut c = Command::new("curl");
    c.args(["-s", "-m", "10", "-r", "0-99", "-o", "/dev/null", "-w", "%{http_code}"]);
    if let Some(t) = token {
        c.args(["-H", &format!("Authorization: Bearer {t}")]);
    }
    let out = c.arg(url).output();
    out.map_or("no curl".into(), |o| String::from_utf8_lossy(&o.stdout).into_owned())
}

fn answer(mut s: TcpStream) -> std::io::Result<()> {
    let mut lines = BufReader::new(s.try_clone()?).lines();
    let first = lines.next().unwrap_or(Ok(String::new()))?;
    while let Some(Ok(l)) = lines.next() {
        if l.is_empty() {
            break;
        }
    }
    let path = first.split(' ').nth(1).unwrap_or("");
    let body = if path == "/health" {
        b"ok".to_vec()
    } else {
        let data = env::var("EARTH_DATA_URL").unwrap_or_default();
        let token = env::var("EARTH_TOKEN").unwrap_or_default();
        let own = probe(&format!("{data}/selftest/ping.txt"), Some(&token));
        let usgs = probe("https://prd-tnm.s3.amazonaws.com/index.html", None);
        thread::sleep(Duration::from_millis(500));
        let mut b = format!("FAKE {path} data={own} usgs={usgs}\n").into_bytes();
        b.resize(60_000, b'.');
        b
    };
    write!(s, "HTTP/1.1 200 OK\r\nContent-Type: application/octet-stream\r\nContent-Length: {}\r\nConnection: close\r\n\r\n", body.len())?;
    s.write_all(&body)
}

fn main() {
    let args: Vec<String> = env::args().collect();
    let port = args.iter().position(|a| a == "--port").and_then(|i| args.get(i + 1)).map_or("8080", |p| p);
    let listener = TcpListener::bind(format!("0.0.0.0:{port}")).expect("port in use");
    for s in listener.incoming().flatten() {
        thread::spawn(move || answer(s));
    }
}

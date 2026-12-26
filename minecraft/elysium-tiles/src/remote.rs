//! Downloads: whole files, or just a byte range of a big one. Every piece is kept on disk.

use std::collections::hash_map::DefaultHasher;
use std::fs;
use std::hash::{Hash, Hasher};
use std::io::{self, Read, Seek, SeekFrom};
use std::path::PathBuf;
use std::sync::atomic::{AtomicU64, Ordering};
use std::sync::{Arc, Mutex};
use std::time::Duration;

const KEEP_ON_DISK: u64 = 6 << 30; // bytes; past this the folder is emptied
/// How much to read at once while looking through a file's header: a little first, because most
/// headers are small, then a lot, because the others are huge.
const HEAD: u64 = 64 << 10;
const MORE_HEAD: u64 = 4 << 20;

pub struct Web {
    agent: ureq::Agent,
    dir: PathBuf,
    written: AtomicU64,
    /// Our own data folder: a URL or a local path, and the password for the URL.
    data: String,
    token: String,
}

impl Web {
    pub fn new(dir: PathBuf, data: String, token: String) -> Web {
        use ureq::tls::{RootCerts, TlsConfig};
        let tls = TlsConfig::builder().root_certs(RootCerts::PlatformVerifier).build();
        let agent = ureq::Agent::config_builder()
            .tls_config(tls)
            .http_status_as_error(false)
            .timeout_global(Some(Duration::from_secs(60)))
            .user_agent("tile-maker")
            .build()
            .into();
        Web { agent, dir, written: AtomicU64::new(0), data, token }
    }

    /// Bytes `from..from + len` of a file (fewer at its end), or `None` if there is no such file.
    pub fn range(&self, url: &str, from: u64, len: u64) -> Result<Option<Vec<u8>>, String> {
        self.kept(&format!("{url} {from} {len}"), || {
            self.download(url, Some(format!("bytes={from}-{}", from + len - 1)), None)
        })
    }

    pub fn whole(&self, url: &str) -> Result<Option<Vec<u8>>, String> {
        self.kept(url, || self.download(url, None, None))
    }

    /// A file from our own data folder.
    pub fn own(&self, path: &str) -> Result<Option<Vec<u8>>, String> {
        let from = format!("{}/{path}", self.data);
        if self.data.starts_with("http") {
            return self.kept(&from, || self.download(&from, None, Some(&self.token)));
        }
        match fs::read(&from) {
            Ok(bytes) => Ok(Some(bytes)),
            Err(e) if e.kind() == io::ErrorKind::NotFound => Ok(None),
            Err(e) => Err(format!("{from}: {e}")),
        }
    }

    /// Look on disk first. "No such file" is remembered as an empty file.
    fn kept(
        &self,
        name: &str,
        get: impl FnOnce() -> Result<Option<Vec<u8>>, String>,
    ) -> Result<Option<Vec<u8>>, String> {
        let mut hasher = DefaultHasher::new();
        name.hash(&mut hasher);
        let path = self.dir.join(format!("{:016x}", hasher.finish()));
        if let Ok(bytes) = fs::read(&path) {
            return Ok(if bytes.is_empty() { None } else { Some(bytes) });
        }
        let got = get()?;
        let bytes = got.as_deref().unwrap_or(&[]);
        if self.written.fetch_add(bytes.len() as u64, Ordering::Relaxed) > KEEP_ON_DISK {
            self.written.store(0, Ordering::Relaxed);
            let _ = fs::remove_dir_all(&self.dir);
        }
        // Write under another name first, so nobody reads a half-written file. A full disk is no
        // reason to fail: we have the bytes.
        let part = path.with_extension(format!("{:?}", std::thread::current().id()));
        let _ = fs::create_dir_all(&self.dir);
        let _ = fs::write(&part, bytes).and_then(|_| fs::rename(&part, &path));
        Ok(got)
    }

    fn download(
        &self,
        url: &str,
        range: Option<String>,
        token: Option<&str>,
    ) -> Result<Option<Vec<u8>>, String> {
        let mut why = String::new();
        for attempt in 0..5 {
            if attempt > 0 {
                std::thread::sleep(Duration::from_millis(300 << attempt));
            }
            let mut request = self.agent.get(url);
            if let Some(range) = &range {
                request = request.header("Range", range);
            }
            if let Some(token) = token {
                request = request.header("Authorization", format!("Bearer {token}"));
            }
            match request.call() {
                Ok(mut answer) => match answer.status().as_u16() {
                    200 | 206 => match answer.body_mut().with_config().limit(1 << 30).read_to_vec() {
                        Ok(bytes) => return Ok(Some(bytes)),
                        Err(e) => why = e.to_string(),
                    },
                    // The public buckets say 403 for a file that does not exist; our own says 404.
                    403 if token.is_none() => return Ok(None),
                    404 => return Ok(None),
                    status => why = format!("HTTP {status}"),
                },
                Err(e) => why = e.to_string(),
            }
        }
        Err(format!("download failed: {url}: {why}"))
    }
}

/// A big remote file that reads like a local one, for the `tiff` crate.
#[derive(Clone)]
pub struct RemoteFile {
    web: Arc<Web>,
    url: Arc<str>,
    /// Pieces of the header, shared by every reader of this file.
    head: Arc<Mutex<Vec<(u64, Arc<Vec<u8>>)>>>,
    /// The piece of picture this reader is working on.
    piece: (u64, Arc<Vec<u8>>),
    at: u64,
}

impl RemoteFile {
    pub fn open(web: Arc<Web>, url: &str) -> Result<Option<RemoteFile>, String> {
        let Some(first) = web.range(url, 0, HEAD)? else { return Ok(None) };
        Ok(Some(RemoteFile {
            web,
            url: url.into(),
            head: Arc::new(Mutex::new(vec![(0, Arc::new(first))])),
            piece: (0, Arc::default()),
            at: 0,
        }))
    }

    /// Fetch exactly this part in one go; the reads that follow come from it.
    pub fn prefetch(&mut self, from: u64, len: u64) -> Result<(), String> {
        let bytes = self.web.range(&self.url, from, len)?.ok_or("file has gone")?;
        if bytes.len() as u64 != len {
            return Err(format!("{}: {} of {len} bytes came", self.url, bytes.len()));
        }
        self.piece = (from, Arc::new(bytes));
        Ok(())
    }

    /// The bytes of the last `prefetch`.
    pub fn piece(&self) -> &[u8] {
        &self.piece.1
    }
}

impl Read for RemoteFile {
    fn read(&mut self, out: &mut [u8]) -> io::Result<usize> {
        let mut copy = |(from, bytes): &(u64, Arc<Vec<u8>>)| {
            let skip = self.at.checked_sub(*from)? as usize;
            let rest = bytes.get(skip..).filter(|r| !r.is_empty())?;
            let n = rest.len().min(out.len());
            out[..n].copy_from_slice(&rest[..n]);
            Some(n)
        };
        let mut n = copy(&self.piece);
        if n.is_none() {
            let mut head = self.head.lock().unwrap();
            n = head.iter().find_map(&mut copy);
            if n.is_none() {
                let from = self.at / MORE_HEAD * MORE_HEAD;
                let got = self.web.range(&self.url, from, MORE_HEAD).map_err(io::Error::other)?;
                head.push((from, Arc::new(got.unwrap_or_default())));
                n = copy(head.last().unwrap());
            }
        }
        self.at += n.unwrap_or(0) as u64;
        Ok(n.unwrap_or(0))
    }
}

impl Seek for RemoteFile {
    fn seek(&mut self, to: SeekFrom) -> io::Result<u64> {
        self.at = match to {
            SeekFrom::Start(at) => at,
            SeekFrom::Current(by) => self.at.saturating_add_signed(by),
            SeekFrom::End(_) => return Err(io::ErrorKind::Unsupported.into()),
        };
        Ok(self.at)
    }
}

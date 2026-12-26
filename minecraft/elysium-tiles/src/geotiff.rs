//! Just enough GeoTIFF: where the picture sits on the map, and its pixels.
//!
//! A big file is cut into square "chunks" (512 x 512 pixels), each compressed on its own, and also
//! holds smaller copies of itself ("overviews"). So for any tile we fetch a few chunks of the copy
//! that is about as fine as we need, and never the whole file.

use crate::cache::Cache;
use crate::remote::{RemoteFile, Web};
use std::io::Read;
use std::sync::{Arc, Mutex};
use tiff::decoder::{Decoder, DecodingResult};
use tiff::tags::Tag;

const PALETTE: u16 = 3;

/// One size of the picture.
#[derive(Clone, Copy)]
pub struct Copy {
    image: usize, // its number inside the file
    pub width: usize,
    pub height: usize,
    chunk_width: usize,
    chunk_height: usize,
}

/// Where each chunk of a copy starts in the file, and its length in bytes.
type Places = (Vec<u64>, Vec<u64>);

pub enum Pixels {
    Heights(Vec<f32>), // NaN = no data
    Classes(Vec<u8>),
}

pub struct Chunk {
    width: usize,
    pub pixels: Pixels,
}

pub type Chunks = Cache<(Arc<str>, usize, usize), Arc<Chunk>>;

pub struct GeoTiff {
    url: Arc<str>,
    /// Idle readers, with the copy each is set to. A thread takes one, or makes another.
    readers: Mutex<Vec<(usize, Decoder<RemoteFile>)>>,
    /// By image number. Canada's files have a million chunks, so this is read only once.
    places: Cache<usize, Arc<Places>>,
    file: RemoteFile,
    pub copies: Vec<Copy>, // finest first
    /// Map position of the top-left corner, and the size of a full-size pixel, in map units.
    pub left: f64,
    pub top: f64,
    pub pixel_x: f64,
    pub pixel_y: f64,
}

impl GeoTiff {
    pub fn open(web: &Arc<Web>, url: &str) -> Result<Option<GeoTiff>, String> {
        let Some(file) = RemoteFile::open(web.clone(), url)? else { return Ok(None) };
        let say = |e: tiff::TiffError| format!("{url}: {e}");
        let mut decoder = Decoder::new(file.clone()).map_err(say)?;

        // GeoTIFF says "raster point (i, j) is at map point (x, y)" and how big a pixel is.
        let scale = decoder.get_tag_f64_vec(Tag::ModelPixelScaleTag).map_err(say)?;
        let tie = decoder.get_tag_f64_vec(Tag::ModelTiepointTag).map_err(say)?; // i, j, k, x, y, z
        let mut left = tie[3] - tie[0] * scale[0];
        let mut top = tie[4] + tie[1] * scale[1];
        // Some files mean pixel *centres* by those numbers. The key list is groups of four numbers.
        let keys = decoder.get_tag_u16_vec(Tag::GeoKeyDirectoryTag).map_err(say)?;
        if keys.chunks(4).skip(1).any(|k| k[0] == 1025 && k[3] == 2) {
            left -= scale[0] / 2.0;
            top += scale[1] / 2.0;
        }

        let mut copies: Vec<Copy> = Vec::new();
        for image in 0.. {
            let (width, height) = decoder.dimensions().map_err(say)?;
            let (cw, ch) = decoder.chunk_dimensions();
            // Skip masks, which are the same size as the copy before them.
            if copies.last().is_none_or(|c| (width as usize) < c.width) {
                copies.push(Copy {
                    image,
                    width: width as usize,
                    height: height as usize,
                    chunk_width: cw as usize,
                    chunk_height: ch as usize,
                });
            }
            if !decoder.more_images() {
                break;
            }
            decoder.next_image().map_err(say)?;
        }
        Ok(Some(GeoTiff {
            url: url.into(),
            readers: Mutex::new(Vec::new()),
            places: Cache::new(32),
            file,
            copies,
            left,
            top,
            pixel_x: scale[0],
            pixel_y: scale[1],
        }))
    }

    /// The coarsest copy that still has at least one pixel per `wanted` map units.
    pub fn copy_for(&self, wanted: f64) -> Copy {
        let full = self.copies[0].width as f64;
        let fine_enough = |c: &&Copy| self.pixel_x * full / c.width as f64 <= wanted * 1.3;
        *self.copies.iter().rev().find(fine_enough).unwrap_or(&self.copies[0])
    }

    /// Map position -> pixel position in a copy (0, 0 = its top-left corner).
    pub fn place(&self, copy: &Copy, x: f64, y: f64) -> (f64, f64) {
        let (full_w, full_h) = (self.copies[0].width as f64, self.copies[0].height as f64);
        (
            (x - self.left) / self.pixel_x * copy.width as f64 / full_w,
            (self.top - y) / self.pixel_y * copy.height as f64 / full_h,
        )
    }

    pub fn reader<'a>(&'a self, copy: Copy, chunks: &'a Chunks) -> PixelReader<'a> {
        PixelReader { tiff: self, copy, chunks, held: Vec::new() }
    }

    fn load(&self, copy: &Copy, index: usize) -> Result<Arc<Chunk>, String> {
        let say = |e: tiff::TiffError| format!("{}: {e}", self.url);
        let idle = {
            let mut readers = self.readers.lock().unwrap();
            let ready = readers.iter().position(|r| r.0 == copy.image);
            ready.or(readers.len().checked_sub(1)).map(|i| readers.swap_remove(i))
        };
        let (set_to, mut decoder) = match idle {
            Some(reader) => reader,
            None => (0, Decoder::new(self.file.clone()).map_err(say)?),
        };
        if set_to != copy.image {
            decoder.seek_to_image(copy.image).map_err(say)?;
        }
        let places = self.places.get(&copy.image, || {
            let tags = match decoder.find_tag(Tag::TileOffsets).map_err(say)? {
                Some(_) => (Tag::TileOffsets, Tag::TileByteCounts),
                None => (Tag::StripOffsets, Tag::StripByteCounts),
            };
            let mut list = |tag| decoder.get_tag_u64_vec(tag).map_err(say);
            Ok(Arc::new((list(tags.0)?, list(tags.1)?)))
        })?;
        let (offset, len) = (places.0[index], places.1[index]);
        let (width, height) = decoder.chunk_data_dimensions(index as u32);
        let nodata: f32 = decoder
            .get_tag_ascii_string(Tag::GdalNodata)
            .ok()
            .and_then(|s| s.trim_matches(['\0', ' ']).parse().ok())
            .unwrap_or(f32::NAN);
        let pixels = if len == 0 {
            Pixels::Heights(vec![f32::NAN; (width * height) as usize]) // an empty chunk is not stored
        } else {
            decoder.inner().prefetch(offset, len)?;
            let look = decoder.find_tag_unsigned::<u16>(Tag::PhotometricInterpretation).map_err(say)?;
            if look == Some(PALETTE) {
                // Numbers that stand for colours. The `tiff` crate refuses these, but the chunk is
                // plain zlib, always a full square, so unpacking it is easy.
                let mut classes = Vec::new();
                flate2::read::ZlibDecoder::new(decoder.inner().piece())
                    .read_to_end(&mut classes)
                    .map_err(|e| format!("{}: {e}", self.url))?;
                self.readers.lock().unwrap().push((copy.image, decoder));
                return Ok(Arc::new(Chunk { width: copy.chunk_width, pixels: Pixels::Classes(classes) }));
            }
            match decoder.read_chunk(index as u32) {
                Ok(DecodingResult::F32(mut v)) => {
                    // No land is below -430 m, and some files use -9999 for a hole without saying so.
                    for h in &mut v {
                        if *h == nodata || !(-500.0..9000.0).contains(h) {
                            *h = f32::NAN;
                        }
                    }
                    Pixels::Heights(v)
                }
                Ok(_) => return Err(format!("{}: unexpected kind of pixel", self.url)),
                // A few old files are damaged at the source. Leave a hole for the next source.
                Err(e) => {
                    eprintln!("skipping a damaged piece of {}: {e}", self.url);
                    Pixels::Heights(vec![f32::NAN; (width * height) as usize])
                }
            }
        };
        self.readers.lock().unwrap().push((copy.image, decoder));
        Ok(Arc::new(Chunk { width: width as usize, pixels }))
    }
}

/// Reads single pixels, holding on to the chunks it has seen.
pub struct PixelReader<'a> {
    tiff: &'a GeoTiff,
    copy: Copy,
    chunks: &'a Chunks,
    held: Vec<(usize, Arc<Chunk>)>, // most recent last
}

impl PixelReader<'_> {
    /// The chunk with this pixel and the pixel's place in it, or `None` outside the picture.
    fn find(&mut self, col: i64, row: i64) -> Result<Option<(&Chunk, usize)>, String> {
        let c = self.copy;
        if col < 0 || row < 0 || col >= c.width as i64 || row >= c.height as i64 {
            return Ok(None);
        }
        let (col, row) = (col as usize, row as usize);
        let index = row / c.chunk_height * c.width.div_ceil(c.chunk_width) + col / c.chunk_width;
        if self.held.last().is_none_or(|h| h.0 != index) {
            match self.held.iter().position(|h| h.0 == index) {
                Some(i) => {
                    let last = self.held.len() - 1;
                    self.held.swap(i, last);
                }
                None => {
                    let key = (self.tiff.url.clone(), c.image, index);
                    let chunk = self.chunks.get(&key, || self.tiff.load(&c, index))?;
                    self.held.push((index, chunk));
                }
            }
        }
        let chunk = &*self.held.last().unwrap().1;
        Ok(Some((chunk, row % c.chunk_height * chunk.width + col % c.chunk_width)))
    }

    pub fn height(&mut self, col: i64, row: i64) -> Result<f32, String> {
        Ok(match self.find(col, row)? {
            Some((Chunk { pixels: Pixels::Heights(v), .. }, i)) => v[i],
            _ => f32::NAN,
        })
    }

    pub fn class(&mut self, col: i64, row: i64) -> Result<u8, String> {
        Ok(match self.find(col, row)? {
            Some((Chunk { pixels: Pixels::Classes(v), .. }, i)) => v[i],
            _ => 0,
        })
    }
}

//! Just enough GeoTIFF: where the picture sits on the map, and its height values.
//!
//! A USGS file is cut into square "chunks" (512 x 512 pixels), each compressed on its own, so we
//! only unpack the ones a tile touches. The `tiff` crate undoes the compression.

use crate::Result;
use std::collections::HashMap;
use std::fs::File;
use std::io::BufReader;
use std::path::Path;
use tiff::decoder::{Decoder, DecodingResult};
use tiff::tags::Tag;

/// How many unpacked chunks to keep per file (1 MB each).
const KEEP_CHUNKS: usize = 16;

/// One unpacked chunk. Chunks on the right and bottom edges are smaller than the rest.
pub struct Chunk {
    pub width: usize,
    pub values: Vec<f32>, // row after row
}

pub struct GeoTiff {
    decoder: Decoder<BufReader<File>>,
    pub width: usize,
    pub height: usize,
    pub chunk_width: usize,
    pub chunk_height: usize,
    /// Map position of the top-left corner of the top-left pixel.
    pub left: f64,
    pub top: f64,
    /// Size of one pixel, in map units (metres or degrees).
    pub pixel_x: f64,
    pub pixel_y: f64,
    chunks: HashMap<usize, Chunk>,
}

impl GeoTiff {
    pub fn open(path: &Path) -> Result<GeoTiff> {
        let mut decoder = Decoder::new(BufReader::new(File::open(path)?))?;
        let (width, height) = decoder.dimensions()?;
        let (chunk_width, chunk_height) = decoder.chunk_dimensions();

        // GeoTIFF says "raster point (i, j) is at map point (x, y)" and how big a pixel is.
        let scale = decoder.get_tag_f64_vec(Tag::ModelPixelScaleTag)?;
        let tie = decoder.get_tag_f64_vec(Tag::ModelTiepointTag)?; // i, j, k, x, y, z
        let mut left = tie[3] - tie[0] * scale[0];
        let mut top = tie[4] + tie[1] * scale[1];

        // Some files mean pixel *centres* by those numbers ("PixelIsPoint"). Move to the corner,
        // as GDAL (which the Python uses) does. The key list is groups of four numbers.
        let keys = decoder.get_tag_u16_vec(Tag::GeoKeyDirectoryTag)?;
        if keys.chunks(4).skip(1).any(|k| k[0] == 1025 && k[3] == 2) {
            left -= scale[0] / 2.0;
            top += scale[1] / 2.0;
        }

        Ok(GeoTiff {
            decoder,
            width: width as usize,
            height: height as usize,
            chunk_width: chunk_width as usize,
            chunk_height: chunk_height as usize,
            left,
            top,
            pixel_x: scale[0],
            pixel_y: scale[1],
            chunks: HashMap::new(),
        })
    }

    /// The chunk in column `cx`, row `cy` of the chunk grid.
    pub fn chunk(&mut self, cx: usize, cy: usize) -> Result<&Chunk> {
        let across = self.width.div_ceil(self.chunk_width);
        let index = cy * across + cx;
        if !self.chunks.contains_key(&index) {
            if self.chunks.len() >= KEEP_CHUNKS {
                self.chunks.clear(); // crude, but it bounds memory
            }
            let (width, _) = self.decoder.chunk_data_dimensions(index as u32);
            let DecodingResult::F32(values) = self.decoder.read_chunk(index as u32)? else {
                return Err("expected 32-bit float heights".into());
            };
            self.chunks.insert(
                index,
                Chunk {
                    width: width as usize,
                    values,
                },
            );
        }
        Ok(&self.chunks[&index])
    }

    /// The value of one pixel.
    pub fn pixel(&mut self, col: usize, row: usize) -> Result<f32> {
        if col >= self.width || row >= self.height {
            return Err("point is outside the elevation file".into());
        }
        let (cw, ch) = (self.chunk_width, self.chunk_height);
        let chunk = self.chunk(col / cw, row / ch)?;
        Ok(chunk.values[(row % ch) * chunk.width + col % cw])
    }
}

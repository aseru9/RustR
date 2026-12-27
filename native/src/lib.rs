use flate2::read::ZlibDecoder;
use flate2::write::ZlibEncoder;
use flate2::Compression;
use jni::objects::{JByteArray, JClass, JIntArray, JLongArray, JString};
use jni::sys::{jboolean, jint, jlong, JNI_FALSE, JNI_TRUE};
use jni::JNIEnv;
use lz4_flex::{compress_prepend_size, decompress_size_prepended};
use std::cell::RefCell;
use std::collections::HashMap;
use std::fs;
use std::io::{Read, Write};
use std::panic::{catch_unwind, AssertUnwindSafe};
use std::path::Path;
use std::sync::atomic::{AtomicI64, Ordering};
use std::sync::{OnceLock, RwLock};

const SHARDS: usize = 16;
const SRGB_LUT_SIZE: usize = 4096;
const REGION_CACHE_MAX_ENTRIES: usize = 256;
const REGION_CACHE_MAX_BYTES: usize = 24 * 1024 * 1024;
const MAX_DECOMPRESSED_STREAM_BYTES: usize = 33_554_432;
const TL_BUF_SHRINK_THRESHOLD: usize = 262_144;
const TL_BUF_SHRINK_TARGET: usize = 65_536;

struct NativeStore {
    shards: [RwLock<HashMap<i64, (Box<[u8]>, usize)>>; SHARDS],
    recipe_index: RwLock<HashMap<i32, Vec<i32>>>,
    region_cache: RwLock<HashMap<i64, Box<[u8]>>>,
    region_cache_bytes: AtomicI64,
    region_cache_hits: AtomicI64,
    active_sections: AtomicI64,
    compressed_bytes: AtomicI64,
    raw_saved_bytes: AtomicI64,
    total_compacted: AtomicI64,
    total_restored: AtomicI64,
    total_trims: AtomicI64,
    mipmaps_generated: AtomicI64,
    packets_compressed: AtomicI64,
    chunks_decompressed: AtomicI64,
}

impl NativeStore {
    fn new() -> Self {
        Self {
            shards: std::array::from_fn(|_| RwLock::new(HashMap::with_capacity(64))),
            recipe_index: RwLock::new(HashMap::with_capacity(2048)),
            region_cache: RwLock::new(HashMap::with_capacity(128)),
            region_cache_bytes: AtomicI64::new(0),
            region_cache_hits: AtomicI64::new(0),
            active_sections: AtomicI64::new(0),
            compressed_bytes: AtomicI64::new(0),
            raw_saved_bytes: AtomicI64::new(0),
            total_compacted: AtomicI64::new(0),
            total_restored: AtomicI64::new(0),
            total_trims: AtomicI64::new(0),
            mipmaps_generated: AtomicI64::new(0),
            packets_compressed: AtomicI64::new(0),
            chunks_decompressed: AtomicI64::new(0),
        }
    }

    #[inline]
    fn shard_for(&self, key: i64) -> &RwLock<HashMap<i64, (Box<[u8]>, usize)>> {
        let h = (key as u64).wrapping_mul(0x9e3779b97f4a7c15);
        &self.shards[((h >> 60) as usize) & (SHARDS - 1)]
    }
}

static STORE: OnceLock<NativeStore> = OnceLock::new();
static POW22: OnceLock<[f32; 256]> = OnceLock::new();
static LINEAR_TO_SRGB: OnceLock<[u8; SRGB_LUT_SIZE]> = OnceLock::new();

fn store() -> &'static NativeStore {
    STORE.get_or_init(NativeStore::new)
}

fn pow22_lut() -> &'static [f32; 256] {
    POW22.get_or_init(|| {
        let mut lut = [0.0f32; 256];
        for i in 0..256 {
            lut[i] = ((i as f32) / 255.0).powf(2.2);
        }
        lut
    })
}

fn srgb_lut() -> &'static [u8; SRGB_LUT_SIZE] {
    LINEAR_TO_SRGB.get_or_init(|| {
        let mut lut = [0u8; SRGB_LUT_SIZE];
        let max_idx = (SRGB_LUT_SIZE - 1) as f32;
        for i in 0..SRGB_LUT_SIZE {
            let linear = (i as f32) / max_idx;
            let srgb = (linear.powf(1.0 / 2.2) * 255.0).round() as u32;
            lut[i] = srgb.min(255) as u8;
        }
        lut
    })
}

#[no_mangle]
pub extern "system" fn Java_net_rustr_nativecore_RustBridge_nativeInit(
    _env: JNIEnv,
    _class: JClass,
) -> jint {
    catch_unwind(AssertUnwindSafe(|| {
        let _ = store();
        let _ = pow22_lut();
        let _ = srgb_lut();
        1
    }))
    .unwrap_or(0)
}

#[no_mangle]
pub extern "system" fn Java_net_rustr_nativecore_RustBridge_nativeTrimProcessMemory(
    _env: JNIEnv,
    _class: JClass,
) -> jboolean {
    catch_unwind(AssertUnwindSafe(|| {
        let ok = trim_os_memory();
        if ok {
            store().total_trims.fetch_add(1, Ordering::Relaxed);
            JNI_TRUE
        } else {
            JNI_FALSE
        }
    }))
    .unwrap_or(JNI_FALSE)
}

#[cfg(windows)]
fn trim_os_memory() -> bool {
    #[link(name = "kernel32")]
    extern "system" {
        fn GetCurrentProcess() -> isize;
        fn SetProcessWorkingSetSize(h_process: isize, min_size: usize, max_size: usize) -> i32;
    }
    unsafe { SetProcessWorkingSetSize(GetCurrentProcess(), usize::MAX, usize::MAX) != 0 }
}

#[cfg(target_os = "linux")]
fn trim_os_memory() -> bool {
    extern "C" {
        fn malloc_trim(pad: libc::size_t) -> libc::c_int;
    }
    unsafe { malloc_trim(0) != 0 }
}

#[cfg(not(any(windows, target_os = "linux")))]
fn trim_os_memory() -> bool {
    false
}

#[no_mangle]
pub extern "system" fn Java_net_rustr_nativecore_RustBridge_nativeCompactSection(
    env: JNIEnv,
    _class: JClass,
    key: jlong,
    words: JLongArray,
) -> jint {
    catch_unwind(AssertUnwindSafe(move || {
        let len = match env.get_array_length(&words) {
            Ok(l) if l > 0 && l <= 1_048_576 => l as usize,
            _ => return -1,
        };

        let mut raw_longs = vec![0i64; len];
        if env.get_long_array_region(&words, 0, &mut raw_longs).is_err() {
            return -1;
        }

        let raw_byte_len = len * 8;
        let compressed = {
            #[cfg(target_endian = "little")]
            {
                let raw_bytes: &[u8] =
                    unsafe { std::slice::from_raw_parts(raw_longs.as_ptr() as *const u8, raw_byte_len) };
                compress_prepend_size(raw_bytes)
            }
            #[cfg(not(target_endian = "little"))]
            {
                let mut raw_bytes = Vec::with_capacity(raw_byte_len);
                for v in &raw_longs {
                    raw_bytes.extend_from_slice(&v.to_le_bytes());
                }
                compress_prepend_size(&raw_bytes)
            }
        };

        if compressed.len() * 100 >= raw_byte_len * 88 {
            return -1;
        }

        let comp_len = compressed.len();
        let s = store();
        if let Ok(mut map) = s.shard_for(key).write() {
            if let Some((old_buf, old_raw)) = map.insert(key, (compressed.into_boxed_slice(), raw_byte_len)) {
                s.compressed_bytes.fetch_sub(old_buf.len() as i64, Ordering::Relaxed);
                s.raw_saved_bytes.fetch_sub(old_raw as i64, Ordering::Relaxed);
            } else {
                s.active_sections.fetch_add(1, Ordering::Relaxed);
            }
            s.compressed_bytes.fetch_add(comp_len as i64, Ordering::Relaxed);
            s.raw_saved_bytes.fetch_add(raw_byte_len as i64, Ordering::Relaxed);
            s.total_compacted.fetch_add(1, Ordering::Relaxed);
            comp_len as jint
        } else {
            -1
        }
    }))
    .unwrap_or(-1)
}

#[no_mangle]
pub extern "system" fn Java_net_rustr_nativecore_RustBridge_nativeRestoreSection<'local>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    key: jlong,
    expected_longs: jint,
) -> JLongArray<'local> {
    catch_unwind(AssertUnwindSafe(move || {
        if expected_longs <= 0 || expected_longs > 1_048_576 {
            return JLongArray::default();
        }

        let s = store();
        let entry = match s.shard_for(key).write() {
            Ok(mut map) => map.remove(&key),
            Err(_) => None,
        };
        let (comp_buf, raw_len) = match entry {
            Some(v) => v,
            None => return JLongArray::default(),
        };

        s.active_sections.fetch_sub(1, Ordering::Relaxed);
        s.compressed_bytes.fetch_sub(comp_buf.len() as i64, Ordering::Relaxed);
        s.raw_saved_bytes.fetch_sub(raw_len as i64, Ordering::Relaxed);
        s.total_restored.fetch_add(1, Ordering::Relaxed);

        let decompressed = match decompress_size_prepended(&comp_buf) {
            Ok(d) => d,
            Err(_) => return JLongArray::default(),
        };

        let count = expected_longs as usize;
        if decompressed.len() != count * 8 {
            return JLongArray::default();
        }

        let mut longs = vec![0i64; count];
        #[cfg(target_endian = "little")]
        unsafe {
            std::ptr::copy_nonoverlapping(decompressed.as_ptr(), longs.as_mut_ptr() as *mut u8, count * 8);
        }
        #[cfg(not(target_endian = "little"))]
        for (i, chunk) in decompressed.chunks_exact(8).enumerate() {
            longs[i] = i64::from_le_bytes([
                chunk[0], chunk[1], chunk[2], chunk[3], chunk[4], chunk[5], chunk[6], chunk[7],
            ]);
        }

        let out = match env.new_long_array(expected_longs) {
            Ok(arr) => arr,
            Err(_) => return JLongArray::default(),
        };
        if env.set_long_array_region(&out, 0, &longs).is_err() {
            return JLongArray::default();
        }
        out
    }))
    .unwrap_or_default()
}

#[no_mangle]
pub extern "system" fn Java_net_rustr_nativecore_RustBridge_nativeCompactBytes(
    env: JNIEnv,
    _class: JClass,
    key: jlong,
    data: JByteArray,
) -> jint {
    catch_unwind(AssertUnwindSafe(move || {
        let len = match env.get_array_length(&data) {
            Ok(l) if l > 0 && l <= 65536 => l as usize,
            _ => return -1,
        };
        let compressed = TL_IN_BUF.with(|cell| {
            let mut input = cell.borrow_mut();
            if input.len() < len {
                input.resize(len, 0);
            }
            if env.get_byte_array_region(&data, 0, &mut input[..len]).is_err() {
                return None;
            }
            let raw_bytes: &[u8] =
                unsafe { std::slice::from_raw_parts(input.as_ptr() as *const u8, len) };
            let c = compress_prepend_size(raw_bytes);
            if c.len() * 100 >= len * 85 {
                return None;
            }
            Some(c)
        });
        let compressed = match compressed {
            Some(v) => v,
            None => return -1,
        };
        let comp_len = compressed.len();
        let s = store();
        if let Ok(mut map) = s.shard_for(key).write() {
            if let Some((old_buf, old_raw)) = map.insert(key, (compressed.into_boxed_slice(), len)) {
                s.compressed_bytes.fetch_sub(old_buf.len() as i64, Ordering::Relaxed);
                s.raw_saved_bytes.fetch_sub(old_raw as i64, Ordering::Relaxed);
            } else {
                s.active_sections.fetch_add(1, Ordering::Relaxed);
            }
            s.compressed_bytes.fetch_add(comp_len as i64, Ordering::Relaxed);
            s.raw_saved_bytes.fetch_add(len as i64, Ordering::Relaxed);
            s.total_compacted.fetch_add(1, Ordering::Relaxed);
            comp_len as jint
        } else {
            -1
        }
    }))
    .unwrap_or(-1)
}

#[no_mangle]
pub extern "system" fn Java_net_rustr_nativecore_RustBridge_nativeRestoreBytes<'local>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    key: jlong,
    expected_len: jint,
) -> JByteArray<'local> {
    catch_unwind(AssertUnwindSafe(move || {
        if expected_len <= 0 || expected_len > 65536 {
            return JByteArray::default();
        }
        let s = store();
        let entry = match s.shard_for(key).write() {
            Ok(mut map) => map.remove(&key),
            Err(_) => None,
        };
        let (comp_buf, raw_len) = match entry {
            Some(v) => v,
            None => return JByteArray::default(),
        };
        s.active_sections.fetch_sub(1, Ordering::Relaxed);
        s.compressed_bytes.fetch_sub(comp_buf.len() as i64, Ordering::Relaxed);
        s.raw_saved_bytes.fetch_sub(raw_len as i64, Ordering::Relaxed);
        s.total_restored.fetch_add(1, Ordering::Relaxed);

        let decompressed = match decompress_size_prepended(&comp_buf) {
            Ok(d) if d.len() == expected_len as usize => d,
            _ => return JByteArray::default(),
        };
        let out = match env.new_byte_array(expected_len) {
            Ok(arr) => arr,
            Err(_) => return JByteArray::default(),
        };
        let signed_out: &[i8] =
            unsafe { std::slice::from_raw_parts(decompressed.as_ptr() as *const i8, decompressed.len()) };
        if env.set_byte_array_region(&out, 0, signed_out).is_err() {
            return JByteArray::default();
        }
        out
    }))
    .unwrap_or_default()
}

#[no_mangle]
pub extern "system" fn Java_net_rustr_nativecore_RustBridge_nativeReleaseSection(
    _env: JNIEnv,
    _class: JClass,
    key: jlong,
) -> jboolean {
    catch_unwind(AssertUnwindSafe(move || {
        let s = store();
        if let Ok(mut map) = s.shard_for(key).write() {
            if let Some((buf, raw_len)) = map.remove(&key) {
                s.active_sections.fetch_sub(1, Ordering::Relaxed);
                s.compressed_bytes.fetch_sub(buf.len() as i64, Ordering::Relaxed);
                s.raw_saved_bytes.fetch_sub(raw_len as i64, Ordering::Relaxed);
                return JNI_TRUE;
            }
        }
        JNI_FALSE
    }))
    .unwrap_or(JNI_FALSE)
}

#[no_mangle]
pub extern "system" fn Java_net_rustr_nativecore_RustBridge_nativeClearSections(
    _env: JNIEnv,
    _class: JClass,
) -> jlong {
    catch_unwind(AssertUnwindSafe(|| {
        let s = store();
        let mut removed = 0i64;
        for shard in &s.shards {
            if let Ok(mut map) = shard.write() {
                removed += map.len() as i64;
                map.clear();
            }
        }
        s.active_sections.store(0, Ordering::Relaxed);
        s.compressed_bytes.store(0, Ordering::Relaxed);
        s.raw_saved_bytes.store(0, Ordering::Relaxed);
        removed
    }))
    .unwrap_or(0)
}

thread_local! {
    static TL_IN_BUF: RefCell<Vec<i8>> = RefCell::new(Vec::with_capacity(8192));
}

#[no_mangle]
pub extern "system" fn Java_net_rustr_nativecore_RustBridge_nativeCompressBytes<'local>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    src: JByteArray<'local>,
    offset: jint,
    len: jint,
    level: jint,
) -> JByteArray<'local> {
    catch_unwind(AssertUnwindSafe(move || {
        if offset < 0 || len <= 0 || len > 8_388_608 {
            return JByteArray::default();
        }
        let arr_len = match env.get_array_length(&src) {
            Ok(l) if l > 0 => l as usize,
            _ => return JByteArray::default(),
        };
        let off = offset as usize;
        let n = len as usize;
        if off > arr_len || n > arr_len - off {
            return JByteArray::default();
        }
        let compressed = TL_IN_BUF.with(|cell| {
            let mut input = cell.borrow_mut();
            if input.len() < n {
                input.resize(n, 0);
            }
            let res = if env.get_byte_array_region(&src, offset, &mut input[..n]).is_err() {
                None
            } else {
                let unsigned_input: &[u8] =
                    unsafe { std::slice::from_raw_parts(input.as_ptr() as *const u8, n) };
                let comp_level = Compression::new(level.clamp(1, 9) as u32);
                let mut encoder = ZlibEncoder::new(Vec::with_capacity(n / 2), comp_level);
                if encoder.write_all(unsigned_input).is_err() {
                    None
                } else {
                    encoder.finish().ok()
                }
            };
            if input.capacity() > TL_BUF_SHRINK_THRESHOLD {
                input.truncate(TL_BUF_SHRINK_TARGET);
                input.shrink_to(TL_BUF_SHRINK_TARGET);
            }
            res
        });
        let compressed = match compressed {
            Some(v) if !v.is_empty() && v.len() <= MAX_DECOMPRESSED_STREAM_BYTES => v,
            _ => return JByteArray::default(),
        };

        store().packets_compressed.fetch_add(1, Ordering::Relaxed);

        let out = match env.new_byte_array(compressed.len() as jint) {
            Ok(arr) => arr,
            Err(_) => return JByteArray::default(),
        };
        let signed_out: &[i8] =
            unsafe { std::slice::from_raw_parts(compressed.as_ptr() as *const i8, compressed.len()) };
        if env.set_byte_array_region(&out, 0, signed_out).is_err() {
            return JByteArray::default();
        }
        out
    }))
    .unwrap_or_default()
}

#[no_mangle]
pub extern "system" fn Java_net_rustr_nativecore_RustBridge_nativeDecompressBytes<'local>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    src: JByteArray<'local>,
    offset: jint,
    len: jint,
    expected_len: jint,
) -> JByteArray<'local> {
    catch_unwind(AssertUnwindSafe(move || {
        if offset < 0 || len <= 0 || len > 8_388_608 || expected_len <= 0 || expected_len > 8_388_608 {
            return JByteArray::default();
        }
        let arr_len = match env.get_array_length(&src) {
            Ok(l) if l > 0 => l as usize,
            _ => return JByteArray::default(),
        };
        let off = offset as usize;
        let n = len as usize;
        if off > arr_len || n > arr_len - off {
            return JByteArray::default();
        }
        let exp = expected_len as usize;
        let decoded = TL_IN_BUF.with(|cell| {
            let mut input = cell.borrow_mut();
            if input.len() < n {
                input.resize(n, 0);
            }
            let res = if env.get_byte_array_region(&src, offset, &mut input[..n]).is_err() {
                None
            } else {
                let unsigned_input: &[u8] =
                    unsafe { std::slice::from_raw_parts(input.as_ptr() as *const u8, n) };
                let decoder = ZlibDecoder::new(unsigned_input);
                let mut limited = decoder.take((exp as u64) + 1);
                let mut out_vec = Vec::with_capacity(exp);
                if limited.read_to_end(&mut out_vec).is_err() || out_vec.len() != exp {
                    None
                } else {
                    Some(out_vec)
                }
            };
            if input.capacity() > TL_BUF_SHRINK_THRESHOLD {
                input.truncate(TL_BUF_SHRINK_TARGET);
                input.shrink_to(TL_BUF_SHRINK_TARGET);
            }
            res
        });
        let decoded = match decoded {
            Some(v) => v,
            None => return JByteArray::default(),
        };

        store().packets_compressed.fetch_add(1, Ordering::Relaxed);

        let out = match env.new_byte_array(expected_len) {
            Ok(arr) => arr,
            Err(_) => return JByteArray::default(),
        };
        let signed_out: &[i8] =
            unsafe { std::slice::from_raw_parts(decoded.as_ptr() as *const i8, decoded.len()) };
        if env.set_byte_array_region(&out, 0, signed_out).is_err() {
            return JByteArray::default();
        }
        out
    }))
    .unwrap_or_default()
}

#[no_mangle]
pub extern "system" fn Java_net_rustr_nativecore_RustBridge_nativeDecompressStream<'local>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    src: JByteArray<'local>,
) -> JByteArray<'local> {
    catch_unwind(AssertUnwindSafe(move || {
        let n = match env.get_array_length(&src) {
            Ok(l) if l > 0 && l <= 8_388_608 => l as usize,
            _ => return JByteArray::default(),
        };
        let decoded = TL_IN_BUF.with(|cell| {
            let mut input = cell.borrow_mut();
            if input.len() < n {
                input.resize(n, 0);
            }
            let res = if env.get_byte_array_region(&src, 0, &mut input[..n]).is_err() {
                None
            } else {
                let unsigned_input: &[u8] =
                    unsafe { std::slice::from_raw_parts(input.as_ptr() as *const u8, n) };
                let decoder = ZlibDecoder::new(unsigned_input);
                let mut limited = decoder.take((MAX_DECOMPRESSED_STREAM_BYTES as u64) + 1);
                let mut out_vec = Vec::with_capacity(n.saturating_mul(3).min(262_144));
                if limited.read_to_end(&mut out_vec).is_err()
                    || out_vec.is_empty()
                    || out_vec.len() > MAX_DECOMPRESSED_STREAM_BYTES
                {
                    None
                } else {
                    Some(out_vec)
                }
            };
            if input.capacity() > TL_BUF_SHRINK_THRESHOLD {
                input.truncate(TL_BUF_SHRINK_TARGET);
                input.shrink_to(TL_BUF_SHRINK_TARGET);
            }
            res
        });
        let decoded = match decoded {
            Some(v) => v,
            None => return JByteArray::default(),
        };

        store().chunks_decompressed.fetch_add(1, Ordering::Relaxed);

        let out = match env.new_byte_array(decoded.len() as jint) {
            Ok(arr) => arr,
            Err(_) => return JByteArray::default(),
        };
        let signed_out: &[i8] =
            unsafe { std::slice::from_raw_parts(decoded.as_ptr() as *const i8, decoded.len()) };
        if env.set_byte_array_region(&out, 0, signed_out).is_err() {
            return JByteArray::default();
        }
        out
    }))
    .unwrap_or_default()
}

#[no_mangle]
pub extern "system" fn Java_net_rustr_nativecore_RustBridge_nativeHashIntArray(
    env: JNIEnv,
    _class: JClass,
    data: JIntArray,
) -> jlong {
    catch_unwind(AssertUnwindSafe(move || {
        let len = match env.get_array_length(&data) {
            Ok(l) if l > 0 && l <= 1_048_576 => l as usize,
            _ => return 0,
        };
        let mut buf = vec![0i32; len];
        if env.get_int_array_region(&data, 0, &mut buf).is_err() {
            return 0;
        }
        let mut h: u64 = 0xcbf29ce484222325;
        for &v in &buf {
            h ^= (v as u32) as u64;
            h = h.wrapping_mul(0x100000001b3);
        }
        h ^= (len as u64).wrapping_mul(0x9e3779b97f4a7c15);
        h ^= h >> 33;
        h = h.wrapping_mul(0xff51afd7ed558ccd);
        h ^= h >> 33;
        h as jlong
    }))
    .unwrap_or(0)
}

#[no_mangle]
pub extern "system" fn Java_net_rustr_nativecore_RustBridge_nativeResetRecipeIndex(
    _env: JNIEnv,
    _class: JClass,
) {
    let _ = catch_unwind(AssertUnwindSafe(|| {
        if let Ok(mut idx) = store().recipe_index.write() {
            idx.clear();
        }
    }));
}

#[no_mangle]
pub extern "system" fn Java_net_rustr_nativecore_RustBridge_nativeRegisterRecipeBatch(
    env: JNIEnv,
    _class: JClass,
    stream: JIntArray,
) -> jint {
    catch_unwind(AssertUnwindSafe(move || {
        let len = match env.get_array_length(&stream) {
            Ok(l) if l >= 2 && l <= 4_194_304 => l as usize,
            _ => return 0,
        };
        let mut buf = vec![0i32; len];
        if env.get_int_array_region(&stream, 0, &mut buf).is_err() {
            return 0;
        }
        let mut idx = match store().recipe_index.write() {
            Ok(g) => g,
            Err(_) => return 0,
        };
        let mut pos = 0usize;
        let mut registered = 0i32;
        while pos + 2 <= len {
            let recipe_id = buf[pos];
            let count = buf[pos + 1];
            pos += 2;
            if count < 0 || pos + (count as usize) > len {
                break;
            }
            for i in 0..(count as usize) {
                let item_id = buf[pos + i];
                idx.entry(item_id).or_default().push(recipe_id);
            }
            pos += count as usize;
            registered += 1;
        }
        registered
    }))
    .unwrap_or(0)
}

#[no_mangle]
pub extern "system" fn Java_net_rustr_nativecore_RustBridge_nativeQueryBestRecipeCandidates<'local>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    item_ids: JIntArray<'local>,
    count: jint,
) -> JIntArray<'local> {
    catch_unwind(AssertUnwindSafe(move || {
        if count <= 0 {
            return JIntArray::default();
        }
        let arr_len = match env.get_array_length(&item_ids) {
            Ok(l) if l > 0 => l as usize,
            _ => return JIntArray::default(),
        };
        let n = (count as usize).min(16).min(arr_len);
        let mut ids = [0i32; 16];
        if env.get_int_array_region(&item_ids, 0, &mut ids[..n]).is_err() {
            return JIntArray::default();
        }
        let idx = match store().recipe_index.read() {
            Ok(g) => g,
            Err(_) => return JIntArray::default(),
        };
        let mut best: Option<&Vec<i32>> = None;
        for &item_id in &ids[..n] {
            if let Some(list) = idx.get(&item_id) {
                if !list.is_empty() {
                    match best {
                        None => best = Some(list),
                        Some(prev) if list.len() < prev.len() => best = Some(list),
                        _ => {}
                    }
                }
            }
        }
        let chosen = match best {
            Some(v) => v,
            None => return JIntArray::default(),
        };
        let out = match env.new_int_array(chosen.len() as jint) {
            Ok(arr) => arr,
            Err(_) => return JIntArray::default(),
        };
        if env.set_int_array_region(&out, 0, chosen).is_err() {
            return JIntArray::default();
        }
        out
    }))
    .unwrap_or_default()
}

#[inline(always)]
fn linear_to_srgb_byte(linear: f32, srgb: &[u8; SRGB_LUT_SIZE]) -> u32 {
    let idx = ((linear * ((SRGB_LUT_SIZE - 1) as f32)) as usize).min(SRGB_LUT_SIZE - 1);
    srgb[idx] as u32
}

#[inline(always)]
fn blend_quad(
    c0: u32,
    c1: u32,
    c2: u32,
    c3: u32,
    alpha_fade: bool,
    pow22: &[f32; 256],
    srgb: &[u8; SRGB_LUT_SIZE],
) -> u32 {
    if alpha_fade {
        let mut a = 0.0f32;
        let mut r = 0.0f32;
        let mut g = 0.0f32;
        let mut b = 0.0f32;
        for c in [c0, c1, c2, c3] {
            let ca = ((c >> 24) & 0xFF) as usize;
            if ca > 0 {
                a += pow22[ca];
                b += pow22[((c >> 16) & 0xFF) as usize];
                g += pow22[((c >> 8) & 0xFF) as usize];
                r += pow22[(c & 0xFF) as usize];
            }
        }
        let out_a = linear_to_srgb_byte(a * 0.25, srgb);
        let out_b = linear_to_srgb_byte(b * 0.25, srgb);
        let out_g = linear_to_srgb_byte(g * 0.25, srgb);
        let out_r = linear_to_srgb_byte(r * 0.25, srgb);
        let final_a = if out_a < 96 { 0 } else { out_a };
        (final_a << 24) | (out_b << 16) | (out_g << 8) | out_r
    } else {
        let a = (pow22[((c0 >> 24) & 0xFF) as usize]
            + pow22[((c1 >> 24) & 0xFF) as usize]
            + pow22[((c2 >> 24) & 0xFF) as usize]
            + pow22[((c3 >> 24) & 0xFF) as usize])
            * 0.25;
        let b = (pow22[((c0 >> 16) & 0xFF) as usize]
            + pow22[((c1 >> 16) & 0xFF) as usize]
            + pow22[((c2 >> 16) & 0xFF) as usize]
            + pow22[((c3 >> 16) & 0xFF) as usize])
            * 0.25;
        let g = (pow22[((c0 >> 8) & 0xFF) as usize]
            + pow22[((c1 >> 8) & 0xFF) as usize]
            + pow22[((c2 >> 8) & 0xFF) as usize]
            + pow22[((c3 >> 8) & 0xFF) as usize])
            * 0.25;
        let r = (pow22[(c0 & 0xFF) as usize]
            + pow22[(c1 & 0xFF) as usize]
            + pow22[(c2 & 0xFF) as usize]
            + pow22[(c3 & 0xFF) as usize])
            * 0.25;
        let out_a = linear_to_srgb_byte(a, srgb);
        let out_b = linear_to_srgb_byte(b, srgb);
        let out_g = linear_to_srgb_byte(g, srgb);
        let out_r = linear_to_srgb_byte(r, srgb);
        (out_a << 24) | (out_b << 16) | (out_g << 8) | out_r
    }
}

#[no_mangle]
pub extern "system" fn Java_net_rustr_nativecore_RustBridge_nativeGenerateMipChainPtr(
    env: JNIEnv,
    _class: JClass,
    ptrs: JLongArray,
    base_w: jint,
    base_h: jint,
) -> jboolean {
    catch_unwind(AssertUnwindSafe(move || {
        let levels = match env.get_array_length(&ptrs) {
            Ok(l) if l >= 2 && l <= 16 => l as usize,
            _ => return JNI_FALSE,
        };
        if base_w < 2 || base_h < 2 || base_w > 16384 || base_h > 16384 {
            return JNI_FALSE;
        }
        let mut raw_ptrs = [0i64; 16];
        if env.get_long_array_region(&ptrs, 0, &mut raw_ptrs[..levels]).is_err() {
            return JNI_FALSE;
        }
        let align = std::mem::align_of::<u32>();
        let mut check_w = base_w as usize;
        let mut check_h = base_h as usize;
        for i in 0..levels {
            let p = raw_ptrs[i];
            if p == 0 || ((p as usize) % align) != 0 {
                return JNI_FALSE;
            }
            for j in 0..i {
                if raw_ptrs[j] == p {
                    return JNI_FALSE;
                }
            }
            if i > 0 {
                if check_w < 2 || check_h < 2 {
                    return JNI_FALSE;
                }
                check_w >>= 1;
                check_h >>= 1;
            }
        }

        let mut w = base_w as usize;
        let mut h = base_h as usize;
        let base_pixels = match w.checked_mul(h) {
            Some(v) if v > 0 => v,
            _ => return JNI_FALSE,
        };
        let base_slice = unsafe { std::slice::from_raw_parts(raw_ptrs[0] as *const u32, base_pixels) };
        let alpha_fade = base_slice.iter().any(|&px| (px >> 24) == 0);

        let pow22 = pow22_lut();
        let srgb = srgb_lut();
        let mut generated = 0i64;

        for i in 1..levels {
            let src_ptr = raw_ptrs[i - 1];
            let dst_ptr = raw_ptrs[i];
            let dw = w >> 1;
            let dh = h >> 1;
            let src = unsafe { std::slice::from_raw_parts(src_ptr as *const u32, w * h) };
            let dst = unsafe { std::slice::from_raw_parts_mut(dst_ptr as *mut u32, dw * dh) };

            for y in 0..dh {
                let sy0 = (y << 1) * w;
                let sy1 = sy0 + w;
                let dy = y * dw;
                for x in 0..dw {
                    let sx = x << 1;
                    dst[dy + x] = blend_quad(
                        src[sy0 + sx],
                        src[sy0 + sx + 1],
                        src[sy1 + sx],
                        src[sy1 + sx + 1],
                        alpha_fade,
                        pow22,
                        srgb,
                    );
                }
            }
            w = dw;
            h = dh;
            generated += 1;
        }

        store().mipmaps_generated.fetch_add(generated, Ordering::Relaxed);
        JNI_TRUE
    }))
    .unwrap_or(JNI_FALSE)
}

#[no_mangle]
pub extern "system" fn Java_net_rustr_nativecore_RustBridge_nativeSaveDiskCache(
    mut env: JNIEnv,
    _class: JClass,
    path: JString,
    data: JByteArray,
) -> jboolean {
    catch_unwind(AssertUnwindSafe(move || {
        let path_str: String = match env.get_string(&path) {
            Ok(s) => s.into(),
            Err(_) => return JNI_FALSE,
        };
        let len = match env.get_array_length(&data) {
            Ok(l) if l > 0 && l <= 16_777_216 => l as usize,
            _ => return JNI_FALSE,
        };
        let mut raw = vec![0i8; len];
        if env.get_byte_array_region(&data, 0, &mut raw).is_err() {
            return JNI_FALSE;
        }
        let unsigned: &[u8] = unsafe { std::slice::from_raw_parts(raw.as_ptr() as *const u8, len) };
        let compressed = compress_prepend_size(unsigned);
        let target = Path::new(&path_str);
        if let Some(parent) = target.parent() {
            let _ = fs::create_dir_all(parent);
        }
        let tmp_path = format!("{}.{}.tmp", path_str, std::process::id());
        if fs::write(&tmp_path, &compressed).is_err() {
            return JNI_FALSE;
        }
        if fs::rename(&tmp_path, target).is_err() {
            let _ = fs::remove_file(&tmp_path);
            return JNI_FALSE;
        }
        JNI_TRUE
    }))
    .unwrap_or(JNI_FALSE)
}

#[no_mangle]
pub extern "system" fn Java_net_rustr_nativecore_RustBridge_nativeLoadDiskCache<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    path: JString<'local>,
) -> JByteArray<'local> {
    catch_unwind(AssertUnwindSafe(move || {
        let path_str: String = match env.get_string(&path) {
            Ok(s) => s.into(),
            Err(_) => return JByteArray::default(),
        };
        let compressed = match fs::read(&path_str) {
            Ok(v) if !v.is_empty() && v.len() <= 16_777_216 => v,
            _ => return JByteArray::default(),
        };
        let decoded = match decompress_size_prepended(&compressed) {
            Ok(v) if !v.is_empty() && v.len() <= MAX_DECOMPRESSED_STREAM_BYTES => v,
            _ => return JByteArray::default(),
        };
        let out = match env.new_byte_array(decoded.len() as jint) {
            Ok(arr) => arr,
            Err(_) => return JByteArray::default(),
        };
        let signed_out: &[i8] =
            unsafe { std::slice::from_raw_parts(decoded.as_ptr() as *const i8, decoded.len()) };
        if env.set_byte_array_region(&out, 0, signed_out).is_err() {
            return JByteArray::default();
        }
        out
    }))
    .unwrap_or_default()
}

#[no_mangle]
pub extern "system" fn Java_net_rustr_nativecore_RustBridge_nativeRegionCacheGet<'local>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    key: jlong,
) -> JByteArray<'local> {
    catch_unwind(AssertUnwindSafe(move || {
        let s = store();
        let guard = match s.region_cache.read() {
            Ok(g) => g,
            Err(_) => return JByteArray::default(),
        };
        let buf = match guard.get(&key) {
            Some(v) if !v.is_empty() => v,
            _ => return JByteArray::default(),
        };
        s.region_cache_hits.fetch_add(1, Ordering::Relaxed);
        let out = match env.new_byte_array(buf.len() as jint) {
            Ok(arr) => arr,
            Err(_) => return JByteArray::default(),
        };
        let signed_out: &[i8] =
            unsafe { std::slice::from_raw_parts(buf.as_ptr() as *const i8, buf.len()) };
        if env.set_byte_array_region(&out, 0, signed_out).is_err() {
            return JByteArray::default();
        }
        out
    }))
    .unwrap_or_default()
}

#[no_mangle]
pub extern "system" fn Java_net_rustr_nativecore_RustBridge_nativeRegionCachePut(
    env: JNIEnv,
    _class: JClass,
    key: jlong,
    data: JByteArray,
) {
    let _ = catch_unwind(AssertUnwindSafe(move || {
        let len = match env.get_array_length(&data) {
            Ok(l) if l > 0 && l <= 524_288 => l as usize,
            _ => return,
        };
        let mut raw = vec![0i8; len];
        if env.get_byte_array_region(&data, 0, &mut raw).is_err() {
            return;
        }
        let unsigned: Vec<u8> = raw.into_iter().map(|b| b as u8).collect();
        let s = store();
        if let Ok(mut map) = s.region_cache.write() {
            let cur_bytes = s.region_cache_bytes.load(Ordering::Relaxed).max(0) as usize;
            if map.len() >= REGION_CACHE_MAX_ENTRIES || cur_bytes + len > REGION_CACHE_MAX_BYTES {
                map.clear();
                s.region_cache_bytes.store(0, Ordering::Relaxed);
            }
            if let Some(old) = map.insert(key, unsigned.into_boxed_slice()) {
                s.region_cache_bytes.fetch_sub(old.len() as i64, Ordering::Relaxed);
            }
            s.region_cache_bytes.fetch_add(len as i64, Ordering::Relaxed);
        }
    }));
}

#[no_mangle]
pub extern "system" fn Java_net_rustr_nativecore_RustBridge_nativeRegionCacheInvalidate(
    _env: JNIEnv,
    _class: JClass,
    key: jlong,
) {
    let _ = catch_unwind(AssertUnwindSafe(move || {
        let s = store();
        if let Ok(mut map) = s.region_cache.write() {
            if let Some(old) = map.remove(&key) {
                s.region_cache_bytes.fetch_sub(old.len() as i64, Ordering::Relaxed);
            }
        }
    }));
}

#[no_mangle]
pub extern "system" fn Java_net_rustr_nativecore_RustBridge_nativeRegionCacheClear(
    _env: JNIEnv,
    _class: JClass,
) {
    let _ = catch_unwind(AssertUnwindSafe(|| {
        let s = store();
        if let Ok(mut map) = s.region_cache.write() {
            map.clear();
            s.region_cache_bytes.store(0, Ordering::Relaxed);
        }
    }));
}

#[no_mangle]
pub extern "system" fn Java_net_rustr_nativecore_RustBridge_nativeStats<'local>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
) -> JLongArray<'local> {
    catch_unwind(AssertUnwindSafe(move || {
        let s = store();
        let indexed_items = s.recipe_index.read().map(|m| m.len() as i64).unwrap_or(0);
        let stats = [
            s.active_sections.load(Ordering::Relaxed),
            s.compressed_bytes.load(Ordering::Relaxed),
            s.raw_saved_bytes.load(Ordering::Relaxed),
            s.total_compacted.load(Ordering::Relaxed),
            s.total_restored.load(Ordering::Relaxed),
            s.total_trims.load(Ordering::Relaxed),
            indexed_items,
            s.mipmaps_generated.load(Ordering::Relaxed),
            s.packets_compressed.load(Ordering::Relaxed),
            s.chunks_decompressed.load(Ordering::Relaxed),
            s.region_cache_hits.load(Ordering::Relaxed),
        ];
        let out = match env.new_long_array(stats.len() as jint) {
            Ok(arr) => arr,
            Err(_) => return JLongArray::default(),
        };
        let _ = env.set_long_array_region(&out, 0, &stats);
        out
    }))
    .unwrap_or_default()
}

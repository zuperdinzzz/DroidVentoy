mod exfat;

use jni::objects::{JByteArray, JClass, JObject, JString, JValue};
use jni::sys::{jboolean, jint, jlong, jstring};
use jni::JNIEnv;

const PART1_START_LBA: u64 = 2048;
const VTOYEFI_SECTORS: u64 = 65536;
const BASIC_DATA_GUID: [u8; 16] = [
    0xA2, 0xA0, 0xD0, 0xEB, 0xE5, 0xB9, 0x33, 0x44,
    0x87, 0xC0, 0x68, 0xB6, 0xB7, 0x26, 0x99, 0xC7,
];

pub struct JniBlockBridge<'borrow, 'local> {
    pub env: &'borrow mut JNIEnv<'local>,
    pub device: &'borrow JObject<'local>,
}

impl<'borrow, 'local> JniBlockBridge<'borrow, 'local> {
    pub fn read_sectors(&mut self, lba: u64, count: i32) -> Result<Vec<u8>, String> {
        let res = self.env.call_method(
            self.device, "readSectors", "(JI)[B",
            &[JValue::Long(lba as jlong), JValue::Int(count)],
        ).map_err(|e| e.to_string())?;
        let arr = JByteArray::from(res.l().map_err(|e| e.to_string())?);
        self.env.convert_byte_array(&arr).map_err(|e| e.to_string())
    }

    pub fn write_sectors(&mut self, lba: u64, data: &[u8]) -> Result<(), String> {
        let jarr = self.env.byte_array_from_slice(data).map_err(|e| e.to_string())?;
        self.env.call_method(
            self.device, "writeSectors", "(J[B)V",
            &[JValue::Long(lba as jlong), JValue::Object(&*jarr)],
        ).map_err(|e| e.to_string())?;
        Ok(())
    }

    pub fn sync(&mut self) -> Result<(), String> {
        self.env.call_method(self.device, "syncCache", "()V", &[])
            .map_err(|e| e.to_string())?;
        Ok(())
    }

    pub fn read_stream(&mut self, source: &JObject<'_>, buf: &mut [u8]) -> Result<i32, String> {
        let jbuf = self.env.new_byte_array(buf.len() as i32).map_err(|e| e.to_string())?;
        let res = self.env.call_method(
            source, "readChunk", "([B)I", &[JValue::Object(&*jbuf)],
        ).map_err(|e| e.to_string())?;
        let n = res.i().map_err(|e| e.to_string())?;
        if n > 0 {
            let tmp = self.env.convert_byte_array(&jbuf).map_err(|e| e.to_string())?;
            buf[..n as usize].copy_from_slice(&tmp[..n as usize]);
        }
        Ok(n)
    }
}

#[no_mangle]
pub extern "system" fn Java_dev_droidventoy_VentoyNative_nativeInspectDevice<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    block_device: JObject<'local>,
) -> jstring {
    let info = {
        let mut io = JniBlockBridge { env: &mut env, device: &block_device };
        match (io.read_sectors(0, 1), io.read_sectors(1, 1)) {
            (Ok(s0), Ok(s1)) => {
                let is_gpt = &s1[0..8] == b"EFI PART";
                let scheme = if is_gpt { "GPT" } else if s0[510] == 0x55 && s0[511] == 0xAA { "MBR" } else { "RAW" };
                let part2_lba = if is_gpt {
                    io.read_sectors(2, 1).ok().map(|e| u64::from_le_bytes(e[160..168].try_into().unwrap_or([0;8]))).unwrap_or(0)
                } else {
                    u32::from_le_bytes(s0[470..474].try_into().unwrap_or([0;4])) as u64
                };
                let ventoy_ver = if part2_lba > 2048 {
                    io.read_sectors(part2_lba, 1).ok()
                        .filter(|v| v.windows(7).any(|w| w == b"VTOYEFI"))
                        .map(|_| "Terpasang")
                        .unwrap_or("Tidak")
                } else {
                    "Tidak"
                };
                format!("{}|{}|{}", scheme, ventoy_ver, part2_lba)
            }
            _ => "UNKNOWN|Tidak|0".to_string(),
        }
    };
    env.new_string(info).unwrap().into_raw()
}

#[no_mangle]
pub extern "system" fn Java_dev_droidventoy_VentoyNative_nativeInstallVentoy<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    block_device: JObject<'local>,
    total_sectors: jlong,
    use_gpt: jboolean,
    align_4k: jboolean,
    reserved_mb: jlong,
    label: JString<'local>,
    boot_img: JByteArray<'local>,
    core_img: JByteArray<'local>,
    efi_img: JByteArray<'local>,
) -> jint {
    let total = total_sectors as u64;
    let gpt = use_gpt != 0;
    let align = align_4k != 0;
    let res_sectors = ((reserved_mb.max(0) as u64) * 1024 * 1024) / 512;
    let label_str: String = env.get_string(&label).map(|s| s.into()).unwrap_or_else(|_| "Ventoy".into());

    let boot = match env.convert_byte_array(&boot_img) { Ok(v) => v, Err(_) => return -1 };
    let core = match env.convert_byte_array(&core_img) { Ok(v) => v, Err(_) => return -2 };
    let efi = match env.convert_byte_array(&efi_img) { Ok(v) => v, Err(_) => return -3 };

    let gpt_backup = if gpt { 33 } else { 0 };
    let usable_end = total.saturating_sub(gpt_backup + res_sectors);
    let mut part2_start = usable_end.saturating_sub(VTOYEFI_SECTORS);
    if align {
        part2_start = (part2_start / 8) * 8;
    }
    if part2_start <= PART1_START_LBA + 4096 {
        return -4;
    }
    let part1_end = part2_start - 1;
    let part2_end = part2_start + VTOYEFI_SECTORS - 1;

    let mut io = JniBlockBridge { env: &mut env, device: &block_device };
    let res = if gpt {
        write_gpt_layout(&mut io, total, part1_end, part2_start, part2_end, &boot)
            .and_then(|_| io.write_sectors(34, &pad512(&core)))
    } else {
        write_mbr_layout(&mut io, part1_end, part2_start, &boot)
            .and_then(|_| io.write_sectors(1, &pad512(&core)))
    }
    .and_then(|_| io.write_sectors(part2_start, &pad512(&efi)))
    .and_then(|_| exfat::format_exfat(&mut io, PART1_START_LBA, part1_end - PART1_START_LBA + 1, &label_str));

    if res.is_err() { -5 } else { 0 }
}

#[no_mangle]
pub extern "system" fn Java_dev_droidventoy_VentoyNative_nativeUpdateVentoy<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    block_device: JObject<'local>,
    use_gpt: jboolean,
    part2_start_lba: jlong,
    boot_img: JByteArray<'local>,
    core_img: JByteArray<'local>,
    efi_img: JByteArray<'local>,
) -> jint {
    let gpt = use_gpt != 0;
    let boot = match env.convert_byte_array(&boot_img) { Ok(v) => v, Err(_) => return -1 };
    let core = match env.convert_byte_array(&core_img) { Ok(v) => v, Err(_) => return -2 };
    let efi = match env.convert_byte_array(&efi_img) { Ok(v) => v, Err(_) => return -3 };

    let mut io = JniBlockBridge { env: &mut env, device: &block_device };
    let mut mbr = match io.read_sectors(0, 1) { Ok(v) => v, Err(_) => return -4 };
    mbr[..440].copy_from_slice(&boot[..440]);
    let core_start: u64 = if gpt { 34 } else { 1 };
    mbr[0x5C..0x64].copy_from_slice(&core_start.to_le_bytes());

    if io.write_sectors(0, &mbr).is_err() { return -5; }
    if io.write_sectors(core_start, &pad512(&core)).is_err() { return -6; }
    if io.write_sectors(part2_start_lba as u64, &pad512(&efi)).is_err() { return -7; }
    let _ = io.sync();
    0
}

#[no_mangle]
pub extern "system" fn Java_dev_droidventoy_VentoyNative_nativeClearVentoy<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    block_device: JObject<'local>,
    total_sectors: jlong,
    label: JString<'local>,
) -> jint {
    let total = total_sectors as u64;
    let label_str: String = env.get_string(&label).map(|s| s.into()).unwrap_or_else(|_| "USB_DRIVE".into());
    let mut io = JniBlockBridge { env: &mut env, device: &block_device };

    let mut mbr = vec![0u8; 512];
    let part_len = (total - PART1_START_LBA).min(u32::MAX as u64) as u32;
    write_mbr_entry(&mut mbr[446..462], 0x00, 0x07, PART1_START_LBA as u32, part_len);
    mbr[510] = 0x55;
    mbr[511] = 0xAA;

    let res = io.write_sectors(0, &mbr)
        .and_then(|_| exfat::format_exfat(&mut io, PART1_START_LBA, part_len as u64, &label_str));
    if res.is_err() { -1 } else { 0 }
}

#[no_mangle]
pub extern "system" fn Java_dev_droidventoy_VentoyNative_nativeListVentoyFiles<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    block_device: JObject<'local>,
) -> jstring {
    let text = {
        let mut io = JniBlockBridge { env: &mut env, device: &block_device };
        match exfat::list_root_files(&mut io, PART1_START_LBA) {
            Ok(list) => list.into_iter().map(|(n, s)| format!("{n}\t{s}")).collect::<Vec<_>>().join("\n"),
            Err(e) => format!("ERR:{e}"),
        }
    };
    env.new_string(text).unwrap().into_raw()
}

#[no_mangle]
pub extern "system" fn Java_dev_droidventoy_VentoyNative_nativeWriteVentoyFile<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    block_device: JObject<'local>,
    filename: JString<'local>,
    file_size: jlong,
    stream_source: JObject<'local>,
) -> jint {
    let name: String = match env.get_string(&filename) { Ok(s) => s.into(), Err(_) => return -1 };
    let mut io = JniBlockBridge { env: &mut env, device: &block_device };
    if exfat::write_file_to_root(&mut io, PART1_START_LBA, &name, file_size as u64, &stream_source).is_err() {
        -2
    } else {
        0
    }
}

#[no_mangle]
pub extern "system" fn Java_dev_droidventoy_VentoyNative_nativeDeleteVentoyFile<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    block_device: JObject<'local>,
    filename: JString<'local>,
) -> jint {
    let name: String = match env.get_string(&filename) { Ok(s) => s.into(), Err(_) => return -1 };
    let mut io = JniBlockBridge { env: &mut env, device: &block_device };
    if exfat::delete_root_file(&mut io, PART1_START_LBA, &name).is_err() { -2 } else { 0 }
}

fn pad512(data: &[u8]) -> Vec<u8> {
    let rem = data.len() % 512;
    if rem == 0 { return data.to_vec(); }
    let mut v = Vec::with_capacity(data.len() + (512 - rem));
    v.extend_from_slice(data);
    v.resize(data.len() + (512 - rem), 0);
    v
}

fn write_mbr_entry(slot: &mut [u8], status: u8, ptype: u8, lba_start: u32, lba_len: u32) {
    slot[0] = status;
    slot[1..4].copy_from_slice(&[0xFE, 0xFF, 0xFF]);
    slot[4] = ptype;
    slot[5..8].copy_from_slice(&[0xFE, 0xFF, 0xFF]);
    slot[8..12].copy_from_slice(&lba_start.to_le_bytes());
    slot[12..16].copy_from_slice(&lba_len.to_le_bytes());
}

fn write_mbr_layout(io: &mut JniBlockBridge<'_, '_>, p1_end: u64, p2_start: u64, boot: &[u8]) -> Result<(), String> {
    let mut mbr = vec![0u8; 512];
    mbr[..440].copy_from_slice(&boot[..440]);
    mbr[0x5C..0x64].copy_from_slice(&1u64.to_le_bytes());
    write_mbr_entry(&mut mbr[446..462], 0x80, 0x07, PART1_START_LBA as u32, (p1_end - PART1_START_LBA + 1) as u32);
    write_mbr_entry(&mut mbr[462..478], 0x00, 0xEF, p2_start as u32, VTOYEFI_SECTORS as u32);
    mbr[510] = 0x55;
    mbr[511] = 0xAA;
    io.write_sectors(0, &mbr)
}

fn write_gpt_layout(
    io: &mut JniBlockBridge<'_, '_>, total: u64, p1_end: u64, p2_start: u64, p2_end: u64, boot: &[u8],
) -> Result<(), String> {
    let mut pmbr = vec![0u8; 512];
    pmbr[..440].copy_from_slice(&boot[..440]);
    pmbr[0x5C..0x64].copy_from_slice(&34u64.to_le_bytes());
    write_mbr_entry(&mut pmbr[446..462], 0x00, 0xEE, 1, (total - 1).min(u32::MAX as u64) as u32);
    pmbr[510] = 0x55;
    pmbr[511] = 0xAA;
    io.write_sectors(0, &pmbr)?;

    let mut entries = vec![0u8; 16384];
    write_gpt_entry(&mut entries[0..128], PART1_START_LBA, p1_end, "Ventoy", 0);
    write_gpt_entry(&mut entries[128..256], p2_start, p2_end, "VTOYEFI", 1);
    let ecrc = crc32fast::hash(&entries);
    let dguid = *uuid::Uuid::new_v4().as_bytes();
    let hdr1 = build_gpt_hdr(1, total - 1, 2, total - 34, &dguid, ecrc);
    let hdr2 = build_gpt_hdr(total - 1, 1, total - 33, total - 34, &dguid, ecrc);
    io.write_sectors(1, &hdr1)?;
    io.write_sectors(2, &entries)?;
    io.write_sectors(total - 33, &entries)?;
    io.write_sectors(total - 1, &hdr2)
}

fn write_gpt_entry(slot: &mut [u8], first: u64, last: u64, name: &str, attr: u64) {
    slot[0..16].copy_from_slice(&BASIC_DATA_GUID);
    slot[16..32].copy_from_slice(uuid::Uuid::new_v4().as_bytes());
    slot[32..40].copy_from_slice(&first.to_le_bytes());
    slot[40..48].copy_from_slice(&last.to_le_bytes());
    slot[48..56].copy_from_slice(&attr.to_le_bytes());
    for (i, c) in name.encode_utf16().take(36).enumerate() {
        slot[56 + i * 2..58 + i * 2].copy_from_slice(&c.to_le_bytes());
    }
}

fn build_gpt_hdr(cur: u64, alt: u64, ent_lba: u64, last_usable: u64, dguid: &[u8; 16], ecrc: u32) -> Vec<u8> {
    let mut h = vec![0u8; 512];
    h[0..8].copy_from_slice(b"EFI PART");
    h[8..12].copy_from_slice(&0x0001_0000u32.to_le_bytes());
    h[12..16].copy_from_slice(&92u32.to_le_bytes());
    h[24..32].copy_from_slice(&cur.to_le_bytes());
    h[32..40].copy_from_slice(&alt.to_le_bytes());
    h[40..48].copy_from_slice(&PART1_START_LBA.to_le_bytes());
    h[48..56].copy_from_slice(&last_usable.to_le_bytes());
    h[56..72].copy_from_slice(dguid);
    h[72..80].copy_from_slice(&ent_lba.to_le_bytes());
    h[80..84].copy_from_slice(&128u32.to_le_bytes());
    h[84..88].copy_from_slice(&128u32.to_le_bytes());
    h[88..92].copy_from_slice(&ecrc.to_le_bytes());
    let hcrc = crc32fast::hash(&h[0..92]);
    h[16..20].copy_from_slice(&hcrc.to_le_bytes());
    h
}

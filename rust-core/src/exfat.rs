use crate::JniBlockBridge;

const EXFAT_BOOT_SIG: [u8; 2] = [0x55, 0xAA];

pub struct ExfatVolumeInfo {
    pub cluster_heap_lba: u64,
    pub cluster_count: u32,
    pub root_cluster: u32,
    pub spc_shift: u8,
    pub bytes_per_cluster: usize,
}

fn boot_checksum(sectors_0_to_10: &[u8]) -> u32 {
    let mut sum: u32 = 0;
    for (idx, &b) in sectors_0_to_10.iter().enumerate() {
        if idx == 106 || idx == 107 || idx == 112 {
            continue;
        }
        sum = sum.rotate_right(1).wrapping_add(b as u32);
    }
    sum
}

fn entry_set_checksum(entries: &[u8]) -> u16 {
    let mut sum: u16 = 0;
    for (idx, &b) in entries.iter().enumerate() {
        if idx == 2 || idx == 3 {
            continue;
        }
        sum = sum.rotate_right(1).wrapping_add(b as u16);
    }
    sum
}

fn name_hash(utf16_upper: &[u16]) -> u16 {
    let mut h: u16 = 0;
    for &ch in utf16_upper {
        h = h.rotate_right(1).wrapping_add((ch & 0xFF) as u16);
        h = h.rotate_right(1).wrapping_add((ch >> 8) as u16);
    }
    h
}

pub fn format_exfat(
    io: &mut JniBlockBridge,
    part_start: u64,
    part_sectors: u64,
    label: &str,
) -> Result<(), String> {
    let spc_shift: u8 = if part_sectors >= 67_108_864 { 8 } else { 6 };
    let spc = 1u64 << spc_shift;
    let fat_offset: u32 = 24;

    let est_clusters = (part_sectors.saturating_sub(fat_offset as u64)) / spc;
    let fat_bytes = (est_clusters + 2) * 4;
    let fat_sectors = fat_bytes.div_ceil(512) as u32;
    let heap_offset = ((fat_offset + fat_sectors) + (spc as u32 - 1)) & !(spc as u32 - 1);
    let cluster_count = ((part_sectors - heap_offset as u64) / spc) as u32;

    let mut region = vec![0u8; 12 * 512];
    let s0 = &mut region[0..512];
    s0[0..3].copy_from_slice(&[0xEB, 0x76, 0x90]);
    s0[3..11].copy_from_slice(b"EXFAT   ");
    s0[64..72].copy_from_slice(&part_start.to_le_bytes());
    s0[72..80].copy_from_slice(&part_sectors.to_le_bytes());
    s0[80..84].copy_from_slice(&fat_offset.to_le_bytes());
    s0[84..88].copy_from_slice(&fat_sectors.to_le_bytes());
    s0[88..92].copy_from_slice(&heap_offset.to_le_bytes());
    s0[92..96].copy_from_slice(&cluster_count.to_le_bytes());
    s0[96..100].copy_from_slice(&4u32.to_le_bytes());
    s0[100..104].copy_from_slice(&0x5645_4E54u32.to_le_bytes());
    s0[104..106].copy_from_slice(&0x0100u16.to_le_bytes());
    s0[108] = 9;
    s0[109] = spc_shift;
    s0[110] = 1;
    s0[111] = 0x80;
    s0[112] = 0xFF;
    s0[510..512].copy_from_slice(&EXFAT_BOOT_SIG);

    for ext in 1..=8 {
        let base = ext * 512;
        region[base + 510..base + 512].copy_from_slice(&EXFAT_BOOT_SIG);
    }

    let cluster_bytes = (spc as usize) * 512;
    let heap_lba = part_start + heap_offset as u64;
    let bitmap_bytes = (cluster_count as usize).div_ceil(8);
    let bitmap_clusters = bitmap_bytes.div_ceil(cluster_bytes).max(1) as u32;
    let upcase_start_cluster = 2 + bitmap_clusters;
    let upcase_bytes = 131_072usize;
    let upcase_clusters = upcase_bytes.div_ceil(cluster_bytes).max(1) as u32;
    let root_cluster = upcase_start_cluster + upcase_clusters;

    region[96..100].copy_from_slice(&root_cluster.to_le_bytes());
    let csum = boot_checksum(&region[0..11 * 512]).to_le_bytes();
    for slot in region[11 * 512..12 * 512].chunks_exact_mut(4) {
        slot.copy_from_slice(&csum);
    }
    io.write_sectors(part_start, &region)?;
    io.write_sectors(part_start + 12, &region)?;

    let zero_chunk = vec![0u8; 64 * 512];
    let mut rem_fat = fat_sectors as u64;
    let mut fat_cur = part_start + fat_offset as u64;
    while rem_fat > 0 {
        let n = rem_fat.min(64) as usize;
        io.write_sectors(fat_cur, &zero_chunk[..n * 512])?;
        fat_cur += n as u64;
        rem_fat -= n as u64;
    }

    let mut fat_head = vec![0u8; 512];
    let set_fat = |buf: &mut [u8], cl: u32, val: u32| {
        let off = (cl as usize) * 4;
        if off + 4 <= buf.len() {
            buf[off..off + 4].copy_from_slice(&val.to_le_bytes());
        }
    };
    set_fat(&mut fat_head, 0, 0xFFFF_FFF8);
    set_fat(&mut fat_head, 1, 0xFFFF_FFFF);
    for c in 2..=root_cluster {
        let next = if c == 2 + bitmap_clusters - 1
            || c == upcase_start_cluster + upcase_clusters - 1
            || c == root_cluster
        {
            0xFFFF_FFFF
        } else {
            c + 1
        };
        set_fat(&mut fat_head, c, next);
    }
    io.write_sectors(part_start + fat_offset as u64, &fat_head)?;

    let mut bitmap_buf = vec![0u8; (bitmap_clusters as usize) * cluster_bytes];
    let used_clusters = (root_cluster - 2 + 1) as usize;
    for bit in 0..used_clusters {
        bitmap_buf[bit / 8] |= 1 << (bit % 8);
    }
    io.write_sectors(heap_lba, &bitmap_buf)?;

    let mut upcase = vec![0u8; (upcase_clusters as usize) * cluster_bytes];
    let mut upcase_sum: u32 = 0;
    for code in 0u32..65536 {
        let up = if (b'a' as u32..=b'z' as u32).contains(&code) {
            (code - 32) as u16
        } else {
            code as u16
        };
        let bytes = up.to_le_bytes();
        let pos = (code as usize) * 2;
        upcase[pos..pos + 2].copy_from_slice(&bytes);
        upcase_sum = upcase_sum.rotate_right(1).wrapping_add(bytes[0] as u32);
        upcase_sum = upcase_sum.rotate_right(1).wrapping_add(bytes[1] as u32);
    }
    let upcase_lba = heap_lba + ((upcase_start_cluster - 2) as u64) * spc;
    io.write_sectors(upcase_lba, &upcase)?;

    let mut root_buf = vec![0u8; cluster_bytes];
    let lbl: Vec<u16> = label.encode_utf16().take(11).collect();
    root_buf[0] = 0x83;
    root_buf[1] = lbl.len() as u8;
    for (i, ch) in lbl.iter().enumerate() {
        root_buf[2 + i * 2..4 + i * 2].copy_from_slice(&ch.to_le_bytes());
    }
    let e1 = &mut root_buf[32..64];
    e1[0] = 0x81;
    e1[20..24].copy_from_slice(&2u32.to_le_bytes());
    e1[24..32].copy_from_slice(&(bitmap_bytes as u64).to_le_bytes());
    let e2 = &mut root_buf[64..96];
    e2[0] = 0x82;
    e2[4..8].copy_from_slice(&upcase_sum.to_le_bytes());
    e2[20..24].copy_from_slice(&upcase_start_cluster.to_le_bytes());
    e2[24..32].copy_from_slice(&(upcase_bytes as u64).to_le_bytes());

    let root_lba = heap_lba + ((root_cluster - 2) as u64) * spc;
    io.write_sectors(root_lba, &root_buf)?;
    io.sync()?;
    Ok(())
}

pub fn mount_exfat(io: &mut JniBlockBridge, part_start: u64) -> Result<ExfatVolumeInfo, String> {
    let s0 = io.read_sectors(part_start, 1)?;
    if &s0[3..11] != b"EXFAT   " {
        return Err("Partisi Ventoy bukan exFAT".into());
    }
    let heap_offset = u32::from_le_bytes(s0[88..92].try_into().unwrap()) as u64;
    let cluster_count = u32::from_le_bytes(s0[92..96].try_into().unwrap());
    let root_cluster = u32::from_le_bytes(s0[96..100].try_into().unwrap());
    let spc_shift = s0[109];
    let bytes_per_cluster = (1usize << spc_shift) * 512;

    Ok(ExfatVolumeInfo {
        cluster_heap_lba: part_start + heap_offset,
        cluster_count,
        root_cluster,
        spc_shift,
        bytes_per_cluster,
    })
}

pub fn list_root_files(io: &mut JniBlockBridge, part_start: u64) -> Result<Vec<(String, u64)>, String> {
    let vol = mount_exfat(io, part_start)?;
    let spc = 1u64 << vol.spc_shift;
    let root_lba = vol.cluster_heap_lba + ((vol.root_cluster - 2) as u64) * spc;
    let data = io.read_sectors(root_lba, spc as i32)?;

    let mut out = Vec::new();
    let mut i = 0usize;
    while i + 32 <= data.len() {
        let etype = data[i];
        if etype == 0x00 {
            break;
        }
        if etype == 0x85 {
            let sec_count = data[i + 1] as usize;
            if i + (1 + sec_count) * 32 > data.len() || sec_count < 2 {
                break;
            }
            let stream = &data[i + 32..i + 64];
            let name_len = stream[3] as usize;
            let file_size = u64::from_le_bytes(stream[24..32].try_into().unwrap());
            let mut utf16 = Vec::with_capacity(name_len);
            for k in 1..sec_count {
                let ne = &data[i + (1 + k) * 32..i + (2 + k) * 32];
                if ne[0] != 0xC1 {
                    continue;
                }
                for p in (2..32).step_by(2) {
                    if utf16.len() < name_len {
                        utf16.push(u16::from_le_bytes([ne[p], ne[p + 1]]));
                    }
                }
            }
            out.push((String::from_utf16_lossy(&utf16), file_size));
            i += (1 + sec_count) * 32;
        } else {
            i += 32;
        }
    }
    Ok(out)
}

pub fn write_file_to_root(
    io: &mut JniBlockBridge,
    part_start: u64,
    filename: &str,
    file_size: u64,
    source_obj: &jni::objects::JObject,
) -> Result<(), String> {
    let vol = mount_exfat(io, part_start)?;
    let spc = 1u64 << vol.spc_shift;
    let needed_clusters = (file_size.max(1) as usize).div_ceil(vol.bytes_per_cluster) as u32;

    let bitmap_bytes = (vol.cluster_count as usize).div_ceil(8);
    let bitmap_secs = bitmap_bytes.div_ceil(512) as i32;
    let mut bitmap = io.read_sectors(vol.cluster_heap_lba, bitmap_secs)?;

    let mut run_start: Option<u32> = None;
    let mut run_len: u32 = 0;
    for idx in 0..vol.cluster_count {
        let used = (bitmap[(idx / 8) as usize] >> (idx % 8)) & 1 == 1;
        if !used {
            if run_start.is_none() {
                run_start = Some(idx + 2);
            }
            run_len += 1;
            if run_len == needed_clusters {
                break;
            }
        } else {
            run_start = None;
            run_len = 0;
        }
    }

    let first_cluster = match (run_start, run_len >= needed_clusters) {
        (Some(c), true) => c,
        _ => return Err("Ruang kosong berurutan di USB tidak mencukupi".into()),
    };

    for offset in 0..needed_clusters {
        let bit_idx = (first_cluster - 2 + offset) as usize;
        bitmap[bit_idx / 8] |= 1 << (bit_idx % 8);
    }
    io.write_sectors(vol.cluster_heap_lba, &bitmap)?;

    let mut buf = vec![0u8; vol.bytes_per_cluster];
    let mut written: u64 = 0;
    for c_off in 0..needed_clusters {
        buf.fill(0);
        let mut filled = 0usize;
        while filled < vol.bytes_per_cluster && written < file_size {
            let n = io.read_stream(source_obj, &mut buf[filled..])?;
            if n <= 0 {
                break;
            }
            filled += n as usize;
            written += n as u64;
        }
        let target_lba = vol.cluster_heap_lba + ((first_cluster + c_off - 2) as u64) * spc;
        io.write_sectors(target_lba, &buf)?;
    }

    let root_lba = vol.cluster_heap_lba + ((vol.root_cluster - 2) as u64) * spc;
    let mut root = io.read_sectors(root_lba, spc as i32)?;

    let utf16: Vec<u16> = filename.encode_utf16().collect();
    let upper: Vec<u16> = filename.to_uppercase().encode_utf16().collect();
    let name_entries = utf16.len().div_ceil(15);
    let total_slots = 2 + name_entries;
    let needed_bytes = total_slots * 32;

    let mut insert_at = None;
    for off in (0..=root.len() - needed_bytes).step_by(32) {
        if root[off] == 0x00 || root[off] == 0x05 {
            insert_at = Some(off);
            break;
        }
    }
    let pos = insert_at.ok_or("Direktori root penuh")?;

    let mut eset = vec![0u8; needed_bytes];
    eset[0] = 0x85;
    eset[1] = (1 + name_entries) as u8;
    eset[4..6].copy_from_slice(&0x0020u16.to_le_bytes());

    eset[32] = 0xC0;
    eset[33] = 0x03;
    eset[35] = utf16.len() as u8;
    eset[36..38].copy_from_slice(&name_hash(&upper).to_le_bytes());
    eset[40..48].copy_from_slice(&file_size.to_le_bytes());
    eset[52..56].copy_from_slice(&first_cluster.to_le_bytes());
    eset[56..64].copy_from_slice(&file_size.to_le_bytes());

    for idx in 0..name_entries {
        let base = (2 + idx) * 32;
        eset[base] = 0xC1;
        for j in 0..15 {
            let char_idx = idx * 15 + j;
            if char_idx < utf16.len() {
                eset[base + 2 + j * 2..base + 4 + j * 2]
                    .copy_from_slice(&utf16[char_idx].to_le_bytes());
            }
        }
    }

    let set_csum = entry_set_checksum(&eset);
    eset[2..4].copy_from_slice(&set_csum.to_le_bytes());
    root[pos..pos + needed_bytes].copy_from_slice(&eset);

    io.write_sectors(root_lba, &root)?;
    io.sync()?;
    Ok(())
}

pub fn delete_root_file(io: &mut JniBlockBridge, part_start: u64, filename: &str) -> Result<(), String> {
    let vol = mount_exfat(io, part_start)?;
    let spc = 1u64 << vol.spc_shift;
    let root_lba = vol.cluster_heap_lba + ((vol.root_cluster - 2) as u64) * spc;
    let mut root = io.read_sectors(root_lba, spc as i32)?;

    let mut i = 0usize;
    while i + 32 <= root.len() {
        let etype = root[i];
        if etype == 0x00 {
            break;
        }
        if etype == 0x85 {
            let sec_count = root[i + 1] as usize;
            let stream = &root[i + 32..i + 64];
            let name_len = stream[3] as usize;
            let first_cluster = u32::from_le_bytes(stream[20..24].try_into().unwrap());
            let data_len = u64::from_le_bytes(stream[24..32].try_into().unwrap());

            let mut utf16 = Vec::with_capacity(name_len);
            for k in 1..sec_count {
                let ne = &root[i + (1 + k) * 32..i + (2 + k) * 32];
                for p in (2..32).step_by(2) {
                    if utf16.len() < name_len {
                        utf16.push(u16::from_le_bytes([ne[p], ne[p + 1]]));
                    }
                }
            }
            if String::from_utf16_lossy(&utf16) == filename {
                for s in 0..=sec_count {
                    root[i + s * 32] &= 0x7F;
                }
                io.write_sectors(root_lba, &root)?;

                if first_cluster >= 2 && data_len > 0 {
                    let bitmap_bytes = (vol.cluster_count as usize).div_ceil(8);
                    let bitmap_secs = bitmap_bytes.div_ceil(512) as i32;
                    let mut bitmap = io.read_sectors(vol.cluster_heap_lba, bitmap_secs)?;
                    let cnt = (data_len as usize).div_ceil(vol.bytes_per_cluster) as u32;
                    for off in 0..cnt {
                        let bit_idx = (first_cluster - 2 + off) as usize;
                        bitmap[bit_idx / 8] &= !(1 << (bit_idx % 8));
                    }
                    io.write_sectors(vol.cluster_heap_lba, &bitmap)?;
                }
                io.sync()?;
                return Ok(());
            }
            i += (1 + sec_count) * 32;
        } else {
            i += 32;
        }
    }
    Err("File tidak ditemukan".into())
}

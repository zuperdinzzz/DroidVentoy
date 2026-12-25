use jni::objects::{JClass, JString};
use jni::sys::jstring;
use jni::JNIEnv;
use sha2::{Digest, Sha256};

/// Native core smoke-test. The production USB installer is intentionally not
/// exposed until a reviewed Ventoy-compatible disk-writing backend exists.
#[no_mangle]
pub extern "system" fn Java_dev_droidventoy_NativeCore_version(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    let s = env.new_string("DroidVentoy Rust core 0.1.0 (safe scaffold)")
        .expect("JNI string");
    s.into_raw()
}

pub fn sha256_bytes(data: &[u8]) -> String {
    let digest = Sha256::digest(data);
    format!("{:x}", digest)
}

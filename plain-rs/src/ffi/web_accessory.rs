use jni::{EnvUnowned, objects::JObject, sys::jint};
use std::{fs::File, io, os::fd::BorrowedFd};
use tokio::io::BufReader;

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_ismartcoding_plain_rust_native_RustNativeBindings_serveWebAccessory(
    mut env: EnvUnowned<'_>,
    _: JObject<'_>,
    fd: jint,
) {
    // The Android caller keeps the ParcelFileDescriptor open for this call.
    let descriptor = unsafe { BorrowedFd::borrow_raw(fd) };
    let result = descriptor
        .try_clone_to_owned()
        .and_then(|fd| serve(File::from(fd)));
    if let Err(error) = result {
        env.with_env(|env| {
            env.throw_new(
                jni::jni_str!("java/io/IOException"),
                jni::strings::JNIString::from(error.to_string()),
            )
        })
        .resolve::<jni::errors::ThrowRuntimeExAndDefault>();
    }
}

fn serve(accessory: File) -> io::Result<()> {
    let reader = tokio::fs::File::from_std(accessory.try_clone()?);
    let writer = tokio::fs::File::from_std(accessory);
    let reader = BufReader::with_capacity(16 * 1024, reader);
    let (runtime, session) = super::server::with_core(|core| {
        (core.runtime.handle().clone(), core.server.usb_accessory())
    })
    .map_err(io::Error::other)?;
    runtime.block_on(session.serve(reader, writer))
}

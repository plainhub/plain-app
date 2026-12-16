use super::server::with_core;
#[cfg(target_os = "android")]
use jni::{
    EnvUnowned,
    objects::{JObject, JString},
    sys::jint,
};
use std::os::{fd::BorrowedFd, unix::net::UnixStream};

fn receive(peer: String, session: String, fd: BorrowedFd<'_>) -> Result<(), String> {
    let (runtime, hardware) =
        with_core(|core| (core.runtime.handle().clone(), core.server.native_hardware()))?;
    let hardware = hardware?;
    let socket = UnixStream::from(fd.try_clone_to_owned().map_err(|e| e.to_string())?);
    socket.set_nonblocking(true).map_err(|e| e.to_string())?;
    runtime.block_on(async {
        let socket = tokio::net::UnixStream::from_std(socket).map_err(|e| e.to_string())?;
        hardware
            .receive_video_to(&peer, &session, socket)
            .await
            .map_err(|e| e.to_string())
    })
}

#[cfg(target_os = "android")]
#[unsafe(no_mangle)]
pub extern "system" fn Java_com_ismartcoding_plain_rust_native_RustNativeBindings_receiveVideo(
    mut env: EnvUnowned<'_>,
    _: JObject<'_>,
    peer: JString<'_>,
    session: JString<'_>,
    fd: jint,
) {
    env.with_env(|env| -> jni::errors::Result<_> {
        // The caller owns the ParcelFileDescriptor throughout this call.
        let fd = unsafe { BorrowedFd::borrow_raw(fd) };
        if let Err(error) = receive(peer.to_string(), session.to_string(), fd) {
            env.throw_new(
                jni::jni_str!("java/io/IOException"),
                jni::strings::JNIString::from(error),
            )?;
        }
        Ok(())
    })
    .resolve::<jni::errors::ThrowRuntimeExAndDefault>();
}

#[cfg(target_os = "ios")]
#[unsafe(no_mangle)]
pub extern "C" fn plain_receive_video(
    peer: *const std::ffi::c_char,
    session: *const std::ffi::c_char,
    fd: i32,
) -> *mut std::ffi::c_char {
    use super::values::{c_string, input};
    let result = (|| {
        // The native reader keeps both ends open until this call returns.
        let fd = unsafe { BorrowedFd::borrow_raw(fd) };
        receive(input(peer)?, input(session)?, fd)
    })();
    c_string(result.err().unwrap_or_default())
}

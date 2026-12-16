use super::server::with_core;
#[cfg(target_os = "android")]
use jni::{
    EnvUnowned,
    objects::{JObject, JString},
    sys::jint,
};
use std::os::{fd::BorrowedFd, unix::net::UnixStream};

fn receive(peer: String, session: Option<String>, fd: BorrowedFd<'_>) -> Result<(), String> {
    let (runtime, hardware, sockets) = with_core(|core| {
        (
            core.runtime.handle().clone(),
            core.server.native_hardware(),
            core.server.native_sockets(),
        )
    })?;

    let socket = UnixStream::from(fd.try_clone_to_owned().map_err(|e| e.to_string())?);
    socket.set_nonblocking(true).map_err(|e| e.to_string())?;
    runtime.block_on(async {
        let socket = tokio::net::UnixStream::from_std(socket).map_err(|e| e.to_string())?;
        let Some(session) = session else {
            let sockets = sockets?;
            let handle = sockets.open(
                plain_server::native::sockets::SocketKind::Screen,
                Some(peer),
                Default::default(),
            )?;
            let screen = sockets.session(&handle)?;
            let result = forward_screen(&screen, socket).await;
            screen.close();
            return result.map_err(|e| e.to_string());
        };
        hardware?
            .receive_video_to(&peer, &session, socket)
            .await
            .map_err(|e| e.to_string())
    })
}

async fn forward_screen(
    screen: &plain_server::native::sockets::SocketSession,
    mut socket: tokio::net::UnixStream,
) -> plain_libs::anyhow::Result<()> {
    use tokio::io::{AsyncReadExt, AsyncWriteExt};
    let (mut reader, mut writer) = socket.split();
    let frames = async {
        loop {
            let frame = screen
                .read()
                .await
                .map_err(plain_libs::anyhow::Error::msg)?;
            writer.write_u32(frame.len().try_into()?).await?;
            writer.write_all(&frame).await?;
        }
    };
    let controls = async {
        loop {
            let len = reader.read_u16().await?;
            let mut bytes = vec![0; usize::from(len)];
            reader.read_exact(&mut bytes).await?;
            screen
                .send(bytes)
                .await
                .map_err(plain_libs::anyhow::Error::msg)?;
        }
    };
    tokio::select! { result = frames => result, result = controls => result }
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
        if let Err(error) = receive(
            peer.to_string(),
            (!session.is_null()).then(|| session.to_string()),
            fd,
        ) {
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
        receive(
            input(peer)?,
            (!session.is_null()).then(|| input(session)).transpose()?,
            fd,
        )
    })();
    c_string(result.err().unwrap_or_default())
}

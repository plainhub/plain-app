pub(crate) mod assets;
#[cfg(target_os = "android")]
mod ble;
#[cfg(target_os = "android")]
mod legacy_upgrade;
pub(crate) mod host;
pub(crate) mod graphql;
pub(crate) mod management;
pub(crate) mod local_preferences;
pub(crate) mod local_peers;
pub(crate) mod local_files;
pub(crate) mod local_casting;
pub(crate) mod local_discovery;
pub(crate) mod native_http;
pub(crate) mod resources;
pub mod server;
pub(crate) mod uploads;
pub(crate) mod values;

mod subscriptions;
mod http_crypto;

mod host_reports;
#[cfg(target_os = "android")]
mod web_accessory;
#[cfg(target_os = "android")]
mod terminal_pty;

#[cfg(any(target_os = "android", target_os = "ios"))]
mod video;

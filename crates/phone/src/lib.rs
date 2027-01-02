//! Keel inside the Android app: the door from Kotlin to `keel-device`.

use jni::objects::{JByteArray, JClass, JObject, JString, JValue};
use jni::{Env, NativeMethod, jni_sig, jni_str, native_method};
use keel_device::{Asked, Keel, disk::Folder};
use std::sync::{Mutex, MutexGuard, PoisonError};

/// One for the whole app. Each request has it until it ends, in the thread that asks.
static OPEN: Mutex<Option<Keel<Folder>>> = Mutex::new(None);

/// In Kotlin it is an exception with that text.
#[derive(Debug, thiserror::Error)]
enum Failed {
    #[error(transparent)]
    Kotlin(#[from] jni::errors::Error),
    #[error(transparent)]
    Keel(#[from] keel_device::Failed),
    #[error("closed")]
    Closed,
}

fn open() -> MutexGuard<'static, Option<Keel<Folder>>> {
    OPEN.lock().unwrap_or_else(PoisonError::into_inner)
}

/// `io.creies.keel.core.local.Native` calls them by name.
pub const METHODS: &[NativeMethod] = &[
    native_method! {
        java_type = "io.creies.keel.core.local.Native",
        static extern fn start(folder: JString),
    },
    native_method! {
        java_type = "io.creies.keel.core.local.Native",
        static extern fn answer(method: JString, path: JString, kind: JString, body: jbyte[]) -> io.creies.keel.core.local.Answer,
    },
];

fn start<'l>(env: &mut Env<'l>, _: JClass<'l>, folder: JString<'l>) -> Result<(), Failed> {
    let mut keel = open();
    if keel.is_none() {
        let files = Folder::new(folder.try_to_string(env)?)?;
        let new = pollster::block_on(Keel::start(files))?;
        pollster::block_on(new.catch_up())?;
        *keel = Some(new);
    }
    Ok(())
}

fn answer<'l>(
    env: &mut Env<'l>,
    _: JClass<'l>,
    method: JString<'l>,
    path: JString<'l>,
    kind: JString<'l>,
    body: JByteArray<'l>,
) -> Result<JObject<'l>, Failed> {
    let kind = if kind.is_null() { None } else { Some(kind.try_to_string(env)?) };
    let asked = Asked {
        method: method.try_to_string(env)?,
        path: path.try_to_string(env)?,
        kind,
        body: env.convert_byte_array(body)?,
    };
    let keel = open();
    let a = pollster::block_on(keel.as_ref().ok_or(Failed::Closed)?.answer(asked))?;
    drop(keel);
    let (kind, disposition) = (env.new_string(a.kind)?, env.new_string(a.disposition)?);
    let body = env.byte_array_from_slice(&a.body)?;
    Ok(env.new_object(
        jni_str!("io/creies/keel/core/local/Answer"),
        jni_sig!("(ILjava/lang/String;Ljava/lang/String;[B)V"),
        &[
            JValue::Int(a.status.into()),
            JValue::Object(&kind),
            JValue::Object(&disposition),
            JValue::Object(&body),
        ],
    )?)
}

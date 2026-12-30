use crate::{
    audio::eq,
    database::Library,
    innertube::{Api, fetch},
    model::*,
};
use anyhow::{Result, ensure};
use jni::{
    JNIEnv,
    objects::{JByteBuffer, JClass, JString},
    sys::jstring,
};
use serde_json::{Value, json};
use std::sync::{Arc, Mutex, OnceLock};

struct Engine {
    rt: tokio::runtime::Runtime,
    api: Api,
    db: Library,
}
static ENGINE: OnceLock<Engine> = OnceLock::new();

fn run(root: &str, r: &Value, token: &str) -> Result<Value> {
    if ENGINE.get().is_none() {
        let rt = tokio::runtime::Builder::new_multi_thread()
            .worker_threads(2)
            .enable_all()
            .build()?;
        let _ = ENGINE.set(Engine {
            rt,
            api: Api::new()?,
            db: Library::new(&std::path::Path::new(root).join("library.sqlite"))?,
        });
    }
    let e = ENGINE.get().unwrap();
    match str_at(r, "op") {
        "db" => e.db.run(r),
        "clear" => {
            e.api.clear();
            Ok(json!({}))
        }
        "google" => e.rt.block_on(e.api.google(r, token)),
        "uploads" => {
            e.rt.block_on(
                e.api
                    .uploads(&serde_json::from_value::<Vec<Item>>(r["items"].clone())?, r),
            )
            .map(|p| json!(p))
        }
        "suggest" => e.rt.block_on(e.api.suggest(str_at(r, "q"))),
        "themes" => e.rt.block_on(fetch(
            e.api
                .http
                .get("https://themes.aerimusic.app/api/themes?sort=popular&page=0&limit=40"),
            8388608,
        )),
        "theme" => crate::themes::validate(r["theme"].clone()),
        "eq" => Ok(json!(eq::PRESETS)),
        "lyrics" => Ok(crate::lyrics::parse(str_at(r, "body"))),
        "sponsor" => e.rt.block_on(crate::sponsor::segments(&e.api.http, r)),
        _ => e.rt.block_on(e.api.page(r)).map(|p| json!(p)),
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_app_aeri_video_NativeCore_request(
    mut env: JNIEnv,
    _: JClass,
    path: JString,
    body: JString,
    auth: JString,
) -> jstring {
    let reply = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| -> Result<Value> {
        let path: String = env.get_string(&path)?.into();
        let input: String = env.get_string(&body)?.into();
        let token: String = env.get_string(&auth)?.into();
        ensure!(input.len() < 32_000_000, "Input too large.");
        let r = serde_json::from_str(&input)?;
        run(&path, &r, &token)
    }));
    let result = match reply {
        Ok(Ok(v)) => json!({"value":v}),
        Ok(Err(err)) => json!({"error":err.to_string().chars().take(160).collect::<String>()}),
        Err(_) => json!({"error":"Request failed."}),
    };
    env.new_string(result.to_string())
        .map(|s| s.into_raw())
        .unwrap_or_default()
}

struct Dsp {
    rate: i32,
    channels: i32,
    params: Arc<eq::EqParams>,
    filter: eq::Eq,
}
static DSP: Mutex<Option<Dsp>> = Mutex::new(None);

#[unsafe(no_mangle)]
pub extern "system" fn Java_app_aeri_video_NativeCore_equalize(
    env: JNIEnv,
    _: JClass,
    buf: JByteBuffer,
    n: i32,
    rate: i32,
    channels: i32,
    gains: jni::objects::JFloatArray,
) {
    let _ = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        if !(1..=16).contains(&channels)
            || rate <= 0
            || n <= 0
            || n as usize > env.get_direct_buffer_capacity(&buf).unwrap_or(0)
        {
            return;
        }
        let Ok(ptr) = env.get_direct_buffer_address(&buf) else {
            return;
        };
        let Ok(mut lock) = DSP.lock() else { return };
        let dsp = lock.get_or_insert_with(|| {
            let params = Arc::new(eq::EqParams::default());
            Dsp {
                rate,
                channels,
                filter: eq::Eq::new(params.clone(), rate as u32, channels as u16),
                params,
            }
        });
        if dsp.rate != rate || dsp.channels != channels {
            dsp.rate = rate;
            dsp.channels = channels;
            dsp.filter = eq::Eq::new(dsp.params.clone(), rate as u32, channels as u16);
        }
        if !gains.is_null() {
            let mut g = [0f32; 10];
            if env.get_float_array_region(&gains, 0, &mut g).is_ok() {
                dsp.params.set_over(true, &g, true, 40);
            }
        }
        // The audio processor exclusively owns this direct buffer for the call.
        let bytes = unsafe { std::slice::from_raw_parts_mut(ptr, n as usize) };
        for (idx, b) in bytes.chunks_exact_mut(2).enumerate() {
            let s = i16::from_le_bytes([b[0], b[1]]) as f32 / 32768.;
            let sample = (dsp.filter.process(s, idx % channels as usize) * 32768.) as i16;
            b.copy_from_slice(&sample.to_le_bytes());
        }
    }));
}

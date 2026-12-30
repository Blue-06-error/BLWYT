# Performance measurements

## ARM64 0.4.2

Signed debug APK measured 22,529,639 bytes. No tablet rendering or hardware decoding benchmark was available.

## ARM64 0.4.1

The signed Google-enabled debug APK measured 22,788,226 bytes. Android device measurements remain outstanding.

## ARM64 0.4

Signed debug APK measured 22,779,149 bytes. Android runtime performance remains unmeasured. The host figures below are from the previous build.

## ARM64 0.3

| Artifact | Bytes |
|---|---:|
| Debug APK | 23,867,123 |
| R8 optimized unsigned release APK | 6,308,592 |
| Unsigned release App Bundle | 10,970,101 |
| Uncompressed Rust library | 4,492,608 |

Both APKs met the 30 MB size target for a single architecture. An App Bundle includes additional build metadata.

## Windows x64 host microbenchmark

JDK 24 with debug Rust JNI library, 50 warm-ups then 500 timed calls each. Empty SQLite list lookup including JNI and JSON took 0.088 ms median and 0.172 ms p95. Preparing and equalizing 10 ms of 48 kHz stereo PCM16 took 0.417 ms median and 0.656 ms p95. These are host timings only. Run scripts/test-host.ps1 then

    javac -cp build/host-tests -d build/host-tests tests/Benchmark.java
    java "-Djava.library.path=core/target/debug" -cp build/host-tests app.aeri.video.Benchmark

Cold start, idle PSS, 60 Hz and high refresh rendering, battery and Android audio latency remain unmeasured. On a test device collect repeated adb shell am start -W -S -n app.aeri.video/.MainActivity, dumpsys meminfo app.aeri.video after idle, and dumpsys gfxinfo app.aeri.video framestats after a fixed scroll. Use Perfetto for playback and power measurements. Record device model, OS, refresh rate and build type.

0.2 baseline debug APK measured 2,438,629 bytes. The desktop project's benchmark is not an Android measurement. Record APKs by ABI and configuration, memory as PSS, cold-start samples, and frame times separately. Software emulation is unsuitable for meaningful physical-device frame-rate and power claims.

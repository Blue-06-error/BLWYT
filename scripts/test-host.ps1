param([switch]$Offline,[switch]$Live)
$ErrorActionPreference='Stop'
Push-Location "$PSScriptRoot/.."
try {
    . ./scripts/setup/local.ps1
    $env:CARGO_TARGET_DIR="$Project/core/target"
    if(Test-Path "$ToolsRoot/zigcc.exe"){
        $lld="$env:RUSTUP_HOME/toolchains/stable-x86_64-pc-windows-gnu/lib/rustlib/x86_64-pc-windows-gnu/bin/rust-lld.exe"
        $env:CARGO_TARGET_X86_64_PC_WINDOWS_GNU_RUSTFLAGS+=" -C linker=$lld -C linker-flavor=ld.lld"
    }
    $opts=@('--locked','--manifest-path','core/Cargo.toml')
    if($Offline){$opts+='--offline'}
    cargo test --lib @opts
    if($LASTEXITCODE){throw 'Rust tests failed'}
    cargo build --lib @opts
    if($LASTEXITCODE){throw 'Host JNI build failed'}
    $src='app/src/main/java/app/aeri/video'
    $out=New-Item -ItemType Directory -Path build/host-tests -Force
    javac -cp 'app/libs/*' -d $out.FullName "$src/NativeCore.java" "$src/Feed.java" "$src/Tube.java" "$src/VideoLink.java" tests/BridgeTest.java tests/TubeTest.java tests/VideoLinkTest.java tests/PicksTest.java tests/OriginalAudioTest.java
    if($LASTEXITCODE){throw 'Host test compilation failed'}
    $classpath="$($out.FullName);app/libs/*"
    java '-Djava.library.path=core/target/debug' -cp $classpath app.aeri.video.BridgeTest
    if($LASTEXITCODE){throw 'JNI test failed'}
    java -cp $classpath app.aeri.video.VideoLinkTest
    if($LASTEXITCODE){throw 'Link test failed'}
    if($Live){
        java -cp $classpath app.aeri.video.OriginalAudioTest
        if($LASTEXITCODE){throw 'Hindi original audio regression failed'}
        java '-Djava.library.path=core/target/debug' -cp $classpath app.aeri.video.PicksTest
        if($LASTEXITCODE){throw 'Public recommendation test failed'}
        cargo run @opts --example live
        if($LASTEXITCODE){throw 'Public API test failed'}
        java -cp $classpath app.aeri.video.TubeTest aqz-KE-bpKQ
        if($LASTEXITCODE){throw 'Stream lookup failed'}
    }
}finally{Pop-Location}

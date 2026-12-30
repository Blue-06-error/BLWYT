param(
    [ValidateSet("arm64-v8a","x86_64")][string[]]$Abi=@("arm64-v8a"),
    [string]$Ndk=$env:ANDROID_NDK_HOME,
    [switch]$Offline
)
$ErrorActionPreference='Stop'
$project=[IO.Path]::GetFullPath("$PSScriptRoot\..")
if(!$Ndk){$Ndk=Join-Path $env:ANDROID_HOME 'ndk/28.2.13676358'}
$toolchain=Join-Path $Ndk 'toolchains/llvm/prebuilt/windows-x86_64/bin'
$clang=Join-Path $toolchain 'clang.exe'
if(!(Test-Path $clang)){throw "Set ANDROID_NDK_HOME to an installed NDK (r28c tested)."}
$env:CARGO_TARGET_DIR="$project\core\target-android"
foreach($arch in $Abi){
    $triple=if($arch -eq "arm64-v8a"){"aarch64-linux-android"}else{"x86_64-linux-android"}
    $prefix=$triple.Replace('-','_')
    $key=$prefix.ToUpperInvariant()
    Set-Item "Env:CC_$prefix" $clang
    Set-Item "Env:AR_$prefix" "$toolchain\llvm-ar.exe"
    Set-Item "Env:CFLAGS_$prefix" "--target=$($triple)26"
    Set-Item "Env:CARGO_TARGET_$($key)_LINKER" $clang
    Set-Item "Env:CARGO_TARGET_$($key)_RUSTFLAGS" "-C link-arg=--target=$($triple)26 -C link-arg=-Wl,-z,max-page-size=16384"
    $options=@()
    if($Offline){$options+='--offline'}
    cargo build --locked --manifest-path "$project\core\Cargo.toml" --lib --target $triple --release @options
    if($LASTEXITCODE){throw "Rust build failed for $arch"}
    $dest=New-Item -ItemType Directory -Force "$project\app\src\main\jniLibs\$arch"
    Copy-Item -LiteralPath "$env:CARGO_TARGET_DIR\$triple\release\libaeri_core.so" -Destination $dest.FullName -Force
}

# Source from the project root. These overrides are limited to this PowerShell process.
$Project = [IO.Path]::GetFullPath("$PSScriptRoot\..\..")
$ToolsRoot = [IO.Path]::GetFullPath("$Project\..\.android-tools")
if (Test-Path "$ToolsRoot\cargo\bin\cargo.exe") {
    $env:CARGO_HOME = "$ToolsRoot\cargo"
    $env:RUSTUP_HOME = "$ToolsRoot\rustup"
    $env:PATH = "$env:CARGO_HOME\bin;$env:PATH"
}
if (Test-Path "$ToolsRoot\zigcc.exe") {
    $env:ZIG_GLOBAL_CACHE_DIR = "$ToolsRoot\zig-cache"
    $env:ZIG_LOCAL_CACHE_DIR = "$ToolsRoot\zig-local"
    $hostBin = "$ToolsRoot\sdk\ndk\28.2.13676358\toolchains\llvm\prebuilt\windows-x86_64\bin"
    $env:CC_x86_64_pc_windows_gnu = "$hostBin\clang.exe"
    $env:CFLAGS_x86_64_pc_windows_gnu = "--target=x86_64-w64-windows-gnu -isystem $ToolsRoot\ziglang\lib\libc\include\any-windows-any -D__MSVCRT_VERSION__=0x700"
    $env:AR_x86_64_pc_windows_gnu = "$hostBin\llvm-ar.exe"
    $env:PATH = "$env:RUSTUP_HOME\toolchains\stable-x86_64-pc-windows-gnu\lib\rustlib\x86_64-pc-windows-gnu\bin\self-contained;$env:PATH"
    $env:CARGO_TARGET_X86_64_PC_WINDOWS_GNU_RUSTFLAGS = "-C link-self-contained=yes -C dlltool=$ToolsRoot\llvm-dlltool.exe"
}
if (Test-Path "$ToolsRoot\sdk\platforms") {
    $env:ANDROID_HOME = "$ToolsRoot\sdk"
    $env:ANDROID_USER_HOME = "$ToolsRoot\android-home"
    $env:ANDROID_AVD_HOME = "$ToolsRoot\avd"
    $env:GRADLE_USER_HOME = "$ToolsRoot\gradle"
    $env:PATH = "$env:ANDROID_HOME\platform-tools;$env:ANDROID_HOME\emulator;$env:PATH"
}
if (Test-Path "$HOME\.jdks\corretto-24.0.2\bin\java.exe") {
    $env:JAVA_HOME = "$HOME\.jdks\corretto-24.0.2"
    $env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
}
$localGradle = Get-ChildItem "$HOME\.gradle\wrapper\dists\gradle-9.4.1-bin" -Filter gradle.bat -Recurse -ErrorAction SilentlyContinue | Select-Object -First 1
if ($localGradle) { $env:PATH = "$($localGradle.DirectoryName);$env:PATH" }
$env:CARGO_NET_RETRY = '4'
$env:CARGO_BUILD_JOBS = '5'
$env:CARGO_HTTP_TIMEOUT = '180'

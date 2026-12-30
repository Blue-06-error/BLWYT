param(
    [ValidateSet('arm64-v8a','x86_64')][string[]]$Abi=@('arm64-v8a'),
    [switch]$Offline,
    [switch]$Release
)
$ErrorActionPreference='Stop'
Push-Location $PSScriptRoot
try {
    . ./scripts/setup/local.ps1
    & ./scripts/build-core.ps1 -Abi $Abi -Offline:$Offline
    $options=@('--console=plain',"-PaeriAbis=$($Abi -join ',')",':app:assembleDebug')
    if($Release){$options+=@(':app:assembleRelease',':app:bundleRelease')}
    if($Offline){$options+='--offline'}
    $gradle='./gradlew.bat'
    if($localGradle){$gradle=$localGradle.FullName}
    & $gradle @options
    if($LASTEXITCODE){throw 'Android build failed'}
    $apk='app/build/outputs/apk/debug/app-debug.apk'
    & "$env:ANDROID_HOME/build-tools/36.0.0/apksigner.bat" verify --verbose --print-certs $apk
    if($LASTEXITCODE){throw 'Signature verification failed'}
    Copy-Item -LiteralPath $apk -Destination BLWYT-debug.apk -Force
    Get-FileHash BLWYT-debug.apk
}finally{Pop-Location}

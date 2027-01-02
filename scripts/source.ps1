$ErrorActionPreference='Stop'
Push-Location "$PSScriptRoot/.."
try {
    $docs=(Get-ChildItem -File -Filter '*.md').Name
    $zip='../BLWYT-source.zip'
    tar.exe -a -cf $zip --exclude=app/src/main/jniLibs app/src app/libs app/build.gradle app/proguard-rules.pro compat/extractor.pom core/src core/examples core/Cargo.toml core/Cargo.lock scripts tests gradle gradlew gradlew.bat Google-setup.html docs/index.html docs/privacy.html docs/site.css docs/blwyt.svg @docs LICENSE settings.gradle gradle.properties build-apk.ps1 .gitignore
    if($LASTEXITCODE){throw 'Source packaging failed'}
    $entries=tar.exe -tf $zip
    if($LASTEXITCODE -or ($entries -match '(\.jks|\.keystore|\.env|\.so|\.apk|\.aab|local\.properties)$|/target/|/build/')){throw 'Unexpected package contents'}
    Get-FileHash $zip
}finally{Pop-Location}


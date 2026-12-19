# Native privateseek mod build: Java mod -> classes4.dex -> apktool -> zipalign -> apksigner
# Run from anywhere: powershell -ExecutionPolicy Bypass -File work\native_tools\build_native.ps1
$ErrorActionPreference = 'Stop'
$work = Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)
Set-Location $work

$jdk = Join-Path $work 'tools\jdk21\jdk-21.0.9+10\bin'
$bt = Join-Path $work 'tools\sdk\build-tools\36.0.0'
$aj = Join-Path $work 'tools\sdk\platforms\android-36\android.jar'
$java = Join-Path $jdk 'java.exe'
$javac = Join-Path $jdk 'javac.exe'

$env:JAVA_HOME = Join-Path $work 'tools\jdk21\jdk-21.0.9+10'
$env:PATH = "$jdk;$env:PATH"

Write-Output '[1/5] javac'
Remove-Item -Recurse -Force 'src_theme\classes', 'src_theme\dexout' -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force 'src_theme\classes', 'src_theme\dexout' | Out-Null
& $javac -encoding UTF-8 -source 8 -target 8 -classpath $aj -d 'src_theme\classes' `
  'src_theme\privateseek\UiKit.java' `
  'src_theme\privateseek\TypingEditText.java' `
  'src_theme\privateseek\ThemeEngine.java' `
  'src_theme\privateseek\LoginFilter.java' `
  'src_theme\privateseek\ThemeOverlay.java' `
  'src_theme\privateseek\ThemeActivity.java' `
  'src_theme\privateseek\ThemeCardView.java' `
  'src_theme\privateseek\PromptStore.java' `
  'src_theme\privateseek\AiFx.java' `
  'src_theme\privateseek\AiFxView.java' `
  'src_theme\privateseek\WelcomeDialog.java'
if ($LASTEXITCODE -ne 0) { throw 'javac failed' }

Write-Output '[2/5] d8'
& "$bt\d8.bat" --min-api 29 --lib $aj --output 'src_theme\dexout' 'src_theme\classes\privateseek\*.class'
if ($LASTEXITCODE -ne 0) { throw 'd8 failed' }
Copy-Item 'src_theme\dexout\classes.dex' 'native_decoded\classes4.dex' -Force

Write-Output '[3/5] apktool b'
& $java -Xmx4g -jar 'tools\apktool.jar' b native_decoded -o 'privateseek_native_unsigned.apk'
if ($LASTEXITCODE -ne 0) { throw 'apktool build failed' }

Write-Output '[4/5] zipalign + apksigner'
& "$bt\zipalign.exe" -p -f 4 'privateseek_native_unsigned.apk' 'privateseek_native_aligned.apk'
if ($LASTEXITCODE -ne 0) { throw 'zipalign failed' }
& "$bt\apksigner.bat" sign --ks 'privateseek.keystore' --ks-pass pass:privateseek --ks-key-alias privateseek --key-pass pass:privateseek --out 'privateseek_native.apk' 'privateseek_native_aligned.apk'
if ($LASTEXITCODE -ne 0) { throw 'apksigner failed' }
& "$bt\apksigner.bat" verify --verbose 'privateseek_native.apk' | Out-String -Stream | Select-Object -First 5 | ForEach-Object { Write-Output $_ }

Write-Output '[5/5] copy to project root'
Copy-Item 'privateseek_native.apk' '..\Privateseek.apk' -Force
Get-Item 'privateseek_native.apk', '..\Privateseek.apk' | Select-Object FullName, Length, LastWriteTime
exit 0

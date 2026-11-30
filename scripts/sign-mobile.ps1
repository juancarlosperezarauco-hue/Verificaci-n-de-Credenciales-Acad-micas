param(
 [Parameter(Mandatory)][string]$UnsignedApk,
 [Parameter(Mandatory)][string]$SigningProperties,
 [Parameter(Mandatory)][string]$OutputApk,
 [string]$AndroidSdk=(Join-Path $env:LOCALAPPDATA 'Android/Sdk'),
 [string]$BuildToolsVersion='36.0.0'
)
$ErrorActionPreference='Stop'
$source=(Resolve-Path -LiteralPath $UnsignedApk).Path
$destination=[IO.Path]::GetFullPath($OutputApk)
if($source -eq $destination -or (Test-Path -LiteralPath $destination)){throw 'Elige una ruta de salida nueva para conservar el paquete original.'}
$properties=@{}
foreach($line in [IO.File]::ReadAllLines((Resolve-Path -LiteralPath $SigningProperties).Path)){
 if($line.TrimStart().StartsWith('#') -or !$line.Trim()){continue}
 $separator=$line.IndexOf('=')
 if($separator -gt 0){$properties[$line.Substring(0,$separator).Trim()]=$line.Substring($separator+1).Trim()}
}
foreach($key in @('storeFile','storePassword','keyPassword','keyAlias')){
 if(!$properties[$key]){throw "Falta la propiedad de firma $key."}
}
if(!(Test-Path -LiteralPath $properties.storeFile)){throw 'No se encontró el keystore privado.'}
$tools=Join-Path $AndroidSdk "build-tools/$BuildToolsVersion"
$signer=Join-Path $tools 'apksigner.bat'
$aapt=Join-Path $tools 'aapt2.exe'
if(!(Test-Path -LiteralPath $signer) -or !(Test-Path -LiteralPath $aapt)){throw 'Instala los Android Build Tools indicados.'}
$metadata=(& $aapt dump badging $source 2>&1 | Out-String)
if($LASTEXITCODE -ne 0 -or $metadata -notmatch "package: name='bo.edu.uagrm.credential_wallet'"){throw 'El paquete no corresponde a Credenciales Académicas.'}
$previousStore=$env:CREDENTIAL_APK_STORE_PASSWORD
$previousKey=$env:CREDENTIAL_APK_KEY_PASSWORD
try{
 $env:CREDENTIAL_APK_STORE_PASSWORD=$properties.storePassword
 $env:CREDENTIAL_APK_KEY_PASSWORD=$properties.keyPassword
 $null=New-Item -ItemType Directory -Force -Path (Split-Path $destination)
 & $signer sign --ks $properties.storeFile --ks-key-alias $properties.keyAlias --ks-pass env:CREDENTIAL_APK_STORE_PASSWORD --key-pass env:CREDENTIAL_APK_KEY_PASSWORD --out $destination $source
 if($LASTEXITCODE -ne 0){throw 'No se pudo firmar la APK.'}
 $verification=(& $signer verify --verbose --print-certs $destination 2>&1 | Out-String)
 if($LASTEXITCODE -ne 0){throw 'La firma de la APK no pasó la comprobación de Android.'}
 $hash=(Get-FileHash -LiteralPath $destination -Algorithm SHA256).Hash.ToLowerInvariant()
 [IO.File]::WriteAllText("$destination.sha256","$hash  $([IO.Path]::GetFileName($destination))"+[Environment]::NewLine)
 Write-Output "APK firmada y verificada: $destination"
 Write-Output "SHA256: $hash"
 $verification -split '\r?\n' | Where-Object {$_ -match 'Signer #1 certificate SHA-256 digest:'}
}finally{
 $env:CREDENTIAL_APK_STORE_PASSWORD=$previousStore
 $env:CREDENTIAL_APK_KEY_PASSWORD=$previousKey
 $properties.Clear()
}

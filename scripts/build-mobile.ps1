param(
 [Parameter(Mandatory)][string]$ApiBaseUrl,
 [string]$Flutter='flutter',
 [ValidateSet('debug','release')][string]$Mode='release',
 [string]$SigningProperties,
 [string]$OutputDirectory,
 [switch]$SkipChecks
)
$ErrorActionPreference='Stop'
$root=[IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
$mobile=Join-Path $root 'mobile'
$endpoint=$null
if(![Uri]::TryCreate($ApiBaseUrl,[UriKind]::Absolute,[ref]$endpoint) -or
 $endpoint.Scheme -ne 'https' -or $endpoint.UserInfo -or $endpoint.Query -or $endpoint.Fragment -or $endpoint.AbsolutePath -ne '/'){
 throw 'ApiBaseUrl debe ser un origen HTTPS sin ruta, parámetros ni credenciales.'
}
if(!$OutputDirectory){$OutputDirectory=Join-Path $root '.local-backups/deliveries/android'}
$signingTarget=Join-Path $mobile 'android/key.properties'
$previous=$null;$temporarySigning=$false
if($Mode -eq 'release' -and $SigningProperties){
 $source=(Resolve-Path -LiteralPath $SigningProperties).Path
 if($source -ne $signingTarget){
  if(Test-Path -LiteralPath $signingTarget){$previous=[IO.File]::ReadAllBytes($signingTarget)}
  $null=New-Item -ItemType Directory -Force -Path (Split-Path $signingTarget)
  Copy-Item -LiteralPath $source -Destination $signingTarget
  $temporarySigning=$true
 }
}
try{
 if($Mode -eq 'release' -and !(Test-Path -LiteralPath $signingTarget)){throw 'Configura una clave privada y pasa -SigningProperties. No se utiliza la clave debug para release.'}
 & (Join-Path $PSScriptRoot 'setup-mobile.ps1') -Flutter $Flutter
 Push-Location $mobile
 try{
  if(!$SkipChecks){
   & $Flutter analyze --no-pub
   if($LASTEXITCODE -ne 0){throw 'Falló el análisis de Flutter.'}
   & $Flutter test --no-pub
   if($LASTEXITCODE -ne 0){throw 'Fallaron las pruebas de Flutter.'}
  }
  & $Flutter build apk "--$Mode" "--dart-define=API_BASE_URL=$($endpoint.GetLeftPart([UriPartial]::Authority))"
  if($LASTEXITCODE -ne 0){throw 'No se pudo compilar la APK.'}
 }finally{Pop-Location}
 $null=New-Item -ItemType Directory -Force -Path $OutputDirectory
 $apk=Join-Path $OutputDirectory "credenciales-academicas-$Mode.apk"
 Copy-Item -LiteralPath (Join-Path $mobile "build/app/outputs/flutter-apk/app-$Mode.apk") -Destination $apk -Force
 $hash=(Get-FileHash -LiteralPath $apk -Algorithm SHA256).Hash.ToLowerInvariant()
 [IO.File]::WriteAllText("$apk.sha256","$hash  $([IO.Path]::GetFileName($apk))"+[Environment]::NewLine)
 Write-Output "APK: $apk"
 Write-Output "SHA256: $hash"
}finally{
 if($temporarySigning){
  if($null -ne $previous){[IO.File]::WriteAllBytes($signingTarget,$previous)}
  elseif(Test-Path -LiteralPath $signingTarget){Remove-Item -LiteralPath $signingTarget}
 }
}

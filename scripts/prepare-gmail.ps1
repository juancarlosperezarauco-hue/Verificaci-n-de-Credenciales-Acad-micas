param(
 [Parameter(Mandatory)][string]$Sender,
 [string]$OutputFile
)
$ErrorActionPreference='Stop'
$root=[IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
$address=[System.Net.Mail.MailAddress]::new($Sender.Trim())
if($address.Address -ne $Sender.Trim() -or !$address.Address.EndsWith('@gmail.com',[StringComparison]::OrdinalIgnoreCase)){
 throw 'Indica una dirección personal Gmail válida, sin nombre visible ni saltos de línea.'
}
$profileFolder=[Environment]::GetFolderPath([Environment+SpecialFolder]::UserProfile)
if(!$OutputFile){$OutputFile=Join-Path $profileFolder '.codex/private/credenciales-mail/gmail.env'}
$destination=[IO.Path]::GetFullPath($OutputFile)
if($destination.StartsWith($root+[IO.Path]::DirectorySeparatorChar,[StringComparison]::OrdinalIgnoreCase)){
 throw 'La credencial SMTP debe guardarse fuera del repositorio.'
}
$parent=Split-Path $destination
$null=New-Item -ItemType Directory -Force -Path $parent
if($IsWindows){
 $identity=[System.Security.Principal.WindowsIdentity]::GetCurrent().Name
 & icacls $parent /inheritance:r /grant:r "${identity}:(OI)(CI)F" '*S-1-5-18:(OI)(CI)F' '*S-1-5-32-544:(OI)(CI)F' | Out-Null
 if($LASTEXITCODE -ne 0){throw 'No se pudieron restringir los permisos del directorio privado.'}
}
if(Test-Path -LiteralPath $destination){throw 'El archivo ya existe. Se conserva sin sobrescribirlo.'}
$content=@(
 '# Contraseña de aplicación Gmail. No introducir la contraseña habitual ni subir este archivo a Git.'
 'SMTP_HOST=smtp.gmail.com'
 'SMTP_PORT=587'
 ('SMTP_USERNAME='+$address.Address.ToLowerInvariant())
 'SMTP_PASSWORD='
 ('SMTP_FROM='+$address.Address.ToLowerInvariant())
)
[IO.File]::WriteAllText($destination,($content -join [Environment]::NewLine)+[Environment]::NewLine,[Text.UTF8Encoding]::new($false))
if(!$IsWindows){[IO.File]::SetUnixFileMode($destination,([IO.UnixFileMode]::UserRead -bor [IO.UnixFileMode]::UserWrite))}
Write-Output "Configuración privada preparada: $destination"
Write-Output 'Completa SMTP_PASSWORD con la contraseña de aplicación, sin pegarla en el chat. No se ha activado el envío.'

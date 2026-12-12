import { Component } from '@angular/core';
import { UiIconComponent } from '../../shared/ui-icon.component';

/** A versioned, signed APK. Publish the release asset before deploying this section. */
export const ANDROID_RELEASE = {
  version: '0.4.3',
  downloadUrl: 'https://github.com/juancarlosperezarauco-hue/Verificaci-n-de-Credenciales-Acad-micas/releases/download/android-v0.4.3/credenciales-academicas.apk',
  checksumUrl: 'https://github.com/juancarlosperezarauco-hue/Verificaci-n-de-Credenciales-Acad-micas/releases/download/android-v0.4.3/credenciales-academicas.apk.sha256',
} as const;

@Component({
  selector: 'app-android-download',
  imports: [UiIconComponent],
  templateUrl: './android-download.component.html',
  styleUrl: './android-download.component.css',
})
export class AndroidDownloadComponent {
  readonly release = ANDROID_RELEASE;
}

import { DOCUMENT } from '@angular/common';
import { Injectable, inject, signal } from '@angular/core';
import { ApiService } from './api.service';
import { InstitutionProfile } from './models';
import { Subscription } from 'rxjs';
import { inkOnWhite, onColor } from './brand-colors';

@Injectable({ providedIn: 'root' })
export class BrandingService {
  private readonly api = inject(ApiService);
  private readonly document = inject(DOCUMENT);
  private readonly state = signal<InstitutionProfile | null>(null);
  readonly profile = this.state.asReadonly();
  private pending?: Subscription;

  load(): void {
    this.pending?.unsubscribe();
    this.pending = this.api
      .getInstitutionProfile()
      .subscribe({ next: (profile) => this.apply(profile), error: () => this.clear() });
  }

  apply(profile: InstitutionProfile): void {
    this.state.set(profile);
    const root = this.document.documentElement;
    root.style.setProperty('--brand-primary', profile.primaryColor);
    root.style.setProperty('--brand-on-primary', onColor(profile.primaryColor));
    root.style.setProperty('--brand-ink', inkOnWhite(profile.primaryColor));
    root.style.setProperty('--brand-secondary', profile.secondaryColor);
    root.style.setProperty('--brand-accent', profile.accentColor);
    root.dataset['institutionTheme'] = profile.brandingStyle.toLowerCase();
  }

  clear(): void {
    this.pending?.unsubscribe();
    this.pending = undefined;
    this.state.set(null);
    const root = this.document.documentElement;
    root.style.removeProperty('--brand-primary');
    root.style.removeProperty('--brand-on-primary');
    root.style.removeProperty('--brand-ink');
    root.style.removeProperty('--brand-secondary');
    root.style.removeProperty('--brand-accent');
    delete root.dataset['institutionTheme'];
  }
}
